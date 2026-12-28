#!/system/bin/sh
# Remove mounts left under <engine>/rootfs by root+chroot mode (orphan cleanup).
# Usage: cleanup-mounts.sh <engine_dir>
ENGINE_DIR="${1:-}"
if [ -z "$ENGINE_DIR" ]; then
  echo "usage: cleanup-mounts.sh <engine_dir>" >&2
  exit 2
fi
ROOT="$ENGINE_DIR/rootfs"
for p in app sdcard sys dev proc tmp etc/resolv.conf; do
  if umount "$ROOT/$p" 2>/dev/null; then
    echo "unmounted $p"
  fi
done
exit 0
