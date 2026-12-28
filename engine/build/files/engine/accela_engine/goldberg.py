"""Goldberg emulator apply/remove (port of ACCELA desktop TaskManager logic).

Apply, per directory that contains a steam_api file:
  1. rename steam_api.dll / steam_api64.dll / libsteam_api.so / libsteam_api64.so
     to <name>.valve (backup; skipped if a .valve backup already exists)
  2. copy the matching Goldberg replacement (windows/ or linux/ by ELF arch)
  3. replace steam_settings/ with Goldberg's default steam_settings/
  4. write steam_appid.txt
  5. generate steam_settings/steam_interfaces.txt from the .valve backup(s) with
     the portable genints port

Remove reverses all of the above (only in directories that have .valve backups).
"""
import filecmp
import os
import shutil

from .errors import EngineError
from . import genints

STEAM_API_NAMES = [
    "steam_api.dll",
    "steam_api64.dll",
    "libsteam_api.so",
    "libsteam_api64.so",
]
BACKUP_SUFFIXES = (".dll.valve", ".so.valve")
SKIP_DIRS = {".depotdownloader", ".accela", "steam_settings"}


def default_goldberg_dir(accela_home):
    return os.path.join(accela_home, "deps", "Goldberg")


def check_source(goldberg_dir):
    """Validate the Goldberg asset tree. Returns list of missing relative paths."""
    required = [
        "windows/steam_api.dll",
        "windows/steam_api64.dll",
        "linux/libsteam_api.so",
        "linux/libsteam_api64.so",
        "steam_settings",
    ]
    missing = []
    for rel in required:
        if not os.path.exists(os.path.join(goldberg_dir, rel)):
            missing.append(rel)
    return missing


def elf_arch(path):
    """Return '64', '32' or None for an ELF file (based on e_ident[EI_CLASS])."""
    try:
        with open(path, "rb") as fh:
            head = fh.read(20)
    except OSError:
        return None
    if len(head) < 5 or head[:4] != b"\x7fELF":
        return None
    ei_class = head[4]
    if ei_class == 2:
        return "64"
    if ei_class == 1:
        return "32"
    return None


def find_steam_api_dirs(root_dir):
    targets = []
    for root, dirs, files in os.walk(root_dir):
        dirs[:] = [d for d in dirs if d.lower() not in SKIP_DIRS]
        lower = {f.lower() for f in files}
        if any(n in lower for n in STEAM_API_NAMES):
            targets.append(root)
    return sorted(targets)


def find_backup_dirs(root_dir):
    targets = []
    for root, dirs, files in os.walk(root_dir):
        dirs[:] = [d for d in dirs if d.lower() not in SKIP_DIRS]
        if any(f.lower().endswith(BACKUP_SUFFIXES) for f in files):
            targets.append(root)
    return sorted(targets)


def _replacement_for(goldberg_dir, name, valve_path):
    """Return path of the Goldberg replacement file for a backup, or None."""
    if name.endswith(".dll"):
        src = os.path.join(goldberg_dir, "windows", name)
        return src if os.path.isfile(src) else None
    if name.endswith(".so"):
        arch = elf_arch(valve_path)
        if arch is None:
            # fall back to filename heuristic used by ACCELA
            arch = "64" if "64" in name else "32"
        src_name = "libsteam_api64.so" if arch == "64" else "libsteam_api.so"
        src = os.path.join(goldberg_dir, "linux", src_name)
        return src if os.path.isfile(src) else None
    return None


def _is_replacement(goldberg_dir, name, path, valve_path):
    """True when `path` is byte-identical to the Goldberg file we would install there."""
    src = _replacement_for(goldberg_dir, name, valve_path)
    try:
        return src is not None and filecmp.cmp(src, path, shallow=False)
    except OSError:
        return False


