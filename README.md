<p align="center">
  <a href="https://acceladroid.com"><img src="assets/readme/thor.webp" width="560" alt="ACCELA running on both screens of an AYN Thor" /></a>
</p>
<p align="center">
  <img src="assets/readme/wordmark.png" width="330" alt="ACCELA" />
</p>
<p align="center">PC games on Android</p>
<p align="center">
  <a href="https://github.com/33gsen/accela-android/releases/latest">Download</a> &nbsp;·&nbsp;
  <a href="https://acceladroid.com">Try it in your browser</a> &nbsp;·&nbsp;
  <a href="https://discord.gg/pZRAnsqAKp">Discord</a>
</p>
<p align="center">
  <a href="https://github.com/33gsen/accela-android/releases"><img src="https://img.shields.io/github/downloads/33gsen/accela-android/Accela.apk?displayAssetName=false&style=for-the-badge&label=downloads&labelColor=2a1d22&color=d2738a" alt="Total downloads of ACCELA" /></a>
</p>

ACCELA searches for PC games, downloads them and keeps them in a library on your Android phone or handheld. When a game is ready, it opens in GameNative, GameHub or DroidDeck. If the game has an Android version made by the community, ACCELA can set that up instead.

Games aren't included. You search with your own Hubcap key or open a .zip you already have.

> ACCELA is early in development and maintained by one person, so expect rough edges and changes between releases.

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="assets/readme/road-dark.webp" />
    <img src="assets/readme/road-light.webp" width="100%" alt="An AYN Thor searches for a game and downloads it, then turns into a phone" />
  </picture>
</p>

- Search by name. On the AYN Thor, the second screen follows the game you have open.
- Download to internal storage or an SD card. You can stop halfway and continue later.
- Choose the DLC before a download, and add or remove it later in the Library.
- See a warning before you download a game with Denuvo or an anti-cheat.
- Update a game in place when a newer build comes out.
- Choose between the PC version and the Android one when a game has both.

## Android versions

Fans have ported some PC games to Android. These ports run as normal apps, without a PC runner, but most need the files of the original game. ACCELA downloads the game and the port together, prepares the files and hands the app to Android's installer.

The list has more than 1,200 games. About 400 of them are PC games from Steam, including Balatro, Celeste, Fallout, Half-Life, Hollow Knight, RimWorld, Slay the Spire and Stardew Valley. The rest aren't on Steam. In the search results, a small robot marks the games that have a port, and switching from PC to Android shows only those. When a game has more than one port, ACCELA shows how they differ and which one suits your device best.

Some ports need a console ROM, a GOG copy, an older edition or a Steam account that owns the game. ACCELA can't provide those, and the game's page says so before you download.

Each port belongs to its own project and is downloaded from that project's GitHub releases.

## Download

Get the APK from [GitHub Releases](https://github.com/33gsen/accela-android/releases/latest), or let [Obtainium](https://github.com/ImranR98/Obtainium) keep it updated. Those are the only official sources; ACCELA isn't on Google Play.

<p align="center">
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/33gsen/accela-android"><img src="assets/readme/obtainium-badge.png" height="56" alt="Get it on Obtainium" /></a>
</p>

You need Android 8 or newer on an arm64 device. ACCELA is tested on a Galaxy S25+ and an AYN Thor.

<details>
<summary><b>Before you install</b></summary>
<br />

- Search and downloads need your own Hubcap key (Settings → Account). Local `.zip` files work without it.
- ACCELA isn't a store. You are responsible for what you download.
- Android versions are separate apps by other developers. ACCELA checks each app's signature before installing it, but it doesn't review the app itself. Report problems inside the game to its project.
- To play PC games you need an app that runs them. We recommend GameNative. GameHub also works, but ACCELA can only open the Play Store version, not start a game in it. DroidDeck is experimental: it only works for games that run there as custom games.
- Updates are required. When a new version is out, ACCELA asks you to install it before you continue. You can still get in without a connection, while a game is downloading or if the update fails.
- Games can take several GB. You can pick an SD card as the games folder in Settings.
- To add ACCELA to Obtainium by hand, choose **Add App** and paste `https://github.com/33gsen/accela-android`.
- Each release has a [SHA256SUMS](https://github.com/33gsen/accela-android/releases/latest/download/SHA256SUMS) file. Past changes are in the [changelog](CHANGELOG.md).

</details>

<details>
<summary><b>Community reports</b></summary>
<br />

The game page shows compatibility reports from [EmuReady](https://www.emuready.com), read-only. People submit them, so they may be missing or out of date.

- Only runners for PC games are shown. Reports for your exact device come first, then reports for its chip.
- A report has the author's notes, verdict, resolution, driver, votes and date, plus FPS when the author entered it.
- You can view and copy the configuration in a GameNative report. ACCELA can also save it as a file and show you how to import it in GameNative.

Reports and configurations are © their authors. Data by EmuReady (GPL-3.0-or-later).

</details>

<details>
<summary><b>Privacy</b></summary>
<br />

ACCELA has no telemetry, analytics, ads or accounts. The Hubcap key stays on the device and is sent only in the Hubcap requests it authorizes.

Community data is on by default (Settings → About). While it is on, ACCELA sends game IDs and your device's brand and model to EmuReady, and nothing else. Turning it off stops those requests and erases saved reports.

Home reads Steam's public game lists. ACCELA also asks GitHub for its own updates, the list of Android versions and new releases of the ones you install or open. None of these requests carries an account or a device ID.

</details>

<details>
<summary><b>Credits</b></summary>
<br />

- **ACCELA / Enter The Wired**: the desktop project this Android port is based on.
- **fauux** ([fauux.neocities.org](https://fauux.neocities.org/)): Wired art, Lain GIFs and the eye that inspired ACCELA. **Serial Experiments Lain** characters and art belong to their respective creators.
- **EmuReady** ([emuready.com](https://www.emuready.com)): compatibility reports and runner configurations, GPL-3.0-or-later.
- **Obtainium** ([ImranR98/Obtainium](https://github.com/ImranR98/Obtainium)): optional updater. The badge is by its project.
- **Open-source components**: [DepotDownloaderMod](https://github.com/lunaeves/DepotDownloaderMod), [SteamKit2](https://github.com/SteamRE/SteamKit), [Steamless](https://github.com/atom0s/Steamless), [Goldberg](https://gitlab.com/Mr_Goldberg/goldberg_emulator), [proot](https://github.com/termux/proot), the [.NET runtime](https://github.com/dotnet/runtime) and the app libraries. Licences are in [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).

Image sources and licences: [ASSETS.md](ASSETS.md).

</details>

## Community

<p align="center">
  <a href="https://discord.gg/pZRAnsqAKp"><img src="assets/readme/discord.webp" width="220" alt="Discord" /></a>
</p>
<p align="center">
  <a href="https://discord.gg/pZRAnsqAKp"><b>Join the ACCELA Discord</b></a>
  <br />
  Bugs, questions and ideas go here.
</p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="assets/readme/shut-dark.webp" />
    <img src="assets/readme/shut-light.webp" width="420" alt="The AYN Thor closes" />
  </picture>
  <br />
  <sub>close the world, open the nExt</sub>
</p>

<p align="center">
  <sub><a href="LICENSE">GPL-3.0</a>. An unofficial community port, not affiliated with Valve, Steam, Hubcap or AYN.</sub>
</p>
