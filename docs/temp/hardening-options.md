# Hardening options — research and opt-in runbooks (not part of the build)

**Status:** nothing on this page is declared in `app/build.gradle.kts`, required for a release, or verified by CI. It is the option research behind the **Optional** and **Not applicable** rows of the lane table in [`../main/hardening.md`](../main/hardening.md), kept out of the current-state document so that page describes only what ships. Re-check every version number and licence claim before using any of it. Dates in headings are when the comparison was made.

Contents: §1 AndResGuard (opt-in build step) · §2 Obfuscapk (post-build) with the maintained-alternatives comparison and the LSParanoid + XOP combination · §3 O-MVLL / dProtect (not applicable) · §4 "Is this hard enough without a packer?"

---

## 1. AndResGuard — optional build step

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

## 2. Obfuscapk — optional post-build step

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
([Play Integrity](../main/hardening.md#4-play-integrity-api--deferred)) is the only check an attacker cannot patch out — and it is deferred because there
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
#    no -so protection override (the only app .so, libsentinel.so, keeps its own checks).
java -jar protector-packer.jar app-release.apk -o app-xop.apk \
  --shell-dir <shell-files> --rasp-action 0 --encrypt-assets=false

# 4. Gate the shipped artifact. This is the only APK that matters.
python3 scripts/hardening_lanes.py verify-apk app-xop.apk \
  --mapping app/build/outputs/mapping/release/mapping.txt
```

Then test on a device: cold start, the overlay service, the Settings data screens, and
`Settings → Security & integrity` (the signing certificate your RASP card reads is now
XOP's key, so sign with the upload key in step 3 or the card will say *Test-signed*).

## 3. O-MVLL / dProtect — not applicable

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
(the integrity sentinel, [hardening.md §3](../main/hardening.md#3-in-app-rasp-rasp--applied)), plus RootBeer's prebuilt `libtoolChecker.so` (JNI symbols
fixed by its Java class names — see the R8 keep rules). Running O-MVLL over a
third-party prebuilt `.so` is not supported; it is a compiler plugin, not a
post-processor.

The sentinel is deliberately **not** a candidate for O-MVLL yet: it is a ~600-line APK
signing-block parser plus a process-name check whose security value comes from *where it runs and what it compares*, not from
being unreadable — and an obfuscated build of it would make the per-release "rot" ([hardening.md §3](../main/hardening.md#3-in-app-rasp-rasp--applied))
harder to audit. If real proprietary logic ever moves into C/C++, obfuscate that, not
this.

If the app ever adds more C/C++ (for example an on-device model or a native parser), the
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

## 4. Is this hard enough without a packer?

Short answer: it stops the casual case, and it was never going to stop the
determined one. That is the honest framing, not a sales pitch.

**What a released APK gives away.** R8 renames internal classes and strips
unused code, but `strings` on `classes.dex` still finds every user-facing
literal, every preference key, every asset path, and the dataset URLs the app
downloads from. The bundled JSON under `app/src/main/assets` is *supposed* to be
read, and AndResGuard (opt-in, §1) renames resource *file names* without making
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
   pinned build it **crashes at launch** instead of running (the launch gate in [hardening.md §3](../main/hardening.md#3-in-app-rasp-rasp--applied)). The
   gate is two layers — Kotlin and the native sentinel — so a determined
   attacker patches both (binary work included); the name-and-icon rebrand
   never touches code at all and dies at the gate.
2. **The fact that everything is client-side.** An attacker who edits
   `classes.dex` keeps their edits: there is no server to disagree with them.
   The Play Integrity verdict ([hardening.md §4](../main/hardening.md#4-play-integrity-api--deferred)) is the only check they cannot patch out, because
   the decision is made off-device — and it is deferred until there is a
   server to make it. Until then, no in-app check changes this.
3. **R8 + the verify gate.** Not a wall. It is a speed bump that removes
   context: `a`, `b`, `c` classes with no names are slow to read. It also fails
   releases loudly when somebody turns minification off, which is the failure
   that actually happens in practice.

**What it does not do.** A determined person can decompile a release APK with
`jadx`, read the strings, patch a branch with `apktool`, re-sign it — and then
do the real work: patch the Kotlin gate *and* flip the check inside
`libsentinel.so` ([hardening.md §3](../main/hardening.md#3-in-app-rasp-rasp--applied)), which is ARM-level reversing redone for every release
the salt changes. That is the honest ceiling of on-device protection: cost per
version, not impossibility. RootBeer and the device findings ([hardening.md §2](../main/hardening.md#2-rootbeer--applied), [§3](../main/hardening.md#3-in-app-rasp-rasp--applied)) are
reported in **Settings → Security & integrity** and block nothing — by design,
because killing the app on a rooted phone punishes the wrong users. A packer
(Obfuscapk, XOP) raises the time cost of that patch further; it does not change
whether it is possible, and XOP's own docs say so.

**So should you add XOP?** For this app, no. It buys a few hours of an
attacker's time, costs a second mapping to maintain, breaks `.aab` delivery, and
defaults to killing rooted devices — which contradicts the report-don't-punish
design. What it cannot do is make an offline dataset private; only not shipping
the data can do that (move it behind a server, with auth).

**Costs nothing to add now:** keep the verify gate ([pinning the signer](../main/hardening.md#1-r8--proguard--applied)) and settings card in
every release, publish the SHA-256 of each APK next to the download so users can
check what they got, and turn on Play Integrity ([hardening.md §4](../main/hardening.md#4-play-integrity-api--deferred)) the day there is a backend
that can call it.
