# Releasing ACCELA

Releases are produced by [`.github/workflows/release.yml`](../.github/workflows/release.yml) when a
tag `vX.Y.Z` is pushed. The tag must match `versionName` in
`accela-android/app/build.gradle.kts`, and `versionCode` must be higher than the previous release's.

Every version ships its user-facing notes. The app embeds the current version's notes for its What's
New screen; the app build and the release workflow both fail without the two files.

## Before tagging

1. Bump `versionName` and `versionCode` in `accela-android/app/build.gradle.kts`.
   The version name must be `MAJOR.MINOR.PATCH`; the workflow refuses a mismatched tag.
2. Write the user-facing notes in `release/notes/<version>.en.md` and
   `release/notes/<version>.pt-BR.md`. They are embedded in `latest.json` (max 20,000 characters each,
   the in-app limit) and combined into the GitHub Release body. The app also packages them inside the
   APK, so they must exist before building. The build fails if either file is missing, empty or over
   the limit.
3. Run the checks locally (`./gradlew :app:testDebugUnitTest`), then tag:

   ```bash
   git tag vX.Y.Z
   git push origin vX.Y.Z
   ```

The workflow validates the tag and version code, runs unit and engine tests, builds the signed
release from the tag, verifies the APK with the expected signing certificate, and publishes:

- `Accela.apk` — the stable asset name used by the README and the in-app updater. The app resolves
  `https://github.com/33gsen/accela-android/releases/latest/download/Accela.apk`.
- `SHA256SUMS` — `<sha256>  Accela.apk`.
- `latest.json` — `schemaVersion` 1 with `versionName`, `versionCode`, `tag`, `apkUrl`, `sha256`,
  `size`, `publishedAt`, `notesEn` and `notesPt`. This is the first source for Settings → Updates;
  the GitHub Releases API is the fallback.

The APK in the release is the one whose signature was verified in the workflow; nothing should be
uploaded by hand.

## Repository secrets

The workflow needs these Actions secrets:

| Secret | Meaning |
|---|---|
| `ACCELA_KEYSTORE_BASE64` | Base64 of the release PKCS12 keystore (`accela-release.jks`) |
| `ACCELA_KEYSTORE_PASSWORD` | Keystore password |
| `ACCELA_KEY_ALIAS` | Key alias (`accela-release`) |
| `ACCELA_KEY_PASSWORD` | Key password |

They are decoded only inside the tag workflow. The keystore itself and its passwords are **never**
committed; keep an offline backup — losing the key means future releases cannot install over the app
without an uninstall. The release certificate's SHA-256 is pinned in the workflow so a build signed
with another key fails before publishing.

Local test builds can still use the debug key when the `ACCELA_*` signing variables are absent. Real
releases use `-Paccela.requireReleaseSigning=true`, which makes missing signing material a hard error.

## Dry run of the release metadata

`make_release.py` only assembles the assets from an existing signed APK; it does not sign or upload:

```bash
python3 release/make_release.py \
  --repo 33gsen/accela-android --tag vX.Y.Z \
  --version-name X.Y.Z --version-code N \
  --apk accela-android/app/build/outputs/apk/release/app-release.apk \
  --out-dir dist \
  --notes-en release/notes/X.Y.Z.en.md \
  --notes-pt release/notes/X.Y.Z.pt-BR.md
```

It writes `Accela.apk`, `SHA256SUMS`, `latest.json` and `release-notes.md` under `dist/`.
