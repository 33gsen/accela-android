"""ACCELA embedded engine CLI (EngineClient contract v1 for the Android app).

Commands:
  accela-engine --version
  accela-engine --health [--network] [--text]
  accela-engine list <zip> [--zip <zip>]
  accela-engine info <appid> [<appid> ...] [--appids a,b,c] [--timeout <s>]
  accela-engine download --zip <zip> --appid <id> --depot <d1,d2|all> --dest <dir> [options]
  accela-engine goldberg --apply|--remove --dir <game_dir> [--appid <id>]
  accela-engine steamless --dir <game_dir> [--exe <exe> ...]

Options accepted anywhere (parsed before argparse):
  --events-file <file>   append event lines (PHASE/LOG/PROGRESS/DONE/FAILED) to file
                         (also via $ACCELA_EVENTS_FILE)
  --args-file <file>     read newline-separated arguments from file (used by the
                         Android launcher to avoid quoting issues)

`list`, `info`, `--health` and `--version` print pure JSON to stdout.
`download`, `goldberg` and `steamless` print line events (see events.py) and end
with DONE <json> or FAILED <json>.
"""
import argparse
import json
import os
import shutil
import sys
import tempfile
import zipfile
import time
import traceback

from .version import ENGINE_NAME, ENGINE_VERSION, ENGINE_PROTOCOL
from .errors import EngineError, Cancelled, EXIT_OK, EXIT_RUNTIME
from .events import EventSink, json_dumps_pretty
from . import cancel, config, downloader, goldberg, healthcheck, hubcap, manifestinfo, pics, steamless

EVENT_COMMANDS = {"download", "goldberg", "steamless"}
HEADER_URL_TMPL = "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/%s/header.jpg"


class Parser(argparse.ArgumentParser):
    def error(self, message):
        raise EngineError("E_USAGE", message)


def _extract_opt(argv, name):
    """Remove an option (--name value or --name=value) from argv; return (value, rest)."""
    out = []
    value = None
    i = 0
    while i < len(argv):
        a = argv[i]
        if a == name:
            if i + 1 < len(argv):
                value = argv[i + 1]
                i += 2
                continue
            i += 1
            continue
        if a.startswith(name + "="):
            value = a[len(name) + 1:]
            i += 1
            continue
        out.append(a)
        i += 1
    return value, out


def _expand_args_file(argv):
    """Resolve --args-file (launcher path) into argv tokens."""
    value, rest = _extract_opt(argv, "--args-file")
    if value is None:
        return argv
    try:
        with open(value, "r", encoding="utf-8") as fh:
            content = fh.read()
    except OSError as exc:
        raise EngineError("E_USAGE", "Cannot read --args-file %s: %s" % (value, exc))
    extra = [ln for ln in content.split("\n") if ln != ""]
    return extra + rest


