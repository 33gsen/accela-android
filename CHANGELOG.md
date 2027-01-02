# Changelog

ACCELA Android uses semantic version names (`MAJOR.MINOR.PATCH`) and increasing Android `versionCode`s.
User-facing release notes live under [`release/notes/`](release/notes/). Each GitHub Release embeds them
in its body and in `latest.json` (English and Português). The app bundles the current version's notes for
its What's New screen, so every release must include them.

## 1.9.2

- **Browsing during a download.** Back leaves the download page for Home's games, and a small card leads back to it.
  On two screens, a game opened meanwhile goes to the top one.
- **See more.** Every category on Home opens in full and loads more games as you scroll.
- **Community ratings** on the download page, with all the reports a tap away. They refresh every hour on a game's
  page and every day on Home.
- Fixes ratings missing from games that EmuReady also lists for a console (Hollow Knight, God of War, Stray), and
  the cuts and stutter when opening a game from Home.

Full notes: [English](release/notes/1.9.2.en.md) · [Português](release/notes/1.9.2.pt-BR.md).

## 1.9.1

- **Choosing the DLC.** Tapping Download on a PC game with DLC shows all of it with covers and sizes, and the
  size on a game's page includes it. DLC that Steam keeps in an app of its own is now listed too.
- **DLC in the Library.** DLC of an installed game can be added or removed without downloading the game again.
  A change that is cancelled or fails is undone. Updates bring new DLC; what was left out stays out.
- **Denuvo and anti-cheat warning.** ACCELA warns before the download. It reads the game's Steam page and a list
  of more than 1,000 games that updates by itself.
- **Downloads.** Percentage and speed keep moving while a large file is downloading. When another app
  turns the Wi-Fi off with the screen, ACCELA turns it back on until the download ends (Settings → Downloads).
- Fixes downloads that stopped at "Content not available" when a DLC had no key for one of its languages (The
  Sims 4), cancelled downloads showing as "In library", PC ratings on the pages of Android versions, and games that
  Steam publishes more than once being counted and downloaded once per copy (Control, Mad Max, Resident Evil 6).

Full notes: [English](release/notes/1.9.1.en.md) · [Português](release/notes/1.9.1.pt-BR.md).

## 1.9.0

- **More Android versions.** The list went from 143 games to more than 1,100, now including games that aren't
  on Steam. ACCELA checks it every time it opens, every four hours at most.
- **Clearer instructions** for how each Android version takes the game's files, and a notice when it needs a
  GOG copy, a console ROM or an older edition.
- **Hubcap blocked by the provider.** When the normal connection fails, ACCELA looks for another way.
- **Opening PC games.** GameNative is recommended and comes first; DroidDeck is experimental and says what it
  needs every time. GameHub Lite opens a game after its ID is pasted once. Community configurations are saved
  as a file to import in GameNative.
- **Required updates.** ACCELA asks for the update before continuing, except without a connection, while a game
  is downloading or when the update fails.
- Removes ACCELA's own sounds. Fixes Home getting stuck on its first page and stalled downloads showing their
  last speed.

Full notes: [English](release/notes/1.9.0.en.md) · [Português](release/notes/1.9.0.pt-BR.md).

## 1.8.0

- **Android versions of PC games.** Search results switch between PC and Android; 143 games have an Android
  version so far. ACCELA downloads the game and its Android app together, checks the app's signature,
  prepares the files and opens Android's installer. The Library starts the game and shows when its project
  has a new version.
- **Choosing a version.** Each one shows what is different, its stars and downloads, and the copy of the
  game it uses. Anything ACCELA can't provide is named before the download.
- **Home.** Lain first, then trending games, games that run great on the device, six genres and a longer
  list. It updates by itself.
- **Downloads.** The game's art fills the screen. On AYN Thor, the game is on top and the progress below.
- **Library and Settings.** One button to sort and filter; Settings is a short list with a page per row.
- **Performance.** Smoother scrolling, tabs and game pages, also at 120 Hz on AYN Thor. The release build
  is now optimized, and the APK went from 115 MB to 99 MB.
- Fixes Mac files downloaded with the PC version, sudden background color changes, unreadable text on dark
  covers and a download service that stayed open.

Full notes: [English](release/notes/1.8.0.en.md) · [Português](release/notes/1.8.0.pt-BR.md).

## 1.7.0

- **SD card as the games folder.** Pick a card in the folder picker; ACCELA tests writing to it, shows its
  free space, and explains when the card is missing, removed mid-download, full or read-only.
