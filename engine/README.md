# ACCELA Android — Embedded Engine (`accela-engine 1.1.5`)

Motor embutido do ACCELA para o AYN Thor: recebe o zip do Hubcap (LUA + manifests), lista depots,
baixa via **DepotDownloaderMod 3.4.0** (.NET 9 ARM64), roda **Steamless** e aplica/remove
**Goldberg**, gravando em `/sdcard/Games/Pc/<Jogo>` ou em um cartão SD (`/storage/<volume>/...`).
**Sem Termux, sem PC, sem root** no caminho padrão (proot); root+chroot é opt-in.

> **Contrato para o app:** [`INTEGRATION.md`](INTEGRATION.md) (comandos, eventos, JSON, códigos de
> erro, extração/execução no Android, `meta.json`). Leia primeiro.

---

## 1. O que está pronto

- **Payload final**: [`dist/engine-payload.tar.gz`](dist/engine-payload.tar.gz) — **86.84 MiB**
  (`sha256 1335ec86e355f46c7c584ccd150a5abb40da0c7d7415ce6899d4fb8a07f0883a`), extrai para
  **240.92 MiB** (2 155 arquivos + 323 symlinks). Metadados/hashes em
  [`dist/engine-manifest.json`](dist/engine-manifest.json) e [`dist/SHA256SUMS`](dist/SHA256SUMS).
  Fallback `targetSdk≥29` em [`dist/proot-jni/`](dist/proot-jni/).
  **No APK**: copiar como `assets/engine/engine-payload.tgz` (o `mergeAssets` do AGP gunzipa
  assets terminados em `.gz`; conteúdo gzip idêntico, `tar -xzf` funciona igual) +
  `assets/engine/engine-manifest.json`. O `bridge/EngineAssets.kt` do app já usa esse layout.
- **Conteúdo**: rootfs Ubuntu 24.04.3 LTS arm64 mínimo (glibc 2.39, python3 3.12.3, OpenSSL
  3.0.13, ca-certificates, libstdc++6, zlib) + .NET 9.0.23 runtime linux-arm64 + DepotDownloaderMod
  3.4.0 (SteamKit2 etc.) + Steamless CLI (7 unpackers) + Goldberg (windows/linux/steam_settings) +
  orquestrador Python + **proot 5.1.107.105 bionic** (Termux, patchado: `RUNPATH=$ORIGIN`,
  `DT_NEEDED libtalloc.so`, loader via `PROOT_LOADER`) + launcher Android `accela`.
- **CLI**: `--version`, `--health`, `list`, `info`, `download`, `goldberg --apply|--remove`, `steamless`,
  `cleanup`; eventos `PHASE/LOG/PROGRESS/DONE/FAILED` em stdout e `--events-file`; códigos de saída
  estáveis; `list`/`info`/`--health`/`--version` em JSON puro.
- **Modos**: `proot` (default, app UID, sem root/mounts) e `root`/`auto` (opt-in via
  `ACCELA_MODE`, helper de root, mounts mínimos com cleanup em trap) — mesmo payload/CLI.
- **Port genints**: `generate_interfaces` em Python reproduz **exatamente** o
  `generate_interfaces_x64` (36 padrões, ordem, duplicatas) — validado em 3 DLLs reais e usado no
  Goldberg no lugar do binário x86.
- **Desde a 1.1.1:** bind de volume removível (cartão SD/USB) no mesmo caminho do host, com
  fail-fast se o volume não estiver montado; progresso, velocidade, tempo restante e retomada
  corretos (incluindo arquivos grandes no FAT32 e `cause:key` do zip com chave errada); DNS do
  aparelho/DNS privado via serviço de nomes local do app (`nscd` socket) e proxy HTTP
  (`ACCELA_PROXY`). Detalhes em [`INTEGRATION.md`](INTEGRATION.md) §4.2.1/§4.4.

## 2. Estrutura do repositório

