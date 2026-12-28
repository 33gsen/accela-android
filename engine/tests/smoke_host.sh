#!/usr/bin/env bash
# Smoke test local no PC (sem Thor), usando um ACCELA_HOME x64 preparado.
#
# Pre-req: um diretório ACCELA_HOME com:
#   dotnet/   -> .NET 9 runtime linux-x64
#   deps/     -> deps do ACCELA (DepotDownloader, Steamless, Goldberg)
#   engine/   -> cópia de engine/build/files/engine
# Exemplo de preparo (ver README §6):
#   WORK="$HOME/accela-engine-work"
#   ACCELA_HOME="$WORK/host/accela"   # já preparado neste workspace
#
# Uso: ACCELA_HOME=... bash engine/tests/smoke_host.sh [zip_fear_hunger] [zip_vholume]
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ENGINE="$(cd "$HERE/.." && pwd)"
ACCELA_HOME="${ACCELA_HOME:?set ACCELA_HOME to an x64 harness dir (see header)}"
ZIP_FH="${1:-$HOME/Downloads/1002300.zip}"
ZIP_VH="${2:-$HOME/Downloads/4131730.zip}"
RUN="python3 $ACCELA_HOME/engine/run.py"
TMP="${TMPDIR:-/tmp}/accela-smoke-$$"
mkdir -p "$TMP"
trap 'rm -rf "$TMP"' EXIT

echo "== version"; $RUN --version
echo "== health (host: /sdcard warnings expected)"; $RUN --health | python3 -c "import json,sys; h=json.load(sys.stdin); print('ok=',h['ok'],'errors=',h['errors']); assert h['ok']"

if [ -f "$ZIP_FH" ]; then
  echo "== list F&H"; $RUN list "$ZIP_FH" | python3 -c "import json,sys; d=json.load(sys.stdin); print(d['appid'],d['game_name'],len(d['depots']),d['manifests']); assert d['appid']=='1002300' and len(d['depots'])==4"
  echo "== genints selftest"; PYTHONPATH="$ACCELA_HOME/engine" python3 -c "from accela_engine import genints; assert genints.selftest(); print('genints selftest OK')"
  printf 'CREDITS_README.txt\nGame.exe\nwww\\index.html\nwww\\package.json\nwww\\fonts\\gamefont.css\n' > "$TMP/filelist.txt"
  echo "== E2E F&H subset + steamless + verify"
  $RUN download --zip "$ZIP_FH" --depot 1002301 --dest "$TMP/fh" --filelist "$TMP/filelist.txt" --steamless --verify-files --events-file "$TMP/fh.log" | tail -3
  grep -q '^DONE ' "$TMP/fh.log"; grep -q '"ok":true' "$TMP/fh.log"
  python3 -c "import json; l=[x for x in open('$TMP/fh.log') if x.startswith('DONE ')][0][5:]; d=json.loads(l); assert d['verify']['1002301']['ok']==5; print('F&H verify 5/5 OK')"
fi

if [ -f "$ZIP_VH" ]; then
  echo "== E2E VHOLUME steam_api64 + Goldberg" ; printf 'VHOLUME\\Plugins\\SteamIntegrationKit_5.4\\Source\\SteamSdk\\redistributable_bin\\win64\\steam_api64.dll\n' > "$TMP/filelist-vh.txt"
  $RUN download --zip "$ZIP_VH" --appid 4131730 --depot 4131731 --dest "$TMP/vh" --filelist "$TMP/filelist-vh.txt" --verify-files --events-file "$TMP/vh.log" > /dev/null
  grep -q '"goldberg_applied":true' "$TMP/vh.log"
  D="$TMP/vh/VHOLUME/Plugins/SteamIntegrationKit_5.4/Source/SteamSdk/redistributable_bin/win64"
  test -f "$D/steam_api64.dll.valve" && test -f "$D/steam_settings/steam_interfaces.txt" && test "$(cat "$D/steam_appid.txt")" = "4131730"
  echo "== goldberg --remove"
  $RUN goldberg --remove --dir "$TMP/vh" --events-file "$TMP/vh-rm.log" > /dev/null
  test ! -e "$D/steam_api64.dll.valve" && test ! -e "$D/steam_settings" && test -f "$D/steam_api64.dll"
  echo "VHOLUME Goldberg apply/remove OK"
fi
echo "ALL SMOKE TESTS PASSED"
