#!/usr/bin/env bash
# Reproducible build of the ACCELA embedded engine payload (engine/dist/).
#
# Usage:
#   bash engine/build/build_engine.sh [--skip-rootfs] [--skip-fetch]
#
# Inputs:
#   * ACCELA desktop source with deps (default /tmp/accela_src_copy/deps; override ACCELA_SRC=...)
#     - DepotDownloader.dll + SteamKit2/protobuf-net/QRCoder/System.IO.Hashing/ZstdSharp
#     - Steamless/ (Steamless.CLI.dll + API + 7 unpackers)
#     - Goldberg/ (windows/steam_api*.dll, linux/libsteam_api*.so, steam_settings/)
#   * Internet access on the PC for: Ubuntu 24.04.3 base rootfs, .NET 9.0.23 runtime linux-arm64,
#     Termux proot 5.1.107.105 + libtalloc + libandroid-shmem, Ubuntu lib debs,
#     proot-static x86_64 + qemu-aarch64-static (only to assemble the rootfs).
#   * ARM64 runtime is validated on the AYN Thor via ADB (see engine/INTEGRATION.md §10).
#
#   * PICS helper (`accela info`): engine/build/pics/AccelaPics is compiled with a .NET 9 SDK
#     (DOTNET_SDK=<dotnet>, default: `dotnet` on PATH or /tmp/dotnet9/dotnet) against the
#     SteamKit2.dll already in the rootfs. The result is cached in $CACHE/pics/<source hash>/,
#     so later rebuilds do not need the SDK.
#
# Work dir (large, outside /tmp): ${WORK:-$HOME/accela-engine-work}
# Outputs: engine/dist/{engine-payload.tar.gz,engine-manifest.json,SHA256SUMS,proot-jni/}
#
# The rootfs is built once (proot x86_64 + qemu-aarch64-static running apt inside the arm64
# rootfs). Reuse it with --skip-rootfs for faster rebuilds.
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ENGINE_DIR="$(cd "$HERE/.." && pwd)"
WORK="${WORK:-$HOME/accela-engine-work}"
ACCELA_SRC="${ACCELA_SRC:-/tmp/accela_src_copy}"
CACHE="$WORK/dl"
ROOTFS="$WORK/rootfs"
PAYLOAD="$WORK/payload"
OUT="$WORK/out/dist"
DIST="$ENGINE_DIR/dist"
SKIP_ROOTFS=0
SKIP_FETCH=0
for arg in "$@"; do
  case "$arg" in
    --skip-rootfs) SKIP_ROOTFS=1 ;;
    --skip-fetch) SKIP_FETCH=1 ;;
    *) echo "unknown arg: $arg" >&2; exit 2 ;;
  esac
done

UBUNTU_BASE_URL="https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/ubuntu-base-24.04.3-base-arm64.tar.gz"
DOTNET_URL="https://builds.dotnet.microsoft.com/dotnet/Runtime/9.0.23/dotnet-runtime-9.0.23-linux-arm64.tar.gz"
PROOT_DEB_URL="https://packages.termux.dev/apt/termux-main/pool/main/p/proot/proot_5.1.107.105_aarch64.deb"
TALLOC_DEB_URL="https://packages.termux.dev/apt/termux-main/pool/main/libt/libtalloc/libtalloc_2.5.0_aarch64.deb"
SHMEM_DEB_URL="https://packages.termux.dev/apt/termux-main/pool/main/liba/libandroid-shmem/libandroid-shmem_0.7_aarch64.deb"
PROOT_DEB="$CACHE/$(basename "$PROOT_DEB_URL")"
TALLOC_DEB="$CACHE/$(basename "$TALLOC_DEB_URL")"
SHMEM_DEB="$CACHE/$(basename "$SHMEM_DEB_URL")"
PROOT_X86_URL="https://github.com/proot-me/proot/releases/download/v5.5.0/proot"
QEMU_URL="https://github.com/multiarch/qemu-user-static/releases/download/v7.2.0-1/qemu-aarch64-static"
# Ubuntu noble arm64 .debs re-added after pruning (libssl is needed by .NET TLS; the rest by coreutils)
UBUNTU_DEBS=(
  "http://ports.ubuntu.com/ubuntu-ports/pool/main/o/openssl/libssl3t64_3.0.13-0ubuntu3.18_arm64.deb"
  "http://ports.ubuntu.com/ubuntu-ports/pool/main/libs/libselinux/libselinux1_3.5-2ubuntu2_arm64.deb"
  "http://ports.ubuntu.com/ubuntu-ports/pool/main/a/acl/libacl1_2.3.2-1build1_arm64.deb"
  "http://ports.ubuntu.com/ubuntu-ports/pool/main/a/attr/libattr1_2.5.2-1build1_arm64.deb"
  "http://ports.ubuntu.com/ubuntu-ports/pool/main/p/pcre2/libpcre2-8-0_10.42-4ubuntu2_arm64.deb"
)

