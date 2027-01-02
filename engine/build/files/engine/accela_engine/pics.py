"""Public Steam app info (PICS) for `accela-engine info`.

The network side lives in a tiny .NET helper (AccelaPics.dll, SteamKit2, anonymous logon) that
prints the raw PICS KeyValues subset as JSON. This module runs it and normalises the result into
the stable schema documented in engine/INTEGRATION.md:

  {"ok": true, "engine_version": "...", "apps": {"<appid>": {...}}, "errors": {"<appid>": {...}}}

Everything here only handles *public* metadata: no credentials, no access tokens, no depot keys.
`normalize_response` is pure and covered by engine/tests/test_pics.py (offline fixtures).
"""
import json
import os
import subprocess
import time

from . import cancel, config
from .errors import Cancelled, EngineError

DEFAULT_TIMEOUT = 45
MAX_APPIDS = 200
CHUNK = 100
PUBLIC = "public"


# ---------------------------------------------------------------------------
# arguments
# ---------------------------------------------------------------------------
def parse_appids(values):
    """Flatten ['1,2', '3'] into unique appid strings, keeping order. Raises E_USAGE."""
    out = []
    for value in values or []:
        for part in str(value).replace(";", ",").split(","):
            part = part.strip()
            if not part:
                continue
            if not (part.isascii() and part.isdigit()) or not 0 < int(part) <= 0xFFFFFFFF:
                raise EngineError("E_USAGE", "invalid appid: %s" % part[:40])
            appid = str(int(part))
            if appid not in out:
                out.append(appid)
    if not out:
        raise EngineError("E_USAGE", "info requires at least one appid: accela-engine info <appid> [...]")
    if len(out) > MAX_APPIDS:
        raise EngineError("E_USAGE", "at most %d appids per call" % MAX_APPIDS)
    return out


# ---------------------------------------------------------------------------
# normalisation (pure)
# ---------------------------------------------------------------------------
def _int(value):
    try:
        n = int(str(value).strip())
    except (TypeError, ValueError):
        return None
    return n if n >= 0 else None


def _text(value):
    if value is None or isinstance(value, (dict, list)):
        return None
    s = str(value).strip()
    return s or None


def _dict(value):
    return value if isinstance(value, dict) else {}


def _truthy(value):
    return _text(value) not in (None, "0", "false")


def pick_branch(branches):
    """'public' when present; otherwise the most recently updated branch without a password."""
    branches = {k: v for k, v in _dict(branches).items() if isinstance(v, dict)}
    if PUBLIC in branches:
        return PUBLIC
    open_branches = [
        (_int(v.get("timeupdated")) or 0, _int(v.get("buildid")) or 0, k)
        for k, v in branches.items()
        if not _truthy(v.get("pwdrequired")) and _int(v.get("buildid"))
    ]
    return max(open_branches)[2] if open_branches else None


def _manifest(depot, branch):
    """Manifest of `branch` (falls back to public, as the Steam client does)."""
    manifests = _dict(depot.get("manifests"))
    entry = manifests.get(branch) if branch else None
    if entry is None:
        entry = manifests.get(PUBLIC)
    if isinstance(entry, dict):
        gid = _text(entry.get("gid"))
        size, download = _int(entry.get("size")), _int(entry.get("download"))
    else:  # legacy format: the value is the GID itself
        gid, size, download = _text(entry), None, None
    if not gid or not gid.isdigit() or gid == "0":
        return None
    return {"gid": gid, "size": size, "download": download}


def _depot(depot_id, raw, branch):
    cfg = _dict(raw.get("config"))
    oslist = [s.strip().lower() for s in (_text(cfg.get("oslist")) or "").split(",") if s.strip()]
    return {
        "id": str(depot_id),
        "name": _text(raw.get("name")),
        "oslist": oslist,
        "osarch": _text(cfg.get("osarch")),
        "language": _text(cfg.get("language")),
        "dlcappid": _text(raw.get("dlcappid")) or _text(cfg.get("optionaldlc")),
        "depotfromapp": _text(raw.get("depotfromapp")),
        "sharedinstall": _truthy(raw.get("sharedinstall")),
        "manifest": _manifest(raw, branch),
    }


def _dlc_depots(dlcid, raw):
    """What a DLC keeps in an app of its own, as depots of the game it belongs to."""
    kv = _dict(_dict(raw).get("kv"))
    depots = _dict(kv.get("depots"))
    branch = pick_branch(depots.get("branches"))
    out = []
    for key, value in depots.items():
        if not str(key).isdigit() or not isinstance(value, dict):
            continue
        item = _depot(key, value, branch)
        # Shared from the game (which lists it already) or from a common redistributable.
        if item["manifest"] is None or item["depotfromapp"] or item["sharedinstall"]:
            continue
        item["name"] = item["name"] or _text(_dict(kv.get("common")).get("name"))
        item["dlcappid"] = str(dlcid)
        out.append(item)
    return out


