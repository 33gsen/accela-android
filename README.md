<p align="center">
  <img src="assets/readme/icon.png" width="88" alt="ACCELA icon" />
</p>
<p align="center">
  <img src="assets/readme/hero-banner.png" alt="ACCELA cover: Lain drawn in light stripes, with the ACCELA wordmark" width="100%" />
</p>
<p align="center">
  <a href="https://github.com/33gsen/accela-android/releases"><img src="https://img.shields.io/github/v/release/33gsen/accela-android?style=for-the-badge&labelColor=140d11&color=E39AB0&logo=github&logoColor=F3D9E1" alt="Latest release" /></a>
  <a href="https://github.com/33gsen/accela-android/releases"><img src="https://img.shields.io/github/downloads/33gsen/accela-android/total?style=for-the-badge&labelColor=140d11&color=E39AB0" alt="Downloads" /></a>
  <a href="https://discord.gg/8rCCzYytn"><img src="https://img.shields.io/badge/Discord-Join%20the%20community-5865F2?style=for-the-badge&labelColor=140d11&logo=discord&logoColor=F3D9E1" alt="Join the ACCELA Discord" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-E39AB0?style=for-the-badge&labelColor=140d11" alt="GPL-3.0" /></a>
  <img src="https://img.shields.io/badge/Android%208%2B-arm64-E39AB0?style=for-the-badge&labelColor=140d11&logo=android&logoColor=F3D9E1" alt="Android 8+ · arm64" />
  <img src="https://img.shields.io/badge/AYN%20Thor-Companion-E39AB0?style=for-the-badge&labelColor=140d11" alt="AYN Thor Companion" />
</p>
<p align="center">
  <a href="#what-is-accela">What is ACCELA</a> ·
  <a href="#screenshots">Screenshots</a> ·
  <a href="#two-screens">Two screens</a> ·
  <a href="#community">Community</a> ·
  <a href="#download">Download</a> ·
  <a href="#credits">Credits</a>
</p>

---

## What is ACCELA

ACCELA is an Android app for PC games. You can search for a game, download it, keep installed games in a library, and see each game's size, build number and build date. It can check for newer builds and update a game in place. On the AYN Thor, the second display shows a Companion that follows the game on the main screen.

It's a community-built port of the ACCELA desktop project (Enter The Wired). The app is an APK you install yourself. The interface is Material 3 Expressive, with a dark theme and rose accents by default and Material You as an option. It runs in English and Portuguese.

> ACCELA is early in development. It's an experimental project maintained by one person, so expect rough edges and changes between releases.

---

## Screenshots

Screenshots from the app on a Galaxy S25+.

<p align="center">
  <img src="assets/readme/phone-home.png" width="31%" alt="Home" />
  <img src="assets/readme/phone-search.png" width="31%" alt="Search results" />
  <img src="assets/readme/phone-focus.png" width="31%" alt="Hollow Knight game page" />
</p>
<p align="center">
  <sub><b>Home</b> · <b>Search</b> · <b>Game page</b></sub>
</p>

<p align="center">
  <img src="assets/readme/phone-community.png" width="31%" alt="Community verdict on Hollow Knight" />
  <img src="assets/readme/phone-community-sheet.png" width="31%" alt="All community reports" />
  <img src="assets/readme/phone-gamenative-config.png" width="31%" alt="GameNative configuration from a report" />
</p>
<p align="center">
  <sub><b>Community</b> · <b>Reports</b> · <b>GameNative configuration</b></sub>
</p>

---

## Two screens

The AYN Thor has two displays, and ACCELA uses both. The main screen shows the app as it is on a phone. The second screen is the Companion: it follows the game you have open on the main screen and can open its reports without leaving the game.

<p align="center">
  <img src="assets/readme/thor-main-library.jpg" width="61%" alt="Thor main screen: Library" />
  <img src="assets/readme/thor-companion-idle.jpg" width="36%" alt="Thor Companion: idle" />
</p>
<p align="center">
  <sub>Library on the main screen, Companion idle.</sub>
</p>

---

## Community

