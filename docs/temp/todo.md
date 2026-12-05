# Android Release Build #148: todo and change record

**Date:** 2026-12-04
**Branch recorded in the original canvas:** `arena/fe7ea955-repo-001`
**Base (stable):** commit `466dc0c`, built as Android Release Build #148 (run `47097573479`, passed 2026-12-03). Its `release-apk-and-aab` artifact is still downloadable.
**Revert commit:** `0f2ecd5`. Its tree is identical to `466dc0c`'s tree, except for one file (see *The exception*).
**Head before the revert:** `b79b574` (checkpoint 4).

The feature backlog below is a proposal, not a record of implemented features. The later sections preserve the original change canvas and historical verification notes. For current product and architecture documentation, see [`../main/`](../main/).

## Proposed feature backlog: Mobalytics-inspired MLBB companion

**Created:** 2026-12-05
**Status:** ideas for planning; unchecked items are not implemented commitments.
**Product constraint:** MLBB Plus is an independent, offline-first Android companion, not a desktop integration and not affiliated with Moonton. Adapt the ideas to MLBB and mobile; do not copy proprietary branding, text, or assets. Mobalytics describes a before/during/after loop, builds, matchup advice, overlays and post-game insights ([desktop feature overview](https://www.overwolf.com/app/mobalytics), [LoL app](https://mobalytics.gg/lol/glp/app-download)). Its Riot compliance claims do not establish permission for MLBB.

### Baseline and design principles

The repo already has hero, item, tier, build, matchup, patch and role-guide data; screens for reference; dataset updates through `DatasetStore`; and a role-aware Android overlay with guide steps, objective timing and manual enemy-spell tracking. `Hero` includes relationship IDs, matchup provenance and `hasLiveStats`; `Item` includes price and build-path information. These proposals extend those features rather than rebuilding them. Data availability varies by hero and relationship; missing data must stay missing, not become an invented recommendation.

- **One floating bubble for all overlay widgets:** the existing role guide and every future overlay widget share a single entry point and lifecycle; new features must not create separate floating bubbles.
- **Offline first:** all core proposed workflows should work with bundled or already-downloaded data. Manual input is the default, not a promise of game detection.
- **Transparent advice:** show source, patch, update date and scope when available. Existing matchup lists are statistical associations with a limited window and mixed methods, not guaranteed counters, matchup win rates or evidence for a whole team.
- **Player control:** no automatic game actions, client modifications, hidden-state access, account credential collection or scraping as a prerequisite. The overlay must remain dismissible and avoid blocking game controls.
- **Data ownership:** keep personal records separate from replaceable catalogue datasets, locally by default; offer delete and clear-data controls. Any later sync or recording requires explicit opt-in and a separate privacy review.
- **Safety gate:** before release, verify current Moonton rules, applicable Android and Play policies, overlay behavior on supported devices, and rights to redistribute any new data. No claim of compliance or ban safety is made here.

### Priority and dependencies

| Order | Feature | Outcome | Estimated effort* | Depends on |
|---|---|---|---|---|
| P0 | Unified overlay bubble | One entry point for existing and future widgets | M–L | Existing overlay service and widget lifecycle |
| P0 | Shared selection and data freshness | Reliable context across app and overlay | M | Existing catalogue and overlay |
| P1 | Manual draft companion | Combine picks, matchups and lane guidance | M–L | P0 |
| P1 | In-game hero cheat sheet | Bring chosen hero's useful reference into overlay | M | P0, overlay UX review |
| P2 | Custom builds and item planning | Save personal item orders and reference them | M | P0; cheat sheet for overlay display |
| P2 | Practice goals and match journal | Turn role guidance into an offline improvement loop | M–L | P0; goals and journal can ship separately |
| P3 | Personal trends and patch watchlist | Highlight player-entered trends and relevant changes | M | Journal for trends; saved heroes for watchlist |
| Research | Live integration and highlights | Explore richer automated insights only if authorized | L / unknown | External access, privacy and policy validation |

*Effort is relative, not a schedule: S = focused change, M = several app components, L = multiple components plus substantial validation.

### P0 — One floating bubble for every overlay widget

**Core concept:** one shared floating bubble is the entry point for all current and future overlay widgets. The existing role guide, objective timing and enemy spell tracker remain accessible through it; future tools, including the hero cheat sheet and build view, join the same overlay rather than adding independent bubbles.

- [ ] Extend the existing `WidgetOverlayService` and floating guide surface into a shared overlay host. Define a consistent way to register or expose widget views so future widgets can be added without creating their own bubble or service lifecycle.
- [ ] Provide a compact, accessible way to open and switch between available widgets from the bubble or expanded overlay. Keep the exact navigation and whether multiple panels can be visible as design decisions to validate on small screens; neither option should introduce another floating bubble.
- [ ] Preserve the existing bubble drag-to-dismiss interaction, portrait bubble-first behavior, landscape expansion, per-orientation position, foreground notification and explicit Stop action. Starting another widget while the host is running must reuse the same bubble, not create a duplicate.
- [ ] Keep widget state separate from its visibility: collapsing the bubble or switching views must not reset the guide clock, objective timing or enemy spell cooldowns. Define explicit reset behavior when the user stops the overlay or starts a new session; do not promise that timers survive a process death without a tested recovery design.
- [ ] Keep controls readable and touchable without blocking unrelated game controls; support permission denial/revocation, orientation changes, overlay teardown and service recreation. Hide or disable unavailable widgets with an understandable explanation.
- [ ] Test repeated launches and widget switching, state preservation, dismiss/Stop cleanup, permission loss, orientation changes and duplicate-window prevention. Smoke-test touch behavior and screen coverage on representative devices.

**Acceptance:** a player can access the existing guide and any enabled future widget through one floating bubble, switch and collapse without resetting active timer state, and dismiss the entire overlay through its existing controls. No additional widget-specific bubble appears.

### P0 — Shared match context and freshness

**Problem:** hero details, lane guides and overlay are useful separately, but a player needs a consistent selection while moving between them.

- [ ] Define a small local match context: selected hero ID, role, guide type and optionally selected build ID. Support an explicit clear/reset; keep existing Home role/type launch working when no hero is selected.
- [ ] Pass or persist context safely for `AppViewModel` and `WidgetOverlayService`; define behavior on process restart, overlay stop, orientation change and catalogue update. Avoid maintaining independent mutable copies that silently diverge.
- [ ] Resolve IDs against the current `GameData` snapshot; show an unavailable state for removed or unresolved heroes/items instead of crashing or substituting another entry. Do not overwrite personal selections during dataset updates.
- [ ] Display relevant dataset patch, date and source where available; label missing metadata as unknown. Warn on a defined, documented mismatch or age threshold, rather than asserting that old data is incorrect. The overlay should use a short status with details in the app.
- [ ] Test context persistence, reset, service restart and missing IDs; test matching, mismatched and absent metadata. Device-test overlay permission denial and rotation.

**Acceptance:** select a hero and role offline, launch the existing guide, return to the app and see the same selection; an unresolved ID or unknown source is visibly handled without blocking the existing guide.

### P1 — Draft companion (manual)

**Problem:** players currently have to navigate between hero detail and guide screens to understand a draft. Inspired by Mobalytics' pre-game scouting and matchup advice, but limited to information the player supplies.

- [ ] Add a draft screen reachable from Home or Heroes, with a selected role, own hero, up to four allied and five enemy slots, and a clear-draft action. Make slots optional, searchable and editable; reject duplicate hero selections across slots and explain the constraint. Do not infer actual lobby players or roles.
- [ ] For the selected hero, display known favorable and difficult enemy relationships and known ally synergies by matching IDs in `Hero` data. Separate direct data from derived relationships and identify the provenance and timeframe where available. No listed relationship means **no recorded insight**, not a neutral or favorable matchup.
- [ ] Offer candidate browsing filtered by role and optionally a user-maintained hero pool. Begin with explainable evidence cards rather than a single "best pick" score: e.g. "listed as favorable against X" and "listed with ally Y". Never add list ranks as if they were comparable win-rate percentages.
- [ ] Link to Hero Detail, existing role guide and build; allow sending the selected hero/role into shared match context. Handle incomplete drafts and no data gracefully.
- [ ] Unit-test ID matching, relationship direction, duplicate handling and missing records. UI-test an empty draft, partial draft and reset; validate the layout on small devices.

**Acceptance:** a player can enter a partial draft offline and see only supported, source-labelled relationships, change a pick, and launch a guide without pretending the draft was detected automatically.

### P1 — In-game hero cheat sheet

**Problem:** Mobalytics surfaces builds and reminders in-game; on a phone, every overlay element competes with touch targets and visibility.

- [ ] Add an optional compact sheet within the unified overlay host for the context hero: hero name, ordered core items, spell/emblem if available, and short skill names. Access it from the shared bubble, never a separate bubble. Link deeper explanations to the main app rather than putting long text over gameplay.
- [ ] If a manual enemy is selected, optionally show an existing relationship label with source/date; do not generate specific matchup tactics where none exist. Fall back to "No matchup data" when appropriate.
- [ ] Preserve existing guide clock, objective timer, spell tracker, bubble collapse and stop controls. Make the sheet explicitly opened and closed by the player, use bounded scrolling/size, and avoid intercepting touches outside its visible area. Keep portrait behavior consistent with the existing bubble-first design.
- [ ] Handle missing hero/build/skill data and overlay permission revocation; do not assume a user can interact with both the game and the overlay simultaneously. Include accessibility labels and readable contrast.
- [ ] Test overlay layout in both orientations, service recreation and no-data cases; manually test game visibility, drag/close, touch pass-through and performance on representative devices.

**Acceptance:** a player can open and dismiss a selected hero's sheet without losing guide/timer state; all data is available offline and missing content is labelled.

### P2 — Custom builds and item planning

- [ ] Allow creating, naming, editing, reordering, duplicating and deleting local builds per hero. Start from the bundled core build or an empty build; explicitly distinguish a personal build from bundled recommendations.
- [ ] Store stable hero/item IDs and order, not copied catalogue records. Use a versioned local schema with atomic writes and a migration strategy; decide between a small local store and a database based on the journal's needs. Preserve user data separately from dataset updates.
- [ ] Display current item names, prices and build paths via `Item`; show missing or inactive items as unresolved/legacy and let the player replace them. Do not silently delete build entries after updates.
- [ ] Show a selected build in the hero sheet. Optional manual item checklist and remaining cost may use current catalogue prices; clearly label estimates and exclude unknown prices or unmodelled discounts. Do not present it as live player gold.
- [ ] Test ordering, edits, deletion, persistence, schema migration and removed items. Test price calculations with unknown values and catalogue updates.

**Acceptance:** create a build offline, restart, see the same order and open it in the cheat sheet; a removed item remains identifiable and editable. No game-client import is assumed.

### P2 — Practice goals and post-match journal

**Practice goals**

- [ ] Offer a small, curated set of role-based goals derived from existing guide concepts, such as preparing before an objective or reviewing positioning. Show the action and why it matters; allow one or more active goals without cluttering the overlay.
- [ ] Let the player manually mark progress/completion, skip or reset. Clearly label all progress as self-reported; do not infer that an action occurred from a timer.
- [ ] Connect goals to the selected role/guide and optionally surface a short reminder at a relevant guide step; make reminders opt-in and dismissible. Validate timing against the current guide patch.
- [ ] Test role changes, reset, persistence, missing guide steps and reminder boundaries.

**Journal**

- [ ] Add an optional local match entry with date, selected hero/role, result (win/loss/other or unknown), optional goals and free-text reflection. Allow editing, deleting one entry and clearing all entries; require neither an account nor connectivity.
- [ ] Record whether each value is manually entered. Validate optional numeric fields if later added; avoid requiring sensitive player identifiers. Do not report journal entries as verified match history.
- [ ] Store entries separately from catalogue updates with a schema version and migration tests; define retention, backup behavior and a user-visible deletion path before release.
- [ ] Offer a post-match review prompt only after an explicit user action, not an assumed game-end detection. Test save/edit/delete, restart, empty fields and local data clearing.

**Acceptance:** a player can set a goal, manually record a result and reflection, revisit or delete it offline. No automatic game tracking is implied.

### P3 — Trends and patch watchlist

- [ ] Summarize journal entries by chosen date range, hero and role: match count and win/loss counts; show a win rate only with its denominator, exclude unknown results and label it self-reported. Make small samples conspicuous and avoid causal claims or comparisons to other players.
- [ ] Summarize goal completion only where the player recorded it. Do not claim to measure skill, generate a Mobalytics-style GPI score, or rank players without a validated model and appropriate data.
- [ ] Allow favoriting heroes locally and show relevant hero/item changes from the existing Patch data, with patch/date and links to details. A missing patch entry means "no listed change," not proof of no change.
- [ ] Test aggregation with zero entries, unknown results, date boundaries and small samples; test watchlist behavior for removed heroes and partial patch data.

**Acceptance:** a user can understand how each displayed number was calculated and navigate from a saved hero to applicable patch notes; no unverified performance score is presented.

### Research only — features requiring external capabilities

- [ ] **Match history and player scouting:** first establish whether an authorized MLBB data source exists, its permitted uses, coverage, access terms and costs. Only then design account linking, consent, data minimization, revocation, error handling and a manual/offline fallback. Do not request passwords or assume a public API.
- [ ] **Live game state, gold-to-item and power-spike alerts:** require an authorized real-time source and documented data fields. A manual calculator is feasible now; automatic gold, inventories, enemy cooldowns or game events are not established as available. Avoid hidden-information access or game interaction.
- [ ] **Automatic highlights:** investigate platform capture consent, actual ability to identify events, storage/battery costs, retention and explicit recording controls, alongside game rules. Android screen capture is not a substitute for verified event data; do not record by default.
- [ ] **Build import or automatic draft detection:** investigate only if an official or otherwise authorized integration supports it. Never simulate taps, modify game files or bypass protections as a shortcut.

**Go/no-go:** document the data contract, permissions, rights and policy review before implementation; without them, keep the manual/offline alternative and do not claim automation is feasible.

### Suggested delivery checkpoints

1. [ ] Agree on overlay space, privacy and data-source rules; implement and test P0 context/freshness without changing existing launch behavior.
2. [ ] Ship manual draft MVP and hero cheat sheet with missing-data and device tests; validate usability in actual gameplay without blocking controls.
3. [ ] Add local custom builds, then separately ship goals and journal; add migration and deletion tests before persisting personal data.
4. [ ] Add transparent trends and watchlist only after the underlying data is available; conduct research gates independently for automated features.
5. [ ] For each release, run relevant unit/UI tests, `python3 scripts/validate_assets.py` if datasets change, a project build, and a real-device overlay smoke test. Record what was and was not tested; update `docs/main/` once behavior ships.

---

## Status at the 2026-12-04 review

- The current build is the new stable baseline; the old `#148` versus `61416f4` device comparison is superseded. The user reports the current build no longer crashes.
- The boot-start receiver and setting are implemented in this checkout; the exact behavior-spec §10.1 checklist item cannot be identified because that spec is not present in the tracked docs.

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
