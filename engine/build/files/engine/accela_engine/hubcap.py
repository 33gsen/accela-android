"""Hubcap zip parsing: LUA + manifests -> game metadata, depot list and plan.

Mirrors the relevant parts of ACCELA desktop's ProcessZipTask:
  * first `addappid(...)` is the main app (appid + game_name comment)
  * following `addappid(id, 1, "key")` entries are depots (with key)
  * `addappid(id)` / entries without key are DLCs
  * `setManifestid(depot, "manifest_id", size)` gives sizes
  * manifest files are named `{depot}_{manifest_id}.manifest` inside the zip
  * DEPOT_BLACKLIST and soundtrack filtering are copied from ACCELA
The Steam Web API enrichment used by the desktop app (oslist/language) is not
available offline; os/lang are heuristically inferred from the depot comment.
"""
import bisect
import os
import re
import zipfile

from .errors import EngineError, EXIT_ZIP, EXIT_LUA, EXIT_DEPOT, EXIT_USAGE
from . import manifestinfo

# Copied from ACCELA desktop ui/assets.py
DEPOT_BLACKLIST = {
    228981, 228982, 228983, 228984, 228985, 228986, 228987, 228988, 228989,
    229000, 229001, 229002, 229003, 229004, 229005, 229006, 229007, 229010,
    229011, 229012, 229020, 229030, 229031, 229032, 229033, 228990, 239142,
    798541, 798542, 798543, 1034630,
}

SOUNDTRACK_RE = re.compile(r"soundtrack|\bost\b", re.IGNORECASE)

OS_PATTERNS = [
    ("windows", re.compile(r"\b(win(?:dows)?|win32|win64)\b", re.IGNORECASE)),
    ("macos", re.compile(r"\b(mac|macos|osx|os x|mac os)\b", re.IGNORECASE)),
    ("linux", re.compile(r"\b(linux|steam\s*deck|steamdeck)\b", re.IGNORECASE)),
]
LANG_NAMES = [
    "english", "russian", "french", "german", "spanish", "portuguese",
    "brazilian", "japanese", "chinese", "korean", "italian", "polish",
    "turkish", "dutch", "swedish", "czech", "thai", "vietnamese",
    "ukrainian", "arabic", "hungarian", "romanian", "finnish", "danish",
    "norwegian", "greek", "hebrew", "indonesian", "bulgarian",
]

_ADDAPPID_RE = re.compile(r"addappid\((.*?)\)(.*)", re.IGNORECASE)
_SETMANIFEST_RE = re.compile(
    r'setManifestid\(\s*(\d+)\s*,\s*"(.*?)"\s*,\s*(\d+)\s*\)', re.IGNORECASE
)
# "-- <DLC> (AppID: 123)" opens a DLC; any "-- SECTION NAME" ends it.
_SECTION_RE = re.compile(r"^--[ \t]*(?:.*\(AppID:\s*(\d+)\)|[A-Z][A-Z ]+(?:\(.*\)|:)?)[ \t]*$", re.MULTILINE)
# What Hubcap writes, in a commented line, for content it has no key for.
_NO_KEY = "MISSING_KEY"
_ADDTOKEN_RE = re.compile(r'addtoken\s*\(\s*\d+\s*,\s*"([^"]+)"\s*\)', re.IGNORECASE)
_BUILD_RE = re.compile(r"^--\s*Build:\s*(\d+)", re.MULTILINE | re.IGNORECASE)


def human_size(num):
    if num is None:
        return None
    try:
        num = int(num)
    except (TypeError, ValueError):
        return None
    if num < 0:
        return None
    if num >= 1024 ** 3:
        return "%.2f GB" % (num / (1024 ** 3))
    if num >= 1024 ** 2:
        return "%.1f MB" % (num / (1024 ** 2))
    if num >= 1024:
        return "%.1f KB" % (num / 1024.0)
    return "%d B" % num


def infer_os(desc):
    if not desc:
        return None
    for name, rx in OS_PATTERNS:
        if rx.search(desc):
            return name
    return None


def infer_lang(desc):
    if not desc:
        return None
    low = desc.lower()
    for name in LANG_NAMES:
        if re.search(r"\b" + re.escape(name) + r"\b", low):
            return name
    return None


