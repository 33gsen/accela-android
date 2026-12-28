# Presentation assets — sources, edits and credits

Every image of ACCELA's UI in `assets/readme/` is **real ACCELA 1.6.0 UI**, captured on a real Galaxy
S25+ or AYN Thor. No screen was drawn, mocked up or generated. The UI inside a capture was never
redrawn or restyled; it was only cropped, framed, resized, compressed or composited.

The cover (`hero-banner.png`) and the social crop (`og-banner.png`) are different: they are built from
the project's Lain artwork and the ACCELA wordmark, not from app UI. The raw captures, render layers and
production scripts are kept with the project's materials and are not part of this repository.

## README images

| File | Dimensions | Source and edits | Credits / notes |
|---|---|---|---|
| `icon.png` | 512×512 | ACCELA adaptive icon (foreground composited over the background), rounded. | Project identity. |
| `wordmark.png` | 663×131 | Trimmed ACCELA pink pixel wordmark. | Project identity. |
| `enter-the-wired.png` | 690×53 | Trimmed “Enter The Wired” mark. | Project identity. |
| `hero-banner.png` | 2400×1350 | Lain close-up drawn by light stripes (frame 10 of the brand's `lainelevB4.gif`, recoloured to ink, rose and paper), with the ACCELA wordmark below and `PC games on Android` in Instrument Sans. Built with Pillow. | Lain artwork: fauux / Serial Experiments Lain. Wordmark: ACCELA. |
| `og-banner.png` | 1280×640 | Centred 2:1 crop of `hero-banner.png`. | Same as the cover. Set as the GitHub social preview after release. |
| `phone-home.png` | 760×1646 | Real S25+ capture: Home. Rounded phone frame. | Real UI. |
| `phone-search.png` | 760×1646 | Real S25+ capture: search results for “hollow knight”. | Real UI. |
| `phone-focus.png` | 760×1646 | Real S25+ capture: Hollow Knight page. | Real UI. |
| `phone-community.png` | 760×1646 | Real S25+ capture: the Community block (EmuReady). | Real UI; EmuReady data. |
| `phone-community-sheet.png` | 760×1646 | Real S25+ capture: the all-reports sheet. | Real UI; EmuReady data. |
| `phone-gamenative-config.png` | 760×1646 | Real S25+ capture: a report with its GameNative configuration. | Real UI; EmuReady data. |
| `thor-main-home.jpg` | 1600×900 | Real AYN Thor main screen: Home. | Real UI. |
| `thor-companion-hollowknight.jpg` | 1240×1080 | Real AYN Thor Companion: Hollow Knight focus. | Real UI. |
| `thor-main-library.jpg` | 1600×900 | Real AYN Thor main screen: Library. | Real UI. |
| `thor-companion-idle.jpg` | 1240×1080 | Real AYN Thor Companion: idle. | Real UI. |
| `thor-closed-staged.jpg` | 2000×1300 | Render of the closed AYN Thor model on the project's black/rose stage. | NZVengeance (CC BY 4.0, modified). |
| `obtainium-badge.png` | 564×168 | Official Obtainium badge, trimmed. | Obtainium project. |
| `obtainium-icon.png` | 512×512 | Official Obtainium icon. | Obtainium project. |
| `lain.gif` | 838×650 | Lain GIF from fauux's Wired art, via the app's art set. | fauux / Serial Experiments Lain. Not GPL. |

No screen in this folder is invented.

## Attribution and licences

- **AYN Thor 3D model by NZVengeance** — [open](https://www.printables.com/model/1964696-ayn-thor-open-cad-model-and-stl-at-120deg-150deg-a)
  and [closed](https://www.printables.com/model/1964693-ayn-thor-closed-cad-model-stl-and-3d-scan) CAD
  models, licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). **Changes:** new
  materials, studio lighting, compositing, real ACCELA UI mapped onto the displays, and camera/staging.
  The licence covers the model, not AYN's name or logo; ACCELA is unofficial and not endorsed by AYN.
- **Lain / Wired art** — fauux (https://fauux.neocities.org/); *Serial Experiments Lain* and its art
  belong to their respective creators. This includes the Lain frame used on the cover. The artwork is
  used with credit and is not covered by ACCELA's GPL-3.0 licence.
- **EmuReady** — community compatibility reports and runner configurations, GPL-3.0-or-later; data
  visible in the real captures. Credited in the app and here.
- **Obtainium** — official badge/icon from the Obtainium project (https://github.com/ImranR98/Obtainium),
  used to present the optional updater.
- **PC game art and names** — Hollow Knight, Hollow Knight: Silksong, Fear & Hunger and other titles
  visible in the real captures belong to their respective owners and are shown for identification only.
- **Type** — Instrument Sans and Instrument Serif (SIL OFL) are used in the presentation art; JetBrains
  Mono (SIL OFL) is bundled in the app and used for technical labels. Font files are not distributed in
  `assets/readme/`.
- **ACCELA icon, wordmark and brand art** — the project's own identity.

`og-banner.png` is intended to be uploaded as the repository's social preview.

Full third-party component notices are in [`THIRD-PARTY-NOTICES.md`](THIRD-PARTY-NOTICES.md). The
project code and the READMEs are GPL-3.0; the third-party art, marks and model above remain under
their own terms.
