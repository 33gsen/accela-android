# ACCELA Android — Embedded Engine Integration (v1, EngineClient contract)

> Status: **v1 publicado em 2026-12-16**. Contrato estável para o app (Kotlin/Compose),
> `api-data` e `ui-compose`. Motor: `accela-engine` 1.1.0 / protocolo 1
> (1.1.0, 2026-12-27: comando `info`, dados públicos da Steam via PICS; §3.4 e §6.2).
> Artefatos em [`engine/dist/`](dist/), fontes em [`engine/build/`](build/), build em
> [`engine/build/build_engine.sh`](build/build_engine.sh).

O motor é 100% embutido no APK: **não usa Termux, PC, root ou internet além da própria Steam**.
O app extrai um único `tar.gz` para o armazenamento interno e invoca um launcher shell que roda o
rootfs glibc ARM64 via **proot** (modo padrão, sem root, sem mounts) — com **root+chroot opt-in**
documentado em §9. Dentro do rootfs rodam: Python 3.12 (orquestrador), .NET 9 ARM64
(DepotDownloaderMod 3.4.0 + Steamless), Goldberg e o gerador de interfaces portado para Python.

---

## 0. TL;DR para o app

```kotlin
// 1) primeiro uso: extrair assets/engine/engine-payload.tgz para <filesDir>/engine
//    (ver §2; leva ~3–8 s no Thor e ocupa ~241 MiB)
val engine = File(filesDir, "engine")
val accela = File(engine, "accela")            // launcher executável (755)

// 2) listar depots de um zip (JSON puro no stdout; sem eventos)
//    zip em filesDir/hubcap_manifests/x.zip, ou em /sdcard/...
ProcessBuilder(accela.path, "list", zipPath)
    .redirectErrorStream(false).start()      // stdout = JSON; stderr = warnings

// 3) baixar + Steamless + Goldberg, com progresso ao vivo via --events-file
val events = File(filesDir, "events/job-${jobId}.log")   // truncar antes de iniciar
ProcessBuilder(
    accela.path, "download",
    "--zip", zipPath,
    "--appid", appid,
    "--depot", "1002301",                    // "id1,id2" ou "all"
    "--dest", "/sdcard/Games/Pc/Fear & Hunger",
    "--steamless",
    "--events-file", events.path
).start()
// app faz tail de `events` linha a linha (formato em §5) até DONE/FAILED; depois lê exit code.

// 4) ações da Biblioteca
//    accela goldberg --apply  --dir /sdcard/Games/Pc/<Jogo> --appid <id>
//    accela goldberg --remove --dir /sdcard/Games/Pc/<Jogo>
//    accela steamless --dir /sdcard/Games/Pc/<Jogo>
//    accela --health          (JSON de diagnóstico)
```

Exemplo real de invocação (idêntico ao que o bridge deve montar):

```sh
/data/user/0/com.tachibanalabs.accela/files/engine/accela download \
  --zip /data/user/0/com.tachibanalabs.accela/files/hubcap_manifests/1002300.zip \
  --appid 1002300 --depot 1002301 \
  --dest "/sdcard/Games/Pc/Fear & Hunger" \
  --steamless \
  --events-file /data/user/0/com.tachibanalabs.accela/files/events/job-42.log
```

O launcher traduz caminhos automaticamente: `<filesDir>/...` → `/app/...` e
`/storage/emulated/0/...` → `/sdcard/...` (ver §4).

---

## 1. Artefatos e tamanhos

`engine/dist/`:

| Arquivo | Tamanho | SHA-256 | Uso |
|---|---|---|---|
| `engine-payload.tar.gz` | **86.83 MiB** (91 050 400 B) | `6b783a02c34d975c1fddb1c6debbb1eb1bf74a9eb02e4c1b9021c605d3eda746` | artefato de distribuição (gzip); no APK vai como `assets/engine/engine-payload.tgz` (ver §2) e extrai para `<filesDir>/engine` |
| `engine-manifest.json` | 3.8 KiB | `ba477b60b11abd51d5e2fd0f3ec828b8980765d95a4b48421e001e423ff4824f` | versão, hashes, layout, assets, instruções de extração |
| `SHA256SUMS` | 638 B | — | hashes de todos os artefatos |
| `proot-jni/` | 0.4 MiB | ver `SHA256SUMS` | **fallback opcional** se o app usar `targetSdk ≥ 29` (ver §8.3) |

Conteúdo do payload **extraído**: **240.91 MiB** (252 607 941 B), 2 155 arquivos + 323 symlinks
(symlinks preservados pelo `tar.gz`). Composição:

| Componente | Tamanho extraído | Observação |
|---|---|---|
| rootfs Ubuntu 24.04.3 LTS arm64 | ~168 MiB | glibc 2.39, python3 3.12.3, OpenSSL 3.0.13, `ca-certificates`, libstdc++6, zlib; sem ICU/docs/apt/dpkg |
| .NET 9 runtime (`9.0.23`, linux-arm64) | ~79 MiB | `dotnet`, hostfxr, shared framework (sem debugger/createdump) |
| DepotDownloaderMod 3.4.0 + SteamKit2/protobuf/ZstdSharp/QRCoder | ~7.5 MiB | `-V` = `3.4.0+ef4c59af4964c3a49a2effb40860dd0514c8365d` |
| `AccelaPics.dll` (helper PICS do `info`) | ~17 KiB | mora ao lado do `SteamKit2.dll`; fonte em `build/pics/AccelaPics/` |
| Steamless CLI + 7 unpackers | ~0.4 MiB | `Steamless.CLI.dll` + `Plugins/Steamless.Unpacker.*.dll` |
| Goldberg | ~64 MiB | `windows/steam_api64.dll` 18.1 MB, `steam_api.dll` 16.2 MB; `linux/libsteam_api64.so` 16.1 MB, `libsteam_api.so` 16.6 MB; `steam_settings/` |
| orquestrador Python + proot | <1 MiB | `accela` (launcher Android), `run-root.sh`, `proot/libproot.so` + libs + loader, `etc/resolv.conf` |

**APK**: o payload é um asset já comprimido; o APK cresce ~87 MiB. Não é necessário `noCompress`
para o `.tar.gz` (aapt não consegue recomprimir muito, mas se quiser evitar custo de build use
`noCompress` para `.gz`/`.tar.gz`). Espaço livre necessário no primeiro uso: **~200 MiB** (payload
extraído + margem); destino dos jogos em `/sdcard` à parte.

**Versões fixadas**: `accela-engine 1.1.0`, protocolo 1; `.NET 9.0.23`; `DepotDownloader
3.4.0+ef4c59af...`; `proot 5.1.107.105` (binário bionic do Termux, **patcheado**: `RUNPATH=$ORIGIN`,
`DT_NEEDED=libtalloc.so`, loader via `PROOT_LOADER`; sem dependência do Termux); rootfs Ubuntu
24.04.3; Python 3.12.3; OpenSSL 3.0.13.

---

## 2. Primeiro uso: extração dos assets (lado do app)

O app deve empacotar o arquivo em **`assets/engine/engine-payload.tgz`** (conteúdo gzip do
`engine/dist/engine-payload.tar.gz`) + `assets/engine/engine-manifest.json`. No primeiro uso (ou
quando `<filesDir>/engine/VERSION` ≠ versão do manifest):

> **Gotcha do AGP (importante)**: o `mergeAssets` do AGP **gunzipa** qualquer asset cujo nome
> termina em `.gz` (o arquivo vira `engine-payload.tar` de ~254 MB e quebra a extração). Por isso
> o asset no APK se chama **`engine-payload.tgz`** (conteúdo gzip idêntico; `/system/bin/tar -xzf`
> funciona igual). O apk atual já usa esse layout via `bridge/EngineAssets.kt` (asset `.tgz`,
> extração para `filesDir/engine` com `tar -xzf ... -C ... -o` e bits de execução em `accela`,
> `run-root.sh`, `cleanup-mounts.sh`, `proot/libproot.so`, `proot/loader`,
> `rootfs/opt/accela/dotnet/dotnet`, `rootfs/opt/accela/bin/accela-engine`).

