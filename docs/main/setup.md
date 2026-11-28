# Build & setup

How to build MLBB Plus from source: toolchain requirements, signed builds, the
one-time sherpa-onnx download, and the pre-build data validator. Product intent
and the bundled-data snapshot live in [overview.md](overview.md); the file map
is in [structure.md](structure.md).

## Requirements

| Tool | Version |
|---|---|
| JDK | 17 |
| Android SDK Platform | 37 |
| Gradle | 9.3.1 (pinned via the committed wrapper — no local install needed) |
| Android Gradle Plugin | 9.1.1 (pinned in `gradle/libs.versions.toml`) |

The first build downloads Gradle and Android dependencies from their configured
repositories, so it needs network access once.

## Build

```bash
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

Release builds are signed with the committed **test** key
(`app/keystore/mlbb-test-release.jks`, public password), so they are for testing
only. To sign with a real upload key, set `KEYSTORE_PATH`, `STORE_PASSWORD` and
`KEY_PASSWORD` (and optionally `KEY_ALIAS`). The release build also runs R8
minification and resource shrinking, and it packages native code for
`arm64-v8a` only. Debug builds keep all four ABIs.

Unit tests (JVM only, no device or emulator needed):

```bash
./gradlew :app:testDebugUnitTest
```

## sherpa-onnx AAR (Voice Guide only)

The optional Voice Guide needs the sherpa-onnx AAR, which is **not** on Google
Maven. A `downloadSherpaAar` task fetches `sherpa-onnx-1.13.8.aar` into
`app/libs/`, verifies its sha256, and runs automatically as part of
`assembleDebug` / `assembleRelease`, so the first build needs network access
once (or place the file yourself and the task does nothing).

The voice packs are **not** bundled in the APK. When the player turns Voice
Guide on, the app downloads the selected pack (about 21 to 103 MB) from the
upstream sherpa-onnx release into `Android/data/<app>/files/tts/`, checks its
sha256, and then speaks offline. Engine choice, model URLs and checksums, and
the device test checklist are in [tts_implementation.md](tts_implementation.md).

## Validate bundled data before building

```bash
python3 scripts/validate_assets.py
```

Confirms every declared hero/item portrait path resolves and cross-checks the
JSON catalogues. Engine and manifest maintenance scripts are described in
[structure.md](structure.md#2-repository-layout).

## Bundled assets

Icons come from the **Tabler Icons KMP** dependency (`dev.seyfarth:tabler-icons-kmp`,
pinned in `gradle/libs.versions.toml`) — no icon assets are bundled in the APK. See
[icons.md](icons.md) for the registry and license. The
current hero/item/patch/guide data snapshot (and its known issues) is tabled in
[overview.md](overview.md) §5; no download step is needed before building.