def normalize_app(appid, raw, dlc=None):
    """One raw helper entry -> (app dict, None) or (None, error dict). `dlc`: entries of its DLC."""
    raw = _dict(raw)
    kv = _dict(raw.get("kv"))
    common, depots = _dict(kv.get("common")), _dict(kv.get("depots"))
    if not common and not depots:
        message = "Steam keeps this app's info private" if raw.get("missing_token") \
            else "Steam returned no public info for this app"
        return None, {"code": "E_APPINFO", "message": message}
    branches = _dict(depots.get("branches"))
    branch = pick_branch(branches)
    info = _dict(branches.get(branch)) if branch else {}
    items = [
        _depot(k, v, branch)
        for k, v in depots.items()
        if str(k).isdigit() and isinstance(v, dict)
    ]
    known = {d["id"] for d in items}
    listed = raw.get("dlc")
    for dlcid in listed if isinstance(listed, list) else []:
        for item in _dlc_depots(dlcid, _dict(dlc).get(str(dlcid))):
            if item["id"] not in known:
                known.add(item["id"])
                items.append(item)
    items.sort(key=lambda d: int(d["id"]))
    return {
        "appid": str(appid),
        "name": _text(common.get("name")),
        "type": (_text(common.get("type")) or "").lower() or None,
        "parent": _text(common.get("parent")),
        "buildid": str(_int(info.get("buildid"))) if _int(info.get("buildid")) else None,
        "branch": branch,
        "time_updated": _int(info.get("timeupdated")),
        "time_build_updated": _int(info.get("timebuildupdated")),
        "change_number": _int(raw.get("change_number")),
        "depots": items,
    }, None


def normalize_response(appids, raw):
    """Helper JSON -> (apps, errors) covering every requested appid exactly once."""
    raw_apps = _dict(_dict(raw).get("apps"))
    # A DLC that was asked for as well is among the apps.
    raw_dlc = {**_dict(_dict(raw).get("dlc")), **raw_apps}
    unknown = set(str(x) for x in (_dict(raw).get("unknown") or []))
    complete = _dict(raw).get("complete", True)
    apps, errors = {}, {}
    for appid in appids:
        if appid in raw_apps:
            app, err = normalize_app(appid, raw_apps[appid], raw_dlc)
            if err:
                errors[appid] = err
            else:
                apps[appid] = app
        elif appid in unknown and complete:
            errors[appid] = {"code": "E_APPINFO", "message": "Steam does not know this app"}
        else:
            errors[appid] = {"code": "E_STEAM", "message": "Steam did not answer for this app"}
    return apps, errors


# ---------------------------------------------------------------------------
# helper process
# ---------------------------------------------------------------------------
def _parse_helper_output(text):
    for line in reversed((text or "").splitlines()):
        line = line.strip()
        if line.startswith("{"):
            try:
                value = json.loads(line)
            except ValueError:
                return None
            return value if isinstance(value, dict) else None
    return None


def _stop(proc):
    if proc.poll() is None:
        proc.kill()
    try:
        proc.communicate(timeout=5)
    except (subprocess.TimeoutExpired, ValueError, OSError):
        pass


def _run_helper(appids, timeout, cache_dir):
    """Run AccelaPics once. Returns its JSON object; raises EngineError/Cancelled."""
    dll = config.pics_dll()
    if not os.path.isfile(dll):
        raise EngineError("E_RUNTIME", "PICS helper missing from the engine: %s" % os.path.basename(dll))
    cmd = [config.dotnet_path(), dll] + list(appids) + ["--timeout", str(int(timeout))]
    if cache_dir:
        cmd += ["--cache-dir", cache_dir]
    try:
        proc = subprocess.Popen(
            cmd, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
            env=config.child_env(),
        )
    except OSError as exc:
        raise EngineError("E_RUNTIME", "Cannot start the PICS helper: %s" % exc)
    deadline = time.monotonic() + timeout + 10
    while True:
        if cancel.requested():
            _stop(proc)
            raise Cancelled()
        try:
            out, _ = proc.communicate(timeout=0.5)
            break
        except subprocess.TimeoutExpired:
            if time.monotonic() > deadline:
                _stop(proc)
                raise EngineError("E_STEAM", "Steam did not answer in %ds" % int(timeout))
    data = _parse_helper_output(out.decode("utf-8", "replace"))
    if data is None:
        raise EngineError("E_STEAM", "PICS helper ended without a result (exit %s)" % proc.returncode)
    if not data.get("ok"):
        err = _dict(data.get("error"))
        code = err.get("code") if err.get("code") in ("E_USAGE", "E_STEAM") else "E_STEAM"
        raise EngineError(code, _text(err.get("message")) or "Steam PICS lookup failed")
    return data


def query(appids, timeout=DEFAULT_TIMEOUT, runner=None, warn=None):
    """Look up `appids`; returns (apps, errors).

    One retry (without the cached server list) covers a dead Steam CM. When several batches are
    needed, a failing batch only marks its own apps; the call fails if nothing could be read.
    """
    runner = runner or _run_helper
    cache_dir = os.path.join(config.tmp_dir(), "accela-pics")
    apps, errors, last = {}, {}, None
    chunks = [appids[i:i + CHUNK] for i in range(0, len(appids), CHUNK)]
    for chunk in chunks:
        raw = None
        for attempt, cache in enumerate((cache_dir, None)):
            try:
                raw = runner(chunk, timeout, cache)
                break
            except EngineError as exc:
                last = exc
                if exc.code != "E_STEAM":
                    raise
                if warn:
                    warn("Steam PICS attempt %d failed: %s" % (attempt + 1, exc.message))
        if raw is None:
            for appid in chunk:
                errors[appid] = {"code": last.code, "message": last.message}
            continue
        ok, bad = normalize_response(chunk, raw)
        apps.update(ok)
        errors.update(bad)
    if not apps and last is not None and all(e["code"] == "E_STEAM" for e in errors.values()):
        raise last
    return apps, errors
