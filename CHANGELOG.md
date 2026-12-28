# Changelog

ACCELA Android uses semantic version names (`MAJOR.MINOR.PATCH`) and increasing Android `versionCode`s.
User-facing release notes live under [`release/notes/`](release/notes/). Each GitHub Release embeds them
in its body and in `latest.json` (English and Português).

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
