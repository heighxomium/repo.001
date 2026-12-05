# Release hardening

How MLBB Plus is protected against repackaging, and which protections are applied,
optional, deferred, or not applicable yet. This page is the source of truth: the
`LANES` registry in [`scripts/hardening_lanes.py`](../../scripts/hardening_lanes.py)
mirrors the table below, and `scripts/test_hardening_lanes.py` fails the build when
the two drift apart.

```bash
python3 scripts/hardening_lanes.py list          # table
python3 scripts/hardening_lanes.py list --json   # machine-readable
```

## Lane status

Status vocabulary:

- **Applied** — enabled by the committed build and shipped in every release.
- **Optional** — implemented but off by default; you run it when the release needs it.
- **Deferred** — deliberately not implemented yet; the reason and prerequisites are recorded here.
- **Not applicable** — impossible or pointless for this codebase in its current shape.

| Lane | Tool | Stage | Status | Reference |
|---|---|---|---|---|
| `r8` | `R8 / ProGuard` | `build` | `Applied` | `app/build.gradle.kts` (`release` block), `app/proguard-rules.pro` |
| `andresguard` | `AndResGuard` | `build (opt-in)` | `Optional` | Opt-in steps below (nothing declared in the build) |
| `obfuscapk` | `Obfuscapk` | `post-build` | `Optional` | Runbook below |
| `rootbeer` | `RootBeer` | `runtime` | `Applied` | `app/src/main/java/com/mlbb/plus/security/RootDetector.kt` |
| `rasp` | `In-app RASP checks` | `runtime` | `Applied` | `app/src/main/java/com/mlbb/plus/security/IntegritySignals.kt`, `app/src/main/cpp/sentinel.cpp` |
| `play-integrity` | `Play Integrity API` | `server` | `Deferred` | `app/src/main/java/com/mlbb/plus/security/PlayIntegrity.kt`, prerequisites below |
| `native` | `O-MVLL / dProtect` | `native build` | `Not applicable` | `app/src/main/cpp/sentinel.cpp`, too small to obfuscate; guidance below |