```kotlin
val engineDir = File(filesDir, "engine")
val payload = File(engineDir, "engine-payload.tgz")   // copiado de assets/engine/engine-payload.tgz
engineDir.mkdirs()
// copiar asset -> payload (stream) e extrair:
// Android 13 tem toybox tar com gzip embutido:
val p = ProcessBuilder("/system/bin/tar", "-xzf", payload.path, "-C", engineDir.path, "-o")
    .redirectErrorStream(true).start()
// aguardar; se exit != 0, apagar engineDir e reportar erro de extração
// (fallback: extrair com Apache Commons Compress, se necessário)
File(engineDir, "accela").setExecutable(true, false)   // normalmente já vem 755
payload.delete()
```

- **Formato**: tar+gzip com symlinks e bits de execução; o toybox `tar` do Android 13
  (`/system/bin/tar -xzf ... -C ... -o`) foi testado no Thor (extração de 50 MB→165 MB em 1,6 s;
  payload completo deve levar ~3–8 s no armazenamento interno).
- **Não use xz**: `/system/bin/tar -J` procura um binário `xz` externo que não existe no Android.
- **Permissões**: o tar preserva `755` em `accela`, `run-root.sh`, `proot/*` e
  `rootfs/opt/accela/bin/accela-engine`. Se o gerenciador de assets perder o bit de execução,
  faça `chmod` ou invoque via `/system/bin/sh <engine>/accela ...`.
- **Verificação**: compare `sha256(engine-payload.tgz)` com
  `engine-manifest.json.artifact.sha256` antes de extrair.
- **Atualização**: extraia em diretório temporário (`engine.new`) e troque atomicamente; apague
  `engine` antigo (antes, se houver mounts órfãos de modo root, rode `engine/accela cleanup`).
- **Diretório**: `<filesDir>/engine` (ex.: `/data/user/0/com.tachibanalabs.accela/files/engine`).
  O launcher usa o diretório pai como `/app` (bind) e `<engine>/tmp` como `/tmp`.
- **Após extrair**: chame `accela --health` (JSON) para diagnóstico; esperado `ok:true`.

---

## 3. Comandos do CLI

Executável: `<filesDir>/engine/accela` (shell launcher Android; pode ser chamado direto por
`ProcessBuilder` ou via `/system/bin/sh`). Tempo típico de startup do motor (proot+python):
~0,2–0,5 s; `--health` completo: ~1,5–3 s no Thor (medido 6,5 s sob qemu no PC).

| Comando | stdout | Eventos? | Descrição |
|---|---|---|---|
| `accela --version` | JSON | não | `{name, version, protocol}` |
| `accela --health [--network] [--text]` | JSON (ou texto com `--text`) | não | diagnóstico completo (§7); exit 0 se `ok`, 10 se crítico falhou |
| `accela list <zip>` (ou `--zip <zip>`) | JSON | não | LUA + manifests → lista de depots (§6) |
| `accela info <appid> [<appid> ...]` (ou `--appids a,b,c`) | JSON | não | build, datas e tamanhos públicos da Steam (PICS, logon anônimo; §3.4, §6.2) |
| `accela download --zip ... --depot ... --dest ...` | linhas de evento | **sim** | baixa depots + Steamless (se `--steamless`) + Goldberg (default on) (§4, §5) |
| `accela goldberg --apply --dir <dir> --appid <id>` | linhas de evento | **sim** | aplica Goldberg num diretório de jogo (§4.4) |
| `accela goldberg --remove --dir <dir>` | linhas de evento | **sim** | remove Goldberg e restaura originais |
| `accela steamless --dir <dir> [--exe <exe>]...` | linhas de evento | **sim** | roda Steamless num diretório de jogo (§4.5) |
| `accela cleanup` | JSON | não | limpa `tmp/` e mounts órfãos de modo root (via helper se disponível) |

Opções globais (aceitas em qualquer posição): `--events-file <arquivo>` (ou env
`ACCELA_EVENTS_FILE`), `--args-file <arquivo>` (interno do launcher).

### 3.1 `download`

```
accela download --zip <zip> --depot <d1,d2|all> [--appid <id>] [--dest <dir>]
                [--game-name <nome>] [--max-downloads 16] [--no-validate]
                [--steamless] [--no-steamless] [--no-goldberg] [--apply-goldberg]
                [--filelist <arquivo>] [--exe <exe>]... [--max-exes N]
                [--verify-files] [--dry-run] [--keep-temp] [--verbose]
                [--events-file <arquivo>]
```

- `--zip` (obrigatório): zip do Hubcap (formato do `1002300.zip`: `*.lua` + `{depot}_{manifest}.manifest`).
  Pode estar em `filesDir` (traduzido para `/app/...`) ou `/sdcard/...`.
- `--depot` (obrigatório): ids separados por vírgula (pode repetir a flag) ou `all`
  (= depots com manifest, exceto blacklist/soundtrack; ver `selectable` no `list`).
- `--appid`: opcional; se informado e divergir do LUA → `E_DEPOT` (exit 4).
- `--dest`: diretório final do jogo. Default `/sdcard/Games/Pc/<game_name sanitizado>`.
  O app deve passar sempre explícito para casar com a Biblioteca/meta.
- `--max-downloads`: chunks concorrentes por depot (1–64, default **16**, igual ao ACCELA).
- `--validate` (default) / `--no-validate`: passa `-validate` ao DepotDownloader.
- `--steamless`: roda Steamless depois do download (default **off**; o app passa conforme Ajustes).
  `--no-steamless` é aceito e tem precedência.
- Goldberg: **default ON** (paridade "Goldberg automático"). `--no-goldberg` desliga;
  `--apply-goldberg`/`--goldberg` liga explicitamente. Se o jogo não tiver `steam_api*`,
  é no-op bem-sucedido (`goldberg_applied:false`, `reason:"no_steam_api"`).
- `--filelist`: QA/subconjunto; repassa `-filelist` ao DepotDownloader (nomes como no manifest,
  ex. `www\index.html`).
- `--verify-files`: QA; após finalizar, confere SHA-1 dos arquivos baixados contra
  `sha_content` do manifest (funciona com `--filelist`).
- `--dry-run`: resolve plano e emite `DONE` sem baixar (QA/UI).
- Ordem do pipeline: `LENDO_ZIP` → `BAIXANDO` (por depot) → `STEAMLESS` (se pedido) →
  `GOLDBERG` (se habilitado) → `FINALIZANDO` → `CONCLUIDO` → `DONE`.
  (ACCELA desktop aplica Goldberg antes do Steamless; aqui Steamless vem antes para casar com a
  ordem de fases da UI. As duas etapas são independentes — Steamless mexe em `.exe`, Goldberg em
  `steam_api*` — então não há impacto funcional.)
- Códigos de saída: ver §5.5.

### 3.2 `goldberg`

```
accela goldberg --apply  --dir <game_dir> --appid <id> [--events-file <f>]
accela goldberg --remove --dir <game_dir> [--appid <id>] [--events-file <f>]
```
(também aceita `--action apply|remove`). `--apply` sem `--appid` → `E_USAGE`.
Varre o diretório recursivamente (ignora `.DepotDownloader/`, `.accela/`, `steam_settings/`),
aplica em **todos** os diretórios que contenham `steam_api.dll`, `steam_api64.dll`,
`libsteam_api.so` ou `libsteam_api64.so`:
1. renomeia o original para `<nome>.valve` (não sobrescreve `.valve` existente);
   No `download` (atualização por cima de um jogo instalado), um `steam_api*` diferente do Goldberg
   ao lado do `.valve` acabou de vir do depot: ele vira o novo `.valve` e o Goldberg é reaplicado;
2. copia o substituto Goldberg (`windows/` para `.dll`; `linux/libsteam_api64.so` ou
   `libsteam_api.so` conforme a arquitetura ELF do `.valve`);
