"""Health / diagnostics for --health (used by the app's Status/Diagnóstico screen).

Critical checks (determine engine `ok`):
  rootfs, python, dotnet, depotdownloader, steamless, goldberg, genints
Informational checks (reported, not fatal):
  mode, proot, root, storage (/sdcard, /app, /tmp), dns, pics, network (only with --network)
"""
import os
import socket
import ssl
import subprocess
import sys
import time

from .version import ENGINE_NAME, ENGINE_VERSION, ENGINE_PROTOCOL
from . import config, genints, goldberg

CRITICAL = ("rootfs", "python", "dotnet", "depotdownloader", "steamless", "goldberg", "genints")


def _run(cmd, timeout=25, env=None):
    t0 = time.monotonic()
    try:
        proc = subprocess.run(
            cmd,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            timeout=timeout,
            env=env,
        )
        out = proc.stdout.decode("utf-8", "replace")
        return proc.returncode, out, round(time.monotonic() - t0, 2)
    except subprocess.TimeoutExpired as exc:
        out = (exc.stdout or b"").decode("utf-8", "replace")
        return -9, out, round(time.monotonic() - t0, 2)
    except OSError as exc:
        return -1, str(exc), round(time.monotonic() - t0, 2)


def _check_rootfs():
    res = {"ok": False, "distro": None, "kernel": None}
    try:
        with open("/etc/os-release", "r", encoding="utf-8", errors="replace") as fh:
            for ln in fh:
                if ln.startswith("PRETTY_NAME="):
                    res["distro"] = ln.split("=", 1)[1].strip().strip('"')
                    break
        res["ok"] = bool(res["distro"])
    except OSError as exc:
        res["error"] = str(exc)
    try:
        res["kernel"] = os.uname().release
        res["machine"] = os.uname().machine
    except Exception:
        pass
    return res


def _check_python():
    return {
        "ok": True,
        "version": "%d.%d.%d" % sys.version_info[:3],
        "executable": sys.executable,
    }


def _check_proot():
    version = os.environ.get("ACCELA_PROOT_VERSION")
    bin_path = os.environ.get("ACCELA_PROOT_BIN")
    mode = config.mode()
    return {
        "ok": bool(version) or mode == "root-chroot",
        "version": version,
        "bin": bin_path,
        "mode": mode,
        "source": "launcher-env" if version else None,
    }


def _check_root():
    mode = config.mode()
    helper = os.environ.get("ACCELA_ROOT_HELPER")
    return {
        "ok": mode == "root-chroot",
        "mode": mode,
        "helper": helper,
        "note": "root+chroot; mounts are cleaned up by run-root.sh",
    }


def _check_dotnet():
    dotnet = config.dotnet_path()
    res = {"ok": False, "path": dotnet, "version": None, "runtimes": [], "runtime_s": None}
    if not os.path.isfile(dotnet):
        res["error"] = "dotnet binary not found"
        return res
    rc, out, secs = _run([dotnet, "--list-runtimes"], timeout=30, env=config.child_env())
    res["runtime_s"] = secs
    res["exit_code"] = rc
    runtimes = []
    version = None
    for ln in out.splitlines():
        ln = ln.strip()
        if ln.startswith("Microsoft.NETCore.App "):
            runtimes.append(ln)
            parts = ln.split()
            if len(parts) >= 2 and version is None:
                version = parts[1]
    res["runtimes"] = runtimes
    res["version"] = version
    res["ok"] = rc == 0 and bool(version and version.startswith("9."))
    if not res["ok"]:
        res["output_tail"] = out.strip().splitlines()[-5:]
    return res


def _check_depotdownloader():
    dll = config.depotdownloader_dll()
    res = {"ok": False, "path": dll, "version": None, "runtime": None}
    if not os.path.isfile(dll):
        res["error"] = "DepotDownloader.dll not found"
        return res
    dotnet = config.dotnet_path()
    if not os.path.isfile(dotnet):
        res["error"] = "dotnet not found"
        return res
    rc, out, secs = _run([dotnet, dll, "-V"], timeout=30, env=config.child_env())
    res["runtime_s"] = secs
    res["exit_code"] = rc
    for ln in out.splitlines():
        ln = ln.strip()
        if ln.startswith("DepotDownloader v"):
            res["version"] = ln.split("DepotDownloader v", 1)[1].split()[0]
        elif ln.startswith("Runtime:"):
            res["runtime"] = ln[len("Runtime:"):].strip()
    res["ok"] = rc == 0 and bool(res["version"])
    if not res["ok"]:
        res["output_tail"] = out.strip().splitlines()[-5:]
    return res


def _check_pics():
    """Steam PICS helper used by `info` (informational: downloads work without it)."""
    dll = config.pics_dll()
    ok = os.path.isfile(dll) and os.path.isfile(os.path.join(os.path.dirname(dll), "SteamKit2.dll"))
    return {"ok": ok, "path": dll}