def parse_lua_text(content: str):
    """Parse a Hubcap LUA file. Returns dict(appid, game_name, buildid,
    depots{id:{key,desc,size}}, dlcs{id:desc}, lua_manifests{depot:mid},
    manifest_sizes{depot:bytes}, has_token, token)."""
    result = {
        "appid": None,
        "game_name": None,
        "buildid": None,
        "depots": {},
        "dlcs": {},
        "lua_manifests": {},
        "manifest_sizes": {},
        "has_token": False,
        "token": None,
    }
    if not content or "addappid" not in content.lower():
        raise EngineError("E_LUA", "LUA file is invalid: no 'addappid' entries found.")
    matches = list(_ADDAPPID_RE.finditer(content))
    if not matches:
        raise EngineError("E_LUA", "LUA file is invalid: no 'addappid' entries found.")

    first = matches.pop(0)
    first_args = [a.strip() for a in first.group(1).strip().split(",")]
    if not first_args or not first_args[0]:
        raise EngineError("E_LUA", "LUA file is invalid: first addappid has no appid.")
    result["appid"] = first_args[0].strip('"').strip()
    comment = first.group(2)
    name_match = re.search(r"--\s*(.*)", comment)
    if name_match and name_match.group(1).strip():
        result["game_name"] = name_match.group(1).strip()

    sections = [(m.start(), m.group(1)) for m in _SECTION_RE.finditer(content)]
    starts = [start for start, _ in sections]
    for m in matches:
        args = [a.strip() for a in m.group(1).strip().split(",")]
        if not args or not args[0]:
            continue
        app_id = args[0].strip('"').strip()
        desc_match = re.search(r"--\s*(.*)", m.group(2))
        desc = desc_match.group(1).strip() if desc_match else "Depot %s" % app_id
        key = ""
        if len(args) > 2:
            key = args[2].strip().strip('"').strip()
        if key:
            at = bisect.bisect(starts, m.start()) - 1
            result["depots"][app_id] = {
                "key": "" if key == _NO_KEY else key,
                "desc": desc,
                "dlcappid": sections[at][1] if at >= 0 else None,
            }
        else:
            result["dlcs"][app_id] = desc

    for m in _SETMANIFEST_RE.finditer(content):
        depot_id = m.group(1).strip()
        manifest_id = m.group(2).strip()
        size = m.group(3).strip()
        if manifest_id:
            result["lua_manifests"][depot_id] = manifest_id
        if size and size.isdigit():
            result["manifest_sizes"][depot_id] = int(size)

    token_match = _ADDTOKEN_RE.search(content)
    if token_match:
        result["has_token"] = True
        result["token"] = token_match.group(1)

    build_match = _BUILD_RE.search(content)
    if build_match:
        result["buildid"] = build_match.group(1)

    if not result["game_name"]:
        result["game_name"] = "App_%s" % result["appid"]
    return result


def _zip_manifest_map(names):
    """Map depot -> (manifest_id, entry_name) from zip entry names."""
    manifests = {}
    for name in names:
        base = os.path.basename(name)
        if not base.lower().endswith(".manifest"):
            continue
        stem = base[: -len(".manifest")]
        if "_" not in stem:
            continue
        depot, mid = stem.rsplit("_", 1)
        if not depot.isdigit() or not mid.isdigit():
            continue
        manifests[depot] = {"manifest_id": mid, "entry": name, "basename": base}
    return manifests


class GameInfo:
    """Parsed Hubcap zip."""

    def __init__(self):
        self.zip_path = None
        self.lua_entry = None
        self.appid = None
        self.game_name = None
        self.buildid = None
        self.depots = {}          # id -> {key, desc, size, manifest, manifest_file, os, lang, ...}
        self.depot_order = []     # LUA order
        self.dlcs = {}
        self.manifests = {}       # depot -> manifest_id
        self.manifest_entries = {}  # depot -> zip entry name
        self.manifest_files = {}  # depot -> basename
        self.has_token = False
        self.warnings = []
        self._token = None

    def to_listing(self):
        depots_out = []
        for depot_id in self.depot_order:
            d = self.depots[depot_id]
            entry = {
                "id": depot_id,
                "desc": d["desc"],
                "size": d.get("size"),
                "size_human": human_size(d.get("size")),
                "os": d.get("os"),
                "lang": d.get("lang"),
                "manifest": d.get("manifest"),
                "manifest_file": d.get("manifest_file"),
                "has_key": bool(d.get("key")),
                "available": bool(d.get("available")),
                "dlcappid": d.get("dlcappid"),
                "blacklisted": bool(d.get("blacklisted")),
                "is_soundtrack": bool(d.get("is_soundtrack")),
                "selectable": bool(d.get("selectable")),
                "files": d.get("files"),
                "uncompressed_size": d.get("uncompressed_size"),
            }
            depots_out.append(entry)
        return {
            "engine_version": None,  # filled by CLI
            "zip": self.zip_path,
            "lua": self.lua_entry,
            "appid": self.appid,
            "game_name": self.game_name,
            "buildid": self.buildid,
            "has_token": self.has_token,
            "depots": depots_out,
            "manifests": dict(self.manifests),
            "dlcs": dict(self.dlcs),
            "warnings": list(self.warnings),
        }