```
engine/
  README.md            este arquivo
  INTEGRATION.md       contrato do app (fonte de verdade da integração)
  VERSION              versão do engine (1.1.5)
  dist/                artefatos prontos para o APK (payload, manifest, SHA256SUMS, proot-jni)
  build/
    build_engine.sh    build reproduzível (fetch + rootfs + payload + dist)
    ENGINE.json.tmpl   metadados do payload
    tools/patch_proot.py
    pics/AccelaPics/   helper PICS (C#, SteamKit2) compilado pelo build_engine.sh
    files/             fontes do orquestrador, launchers e resolv.conf
      bin/accela             launcher Android (proot default / root opt-in / cleanup)
      bin/run-root.sh        runner root+chroot com mounts mínimos + trap cleanup
      bin/cleanup-mounts.sh  limpeza de mounts órfãos
      bin/accela-engine      entrypoint guest (rootfs)
      etc/resolv.conf        DNS default (8.8.8.8/1.1.1.1/9.9.9.9; app pode sobrescrever)
      engine/run.py
      engine/accela_engine/
        cli.py               comandos e protocolo de eventos/JSON
        events.py            PHASE/LOG/PROGRESS/DONE/FAILED
        hubcap.py            parser LUA + manifests + lista de depots + plano
        manifestinfo.py      parser de manifest Steam (sizes/files/SHA1 verify)
        downloader.py        DepotDownloader + progresso ponderado por bytes
        goldberg.py          apply/remove (paridade ACCELA)
        steamless.py         descoberta de .exe + execução Steamless
        genints.py           port do generate_interfaces
        pics.py              `info`: roda o helper PICS e normaliza o JSON
        healthcheck.py       --health
        config.py, cancel.py, errors.py, version.py
  tests/               smoke tests (host/qemu) e testes offline
```

O build usa uma área de trabalho grande fora do repositório (por exemplo
`$HOME/accela-engine-work/`: `dl/` cache de downloads, `rootfs/`, `payload/`, `host/` harness x64,
`extracted-test/`, `gbtest*/`, `thor-test/`). Ela pode ser removida após o build; o payload final está
em `engine/dist/`.

## 3. Build reproduzível

```bash
bash engine/build/build_engine.sh            # completo (~10-20 min; rootfs via proot x86_64 + qemu)
bash engine/build/build_engine.sh --skip-rootfs   # reusa rootfs/work (~20 s; regenera payload/dist)
```

O script baixa (cache em `$WORK/dl`): Ubuntu base 24.04.3 arm64, `.NET 9.0.23` runtime
linux-arm64, debs do proot/libtalloc/libandroid-shmem (Termux), debs Ubuntu de runtime
(libssl3t64, libselinux1, libacl1, libattr1, libpcre2-8-0), proot x86_64 static e
qemu-aarch64-static (apenas para montar o rootfs no PC). Copia as deps do ACCELA desktop de
`ACCELA_SRC` (default `/tmp/accela_src_copy/deps`). Requisitos PC: `bash`, `curl`, `ar`, `zstd`,
`tar`, `gzip`, `python3`, ~1,5 GB livres, e um SDK .NET 9 para o
`AccelaPics` (`DOTNET_SDK=/caminho/dotnet`; o resultado fica em cache em `$WORK/dl/pics/`). O `.tar.gz` é determinístico (`--sort=name
--mtime='2026-12-16 00:00:00 UTC' --owner=0 --group=0`, `gzip -9n`); o `built_utc` do manifest
muda a cada build.

## 4. Testes e resultados