def _check_steamless():
    sdir = config.steamless_dir()
    res = {
        "ok": False, "dir": sdir, "cli": os.path.isfile(config.steamless_dll()),
        "api": os.path.isfile(os.path.join(sdir, "Steamless.API.dll")),
        "plugins": 0, "version": None, "runtime_s": None,
    }
    pdir = os.path.join(sdir, "Plugins")
    if os.path.isdir(pdir):
        res["plugins"] = len(
            [f for f in os.listdir(pdir) if f.lower().startswith("steamless.unpacker.") and f.lower().endswith(".dll")]
        )
    if not res["cli"] or not res["api"]:
        res["error"] = "Steamless files missing"
        return res
    dotnet = config.dotnet_path()
    if not os.path.isfile(dotnet):
        res["error"] = "dotnet not found"
        return res
    rc, out, secs = _run([dotnet, config.steamless_dll(), "--help"], timeout=30, env=config.child_env())
    res["runtime_s"] = secs
    res["exit_code"] = rc
    # Steamless.CLI.dll --help prints its banner and exits with code 1 (not an error).
    res["ok"] = rc in (0, 1) and "Steamless" in out and res["plugins"] >= 7
    if not res["ok"]:
        res["output_tail"] = out.strip().splitlines()[-5:]
    return res


def _check_goldberg():
    gdir = config.goldberg_dir()
    missing = goldberg.check_source(gdir)
    files = {}
    for rel in ("windows/steam_api.dll", "windows/steam_api64.dll",
                "linux/libsteam_api.so", "linux/libsteam_api64.so",
                "steam_settings/configs.user.ini", "steam_settings/configs.overlay.ini"):
        p = os.path.join(gdir, rel)
        files[rel] = os.path.getsize(p) if os.path.isfile(p) else None
    return {
        "ok": not missing,
        "dir": gdir,
        "missing": missing,
        "files": files,
    }


def _check_genints():
    ok = genints.selftest()
    return {"ok": ok, "patterns": len(genints.PATTERNS), "selftest": "pass" if ok else "fail"}


def _write_test(dirpath):
    if not os.path.isdir(dirpath):
        return False, "not a directory"
    probe = os.path.join(dirpath, ".accela_health_%d" % os.getpid())
    try:
        with open(probe, "w") as fh:
            fh.write("ok")
        os.unlink(probe)
        return True, None
    except OSError as exc:
        return False, str(exc)


def _free_space(path):
    try:
        st = os.statvfs(path)
        free = st.f_bavail * st.f_frsize
        total = st.f_blocks * st.f_frsize
        return {"free_bytes": free, "total_bytes": total, "free_human": _human(free)}
    except OSError:
        return None


def _human(n):
    if n is None:
        return None
    for unit in ("B", "KB", "MB", "GB", "TB"):
        if n < 1024 or unit == "TB":
            return ("%d %s" % (n, unit)) if unit == "B" else ("%.1f %s" % (n, unit))
        n /= 1024.0


def _check_storage():
    res = {}
    for name, path, write in (("sdcard", "/sdcard", True), ("app", "/app", True), ("tmp", "/tmp", True)):
        info = {"path": path, "exists": os.path.isdir(path), "ok": False, "writable": False, "error": None}
        if info["exists"]:
            if write:
                ok, err = _write_test(path)
                info["writable"] = ok
                info["ok"] = ok
                info["error"] = err
            else:
                info["ok"] = True
        else:
            info["error"] = "not found (not bound?)"
        info.update(_free_space(path) or {})
        res[name] = info
    return res


def _check_dns():
    servers = []
    try:
        with open("/etc/resolv.conf", "r", encoding="utf-8", errors="replace") as fh:
            for ln in fh:
                ln = ln.strip()
                if ln.startswith("nameserver"):
                    parts = ln.split()
                    if len(parts) >= 2:
                        servers.append(parts[1])
    except OSError as exc:
        return {"ok": False, "servers": [], "error": str(exc)}
    return {"ok": bool(servers), "servers": servers}


def _check_network():
    res = {"ok": False, "host": "api.steampowered.com:443", "tls": None, "error": None}
    t0 = time.monotonic()
    try:
        ctx = ssl.create_default_context()
        with socket.create_connection(("api.steampowered.com", 443), timeout=8) as sock:
            with ctx.wrap_socket(sock, server_hostname="api.steampowered.com") as ssock:
                res["tls"] = ssock.version()
                res["ok"] = True
    except Exception as exc:  # noqa: BLE001
        res["error"] = "%s: %s" % (type(exc).__name__, exc)
    res["elapsed_s"] = round(time.monotonic() - t0, 2)
    return res