def load_zip(zip_path, parse_manifests=True, sink=None):
    """Read a Hubcap zip and return a GameInfo (raises EngineError on failure)."""
    if not zip_path or not os.path.isfile(zip_path):
        raise EngineError("E_ZIP", "Zip file not found: %s" % zip_path, {"path": zip_path})
    try:
        zf = zipfile.ZipFile(zip_path, "r")
    except zipfile.BadZipFile as exc:
        raise EngineError("E_ZIP", "Invalid zip file: %s" % exc, {"path": zip_path})
    except OSError as exc:
        raise EngineError("E_ZIP", "Cannot open zip: %s" % exc, {"path": zip_path})

    info = GameInfo()
    info.zip_path = zip_path
    with zf:
        names = [n for n in zf.namelist() if not n.startswith("__MACOSX/") and not n.endswith("/")]
        lua_names = sorted(
            [n for n in names if n.lower().endswith(".lua") and "/__MACOSX/" not in n],
            key=lambda n: (n.count("/"), n),
        )
        if not lua_names:
            raise EngineError("E_ZIP", "No .lua file found in the zip archive.", {"path": zip_path})
        if len(lua_names) > 1:
            info.warnings.append("Multiple .lua files in zip; using %s" % lua_names[0])
        info.lua_entry = lua_names[0]
        try:
            lua_content = zf.read(lua_names[0]).decode("utf-8", "replace")
        except (OSError, KeyError) as exc:
            raise EngineError("E_ZIP", "Cannot read LUA from zip: %s" % exc)
        parsed = parse_lua_text(lua_content)
        info.appid = parsed["appid"]
        info.game_name = parsed["game_name"]
        info.buildid = parsed["buildid"]
        info.has_token = parsed["has_token"]
        info._token = parsed["token"]
        info.dlcs = parsed["dlcs"]

        manifest_map = _zip_manifest_map(names)
        for entry in manifest_map.values():
            info.manifest_entries[entry["basename"]] = entry["entry"]
        # store by depot for lookup
        depot_manifest_entries = {dep: e for dep, e in manifest_map.items()}

        for depot_id in parsed["depots"]:
            raw = parsed["depots"][depot_id]
            desc = raw["desc"]
            d = {
                "key": raw["key"],
                "dlcappid": raw["dlcappid"],
                "desc": desc,
                "os": infer_os(desc),
                "lang": infer_lang(desc),
                "is_soundtrack": bool(SOUNDTRACK_RE.search(desc)),
                "blacklisted": int(depot_id) in DEPOT_BLACKLIST if depot_id.isdigit() else False,
                "manifest": None,
                "manifest_file": None,
                "entry": None,
                "size": parsed["manifest_sizes"].get(depot_id),
                "files": None,
                "uncompressed_size": None,
            }
            entry = depot_manifest_entries.get(depot_id)
            lua_mid = parsed["lua_manifests"].get(depot_id)
            if entry:
                d["manifest"] = entry["manifest_id"]
                d["manifest_file"] = entry["basename"]
                d["entry"] = entry["entry"]
                if lua_mid and lua_mid != entry["manifest_id"]:
                    info.warnings.append(
                        "Depot %s: manifest id in filename (%s) differs from LUA setManifestid (%s); using filename."
                        % (depot_id, entry["manifest_id"], lua_mid)
                    )
            elif lua_mid:
                d["manifest"] = lua_mid
                info.warnings.append(
                    "Depot %s: LUA references manifest %s but no manifest file was found in the zip."
                    % (depot_id, lua_mid)
                )
            else:
                info.warnings.append("Depot %s: no manifest file found in the zip." % depot_id)
            d["available"] = bool(d["manifest_file"] and d["key"])
            d["selectable"] = bool(
                d["available"] and not d["blacklisted"] and not d["is_soundtrack"]
            )
            info.depots[depot_id] = d
            info.depot_order.append(depot_id)
            if d["manifest"]:
                info.manifests[depot_id] = d["manifest"]

        # Manifest sizes / file counts (also gives a fallback size when LUA lacks setManifestid).
        if parse_manifests:
            for depot_id, d in info.depots.items():
                entry_name = d.get("entry")
                if not entry_name:
                    continue
                try:
                    blob = zf.read(entry_name)
                    _, meta = manifestinfo.parse_manifest_bytes(blob)
                    d["files"] = meta["file_count"]
                    d["uncompressed_size"] = meta["total_size"]
                    if not d.get("size"):
                        d["size"] = meta["total_size"]
                except Exception as exc:  # pragma: no cover - defensive
                    info.warnings.append(
                        "Depot %s: could not parse manifest (%s)" % (depot_id, exc)
                    )

        if not info.appid:
            raise EngineError("E_LUA", "Could not determine appid from LUA.")
        if not info.depots:
            info.warnings.append("LUA parsing did not identify any depots with keys.")
    return info