log() { printf '\n==> %s\n' "$*"; }
fetch() { # fetch <url> <dest>
  local url="$1" dest="$2"
  [ -s "$dest" ] && return 0
  if [ "$SKIP_FETCH" = "1" ]; then
    echo "missing cached asset: $dest (run without --skip-fetch)" >&2
    exit 1
  fi
  mkdir -p "$(dirname "$dest")"
  echo "download $(basename "$dest")"
  curl -fsSL --retry 3 -o "$dest.part" "$url" && mv "$dest.part" "$dest"
}
extract_deb() { # extract_deb <deb> <destdir>
  local deb="$1" dest="$2"
  rm -rf "$dest"; mkdir -p "$dest"
  (cd "$dest" && ar x "$deb" && \
    if [ -f data.tar.zst ]; then zstd -dc data.tar.zst | tar -xf -; else tar -xf data.tar.xz; fi)
}

# --- 1. Fetch tools/assets ---------------------------------------------------
log "fetching tools and assets into $CACHE"
fetch "$UBUNTU_BASE_URL" "$CACHE/ubuntu-base-24.04.3-arm64.tar.gz"
fetch "$DOTNET_URL" "$CACHE/dotnet-runtime-9.0.23-linux-arm64.tar.gz"
fetch "$PROOT_DEB_URL" "$PROOT_DEB"
fetch "$TALLOC_DEB_URL" "$TALLOC_DEB"
fetch "$SHMEM_DEB_URL" "$SHMEM_DEB"
fetch "$PROOT_X86_URL" "$CACHE/proot-x86_64"
fetch "$QEMU_URL" "$CACHE/qemu-aarch64-static"
chmod +x "$CACHE/proot-x86_64" "$CACHE/qemu-aarch64-static"
for u in "${UBUNTU_DEBS[@]}"; do fetch "$u" "$CACHE/$(basename "$u")"; done

