"""Paths and environment helpers for the guest-side engine.

Layout inside the guest rootfs:
  /opt/accela/dotnet/dotnet                           .NET 9 runtime (linux-arm64)
  /opt/accela/deps/DepotDownloader/DepotDownloader.dll
  /opt/accela/deps/DepotDownloader/AccelaPics.dll     Steam PICS helper (`info`)
  /opt/accela/deps/Steamless/Steamless.CLI.dll
  /opt/accela/deps/Goldberg/{windows,linux,steam_settings}
  /opt/accela/engine/accela_engine/*.py
ACCELA_HOME can override /opt/accela (used by host-side unit tests).
"""
import os


def accela_home():
    return os.environ.get("ACCELA_HOME", "/opt/accela")


def engine_dir():
    return os.path.join(accela_home(), "engine")


def deps_dir():
    return os.path.join(accela_home(), "deps")


def dotnet_root():
    return os.environ.get("DOTNET_ROOT") or os.path.join(accela_home(), "dotnet")


def dotnet_path():
    p = os.path.join(dotnet_root(), "dotnet")
    if os.path.isfile(p):
        return p
    # fall back to PATH lookup
    for d in os.environ.get("PATH", "").split(":"):
        cand = os.path.join(d, "dotnet")
        if os.path.isfile(cand):
            return cand
    return p


def depotdownloader_dir():
    return os.path.join(deps_dir(), "DepotDownloader")


def depotdownloader_dll():
    return os.path.join(depotdownloader_dir(), "DepotDownloader.dll")


def pics_dll():
    """Steam PICS helper; lives next to SteamKit2.dll (shared with DepotDownloader)."""
    return os.path.join(depotdownloader_dir(), "AccelaPics.dll")


def steamless_dir():
    return os.path.join(deps_dir(), "Steamless")


def steamless_dll():
    return os.path.join(steamless_dir(), "Steamless.CLI.dll")


def goldberg_dir():
    return os.path.join(deps_dir(), "Goldberg")


def tmp_dir():
    return os.environ.get("TMPDIR") or "/tmp"


def mode():
    """Execution mode set by the host launcher: 'proot', 'root-chroot' or 'unknown'."""
    return os.environ.get("ACCELA_MODE", "unknown")


def child_env(extra=None):
    """Clean environment for .NET child processes (dotnet / Steamless).

    Strips proot/bionic env (LD_LIBRARY_PATH points to the Android-side proot
    directory and must not leak into the glibc guest), sets deterministic
    locale, invariant globalization and the CA bundle path.
    """
    env = {
        "PATH": "%s:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin" % dotnet_root(),
        "HOME": os.environ.get("HOME", "/root"),
        "TMPDIR": tmp_dir(),
        "TMP": tmp_dir(),
        "TEMP": tmp_dir(),
        "LANG": "C.UTF-8",
        "LC_ALL": "C.UTF-8",
        "DOTNET_ROOT": dotnet_root(),
        "DOTNET_CLI_TELEMETRY_OPTOUT": "1",
        "DOTNET_NOLOGO": "1",
        "DOTNET_CLI_HOME": os.environ.get("HOME", "/root"),
        "DOTNET_SYSTEM_GLOBALIZATION_INVARIANT": "1",
        "DOTNET_EnableWriteXorExecute": os.environ.get("DOTNET_EnableWriteXorExecute", "1"),
        "SSL_CERT_FILE": "/etc/ssl/certs/ca-certificates.crt",
        "SSL_CERT_DIR": "/etc/ssl/certs",
        "TERM": "dumb",
        "NO_COLOR": "1",
    }
    env.update(proxy_env())
    if extra:
        env.update(extra)
    return env


def proxy_env():
    """The network's HTTP proxy, handed over by the app only after checking that it answers.

    ACCELA_PROXY=http://<host>:<port>, ACCELA_NO_PROXY=<host>,<.suffix>. .NET takes them from the
    usual variables, for HTTP and for the WebSocket connection to Steam.
    """
    proxy = os.environ.get("ACCELA_PROXY", "").strip()
    if not proxy.startswith("http://"):
        return {}
    env = {"http_proxy": proxy, "https_proxy": proxy, "all_proxy": proxy}
    excluded = os.environ.get("ACCELA_NO_PROXY", "").strip()
    if excluded:
        env["no_proxy"] = excluded
    return env