def safe_folder_name(name: str, fallback: str) -> str:
    s = (name or "").strip()
    s = s.replace("/", "-").replace("\\", "-")
    s = "".join(ch for ch in s if ch >= " " and ch != "\x7f")
    s = re.sub(r"\s+", " ", s).strip(" .")
    if not s:
        s = fallback
    return s


def build_download_plan(info: GameInfo, appid=None, depots_arg=None, dest_arg=None,
                        game_name_override=None):
    """Resolve appid/depots/dest for a download. Returns dict:
    {appid, game_name, dest, depots:[{id, key, desc, manifest, manifest_file, entry, size}],
     manifests, warnings}
    """
    if appid is not None and str(appid).strip():
        appid_s = str(appid).strip()
        if info.appid and appid_s != str(info.appid):
            raise EngineError(
                "E_DEPOT",
                "appid mismatch: zip is for %s but --appid %s was given" % (info.appid, appid_s),
                {"zip_appid": info.appid, "appid": appid_s},
            )
    else:
        appid_s = str(info.appid)

    tokens = []
    for item in depots_arg or []:
        for tok in str(item).split(","):
            tok = tok.strip()
            if tok:
                tokens.append(tok)
    if not tokens:
        raise EngineError("E_USAGE", "--depot is required (comma separated ids, or 'all')")

    selected = []
    if any(t.lower() == "all" for t in tokens):
        selected = [d for d in info.depot_order if info.depots[d].get("selectable")]
        if not selected:
            selected = [d for d in info.depot_order if info.depots[d].get("available")]
        skipped = [d for d in info.depot_order if d not in selected]
        if skipped:
            info.warnings.append(
                "Skipped depots (blacklisted/soundtrack/missing manifest): %s" % ", ".join(skipped)
            )
    else:
        seen = set()
        for tok in tokens:
            if tok in seen:
                continue
            seen.add(tok)
            d = info.depots.get(tok)
            if d is None:
                if tok in info.dlcs:
                    raise EngineError(
                        "E_DEPOT",
                        "Depot %s is a DLC/app entry without a depot key in the LUA; download the DLC appid separately."
                        % tok,
                        {"depot": tok, "available": info.depot_order},
                    )
                raise EngineError(
                    "E_DEPOT",
                    "Unknown depot %s (available with keys: %s)" % (tok, ", ".join(info.depot_order)),
                    {"depot": tok, "available": info.depot_order},
                )
            if not d.get("manifest_file"):
                raise EngineError(
                    "E_DEPOT",
                    "No manifest file for depot %s in the zip." % tok,
                    {"depot": tok, "manifest": d.get("manifest")},
                )
            if not d.get("key"):
                raise EngineError("E_DEPOT", "No key for depot %s in the zip." % tok, {"depot": tok})
            selected.append(tok)

    plan_depots = []
    for tok in selected:
        d = info.depots[tok]
        plan_depots.append(
            {
                "id": tok,
                "key": d["key"],
                "desc": d["desc"],
                "manifest": d["manifest"],
                "manifest_file": d["manifest_file"],
                "entry": d["entry"],
                "size": d.get("size"),
            }
        )

    game_name = (game_name_override or info.game_name or ("App_%s" % appid_s)).strip()
    fallback = "App_%s" % appid_s
    if dest_arg is not None and str(dest_arg).strip():
        dest = str(dest_arg).strip()
        if not dest.startswith("/"):
            raise EngineError("E_USAGE", "--dest must be an absolute path (got %r)" % dest)
        dest = dest.rstrip("/") or "/"
    else:
        dest = "/sdcard/Games/Pc/" + safe_folder_name(game_name, fallback)

    return {
        "appid": appid_s,
        "game_name": game_name,
        "buildid": info.buildid,
        "dest": dest,
        "depots": plan_depots,
        "manifests": {d["id"]: d["manifest"] for d in plan_depots},
        "warnings": list(info.warnings),
    }
