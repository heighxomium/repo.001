# Release hardening

What stands between a shipped MLBB Plus APK and the commonest attack on a fan app — decompile, rename, re-sign, redistribute — and what deliberately does not. The runtime half of this page is visible on the device: **Settings → HARDENING LANES**.

`scripts/security/hardening_lanes.py` keeps a machine-readable copy of the lane table (`LANES`); `scripts/tests/test_hardening_lanes.py` fails when this page and the registry drift apart, so the table below is the single place a release engineer checks.

## Lane status

| Status | Meaning |
|---|---|
| Applied | enabled by the committed build and shipped in every release |
| Optional | not declared in the build; see §5 for why it is not, and what to do if a release ever needs it |
| Deferred | deliberately not implemented; prerequisites are recorded here |
| Not applicable | pointless for this codebase in its current shape |

| Lane | Tool | Stage | Status | Reference |
|---|---|---|---|---|
| `r8` | R8 / ProGuard | build | Applied | `app/build.gradle.kts` (`release` block), `app/proguard-rules.pro` |
| `andresguard` | AndResGuard | build (opt-in) | Optional | Nothing declared in the build; rationale and guardrails in §5 |
| `obfuscapk` | Obfuscapk | post-build | Optional | Not recommended for this app — §5 |
| `rootbeer` | RootBeer | runtime | Applied | `app/src/main/java/com/mlbb/plus/security/RootDetector.kt` |
| `rasp` | In-app RASP checks | runtime | Applied | `app/src/main/java/com/mlbb/plus/security/IntegritySignals.kt`, `app/src/main/cpp/sentinel.cpp` |
| `play-integrity` | Play Integrity API | server | Deferred | `app/src/main/java/com/mlbb/plus/security/PlayIntegrity.kt`, prerequisites in §6 |
| `native` | O-MVLL / dProtect | native build | Not applicable | `app/src/main/cpp/sentinel.cpp` is too small to obfuscate — §5 |

Settings shows the three lanes a tester can read off a device — **Play Integrity API** (deferred), **Native .so obfuscation (O-MVLL / dProtect)** (not applicable) and **Resource & asset names** (optional, nothing declared in the build) — next to the live verdicts for signer, root indicators and RASP signals.

## 1. R8 / ProGuard — applied

`app/build.gradle.kts` (`release`): `isMinifyEnabled = true`, `isShrinkResources = true`, `isDebuggable = false`, `isCrunchPngs = false`, `proguard-android-optimize.txt` + `app/proguard-rules.pro`, CMake receives the sentinel defines (`SENTINEL_PIN_HEX`, `SENTINEL_TEST_KEY_HEX`, `SENTINEL_HAS_PIN`, `SENTINEL_SALT`, `SENTINEL_APP_PACKAGE`), ABI filters `arm64-v8a` + `armeabi-v7a` (one universal release APK for both 64-bit and 32-bit ARM), `signingConfig = release`. The debug variant is unminified, builds every ABI and uses the `.debug` suffix, so a debug install never collides with a release.

`app/proguard-rules.pro` keeps the reflection entry points only: `MainActivity`, `WidgetOverlayService`, `ui.widgets.**` (the overlay is created from a Service, not referenced from the manifest), the `@Serializable` navigation routes and their `Companion`/`$serializer` members (Navigation Compose `hasRoute`/`toRoute` under R8), `kotlin.Metadata`, `Signature`, and RootBeer's native `RootBeerNative`; `-dontwarn` for optional compression/ASM libraries that ship inside Coil. `org.json` needs no rules.

`verify()` (`scripts/security/hardening_lanes.py`, run as a step) proves R8 actually ran on a given artifact: it requires renaming evidence in `app/build/outputs/mapping/release/mapping.txt` for `com.mlbb.plus.*` classes, refuses an APK missing `AndroidManifest.xml`, `classes.dex`, `resources.arsc`, `lib/arm64-v8a/libsentinel.so` or `lib/armeabi-v7a/libsentinel.so` (both ARM ABIs — the release is universal), and refuses `android:debuggable="true"` (read with `apkanalyzer`; reported as skipped when the tool is absent). It never modifies the APK.

### Pinning the expected signer