3. substitui `steam_settings/` pelos defaults do Goldberg;
4. escreve `steam_appid.txt` (appid puro, sem newline);
5. gera `steam_settings/steam_interfaces.txt` a partir dos `.valve` (port Python do
   `generate_interfaces_x64`, saída idêntica — ver §10.3). Se houver mais de um `steam_api*` no
   mesmo diretório, as interfaces são unidas (ordem canônica, sem duplicatas).
`--remove` só age em diretórios com `.valve`: apaga `steam_settings/`, `steam_appid.txt` e as
cópias Goldberg sem backup; restaura `.valve` → nome original. Idempotente.

### 3.3 `steamless`

```
accela steamless --dir <game_dir> [--exe <caminho|nome>]... [--max-exes N] [--events-file <f>]
```
Descobre candidatos `.exe` com as mesmas heurísticas do ACCELA (ignora instaladores/launchers/
crash handlers/Unity handlers/<100 KB, prioriza nome do jogo/tamanho) e roda
`dotnet Steamless.CLI.dll -f <exe> --quiet --realign` em cada um. Exit codes do Steamless:
`0`=SteamStub removido; `1`=sem DRM (normal, **não é erro**); `>1`=erro.
`status` no DONE: `unpacked` | `no_drm` | `no_exe` | `failed`.
Somente `failed` (todos os candidatos com erro duro) gera `FAILED E_STEAMLESS` (exit 6).

---

### 3.4 `info`

```
accela info <appid> [<appid> ...] [--appids a,b,c] [--timeout 45]
```

Consulta a Steam (PICS) com logon **anônimo**: nenhuma credencial, nenhuma cota do Hubcap. Até 200
appids por chamada, um único logon; prefira uma chamada em lote. No PC leva ~3 s; no aparelho some
o startup do proot + .NET. `--timeout` (5–180 s) vale por tentativa; há uma segunda tentativa se o
servidor da Steam não responder. stdout é só o JSON da §6.2; avisos vão para stderr.

- Exit 0 sempre que a Steam respondeu, mesmo que alguns apps estejam em `errors`.
- Exit 5 / `E_STEAM`: não conectou, logon recusado ou timeout. Exit 10 / `E_RUNTIME`: helper ausente.
- Tokens de acesso PICS e chaves de depot nunca aparecem na saída.

---

## 4. Como o app invoca (proot padrão, binds e caminhos)

### 4.1 Launcher `accela` — o que ele faz

1. Resolve `ENGINE_DIR` (diretório do próprio script), `APP_FILES_DIR = dirname(ENGINE_DIR)`.
2. Traduz argumentos host → guest:
   - `<APP_FILES_DIR>/x` → `/app/x` (`/app` é bind de `<filesDir>`);
   - `/storage/emulated/0/x` e `/storage/self/primary/x` → `/sdcard/x`;
   - `/app/...` e `/sdcard/...` passam inalterados;
   - `/storage/<volume>/x` (cartão SD, USB) passa inalterado: o guest vê o volume no mesmo caminho
     (ver §4.2.1);
   - `--opt=valor` também é traduzido.
3. Grava os argumentos traduzidos em `<engine>/tmp/args.<pid>.txt` e chama o guest com
   `--args-file /tmp/args.<pid>.txt` (evita qualquer problema de quoting; suporta espaços e `&`).
4. Modo padrão (`ACCELA_MODE` não definido ou `proot`): executa

```sh
PROOT_LOADER=<engine>/proot/loader \
PROOT_TMP_DIR=<engine>/tmp \
LD_LIBRARY_PATH=<engine>/proot \
<engine>/proot/libproot.so -r <engine>/rootfs -0 --kill-on-exit \
  -b /proc -b /dev -b /sys \
  -b /storage/emulated/0:/sdcard \
  -b <filesDir>:/app \
  -b <engine>/tmp:/tmp \
  -b <engine>/etc/resolv.conf:/etc/resolv.conf \
  [-b /storage/<volume>:/storage/<volume>]  # um por volume citado nos argumentos \
  -w / /opt/accela/bin/accela-engine --args-file /tmp/args.<pid>.txt
```

   Dentro do guest: `/sdcard` = armazenamento compartilhado; `/app` = `filesDir` do app;
   `/tmp` = `<engine>/tmp`; `/opt/accela/*` = motor/deps/dotnet.
   O guest recebe `ACCELA_MODE=proot`, `ACCELA_ENGINE_DIR`, `ACCELA_PROOT_VERSION`,
   `ACCELA_PROOT_BIN`, `ACCELA_APP_FILES_DIR` (usados no `--health`).
5. Não é necessário nenhum `env` var para o caminho normal. Opcionais:
   `ACCELA_MODE=root|auto` (§9), `ACCELA_ROOT_HELPER`, `ACCELA_PROOT_DIR` /
   `ACCELA_PROOT_LOADER` / `ACCELA_PROOT_BIN_OVERRIDE` (§8.3), `ACCELA_APP_FILES_DIR`,
   `ACCELA_EVENTS_FILE`.

### 4.2 Caminhos aceitos

| Origem | Exemplo | Tradução |
|---|---|---|
| Zip no app (`filesDir/hubcap_manifests`) | `/data/user/0/com.tachibanalabs.accela/files/hubcap_manifests/1002300.zip` | `/app/hubcap_manifests/1002300.zip` |
| Zip em `/sdcard` (SAF copiado/arquivo) | `/sdcard/Download/1002300.zip` | inalterado |
| Zip via `/storage/emulated/0` | `/storage/emulated/0/Download/1002300.zip` | `/sdcard/Download/1002300.zip` |
| Destino | `/sdcard/Games/Pc/Fear & Hunger` | inalterado |
| Destino em cartão SD/USB | `/storage/1A2B-3C4D/Games/Fear & Hunger` | inalterado (bind do volume) |
| Eventos | `<filesDir>/events/job-42.log` | `/app/events/job-42.log` |

#### 4.2.1 Volumes removíveis

> Vale a partir do payload que contiver este launcher. O **1.1.1 publicado não tem** o bind: com ele,
> um `--dest /storage/<volume>/...` grava dentro do rootfs, no armazenamento privado do app.

- O launcher procura `/storage/<volume>/...` em todos os argumentos (inclusive `--opt=valor`) e dá
  bind da **raiz do volume no mesmo caminho**. Só entram os volumes citados; `emulated` e `self` não
  são volumes removíveis.
- Se o volume não está montado, o motor nem começa: exit **12**, nenhum evento, e no stderr
  `ACCELA: storage volume not mounted: /storage/<volume>`. Nome fora de `[A-Za-z0-9._-]`, `.` ou
  `..`: exit **12** com `ACCELA: invalid storage volume: <caminho>`.
- `DONE`/`FAILED`/`meta.json` trazem o caminho `/storage/<volume>/...` real, que o app usa direto.
- Em `ACCELA_MODE=root`, `run-root.sh` recebe os nomes dos volumes depois do `<root_helper>` e faz
  `mount --bind` no mesmo caminho; se falhar sai com 90 e o launcher cai para o proot.
  `cleanup-mounts.sh` desmonta o que sobrar em `rootfs/storage/*`.
- O app verifica o destino antes de chamar o motor (`DestinationAccess`: volume presente, permissão e
  uma gravação real) e mostra `E_STORAGE`, código que é do app e não do motor.
- `ACCELA_STORAGE_ROOT` troca `/storage` só nos testes (`tests/test_launcher.py`). O app não o define.

> **SAF/`content://`**: o motor só aceita **caminho de arquivo**. Ao escolher um zip via SAF, o
> app deve copiá-lo para `filesDir/hubcap_manifests/<nome>.zip` (ou para `/sdcard/...`) antes de
> chamar `list`/`download`. Zips baixados da API do Hubcap já caem em `filesDir/hubcap_manifests/`.

### 4.3 Armazenamento e `targetSdk` (recomendação: **targetSdk 28**)

