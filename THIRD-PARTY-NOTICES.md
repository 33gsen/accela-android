# Third-party notices

ACCELA Android's own source is licensed under **GPL-3.0** (see [`LICENSE`](LICENSE)). The components,
data and marks below remain the property of their respective authors and are distributed or used under
their own terms. This file is informational; where a project's full licence text is required, follow
the project link.

## Embedded engine (`engine/dist`)

The release APK embeds an engine payload (version 1.1.0, gzip tarball) containing a minimal Ubuntu
userland, the .NET runtime and command-line tools. It is assembled by
[`engine/build/build_engine.sh`](engine/build/build_engine.sh); pins and checksums are in
[`engine/dist/engine-manifest.json`](engine/dist/engine-manifest.json) and
[`engine/dist/SHA256SUMS`](engine/dist/SHA256SUMS).

| Component | Version / notes | Licence | Source |
|---|---|---|---|
| Ubuntu 24.04.3 LTS arm64 base system + selected noble packages (Python 3.12.3, glibc, OpenSSL, …) | Minimal rootfs inside the payload | Each package under its own licence; copyright/licence texts are in the payload under `/usr/share/doc/<package>/copyright` | Ubuntu packages, https://packages.ubuntu.com/ |
| .NET runtime | 9.0.23, linux-arm64 | MIT | https://github.com/dotnet/runtime |
| DepotDownloaderMod | 3.4.0 + commit `ef4c59af4964c3a49a2effb40860dd0514c8365d` | GPL-2.0 | https://github.com/lunaeves/DepotDownloaderMod |
| SteamKit2 | Bundled dependency of DepotDownloader | LGPL-2.1 | https://github.com/SteamRE/SteamKit |
| protobuf-net, QRCoder, System.IO.Hashing, ZstdSharp.Port | Bundled dependencies of DepotDownloader | Apache-2.0, MIT, MIT, MIT | https://github.com/protobuf-net/protobuf-net · https://github.com/codebude/QRCoder · https://github.com/dotnet/runtime · https://github.com/oleg-st/ZstdSharp |
| Steamless | Steamless.CLI + 7 unpackers, upstream binary | **CC BY-NC-ND 4.0** | https://github.com/atom0s/Steamless |
| Goldberg Steam Emulator | Windows/Linux libraries + `steam_settings` | LGPL-3.0-or-later | https://gitlab.com/Mr_Goldberg/goldberg_emulator |
| proot | 5.1.107.105 (Termux build), patched: `RUNPATH=$ORIGIN`, `DT_NEEDED libtalloc.so`; patch in [`engine/build/tools/patch_proot.py`](engine/build/tools/patch_proot.py) | GPL-2.0-or-later | https://github.com/termux/proot · https://proot.me |
| libtalloc | 2.5.0 (Termux) | LGPL-3.0-or-later | https://talloc.samba.org/ |
| libandroid-shmem | 0.7 (Termux) | BSD-3-Clause | https://github.com/termux/libandroid-shmem |

Notes:

- **Steamless** is distributed under Creative Commons Attribution-NonCommercial-NoDerivatives 4.0
  International, separately from ACCELA's GPL-3.0 code. It is bundled unmodified as a standalone
  command-line tool; the engine calls it and never links it into ACCELA's own code. Because of its
  licence, do not sell or modify the Steamless component.
- The Goldberg `steam_settings` and the engine's `genints` helper (a separate Python port under
  [`engine/build/files/engine/accela_engine/genints.py`](engine/build/files/engine/accela_engine/genints.py))
  are included as part of the engine source. Source for Goldberg is available at the link above.
- Build-time helpers (QEMU user-static, a static x86_64 proot, etc.) are used only to assemble the
  rootfs and are not shipped in the APK.
- `engine/` is GPL-3.0 as part of this repository; the table above covers the third-party components
  inside its payload.

## App libraries

The app bundles the following open-source libraries (versions as pinned in
[`accela-android/gradle/libs.versions.toml`](accela-android/gradle/libs.versions.toml) and
[`accela-android/app/build.gradle.kts`](accela-android/app/build.gradle.kts)):

