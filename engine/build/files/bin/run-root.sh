#!/system/bin/sh
# ACCELA engine root+chroot runner (OPT-IN mode: ACCELA_MODE=root / auto).
# Runs as real root via the device root helper (e.g. /data/local/tmp/thor).
# Mounts ONLY the minimum paths, and always unmounts them on exit (trap), because
# Android does not isolate mount namespaces for regular processes (toybox
# `unshare -m` is not available/effective here) -- mounts leak globally otherwise.
#
# Usage: run-root.sh <engine_dir> <app_files_dir> <args_file_name> <root_helper> [volume...]
#   volume: name of a removable volume (/storage/<volume>) to bind at the same path.
#   Any mount that fails ends in exit 90 and the launcher falls back to proot.
ENGINE_DIR="${1:-}"
APP_FILES_DIR="${2:-}"
ARGS_NAME="${3:-}"
ROOT_HELPER="${4:-}"
if [ $# -gt 4 ]; then shift 4; else set --; fi
STORAGE_ROOT="${ACCELA_STORAGE_ROOT:-/storage}"
PATH="/system/bin:/system/xbin:/vendor/bin:/product/bin:$PATH"
export PATH
ROOT="$ENGINE_DIR/rootfs"

cleanup() {
  for p in app sdcard sys dev proc tmp etc/resolv.conf; do
    umount "$ROOT/$p" 2>/dev/null
  done
  for m in "$ROOT$STORAGE_ROOT"/*; do
    [ -d "$m" ] && umount "$m" 2>/dev/null
  done
}

trap cleanup EXIT INT TERM HUP
# Remove stale mounts from a previous interrupted run before touching anything.
cleanup

if [ -z "$ENGINE_DIR" ] || [ ! -d "$ROOT" ]; then
  echo "ACCELA_ROOT_SETUP_FAILED: rootfs missing" >&2
  exit 90
fi
mkdir -p "$ROOT/proc" "$ROOT/dev" "$ROOT/sys" "$ROOT/sdcard" "$ROOT/app" "$ROOT/tmp" 2>/dev/null

FAIL=0
mount -t proc proc "$ROOT/proc" 2>/dev/null || FAIL=1
mount --bind /dev "$ROOT/dev" 2>/dev/null || FAIL=1
mount --bind /sys "$ROOT/sys" 2>/dev/null || FAIL=1
mount --bind /storage/emulated/0 "$ROOT/sdcard" 2>/dev/null || FAIL=1
for v in "$@"; do
  mkdir -p "$ROOT$STORAGE_ROOT/$v" 2>/dev/null
  mount --bind "$STORAGE_ROOT/$v" "$ROOT$STORAGE_ROOT/$v" 2>/dev/null || FAIL=1
done
if [ -n "$APP_FILES_DIR" ] && [ -d "$APP_FILES_DIR" ]; then
  mount --bind "$APP_FILES_DIR" "$ROOT/app" 2>/dev/null || true
fi
if [ -f "$ENGINE_DIR/etc/resolv.conf" ]; then
  mount --bind "$ENGINE_DIR/etc/resolv.conf" "$ROOT/etc/resolv.conf" 2>/dev/null || true
fi
mount --bind "$ENGINE_DIR/tmp" "$ROOT/tmp" 2>/dev/null || true

if [ "$FAIL" = "1" ]; then
  echo "ACCELA_ROOT_SETUP_FAILED: mount failed" >&2
  exit 90
fi

chroot "$ROOT" /usr/bin/env -i \
  PATH=/opt/accela/dotnet:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin \
  HOME=/root \
  LANG=C.UTF-8 \
  LC_ALL=C.UTF-8 \
  TMPDIR=/tmp \
  DOTNET_ROOT=/opt/accela/dotnet \
  ACCELA_HOME=/opt/accela \
  ACCELA_MODE=root-chroot \
  ACCELA_ROOT_HELPER="$ROOT_HELPER" \
  ACCELA_ENGINE_DIR="$ENGINE_DIR" \
  /opt/accela/bin/accela-engine --args-file "/tmp/$ARGS_NAME"
RC=$?
cleanup
exit $RC