- `BuildConfig.EXPECTED_CERT_SHA256` is the SHA-256 of the certificate the app expects to be **installed** with; it comes from the `EXPECTED_CERT_SHA256` environment variable at build time and defaults to `UNPINNED`. `scripts/security/pin_signer.py` resolves it before each release build, in one order: the optional `EXPECTED_CERT_SHA256` secret if set, otherwise the fingerprint of the certificate inside the upload keystore the job just materialised (`KEYSTORE_PATH` + `STORE_PASSWORD` + `KEY_ALIAS`, alias `upload`), otherwise it warns and the build stays `UNPINNED`. The derived value is exported through `$GITHUB_ENV`, so the build steps take it from there and never from the raw secret — a step-level `EXPECTED_CERT_SHA256` would overwrite it with an empty string and silently restore `UNPINNED`. A value that is not 64 hex digits fails the job instead of pinning something no install can match. The keystore secrets *sign*; only this pin arms the check.
- `BuildConfig.INTERNAL_TEST_CERT_SHA256` is derived from the committed `app/keystore/mlbb-test-release.jks`, so a build signed with that key is labelled instead of trusted.
- Installed certificate ≠ pin → `SignerKind.SIGNING_KEY_MISMATCH` → `IntegrityVerdict.RESIGNED_BUILD` ("Modified copy") and the launch gate (§5) crashes the app before the first frame. Test key → `TEST_SIGNED` ("Test-signed build"). Unpinned → `UPLOAD_KEY` (no claim; with `EXPECTED_CERT_SHA256` set, the hardening step fails such a release).
- **The pin is the installed certificate, not necessarily the upload key.** This app is distributed by sideloading from the release page, so the upload certificate *is* the installed signer and the CI-derived pin is correct as it stands. Play App Signing would break that: Google re-signs with the app-signing certificate, so the derived pin would mark every legitimate Play install *Modified copy*. There is no per-install branching to fall back on — the pin is one value compiled into native code — so a Play build needs the `EXPECTED_CERT_SHA256` secret set to Google's app-signing fingerprint (Play Console → Setup → App integrity → App signing certificate). Set the secret only for a build that will actually be distributed that way; it always wins over the derived value.

## 2. RootBeer — applied

`com.scottyab:rootbeer-lib:0.1.2` via `security/RootDetector.kt`: each of the ten indicators (root management apps, dangerous apps, cloaking apps, `su` on disk, the Magisk binary, `which su`, test-keys, dangerous props, writable `/system`, native `su` check) is asked separately so the Settings card can say *which* one fired. Logging is off. The verdict is an indication only — nothing in the app is blocked by root; a fan guide has no licence to defend and rooted players must keep the offline promise.

## 3. In-app RASP (`rasp`) — applied

`security/IntegritySignals.kt`, `IntegrityPolicy.kt`, `IntegrityChecks.kt`, `IntegrityGuard.kt`, plus `app/src/main/cpp/sentinel.cpp`.

| Signal | Probe | Finding |
|---|---|---|
| Signing certificate | `PackageManager.getPackageInfo(GET_SIGNING_CERTIFICATES)` → SHA-256 | `SIGNER` → `SignerKind` |
| Package identity | `context.packageName` vs the id this code was built for | `REPACKAGED_BUILD` |
| Debug build | `ApplicationInfo.FLAG_DEBUGGABLE` | `DEBUG_ENABLED` |
| Java debugger | `Debug.isDebuggerConnected()` | `DEBUGGER` |
| Native tracer | `TracerPid` in `/proc/self/status` | `NATIVE_TRACER` |
| Root | `RootDetector` evidence | `ROOT` |

Verdict precedence (`IntegrityPolicy`): `REPACKAGED_BUILD` → `RESIGNED_BUILD` → `DEBUG_BUILD` → `TEST_SIGNED` → `DEVICE_UNVERIFIED` → `VERIFIED`. Labels in Settings: Repackaged copy, Modified copy, Debug build, Test-signed build, Device unverified, Verified. Only `VERIFIED` claims a clean install, and only for a pinned (or unpinned non-test) release key on a device without root/debugger indicators. The verdict is cached as an enum name in its own `SharedPreferences` file and never transmitted; probes run on `Dispatchers.IO` after the first frame because RootBeer does file and package-manager I/O.

**The launch gate (`IntegrityGuard.assertUntampered`).** Two build findings stop the app: a renamed package and, on a pinned build, a re-signed copy. It is called from `MLBBPlusApplication.onCreate`, twice in `MainActivity` (before `setContent` and again on the overlay path), in `WidgetOverlayService` and in `AppViewModel` on purpose — patching one call site does not disable the gate. The gate runs only the signer and package probes (one PackageManager call), fails open when a probe errors (an honest device must never be locked out), and never sees device findings.

### The native sentinel (`libsentinel.so`)

`app/src/main/cpp/sentinel.cpp`, built by CMake 3.22.1 / NDK 27.2.12479018 into `libsentinel.so`, armed by `security/Sentinel.kt` through `System.loadLibrary("sentinel")` in `Application.onCreate` (debug builds do not arm it; Robolectric runs must stay side-effect-free):

- `JNI_OnLoad` runs before Kotlin continues and `abort()`s on a confident mismatch — no Java `if` to flip.
- It parses the APK Signing Block (v2/v3) of the running `base.apk` itself (EOCD → signing block → first certificate) and hashes it against the pin; no `PackageManager`.
- `/proc/self/cmdline` must equal the application id CMake compiled in (`-DSENTINEL_APP_PACKAGE`, `com.mlbb.plus` for release, `com.mlbb.plus.debug` for debug; a `:process` suffix is accepted), so a renamed package dies even unpinned.
- The pin is XOR-masked with a keystream seeded from `versionName`/`versionCode`, so the bytes a patcher would overwrite differ every release.
- `Sentinel.arm()` refuses to run a build that cannot load its own sentinel, and `verify()` requires the `.so` entry under **both** ARM ABIs (`lib/arm64-v8a/` and `lib/armeabi-v7a/`) — deleting the library, or shipping it for one ABI only, is not a bypass.
- Failure policy mirrors Kotlin: fail open on anything ambiguous (no signing block, unreadable file, unpinned build), fail closed only when a check ran cleanly and disagreed; the committed test certificate is report-only here too.
- The parser compiles for the host (`-DSENTINEL_HOST_TEST`) and `scripts/tests/test_sentinel_compiles.py` tests it against synthetic APKs with a real signing-block layout.