# --- 2. Rootfs (Ubuntu 24.04 arm64 minimal + python3) ------------------------
if [ "$SKIP_ROOTFS" = "0" ]; then
  log "building rootfs in $ROOTFS"
  rm -rf "$ROOTFS"; mkdir -p "$ROOTFS"
  tar -xzf "$CACHE/ubuntu-base-24.04.3-arm64.tar.gz" -C "$ROOTFS"
  cp /etc/resolv.conf "$ROOTFS/etc/resolv.conf"
  QEMU="$CACHE/qemu-aarch64-static"
  run_in_rootfs() {
    "$CACHE/proot-x86_64" -q "$QEMU" -S "$ROOTFS" -b /proc -b /dev -b /sys -b /etc/resolv.conf -w /root "$@"
  }
  run_in_rootfs /usr/bin/env DEBIAN_FRONTEND=noninteractive apt-get update
  run_in_rootfs /usr/bin/env DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends python3 ca-certificates
  log "pruning rootfs"
  rm -rf "$ROOTFS"/var/lib/apt/lists/* "$ROOTFS"/var/cache/apt/archives/*.deb "$ROOTFS"/var/cache/apt/*.bin \
         "$ROOTFS"/var/cache/debconf "$ROOTFS"/var/log/* "$ROOTFS"/host-rootfs "$ROOTFS"/root/* \
         "$ROOTFS"/tmp/* "$ROOTFS"/usr/share/doc "$ROOTFS"/usr/share/man "$ROOTFS"/usr/share/locale \
         "$ROOTFS"/usr/share/i18n "$ROOTFS"/usr/share/info "$ROOTFS"/usr/share/lintian "$ROOTFS"/usr/share/bug \
         "$ROOTFS"/usr/share/groff "$ROOTFS"/usr/share/zoneinfo "$ROOTFS"/usr/lib/locale
  find "$ROOTFS" -name '__pycache__' -type d -prune -exec rm -rf {} + 2>/dev/null || true
  mkdir -p "$ROOTFS"/tmp "$ROOTFS"/root "$ROOTFS"/dev "$ROOTFS"/proc "$ROOTFS"/sys
  # Drop unused heavy packages/libs (ICU: .NET runs invariant; perl/apt/dpkg/openssl bin not needed).
  rm -rf "$ROOTFS"/usr/lib/aarch64-linux-gnu/libicu* "$ROOTFS"/usr/bin/perl* "$ROOTFS"/usr/bin/apt* \
         "$ROOTFS"/usr/bin/dpkg* "$ROOTFS"/usr/bin/openssl "$ROOTFS"/usr/bin/ldd "$ROOTFS"/usr/lib/apt \
         "$ROOTFS"/usr/lib/dpkg "$ROOTFS"/usr/lib/aarch64-linux-gnu/perl* "$ROOTFS"/usr/share/perl* \
         "$ROOTFS"/usr/share/apt "$ROOTFS"/usr/share/dpkg "$ROOTFS"/var/lib/dpkg "$ROOTFS"/var/lib/apt \
         "$ROOTFS"/etc/apt "$ROOTFS"/var/cache/* "$ROOTFS"/var/log/* 2>/dev/null || true
  rm -rf "$ROOTFS"/usr/lib/aarch64-linux-gnu/libgnutls* "$ROOTFS"/usr/lib/aarch64-linux-gnu/libhogweed* \
         "$ROOTFS"/usr/lib/aarch64-linux-gnu/libnettle* "$ROOTFS"/usr/lib/aarch64-linux-gnu/libgmp* \
         "$ROOTFS"/usr/lib/aarch64-linux-gnu/libidn2* "$ROOTFS"/usr/lib/aarch64-linux-gnu/libunistring* \
         "$ROOTFS"/usr/lib/aarch64-linux-gnu/libtasn1* "$ROOTFS"/usr/lib/aarch64-linux-gnu/libp11-kit* \
         "$ROOTFS"/usr/lib/aarch64-linux-gnu/libgcrypt* "$ROOTFS"/usr/lib/aarch64-linux-gnu/libgpg-error* \
         "$ROOTFS"/usr/lib/aarch64-linux-gnu/libnpth* "$ROOTFS"/usr/lib/aarch64-linux-gnu/libassuan* \
         "$ROOTFS"/usr/lib/aarch64-linux-gnu/libksba* "$ROOTFS"/usr/lib/aarch64-linux-gnu/libsystemd* \
         "$ROOTFS"/usr/lib/aarch64-linux-gnu/libudev* "$ROOTFS"/usr/lib/aarch64-linux-gnu/libcap* \
         "$ROOTFS"/usr/lib/aarch64-linux-gnu/libaudit* "$ROOTFS"/usr/lib/aarch64-linux-gnu/libsepol* \
         "$ROOTFS"/usr/lib/aarch64-linux-gnu/libsemanage* "$ROOTFS"/usr/lib/aarch64-linux-gnu/libselinux* \
         "$ROOTFS"/usr/lib/aarch64-linux-gnu/libpam* "$ROOTFS"/usr/lib/aarch64-linux-gnu/libmount* \
         "$ROOTFS"/usr/lib/aarch64-linux-gnu/libblkid* "$ROOTFS"/usr/lib/aarch64-linux-gnu/libsmartcols* \
         "$ROOTFS"/usr/lib/aarch64-linux-gnu/libfdisk* "$ROOTFS"/usr/lib/aarch64-linux-gnu/libuuid* \
         "$ROOTFS"/usr/lib/aarch64-linux-gnu/libext2fs* "$ROOTFS"/usr/lib/aarch64-linux-gnu/libe2p* \
         "$ROOTFS"/usr/lib/aarch64-linux-gnu/libcom_err* "$ROOTFS"/usr/lib/aarch64-linux-gnu/libss* \
         "$ROOTFS"/usr/lib/aarch64-linux-gnu/libacl* "$ROOTFS"/usr/lib/aarch64-linux-gnu/libattr* \
         "$ROOTFS"/usr/lib/aarch64-linux-gnu/libproc2* "$ROOTFS"/usr/lib/aarch64-linux-gnu/libpcre2* \
         "$ROOTFS"/usr/lib/aarch64-linux-gnu/libxxhash* "$ROOTFS"/usr/lib/aarch64-linux-gnu/liblz4* \
         "$ROOTFS"/usr/lib/aarch64-linux-gnu/libzstd* "$ROOTFS"/usr/lib/aarch64-linux-gnu/libdb5* \
         "$ROOTFS"/usr/lib/aarch64-linux-gnu/libcrypt* "$ROOTFS"/usr/lib/aarch64-linux-gnu/libmd* \
         "$ROOTFS"/usr/lib/aarch64-linux-gnu/libssl* "$ROOTFS"/usr/lib/aarch64-linux-gnu/libcrypto* \
         "$ROOTFS"/usr/lib/aarch64-linux-gnu/libpcre2* 2>/dev/null || true
  for u in "${UBUNTU_DEBS[@]}"; do
    extract_deb "$CACHE/$(basename "$u")" "$CACHE/deb_$(basename "$u" .deb)"
    cp -a "$CACHE/deb_$(basename "$u" .deb)"/usr/lib/aarch64-linux-gnu/* "$ROOTFS/usr/lib/aarch64-linux-gnu/"
  done
  # .NET runtime + deps + guest engine
  mkdir -p "$ROOTFS/opt/accela"/{bin,engine,deps,dotnet}
  tar -xzf "$CACHE/dotnet-runtime-9.0.23-linux-arm64.tar.gz" -C "$ROOTFS/opt/accela/dotnet"
  rm -f "$ROOTFS"/opt/accela/dotnet/shared/Microsoft.NETCore.App/9.0.23/{libmscordaccore.so,libmscordbi.so,createdump,libcoreclrtraceptprovider.so}
  mkdir -p "$ROOTFS/opt/accela/deps"/{DepotDownloader,Steamless,Goldberg}
  cp "$ACCELA_SRC"/deps/{DepotDownloader.dll,DepotDownloader.deps.json,DepotDownloader.runtimeconfig.json,SteamKit2.dll,protobuf-net.dll,protobuf-net.Core.dll,QRCoder.dll,System.IO.Hashing.dll,ZstdSharp.dll} "$ROOTFS/opt/accela/deps/DepotDownloader/"
  cp -r "$ACCELA_SRC"/deps/Steamless/* "$ROOTFS/opt/accela/deps/Steamless/"
  rm -f "$ROOTFS"/opt/accela/deps/Steamless/*.pdb
  cp -r "$ACCELA_SRC"/deps/Goldberg/{windows,linux,steam_settings,steam_appid.txt} "$ROOTFS/opt/accela/deps/Goldberg/"
else
  log "reusing existing rootfs at $ROOTFS (--skip-rootfs)"
fi

# Always refresh engine sources + guest launcher + resolv.conf into the rootfs.
log "installing guest engine sources into rootfs"
rm -rf "$ROOTFS/opt/accela/engine"; mkdir -p "$ROOTFS/opt/accela/engine" "$ROOTFS/opt/accela/bin"
cp -r "$HERE/files/engine/." "$ROOTFS/opt/accela/engine/"
find "$ROOTFS/opt/accela/engine" -name '__pycache__' -type d -prune -exec rm -rf {} + 2>/dev/null || true
cp "$HERE/files/bin/accela-engine" "$ROOTFS/opt/accela/bin/accela-engine"
chmod 755 "$ROOTFS/opt/accela/bin/accela-engine" "$ROOTFS/opt/accela/engine/run.py"
cp "$HERE/files/etc/resolv.conf" "$ROOTFS/etc/resolv.conf"

# --- 2b. PICS helper (AccelaPics.dll, next to SteamKit2.dll) ------------------
log "PICS helper (AccelaPics)"
DD_DIR="$ROOTFS/opt/accela/deps/DepotDownloader"
PICS_SRC="$HERE/pics/AccelaPics"
PICS_KEY="$(cat "$PICS_SRC/Program.cs" "$PICS_SRC/AccelaPics.csproj" "$DD_DIR/SteamKit2.dll" | sha256sum | cut -c1-16)"
PICS_OUT="$CACHE/pics/$PICS_KEY"
if [ ! -s "$PICS_OUT/AccelaPics.dll" ] || [ ! -s "$PICS_OUT/AccelaPics.runtimeconfig.json" ]; then
  SDK="${DOTNET_SDK:-}"
  if [ -z "$SDK" ]; then
    for cand in "$(command -v dotnet || true)" /tmp/dotnet9/dotnet; do
      if [ -n "$cand" ] && [ -x "$cand" ] && "$cand" --list-sdks 2>/dev/null | grep -q '^9\.'; then SDK="$cand"; break; fi
    done
  fi
  if [ -z "$SDK" ]; then
    echo "a .NET 9 SDK is needed to build AccelaPics: set DOTNET_SDK=/path/to/dotnet" >&2
    exit 1
  fi
  PICS_BUILD="$WORK/pics-build"
  rm -rf "$PICS_BUILD"; mkdir -p "$PICS_BUILD/src" "$PICS_OUT"
  cp "$PICS_SRC/Program.cs" "$PICS_SRC/AccelaPics.csproj" "$PICS_BUILD/src/"
  DOTNET_CLI_TELEMETRY_OPTOUT=1 DOTNET_NOLOGO=1 "$SDK" build "$PICS_BUILD/src/AccelaPics.csproj" \
    -c Release -o "$PICS_BUILD/out" -p:SteamKitDir="$DD_DIR"
  cp "$PICS_BUILD/out/AccelaPics.dll" "$PICS_BUILD/out/AccelaPics.runtimeconfig.json" "$PICS_OUT/"
fi
cp "$PICS_OUT/AccelaPics.dll" "$PICS_OUT/AccelaPics.runtimeconfig.json" "$DD_DIR/"

# --- 3. proot (bionic, patched) + host files ---------------------------------
log "preparing proot + host launcher"
rm -rf "$PAYLOAD"; mkdir -p "$PAYLOAD"/{proot,etc,rootfs}
extract_deb "$PROOT_DEB" "$CACHE/proot_extract"
extract_deb "$TALLOC_DEB" "$CACHE/talloc_extract"
extract_deb "$SHMEM_DEB" "$CACHE/shmem_extract"
PRE="$CACHE/proot_extract/data/data/com.termux/files/usr"
python3 "$HERE/tools/patch_proot.py" "$PRE/bin/proot" "$PAYLOAD/proot/libproot.so"
cp -L "$CACHE/talloc_extract/data/data/com.termux/files/usr/lib/libtalloc.so.2.5.0" "$PAYLOAD/proot/libtalloc.so"
cp "$CACHE/shmem_extract/data/data/com.termux/files/usr/lib/libandroid-shmem.so" "$PAYLOAD/proot/libandroid-shmem.so"
cp "$PRE/libexec/proot/loader" "$PAYLOAD/proot/loader"
cp "$PRE/libexec/proot/loader32" "$PAYLOAD/proot/loader32"
cp "$HERE/files/bin/accela" "$PAYLOAD/accela"
cp "$HERE/files/bin/run-root.sh" "$PAYLOAD/run-root.sh"
cp "$HERE/files/bin/cleanup-mounts.sh" "$PAYLOAD/cleanup-mounts.sh"
cp "$HERE/files/etc/resolv.conf" "$PAYLOAD/etc/resolv.conf"
chmod 755 "$PAYLOAD/accela" "$PAYLOAD/run-root.sh" "$PAYLOAD/cleanup-mounts.sh" "$PAYLOAD/proot/"*
cp -a "$ROOTFS/." "$PAYLOAD/rootfs/"
cp "$ENGINE_DIR/VERSION" "$PAYLOAD/VERSION"
python3 - "$HERE/ENGINE.json.tmpl" "$PAYLOAD/ENGINE.json" "$PAYLOAD" <<'PY'
import hashlib, json, os, sys
tmpl, out, base = sys.argv[1], sys.argv[2], sys.argv[3]
d = json.load(open(tmpl))
keys = list(d['files_sha256'])
for k in keys:
    p = os.path.join(base, k)
    d['files_sha256'][k] = hashlib.sha256(open(p, 'rb').read()).hexdigest()
json.dump(d, open(out, 'w'), indent=2, ensure_ascii=False)
PY

# --- 4. deterministic tar.gz + manifest --------------------------------------
log "packing payload (tar.gz -9)"
rm -rf "$OUT"; mkdir -p "$OUT/proot-jni"
TAR="$OUT/engine-payload.tar.gz"
tar --sort=name --mtime='2026-12-16 00:00:00 UTC' --owner=0 --group=0 --numeric-owner \
    -C "$PAYLOAD" -cf - . | gzip -9n > "$TAR"
cp "$PAYLOAD/proot/libproot.so" "$PAYLOAD/proot/libtalloc.so" \
   "$PAYLOAD/proot/libandroid-shmem.so" "$OUT/proot-jni/"
cp "$PAYLOAD/proot/loader" "$OUT/proot-jni/libprootloader.so"
cp "$PAYLOAD/proot/loader32" "$OUT/proot-jni/libprootloader32.so"

python3 - "$PAYLOAD" "$TAR" "$OUT/engine-manifest.json" "$ENGINE_DIR/VERSION" <<'PY'
import hashlib, json, os, sys, time
payload, tar, out, ver = sys.argv[1:5]
def sha(p):
    h = hashlib.sha256()
    with open(p, 'rb') as f:
        for c in iter(lambda: f.read(1 << 20), b''):
            h.update(c)
    return h.hexdigest()
files = 0; total = 0; links = 0
for root, dirs, fs in os.walk(payload):
    for f in fs:
        p = os.path.join(root, f)
        if os.path.islink(p):
            links += 1; continue
        files += 1; total += os.path.getsize(p)
eng = json.load(open(os.path.join(payload, 'ENGINE.json')))
dep = os.path.join(payload, 'rootfs/opt/accela/deps')
manifest = {
    'name': 'accela-engine', 'version': open(ver).read().strip(),
    'protocol': eng['protocol'], 'engine_client_contract': 'v1',
    'built_utc': time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime()),
    'artifact': {
        'path': 'engine-payload.tar.gz', 'sha256': sha(tar),
        'size_bytes': os.path.getsize(tar), 'size_mib': round(os.path.getsize(tar) / 1048576, 2),
        'format': 'tar.gz (toybox tar -xzf compatible; preserves symlinks and exec bits)',
        'asset_name': 'engine-payload.tgz',
        'asset_note': 'AGP mergeAssets gunzips assets ending in .gz; embed this gzip file as assets/engine/engine-payload.tgz (tar -xzf works the same)',
        'uncompressed_bytes': total, 'uncompressed_mib': round(total / 1048576, 2),
        'regular_files': files, 'symlinks': links,
    },
    'extract': {
        'target': '<app filesDir>/engine',
        'command': '/system/bin/tar -xzf <payload> -C <filesDir>/engine -o',
        'asset_path': 'assets/engine/engine-payload.tgz',
        'estimated_time_s_thor': '3-8', 'free_space_needed_mb': 200,
        'note': 'payload top-level contains accela, rootfs/, proot/, etc/, run-root.sh, cleanup-mounts.sh, ENGINE.json, VERSION; embed the gzip as engine-payload.tgz (not .gz) in assets/engine/',
    },
    'layout': eng['layout'], 'assets': eng['assets'], 'files_sha256': eng['files_sha256'],
    'dependencies_sha256': {
        'depotdownloader_dll': sha(os.path.join(dep, 'DepotDownloader/DepotDownloader.dll')),
        'accela_pics_dll': sha(os.path.join(dep, 'DepotDownloader/AccelaPics.dll')),
        'steamless_cli_dll': sha(os.path.join(dep, 'Steamless/Steamless.CLI.dll')),
        'goldberg_win_steam_api64_dll': sha(os.path.join(dep, 'Goldberg/windows/steam_api64.dll')),
        'goldberg_win_steam_api_dll': sha(os.path.join(dep, 'Goldberg/windows/steam_api.dll')),
        'goldberg_linux_libsteam_api64_so': sha(os.path.join(dep, 'Goldberg/linux/libsteam_api64.so')),
        'goldberg_linux_libsteam_api_so': sha(os.path.join(dep, 'Goldberg/linux/libsteam_api.so')),
    },
    'proot_jni_fallback': {
        'dir': 'proot-jni/', 'files': ['libproot.so', 'libtalloc.so', 'libandroid-shmem.so',
                                       'libprootloader.so', 'libprootloader32.so'],
        'note': 'only needed if targetSdk>=29; set ACCELA_PROOT_DIR=<nativeLibraryDir> ACCELA_PROOT_LOADER=<nativeLibraryDir>/libprootloader.so (requires useLegacyPackaging=true / extractNativeLibs=true)',
    },
    'formats': {
        'events': 'PHASE/LOG/PROGRESS/DONE/FAILED lines (stdout + --events-file)',
        'list': 'JSON object with depots[{id,desc,size,size_human,os,lang,manifest,manifest_file,has_key,available,blacklisted,is_soundtrack,selectable,files,uncompressed_size}], manifests, dlcs, warnings',
        'info': 'JSON object with apps{appid:{appid,name,type,parent,buildid,branch,time_updated,time_build_updated,change_number,depots[{id,name,oslist,osarch,language,dlcappid,depotfromapp,sharedinstall,manifest{gid,size,download}}]}}, errors{appid:{code,message}}',
        'health': 'JSON object with checks{rootfs,python,mode,proot,root,dotnet,depotdownloader,pics,steamless,goldberg,genints,storage,dns}, label, lines, errors, warnings',
    },
}
json.dump(manifest, open(out, 'w'), indent=2, ensure_ascii=False)
print('payload: %s (%.2f MiB), sha256=%s' % (tar, manifest['artifact']['size_mib'], manifest['artifact']['sha256']))
PY

# --- 5. publish to engine/dist ----------------------------------------------
log "publishing to $DIST"
mkdir -p "$DIST"
cp -f "$OUT/engine-payload.tar.gz" "$OUT/engine-manifest.json" "$DIST/"
rm -rf "$DIST/proot-jni"; cp -r "$OUT/proot-jni" "$DIST/proot-jni"
( cd "$DIST" && { sha256sum engine-payload.tar.gz; sha256sum engine-manifest.json; sha256sum proot-jni/*; } > SHA256SUMS )
echo "OK: $DIST/engine-payload.tar.gz"
ls -lh "$DIST"
