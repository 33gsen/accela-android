"""Steamless integration (port of ACCELA desktop core/tasks/steamless_task.py).

Steamless CLI (.NET, runs on linux-arm64 under .NET 9) is invoked per candidate
.exe with:  dotnet Steamless.CLI.dll -f <exe> --quiet --realign
Exit codes (Steamless convention, used by ACCELA):
  0 = SteamStub unpacked (DRM removed in place)
  1 = no Steam DRM detected (normal, NOT an error)
  >1 = hard error

ACCELA's executable discovery/skip/priority heuristics are reproduced so the
same main executable is selected.
"""
import os
import re
import subprocess

from .errors import EngineError

SKIP_DIRS = {".depotdownloader", ".accela", "steam_settings"}

SKIP_PATTERNS = [
    r"^unins.*\.exe$",  # uninstallers
    r"^setup.*\.exe$",  # installers
    r"^config.*\.exe$",  # configuration tools
    r"^launcher.*\.exe$",  # launchers (usually not the main game)
    r"^updater.*\.exe$",  # updaters
    r"^patch.*\.exe$",  # patches
    r"^redist.*\.exe$",  # redistributables
    r"^vcredist.*\.exe$",  # Visual C++ redistributables
    r"^dxsetup.*\.exe$",  # DirectX setup
    r"^physx.*\.exe$",  # PhysX installers
    r".*crash.*\.exe$",  # crash handlers
    r".*handler.*\.exe$",  # handlers
    r"^unity.*\.exe$",  # Unity crash handlers and utilities
    r".*unity.*\.exe$",  # Unity-related utilities
    r".*\.original\.exe$",  # Steamless backup files
]

MAIN_EXE_PATTERNS = ["game.exe", "main.exe", "play.exe", "start.exe"]


def _should_skip_exe(filename, full_path=None):
    low = filename.lower()
    for pat in SKIP_PATTERNS:
        if re.match(pat, low):
            return True
    try:
        path = full_path if full_path else filename
        if os.path.getsize(path) < 100 * 1024:
            return True
    except OSError:
        if full_path is None:
            return True
        return False
    return False


def _priority(filename, game_name, file_size):
    low = filename.lower()
    gname = (game_name or "").lower()
    clean = "".join(c for c in gname if c.isalnum())
    with_spaces = gname.replace(" ", "")
    priority = 0
    if clean and low.startswith(clean):
        priority += 100
    elif with_spaces and low.startswith(with_spaces):
        priority += 90
    elif clean and clean in low:
        priority += 80
    elif with_spaces and with_spaces in low:
        priority += 70
    if low in MAIN_EXE_PATTERNS:
        priority += 50
    if file_size > 50 * 1024 * 1024:
        priority += 30
    elif file_size > 10 * 1024 * 1024:
        priority += 20
    elif file_size > 5 * 1024 * 1024:
        priority += 10
    if any(w in low for w in ["editor", "tool", "config", "settings"]):
        priority -= 20
    if any(w in low for w in ["crash", "handler", "debug", "unitycrash"]):
        priority -= 50
    if any(w in low for w in ["unityplayer", "unity crash", "crash handler"]):
        priority -= 100
    return max(0, priority)


def find_game_executables(game_dir):
    """Return candidate exes sorted by descending priority (ACCELA heuristic)."""
    exe_files = []
    game_name = os.path.basename(game_dir.rstrip("/")) if game_dir else ""
    for root, dirs, files in os.walk(game_dir):
        dirs[:] = [d for d in dirs if d.lower() not in SKIP_DIRS]
        for fname in files:
            if not fname.lower().endswith(".exe"):
                continue
            full = os.path.join(root, fname)
            try:
                if os.path.islink(full) and os.path.getsize(full) == 0:
                    continue
                size = os.path.getsize(full)
            except OSError:
                continue
            if _should_skip_exe(fname, full):
                continue
            if size < 100 * 1024:
                continue
            exe_files.append(
                {
                    "path": full,
                    "name": fname,
                    "size": size,
                    "priority": _priority(fname, game_name, size),
                }
            )
    exe_files.sort(key=lambda x: (-x["priority"], x["name"].lower()))
    return exe_files


def _is_interesting_output(line):
    low = line.lower()
    if "[steamless]" in low:
        return True
    for word in ("unpack", "drm", "error", "failed", "success", "plugin", "steamstub"):
        if word in low:
            return True
    return False


