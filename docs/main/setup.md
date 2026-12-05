# Build & setup

How to build MLBB Plus from source: toolchain requirements, signed builds, and
the pre-build data validator. Product intent and the bundled-data snapshot live
in [overview.md](overview.md); the file map is in [structure.md](structure.md).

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

The first build downloads the pinned NDK (27.2.12479018) and CMake (3.22.1) for the
native integrity sentinel (`app/src/main/cpp/`, [`hardening.md` §5](hardening.md));
Android Studio fetches both on first sync. CI pins the same versions.

Release builds are signed with the committed **test** key
(`app/keystore/mlbb-test-release.jks`, public password), so they are for testing
only. To sign with a real upload key, set `KEYSTORE_PATH`, `STORE_PASSWORD` and
`KEY_PASSWORD` (and optionally `KEY_ALIAS`). The release build also runs R8
minification and resource shrinking, and it packages native code for
`arm64-v8a` only. Debug builds keep all four ABIs.

`app/build.gradle.kts` embeds the SHA-256 of the committed test certificate in
`BuildConfig.INTERNAL_TEST_CERT_SHA256` at configuration time. The runtime
integrity card (Settings → Security & integrity) uses it to label a test-signed
release as such; a release signed with the upload key reads `Verified` on a clean
device. Nothing secret is embedded — it is a public certificate fingerprint.

To make a re-signed copy visible, also set `EXPECTED_CERT_SHA256` to the SHA-256 of
the certificate the app will be **installed** with (your upload key when you sign
yourself; the Play app-signing certificate once Play App Signing is on). A release
whose installed certificate does not match reads **Modified copy** in Settings and
crashes at launch instead of running. CI derives it from the signing keystore
automatically; see [`hardening.md` §1](hardening.md#pinning-the-expected-signer).

### Verify a release APK (hardening gate)

```bash
python3 scripts/hardening_lanes.py list        # every hardening lane and its status
python3 scripts/hardening_lanes.py verify-apk \
  app/build/outputs/apk/release/app-release.apk \
  --mapping app/build/outputs/mapping/release/mapping.txt \
  --report build/hardening/report.json
```

Fails when R8 renamed no app classes, when a required APK entry is missing, or when
`apkanalyzer` reports `android:debuggable=true`. Add `--require-signer-pin` to also
require `EXPECTED_CERT_SHA256`; CI passes it for every build made with the signing
secrets. CI runs the gate on every release build.
The full lane table, and the opt-in AndResGuard/Obfuscapk runbooks, are in
[`hardening.md`](hardening.md).

Unit tests (JVM only, no device or emulator needed):

```bash
./gradlew :app:testDebugUnitTest
```

## Validate bundled data before building

```bash
python3 scripts/validate_assets.py
```

Checks JSON syntax, catalogue totals and IDs, portrait paths, and cross-file
references. The repository also includes `scripts/build_hero_rankings.py` and
its unit tests; see the script help and `docs/temp/hero-ranking-source-audit.md`
for its current input/provenance notes.

## Bundled assets

Icons come from the **Tabler Icons KMP** dependency (`dev.seyfarth:tabler-icons-kmp`,
pinned in `gradle/libs.versions.toml`) — no icon assets are bundled in the APK. See
[icons.md](icons.md) for the registry and license. The
current hero/item/patch/guide data snapshot (and its known issues) is tabled in
[overview.md](overview.md) §5; no download step is needed before building.