- **Correct download progress.** Percentage, speed, time left and final size are right, also after resuming.
- **Downloads in the Library.** Running, interrupted and finished games are told apart.
- **Network.** Downloads use the device's DNS, including Private DNS, and the network's HTTP proxy.
- **Wrong key in a zip.** The download stops and says so instead of retrying forever.
- **Library.** No repeated title or Companion button, no flash when returning to the tab; deleting a game
  clears it from Home and the Companion.
- **Controller and keyboard.** Focus leaves the dock, and the keyboard opens only on confirm.
- Fixes sizes, mixed languages in the console, and stale update and account states.

Full notes: [English](release/notes/1.7.0.en.md) · [Português](release/notes/1.7.0.pt-BR.md).

## 1.6.3

- **Downloads recover after a cancel.** Cancelling and retrying now stops the old run and starts the
  new one; a brief connection drop after sign-in is retried up to three times.
- **Storage and state checks.** Free space is checked before starting, a damaged state file repairs
  itself, and a folder without write permission asks to check storage.
- **Clearer failures.** When a download still stops, the reason is shown instead of only code -6.
- **Connection fixes.** Downloads and connections also use the phone's DNS servers, and Settings →
  Account now shows when Hubcap refused the key instead of saying Online.

Full notes: [English](release/notes/1.6.3.en.md) · [Português](release/notes/1.6.3.pt-BR.md).

## 1.6.2

- **Apply fix for older games.** The Library menu and game page offer Apply fix and Remove fix for
  games missing compatibility. A short warning says the fix replaces the game's Steam DLL and keeps
  the originals; new downloads still apply it automatically.
- **Community reports for PC games.** Console emulators no longer appear in the runner list or
  affect the verdict.
- **A shorter Settings.** Battery, permissions and first-run setup rows disappear once handled,
  System goes away when nothing is pending, and the Community data switch moved to Settings → About.
- **Search on Thor.** The keyboard no longer covers the Search animation; tapping Search again while
  a game is open focuses the field and opens the keyboard, and dragging results closes it.
- **Game cards become pages.** Opening a game from Search or the Library turns the card into the page
  and back, with no empty dark panel; the Library's featured card and "View details" use the same
  animation, and reopened games no longer rebuild their gallery and trailer mid-move.
- **Dock, covers, sounds, About.** The dock indicator stays put while dragging; covers use the wide
  header shape; ACCELA sounds play at download start and end, respecting silent and Do Not Disturb.
  Settings → About has the Discord link and early-stage note; resetting settings keeps the Hubcap key
  and recent searches; links without an app offer to copy the address.
- Fixes a few smaller issues from 1.6.1.

Full notes: [English](release/notes/1.6.2.en.md) · [Português](release/notes/1.6.2.pt-BR.md).

## 1.6.1

- **Updates on screen.** A new version opens its own page with the notes and the download and install
  flow. “Later” is remembered for that version; Settings → Updates and the notification open the same
  page.
- **What's new after an update.** The first launch of a new version shows its notes, bundled in the app
  for offline reading. Settings → Updates keeps them available.
- **Compatibility is automatic.** Every download and update applies it; the manual Apply compatibility
  and Remove compatibility controls are gone. Preparation stays optional.
- **Smoother on phones and Thor.** GIFs use Android's decoder on Android 9+ and pause off-screen; hidden
  tabs and the Thor's second screen do less work, and progress and log updates are less frequent.
- **A clearer Hubcap start.** Search explains Hubcap and how to get a key when none is set; Settings →
  Account has the same help, and the first saved key is tested straight away.

Full notes: [English](release/notes/1.6.1.en.md) · [Português](release/notes/1.6.1.pt-BR.md).

## 1.6.0

First public release.

- **AYN Thor Companion.** Views on the second screen for idle, focus, downloads, processing, success and
  error, with the community verdict and reports.
- **Game sizes, builds and updates.** Game sizes, installed and latest builds, build dates, update checks
  and in-place updates.
- **EmuReady on the game page.** Reports, a runner filter, GameNative configurations and “Open with this
  config” for GameNative 1.3.0+.
- **In-app updates.** Daily check, optional notification, release notes, SHA-256 and signing-certificate
  verification, and Obtainium support.
- **Runners.** Open a game in GameNative, GameHub or DroidDeck. GameHub Lite and BannerHub can start
  a game directly; the Play Store GameHub opens with instructions. GameNative is still the only runner
  that applies a report's configuration.
- **Design.** Reworked Home, Search, game page, Library, Settings and Companion; dark theme with rose
  accents or Material You, frosted dock, haptics and swipeable tabs. English and Português (Brasil).
- New release signing key. Uninstall an earlier debug-signed pre-release once; games stay, settings and
  the Hubcap key must be entered again.

Full notes: [English](release/notes/1.6.0.en.md) · [Português](release/notes/1.6.0.pt-BR.md).