- **Recomendado**: `targetSdk = 28` + `requestLegacyExternalStorage="true"` +
  `READ_EXTERNAL_STORAGE` + `WRITE_EXTERNAL_STORAGE` (mesmo caminho de Termux/GameNative). Assim:
  - o app acessa `/sdcard/Games/Pc` diretamente (sem `MANAGE_EXTERNAL_STORAGE`);
  - o launcher/proot executam binários de `filesDir` (sem W^X);
  - o proot (mesmo UID do app) grava em `/sdcard/Games/Pc/...` via bind `/sdcard`.
  - `MANAGE_EXTERNAL_STORAGE` **não** é necessário nesse modo (pode ficar como opção de UI).
- Se o app for `targetSdk ≥ 29`: executar `accela`/proot a partir de `filesDir` é bloqueado por
  W^X. Fallback: empacotar `proot-jni/*` em `jniLibs` com `useLegacyPackaging = true` e setar
  `ACCELA_PROOT_DIR=<nativeLibraryDir>`, `ACCELA_PROOT_LOADER=<nativeLibraryDir>/libprootloader.so`
  (ver §8.3). O acesso a `/sdcard` passa a depender de `MANAGE_EXTERNAL_STORAGE`/legacy.
- O app precisa de `INTERNET` (o **proot** herda a rede do app; não há configuração extra).
- `filesDir` deve ter ≥ 250 MiB livres para o motor + espaço para zips/logs.
- O rootfs fica em `filesDir` (armazenamento interno, ext4/f2fs); **não** coloque o rootfs em
  `/sdcard` (FUSE lento e sem bits de execução).

### 4.4 Rede / DNS

O engine usa o DNS do guest em `/etc/resolv.conf`, que o launcher binda a partir de
`<engine>/etc/resolv.conf`. Default: `8.8.8.8`, `1.1.1.1`, `9.9.9.9` (validado no Thor e no PC).
Se a rede do usuário bloquear DNS público, o app pode reescrever `<engine>/etc/resolv.conf` com os
servidores obtidos de `ConnectivityManager.getLinkProperties().dnsServers` antes de lançar o
motor (linhas `nameserver <ip>`). Não é necessário root. HTTPS usa `ca-certificates` do rootfs
(`SSL_CERT_FILE=/etc/ssl/certs/ca-certificates.crt`); TLS 1.3 para `api.steampowered.com` validado.

**Serviço de nomes local (app → glibc via `nscd`), engine ≥ 1.1.3.** A glibc do rootfs não fala
DNS privado/DoT nem o resolvedor do Android; em redes em que só o resolvedor do sistema funciona
(porta 53 bloqueada, DNS privado, VPN), o app precisa resolver pelo Android. O app
(`bridge/NameService.kt` + `EngineNames.kt`) escuta no socket Unix
`<engine>/rootfs/run/nscd/socket` (área privada do app; nenhuma porta TCP/UDP é aberta) e responde
consultas de nome da glibc (`nscd` protocol) usando o resolvedor do Android. A glibc consulta
esse socket antes do `resolv.conf`; se o socket não existir ou o Android não souber responder,
o motor segue para o `resolv.conf` (DNS do aparelho + públicos). O socket só existe com o app
vivo; para testar via `run-as`/adb o resultado pode variar por SELinux/processo — o caminho real
é o app. Respostas de bloqueio (`0.0.0.0`/`127.0.0.1`) são tratadas como "não sei". Limite
conhecido: após uma consulta sem resposta a glibc deixa de usar o serviço por ~100 consultas
naquele processo.

**Proxy HTTP (engine ≥ 1.1.3).** O app lê o proxy padrão do Android
(`ConnectivityManager.getDefaultProxy`/`LinkProperties.httpProxy`), testa se ele alcança a Steam
e, se alcançar, passa `ACCELA_PROXY=http://host:port` e opcionalmente `ACCELA_NO_PROXY=<hosts>` no
ambiente do launcher; `accela_engine/config.py` (`proxy_env()`) exporta `http_proxy`/`https_proxy`/
`all_proxy`/`no_proxy` para o DepotDownloader/.NET. Proxy fora do ar, com senha ou SOCKS não é
usado (o motor sai direto, comportamento anterior).

---

## 5. Protocolo de eventos (stdout **e** `--events-file`)

Cada evento é **uma linha UTF-8**, com flush imediato, emitida no stdout **e** anexada ao arquivo
de `--events-file` (append; o app deve criar/truncar um arquivo novo por job). Em modo
root+chroot o `PServerExec` bufferiza stdout — por isso o app deve **sempre** consumir o
`--events-file` (tail); em proot o stdout também funciona. Última linha é sempre `DONE {...}` ou
`FAILED {...}`. `list`, `--health` e `--version` **não** emitem eventos (stdout = JSON puro).

### 5.1 Gramática

```
PHASE <NAME> [key=value ...]
PROGRESS bytes_done=<int> bytes_total=<int> speed=<int> pct=<int> detail=<token> depots_done=<int> depots_total=<int>
LOG module=<module> level=<INFO|OK|WARN|ERROR|DEBUG> message=<texto livre até o fim da linha>
DONE <json de uma linha>
FAILED <json de uma linha>
```

- `PHASE`: `LENDO_ZIP`, `BAIXANDO`, `STEAMLESS`, `GOLDBERG`, `FINALIZANDO`, `CONCLUIDO`
  (maiúsculas, exatamente como em `JobPhase`); campos extras opcionais (`depot=`, `index=`,
  `total=`, `exe=`, `action=`). `BAIXANDO` é reemitido por depot.
- `PROGRESS`: `speed` em bytes/s; `pct` 0–100 monotônico (só cresce; `100` no fim);
  `detail` é um token sem espaços (`depot_<id>`, `download_complete`); `depots_done` é o número
  de depots concluídos (0..total). `bytes_done`/`bytes_total` são bytes **descomprimidos**
  (peso real do arquivo no disco), calculados por arquivo via manifest.
- `LOG`: `module` sem espaços (`core.zip`, `core.depot`, `core.steamless`, `core.goldberg`,
  `core.verify`, `engine`); `level` ∈ {INFO, OK, WARN, ERROR, DEBUG}; `message` = resto da linha
  (pode conter espaços, `=`, `:`, UTF-8). Parse sugerido:
  `^LOG module=(\S+) level=(\S+) message=(.*)$`.
- `DONE`/`FAILED`: JSON compacto de uma linha; ver §5.3/§5.4.

### 5.2 Exemplo real (F&H, subconjunto via `--filelist`, host)

```
PHASE LENDO_ZIP
LOG module=core.zip level=INFO message=Lendo zip: /app/hubcap_manifests/1002300.zip
LOG module=core.zip level=OK message=LUA lido · appid 1002300 · Fear & Hunger · 1 depot(s) selecionado(s) · goldberg=True steamless=True validate=True
LOG module=core.zip level=INFO message=Destino: /sdcard/Games/Pc/Fear & Hunger ; depots: 1002301
PHASE BAIXANDO depot=1002301 index=1 total=1
LOG module=core.depot level=INFO message=--- Starting download for depot 1002301 (1/1) [Size: 977.6 MB] ---
PROGRESS bytes_done=0 bytes_total=1025073699 speed=0 pct=0 detail=depot_1002301 depots_done=0 depots_total=1
LOG module=core.depot level=INFO message=Connecting to Steam3... Done!
LOG module=core.depot level=INFO message=Logging anonymously into Steam3... Done!
LOG module=core.depot level=INFO message=Manifest 6022209423703190494 (01/12/2021 09:19:42)
LOG module=core.depot level=INFO message=Pre-allocating /sdcard/Games/Pc/Fear & Hunger/Game.exe
PROGRESS bytes_done=... bytes_total=1025073699 speed=... pct=57 detail=depot_1002301 depots_done=0 depots_total=1
...
LOG module=core.depot level=INFO message=Depot 1002301 - Downloaded 648800 bytes (1609032 bytes uncompressed)
PROGRESS bytes_done=1025073699 bytes_total=1025073699 speed=... pct=100 detail=depot_1002301 depots_done=1 depots_total=1
LOG module=core.depot level=OK message=Depot 1002301 complete: 977.6 MB downloaded (977.6 MB on disk), manifest 6022209423703190494
PHASE STEAMLESS
PHASE STEAMLESS exe=Game.exe
LOG module=core.steamless level=INFO message=Steamless: processing 1/1 Game.exe (1604096 bytes, priority 50)
LOG module=core.steamless level=INFO message=Steamless: Game.exe -> no Steam DRM detected
PHASE GOLDBERG
LOG module=core.goldberg level=INFO message=Goldberg: no steam_api files found in /sdcard/Games/Pc/Fear & Hunger; skipped (no_steam_api)
PHASE FINALIZANDO
PHASE CONCLUIDO
DONE {"ok":true,"type":"done","command":"download",...}
```

