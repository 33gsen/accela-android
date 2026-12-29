"""DepotDownloaderMod (.NET 9) orchestration with byte-weighted progress.

For each selected depot (sequentially, like ACCELA desktop):
  dotnet DepotDownloader.dll -app <appid> -depot <id> -manifest <mid>
      -manifestfile <file> -depotkeys <file> -max-downloads <N> -dir <dest>
      [-validate] [-filelist <file>]

Progress is computed from the per-file percentage lines printed by
DepotDownloader, weighted by each file's uncompressed size from the manifest
(so overall % is real byte progress, not file count). Sizes come from the
manifest; the LUA setManifestid size is used for display/aggregation.
"""
import os
import re
import select
import shutil
import signal
import subprocess
import tempfile
import time
import zipfile

from .errors import EngineError, Cancelled
from . import cancel, config, hubcap, manifestinfo

PCT_RE = re.compile(r"^\s*(\d{1,3}(?:\.\d+)?)%\s+(.+?)\s*$")
DEPOT_DONE_RE = re.compile(
    r"Depot\s+(\d+)\s*-\s*Downloaded\s+(\d+)\s+bytes\s*\((\d+)\s+bytes uncompressed\)"
)
TOTAL_DONE_RE = re.compile(
    r"Total downloaded:\s*(\d+)\s+bytes\s*\((\d+)\s+bytes uncompressed\)"
)
ERROR_HINTS = (
    "error:", "failed", "encountered", "unable", "could not", "aborting",
    "no manifest request code", "missing public subsection", "invalid depot key",
)

# Why DepotDownloader stopped. It only handles its own errors (exit 1); anything else is rethrown and
# .NET aborts, so very different problems all end as exit code -6 (SIGABRT). First match wins.
CAUSES = (
    ("space", re.compile(r"no space left on device|not enough space|disk full", re.I)),
    ("locked", re.compile(r"being used by another process", re.I)),
    ("denied", re.compile(r"access to the path .* is denied|permission denied|read-only file system", re.I)),
    # .DepotDownloader/depot.config was cut short (killed or disk full while saving it).
    ("state", re.compile(r"\bDepotConfigStore\.LoadFromFile\b")),
    ("refused", re.compile(r"encountered 40[13] for|no valid depot key", re.I)),
    # It already tried ten times by itself before saying this.
    ("offline", re.compile(r"InitializeSteam failed|unable to get steam3 credentials", re.I)),
    # The session dropped between two requests: this one gives up at once, without trying again.
    ("connection", re.compile(
        r"AsyncJobFailedException|failed to retrieve any download servers|a task was canceled"
        r"|SocketException|HttpRequestException|WebSocketException", re.I)),
)
UNHANDLED_RE = re.compile(r"unhandled exception", re.I)
# Seconds to wait before each new try. What is already on disk is validated and kept.
RETRY_DELAYS = {"connection": (3, 10), "locked": (3, 6), "state": (0,), "crash": (2,)}
SPACE_MARGIN = 64 * 1024 * 1024


def failure_cause(output, rc):
    """(cause, line that says it) for a failed run. `cause` is a CAUSES key, "crash" or None."""
    for cause, pattern in CAUSES:
        for line in output:
            if pattern.search(line):
                said = next((ln for ln in output if UNHANDLED_RE.search(ln)), line)
                return cause, said.strip()
    for line in output:
        if UNHANDLED_RE.search(line):
            return None, line.strip()
    # SIGABRT/SIGSEGV/SIGBUS/SIGILL without a managed error: the runtime itself went down.
    if rc in (-signal.SIGABRT, -signal.SIGSEGV, -signal.SIGBUS, -signal.SIGILL):
        return "crash", None
    for line in reversed(output[-15:]):
        if any(h in line.lower() for h in ERROR_HINTS):
            return None, line.strip()
    return None, None


def retry_delay(cause, attempt):
    """Seconds before try number `attempt` + 1, or None when trying again can't help."""
    delays = RETRY_DELAYS.get(cause, ())
    return delays[attempt - 1] if attempt <= len(delays) else None