def _run_one(dotnet, steamless_dir, exe_path, env, timeout=600):
    """Run Steamless CLI on one exe. Returns dict(exit_code, output, status, timed_out)."""
    dll = os.path.join(steamless_dir, "Steamless.CLI.dll")
    cmd = [dotnet, dll, "-f", exe_path, "--quiet", "--realign"]
    try:
        proc = subprocess.run(
            cmd,
            cwd=steamless_dir,
            env=env,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            timeout=timeout,
        )
        raw = proc.stdout.decode("utf-8", "replace")
        rc = proc.returncode
        timed_out = False
    except subprocess.TimeoutExpired as exc:
        raw = (exc.stdout or b"").decode("utf-8", "replace")
        rc = -1
        timed_out = True
    except FileNotFoundError as exc:
        raise EngineError("E_RUNTIME", "Steamless could not be started: %s" % exc)
    except OSError as exc:
        raise EngineError("E_RUNTIME", "Steamless could not be started: %s" % exc)

    lines = [ln.rstrip("\r") for ln in raw.splitlines() if ln.strip()]
    if timed_out:
        status = "failed"
    elif rc == 0:
        status = "unpacked"
    elif rc == 1:
        status = "no_drm"
    else:
        status = "failed"
    return {"exit_code": rc, "status": status, "output": lines, "timed_out": timed_out}


def process_game_steamless(game_dir, dotnet, steamless_dir, env=None, sink=None,
                           exe_filter=None, max_exes=None, timeout=600):
    """Run Steamless over candidate executables in game_dir. Returns result dict."""
    if not os.path.isdir(game_dir):
        raise EngineError("E_STEAMLESS", "Game directory not found: %s" % game_dir, {"dir": game_dir})
    if not os.path.isfile(os.path.join(steamless_dir, "Steamless.CLI.dll")):
        raise EngineError(
            "E_STEAMLESS",
            "Steamless.CLI.dll not found in %s" % steamless_dir,
            {"steamless_dir": steamless_dir},
        )
    if not dotnet or not os.path.isfile(dotnet):
        raise EngineError("E_RUNTIME", "dotnet runtime not found: %s" % dotnet)

    result = {
        "requested": True,
        "ran": False,
        "status": "no_exe",
        "candidates": [],
        "attempts": [],
        "unpacked": [],
        "no_drm": [],
        "failed": [],
        "success": True,
    }

    if exe_filter:
        candidates = []
        for target in exe_filter:
            if os.path.isfile(target):
                p = os.path.abspath(target)
            else:
                p = os.path.abspath(os.path.join(game_dir, target))
            if not os.path.isfile(p):
                if sink:
                    sink.log("Steamless: requested exe not found: %s" % target,
                             module="core.steamless", level="WARN")
                continue
            candidates.append(
                {
                    "path": p,
                    "name": os.path.basename(p),
                    "size": os.path.getsize(p),
                    "priority": 0,
                }
            )
    else:
        candidates = find_game_executables(game_dir)

    if not candidates:
        if sink:
            sink.log("Steamless: no suitable .exe found in %s" % game_dir,
                     module="core.steamless", level="INFO")
        result["status"] = "no_exe"
        result["message"] = "No suitable .exe found"
        return result

    if max_exes is not None and max_exes > 0:
        candidates = candidates[:max_exes]

    result["candidates"] = [
        {"path": c["path"], "name": c["name"], "size": c["size"], "priority": c["priority"]}
        for c in candidates
    ]
    result["ran"] = True

    for idx, cand in enumerate(candidates):
        exe = cand["path"]
        rel = os.path.relpath(exe, game_dir)
        if sink:
            sink.phase("STEAMLESS", exe=rel.replace(" ", "_"))
            sink.log(
                "Steamless: processing %d/%d %s (%d bytes, priority %d)"
                % (idx + 1, len(candidates), rel, cand["size"], cand["priority"]),
                module="core.steamless", level="INFO",
            )
        run = _run_one(dotnet, steamless_dir, exe, env, timeout=timeout)
        attempt = {
            "path": exe,
            "name": cand["name"],
            "exit_code": run["exit_code"],
            "status": run["status"],
        }
        if run["timed_out"]:
            attempt["timed_out"] = True
        result["attempts"].append(attempt)
        if run["status"] == "unpacked":
            result["unpacked"].append(rel)
        elif run["status"] == "no_drm":
            result["no_drm"].append(rel)
        else:
            result["failed"].append(rel)

        if sink:
            interesting = [ln for ln in run["output"] if _is_interesting_output(ln)]
            shown = interesting[-12:]
            if not shown:
                shown = run["output"][-5:]
            for ln in shown:
                sink.log("steamless: " + ln, module="core.steamless", level="DEBUG")
            if run["status"] == "unpacked":
                sink.log("Steamless: %s -> unpacked" % rel, module="core.steamless", level="OK")
            elif run["status"] == "no_drm":
                sink.log("Steamless: %s -> no Steam DRM detected" % rel, module="core.steamless", level="INFO")
            else:
                sink.log("Steamless: %s -> failed (exit %s)" % (rel, run["exit_code"]),
                         module="core.steamless", level="ERROR")

    if result["unpacked"]:
        result["status"] = "unpacked"
        result["success"] = True
    elif result["failed"] and not result["no_drm"]:
        result["status"] = "failed"
        result["success"] = False
    elif result["no_drm"]:
        result["status"] = "no_drm"
        result["success"] = True
    else:
        result["status"] = "no_exe"
    return result