def _build_parser():
    p = Parser(
        prog="accela-engine",
        description="ACCELA embedded engine: Hubcap zip -> DepotDownloaderMod -> Steamless -> Goldberg",
        epilog="Events (stdout + --events-file): PHASE, LOG, PROGRESS, DONE, FAILED. "
               "list/info/--health/--version print pure JSON to stdout.",
    )
    common = argparse.ArgumentParser(add_help=False)
    common.add_argument("--events-file", default=None, help="append event lines to this file")
    common.add_argument("--args-file", default=None, help="read args from file (launcher internal)")

    sub = p.add_subparsers(dest="command")

    p_list = sub.add_parser("list", parents=[common], help="parse a Hubcap zip and print JSON")
    p_list.add_argument("zip", nargs="?", help="path to Hubcap zip")
    p_list.add_argument("--zip", dest="zip_opt", default=None, help="path to Hubcap zip")
    p_list.add_argument("--no-manifest-details", action="store_true",
                        help="skip manifest parsing (faster, no file counts)")

    p_info = sub.add_parser("info", parents=[common],
                            help="public Steam build/depot info (PICS, anonymous) as JSON")
    p_info.add_argument("appid", nargs="*", help="Steam appid(s)")
    p_info.add_argument("--appids", action="append", default=[], help="appids, comma separated")
    p_info.add_argument("--timeout", type=int, default=pics.DEFAULT_TIMEOUT,
                        help="seconds to wait for Steam (default %d)" % pics.DEFAULT_TIMEOUT)

    p_dl = sub.add_parser("download", parents=[common], help="download depots and post-process")
    p_dl.add_argument("--zip", required=False, default=None, help="Hubcap zip path (guest path)")
    p_dl.add_argument("--appid", default=None, help="Steam appid (optional; validated against LUA)")
    p_dl.add_argument("--depot", action="append", default=[], help="depot ids, comma separated, or 'all'")
    p_dl.add_argument("--dest", default=None,
                      help="destination game directory (default /sdcard/Games/Pc/<name>)")
    p_dl.add_argument("--game-name", default=None, help="override game name (for fallback dest)")
    p_dl.add_argument("--max-downloads", type=int, default=16,
                      help="concurrent chunks per depot (default 16)")
    p_dl.add_argument("--validate", dest="validate", action="store_true", default=True,
                      help="pass -validate to DepotDownloader (default on)")
    p_dl.add_argument("--no-validate", dest="validate", action="store_false",
                      help="do not pass -validate")
    p_dl.add_argument("--steamless", action="store_true", help="run Steamless after download")
    p_dl.add_argument("--no-steamless", action="store_true", help="(explicit) do not run Steamless")
    p_dl.add_argument("--apply-goldberg", "--goldberg", dest="apply_goldberg", action="store_true",
                      default=None, help="apply Goldberg after download (default: on)")
    p_dl.add_argument("--no-goldberg", dest="no_goldberg", action="store_true",
                      help="skip Goldberg after download")
    p_dl.add_argument("--filelist", default=None,
                      help="optional file list for partial download (testing/QA)")
    p_dl.add_argument("--exe", action="append", default=[],
                      help="restrict Steamless to these exe(s)")
    p_dl.add_argument("--max-exes", type=int, default=None,
                      help="limit number of exes processed by Steamless")
    p_dl.add_argument("--verify-files", action="store_true",
                      help="verify downloaded files SHA1 against manifest files after download")
    p_dl.add_argument("--keep-temp", action="store_true", help="keep temporary manifest/keys dir")
    p_dl.add_argument("--dry-run", action="store_true",
                      help="resolve plan and print DONE without downloading")
    p_dl.add_argument("--verbose", action="store_true", help="log more DepotDownloader output")

    p_gb = sub.add_parser("goldberg", parents=[common], help="apply/remove Goldberg in a game dir")
    p_gb.add_argument("--apply", action="store_true", help="apply Goldberg")
    p_gb.add_argument("--remove", action="store_true", help="remove Goldberg and restore originals")
    p_gb.add_argument("--action", choices=["apply", "remove"], default=None, help="explicit action")
    p_gb.add_argument("--dir", required=False, default=None, help="game directory")
    p_gb.add_argument("--appid", default=None, help="Steam appid (required for --apply)")
    p_gb.add_argument("--game-name", default=None, help="ignored (compat)")

    p_sl = sub.add_parser("steamless", parents=[common], help="run Steamless in a game dir")
    p_sl.add_argument("--dir", required=False, default=None, help="game directory")
    p_sl.add_argument("--exe", action="append", default=[],
                      help="specific .exe (path or name); repeatable")
    p_sl.add_argument("--max-exes", type=int, default=None, help="limit number of exes processed")
    return p


def _print_json(obj):
    sys.stdout.write(json_dumps_pretty(obj) + "\n")
    sys.stdout.flush()


def _elapsed_ms(t0):
    return int(round((time.monotonic() - t0) * 1000))


# ---------------------------------------------------------------------------
# commands
# ---------------------------------------------------------------------------
def cmd_version():
    _print_json({"name": ENGINE_NAME, "version": ENGINE_VERSION, "protocol": ENGINE_PROTOCOL})
    return EXIT_OK


def cmd_health(argv):
    parser = Parser(prog="accela-engine health")
    parser.add_argument("--network", action="store_true", help="also test DNS/TLS to Steam API")
    parser.add_argument("--text", action="store_true", help="human readable output instead of JSON")
    parser.add_argument("--json", action="store_true", help="(default) JSON output")
    args = parser.parse_args(argv)
    health = healthcheck.collect_health(with_network=args.network)
    if args.text:
        sys.stdout.write(healthcheck.format_health_text(health) + "\n")
    else:
        _print_json(health)
    sys.stdout.flush()
    return EXIT_OK if health["ok"] else EXIT_RUNTIME


