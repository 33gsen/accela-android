"""Steam depot manifest (.manifest) parser used for sizes, file lists and
optional post-download SHA1 verification.

Binary layout of a Steam depot manifest as produced by Hubcap/SteamKit2:
  [0..4)   magic 0x71F617D0 (little endian)
  [4..8)   payload length (little endian)
  [8..8+n) protobuf DepotManifest message (top-level field 1 = repeated File)
  trailing 69 bytes signature/trailer (ignored)

File message fields:
  1 = filename (string, backslash separated on Windows depots)
  2 = size (uint64, uncompressed bytes)
  3 = flags (uint32; bit 0x40 marks a directory)
  4 = hash (20 bytes, "file hash" -- NOT the content SHA1)
  5 = sha_content (20 bytes, SHA1 of the file content)  [optional]
"""
import hashlib
import os
import struct

MANIFEST_MAGIC = 0x71F617D0
METADATA_MAGIC = 0x1F4812BE
FLAG_DIRECTORY = 0x40


class ManifestError(ValueError):
    pass


def _read_varint(buf, pos, end):
    result = 0
    shift = 0
    while True:
        if pos >= end:
            raise ManifestError("truncated varint")
        b = buf[pos]
        pos += 1
        result |= (b & 0x7F) << shift
        if not (b & 0x80):
            return result, pos
        shift += 7
        if shift > 70:
            raise ManifestError("varint too long")


def _fields(buf, start, end):
    pos = start
    while pos < end:
        tag, pos = _read_varint(buf, pos, end)
        field = tag >> 3
        wire = tag & 7
        if wire == 0:
            value, pos = _read_varint(buf, pos, end)
            yield field, wire, value
        elif wire == 1:
            if pos + 8 > end:
                raise ManifestError("truncated fixed64")
            yield field, wire, buf[pos : pos + 8]
            pos += 8
        elif wire == 2:
            length, pos = _read_varint(buf, pos, end)
            if pos + length > end:
                raise ManifestError("truncated length-delimited field")
            yield field, wire, (pos, pos + length)
            pos += length
        elif wire == 5:
            if pos + 4 > end:
                raise ManifestError("truncated fixed32")
            yield field, wire, buf[pos : pos + 4]
            pos += 4
        else:
            raise ManifestError("unsupported wire type %d (field %d)" % (wire, field))


def parse_manifest_bytes(data: bytes):
    """Return (files, meta) where files is a list of dicts.

    Each file dict: {name, size, flags, is_dir, hash, sha_content}.
    meta: {magic, payload_len, file_count, dir_count, total_size, trailer_len}
    """
    if len(data) < 8:
        raise ManifestError("manifest too short")
    magic, payload_len = struct.unpack("<II", data[:8])
    if magic != MANIFEST_MAGIC:
        raise ManifestError("bad manifest magic 0x%08X" % magic)
    end = 8 + payload_len
    if end > len(data):
        raise ManifestError("manifest payload exceeds file size")
    files = []
    for field, wire, value in _fields(data, 8, end):
        if field != 1 or wire != 2:
            continue
        s, e = value
        name = ""
        size = 0
        flags = 0
        file_hash = None
        sha_content = None
        for f2, w2, v2 in _fields(data, s, e):
            if f2 == 1 and w2 == 2:
                name = data[v2[0] : v2[1]].decode("utf-8", "replace")
            elif f2 == 2 and w2 == 0:
                size = v2
            elif f2 == 3 and w2 == 0:
                flags = v2
            elif f2 == 4 and w2 == 2:
                file_hash = data[v2[0] : v2[1]].hex()
            elif f2 == 5 and w2 == 2:
                sha_content = data[v2[0] : v2[1]].hex()
        files.append(
            {
                "name": name,
                "size": size,
                "flags": flags,
                "is_dir": bool(flags & FLAG_DIRECTORY) or (size == 0 and name.endswith("\\")),
                "hash": file_hash,
                "sha_content": sha_content,
            }
        )
    real_files = [f for f in files if not f["is_dir"]]
    meta = {
        "magic": magic,
        "payload_len": payload_len,
        "file_count": len(real_files),
        "dir_count": len(files) - len(real_files),
        "total_size": sum(f["size"] for f in real_files),
        "trailer_len": len(data) - end,
        "names_encrypted": _names_encrypted(data, end),
    }
    return files, meta


def _names_encrypted(data, pos):
    """The metadata section (after the payload) says whether file names still need the depot key."""
    if pos + 8 > len(data):
        return False
    magic, length = struct.unpack("<II", data[pos : pos + 8])
    if magic != METADATA_MAGIC or pos + 8 + length > len(data):
        return False
    return any(f == 4 and w == 0 and v for f, w, v in _fields(data, pos + 8, pos + 8 + length))


def parse_manifest_file(path: str):
    with open(path, "rb") as fh:
        return parse_manifest_bytes(fh.read())


def summarize_file(path: str):
    _, meta = parse_manifest_file(path)
    return meta


def _norm(name: str) -> str:
    return name.replace("\\", "/").lstrip("./").lower()


def verify_directory(manifest_path: str, dest_dir: str, filelist=None):
    """Verify downloaded files in dest_dir against manifest sha_content.

    Only files that exist on disk are checked (so this also works for -filelist
    subset downloads). Paths are compared case-insensitively with '/' separators.

    Returns dict: {checked, ok, mismatched:[...], missing:[...], total_manifest_files}
    """
    files, _ = parse_manifest_file(manifest_path)
    wanted = None
    if filelist is not None:
        wanted = set(_norm(x.strip()) for x in filelist if x.strip())
    by_norm = {}
    for f in files:
        if f["is_dir"] or not f.get("sha_content"):
            continue
        key = _norm(f["name"])
        if wanted is not None and key not in wanted:
            continue
        by_norm[key] = f

    # Build on-disk index (skip engine/app internals).
    disk = {}
    skip_dirs = {".depotdownloader", ".accela", "steam_settings"}
    for root, dirs, names in os.walk(dest_dir):
        dirs[:] = [d for d in dirs if d.lower() not in skip_dirs]
        for n in names:
            full = os.path.join(root, n)
            rel = os.path.relpath(full, dest_dir).replace(os.sep, "/")
            disk[_norm(rel)] = full

    checked = 0
    ok = 0
    mismatched = []
    missing = []
    for key, f in by_norm.items():
        full = disk.get(key)
        if full is None:
            missing.append(f["name"])
            continue
        checked += 1
        h = hashlib.sha1()
        try:
            with open(full, "rb") as fh:
                while True:
                    chunk = fh.read(1024 * 1024)
                    if not chunk:
                        break
                    h.update(chunk)
        except OSError as exc:
            mismatched.append({"name": f["name"], "error": str(exc)})
            continue
        digest = h.hexdigest()
        if digest == f["sha_content"]:
            ok += 1
        else:
            mismatched.append(
                {
                    "name": f["name"],
                    "expected": f["sha_content"],
                    "actual": digest,
                }
            )
    return {
        "checked": checked,
        "ok": ok,
        "mismatched": mismatched,
        "missing": missing,
        "total_manifest_files": len(by_norm),
    }