| Component | Used for | Licence |
|---|---|---|
| Jetpack Compose · Material 3 Expressive / Compose Material 3 · Material Components · AndroidX Core, Activity, Lifecycle, Navigation, DataStore | UI, state, navigation, settings | Apache-2.0 — https://github.com/androidx/androidx |
| Media3 ExoPlayer 1.5.1 | Game trailers | Apache-2.0 — https://github.com/androidx/media |
| OkHttp 5.5.1 | Hubcap, community and update HTTP | Apache-2.0 — https://square.github.io/okhttp/ |
| Conscrypt 2.10.0 (`conscrypt-android`) | Encrypted connections on networks that block Hubcap | Apache-2.0 — https://github.com/google/conscrypt |
| Coil 3.6.3 (compose, GIF, network) | Covers, animated art | Apache-2.0 — https://github.com/coil-kt/coil |
| Haze 2.3.0 (core, blur, Material 3) | Frosted dock / dynamic blur | Apache-2.0 — https://github.com/chrisbanes/haze |
| Kotlin 2.5.0 · kotlinx.coroutines 1.11.0 · kotlinx.serialization 1.13.0 | Language/runtime/serialization | Apache-2.0 — https://kotlinlang.org/ · https://github.com/Kotlin/kotlinx.coroutines · https://github.com/Kotlin/kotlinx.serialization |
| JetBrains Mono (regular/medium/bold), bundled in the app | Technical labels only | SIL Open Font License 1.1 — https://github.com/JetBrains/JetBrainsMono |

Development and test tooling (not part of the shipped APK): Android Gradle Plugin 9.5.3, Gradle 9.9.4,
Kotlin Gradle Plugin, JUnit 4.13.2. They remain under their respective licences (Apache-2.0 and
EPL-1.0 for JUnit).

## Presentation assets

Sources and credits for the README images are listed in [`ASSETS.md`](ASSETS.md).

## Data, services and marks

- **Hubcap** — a third-party service. ACCELA uses the user's own Hubcap key for search and downloads;
  the key is stored on the device and is not bundled. ACCELA is not affiliated with Hubcap.
- **EmuReady** (https://www.emuready.com) — community compatibility data and runner configurations,
  fetched at runtime and shown read-only. EmuReady is licensed GPL-3.0-or-later; its data is
  user-submitted and credited in the app.
- **Android versions of PC games** — each one is a separate app that belongs to its project and keeps its
  own licence. None is bundled; ACCELA downloads it from the project's GitHub releases when the user asks.
- **Denuvo and anti-cheat warnings** — `protection/games.json` puts together what Steam's public store pages
  say, the Steam curator "Denuvo Games" and **AreWeAntiCheatYet**
  (https://github.com/AreWeAntiCheatYet/AreWeAntiCheatYet, MIT, Copyright © 2021 Starz0r, Curve). ACCELA also reads a
  game's public store page before it downloads the game. Denuvo and the names of the anti-cheats belong to their owners.
- **Obtainium** (https://github.com/ImranR98/Obtainium) — optional updater, GPL-3.0. Its official
  badge/icon are reproduced in the README under its project's terms.
- **GameNative** (https://gamenative.app), **GameHub**, **GameHub Lite**, **BannerHub** and
  **DroidDeck** — optional third-party runners. None is bundled and ACCELA is not affiliated with them.
  ACCELA can hand a registered game or a community configuration to GameNative, and can ask GameHub
  Lite, BannerHub or DroidDeck to open a game they support. It does not change their data.
- **Steam / Valve** — Steam is a trademark of Valve Corporation. ACCELA is an unofficial community
  port, not affiliated with Valve or Steam; games are not included.
- **AYN Thor** — a trademark of AYN. ACCELA is not endorsed by AYN.
- **fauux / Serial Experiments Lain** — Lain/Wired artwork and GIFs by fauux (https://fauux.neocities.org/);
  Serial Experiments Lain characters and art belong to their respective creators. The artwork, including
  the cover frame, is used with credit and is not licensed under ACCELA's GPL-3.0.
- **PC game titles, cover art, screenshots and community content** shown in the app and in the README
  images belong to their respective owners and are used for identification/illustration.
- **ACCELA / Enter The Wired** — the desktop project this Android app is an unofficial community port
  of; ACCELA / Enter The Wired belong to the ACCELA desktop project.