def cmd_list(args):
    zip_path = args.zip or args.zip_opt
    if not zip_path:
        raise EngineError("E_USAGE", "list requires a zip path: accela-engine list <zip>")
    info = hubcap.load_zip(zip_path, parse_manifests=not args.no_manifest_details)
    listing = info.to_listing()
    listing["engine_version"] = ENGINE_VERSION
    listing["ok"] = True
    for w in info.warnings:
        sys.stderr.write("warning: %s\n" % w)
    _print_json(listing)
    return EXIT_OK


def cmd_info(args):
    appids = pics.parse_appids(list(args.appid) + list(args.appids))
    if not 5 <= args.timeout <= 180:
        raise EngineError("E_USAGE", "--timeout must be between 5 and 180")
    apps, errors = pics.query(
        appids, timeout=args.timeout, warn=lambda m: sys.stderr.write("warning: %s\n" % m),
    )
    _print_json({"engine_version": ENGINE_VERSION, "ok": True, "apps": apps, "errors": errors})
    return EXIT_OK


def _resolve_apply_goldberg(args):
    if getattr(args, "no_goldberg", False):
        return False
    if getattr(args, "apply_goldberg", None):
        return True
    return True  # default on (ACCELA "Goldberg automático"; app can pass --no-goldberg)


def _goldberg_result_summary(result):
    """Compact copy for DONE (drop nothing: dirs are small; keep interface counts)."""
    if result is None:
        return None
    return result


def _download_done_payload(plan, dl, goldberg_result, steamless_result, args, t0,
                           verify=None, dry_run=False):
    depots_out = []
    for d in dl["depots"]:
        depots_out.append(
            {
                "id": d["id"],
                "desc": d.get("desc"),
                "size": d.get("size"),
                "size_human": d.get("size_human"),
                "manifest": d.get("manifest"),
                "downloaded_bytes": d.get("downloaded_bytes"),
                "download_bytes": d.get("download_bytes"),
                "status": d.get("status"),
                "file_count": d.get("file_count"),
            }
        )
    final_bytes = dl.get("total_downloaded_bytes", 0)
    elapsed_ms = _elapsed_ms(t0)
    payload = {
        "ok": True,
        "type": "done",
        "command": "download",
        "engine_version": ENGINE_VERSION,
        "mode": config.mode(),
        "destination": plan["dest"],
        "dest": plan["dest"],
        "appid": plan["appid"],
        "game_name": plan["game_name"],
        "header_url": HEADER_URL_TMPL % plan["appid"],
        "buildid": plan.get("buildid"),
        "depots": depots_out,
        "manifests": plan["manifests"],
        "goldberg_applied": bool(goldberg_result and goldberg_result.get("applied")),
        "goldberg": goldberg_result,
        "steamless_applied": bool(
            steamless_result and steamless_result.get("status") == "unpacked"
        ),
        "steamless": steamless_result,
        "final_bytes": final_bytes,
        "total_downloaded_bytes": dl.get("total_downloaded_bytes", 0),
        "total_download_bytes": dl.get("total_download_bytes", 0),
        "total_size_bytes": dl.get("total_size_bytes", 0),
        "download_duration_s": dl.get("duration_s"),
        "elapsed_ms": elapsed_ms,
        "duration_s": round(elapsed_ms / 1000.0, 2),
        "validate": bool(getattr(args, "validate", True)),
        "verify": verify if verify is not None else dl.get("verify"),
        "warnings": plan.get("warnings", []),
    }
    return payload


