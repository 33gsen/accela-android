#!/usr/bin/env python3
"""Patch the Termux bionic `proot` binary so it runs outside Termux.

Two in-place ELF string patches (same byte length, NUL padded):
  * DT_RUNPATH "/data/data/com.termux/files/usr/lib" -> "$ORIGIN"
    (libs libtalloc.so / libandroid-shmem.so are shipped next to the binary)
  * DT_NEEDED "libtalloc.so.2" -> "libtalloc.so"
    (so the file can be named libtalloc.so, valid for Android jniLibs packaging)

The loader paths stay at the Termux default but are overridden at runtime via
PROOT_LOADER / PROOT_LOADER_32 (the host launcher exports PROOT_LOADER).
Usage: patch_proot.py <input proot> <output libproot.so>
"""
import sys

OLD_RUNPATH = b"/data/data/com.termux/files/usr/lib\x00"
NEW_RUNPATH = b"$ORIGIN\x00"
OLD_TALLOC = b"libtalloc.so.2\x00"
NEW_TALLOC = b"libtalloc.so\x00"


def patch(src, dst):
    data = bytearray(open(src, "rb").read())
    i = data.find(OLD_RUNPATH)
    if i < 0:
        raise SystemExit("RUNPATH string not found in %s" % src)
    data[i:i + len(OLD_RUNPATH)] = NEW_RUNPATH + b"\x00" * (len(OLD_RUNPATH) - len(NEW_RUNPATH))
    j = data.find(OLD_TALLOC)
    if j < 0:
        raise SystemExit("libtalloc.so.2 DT_NEEDED not found in %s" % src)
    data[j:j + len(OLD_TALLOC)] = NEW_TALLOC + b"\x00" * (len(OLD_TALLOC) - len(NEW_TALLOC))
    with open(dst, "wb") as fh:
        fh.write(data)
    print("patched %s -> %s (runpath@%d, talloc@%d)" % (src, dst, i, j))


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    patch(sys.argv[1], sys.argv[2])