| Teste | Onde | Resultado |
|---|---|---|
| proot bionic (`--version`) em `/data/local/tmp` | Thor (shell) | OK |
| rootfs Ubuntu arm64 + python3 + OpenSSL TLS 1.3 | Thor (proot, shell) | OK |
| `dotnet --info` / `DepotDownloader -V` (.NET 9.0.23 arm64) | Thor (proot) | `9.0.23 linux-arm64` / `3.4.0+ef4c59af...` |
| Download real depot 1002301 (F&H) via `-filelist` (5 arquivos) | Thor (proot) | 4,75 s; **SHA-1 5/5** = `sha_content` do manifest |
| Steamless ARM64 (7 plugins; `Game.exe`, `Road96.exe`, `VHOLUME.exe`) | Thor (proot) | roda; exit 1 = sem SteamStub (nenhum `.exe` protegido disponível) |
| root+chroot (`mount` mínimo + `chroot` + dotnet + escrita `/sdcard`) | Thor (root helper) | OK (download completo via chroot não concluído nessa validação) |
| `genints` port vs `generate_interfaces_x64` (VHOLUME/Road96/Goldberg) | PC | **idêntico** (29/30/370 linhas; ordem/duplicatas) |
| Goldberg apply/remove dummy (.valve, steam_settings, interfaces, appid) | PC | OK; remove restaura original **byte-idêntico**; idempotente |
| E2E host x64: F&H filelist + `--steamless` + `--verify-files` | PC | 5/5 SHA-1; Steamless no_drm; DONE ok |
| E2E host x64: VHOLUME `steam_api64.dll` + Goldberg + remove | PC | baixado/verificado; Goldberg aplicado; interfaces 29 linhas exatas; remove restaurado |
| E2E rootfs ARM64 via qemu: `--health`, `list 1002300.zip`, download+Goldberg | PC (qemu) | `ok=true`; 4 depots; VHOLUME ok |
| Payload extraído + launcher (stub proot): tradução `/app`,`/sdcard`, binds, `cleanup` | PC | OK; `--health` ok a partir do payload extraído |
| `python3 engine/tests/test_pics.py` (offline, fixtures reais) | PC | 15 testes OK |
| `python3 engine/tests/test_download.py` (downloader falso) | PC | 30 testes OK |
| `python3 engine/tests/test_launcher.py` (volumes removíveis, proot falso) | PC | 13 testes OK |
| Payload 1.1.5 ARM64 em aparelho: `--health`, `info 1002300`, download real de 978 MB | Thor (Android 13) + S25 (Android 17) | OK; ~102 s / ~107 s, arquivos e `meta.json` conferidos |
| Launcher com volume removível, proot x86 real | PC | grava no volume; o launcher anterior gravava no rootfs |
| Payload 1.1.1 ARM64 via qemu: `--health`, `info 367520 1002300 999999999` ao vivo | PC (qemu) | OK; build 22529139 / 6749053; app inexistente em `errors` |

Testes offline: `python3 engine/tests/test_pics.py`, `test_download.py` e `test_launcher.py` (58 testes).
Reprodução rápida no PC:
[`tests/smoke_host.sh`](tests/smoke_host.sh) (precisa de `ACCELA_HOME` x64 preparado; ver script).

## 5. Decisões e limites (resumo)

- **proot default**; root+chroot opt-in apenas (segurança/higiene; `unshare -m` não isola mounts
  no Android 13 → `run-root.sh` monta só o necessário e desmonta em trap; `accela cleanup` limpa
  órfãos).
- **Steamless antes de Goldberg** no `download` (ordem das fases da UI); no ACCELA desktop é o
  inverso. As etapas são independentes (`.exe` vs `steam_api*`).
- **Multi-`steam_api*` no mesmo diretório**: `steam_interfaces.txt` = união dos `.valve`
  (desktop: último sobrescreve).
- **Sem API do Steam** offline: `os`/`lang`/`buildid` vêm de LUA/heurística; `header_url` é
  montada no DONE.
- **Pendências**: validar proot no sandbox do app (`untrusted_app`, targetSdk 28) e download
  completo (~1 GB) no Thor; validar root+chroot ponta a ponta; testar `proot-jni` (targetSdk≥29);
  SteamStub real não testado.
- **Segurança**: keys de depot e token do LUA **nunca** são emitidos em eventos/JSON
  (`--list` só `has_key`/`has_token`); logs do DepotDownloader não imprimem keys.
- **Sem pausa/retomada**; cancelar (`SIGTERM`) mata o DepotDownloader e emite `FAILED E_CANCELLED`
  (exit 130); rebaixar retoma com `-validate`. `pauseResume=false` no bridge.
- **Sem root**: proot não monta nada; `--kill-on-exit` evita processos órfãos no guest.

## 6. Uso rápido no PC (harness x64)

```bash
export ACCELA_HOME="$HOME/accela-engine-work/host/accela"   # rootfs/opt/accela + dotnet x64
python3 $ACCELA_HOME/engine/run.py --health
python3 $ACCELA_HOME/engine/run.py list "$HOME/Downloads/1002300.zip"
python3 $ACCELA_HOME/engine/run.py download --zip "$HOME/Downloads/1002300.zip" \
  --depot 1002301 --dest "$HOME/accela-engine-work/host/test-game" \
  --filelist "$HOME/accela-engine-work/host/filelist.txt" --steamless --verify-files
```

No Thor (quando liberado): extrair `engine-payload.tar.gz` para `<filesDir>/engine`, rodar
`<filesDir>/engine/accela --health` e depois `list`/`download` (ver `INTEGRATION.md` §0/§2/§4).