def collect_health(with_network=False):
    t0 = time.monotonic()
    checks = {
        "rootfs": _check_rootfs(),
        "python": _check_python(),
        "mode": {"value": config.mode(), "engine_dir": os.environ.get("ACCELA_ENGINE_DIR")},
        "proot": _check_proot(),
        "root": _check_root(),
        "dotnet": _check_dotnet(),
        "depotdownloader": _check_depotdownloader(),
        "pics": _check_pics(),
        "steamless": _check_steamless(),
        "goldberg": _check_goldberg(),
        "genints": _check_genints(),
        "storage": _check_storage(),
        "dns": _check_dns(),
    }
    if with_network:
        checks["network"] = _check_network()

    errors = []
    warnings = []
    for name in CRITICAL:
        if not checks[name].get("ok"):
            errors.append("critical check failed: %s" % name)
    if config.mode() == "proot" and not checks["proot"].get("version"):
        warnings.append("proot version not reported by launcher")
    for name in ("sdcard", "app"):
        st = checks["storage"].get(name, {})
        if not st.get("ok"):
            warnings.append("%s not writable (%s)" % (name, st.get("error") or "unavailable"))
    if not checks["pics"].get("ok"):
        warnings.append("PICS helper missing: game sizes and update checks are unavailable")
    if not checks["dns"].get("ok"):
        warnings.append("/etc/resolv.conf has no nameserver")
    if with_network and not checks.get("network", {}).get("ok"):
        warnings.append("network/TLS check failed: %s" % checks.get("network", {}).get("error"))
    if checks["steamless"].get("plugins", 0) < 7:
        warnings.append("Steamless plugins: expected 7, found %d" % checks["steamless"].get("plugins", 0))

    ok = not errors
    lines = _summary_lines(checks, ok)
    return {
        "ok": ok,
        "engine": ENGINE_NAME,
        "engine_version": ENGINE_VERSION,
        "protocol": ENGINE_PROTOCOL,
        "mode": config.mode(),
        "label": "Motor pronto" if ok else "Motor com problemas",
        "lines": lines,
        "elapsed_s": round(time.monotonic() - t0, 2),
        "checks": checks,
        "errors": errors,
        "warnings": warnings,
    }


def _summary_lines(checks, ok):
    """Short human-readable lines for the app's Status/Diagnóstico screen."""
    lines = []
    rf = checks["rootfs"]
    lines.append("rootfs: %s · python %s" % (rf.get("distro") or "?", checks["python"].get("version")))
    mode = checks.get("mode", {}).get("value", "unknown")
    if mode == "root-chroot":
        lines.append("modo: root+chroot (opt-in) · mounts limpos no exit")
    elif mode == "proot":
        lines.append("modo: proot %s" % (checks["proot"].get("version") or "?"))
    else:
        lines.append("modo: %s" % mode)
    dt = checks["dotnet"]
    dd = checks["depotdownloader"]
    lines.append("dotnet: %s · DepotDownloader: %s" % (
        dt.get("version") or "ausente", (dd.get("version") or "ausente").split("+")[0]))
    sl = checks["steamless"]
    gb = checks["goldberg"]
    lines.append("Steamless: %s (%d plugins) · Goldberg: %s" % (
        "ok" if sl.get("ok") else "falha", sl.get("plugins", 0),
        "ok" if gb.get("ok") else "falha"))
    st = checks.get("storage", {})
    sd = st.get("sdcard", {})
    lines.append("/sdcard: %s%s · /app: %s" % (
        "ok" if sd.get("ok") else "indisponível",
        (" (%s livres)" % sd.get("free_human")) if sd.get("free_human") else "",
        "ok" if st.get("app", {}).get("ok") else "indisponível"))
    dns = checks.get("dns", {})
    lines.append("DNS: %s" % (", ".join(dns.get("servers", [])) or "ausente"))
    if not ok:
        lines.append("erros: " + "; ".join(checks_errors(checks)))
    return lines


def checks_errors(checks):
    out = []
    for name in CRITICAL:
        if not checks[name].get("ok"):
            out.append(name)
    return out


def format_health_text(health):
    lines = []
    lines.append("ACCELA engine %s (protocol %d) mode=%s ok=%s"
                 % (health["engine_version"], health["protocol"], health["mode"], health["ok"]))
    for name, check in health["checks"].items():
        if isinstance(check, dict) and "ok" in check:
            status = "OK  " if check["ok"] else "FAIL"
            lines.append("  [%s] %s" % (status, name))
        else:
            lines.append("  [info] %s: %s" % (name, check))
    for w in health.get("warnings", []):
        lines.append("  warning: " + w)
    for e in health.get("errors", []):
        lines.append("  error: " + e)
    return "\n".join(lines)