def _apply_single(target_dir, appid, goldberg_dir, sink=None, refresh_originals=False):
    res = {
        "dir": target_dir,
        "backups": [],
        "replacements": [],
        "already_applied": False,
        "skipped": [],
        "interfaces": {},
        "steam_interfaces_lines": 0,
    }
    # 1. Backup originals (do not overwrite an existing backup).
    for name in STEAM_API_NAMES:
        src = os.path.join(target_dir, name)
        backup = src + ".valve"
        if os.path.isfile(src) and not os.path.exists(backup):
            os.replace(src, backup)
            res["backups"].append(name)
        elif os.path.isfile(src) and os.path.exists(backup):
            if refresh_originals and not _is_replacement(goldberg_dir, name, src, backup):
                # Updating a game in place: the depot just restored Steam's own steam_api over
                # Goldberg's copy. That fresh file is the new original.
                os.replace(src, backup)
                res["backups"].append(name)
            else:
                res["already_applied"] = True

    # 2. Copy Goldberg replacements for every backup present.
    for name in STEAM_API_NAMES:
        backup = os.path.join(target_dir, name + ".valve")
        dest = os.path.join(target_dir, name)
        if not os.path.isfile(backup):
            continue
        if os.path.isfile(dest):
            # already has a replacement
            continue
        src = _replacement_for(goldberg_dir, name, backup)
        if src is None:
            res["skipped"].append(name)
            if sink:
                sink.log("Goldberg: replacement not found for %s in %s" % (name, target_dir),
                         module="core.goldberg", level="WARN")
            continue
        shutil.copy2(src, dest)
        res["replacements"].append(name)

    # 3. steam_settings (replace with Goldberg defaults, like ACCELA does).
    src_settings = os.path.join(goldberg_dir, "steam_settings")
    dst_settings = os.path.join(target_dir, "steam_settings")
    if os.path.isdir(dst_settings):
        shutil.rmtree(dst_settings)
    shutil.copytree(src_settings, dst_settings)

    # 4. steam_appid.txt (ACCELA writes the raw appid, no trailing newline).
    with open(os.path.join(target_dir, "steam_appid.txt"), "w", encoding="utf-8") as fh:
        fh.write(str(appid))

    # 5. steam_interfaces.txt from the .valve backups (portable genints).
    # Canonical order: steam_api.dll, steam_api64.dll, libsteam_api.so, libsteam_api64.so
    merged = []
    seen = set()
    for name in STEAM_API_NAMES:
        backup = os.path.join(target_dir, name + ".valve")
        if not os.path.isfile(backup):
            continue
        try:
            items = genints.generate_interfaces_from_file(backup)
        except OSError as exc:
            res["skipped"].append(name + " (interfaces: %s)" % exc)
            continue
        res["interfaces"][name + ".valve"] = len(items)
        for it in items:
            if it not in seen:
                seen.add(it)
                merged.append(it)
    if merged:
        genints.write_interfaces(os.path.join(dst_settings, "steam_interfaces.txt"), merged)
    res["steam_interfaces_lines"] = len(merged)
    return res