def _run_verify(plan, info, args, sink):
    """QA helper: verify downloaded files against manifest sha_content (--verify-files)."""
    wanted = None
    if args.filelist:
        try:
            with open(args.filelist, "r", encoding="utf-8", errors="replace") as fh:
                wanted = [ln.strip() for ln in fh if ln.strip()]
        except OSError as exc:
            raise EngineError("E_USAGE", "Cannot read --filelist: %s" % exc)
    tmpdir = tempfile.mkdtemp(prefix="accela-verify-", dir=config.tmp_dir())
    verify = {}
    try:
        with zipfile.ZipFile(info.zip_path, "r") as zf:
            for d in plan["depots"]:
                did = d["id"]
                entry = d.get("entry")
                mpath = os.path.join(tmpdir, "%s.manifest" % did)
                if not entry:
                    verify[did] = {"error": "manifest entry missing"}
                    continue
                with open(mpath, "wb") as fh:
                    fh.write(zf.read(entry))
                try:
                    v = manifestinfo.verify_directory(mpath, plan["dest"], filelist=wanted)
                except Exception as exc:  # noqa: BLE001
                    v = {"error": str(exc)}
                verify[did] = {
                    "checked": v.get("checked"),
                    "ok": v.get("ok"),
                    "mismatched": v.get("mismatched"),
                    "total_manifest_files": v.get("total_manifest_files"),
                }
                ok = bool(v.get("ok")) and not v.get("mismatched")
                sink.log(
                    "verify depot %s: checked=%s ok=%s mismatched=%d"
                    % (did, v.get("checked"), v.get("ok"), len(v.get("mismatched") or [])),
                    module="core.verify", level="OK" if ok else "WARN",
                )
    finally:
        shutil.rmtree(tmpdir, ignore_errors=True)
    return verify


def cmd_download(args, sink):
    t0 = time.monotonic()
    if not args.zip:
        raise EngineError("E_USAGE", "download requires --zip <zip>")
    if not args.depot:
        raise EngineError("E_USAGE", "download requires --depot <id[,id...]|all>")
    if args.max_downloads < 1 or args.max_downloads > 64:
        raise EngineError("E_USAGE", "--max-downloads must be between 1 and 64")
    if args.filelist and not os.path.isfile(args.filelist):
        raise EngineError("E_USAGE", "--filelist not found: %s" % args.filelist)

    sink.phase("LENDO_ZIP")
    sink.log("Lendo zip: %s" % args.zip, module="core.zip", level="INFO")
    info = hubcap.load_zip(args.zip, parse_manifests=False, sink=sink)
    plan = hubcap.build_download_plan(
        info, appid=args.appid, depots_arg=args.depot, dest_arg=args.dest,
        game_name_override=args.game_name,
    )
    for w in plan.get("warnings", []):
        sink.log("WARNING: " + w, module="core.zip", level="WARN")
    do_goldberg = _resolve_apply_goldberg(args)
    do_steamless = bool(args.steamless) and not bool(args.no_steamless)

    sink.log(
        "LUA lido · appid %s · %s · %d depot(s) selecionado(s) · goldberg=%s steamless=%s validate=%s"
        % (plan["appid"], plan["game_name"], len(plan["depots"]), do_goldberg,
           do_steamless, args.validate),
        module="core.zip", level="OK",
    )
    sink.log(
        "Destino: %s ; depots: %s"
        % (plan["dest"], ",".join(d["id"] for d in plan["depots"])),
        module="core.zip", level="INFO",
    )

    if args.dry_run:
        dl = {
            "depots": [
                {"id": d["id"], "desc": d["desc"], "manifest": d["manifest"],
                 "size": d["size"], "size_human": hubcap.human_size(d["size"]),
                 "downloaded_bytes": 0, "download_bytes": 0, "status": "dry_run"}
                for d in plan["depots"]
            ],
            "total_downloaded_bytes": 0, "total_download_bytes": 0,
            "total_size_bytes": sum(d["size"] or 0 for d in plan["depots"]),
            "duration_s": 0.0, "verify": None,
        }
        sink.phase("FINALIZANDO")
        sink.phase("CONCLUIDO")
        done = _download_done_payload(plan, dl, None, None, args, t0, verify=None, dry_run=True)
        done["dry_run"] = True
        done["goldberg_requested"] = do_goldberg
        done["steamless_requested"] = do_steamless
        sink.done(done)
        return EXIT_OK

    dl = downloader.run_download(plan, info, sink, args)
    download_summary = {
        "destination": plan["dest"],
        "depots": dl["depots"],
        "total_downloaded_bytes": dl["total_downloaded_bytes"],
        "final_bytes": dl["total_downloaded_bytes"],
        "manifests": plan["manifests"],
        "appid": plan["appid"],
        "game_name": plan["game_name"],
    }

    steamless_result = None
    if do_steamless:
        sink.phase("STEAMLESS")
        steamless_result = steamless.process_game_steamless(
            plan["dest"], config.dotnet_path(), config.steamless_dir(),
            env=config.child_env(), sink=sink, exe_filter=args.exe or None,
            max_exes=args.max_exes,
        )
        if steamless_result.get("status") == "failed":
            exc = EngineError(
                "E_STEAMLESS",
                "Steamless failed for all candidate executables in %s" % plan["dest"],
                {"download": download_summary, "steamless": steamless_result,
                 "elapsed_ms": _elapsed_ms(t0)},
            )
            raise exc

    goldberg_result = None
    if do_goldberg:
        sink.phase("GOLDBERG")
        try:
            goldberg_result = goldberg.apply_goldberg(
                plan["dest"], plan["appid"], config.goldberg_dir(), sink=sink,
                refresh_originals=True,
            )
        except EngineError as exc:
            exc.details = dict(exc.details or {})
            exc.details["download"] = download_summary
            exc.details["steamless"] = steamless_result
            exc.details["elapsed_ms"] = _elapsed_ms(t0)
            raise
        if goldberg_result.get("applied"):
            sink.log("Goldberg applied to %d dir(s)" % len(goldberg_result.get("dirs", [])),
                     module="core.goldberg", level="OK")
        else:
            sink.log("Goldberg: no steam_api files found in %s; skipped (%s)"
                     % (plan["dest"], goldberg_result.get("reason")),
                     module="core.goldberg", level="INFO")

    sink.phase("FINALIZANDO")
    verify = None
    if args.verify_files:
        verify = _run_verify(plan, info, args, sink)
    done = _download_done_payload(plan, dl, goldberg_result, steamless_result, args, t0, verify=verify)
    sink.phase("CONCLUIDO")
    sink.done(done)
    return EXIT_OK