### 5.3 `DONE` (download) — campos garantidos

```json
{
  "ok": true,
  "type": "done",
  "command": "download",
  "engine_version": "1.0.0",
  "mode": "proot",
  "destination": "/sdcard/Games/Pc/Fear & Hunger",
  "dest": "/sdcard/Games/Pc/Fear & Hunger",
  "appid": "1002300",
  "game_name": "Fear & Hunger",
  "header_url": "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/1002300/header.jpg",
  "buildid": "6749053",
  "depots": [
    {"id": "1002301", "desc": "Fear & Hunger Content", "size": 1025073699,
     "size_human": "977.6 MB", "manifest": "6022209423703190494",
     "downloaded_bytes": 1025073699, "download_bytes": 1022400000,
     "status": "ok", "file_count": 4932}
  ],
  "manifests": {"1002301": "6022209423703190494"},
  "goldberg_applied": false,
  "goldberg": {"requested": true, "applied": false, "found_steam_api": false,
               "reason": "no_steam_api", "dirs": [], "appid": "1002300"},
  "steamless_applied": false,
  "steamless": {"requested": true, "ran": true, "status": "no_drm",
                "candidates": [{"path": ".../Game.exe", "name": "Game.exe", "size": 1604096, "priority": 50}],
                "attempts": [{"path": ".../Game.exe", "name": "Game.exe", "exit_code": 1, "status": "no_drm"}],
                "unpacked": [], "no_drm": ["Game.exe"], "failed": [], "success": true},
  "final_bytes": 1025073699,
  "total_downloaded_bytes": 1025073699,
  "total_download_bytes": 1022400000,
  "total_size_bytes": 1025073699,
  "download_duration_s": 65.2,
  "elapsed_ms": 78123,
  "duration_s": 78.12,
  "validate": true,
  "verify": null,
  "warnings": []
}
```

- `final_bytes` = bytes descomprimidos baixados (≈ tamanho do jogo no disco; para `--filelist`,
  só o subconjunto).
- `steamless_applied` = `true` somente se algum `.exe` teve SteamStub removido (`status=="unpacked"`).
  `no_drm` não é erro.
- `goldberg_applied` = `true` somente se havia `steam_api*` e o Goldberg foi aplicado.
- `goldberg.dirs[]` traz `{dir, backups, replacements, already_applied, interfaces, steam_interfaces_lines}`
  (útil para a Biblioteca mostrar `.valve`/`steam_interfaces.txt`); não contém keys.
- `verify` só aparece com `--verify-files` (`{depot: {checked, ok, mismatched, total_manifest_files}}`).
- `goldberg`/`steamless` podem ser `null` quando `--no-goldberg`/sem `--steamless`.
- DONE de `goldberg`: `{ok,type:"done",command:"goldberg",action:"apply"|"remove",destination,dir,
  appid,goldberg_applied,goldberg_removed?,result,engine_version,elapsed_ms}`.
- DONE de `steamless`: `{ok,type:"done",command:"steamless",destination,dir,steamless_applied,
  result,engine_version,elapsed_ms}`.

### 5.4 `FAILED`

```json
{"code":"E_DOWNLOAD","title":"Falha ao baixar depots","message":"DepotDownloader failed for depot 1002301 (exit code 1): Could not connect to Steam after 10 tries","details":{"depot":"1002301","exit_code":1,"output_tail":["..."],"dest":"/sdcard/Games/Pc/Fear & Hunger","elapsed_ms":56123},"elapsed_ms":56124}
```

`code` ∈ `E_USAGE|E_ZIP|E_LUA|E_DEPOT|E_DOWNLOAD|E_STEAMLESS|E_GOLDBERG|E_RUNTIME|E_CANCELLED|E_INTERNAL`;
`title` já vem em pt-BR; `message` é acionável; `details` pode conter `download` (resumo do que já
foi baixado) em falhas de pós-processamento (`E_STEAMLESS`/`E_GOLDBERG`), `output_tail` (últimas
linhas do DepotDownloader/Steamless), `dest`, `depot`, `elapsed_ms`.

Em `E_DOWNLOAD`, `details.cause` diz o motivo quando ele é conhecido. O app traduz pelo `cause`, não
pelo `message`. Dois valores entram com o próximo payload:

- `key`: a content key do zip não abre o conteúdo. O downloader repete o mesmo pedaço sem limite
  nesse caso, então o motor o encerra e falha sem nova tentativa (`exit_code` é `null`). O limite é de
  5 falhas de decodificação do mesmo pedaço, ou de 8 pedaços diferentes antes do primeiro bom.
- `filesize`: o sistema de arquivos do destino não aceita o arquivo (FAT32 para em 4 GB).

### 5.5 Códigos de saída

| Exit | Code | Significado |
|---|---|---|
| 0 | — | sucesso (DONE emitido; list/health/version OK) |
| 2 | `E_USAGE` | argumentos inválidos |
| 3 | `E_ZIP` / `E_LUA` | zip inexistente/inválido, sem LUA, LUA inválido |
| 4 | `E_APPINFO` | só dentro de `errors` do `info`: app desconhecido ou privado (o processo sai com 0) |
| 4 | `E_DEPOT` | depot desconhecido/DLC, manifest ausente, appid divergente |
| 5 | `E_DOWNLOAD` | DepotDownloader falhou (rede/Steam/disco) |
| 5 | `E_STEAM` | `info`: Steam/PICS inacessível ou timeout |
| 6 | `E_STEAMLESS` | Steamless falhou em todos os candidatos (erro duro) |
| 7 | `E_GOLDBERG` | Goldberg falhou (assets ausentes/erro de I/O) |
| 12 | — | launcher: volume de `/storage/<volume>` não montado ou inválido; o motor não rodou (§4.2.1) |
| 10 | `E_RUNTIME` / `E_INTERNAL` | ambiente inválido (`--health` falhou, dotnet ausente) / erro interno |
| 130 | `E_CANCELLED` | SIGTERM/SIGINT/SIGHUP (job cancelado pelo app) |

Cancelamento: o app envia `SIGTERM` ao processo `accela` (ou mata o processo); o engine mata o
DepotDownloader (process group), limpa temporários e emite `FAILED E_CANCELLED` (exit 130) quando
consegue tratar o sinal. Em proot, `--kill-on-exit` garante que processos filhos do guest não
fiquem órfãos. `capabilities.pauseResume = false` (não há pausa/retomada; cancelar + rebaixar
com `-validate` retoma/valida o que já existe no destino).

### 5.6 Mapeamento para `EngineBridge` (Kotlin)

| Linha do engine | `EngineEvent` |
|---|---|
| `PHASE <NAME> ...` | `EngineEvent.Phase(JobPhase.<NAME>, null, detail)` — `LENDO_ZIP/BAIXANDO/STEAMLESS/GOLDBERG/FINALIZANDO/CONCLUIDO` |
| `PROGRESS bytes_done=.. bytes_total=.. speed=.. pct=.. detail=.. depots_done=.. depots_total=..` | `EngineEvent.Progress(bytesDone, bytesTotal, speedBps, detail, depotsDone, depotsTotal)` |
| `LOG module=.. level=.. message=..` | `EngineEvent.Log(module, LogLevel.<LEVEL>, message)` |
| `DONE {json}` | `EngineEvent.Done(destination, goldberg_applied, steamless_applied, final_bytes, elapsed_ms)` (+ demais campos para `meta.json`) |
| `FAILED {json}` | `EngineEvent.Failed(title, message, code, elapsed_ms)` |
| exit 0 / ≠0 | confirma sucesso/falha (DONE/FAILED já bastam; use exit para sanidade) |