def apply_goldberg(game_dir, appid, goldberg_dir, sink=None, refresh_originals=False):
    """Apply Goldberg to all steam_api dirs under game_dir. Returns result dict.

    `refresh_originals` (download/update jobs): a steam_api that sits next to its .valve backup
    but is not Goldberg's file came from the depot just now, so it replaces the stale backup.
    """
    missing = check_source(goldberg_dir)
    if missing:
        raise EngineError(
            "E_GOLDBERG",
            "Goldberg assets missing: %s" % ", ".join(missing),
            {"goldberg_dir": goldberg_dir, "missing": missing},
        )
    if not os.path.isdir(game_dir):
        raise EngineError("E_GOLDBERG", "Game directory not found: %s" % game_dir, {"dir": game_dir})
    target_dirs = find_steam_api_dirs(game_dir)
    if not target_dirs:
        return {
            "requested": True,
            "applied": False,
            "found_steam_api": False,
            "reason": "no_steam_api",
            "dirs": [],
            "appid": str(appid),
        }
    results = []
    errors = []
    for d in target_dirs:
        try:
            r = _apply_single(d, str(appid), goldberg_dir, sink=sink,
                              refresh_originals=refresh_originals)
            results.append(r)
            if sink:
                sink.log(
                    "Goldberg applied in %s: backups=%s replacements=%s interfaces=%d"
                    % (d, ",".join(r["backups"]) or "-", ",".join(r["replacements"]) or "-",
                       r["steam_interfaces_lines"]),
                    module="core.goldberg", level="OK",
                )
        except OSError as exc:
            errors.append({"dir": d, "error": str(exc)})
            if sink:
                sink.log("Goldberg failed in %s: %s" % (d, exc), module="core.goldberg", level="ERROR")
    if not results:
        raise EngineError(
            "E_GOLDBERG",
            "Goldberg could not be applied: %s" % (errors[0]["error"] if errors else "unknown error"),
            {"errors": errors},
        )
    out = {
        "requested": True,
        "applied": True,
        "found_steam_api": True,
        "reason": None,
        "dirs": results,
        "appid": str(appid),
    }
    if errors:
        out["errors"] = errors
    return out


def _remove_single(target_dir):
    res = {"dir": target_dir, "deleted": [], "restored": []}
    settings_path = os.path.join(target_dir, "steam_settings")
    if os.path.isdir(settings_path):
        shutil.rmtree(settings_path)
        res["deleted"].append("steam_settings")
    appid_path = os.path.join(target_dir, "steam_appid.txt")
    if os.path.isfile(appid_path):
        os.remove(appid_path)
        res["deleted"].append("steam_appid.txt")
    # Remove Goldberg copies only when there is no .valve backup for that name.
    for name in STEAM_API_NAMES:
        full = os.path.join(target_dir, name)
        if os.path.isfile(full) and not os.path.exists(full + ".valve"):
            os.remove(full)
            res["deleted"].append(name)
    # Restore backups.
    for fname in sorted(os.listdir(target_dir)):
        low = fname.lower()
        if not low.endswith(BACKUP_SUFFIXES):
            continue
        original = fname[:-6]  # strip ".valve"
        backup_path = os.path.join(target_dir, fname)
        original_path = os.path.join(target_dir, original)
        if os.path.isfile(original_path):
            os.remove(original_path)
        os.replace(backup_path, original_path)
        res["restored"].append(original)
    return res


def remove_goldberg(game_dir, goldberg_dir=None, sink=None):
    """Remove Goldberg and restore original steam_api files. Returns result dict."""
    if not os.path.isdir(game_dir):
        raise EngineError("E_GOLDBERG", "Game directory not found: %s" % game_dir, {"dir": game_dir})
    target_dirs = find_backup_dirs(game_dir)
    if not target_dirs:
        return {
            "requested": True,
            "removed": False,
            "reason": "no_backups",
            "dirs": [],
        }
    results = []
    errors = []
    for d in target_dirs:
        try:
            r = _remove_single(d)
            results.append(r)
            if sink:
                sink.log("Goldberg removed from %s: restored=%s" % (d, ",".join(r["restored"]) or "-"),
                         module="core.goldberg", level="OK")
        except OSError as exc:
            errors.append({"dir": d, "error": str(exc)})
            if sink:
                sink.log("Goldberg remove failed in %s: %s" % (d, exc),
                         module="core.goldberg", level="ERROR")
    if not results:
        raise EngineError(
            "E_GOLDBERG",
            "Goldberg could not be removed: %s" % (errors[0]["error"] if errors else "unknown error"),
            {"errors": errors},
        )
    out = {"requested": True, "removed": True, "reason": None, "dirs": results}
    if errors:
        out["errors"] = errors
    return out


def detect_state(game_dir):
    """Lightweight detection for listing a library entry."""
    return {
        "has_steam_api": bool(find_steam_api_dirs(game_dir)),
        "has_backups": bool(find_backup_dirs(game_dir)),
    }
