# Android Release Build #148: todo and change record

**Date:** 2026-12-04
**Branch recorded in the original canvas:** `arena/fe7ea955-repo-001`
**Base (stable):** commit `466dc0c`, built as Android Release Build #148 (run `47097573479`, passed 2026-12-03). Its `release-apk-and-aab` artifact is still downloadable.
**Revert commit:** `0f2ecd5`. Its tree is identical to `466dc0c`'s tree, except for one file (see *The exception*).
**Head before the revert:** `b79b574` (checkpoint 4).

This file consolidates the original change canvas and its open items. The change record below preserves the original scope and verification notes; the checklists track the work that remains. Anything meant to be kept current with the code belongs in [`../main/`](../main/).

## Current status and next tasks

- The current build is the new stable baseline; the old `#148` versus `61416f4` device comparison is superseded.
- Crash diagnosis is deferred: updated data sourcing is not being implemented, so there is no relevant new build to compare for that crash.
- The boot-start checklist item is deferred until its feature is implemented.

### Verification results

- [x] Audit hero build item IDs in the current stable data. The initial scan found 8 unresolved IDs per field (3004 in Khufra; 4004 in Rafaela, Estes, Angela, Mathilda, Floryn, Kalea, and Marcel). After correction, all 531 IDs in each of `coreBuild` and `coreItems` resolve, and both fields match for every hero.
- [x] Recheck crash-review finding 3 in the current bundled data. It was reproduced: 3004 and 4004 were absent from `items.json` while referenced by those hero builds. This reflects the current snapshot; the earlier scan result did not.
- [x] Replace stale hero build references in both `coreBuild` and `coreItems`: 3004 → Valkyrie's Shield (3015), and 4004 → Blessing: Favor (4112). Confirmed all replacements exist in `items.json` and all hero build IDs now resolve.
- [x] Extend `scripts/validate_assets.py` to check build-ID types/references, report malformed arrays safely, detect divergence between `coreBuild` and `coreItems`, and validate item assembly links.
- [x] Add regression tests for valid/legacy formats, unknown references, mismatched mirrors, malformed arrays, and the `--assets-dir` option; run them in CI.
- [x] Rejoin the 331 one-character fragments in the first `heroes.json.fixNotes` entry into their original string; preserve the other four notes and the original text exactly.
- [x] Partially reconcile `roam_guide.json` with current bundled data: align the candidate pool to `heroes.json`, record verified 2.2.23 mechanics, and keep the guide explicitly marked stale pending a full review.

### Deferred until the resource feature is implemented

- [ ] Revisit the five bare-key entries in `items.json.notes` when the resource feature is implemented and their intended values can be verified. Do not infer or fabricate missing values; the field is currently unused by the app.

### Major follow-up

- [ ] Complete authoritative source verification for every Roam role, step, objective claim, hero example, and spell/emblem suggestion against reliable 2.2.23 sources. A content pass corrected likely stale blessing/objective wording and added checks against bundled item data, but community macro guidance and secondary patch mirrors do not prove all tactical claims. Keep `meta.patch=2.2.16a` and `meta.latest=false` until verification is complete; the official archive does not expose a 2.2.23 patch page.

### Deferred tasks — ordered from minor to critical

Revisit these only when the related feature or source change is in scope.

#### Minor

- [ ] Identify the boot-start checklist entry referenced by behavior spec §10.1, once that feature exists.
- [ ] Decide whether to implement the refused-start snackbar left over from checkpoint 1.
- [ ] If checkpoint 2 is reapplied, split `Models.kt` to stay within the 800-line limit. It was 811 lines on `b79b574`; in the reverted tree it is 654 lines, and no file exceeds 800 lines.

#### Major

- [ ] When revisiting the overlay load path, review synchronous `GameData.load` in `WidgetOverlayService.onCreate` against behavior spec §13, row 8; preserve the documented load order unless a safe alternative is established.

#### Critical

- [ ] Revisit startup-crash diagnosis only if updated data sourcing is implemented; then capture logcat and compare the relevant builds. Crash diagnosis is currently deferred because updated data sourcing is not in scope.

## Change record

At the time of the original canvas, the current working tree was `#148`, plus the `extract.yml` exception described below. Parts A and B were not in that working tree; they are the changes that had been reverted and were recorded for possible re-application. This record was generated from git diffs, not written from memory.

### How to reproduce the change lists

```text
git diff --shortstat 0f2ecd5 61416f4     # A: changes that came from main
git diff --shortstat 61416f4 b79b574     # B: changes made on that branch
git diff --name-status 0f2ecd5 b79b574   # A + B together
```

`466dc0c` is not in this clone's history. Its parent is not reachable from `main` either, so `main` was rewritten or the commit was dropped. The tree at `466dc0c` was fetched from the GitHub tarball endpoint, and `0f2ecd5` contains that tree.

### The exception: `extract.yml`

Restored from `b79b574`, not from `#148`. The `#148` copy triggers on `push` for `*.zip` and `*.tar.gz` and pushes its result to `main`, which deletes the checkout. The user asked for that trigger to be removed. The file is `workflow_dispatch` only and refuses to run on `main`.

Everything else in the tree matches `466dc0c`. The check was: the file list is identical, and every file in `466dc0c` matches byte for byte except `extract.yml`.

### Part A: changes that came from `main` (`466dc0c` → `61416f4`)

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

### Part B: changes on that branch (`61416f4` → `b79b574`)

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

### Verification status at the time of the original canvas

| Commit | CI | Release build | Device |
|---|---|---|---|
| `466dc0c` (#148) | Release only; passed 2026-12-03 | run `47097573479`, passed | The user reports it worked |
| `61416f4` (main) | Not checked here | run `47321426892`, passed | The user's current install crashes. The build it came from is not confirmed |
| `b79b574` | run `47315548621`, passed | run `47315548730`, passed | Not tested |

No change on that branch had run on a device. CI proved the code compiled, linted and passed unit tests on the CI image. It did not prove the app started.