`probe()` = `accela --health` → `EngineInfo(label = health.label, lines = health.lines,
available = health.ok)`. Se `engine/` não existe/`--health` não roda: `label="Motor não instalado"`,
`available=false`.

---

## 6. `list <zip>` — JSON

stdout = JSON puro (pretty); warnings vão para stderr. Exemplo real do `1002300.zip`:

```json
{
  "engine_version": "1.0.0",
  "zip": "/app/hubcap_manifests/1002300.zip",
  "lua": "1002300.lua",
  "appid": "1002300",
  "game_name": "Fear & Hunger",
  "buildid": "6749053",
  "has_token": false,
  "depots": [
    {"id": "1002301", "desc": "Fear & Hunger Content", "size": 1025073699,
     "size_human": "977.6 MB", "os": null, "lang": null,
     "manifest": "6022209423703190494", "manifest_file": "1002301_6022209423703190494.manifest",
     "has_key": true, "available": true, "blacklisted": false, "is_soundtrack": false,
     "selectable": true, "files": 4932, "uncompressed_size": 1025073699},
    {"id": "1002302", "desc": "Fear & Hunger Mac", "size": 1526142541, "size_human": "1.42 GB",
     "os": "macos", "lang": null, "manifest": "3320765804092166892", "selectable": true, "files": 5273, "...": "..."},
    {"id": "1002306", "desc": "Fear & Hunger Russian Mac", "size": 1556467467, "size_human": "1.45 GB",
     "os": "macos", "lang": "russian", "manifest": "4695919297862952954", "selectable": true, "files": 5278, "...": "..."},
    {"id": "1002307", "desc": "Fear & Hunger Russian Windows", "size": 1055397457, "size_human": "984.1 MB",
     "os": "windows", "lang": "russian", "manifest": "6996762298824140525", "selectable": true, "files": 4936, "...": "..."}
  ],
  "manifests": {"1002301": "6022209423703190494", "1002302": "3320765804092166892",
                "1002306": "4695919297862952954", "1002307": "6996762298824140525"},
  "dlcs": {},
  "warnings": [],
  "ok": true
}
```

- `depots[]` mantém a ordem do LUA; inclui **todos** os depots com key (`has_key`), inclusive
  blacklisted/soundtrack (com flags `blacklisted`, `is_soundtrack`, `selectable`), para o app
  aplicar a heurística de pré-seleção. `available=false` → sem manifest no zip (não baixável).
- `os`: `"windows" | "macos" | "linux" | null` inferido da descrição (sem Steam API offline).
  `lang`: idioma inferido da descrição (`"russian"`, `"portuguese"`, …) ou `null`.
- `size`: bytes do `setManifestid` (fallback: soma dos arquivos do manifest);
  `uncompressed_size`/`files`: do manifest (`files` = arquivos regulares, sem diretórios).
- `buildid`: do cabeçalho `-- Build: <n>` do LUA (string numérica) ou `null`.
- `dlcappid` = a DLC dona do depot, pela seção do LUA em que ele está (`-- Nome (AppID: N)`); `null` no jogo base.
- O Hubcap comenta o que não tem chave (`-- addappid(ID, 1, "MISSING_KEY")`): vem com `has_key` e `available` falsos.
  `download` recusa (`E_DEPOT`) se ele for pedido; o app o deixa de fora quando é DLC.
- **Keys nunca são expostas** (`has_key` bool apenas); o token `addtoken` também não é exposto
  (`has_token` bool). O engine lê a key direto do LUA no `download`.
- Erros: `{"ok":false,"error":{"code","message","details"},"engine_version"}` + exit ≠0 (§5.5).

### 6.2 `info` — JSON

```json
{
  "engine_version": "1.1.0",
  "ok": true,
  "apps": {
    "367520": {
      "appid": "367520", "name": "Hollow Knight", "type": "game", "parent": null,
      "buildid": "22529139", "branch": "public",
      "time_updated": 1774597047, "time_build_updated": 1774595114, "change_number": 42224116,
      "depots": [
        {"id": "367521", "name": null, "oslist": ["windows"], "osarch": null, "language": null,
         "dlcappid": null, "depotfromapp": null, "sharedinstall": false,
         "manifest": {"gid": "257781644874438846", "size": 5231995691, "download": 1091282960}}
      ]
    }
  },
  "errors": {"999999999": {"code": "E_APPINFO", "message": "Steam does not know this app"}}
}
```

- Todo appid pedido aparece exatamente uma vez, em `apps` ou em `errors`.
- `size` = bytes em disco; `download` = bytes comprimidos transferidos. Ambos podem ser `null`.
- O motor **não** filtra depots: idiomas, macOS/Linux, DLC (`dlcappid`) e redistribuíveis
  compartilhados (`depotfromapp`, em geral com `manifest: null`) vêm na lista. Quem soma escolhe
  (no app: `data/SteamAppInfo.kt`).
- Desde o motor 1.1.6, a DLC que guarda os arquivos num app próprio (Phantom Liberty, The Sims 4…) também entra em
  `depots`, com `dlcappid`, o nome dela e o sistema. O auxiliar lê `extended/listofdlc`, pergunta por todas de uma vez e, quando
  a lista chega ao limite da Steam (64), completa com a da loja (`appdetails`, 4 s; sem resposta, vale a lista curta).
- `branch` é `public`; sem ela, a branch sem senha atualizada mais recentemente. `buildid` pode ser
  `null` (DLC, ferramentas, apps sem branches públicas).

### 6.1 `meta.json` (responsabilidade do app)

O motor **não** escreve `.accela/meta.json` (para não disputar ownership com a Biblioteca).
Sugestão de schema (o app grava após `DONE`):

```json
{
  "schema": 1,
  "appid": "1002300",
  "game_name": "Fear & Hunger",
  "header_url": "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/1002300/header.jpg",
  "buildid": "6749053",
  "destination": "/sdcard/Games/Pc/Fear & Hunger",
  "depots": [{"id": "1002301", "desc": "Fear & Hunger Content", "size": 1025073699,
              "size_human": "977.6 MB"}],
  "manifests": {"1002301": "6022209423703190494"},
  "goldberg": {"applied": false, "reason": "no_steam_api", "dirs": []},
  "steamless": {"applied": false, "status": "no_drm", "unpacked": [], "no_drm": ["Game.exe"]},
  "final_bytes": 1025073699,
  "engine_version": "1.0.0",
  "installed_at": "2026-12-16T21:40:00Z",
  "elapsed_ms": 78123
}
```

Para `goldberg --apply/--remove` e `steamless` avulsos, o app atualiza os campos
`goldberg`/`steamless`/`final_bytes` a partir do `DONE` desses comandos. Para detectar estado sem
meta, a Biblioteca pode checar: `steam_settings/` + `steam_appid.txt` + `*.valve` (Goldberg) e
`.depotdownloader/depot.config` (instalado). O `DONE` já retorna tudo que o meta precisa
(`destination, appid, game_name, header_url, buildid, depots, manifests, goldberg_applied,
steamless_applied, final_bytes, elapsed_ms`, mais `goldberg.dirs`/`steamless` completos).

---

## 7. `--health` — JSON