def cmd_goldberg(args, sink):
    t0 = time.monotonic()
    action = args.action
    if args.apply:
        action = "apply"
    if args.remove:
        if action == "apply" and not args.apply:
            action = "remove"
        elif action == "apply":
            raise EngineError("E_USAGE", "--apply and --remove are mutually exclusive")
        else:
            action = "remove"
    if action is None:
        raise EngineError("E_USAGE", "goldberg requires --apply or --remove")
    if not args.dir:
        raise EngineError("E_USAGE", "goldberg requires --dir <game_dir>")
    if not os.path.isdir(args.dir):
        raise EngineError("E_GOLDBERG", "Game directory not found: %s" % args.dir, {"dir": args.dir})
    if action == "apply" and not args.appid:
        raise EngineError("E_USAGE", "goldberg --apply requires --appid <id>")

    sink.phase("GOLDBERG", action=action)
    if action == "apply":
        sink.log("Applying Goldberg to %s (appid %s)" % (args.dir, args.appid),
                 module="core.goldberg", level="INFO")
        result = goldberg.apply_goldberg(args.dir, str(args.appid), config.goldberg_dir(), sink=sink)
        if not result.get("applied"):
            sink.log("No steam_api files found in %s; nothing to do" % args.dir,
                     module="core.goldberg", level="INFO")
        done = {
            "ok": True, "type": "done", "command": "goldberg", "action": "apply",
            "destination": args.dir, "dir": args.dir, "appid": str(args.appid),
            "goldberg_applied": bool(result.get("applied")),
            "result": result, "engine_version": ENGINE_VERSION,
            "elapsed_ms": _elapsed_ms(t0),
        }
    else:
        sink.log("Removing Goldberg from %s" % args.dir, module="core.goldberg", level="INFO")
        result = goldberg.remove_goldberg(args.dir, config.goldberg_dir(), sink=sink)
        if not result.get("removed"):
            sink.log("No .valve backups found in %s; nothing to restore" % args.dir,
                     module="core.goldberg", level="INFO")
        done = {
            "ok": True, "type": "done", "command": "goldberg", "action": "remove",
            "destination": args.dir, "dir": args.dir,
            "goldberg_applied": False, "goldberg_removed": bool(result.get("removed")),
            "result": result, "engine_version": ENGINE_VERSION,
            "elapsed_ms": _elapsed_ms(t0),
        }
    sink.phase("FINALIZANDO")
    sink.phase("CONCLUIDO")
    sink.done(done)
    return EXIT_OK