def missing_space(dest, plan, depot_data):
    """Bytes that still have to be freed in `dest`, or 0. Files already written there count."""
    files = {}
    for d in plan["depots"]:
        dd = depot_data[d["id"]]
        if dd["names_encrypted"] and _has_files(dest):
            return 0  # can't tell what is already there
        files.update({dd["names"][key]: size for key, size in dd["sizes"].items()})
    need = 0
    for name, size in files.items():
        try:
            # Files are pre-allocated sparse: the length says nothing about what is written.
            have = os.stat(os.path.join(dest, name)).st_blocks * 512
        except OSError:
            have = 0
        need += max(0, size - have)
    if need <= 0:
        return 0
    try:
        st = os.statvfs(dest)
    except OSError:
        return 0
    return max(0, need + SPACE_MARGIN - st.f_bavail * st.f_frsize)


def _has_files(dest):
    return any(files for _, _, files in os.walk(dest))


def _drop_downloader_state(dest):
    """Only speeds up a later run; the manifest is always passed and every file is validated."""
    try:
        os.unlink(os.path.join(dest, ".DepotDownloader", "depot.config"))
    except OSError:
        pass


def _norm_path(s):
    return s.replace("\\", "/").strip().lower()


def _make_workdir():
    base = config.tmp_dir()
    try:
        os.makedirs(base, exist_ok=True)
        return tempfile.mkdtemp(prefix="accela-dl-", dir=base)
    except OSError:
        return tempfile.mkdtemp(prefix="accela-dl-")


def _load_filelist(filelist_path):
    try:
        with open(filelist_path, "r", encoding="utf-8", errors="replace") as fh:
            return [ln.strip() for ln in fh if ln.strip()]
    except OSError as exc:
        raise EngineError("E_USAGE", "Cannot read --filelist %s: %s" % (filelist_path, exc))


def prepare_workdir(plan, info, zip_path, filelist_path=None, keep_temp=False):
    """Extract selected manifests + write depotkeys file into a temp workdir."""
    workdir = _make_workdir()
    manifests_dir = os.path.join(workdir, "manifests")
    os.makedirs(manifests_dir, exist_ok=True)
    keys_path = os.path.join(workdir, "depotkeys.vdf")
    with open(keys_path, "w", encoding="utf-8") as fh:
        for d in plan["depots"]:
            fh.write("%s;%s\n" % (d["id"], d["key"]))

    wanted = None
    if filelist_path:
        lines = _load_filelist(filelist_path)
        wanted = {_norm_path(x) for x in lines}

    depot_data = {}
    try:
        with zipfile.ZipFile(zip_path, "r") as zf:
            for d in plan["depots"]:
                entry = d.get("entry")
                if not entry:
                    raise EngineError(
                        "E_DEPOT", "Manifest entry missing for depot %s" % d["id"],
                        {"depot": d["id"]},
                    )
                blob = zf.read(entry)
                basename = d.get("manifest_file") or os.path.basename(entry)
                mpath = os.path.join(manifests_dir, basename)
                with open(mpath, "wb") as fh:
                    fh.write(blob)
                files, meta = manifestinfo.parse_manifest_bytes(blob)
                all_sizes = {}
                names = {}
                for f in files:
                    if f["is_dir"]:
                        continue
                    key = _norm_path(f["name"])
                    all_sizes[key] = f["size"]
                    names[key] = f["name"].replace("\\", "/").strip()
                if wanted is not None:
                    sel_sizes = {k: v for k, v in all_sizes.items() if k in wanted}
                    if not sel_sizes:
                        # filelist entries may not match manifest exactly; keep full map
                        sel_sizes = all_sizes
                else:
                    sel_sizes = all_sizes
                total = sum(sel_sizes.values())
                total_all = sum(all_sizes.values())
                depot_data[d["id"]] = {
                    "manifest_path": mpath,
                    "sizes": sel_sizes,
                    "names": names,
                    "names_encrypted": meta["names_encrypted"],
                    "total": total,
                    "total_all": total_all,
                    "meta": meta,
                    "filelist_applied": wanted is not None and total < total_all,
                }
    except EngineError:
        if not keep_temp:
            shutil.rmtree(workdir, ignore_errors=True)
        raise
    except (OSError, KeyError, zipfile.BadZipFile) as exc:
        if not keep_temp:
            shutil.rmtree(workdir, ignore_errors=True)
        raise EngineError("E_DEPOT", "Failed to extract manifests from zip: %s" % exc)
    raw_filelist = None
    if filelist_path:
        raw_filelist = _load_filelist(filelist_path)
    return workdir, keys_path, depot_data, raw_filelist