```json
{
  "ok": true,
  "engine": "accela-engine", "engine_version": "1.0.0", "protocol": 1,
  "mode": "proot",
  "label": "Motor pronto",
  "lines": [
    "rootfs: Ubuntu 24.04.3 LTS · python 3.12.3",
    "modo: proot 5.1.107.105",
    "dotnet: 9.0.23 · DepotDownloader: 3.4.0",
    "Steamless: ok (7 plugins) · Goldberg: ok",
    "/sdcard: ok (376.4 GB livres) · /app: ok",
    "DNS: 8.8.8.8, 1.1.1.1, 9.9.9.9"
  ],
  "elapsed_s": 1.8,
  "checks": {
    "rootfs": {"ok": true, "distro": "Ubuntu 24.04.3 LTS", "kernel": "...", "machine": "aarch64"},
    "python": {"ok": true, "version": "3.12.3", "executable": "/usr/bin/python3"},
    "mode": {"value": "proot", "engine_dir": "/data/user/0/com.tachibanalabs.accela/files/engine"},
    "proot": {"ok": true, "version": "5.1.107.105", "bin": ".../proot/libproot.so", "mode": "proot"},
    "root": {"ok": false, "mode": "proot", "helper": null},
    "dotnet": {"ok": true, "path": "/opt/accela/dotnet/dotnet", "version": "9.0.23",
               "runtimes": ["Microsoft.NETCore.App 9.0.23 [/opt/accela/dotnet/shared/Microsoft.NETCore.App]"]},
    "depotdownloader": {"ok": true, "version": "3.4.0+ef4c59af...", "runtime": ".NET 9.0.23 on Ubuntu 24.04.3 LTS"},
    "steamless": {"ok": true, "cli": true, "api": true, "plugins": 7, "exit_code": 1},
    "goldberg": {"ok": true, "missing": [], "files": {"windows/steam_api64.dll": 18140072, "...": "..."}},
    "genints": {"ok": true, "patterns": 36, "selftest": "pass"},
    "storage": {
      "sdcard": {"path": "/sdcard", "exists": true, "writable": true, "ok": true,
                 "free_human": "376.4 GB", "free_bytes": 404000000000, "total_bytes": 499000000000},
      "app": {"path": "/app", "exists": true, "writable": true, "ok": true, "...": "..."},
      "tmp": {"path": "/tmp", "exists": true, "writable": true, "ok": true}
    },
    "dns": {"ok": true, "servers": ["8.8.8.8", "1.1.1.1", "9.9.9.9"]}
  },
  "errors": [],
  "warnings": []
}
```

- Críticos (definem `ok`): `rootfs, python, dotnet, depotdownloader, steamless, goldberg, genints`.
- Informativos: `proot/root/mode/storage/dns` (viram `warnings` se `/sdcard` ou `/app` não
  graváveis, sem DNS, etc.).
- `--network`: adiciona `checks.network` (TLS até `api.steampowered.com:443`).
- `--text`: saída humana (para terminal/Logcat), não JSON.
- Exit: `0` se `ok`, `10` se algum crítico falhou (o JSON ainda é impresso).
- Em falha de leitura do próprio motor (ex.: `engine/` não extraído), o app deve tratar como
  `available=false` usando exit ≠0/stderr.

---

## 8. Android: empacotamento e execução

### 8.1 Assets e extração
Ver §2. Assets: `assets/engine/engine-payload.tgz` (87 MiB, conteúdo gzip — **não** use sufixo
`.gz`, que o AGP gunzipa no `mergeAssets`) + `assets/engine/engine-manifest.json`.
Extração via `/system/bin/tar -xzf ... -C <filesDir>/engine -o` (toybox 0.8.6 do Thor validado;
`-J`/xz **não** funciona). Alternativa: extrair no build/instalação? Não — o APK é read-only;
extração no primeiro uso é obrigatória. `proot-jni/` **não** é incluído no APK com `targetSdk 28`
(usa o `proot/` do payload em `filesDir`); só é necessário se o app migrar para `targetSdk ≥ 29`.

### 8.2 Modo padrão — proot (sem root)
- `targetSdk 28` + `requestLegacyExternalStorage=true` + `READ/WRITE_EXTERNAL_STORAGE`;
  `INTERNET`.
- `ProcessBuilder(File(filesDir,"engine/accela").path, ...args)` (ou `/system/bin/sh <accela>`).
- `--events-file` em `filesDir/events/<job>.log` (append; truncar antes).
- proot 5.1.107.105 bionic (Termux) patchado; `PROOT_LOADER=<engine>/proot/loader`;
  `PROOT_TMP_DIR=<engine>/tmp`; `LD_LIBRARY_PATH=<engine>/proot` (o launcher já faz).
- Sem root, sem mounts; `/sdcard` e `/app` são bind do proot.
- Sinal de cancelamento: `process.destroy()` (SIGTERM) → engine mata o DepotDownloader e emite
  `FAILED E_CANCELLED`; `proot --kill-on-exit` limpa filhos.

### 8.3 Fallback para `targetSdk ≥ 29` (nativeLibraryDir)
Se o app não puder usar `targetSdk 28`:
1. Copie `dist/proot-jni/*.so` para `jniLibs/arm64-v8a/` (`libproot.so`, `libtalloc.so`,
   `libandroid-shmem.so`, `libprootloader.so`; `libprootloader32.so` opcional/`armeabi-v7a`).
   Use `packaging { jniLibs { useLegacyPackaging = true } }` (ou `android:extractNativeLibs="true"`)
   para os `.so` serem extraídos para `nativeLibraryDir`.
2. O rootfs continua sendo extraído em `filesDir/engine` (dados, sem exec).
3. Invoque com env:
   `ACCELA_PROOT_DIR=<nativeLibraryDir>` e
   `ACCELA_PROOT_LOADER=<nativeLibraryDir>/libprootloader.so` (o launcher usa
   `$ACCELA_PROOT_DIR/libproot.so` e as libs via `$ORIGIN`).
4. Armazenamento: use `MANAGE_EXTERNAL_STORAGE`+`/sdcard` ou destinos em `filesDir`/SAF
   (o bind `/sdcard` continua; `/app` = `filesDir`).
> Este caminho é **não testado no Thor** (o app está em targetSdk 28); o modo proot via filesDir
> é o validado.

### 8.4 Root + chroot (opt-in, `ACCELA_MODE=root|auto`)
- **Não usar por padrão**; RootProbe apenas manual/diagnóstico. Decisão do time: `proot` default.
- Requer um root helper que execute `sh <script> <args>` como root (ex.: `/data/local/tmp/thor`
  ou um wrapper criado pelo app com `app_process / PServerExec`); o launcher usa
  `ACCELA_ROOT_HELPER` (default `/data/local/tmp/thor`) ou `<engine>/root-helper.sh`.
- Fluxo: `run-root.sh <engine_dir> <app_files_dir> <args_file> <root_helper> [volume...]` — monta **somente**
  `/proc`, `/dev`, `/sys`, `/storage/emulated/0`→`/sdcard`, `/storage/<volume>` citados nos
  argumentos (mesmo caminho), `<filesDir>`→`/app`,
  `<engine>/etc/resolv.conf`, `<engine>/tmp`→`/tmp`; `chroot` no rootfs; executa o engine como
  root; **desmonta tudo em `trap EXIT/INT/TERM/HUP`** e antes de montar limpa mounts órfãos.
- **Importante (Android 13)**: não há isolamento de mount namespace para processos comuns
  (`unshare -m`/`mount --make-rprivate` não funcionam no toybox); mounts são globais enquanto
  ativos. Por isso: só rode root+chroot quando o usuário não estiver usando o aparelho, e sempre
  rode `accela cleanup` após uma sessão interrompida (ou antes de re-extrair o rootfs).
- `PServerExec` bufferiza stdout → use `--events-file` (o engine grava e faz flush por linha).
- `run-root.sh` retorna 90 se o setup de mount falhar; o launcher faz fallback automático para
  proot (em `auto` e em `root`).
- `--health` reporta `mode:"root-chroot"`, `root.ok:true`, `proot.ok:true`.

---

## 9. Comportamento de rede e erros comuns