def cmd_steamless(args, sink):
    t0 = time.monotonic()
    if not args.dir:
        raise EngineError("E_USAGE", "steamless requires --dir <game_dir>")
    if not os.path.isdir(args.dir):
        raise EngineError("E_STEAMLESS", "Game directory not found: %s" % args.dir, {"dir": args.dir})
    sink.phase("STEAMLESS")
    result = steamless.process_game_steamless(
        args.dir, config.dotnet_path(), config.steamless_dir(),
        env=config.child_env(), sink=sink, exe_filter=args.exe or None,
        max_exes=args.max_exes,
    )
    if result.get("status") == "failed":
        raise EngineError(
            "E_STEAMLESS", "Steamless failed for all candidate executables in %s" % args.dir,
            {"steamless": result, "elapsed_ms": _elapsed_ms(t0)},
        )
    sink.phase("FINALIZANDO")
    sink.phase("CONCLUIDO")
    sink.done(
        {
            "ok": True, "type": "done", "command": "steamless",
            "destination": args.dir, "dir": args.dir,
            "steamless_applied": result.get("status") == "unpacked",
            "result": result, "engine_version": ENGINE_VERSION,
            "elapsed_ms": _elapsed_ms(t0),
        }
    )
    return EXIT_OK


# ---------------------------------------------------------------------------
# entry point
# ---------------------------------------------------------------------------
def main(argv=None):
    if argv is None:
        argv = sys.argv[1:]
    t_start = time.monotonic()
    try:
        argv = _expand_args_file(argv)
    except EngineError as exc:
        sys.stdout.write("FAILED " + json.dumps(
            {"code": exc.code, "title": "Parâmetros inválidos", "message": exc.message,
             "details": exc.details}, ensure_ascii=False) + "\n")
        sys.stdout.flush()
        return exc.exit_code

    events_file, argv = _extract_opt(argv, "--events-file")
    if events_file is None:
        events_file = os.environ.get("ACCELA_EVENTS_FILE") or None

    if not argv or argv[0] in ("-h", "--help"):
        _build_parser().print_help()
        return EXIT_OK

    cmd = argv[0]
    event_mode = cmd in EVENT_COMMANDS
    sink = EventSink(events_file=events_file) if event_mode else None

    try:
        if cmd in ("--version", "-V", "version"):
            return cmd_version()
        if cmd in ("--health", "health"):
            return cmd_health(argv[1:])
        parser = _build_parser()
        args = parser.parse_args(argv)
        if args.command == "list":
            return cmd_list(args)
        cancel.install()
        if args.command == "info":
            return cmd_info(args)
        if args.command == "download":
            return cmd_download(args, sink)
        if args.command == "goldberg":
            return cmd_goldberg(args, sink)
        if args.command == "steamless":
            return cmd_steamless(args, sink)
        raise EngineError("E_USAGE", "unknown command: %s" % cmd)
    except Cancelled:
        elapsed = _elapsed_ms(t_start)
        if sink is not None:
            sink.failed("E_CANCELLED", "cancelled by signal", details={}, elapsed_ms=elapsed)
        else:
            _print_json({"ok": False, "error": {"code": "E_CANCELLED", "title": "Tarefa cancelada",
                                                "message": "cancelled by signal"},
                         "engine_version": ENGINE_VERSION})
        return 130
    except EngineError as exc:
        elapsed = _elapsed_ms(t_start)
        details = dict(exc.details or {})
        details.setdefault("elapsed_ms", elapsed)
        if sink is not None:
            sink.failed(exc.code, exc.message, details=details, elapsed_ms=elapsed)
        else:
            _print_json({"ok": False, "error": {
                "code": exc.code, "message": exc.message, "details": exc.details},
                "engine_version": ENGINE_VERSION})
        return exc.exit_code
    except KeyboardInterrupt:
        elapsed = _elapsed_ms(t_start)
        if sink is not None:
            sink.failed("E_CANCELLED", "interrupted", details={}, elapsed_ms=elapsed)
        return 130
    except BrokenPipeError:
        return EXIT_OK
    except Exception as exc:  # noqa: BLE001
        traceback.print_exc(file=sys.stderr)
        elapsed = _elapsed_ms(t_start)
        details = {"type": type(exc).__name__, "traceback": traceback.format_exc()[-2000:]}
        if sink is not None:
            sink.failed("E_INTERNAL", str(exc), details=details, elapsed_ms=elapsed)
        else:
            _print_json({"ok": False, "error": {"code": "E_INTERNAL", "message": str(exc),
                                                "details": details},
                         "engine_version": ENGINE_VERSION})
        return EXIT_RUNTIME
    finally:
        if sink is not None:
            sink.close()


if __name__ == "__main__":
    sys.exit(main())