Limits: the sentinel is code inside the APK. Someone who patches `classes.dex` now also needs ARM work per release; "expensive" is not "impossible". The path the app actually defends — decompile, rename, re-sign — dies at launch. The only check that cannot be patched out is off-device (§4).

## 4. Play Integrity API — deferred

`security/PlayIntegrity.kt` ships `STATUS = "deferred"` and `IS_AVAILABLE = false` (both asserted by the tooling tests) as documentation of the prerequisites: the application id enrolled in Play Console with at least one uploaded build, and a backend that calls `decodeIntegrityToken` and returns the verdict. A client-only check would trust the device's own reading of a token a patched DEX can fake — worse than no check because it looks like one. The lane moves to *applied* only when a server exists.

## 5. Resource and native obfuscation — not in the build

AndResGuard (resource renaming), Obfuscapk and its maintained alternatives (LSParanoid, DexCfgObfuscator, XopProtector), and O-MVLL / dProtect are **not declared anywhere in the build**. Nothing in this section is required for a release.

**Should a packer be added? No.** It buys a few hours of an attacker's time, costs a second mapping to maintain, breaks `.aab` delivery, and XOP defaults to killing rooted devices — which contradicts the report-don't-punish design of §2/§3. What a packer cannot do is make an offline dataset private; only not shipping the data can do that (move it behind a server, with auth).

The honest ceiling: R8 renames internals and strips unused code, but `strings` on `classes.dex` still finds every user-facing literal, preference key, asset path and dataset URL. The bundled JSON is *supposed* to be read, and AndResGuard renames resource *file names* without making their contents private. Nothing here is designed to keep its data secret, and nothing in it is worth stealing: no API key, no token, no licence check, no purchase flow, no server.

What actually protects the release, in order of value:

1. **The signing key.** `applicationId = "com.mlbb.plus"` cannot be installed over your copy by anything else. The pinned signer (§1) extends this into a visible verdict and, on a pinned build, a launch crash instead of a running modified copy.
2. **Everything is client-side.** An attacker who edits `classes.dex` keeps their edits; there is no server to disagree. The Play Integrity verdict (§4) is the only check that cannot be patched out, because the decision is made off-device — and it is deferred until a backend exists.
3. **R8 + the verify gate.** Not a wall, but a speed bump that removes context, and it fails releases loudly when someone turns minification off.

If an optional lane is ever enabled, its opt-in steps belong here rather than in a separate temp file, and step 4 of §6 (archive the mapping, re-run the hardening step on the **final signed** artifact) becomes mandatory.

## 6. Release checklist

1. Confirm no lane silently changed status: `list_lanes()` in `scripts/security/hardening_lanes.py` prints the registry (`python3 -c "from scripts.security.hardening_lanes import list_lanes; list_lanes()"`).
2. `python3 -m scripts.security.pin_signer` (CI runs it as the "Pin the installed signer" step), then `./gradlew :app:assembleRelease` with the upload-key secrets set (or knowingly test-signed).
3. `python3 -m scripts.security.hardening_lanes` — one step, no flags: it finds the release APK, uses `app/build/outputs/mapping/release/mapping.txt` and `build/hardening/report.json` if present, and requires the signer pin whenever `EXPECTED_CERT_SHA256` is set (the `build` and `release` stages run exactly this).
4. If an optional post-build step was used: archive its mapping next to the APK and re-run step 3 on the **final signed** artifact.
5. Install and open **Settings → HARDENING LANES**: upload-key build → *Verified* (or *Device unverified* on a rooted test phone); test-signed → *Test-signed build*.
6. Publish `sha256sum <apk>` next to the download.
7. Real device: cold start, then start the overlay — the sentinel runs at library load, and only a real launch proves an honest build is not broken.
8. The sentinel salt changes with every version; on a release that must invalidate patches harder, also move the redundant `assertUntampered` call sites.

## Finished-APK verification boundary

`hardening_lanes.py --require-signer-pin` checks only the syntax/presence of the build environment's `EXPECTED_CERT_SHA256`. It does **not** inspect the APK signer, DEX pin, or native embedded pin. Its pass is not proof of those facts. The legacy source release job is removed; its replacement, the `release` stage, runs this verifier on the exact bytes it publishes and refuses a build signed with the public test key. See [the publisher/pin audit](../temp/temp.rep.1212.md#archive-release-publisher-pin-audit) before designing external publication gates.