| Sintoma | Causa provável | Ação |
|---|---|---|
| `E_DOWNLOAD ... Could not connect to Steam after 10 tries` | DNS/sem internet/bloqueio | testar `--health --network`; ajustar `<engine>/etc/resolv.conf` com DNS do `ConnectivityManager` |
| `E_DOWNLOAD ... 404 for depot manifest` | manifest/zip desatualizado ou key errada | rebaixar zip do Hubcap |
| `E_DOWNLOAD` com `cause: key` | content key do zip errada | baixar outro zip |
| `E_DOWNLOAD` com `cause: filesize` | arquivo maior que 4 GB em cartão FAT32 | cartão em exFAT ou armazenamento interno |
| exit 12 sem eventos | cartão SD fora do aparelho | recolocar o cartão ou trocar o destino |
| `E_DEPOT ... No manifest file for depot X` | zip sem `{depot}_{manifest}.manifest` | rebaixar zip; conferir `list` (`available`) |
| `E_DEPOT ... Unknown depot` | id inexistente/DLC | usar ids de `list`; DLC sem key não é baixável junto |
| `E_DEPOT ... appid mismatch` | `--appid` diferente do LUA | usar o appid do `list` |
| `E_RUNTIME`/health `dotnet ok:false` | rootfs mal extraído | re-extrair payload; conferir sha256 |
| `E_GOLDBERG ... replacement not found` | assets Goldberg corrompidos | re-extrair payload |
| `E_STEAMLESS` | Steamless falhou em todos os `.exe` (erro duro) | arquivos baixados ficam no destino; `details.download` indica o que foi baixado |
| `E_ZIP` | caminho inexistente ou SAF `content://` | copiar o zip para `filesDir`/`/sdcard` antes |
| progresso para em 0% | arquivos muito pequenos/`--filelist` | `PROGRESS` tem granularidade por bytes; DONE/DEPOT_DONE traz os totais |
| app não consegue executar `accela` | targetSdk ≥29 ou perdeu bit +x | usar `/system/bin/sh <accela>`; ou §8.3; targetSdk 28 |

---

## 10. Evidências de validação (2026-12-16)

1. **Thor (AYN Thor, Android 13, arm64) — proot bionic + .NET 9 + DepotDownloader ARM64**:
   - `proot --version` em `/data/local/tmp` (domínio shell) OK;
   - rootfs Ubuntu 24.04 arm64 + python3 + OpenSSL 3.0.13 (TLS 1.3 para `api.steampowered.com`) OK;
   - `dotnet --info` → `9.0.23 linux-arm64`; `DepotDownloader -V` → `3.4.0+ef4c59af...` OK;
   - download real do depot `1002301` (F&H) com `-filelist` (5 arquivos: Game.exe + 4) em **4,75 s**;
     **SHA-1 5/5 idêntico** ao `sha_content` do manifest;
   - Steamless ARM64: 7 plugins carregados; `Game.exe` → exit 1 (sem SteamStub); `Road96.exe`/`VHOLUME.exe` → exit 1. (Não foi possível validar um `.exe` com SteamStub real: não há nenhum nos jogos disponíveis.)
2. **Thor — root+chroot (opt-in)** via `/data/local/tmp/thor`: `mount` mínimo + `chroot` +
   `python3` + `dotnet --info` + escrita em `/sdcard` como root OK. Mounts foram limpos
   manualmente; o incidente de rede de 21:26 foi um crash do `system_server` (tombstone), não
   relacionado (ver `docs/INCIDENT_2026-12-16.md`). **Download completo via chroot não foi
   concluído** (Thor ficou em quarentena); o fluxo root+chroot foi validado apenas até
   `dotnet --info`/escrita em `/sdcard`.
3. **PC (host + qemu-aarch64)**:
   - `genints` port reproduz **exatamente** o `steam_interfaces.txt` do `generate_interfaces_x64`
     em 3 DLLs reais (VHOLUME 29 linhas, Road 96 30, steam_api64 do Goldberg 370; padrões, ordem e
     duplicatas); `generate_interfaces_x32` idêntico ao x64 nos padrões;
   - Goldberg apply/remove em diretório dummy: `.valve`, `steam_settings/`, `steam_appid.txt`,
     `steam_interfaces.txt` (29 linhas idênticas às do genints); `--remove` restaura o original
     **byte-idêntico** (SHA-1 `8c6388f7...`); idempotente;
   - E2E host com DepotDownloader .NET 9 x64: F&H `--filelist` + `--steamless` + `--verify-files`
     → 5/5 SHA-1; VHOLUME `steam_api64.dll` (depot 4131731) → baixado, SHA-1 validado, Goldberg
     aplicado no diretório aninhado, interfaces 29 linhas exatas, DLL Goldberg SHA-1
     `85700627...`; `goldberg --remove` via CLI restaurado;
   - E2E dentro do rootfs ARM64 (qemu-aarch64): `--health` ok=true; `list 1002300.zip` (4 depots,
     sizes, manifests, buildid 6749053); download VHOLUME + verify + Goldberg ok.
4. **Payload**: extração `tar -xzf` testada; launcher testado com proot stub (tradução de
   caminhos `/app`, `/sdcard`, binds e args file); `--health` ok=true a partir do payload extraído.

---

## 11. Limitações e pendências conhecidas

- **Não validado no sandbox do app (`untrusted_app`)**: o proot foi validado no domínio `shell`
  do Thor (/data/local/tmp). O teste dentro do app (targetSdk 28, `run-as`/`EngineBridge`) e o
  primeiro download completo (F&H ~1 GB) no Thor ficaram pendentes da liberação do aparelho.
- **Root+chroot**: opt-in, apenas parcialmente validado (ver §10.2); mounts são globais (Android
  sem namespace isolado) — usar com cautela e sempre `accela cleanup`.
- **SteamStub real**: não há `.exe` protegido disponível para provar o unpack; a execução ARM64
  do Steamless, plugins e códigos de saída estão validados.
- **targetSdk ≥29 / nativeLibraryDir**: caminho `proot-jni` documentado, não testado no Thor.
- **Sem API do Steam**: `os`/`lang`/`buildid` vêm de heurística/LUA (não há enriquecimento via
  Steam Web API como no desktop); `dlcs`/shared depots aparecem como depots se tiverem key.
- **Sem pausa/retomada** (`pauseResume=false`); cancelar + rebaixar retoma (arquivos já baixados
  são validados com `-validate`).
- **Order**: Steamless roda antes de Goldberg (UI); ACCELA desktop faz Goldberg antes.
  Funcionalmente independentes.
- **Multi-`steam_api` no mesmo diretório**: `steam_interfaces.txt` é a união dos `.valve`
  (ACCELA desktop deixa o último sobrescrever); na prática cada diretório tem 1.
- **Anticheat/Denuvo/SteamStub de variantes não suportadas**: fora do escopo (mesmo do ACCELA).
- **`--list` não usa API Hubcap** (o app já tem a busca/API); `header_url` é montada pelo engine
  no DONE com o padrão `shared.akamai.steamstatic.com/.../header.jpg`.
- **Full download de 1 GB** não medido no Thor (subset de 1,6 MB levou 4,75 s; throughput do
  DepotDownloader é o mesmo do desktop, limitado pela rede/Steam).
- Limpeza de resíduos de teste no Thor (`/data/local/tmp/accela-test`, `/sdcard/AccelaEngineTest`)
  pendente — o lead vai coordenar com o usuário.

---

## 12. Reproduzir o build

Ver [`engine/README.md`](README.md) e [`engine/build/build_engine.sh`](build/build_engine.sh).
Payload 1.1.0: gerado com `--skip-rootfs --skip-fetch` (rootfs em cache; o diff contra o 1.0.0 é só
`accela_engine/*.py`, `AccelaPics.*`, `VERSION` e `ENGINE.json`).
Resumo: `bash engine/build/build_engine.sh` (baixa Ubuntu base/dotnet/proot/debs, monta rootfs
com proot+qemu no PC, copia deps do ACCELA desktop, gera `engine/dist/engine-payload.tar.gz` +
`engine-manifest.json` + `SHA256SUMS`).
