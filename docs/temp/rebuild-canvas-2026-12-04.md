# Repository Rebuild — Canvas

**Status:** Proposal (2026-12-04). Nothing has been rebuilt or changed in code yet. This canvas records the survey and the options; implementation starts only after the decisions in §10 are made.
**Branch:** `arena/fe7ea955-repo-001` (base `61416f4`, the merge of PR #26).
**Scope:** The whole repository, root to leaves, with the user's report that the app "fails or crashes" and the reason is not known.

## 1. Intent

Rebuild the repository from its root down, so that the build files, resources, manifest and code are re-created from a written specification and verified, instead of being patched in place. The aim is a project whose failures can be explained.

One caveat shapes the whole plan. The survey (§3–§4) found **no defect in the repository that reproduces an every-launch crash**, and the previous crash review is largely out of date. A rebuild would not, by itself, explain a device-specific failure. So the plan puts a diagnosis step before any rebuild work.

## 2. What "from the root" means here

- The repository has **1,243 commits** and a `.git` directory of about 111 MB. History is kept. A rebuild is a series of commits on this branch, not a new repository. The repository root and `.git` are never deleted.
- The **irreplaceable inputs** are data and art that no script can regenerate (§5). They are kept byte-identical unless a decision changes them.
- The **Kotlin source** (64 files, about 15,100 lines including tests, 116 `@Test` annotations) is the largest item. Whether it is re-created or kept is decision 1 in §10.

## 3. Survey of the current tree

| Area | What is there | Evidence |
|---|---|---|
| Size | 364 tracked files. 52 main and 12 test Kotlin files. 133 hero and 99 item portraits (about 2.5 MB). | `git ls-files`, `wc` |
| Toolchain | AGP 9.1.1, Kotlin 2.4.21, Gradle wrapper 9.3.1, compile SDK 37, target SDK 36, min SDK 29, JDK 17. | `gradle/libs.versions.toml`, `app/build.gradle.kts` |
| Application id | `com.mlbb.plus`. Debug adds `.debug`. `versionCode = 1`, `versionName = 1.0.0`. | `app/build.gradle.kts` |
| Signing | Release uses the committed **test** keystore `app/keystore/mlbb-test-release.jks` (public password) unless `KEYSTORE_PATH` is set. | `app/build.gradle.kts` |
| Launch path | `MLBBPlusApplication` → `MainActivity` (data loaded on `Dispatchers.IO`) → `WidgetOverlayService` (`startForeground` runs first) → `WidgetBootReceiver` (`try/catch` around the start). Every class the manifest and `MainActivity` reference exists. | `AndroidManifest.xml`, the four files |
| Data | 133 heroes with ids 1–133, contiguous. 28 unique item ids in hero builds, all present in `items.json`. 99 items. | checked with a script |
| Python tooling | `scripts/tests/test_refresh.py` exits 0. `refresh_plan.py --check` exits 0 with 0 errors and 3 warnings. `validate_assets.py` exits 0 with 1 warning. | run in a venv outside the repo (PyYAML from the pinned requirements) |
| Docs | 6 files in `docs/main`, 4 in `docs/temp`. | `ls` |

## 4. Status of the 2026-12-04 launch-crash review

`docs/temp/launch-crash-review-2026-12-04.md` was written against base `0922d52`. Its findings do not describe this branch.

| # | Review finding | Status on this branch |
|---|---|---|
| 1 | Unguarded `angles[i]` in the lane ring | **Fixed.** `LaneRing.kt` (about L320) returns early when the angle count differs from the label length. |
| 2 | Synchronous JSON load on the main thread and before `startForeground` | **Mostly fixed.** `MainActivity` loads on `Dispatchers.IO`. The service calls `startForeground` first. `loadInto` reads each file once. The service still calls `GameData.load` synchronously after `startForeground`. |
| 3 | Item ids 4004 and 3004 referenced but missing | **Not reproduced.** No hero build refers to them. The validator checks this. |
| 4 | Boot receiver `startForegroundService` not guarded | **Fixed.** Wrapped in `try/catch (RuntimeException)`. |
| 5 | `viewModelScope` coroutines without an exception handler | **Fixed.** `AppViewModel` uses a `CoroutineExceptionHandler`, and `GameDataUpdater.update()` returns a result inside a `try/catch`. |
| 6 | Checked-safe items: `EnemySpellTracker` casts, `TtsTextNormalizer` `first()` calls | **Not applicable.** The `tts/` package was removed in commit `ff84ebe` ("Remove the Voice Guide"). |

The review also contains a stale statement that `build.gradle.kts` cites a missing review file. That citation is no longer in the build file.

**Documentation errors found during the survey (fixed in checkpoint 3):**

- `docs/main/structure.md` §9 says "Tests are not present in this repository snapshot". Twelve test files exist.
- 11 relative links in `docs/main` point at files that do not exist (`refactoring-report.md`, `ux-redesign.md`).
- `docs/main/structure.md` lists `spell-tracker-window.md`, `ux-redesign.md`, `refactoring-report.md`, `review-2026-11-27.md` and `static-checks-2026-11-28.md`. Most are absent.

## 5. Inputs that must be kept

| Input | Why it must be kept | Rebuild treatment |
|---|---|---|
| `heroes.json`, `items.json`, `patch_notes.json`, five `*_guide.json` (about 1.3 MB) | Hand-maintained content (base stats, guides, prices, relations). Only the rate fields are machine-written, and only by a reviewed pipeline. | Kept byte-identical unless a decision changes them. |
| Hero and item portraits, lane emblems (about 2.5 MB) | Not regenerable. Lane emblems come from `achedon12/mlbb` at pinned commit `4c4b50b` and are quality-enhanced in place. | Kept. Re-checked by `validate_assets.py`. |
| `app/keystore/mlbb-test-release.jks` | Signing identity. **Changing it stops existing installs from updating**, which the user may experience as "won't open". | Kept, unchanged. |
| `applicationId`, `versionCode` | Installs key on the application id. The version code must not go backwards. | Kept. |
| `gradle/wrapper/gradle-wrapper.jar` | The wrapper distribution cannot be downloaded from this sandbox (`services.gradle.org` is unreachable). | Kept. Its checksum is validated by the CI wrapper action. |
| Git history | Provenance, reverts, and the attribution history. | Never rewritten. |

## 6. Hazards for any rebuild

1. **`.github/workflows/extract.yml` wipes the tree.** It runs on a push that adds any `*.zip` or `*.tar.gz` **on any branch**. It deletes everything except `.github`, `.git` and the archives, extracts the archives, and runs `git push origin main`. That is the mechanism behind the many "Extract archives and cleanup" commits on `main`. Using it on this branch would wipe the work and push to `main`, which breaks the session's branch rule. It must be disabled or restricted before any archive-based rebuild. **This needs the user's decision (§10, question 2).**
2. **`.github/workflows/delete-branches.yml`** deletes every branch except `main`. It must not be run during the rebuild.
3. **`.github/workflows/update-hero-rates.yml`** runs weekly. It writes `heroes.json` and force-pushes `refresh/hero-rates` and `refresh/capture`. A rebuild that touches the same files will conflict with it.
4. **Signing key** (§5). Replacing it breaks upgrades for every existing install.
5. **Rone Arena terms.** The data-refresh design requires a visible credit line ("Data from Rone Arena API. Game data © Moonton.") and a non-affiliation statement. These must survive any UI or About-screen rebuild.

## 7. Hypotheses for the reported failure

The static review cannot confirm any of these. Each has a specific check in the diagnosis step (§8, phase 1).

| # | Hypothesis | Symptom it fits | Check |
|---|---|---|---|
| H1 | The app was installed from a build signed with a different key, so the update fails. | "Won't open" after an update or install. | Compare the signing certificate of the installed app with the APK. Note whether the app was reinstalled or updated. |
| H2 | The overlay service is stopped or refused on Android 12 and later, or the overlay permission is missing. | Crash when the guide starts, or on boot. | Logcat for `ForegroundServiceDidNotStartInTime`, `ForegroundServiceStartNotAllowedException`, and `SYSTEM_ALERT_WINDOW` denials. |
| H3 | A downloaded copy of the game data in `filesDir` breaks a reader that the bundled file does not. The in-app update writes these copies, and an app update keeps them. | Crash on every launch after an update, and clean on a fresh install. | Compare the crash log with the `filesDir` data files. `loadHeroes` already falls back to the bundled file when the downloaded `heroes.json` does not parse, so a failure would have to come from a path that does not parse-check (for example a guide read by the overlay parser). |
| H4 | The OEM battery manager kills the process. | Crash or close only on some phones. | Device make and Android version. |

## 8. Options

| Option | What it does | Gain | Cost and risk |
|---|---|---|---|
| **A. Greenfield** | Generates a new Android project and ports every Kotlin file by hand. | Clean structure end to end. | About 15,000 lines to port, with no local compiler. High regression risk. The user goes a long time without a working app. |
| **B. Structural rebuild in place** | Keeps the source, data, art, keystore and history. Re-creates the build scaffolding, manifest, resources, Proguard rules, CI and docs from the written spec. Each file is diffed against the original. | Matches "root to the directory files" while keeping the parts that work. Verified by CI. | Re-creating build files from memory can change behaviour. Each change must be checked against the original. |
| **C. Launch-path rebuild only** | Rewrites `MLBBPlusApplication`, `MainActivity`, `WidgetOverlayService`, `WidgetBootReceiver` and the manifest in a minimal form. | Smallest change aimed at "won't open". | The launch path is already defensive (§4). A rewrite may not touch the real cause. Does not meet the "whole repository" request. |
| **D. Diagnose first (gate)** | Collects device evidence before any rebuild. | Turns a guess into a known cause. Shows whether a rebuild is needed at all. | Needs the user to run the app and send logs. |

**Recommendation:** D, then B. Use C's fixes only for a cause that D confirms. A is not recommended.

## 9. Plan (starts after approval)

**Phase 0 — Safety.** Disable or restrict `extract.yml` (decision 2). Confirm `delete-branches.yml` is not run. Record the current signing certificate and `versionCode`.

**Phase 1 — Diagnosis.** Collect from the user's device:

- The app's own log and crash record. `MLBBPlusApplication` installs the uncaught-exception handler, and `AppLogger` writes files under `filesDir`. These are visible on the Diagnostics launcher entry.
- `adb logcat *:E` from the moment of launch, and the device model and Android version.
- Whether the app was freshly installed or updated over an earlier build.

The result selects C, B, or a targeted fix.

**Phase 2 — Baseline.** Open a pull request from this branch so `ci.yml` (ktlint, detekt, Qodana, lint, debug build, unit tests) and `release.yml` run on unchanged code. Record the result as the baseline. Earlier CI runs on this branch and a sibling branch failed. The detekt step failed in three runs (47264948983 and 47265548094 on this branch, 47258774707 on `arena/45f8ba05`). The lint/build/test step failed in two (47264948983 and 47268478983). The latest CI run on this branch (47269948254) passed every job. The failure logs cannot be read from this sandbox, because the log host is not reachable. The jobs API shows which step failed.

**Phase 3 — Re-create the scaffolding (B).** Root and build files, manifest, `res/`, Proguard rules, `.editorconfig`, `.gitignore`, `detekt.yml`, and the CI workflows. Each file is written from the spec, then diffed against the original. Any intended difference is recorded in the commit message. **Status (checkpoint 4): done, zero differences.** 30 text files were rewritten from their current content and diffed against HEAD: the Gradle root and app build files, `gradle/libs.versions.toml`, the wrapper properties, `.gitignore`, `.editorconfig`, `detekt.yml`, the manifest, `strings.xml`, the themes, dimens and XML resources, the adaptive-icon XML, and all six workflows. Every file matched byte for byte, so the scaffolding is reproducible from the tree. Not rewritten: `gradlew`, `gradlew.bat` and `gradle-wrapper.jar` (generated by Gradle), the launcher artwork, the Python scripts and the keystore. Note: the rewrite used the originals as its reference, not the docs, so this shows reproducibility, not an independent derivation.

**Phase 4 — Source.** Changes only for defects that Phase 1 confirmed. Each change comes with a test. No refactoring for its own sake. **Status: not started.** The user chose on 2026-12-04 to wait for device evidence (Phase 1) before any source change. Only confirmed defects are in scope, and none is confirmed yet. The launch path and data layer were changed in checkpoints 1 and 2 for review, not because of a confirmed defect.

**Phase 5 — Documentation.** Fix the broken links and stale statements in §4. Add this canvas to `docs/temp/readme.md`. Keep the Rone credit and the non-affiliation statement.

**Phase 6 — Verification.** See §11.

**Phase 7 — Review and merge.** The user reviews the pull request and decides on the merge. The merge is not done automatically.

## 10. Decisions needed

1. **Approach:** B (recommended) after D, or A, or C only?
2. **`extract.yml`:** remove the push trigger, or leave it as a manual `workflow_dispatch` that is restricted to a branch other than `main`? (Recommended: remove the push trigger.)
3. **Device evidence:** the device model, Android version, whether the app was freshly installed or updated, and the app's crash log or a `logcat` capture from launch.
4. **Signing:** keep the committed test key (recommended, for install continuity), or set up an upload key? An upload key means every installed copy must be uninstalled first.
5. **Kotlin source:** keep it byte-identical except for confirmed defects (recommended), or allow re-creation of the source?

## 11. Verification matrix

| Check | Where it runs | Status now |
|---|---|---|
| `scripts/tests/test_refresh.py` | Local, and `refresh.yml` | Passes (exit 0) |
| `scripts/refresh_plan.py --check` | Local, and `refresh.yml` | Passes, 0 errors, 3 warnings |
| `scripts/validate_assets.py` | Local, `refresh.yml`, `release.yml` | Passes, 1 warning |
| ktlint and detekt | `ci.yml` | Green in run 47307429433 (`ee192d0`) |
| Qodana JVM community | `ci.yml` | Green in run 47307429433 (`ee192d0`) |
| Android lint, `assembleDebug`, `testDebugUnitTest` | `ci.yml` | Green in run 47307429433 (`ee192d0`) |
| `assembleRelease` and `bundleRelease` | `release.yml` | Green in run 47307429460 (`ee192d0`); earlier run 47261375217 on `main` |
| Gradle build locally | Not possible here: no JDK, no Android SDK, and `services.gradle.org`, `dl.google.com` and `repo1.maven.org` are unreachable | Not run |
| Device launch, overlay start, boot start | The user's device | Not run |

Build verification of the Kotlin code can only happen in GitHub Actions in this environment.

## 12. Non-goals

- No product behaviour change beyond fixes confirmed in Phase 1.
- No new features, screens or data sources.
- No direct calls to Moonton's service, and no change to the Rone refresh design.
- No rewrite of hand-maintained data.
- No history rewrite, force push to `main`, or branch deletion.

## 13. Risks

| Risk | Mitigation |
|---|---|
| A rebuilt build file changes behaviour (for example R8 rules or ABI filters). | Diff every file against the original. Compare the release APK's native libraries and size before and after. |
| The signing key changes and existing installs cannot update. | §5: the key stays. |
| Hand-maintained data is lost in a rebuild. | §5: data is byte-identical. The validator and the refresh checks must pass. |
| Automation overwrites the rebuild. | §6: disable `extract.yml`; coordinate with the weekly refresh. |
| The diagnosis shows a cause outside the repository (OEM, permission, user setup). | The rebuild then goes no further than B, and the report says so. |