Alternatives to Obfuscapk that are actually maintained (LSParanoid, DexCfgObfuscator,
XopProtector) are compared in [§3](#maintained-alternatives-checked-2026-12-05), and
[combining LSParanoid with XOP](#combining-lsparanoid--xopprotector-practical-answer)
is answered below it.

If you are wondering whether any packer is needed at all, [§8 answers that directly](#8-is-this-hard-enough-without-a-packer).

The app surfaces the runtime part of this table in **Settings → Security & integrity**
(see [`structure.md`](structure.md#5-ui-navigation-and-state)), so a tester can tell a
test-signed build from a real upload-key build without a shell.

## 1. R8 / ProGuard — applied

Release builds already run R8 with the Android optimized defaults, resource
shrinking, and `android:debuggable="false"`. What the hardening work added:

- JNI keep rules for RootBeer. `RootBeerNative` resolves its native methods by the
  `Java_com_scottyab_rootbeer_RootBeerNative_*` symbol names, so both the class and
  the native methods must survive renaming; the rules are at the bottom of
  `app/proguard-rules.pro`.
- A `BuildConfig` constant, `INTERNAL_TEST_CERT_SHA256`, generated at configuration
  time from the committed **test** key. It is a public certificate fingerprint, not a
  secret; it lets the runtime card prove that a test-signed release is test-signed.
- `scripts/hardening_lanes.py verify-apk`, a release gate that fails when the R8
  mapping contains no renamed `com.mlbb.plus` classes (minification silently off),
  when a required APK entry is missing, or when `apkanalyzer` reports
  `android:debuggable=true`. CI runs it on every release build (see
  `release.yml`), and the JSON report is uploaded with the APK.

R8's own limits are documented by Google: it raises the cost of reading the code, but
it cannot protect a secret, because the decryption logic must ship with the data. No
API key, signing secret, or game-data token belongs in this app; if one ever does, it
belongs behind a server, not behind obfuscation.

### Pinning the expected signer

R8 does not stop the actual attack on this app: decompile, change, re-sign. The part
of that attack Android itself prevents is installing over the real app — the package
name plus the signing certificate must match. Everything else is the app noticing the
substitution, which needs a fingerprint to compare against:

- `BuildConfig.EXPECTED_CERT_SHA256` carries the SHA-256 of the certificate the app is
  expected to be **installed** with (a public value; it is inside every APK anyway).
  CI derives it with `keytool` from the keystore that signs the run, so the pin cannot
  drift from the signing key.
- A release whose installed certificate differs from the pin resolves to
  `SignerKind.SIGNING_KEY_MISMATCH` and the Settings card reads **Modified copy** —
  before any root or debugger finding is considered — and the app refuses to launch
  (the gate in §5).
- A build with no pin (`"UNPINNED"`) makes no claim: an unpinned build cannot tell a
  re-signed copy from itself, which is why `verify-apk --require-signer-pin` fails a
  signed release that forgot to set it (CI passes the flag whenever the signing
  secrets are present).

> **The pinned value is the installed certificate, not your upload key.** They are the
> same only while you sign releases yourself. Once **Play App Signing** is on, Google
> re-signs the bundle with an app-signing certificate: pin your upload key and every
> legitimate Play install would read **Modified copy**. Take the fingerprint from
> *Play Console → Setup → App integrity → App signing certificate*, and set it as the
> `EXPECTED_CERT_SHA256` secret instead of letting CI derive it from the upload key.

On a pinned build the pin is also the gate in §5: a copy whose certificate does not
match **crashes at launch** instead of running. The check ships inside the copy, so an
attacker who patches it out is back to the diagnostic — nothing client-side can be
stronger than that, and §8 says so plainly.

## 2. AndResGuard — optional build step

AndResGuard renames `res/` entries (`res/layout/a.xml`, `res/drawable/b.webp`, ...) and
rewrites `resources.arsc`, so resource names no longer describe the UI. It is genuinely
optional: MLBB Plus ships about **12 resource files** (launcher, theme, a dozen
strings) and all of its real content lives in `assets/` as JSON and WebP, which
AndResGuard does not rename. The benefit here is small, the risk is a broken launcher
or theme reference, so it is not enabled by default.

Nothing AndResGuard-related is declared in the build today — not even a catalog
version — so the default build never resolves the plugin or downloads its native
tools. The documented candidate is `io.github.dawnuu:andresguard-plugin:1.2.0`
(the maintained, APK+AAB, configuration-cache-compatible fork; its README last
documented AGP 8.13). AGP 9 changed internals, so treat that as *verify before
adopting*, not as a proven combination. Add the catalog entries only when enabling:

```toml
# gradle/libs.versions.toml
[versions]
andresguard = "1.2.0"
[libraries]
# (none; the plugin is resolved by id)
[plugins]
andresguard = { id = "io.github.dawnuu.andresguard", version.ref = "andresguard" }
```

Before enabling it, read these constraints:

- It intercepts only **release** variants and requires a complete signing config
  (the committed test key counts).
- It repackages the APK/AAB, so `verify-apk` must run **after** it, on
  `app/build/outputs/andresguard/apk/release/*.apk`, not on `app/build/outputs/apk/release/`.
- `resources-mapping.txt` must be archived for every build: without it a crash report's
  resource names are unreadable.
- `android.enableResourceOptimizations=false` is **not** needed by the 1.2.x plugin
  (older 1.2.x forks required it); do not add it unless the pinned version's README
  says so.

To enable it, in `app/build.gradle.kts`:

```kotlin
plugins {
  alias(libs.plugins.android.application)
  // ...
  alias(libs.plugins.andresguard)
}

andResGuard {
  format = "apk"           // "aab" or "all" when the bundle needs it too
  enableObfuscate = true
  mergeDuplicatedRes = true
  // Launcher resources are referenced from the runtime by name.
  whiteList = setOf(
    "*.R.mipmap.ic_launcher*",
    "*.R.drawable.ic_launcher*",
    "*.R.style.Theme.MLBBPlus*"
  )
}
```

and add the matching catalog entries to the root `build.gradle.kts`
(`alias(libs.plugins.andresguard) apply false`). Then:

```bash
./gradlew :app:assembleRelease
python3 scripts/hardening_lanes.py verify-apk \
  app/build/outputs/andresguard/apk/release/*.apk \
  --mapping app/build/outputs/mapping/release/mapping.txt \
  --report build/hardening/report.json
```

Verify on a device: launcher icon and label, theme colors, the foreground-service
notification, and both light/dark themes. The app has no `getIdentifier()` calls, no
ConstraintLayout, and no XML layouts, which removes the usual AndResGuard breakage
sites — but the launcher icon still goes through the system package manager.

## 3. Obfuscapk — optional post-build step

Obfuscapk is a black-box obfuscator: it disassembles the built APK with apktool, adds
transforms (debug-info removal, string encryption, control-flow flattening, class and
method renames), and reassembles it. Because it operates on the final artifact it must
run **after** R8 and **before** any signing you intend to distribute — and it replaces
the signature unless you point it at the upload keystore.

Which fork: the original `ClaudiuGeorgiu/Obfuscapk` is archived (July 2024). The
maintained fork is **`Mobile-IoT-Security-Lab/Obfuscapk`** (active, supports APK and
AAB, ships a Dockerfile with apktool 3.x and smali 3.x). This repo's requirements:
Python ≥ 3.10, `pycryptodome`, `tqdm`, `vt-py`; external tools `apktool`,
`apksigner`, `zipalign` (plus `aapt2` and `jarsigner` for AABs).

Runbook:

```bash
# 1. Build the release APK that will be published.
./gradlew :app:assembleRelease

# 2. Obfuscate a copy; keep the original for the mapping and the diff.
git clone --depth 1 https://github.com/Mobile-IoT-Security-Lab/Obfuscapk.git /tmp/Obfuscapk
python3 -m venv /tmp/Obfuscapk/venv && source /tmp/Obfuscapk/venv/bin/activate
pip install -r /tmp/Obfuscapk/src/requirements.txt
cd /tmp/Obfuscapk/src

# 3. Transform + repackage. Rebuild/NewAlignment/NewSignature must stay last.
python3 -m obfuscapk.cli \
  -o DebugRemoval -o ConstStringEncryption -o Rebuild -o NewAlignment -o NewSignature \
  -d /tmp/mlbb-plus-obfuscated.apk \
  /path/to/mlbb-plus-release.apk  # copy from app/build/outputs/apk/release/

# 4. Sign with the real upload key, not Obfuscapk's bundled test keystore.
apksigner sign --ks "$KEYSTORE_PATH" --ks-key-alias upload \
  --out mlbb-plus-signed.apk /tmp/mlbb-plus-obfuscated.apk

# 5. Gate the result like any other release artifact.
python3 scripts/hardening_lanes.py verify-apk mlbb-plus-signed.apk \
  --mapping app/build/outputs/mapping/release/mapping.txt
```

Rules for this repo when using it:

- **Never hand out the obfuscated copy as the crash-reporting build.** Method and
  class renames invalidate stack traces unless the Obfuscapk working directory is
  archived alongside the APK.
- `-i/--ignore-libs` keeps third-party libraries (AndroidX, Compose, Coil, RootBeer)
  untouched; without it, `Reflection`/`AdvancedReflection` transforms can break Compose
  and Kotlin serialization. Start with `DebugRemoval` + `ConstStringEncryption` only,
  and add transforms one at a time with a device test between each.
- Obfuscapk changes the APK signature even when it does not touch `resources.arsc`;
  signing must come last. Play App Signing is unaffected because it re-signs uploads.
- The app's runtime integrity card will correctly report a tampered/re-signed copy as
  `Signature unreadable` or a custom signer — that is the intended behaviour, not a bug.

### Maintained alternatives (checked 2026-12-05)

Obfuscapk's model — decompile to smali, transform, reassemble — is the reason it is
fragile: a single unsupported opcode or an anti-repackaging check breaks the whole
build. The alternatives that are actually maintained split into three different
approaches, and none of them is a drop-in replacement:

| Tool | Approach | Maintenance | AGP story | Fit for this repo |
|---|---|---|---|---|
| `Mobile-IoT-Security-Lab/Obfuscapk` | post-build smali rewrite | active fork, Docker image | none (black-box APK) | Optional, as above |
| **LSParanoid** (`LSPosed/LSParanoid`) | Gradle plugin, string obfuscation before D8/R8 | active, 9 contributors, Maven Central (last commit 2025-06) | AGP 8.x plugin; built against AGP 8.8 | **Best fit** — the only lane with a real, current flow here |
| **DexCfgObfuscator** (`w296488320/DexCfgObfuscator`) | Gradle plugin, string encryption pre-D8 + DEX control-flow flattening post-D8 | active, 0.1.2 (Sep 2026), **1 contributor** | **AGP 9.3.1 / Gradle 9.6.1** — the closest match to this build | Capable but young; single-maintainer bus factor |
| **XopProtector** (`xopJack/XopProtector`) | APK-level shell: DEX encryption, method VMP, `.so` protection, anti-Frida/RASP | very active (0.8.7, Dec 2026), 2 contributors, Apache-2.0 | black-box packer CLI; README is Chinese-first | Overkill and hard to audit; a whole hardening stack |
| **BlackObfuscator** (`CodingGay/BlackObfuscator`) | DEX control-flow flattening | last release 2.2, Oct 2023; repo touched 2025 | old AS plugin | Not recommended — stale |
| **dProtect** (`open-obfuscator/dProtect`) | ProGuard fork with extra passes | last commit 2023-06, GPL-2.0 | replaces R8 | Not recommended — stale |

Two notes for this project specifically:

- **`LSPosed/LSParanoid` is the one worth trying.** It is a Gradle plugin (no
  smali/repackage step, so it cannot break the APK the way Obfuscapk can), it is on
  Maven Central under `org.lsposed.lsparanoid`, it supports configuration cache, and
  its `classFilter` can be narrowed to specific packages instead of the whole app. It
  is *not* a replacement for R8: R8 still does the shrinking and renaming, LSParanoid
  only adds a string-decode indirection on top.
  Be honest about the value here: this app's strings are UI labels and JSON keys that
  a player already sees, so string obfuscation buys little beyond what R8 already
  does. Its real justification would be a future feature with a non-public constant.
  Downside: the plugin targets AGP 8.x, so it needs a throwaway branch test against
  AGP 9.1.1 before adoption, exactly like AndResGuard.
- **`DexCfgObfuscator` is the only one that names AGP 9.3.1**, and it explicitly
  documents AGP `InstrumentationScope.ALL` + `retrace<Variant>DexCfgStackTrace`, which
  is the right shape for this build. But it is a **single-contributor project at
  0.1.2**, it resolves the plugin from the author's GitHub Pages rather than Maven
  Central, its string protection is documented as *not* compatible with the Gradle
  configuration cache (this repo has `org.gradle.configuration-cache=true`), and its
  control-flow pass changes stack traces. If strings ever need protection, test
  LSParanoid first.

Nothing in this section is adopted. The lane table at the top of this page stays
accurate: `obfuscapk` is `Optional`, and no alternative is wired into the build.
These tools also have different threat models — a repackager disassembles and
reassembles, which is exactly what Obfuscapk/XopProtector/Frida-era tooling already
handles, so none of them stops a determined repack. They raise cost, nothing more.
When one is adopted, add it to `LANES` in `scripts/hardening_lanes.py` and to the
table — the test suite fails until the docs and the registry agree.

### Combining LSParanoid + XopProtector (practical answer)

They do not fight each other mechanically. LSParanoid rewrites classes and registers
`synthetic` helper members **before** R8; XOP repackages the APK **after** R8 and signs
it. The rules are:

1. LSParanoid first (build-time plugin), XOP last (post-build packer), and XOP owns the
   signing step because it has to sign the repackaged APK.
2. `verify-apk` must run on XOP's **final signed output**, not on the Gradle output —
   XOP replaces `classes.dex` with its shell, so the Gradle APK and the shipped APK are
   different packages.
3. Prove the base case before stacking anything: run XOP alone on an R8 build and check
   it boots. If it fails, adding LSParanoid only makes the failure harder to attribute.

The blockers are practical, not theoretical:

| Concern | Detail |
|---|---|
| **XOP has no `.aab` path** (verified in source, Dec 2026) | Its output cannot be uploaded to Play as an app bundle. You would bundle separately and lose XOP on Play installs. |
| **Default RASP action is `Block` (kill)** | `rasp_action` defaults to `2` (`runtime_state.h`); Xposed/Magisk/Frida hits crash the process. This app deliberately *reports* rooted devices instead of killing them (see §4/§5). Using XOP means either `--rasp-action 0` (alert only) or accepting that rooted players get a crash. |
| **XOP's DEX stage is the outer layer** | Its shell becomes `classes.dex`; your app classes are repacked into `classes2.dex…` and decrypted at runtime. LSParanoid's string indirection is inside that blob, so its `retrace` path has to work through XOP's shell. |
| **Stack traces now need both mappings** | R8 `mapping.txt` **and** the packer's artifact for LSParanoid/XOP. Losing either makes crash reports unreadable. |
| **Two unverified AGP interactions** | LSParanoid is an AGP 8.x plugin (this build is 9.1.1); XOP's shell is built against NDK r27 with 16 KB-aligned `.so`s. Neither is tested on this exact combination, and both are single-step risks you cannot isolate from each other if you adopt them together. |
| **XOP is Windows-first and source-built** | Releases ship a Windows installer; the packer is a JVM jar but wants a shell built with the Android NDK. CI would need a build step, not just a download. |

**Recommendation:** not both, and probably neither yet. XOP's own docs say "hardening
raises the cost, it does not make an app uncrackable", and for an offline fan guide the
counterfactual is weak: there is no entitlement or secret to steal, and Play Integrity
(§6) is the only check an attacker cannot patch out — and it is deferred because there
is no Play listing and no server. If this changes, XOP **alone** is the sensible stack
(it covers DEX encryption, VMP and RASP in one layer); LSParanoid adds string decoding
underneath a shell that already encrypts the DEX, which is mostly redundant work.

If you do want both anyway, the integration order is:

```bash
# 1. Normal hardened Gradle build (R8 on, LSParanoid applied to a narrow package).
./gradlew :app:assembleRelease

# 2. Confirm LSParanoid survived R8 (its own step, before XOP hides the DEXes).
python3 scripts/hardening_lanes.py verify-apk \
  app/build/outputs/apk/release/app-release.apk \
  --mapping app/build/outputs/mapping/release/mapping.txt

# 3. XOP pass on the Gradle APK: alert-only RASP, no asset encryption,
#    no -so protection override (there are no app .so files to protect).
java -jar protector-packer.jar app-release.apk -o app-xop.apk \
  --shell-dir <shell-files> --rasp-action 0 --encrypt-assets=false

# 4. Gate the shipped artifact. This is the only APK that matters.
python3 scripts/hardening_lanes.py verify-apk app-xop.apk \
  --mapping app/build/outputs/mapping/release/mapping.txt
```

Then test on a device: cold start, the overlay service, the Settings data screens, and
`Settings → Security & integrity` (the signing certificate your RASP card reads is now
XOP's key, so sign with the upload key in step 3 or the card will say *Test-signed*).

## 4. RootBeer — applied

`com.scottyab:rootbeer-lib:0.1.2` (Apache-2.0, 16 KB-page-safe as of 0.1.2) runs ten
root indicators: root management apps (SuperSU, Magisk, ...), dangerous apps (Xposed,
Lucky Patcher, ...), root cloaking apps, su on disk, the Magisk binary, `which su`,
test-keys firmware, dangerous build props, read-write `/system`, and the native su
check. `RootDetector` asks each check separately so Settings can say *which* indicator
fired instead of a bare boolean. Logging is off so the release build does not narrate
its own checks to logcat.

Treat the result as an indication. RootBeer's own README says the same: root beats any
userspace check, and cloaking tools defeat several. Nothing in MLBB Plus is blocked by
a root verdict — a fan guide has no licence or secret to defend, and blocking rooted
players (who mostly root for unrelated reasons) would break the offline promise.

## 5. In-app RASP (anti-tamper / anti-debug) — applied

`IntegritySignals` + `IntegrityPolicy` + `IntegrityChecks` cover what can be checked
without a server or a native library:

| Signal | How | Where |
|---|---|---|
| Signing certificate | `PackageManager.getPackageInfo(..., GET_SIGNING_CERTIFICATES)` → SHA-256 | `IntegritySignals.signerCertificateSha256` |
| Debug build | `ApplicationInfo.FLAG_DEBUGGABLE` | `IntegritySignals.isDebuggable` |
| Java debugger | `Debug.isDebuggerConnected()` | `IntegritySignals.javaDebuggerAttached` |
| Native tracer | `TracerPid` in `/proc/self/status` | `IntegritySignals.tracerAttached` |
| Package identity | `context.packageName` vs the application id this code was built with | `IntegritySignals.packageNameMatches` |
| Tampered/foreign signer | committed test-key fingerprint + optional pinned signer (§1) | `IntegrityPolicy` / `SignerKind` |

Verdicts, in order of precedence: `Repackaged copy` → `Modified copy` → `Debug build`
→ `Test-signed build` → `Signature unreadable` → `Device unverified` → `Verified`.
The two build findings come first — an honest build, debug or not, always runs under
the application id it was compiled with and the key it was signed with — so neither can
be excused as "debug build" or "device only". Only `Verified` claims a clean install,
and only for a release signed with the pinned (or unpinned non-test) key on a device
with no root/debugger indicators.

The verdict is cached as an enum name in its own `SharedPreferences` file and shown in
Settings; it is never transmitted, and evidence strings (paths, package names) stay in
memory. All card probes run on `Dispatchers.IO` after the first frame, because RootBeer
does file and package-manager I/O.

**The launch gate (`IntegrityGuard`).** Two findings stop the app from running at all:
a renamed package, and — on a pinned build (§1) — a re-signed copy. `MainActivity` and
`WidgetOverlayService` call `IntegrityGuard.assertUntampered()` before their first frame
and crash with the reason when it returns one; the rebranded copy never shows a UI. The
same call is repeated at several further points (`Application.onCreate`, every service
start, the widget launch path, preference loading) on purpose: patching one call site
does not disable the gate, and *finding* every copy is the expensive part of modding.
The gate runs only the signer and package probes (one PackageManager call, no file
I/O), it fails open when a probe errors — a false "modified copy" on an honest device
would lock the owner out of their own app — and device findings (root, debugger,
debuggable) never reach it: those punish the wrong users.

### The native sentinel (`libsentinel.so`)

The Kotlin gate is one layer; `app/src/main/cpp/sentinel.cpp` is the layer under it,
built as `libsentinel.so` (NDK 27 / CMake 3.22.1, pinned in `app/build.gradle.kts` and
in CI). It mirrors apps that survive modding scenes — the enforcement runs where a
smali editor cannot reach:

- **It runs at library load.** `System.loadLibrary("sentinel")` executes `JNI_OnLoad`
  before any Kotlin code continues, and `abort()`s on a confident mismatch — no `if`
  in Java to flip.
- **It verifies the signer itself.** The APK Signing Block (v2/v3) of the running
  `base.apk` is parsed in C — EOCD, signing block, first certificate — and hashed
  against the pinned fingerprint. No `PackageManager`, nothing to hook from Java.
- **It checks the process name.** `/proc/self/cmdline` must be the application id the
  build was compiled for (or a `:process` of it), so a renamed package dies even in a
  build without a pin.
- **The pin is obfuscated with a per-release salt.** The expected fingerprint is XOR-
  masked in the binary with a keystream seeded from `versionName`/`versionCode`, so the
  bytes a patcher would overwrite differ on every release — a binary patch for vN does
  not apply to vN+1. (This is the cheap "rot" that keeps the mod market stale.)
- **Deleting the library is not a bypass.** `Sentinel.arm()` refuses to run a build
  that cannot load its own sentinel, and the release gate (§1) requires the `.so` entry
  in the shipped APK.
- **Same failure policy as the Kotlin side:** fail open on anything ambiguous (no
  signing block, unreadable file, parse error, unpinned build), fail closed only when a
  check ran cleanly and disagreed. The committed test certificate is the report-only
  tier here too (`SignerKind.resolve` never refuses it, so the sentinel does not
  either) — a test-signed build of a pinned release runs and reads **Test-signed
  build** in Settings, exactly as the card says. No logging — a release build does not
  narrate its own checks to logcat.

Debug builds do not arm the sentinel: a developer must be able to run their own debug
build on any emulator, and a repackaged debug build is already indistinguishable from a
development install. Release builds arm it unconditionally.

The C++ compiles for the host (`-DSENTINEL_HOST_TEST`), and the parser is tested
against synthetic APKs with a real signing-block layout: correct cert hash (cross-
checked against an independent implementation), renamed package refused, tampered cert
refused, missing signature block tolerated, wrong compiled-in pin refused.

Limits, stated plainly: the sentinel is still code inside the APK. An attacker who
patches `classes.dex` only now faces a second decision inside `libsentinel.so`, and the
binary is where patching gets expensive — but "expensive" is not "impossible": the
public patch bundles against apps with this exact design flip one or two instructions
per version, which is precisely the economics worth engineering for. What the two
layers buy is that the path you actually asked about (decompile, change name and icon,
recompile, re-sign, distribute) never touches code at all and dies at launch, and the
next level up (someone who does dig into the DEX) must also do ARM work, per release.
The line beyond that is Play Integrity (§6) — the only check that cannot be patched
out, because the decision is made off-device. It stays deferred until there is a
server to make it.

## 6. Play Integrity API — deferred

Not implemented, on purpose. MLBB Plus is not on Play and has no backend. The API's
standard request flow requires:

1. The application ID enrolled in Play Console for Play Integrity and at least one
   upload to a track (internal testing is enough) so Google can issue tokens.
2. A backend endpoint that calls `decodeIntegrityToken` with a service account and
   returns the verdict to the app (or decides server-side).

A client-only "check" would have to accept a verdict the app just received from
Google and trust its own reading of it — which a patched DEX can fake trivially. That
is worse than no check, because it looks like one. So the lane stays `Deferred`, and
`PlayIntegrity.kt` ships as documentation of the prerequisites with no Play Integrity
dependency in the build.

When the app is on Play:

1. Add `implementation("com.google.android.play:integrity:1.4.0")` (check for the
   current version) and a Cloud project with the Play Integrity API enabled.
2. Request a classic verdict with a server-generated nonce; verify the nonce
   server-side, never client-side.
3. Map the verdict to a three-state display (`genuine`, `unverified device`,
   `not distributed by Play`) rather than a boolean, for the same reason RootBeer's
   answers are not trusted as ground truth.
4. Only then change this lane's status in `LANES` and in the table above; the test
   suite fails until the doc, the registry and `PlayIntegrity.STATUS` agree.

## 7. O-MVLL / dProtect — not applicable yet

Both tools harden **native code**:

- **O-MVLL** is an LLVM pass plugin for the Android NDK toolchain (AArch64/AArch32)
  that obfuscates strings, constants, arithmetic, and control flow in C/C++ built as
  `.so` files. It runs as `-fpass-plugin=…/omvll_ndk_rXX.so` in the CMake external
  native build.
- **dProtect** is a ProGuard fork whose passes (string encryption, constants, control
  flow, mixed boolean-arithmetic) target **Java/Kotlin** rules. For this app, R8
  already covers shrinking and renaming; adding dProtect means replacing R8 for the
  release build, which is a much larger change than the extra obfuscation is worth
  here.

MLBB Plus has exactly **one native source of its own**: `app/src/main/cpp/sentinel.cpp`
(the integrity sentinel, §5), plus RootBeer's prebuilt `libtoolChecker.so` (JNI symbols
fixed by its Java class names — see the R8 keep rules). Running O-MVLL over a
third-party prebuilt `.so` is not supported; it is a compiler plugin, not a
post-processor.

The sentinel is deliberately **not** a candidate for O-MVLL yet: it is a ~300-line
parser whose security value comes from *where it runs and what it compares*, not from
being unreadable — and an obfuscated build of it would make the per-release "rot" (§5)
harder to audit. If real proprietary logic ever moves into C/C++, obfuscate that, not
this.

If the app ever adds C/C++ (for example an on-device model or a native parser), the
setup is:

1. Pin the NDK in `app/build.gradle.kts` (`ndkVersion = "…"`) and add
   `externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt") } }`.
2. Download the O-MVLL plugin matching that **exact** NDK version from
   `nightly.obfuscator.re/latest/omvll` (the plugin is built against one NDK's LLVM).
3. Add `cppFlags += "-fpass-plugin=/path/to/omvll_ndk_rXX.so"` for release only, and
   ship an `o-config.py` that selects the passes (string encoding + control-flow
   flattening is a sane start).
4. Keep the plugin out of the repository (it is tens of MB); CI downloads it by
   version and verifies a checksum.
5. Re-run `verify-apk`: renaming rules and the 16 KB page-size alignment both apply to
   the new `.so`.

## 8. Is this hard enough without a packer?

Short answer: it stops the casual case, and it was never going to stop the
determined one. That is the honest framing, not a sales pitch.

**What a released APK gives away.** R8 renames internal classes and strips
unused code, but `strings` on `classes.dex` still finds every user-facing
literal, every preference key, every asset path, and the dataset URLs the app
downloads from. The bundled JSON under `app/src/main/assets` is *supposed* to be
read, and AndResGuard (opt-in, §2) renames resource *file names* without making
their contents private. Nothing in this build is designed to keep its data
secret, and nothing in it is worth stealing: no API key, no token, no licence
check, no purchase flow, no server.

**What actually protects the release** — in order of how much it's worth:

1. **The signing key.** `applicationId = "com.mlbb.plus"` cannot be installed
   over your copy by anything else, and your copy cannot be installed over
   somebody else's build. That is the line Android enforces, and it costs an
   attacker nothing to bypass by uninstalling first — but every bypass loses
   their data, and that is a real deterrent for a casual modder.
   The pinned signer certificate (above) extends this: a re-signed copy that
   *is* installed side-by-side reads **Modified copy** in Settings — and on a
   pinned build it **crashes at launch** instead of running (the §5 gate). The
   gate is two layers — Kotlin and the native sentinel — so a determined
   attacker patches both (binary work included); the name-and-icon rebrand
   never touches code at all and dies at the gate.
2. **The fact that everything is client-side.** An attacker who edits
   `classes.dex` keeps their edits: there is no server to disagree with them.
   §6's Play Integrity verdict is the only check they cannot patch out, because
   the decision is made off-device — and it is deferred until there is a
   server to make it. Until then, no in-app check changes this.
3. **R8 + the verify gate.** Not a wall. It is a speed bump that removes
   context: `a`, `b`, `c` classes with no names are slow to read. It also fails
   releases loudly when somebody turns minification off, which is the failure
   that actually happens in practice.

**What it does not do.** A determined person can decompile a release APK with
`jadx`, read the strings, patch a branch with `apktool`, re-sign it — and then
do the real work: patch the Kotlin gate *and* flip the check inside
`libsentinel.so` (§5), which is ARM-level reversing redone for every release
the salt changes. That is the honest ceiling of on-device protection: cost per
version, not impossibility. RootBeer and the device findings (§4, §5) are
reported in **Settings → Security & integrity** and block nothing — by design,
because killing the app on a rooted phone punishes the wrong users. A packer
(Obfuscapk, XOP) raises the time cost of that patch further; it does not change
whether it is possible, and XOP's own docs say so.

**So should you add XOP?** For this app, no. It buys a few hours of an
attacker's time, costs a second mapping to maintain, breaks `.aab` delivery, and
defaults to killing rooted devices — which contradicts the report-don't-punish
design. What it cannot do is make an offline dataset private; only not shipping
the data can do that (move it behind a server, with auth).

**Costs nothing to add now:** keep the verify gate (§1) and settings card in
every release, publish the SHA-256 of each APK next to the download so users can
check what they got, and turn on Play Integrity (§6) the day there is a backend
that can call it.

## 9. Release checklist

1. `python3 scripts/hardening_lanes.py list` — confirm no lane silently changed status.
2. `./gradlew :app:assembleRelease` (with upload-key secrets, or knowingly test-signed).
3. `python3 scripts/hardening_lanes.py verify-apk <apk> --mapping app/build/outputs/mapping/release/mapping.txt`.
4. If AndResGuard/Obfuscapk were used: archive `resources-mapping.txt` and the mapping
   file next to the APK, and re-run step 3 on the final signed artifact.
5. Install the artifact and open **Settings → Security & integrity**: a release built
   with the upload key must read `Verified` (or `Device unverified` on a rooted test
   phone); a test-signed build must read `Test-signed build`.
6. Publish the artifact's SHA-256 next to the download (`sha256sum <apk>`). Users can
   then check that the file they installed is the file you built — the only tamper
   signal that needs no server, and the one payoff §8 relies on.
7. Check that the card reads **Verified** on a clean phone and
   `python3 scripts/hardening_lanes.py verify-apk … --require-signer-pin`
   exits 0: both are the pinned-certificate path working end to end.
8. Launch the release on a real device — cold start, then start the overlay. The
   native sentinel runs at library load (§5); a build that crashes at startup on an
   honest phone is a broken build, and only this step catches it.
9. Rot: the sentinel's salt changes with every version, so patches against the old
   build do not apply to the new one (§5). On a release that needs to invalidate
   patches extra-hard, also move the redundant `assertUntampered` call sites (§5) —
   deliberate churn, a few minutes of work per release.