def build_command(plan, depot, manifest_path, keys_path, dest, max_downloads=16,
                  validate=True, filelist_path=None):
    cmd = [
        config.dotnet_path(),
        config.depotdownloader_dll(),
        "-app", str(plan["appid"]),
        "-depot", str(depot["id"]),
        "-manifest", str(depot["manifest"]),
        "-manifestfile", manifest_path,
        "-depotkeys", keys_path,
        "-max-downloads", str(max_downloads),
        "-dir", dest,
    ]
    if validate:
        cmd.append("-validate")
    if filelist_path:
        cmd += ["-filelist", filelist_path]
    return cmd


def _kill_process(proc):
    if proc is None or proc.poll() is not None:
        return
    try:
        os.killpg(proc.pid, signal.SIGTERM)
    except OSError:
        try:
            proc.terminate()
        except OSError:
            pass
    try:
        proc.wait(timeout=4)
    except Exception:
        try:
            os.killpg(proc.pid, signal.SIGKILL)
        except OSError:
            try:
                proc.kill()
            except OSError:
                pass
        try:
            proc.wait(timeout=4)
        except Exception:
            pass


def _run_process(cmd, env, handle_line, sink):
    """Run DepotDownloader, feeding each output line to `handle_line`. Returns its exit code."""
    proc = subprocess.Popen(
        cmd,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        stdin=subprocess.DEVNULL,
        bufsize=0,
        env=env,
        start_new_session=True,
    )
    fd = proc.stdout.fileno()
    buf = b""
    try:
        while True:
            _check_cancelled(sink)
            r, _, _ = select.select([fd], [], [], 0.2)
            if not r:
                if proc.poll() is not None:
                    # drain
                    while True:
                        chunk = os.read(fd, 65536)
                        if not chunk:
                            break
                        buf += chunk
                    break
                continue
            chunk = os.read(fd, 4096)
            if not chunk:
                break
            buf += chunk
            while True:
                idxs = [i for i in (buf.find(b"\n"), buf.find(b"\r")) if i >= 0]
                if not idxs:
                    break
                pos = min(idxs)
                line = buf[:pos]
                buf = buf[pos + 1:]
                if line:
                    handle_line(line.decode("utf-8", "replace"))
            if len(buf) > 65536:
                handle_line(buf.decode("utf-8", "replace"))
                buf = b""
        if buf:
            handle_line(buf.decode("utf-8", "replace"))
        return proc.wait()
    finally:
        # Whatever stopped us, the downloader never outlives this call.
        _kill_process(proc)
        try:
            proc.stdout.close()
        except OSError:
            pass


def _check_cancelled(sink):
    if sink.reader_gone():
        cancel.request()
    if cancel.requested():
        raise Cancelled()


def _pause(seconds, sink):
    until = time.monotonic() + seconds
    while time.monotonic() < until:
        _check_cancelled(sink)
        time.sleep(0.2)