Join the [ACCELA Discord](https://discord.gg/8rCCzYytn) for questions, bug reports and release news.

Compatibility reports and runner configurations come from [EmuReady](https://www.emuready.com). ACCELA shows them on the game page, read-only. Reports are user-submitted, so they may be missing or out of date.

- Only runners for PC games are shown; console emulators are left out.
- Reports for your exact device appear first, then reports for its chip. You can filter them by runner.
- A report shows the author's notes, the verdict, FPS when the reporter entered one, resolution, driver, votes and date. The “See all reports” button opens the full list.
- For GameNative reports, you can view and copy the configuration. With a registered game and GameNative 1.3.0 or newer, “Open with this config” sends it to GameNative for one run. It may ignore some settings.

<p align="center">
  <sub>Reports and configurations are © their authors · data by <a href="https://www.emuready.com">EmuReady</a> (GPL-3.0-or-later)</sub>
</p>

---

## Download

> GitHub Releases and Obtainium are the only official sources. ACCELA is not on Google Play, and copies from other sites are not verified.

### GitHub Releases

Every release is one signed APK.

<p align="center">
  <a href="https://github.com/33gsen/accela-android/releases/latest/download/Accela.apk"><b>Download Accela.apk</b></a>
  &nbsp;·&nbsp;
  <a href="https://github.com/33gsen/accela-android/releases">All releases</a>
  &nbsp;·&nbsp;
  <a href="https://github.com/33gsen/accela-android/releases/latest/download/SHA256SUMS">SHA256SUMS</a>
</p>

Release history and notes: [CHANGELOG.md](CHANGELOG.md).

### Obtainium

<p align="center">
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/33gsen/accela-android"><img src="assets/readme/obtainium-badge.png" height="64" alt="Get it on Obtainium" /></a>
</p>

1. Install [Obtainium](https://github.com/ImranR98/Obtainium) if you don't have it.
2. Tap the badge above, or open Obtainium, choose **Add App** and paste `https://github.com/33gsen/accela-android`.
3. Obtainium will pick up new releases from GitHub Releases.

### Before you install

- **Android 8.0+ (API 26), arm64-v8a.** Tested on a Galaxy S25+ and an AYN Thor; other modern arm64 devices may work.
- **Hubcap key:** your own key unlocks search and downloads (Settings → Account). Local `.zip` files work without it.
- **Games are not included.** ACCELA isn't a store; you are responsible for what you download.
- **GameNative, GameHub and DroidDeck are optional.** ACCELA can open a game in whichever of them you have installed. GameNative is the only one that applies a report's configuration. With the Play Store GameHub, ACCELA can only open the app, not start a game in it.
- **Internet** is needed for search, downloads and community data. Games can take several GB of storage.

---

## Privacy

ACCELA has no telemetry, analytics or ads. The Hubcap key stays on the device and is sent only in the Hubcap request it authorizes. Community data is on by default in Settings → About; while it is on, ACCELA sends only the game ID and your device's brand and model to EmuReady. Turning it off stops those requests and erases saved reports. There is no ACCELA account.

---

## Credits

- **ACCELA / Enter The Wired** — the desktop project this Android port is based on.
- **fauux** ([fauux.neocities.org](https://fauux.neocities.org/)) — Wired art, Lain GIFs, the portrait on the cover, and the eye that inspired ACCELA. **Serial Experiments Lain** — characters and art belong to their respective creators.
- **AYN Thor 3D model by NZVengeance** — [open](https://www.printables.com/model/1964696-ayn-thor-open-cad-model-and-stl-at-120deg-150deg-a) and [closed](https://www.printables.com/model/1964693-ayn-thor-closed-cad-model-stl-and-3d-scan), licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Modified: materials, lighting and compositing. The licence covers the model, not AYN's name or logo; ACCELA is unofficial and not endorsed by AYN.
- **EmuReady** ([emuready.com](https://www.emuready.com)) — compatibility reports and runner configurations; GPL-3.0-or-later.
- **Obtainium** ([ImranR98/Obtainium](https://github.com/ImranR98/Obtainium)) — optional updater; badge and icon by its project.
- **Open-source components** — [DepotDownloaderMod](https://github.com/lunaeves/DepotDownloaderMod), [SteamKit2](https://github.com/SteamRE/SteamKit), [Steamless](https://github.com/atom0s/Steamless), [Goldberg](https://gitlab.com/Mr_Goldberg/goldberg_emulator), [proot](https://github.com/termux/proot), the [.NET runtime](https://github.com/dotnet/runtime) and the app libraries. Licences are in [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).
- **Type** — Instrument Serif, Instrument Sans and JetBrains Mono are SIL OFL. Instrument Sans is used on the cover; JetBrains Mono is bundled in the app.

Image sources and licences: [ASSETS.md](ASSETS.md).

<p align="center">
  <img src="assets/readme/lain.gif" width="104" alt="" />
  <br />
  <sub><i>Present day. Present time.</i></sub>
</p>

---

## License

[GPL-3.0](LICENSE). ACCELA Android is an unofficial community port; ACCELA / Enter The Wired belong to the ACCELA desktop project. Not affiliated with Valve, Steam, Hubcap or AYN. fauux / Serial Experiments Lain artwork belongs to its authors.
