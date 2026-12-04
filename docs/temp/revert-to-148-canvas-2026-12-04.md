# Revert to Android Release Build #148: the change canvas

**Date:** 2026-12-04
**Branch:** `arena/fe7ea955-repo-001`
**Base (stable):** commit `466dc0c`, built as Android Release Build #148 (run `47097573479`, passed 2026-12-03). Its `release-apk-and-aab` artifact is still downloadable.
**Revert commit:** `0f2ecd5`. Its tree is identical to `466dc0c`'s tree, except for one file (see *Exception*).
**Head before the revert:** `b79b574` (checkpoint 4).

**Current working tree: `#148`, plus the `extract.yml` exception.** Parts A and B below are *not* in the working tree. They are the change set that was reverted, listed so it can be re-applied in order.

This file lists every change between the stable base and the work before the revert. It is the reference for re-applying any part of that work. It was generated from the git diffs below, not written from memory.

## 0. How to reproduce the lists

```
git diff --shortstat 0f2ecd5 61416f4     # A: changes that came from main
git diff --shortstat 61416f4 b79b574     # B: changes made on this branch
git diff --name-status 0f2ecd5 b79b574   # A + B together
```

`466dc0c` is not in this clone's history. Its parent is not reachable from `main` either, so `main` was rewritten or the commit was dropped. The tree at `466dc0c` was fetched from the GitHub tarball endpoint, and `0f2ecd5` contains that tree.

## 1. The exception: `extract.yml`

Restored from `b79b574`, not from `#148`. The `#148` copy triggers on `push` for `*.zip` and `*.tar.gz` and pushes its result to `main`, which deletes the checkout. The user asked for that trigger to be removed. The file is `workflow_dispatch` only and refuses to run on `main`.

Everything else in the tree matches `466dc0c`. The check was: the file list is identical, and every file in `466dc0c` matches byte for byte except `extract.yml`.

## 2. Part A: changes that came from `main` (`466dc0c` → `61416f4`)

Shortstat: 125 files, +9479 / −9563.

| Area | Change |
|---|---|
| Voice Guide | Removed. The `tts/` package (9 files), `VoiceGuideSection.kt`, `ic_voice_stop.xml`, `tts-models.json` and `TtsTextNormalizerTest` / `VoiceGuideManagerTest` / `VoicePackUnpackerTest` are gone (`ff84ebe`). `FloatingGuide` and `WidgetLayout` lost the voice parameters. |
| Game-data updates | Added: `GameDataAssets`, `GameDataFiles`, `GameDataOverlay`, `GameDataSource`, `GameDataStatus`, `GameDataUpdateSettings`, `GameDataUpdateWorker`, `GameDataUpdater`, `GameDataValidator`, `GameDataVersion`, `GameDataCredits`, `GameDataUpdateSection`, and `GameDataUpdateTest`. |
| Diagnostics | Added: `AppLogger`, `MLBBPlusApplication`, `DiagnosticsActivity`, `DiagnosticsScreen`, `ic_logs_launcher_foreground`, `ic_launcher_logs`, `file_paths.xml`. The manifest gets the Diagnostics launcher entry and the FileProvider. |
| Overlay crash fix | `LaneRing.kt` returns early when the angle count differs from the label length. Crash-review finding 1. **Not in `#148`.** |
| Launch path | `MainActivity`, `WidgetBootReceiver`, `WidgetOverlayService`, `BackgroundStartSettings`, `AppViewModel`. |
| CI | `agent.yml` removed. `ci.yml`, `refresh.yml`, `update-hero-rates.yml`, `detekt.yml`, `.editorconfig` and `scripts/refresh*` added. `release.yml` and `extract.yml` modified. |
| Data | `heroes.json` modified (hero rates refresh). Scripts for the refresh pipeline added (`refresh_plan.py`, `requirements.txt`, Rone fixture, `test_refresh.py`). |
| Docs | `docs/skills/*` removed. `docs/main/*` modified. `docs/temp/*`: `canvas-12022026`, `launch-crash-review`, `review-2026-12-03` added. |
| Build | `app/build.gradle.kts`, `proguard-rules.pro`, `libs.versions.toml`, `AndroidManifest.xml`, `strings.xml`, `data_extraction_rules.xml`. |

## 3. Part B: changes on this branch (`61416f4` → `b79b574`)

Shortstat: 15 files, +787 / −83. Commits, oldest first:

| Commit | Change | Files |
|---|---|---|
| `7185689` | Rebuild canvas (survey and plan) | `docs/temp/rebuild-canvas-2026-12-04.md`, `docs/temp/readme.md` |
| `a0589aa` | `extract.yml` is manual-only and refuses `main` | `.github/workflows/extract.yml` |
| `eafa966` | Expected behaviour and UI/UX spec from source | `docs/temp/behavior-spec-2026-12-04.md` |
| `08566ef` | Index the behaviour spec | `docs/temp/readme.md` |
| `7978269` | **Checkpoint 1: launch path.** `LaunchPolicy.kt` (new, pure rules); `LaunchPolicyTest`; `MainActivity` uses the policy and catches a refused background start; `WidgetOverlayService` refuses to run without "Display over other apps"; `WidgetBootReceiver` uses the policy; `MLBBPlusApplication` survives an `AppLogger` failure | 6 files |
| `ee192d0` | **Checkpoint 2: atomic game-data publish.** `GameData` keeps the catalogue as one immutable `Catalogue`. `prepare()` reads off the main thread. `publish()` writes once and posts to the main looper when called off it. `MainActivity` reads on `IO` and publishes on main. `CatalogueSnapshotTest`. The overlay service keeps its load order on purpose (spec §13 row 8). | 3 files |
| `6aaf074` | **Checkpoint 3: docs corrections.** 11 broken relative links in `docs/main` become labelled text. `structure.md` tree and CI names corrected. The "no test suite" claim is removed. | 4 files |
| `b79b574` | **Checkpoint 4: scaffolding check.** Canvas records Phase 3: 30 text files rewritten and diffed, zero differences. Phase 4 not started. | 1 file |

## 4. Verification status

| Commit | CI | Release build | Device |
|---|---|---|---|
| `466dc0c` (#148) | Release only; passed 2026-12-03 | run `47097573479`, passed | The user reports it worked |
| `61416f4` (main) | Not checked here | run `47321426892`, passed | The user's current install crashes. The build it came from is not confirmed |
| `b79b574` | run `47315548621`, passed | run `47315548730`, passed | Not tested |

No change on this branch has run on a device. CI proves the code compiles, lints and passes unit tests on the CI image. It does not prove the app starts.

## 5. Open items

- Crash cause: not identified. The user's install test (`#148` → `61416f4`) decides which side of the change set the cause is on.
- Crash-review finding 3 (items 3004 and 4004 missing): not reproduced. Checked by walking all bundled JSON.
- Spec §5 (all hero build IDs resolve): checked on the pre-revert `heroes.json` (`b79b574`). The reverted tree has the `#148` `heroes.json`, which has not been checked.
- Spec §10.1 (boot-start checklist entry): unidentified.
- The refused-start snackbar (checkpoint 1 leftover).
- The synchronous `GameData.load` in `WidgetOverlayService.onCreate` (spec §13 row 8).
- `Models.kt` is 811 lines on `b79b574`, over the repo's stated 800-line limit (`structure.md`). Checkpoint 2 caused it. In the reverted tree `Models.kt` is 654 lines, and no file is over 800.
- Phase 4 (source changes): waiting for device evidence.