def run_download(plan, info, sink, args):
    """Run all depot downloads. Returns result dict (raises EngineError/Cancelled)."""
    t0 = time.monotonic()
    zip_path = info.zip_path
    dest = plan["dest"]
    try:
        os.makedirs(dest, exist_ok=True)
    except OSError as exc:
        raise EngineError(
            "E_DOWNLOAD", "Cannot create destination %s: %s" % (dest, exc), {"dest": dest}
        )

    workdir, keys_path, depot_data, raw_filelist = prepare_workdir(
        plan, info, zip_path, filelist_path=args.filelist, keep_temp=args.keep_temp
    )
    env = config.child_env()
    total_all = sum(depot_data[d["id"]]["total"] or (d.get("size") or 0) for d in plan["depots"])
    if total_all <= 0:
        total_all = sum(depot_data[d["id"]]["total_all"] for d in plan["depots"])

    results = []
    done_prev = 0
    last_emit = 0.0
    started = time.monotonic()

    try:
        missing = missing_space(dest, plan, depot_data)
        if missing > 0:
            raise EngineError(
                "E_DOWNLOAD", "Not enough space in %s: %s more needed" % (dest, hubcap.human_size(missing)),
                {"cause": "space", "missing_bytes": missing, "dest": dest},
            )
        for idx, depot in enumerate(plan["depots"]):
            did = depot["id"]
            dd = depot_data[did]
            cmd = build_command(
                plan, depot, dd["manifest_path"], keys_path, dest,
                max_downloads=args.max_downloads, validate=getattr(args, "validate", True),
                filelist_path=args.filelist,
            )
            depot_total = dd["total"] or dd["total_all"]
            size_label = hubcap.human_size(depot_total) or "?"
            n_depots = len(plan["depots"])
            sink.phase("BAIXANDO", depot=did, index=idx + 1, total=n_depots)
            sink.log(
                "--- Starting download for depot %s (%d/%d) [Size: %s] ---"
                % (did, idx + 1, n_depots, size_label),
                module="core.depot", level="INFO",
            )
            if args.verbose:
                sink.log("CMD: " + " ".join(cmd), module="core.depot", level="DEBUG")
            base_pct = (done_prev / total_all * 100.0) if total_all > 0 else (
                idx / max(1, n_depots) * 100.0
            )
            sink.progress(
                base_pct, force=True, bytes_done=int(done_prev), bytes_total=int(total_all),
                speed=0, detail="depot_%s" % did, depots_done=idx, depots_total=n_depots,
            )

            file_pct = {}
            depot_done = 0.0
            last_depot_pct = 0.0
            output_tail = []
            downloaded_compressed = None
            downloaded_uncompressed = None

            def handle_line(line):
                nonlocal depot_done, last_depot_pct, downloaded_compressed, downloaded_uncompressed, last_emit
                line = line.rstrip("\r\n")
                if not line.strip():
                    return
                if len(output_tail) >= 200:
                    output_tail.pop(0)
                output_tail.append(line)
                m = PCT_RE.match(line)
                if m:
                    pct = float(m.group(1))
                    raw_path = m.group(2).strip()
                    rel = raw_path
                    prefix = dest.rstrip("/") + "/"
                    if rel.startswith(prefix):
                        rel = rel[len(prefix):]
                    else:
                        rel = rel.lstrip("/")
                    key = _norm_path(rel)
                    if key in dd["sizes"]:
                        old = file_pct.get(key, 0.0)
                        if pct > old:
                            file_pct[key] = pct
                        if dd["total"] > 0:
                            depot_done = sum(
                                dd["sizes"][k] * (p / 100.0) for k, p in file_pct.items()
                            )
                            depot_done = min(depot_done, dd["total"])
                            last_depot_pct = depot_done / dd["total"] * 100.0
                    else:
                        # unknown path (e.g. manifest mismatch): fall back to max pct seen
                        last_depot_pct = max(last_depot_pct, pct)
                    if total_all > 0:
                        overall = (done_prev + depot_done) / total_all * 100.0
                    else:
                        overall = (idx + last_depot_pct / 100.0) / max(1, n_depots) * 100.0
                    now = time.monotonic()
                    elapsed = max(0.05, now - started)
                    bytes_done = done_prev + depot_done
                    speed = int(bytes_done / elapsed) if bytes_done else 0
                    overall = min(99.0, overall)
                    if int(overall) > sink.last_progress_pct or (now - last_emit) > 0.75:
                        last_emit = now
                        sink.progress(
                            overall, bytes_done=int(bytes_done), bytes_total=int(total_all),
                            speed=speed, detail="depot_%s" % did,
                            depots_done=idx, depots_total=n_depots,
                        )
                    return

                dm = DEPOT_DONE_RE.search(line)
                if dm:
                    downloaded_compressed = int(dm.group(2))
                    downloaded_uncompressed = int(dm.group(3))
                    sink.log(line.strip(), module="core.depot", level="INFO")
                    return
                tm = TOTAL_DONE_RE.search(line)
                if tm:
                    sink.log(line.strip(), module="core.depot", level="INFO")
                    return
                low = line.lower()
                if any(h in low for h in ERROR_HINTS) or line.startswith("Error"):
                    sink.log(line.strip(), module="core.depot", level="ERROR")
                elif re.match(r"^\s*(Connecting|Logging|Using|Got |Processing|Manifest|Downloading|Pre-allocating|Disconnected|Already)", line):
                    sink.log(line.strip(), module="core.depot", level="INFO")
                elif args.verbose:
                    sink.log(line.strip(), module="core.depot", level="DEBUG")

            attempt = 1
            while True:
                rc = _run_process(cmd, env, handle_line, sink)
                if rc == 0:
                    break
                cause, reason = failure_cause(output_tail, rc)
                delay = retry_delay(cause, attempt)
                if delay is None:
                    msg = "DepotDownloader failed for depot %s (exit code %d)" % (did, rc)
                    if reason:
                        msg = "%s: %s" % (msg, reason)
                    raise EngineError(
                        "E_DOWNLOAD", msg,
                        {"depot": did, "exit_code": rc, "cause": cause, "attempts": attempt,
                         "output_tail": output_tail[-15:], "dest": dest},
                    )
                attempt += 1
                sink.log(
                    "Depot %s stopped (%s, exit code %d). Trying again (#%d)" % (did, cause, rc, attempt),
                    module="core.depot", level="WARN",
                )
                if cause == "state":
                    _drop_downloader_state(dest)
                _pause(delay, sink)
                output_tail.clear()
                file_pct.clear()
                depot_done = 0.0

            # done with this depot
            if downloaded_uncompressed is None:
                downloaded_uncompressed = int(depot_total)
            if downloaded_compressed is None:
                downloaded_compressed = 0
            done_prev += depot_total
            depot_pct = 100.0
            overall = (done_prev / total_all * 100.0) if total_all > 0 else (
                (idx + 1) / max(1, len(plan["depots"])) * 100.0
            )
            sink.progress(
                overall, force=True, bytes_done=int(done_prev), bytes_total=int(total_all),
                speed=int(done_prev / max(0.05, time.monotonic() - started)),
                detail="depot_%s" % did, depots_done=idx + 1, depots_total=n_depots,
            )
            results.append(
                {
                    "id": did,
                    "desc": depot.get("desc"),
                    "manifest": depot["manifest"],
                    "size": depot_total,
                    "size_human": hubcap.human_size(depot_total),
                    "downloaded_bytes": downloaded_uncompressed,
                    "download_bytes": downloaded_compressed,
                    "exit_code": 0,
                    "status": "ok",
                    "file_count": dd["meta"].get("file_count"),
                }
            )
            sink.log(
                "Depot %s complete: %s downloaded (%s on disk), manifest %s"
                % (did, hubcap.human_size(downloaded_uncompressed),
                   hubcap.human_size(downloaded_uncompressed), depot["manifest"]),
                module="core.depot", level="OK",
            )

        total_downloaded = sum(r["downloaded_bytes"] for r in results)
        total_download_bytes = sum(r["download_bytes"] for r in results)
        sink.progress(
            100, force=True, bytes_done=int(total_downloaded), bytes_total=int(total_downloaded),
            speed=int(total_downloaded / max(0.05, time.monotonic() - started)),
            detail="download_complete", depots_done=len(results), depots_total=len(results),
        )

        return {
            "depots": results,
            "total_downloaded_bytes": total_downloaded,
            "total_download_bytes": total_download_bytes,
            "total_size_bytes": sum(r["size"] for r in results),
            "duration_s": round(time.monotonic() - t0, 2),
            "workdir": workdir if args.keep_temp else None,
            "verify": None,
        }
    finally:
        if not args.keep_temp:
            shutil.rmtree(workdir, ignore_errors=True)
