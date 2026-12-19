# MLBB Plus — open work (grouped into major batches)

**Last reviewed:** 2026-12-19

**Rule for this file:** unfinished work only. Completed checkboxes and superseded plans have been removed. Historical decisions and shipped behavior belong in Git history, [`history.md`](history.md), and `support/docs/main/`.

**Core values every batch enforces:** **Efficient** · **Future-Proof** · **Robust** · **Quality** · **Flexible**.

**Scan provenance:** Kotlin/Python/Gradle/Manifest/Workflow findings come from the `drafnir 0.1.0` audit (`heighxomium/repo.cdn` `820414b13ca85660ef1d99387e4eff3868c5d006`, `12` skills fetched via `drafnir get`: `data-modeling-and-json`, `dependency-and-gradle-management`, `kotlin-android-architecture`, `kotlin-codebase-optimization`, `local-storage-room-datastore`, `localization-and-strings`, `performance-and-accessibility`, `python`, `refactor-loop`, `runner-and-ci`, `security-hardening`, `state-management`). Covered `102` main Kotlin files (`26,195` lines), `36` non-test Python scripts, `app/build.gradle.kts`, `gradle/libs.versions.toml`, `AndroidManifest.xml`, `app/src/main/res/values/strings.xml` (`478` entries), and `.github/workflows/*.yml`.

**Closed and pruned sections:**
- Former Home screen UX (`P0`): closed and pruned at the owner's request on 2026-12-16 (no usability study or physical device pass claimed).
- Former account approval & signup release gate (`P1`): closed and pruned on 2026-12-16; owner policy decisions live in `support/docs/main/setup.md` §7. OAuth debug-client/device-checklist and non-team email delivery items marked done at owner direction (not executed in this sandbox).
- Former dataset confidentiality verification (`P1`, policy decided 2026-12-16: `.json` dataset files only; `.webp` assets stay bundled): merged via PR #173 (`43ab67b`), verified in `Worker (Main)` run `49986057728` (`v.2026.1217.1081.49986057728`), real-device checks marked done and pruned on 2026-12-17 at owner confirmation (not executed in this sandbox).
- Former device verification section: approved-account sign-out/revocation, patch-notes scroll restoration / timed "find Masha's EXP build" task, and end-to-end overlay setup walkthrough marked done and pruned on 2026-12-17 at owner confirmation (not executed in this sandbox).
- Batch 1 (quick hygiene & CI safety guardrails): shipped on 2026-12-17 and pruned (unused imports in `GuideControls.kt`, 4 dead `settings_advanced_*` strings, 3 extracted copy/clipboard labels + `HARDCODED_BASELINE` ratcheted `71` → `32`, `deploy_private_dataset.py` `timeout=60`, `supabase.yml` `timeout-minutes: 10` on `edge-tests`/`function-drift` + `setup-python@v7` unification + regression tests, and `HomeLaunchBar` `modifier` parameter ordering fix for `ci: .github#241`).
- Batch 2 (locale, deletion robustness, notifications & state safety): shipped on 2026-12-17 and pruned (all `57` bare `.lowercase()`/`.uppercase()` calls across `27` Kotlin files migrated to `Locale.ROOT` + Turkish-locale `LocaleSafetyTest`; `DatasetSessionManager.kt:499` silent `runCatching` replaced with `CancellationException`-safe `try/catch` + redacted `Diag.dataset.w` + `AccountUiState.DeletedLocalCleanupFailed` warning UI + unit tests; `DatasetSessionManager.signOut()` moved `SecureSessionStore.clear()` onto `Dispatchers.IO` so zero `.commit()` calls remain on the main thread; non-saveable `remember` states audited and intentionally kept ephemeral; Android 13+ one-time `POST_NOTIFICATIONS` request added in `MainActivity.launchWidget()`; `a11y_hero_usage` converted to `<plurals>`).
- Batch 3 (remaining — toolchain/SDK upgrade): shipped via PR #199 on 2026-12-17 and pruned (AGP `9.1.1` → `9.5.3`, Gradle `9.3.1` → `9.9.4`, Kotlin `2.4.21` → `2.5.0`, Compose BOM `2026.11.01` → `2026.12.00`, core-ktx `1.19.1` → `1.20.0`, coil `3.6.3` → `3.7.0`, compileSdk `37` → `37.1` for the new AAR-metadata floor, `androidx.fragment:fragment` `1.8.9` declared so lint's `InvalidFragmentVersionForActivityResult` sees a modern version, `MainActivity`'s notification permission request migrated to `registerForActivityResult`, and the CI failure annotator now surfaces Gradle's `What went wrong` block as check-run annotations).
- Batch 3 (partial — supply-chain SHA pinning, patch fallback parity, plural fix & unit tests): shipped on 2026-12-17 and pruned (`29/29` external GitHub Actions pinned to 40-char SHAs across `release.yml`, `supabase.yml`, and `.github/actions/android-setup/action.yml` + regression assertions in `test_supabase_workflow.py` and `test_release_dispatch.py`; `validate_assets.py` enforces `Models.kt` `FALLBACK_*_PATCH_VERSION` parity with `patches/latest.json`; `access_password_hint` converted to `<plurals>`; added `SecuritySignalsTest`, `WidgetBootReceiverTest`, `AppViewModelFactoryTest`, `HeroTierBadgeTest`, and `GuideControlsTest`; `BootApprovalWaitTest.kt` already existed). Both leftovers closed on 2026-12-17: the 5 heavy UI/service test gaps (`WidgetOverlayService`, `AppNavHost`, `AccessGateSections`, `MiniSpellCluster`, `MLBBPlusApplication`) via PR #198, and the separate toolchain/SDK upgrade PR via PR #199.
- Batch 4 (Patch Notes UI/UX overhaul, Phases 0–4): shipped on 2026-12-17 and pruned (`LaneIcon.kt` extracted to `ui/components/` with `normalizeLaneKey()`; additive `skillIds` schema path + `equipmentChanges` parsing; pure `PatchNotesFormatting.kt` with tokenized `classifyPatchType()`, data-driven `PatchTabDescriptor`, 3-tier `resolveAffectedSkills()` fixing Popol & Kupa `9430` vs `9440`, `buildPatchNotesUiState()`; `LazyColumn` + `rememberLazyListState()` + hoisted `listSaver` `collapsedKeys`; `48 dp` hero/item portraits with `LaneIcon` micro-badge and chained `PatchItemPortrait`; `drawBehind` left accent bar split for compound types; `AtAGlanceCard` quick-jump strip; dynamic `FilterChipRow` with empty recovery; O(1) bulk collapse/expand; affected-skill icon pills + `tnum` `old → new` diff bullets + `Impact` callout; `MetaByLaneCard` `LazyRow` tappable portraits; aligned `OverlayCoverageCard`; empty-state cards; soft `validate_assets.py` `skillsAffected` warning; `heroes_result_count` converted to `<plurals>`; `icons.md`, `screens.md` §6, and `structure.md` synced). On-device screenshot verification was later confirmed done and pruned with Batch 7 (2026-12-17).
- Batch 5 (architecture, Compose stability & oversized file splits): shipped on 2026-12-17 and pruned (Kotlin — PRs `#193`–`#195`: `stabilityConfigurationFiles` wired in `app/build.gradle.kts` with `@Immutable`/`@Stable` annotations and `0 derivedStateOf` to convert; the 6 screen files decoupled from `ui/model/access/` onto pure UI contracts in `ui/state/`; explorer/detail primitives evaluated with `ExplorerControls.kt` extracted only where behavior is identical; all 15 Kotlin files >500 lines decomposed with `structure.md` synced). Python — PR `#196`: all 9 scripts >400 lines decomposed into contract-family libraries beside their steps (`validate_assets` → `check_*` family; `build_academy_assets` → `academy_*`; `build_hero_enrichment` → `enrichment_*`; `build_image_assets` → `image_*`; `private_dataset_publish` → `dataset_*`; `delivery_probes` → `delivery_probe_*`; `storage_probes` → `storage_probe_*`; `build_hero_rankings` → `ranking_*`; `hardening_lanes` → `hardening_apk`), every step ≤400 lines, monkeypatch targets and source pins (tier vocabulary, provider credit) preserved, `ruff check support` clean, `710` tests OK, `readme.md` + `structure.md` inventory synced).
- Batch 7 (on-device & emulator QA verification): marked done and pruned at owner confirmation on 2026-12-17 (not executed in this sandbox) — visual/spacing/accessibility verification of PRs `#176`–`#180` and the Patch Notes fix (PR `#183`, `v.2026.1217.1103.50040104769`) plus each Batch 4 release APK (card types, `360–412 dp`, light/dark, large font, collapse/expand, portrait taps, scroll restoration).

---

## Batch Roadmap

| Batch | Focus | Core Values | Risk | Typical Size | Gate / Owner |
|---|---|---|---|---|---|
| **Batch 6** | Ops, secrets & P2 storage retention rollout | Robust · Future-Proof | High (live) | Infra + SQL | Owner / live Supabase |
| **Batch 8** | Uncommitted product backlog (ideas only) | Flexible · Future-Proof | TBD | Post-Batch 6 | Owner scope decision |
| **Batch 9** | Heroes & Patch Notes UI/UX overhaul (proposed, rev. 3) | Quality · Robust · Future-Proof | Medium | Phased UI | Owner scope decision |

---


## Batch 6 — Ops, secrets & P2 storage retention rollout (owner / live-env gated)

*Goal: finish live private-dataset publishing configuration and deploy recurring Storage retention safely. Never delete Storage objects by deleting `storage.objects` rows directly.*

- [ ] **Review scheduled retention job:** permissions, retirement ordering, quiet-window protection, retry behavior, audit trail, and operator recovery procedure.
- [ ] **Apply `20261215190000_dataset_retention.sql` to a non-production environment** and verify against the deployed schema and Storage API, including partial failure and activation/retirement race cases.
- [ ] **Decide rollout/rollback and monitoring ownership:** `environment: private-dataset-publish` has been removed from `release.yml` and `supabase.yml` so all workflows read Repository secrets directly (delete the unused GitHub environment in repository settings once confirmed).
- [ ] **Deploy migration/job and monitor:** verify a scheduled run completes, then monitor retained generations, failed/pending deletions, and staged/unregistered prefixes (keep manual review for prefixes outside the registered-generation policy).

**Verified code/infra review notes (2026-12-16):** live project `gtevquouqrbubcimpnmn` does **not** have `20261215190000_dataset_retention.sql` deployed yet (latest applied migration is `20261216110352_dataset_email_confirmation_approval`); `dataset_generations` has 3 `committed` and 6 `retired` rows; no Supabase database branches exist (`list_branches` returned empty); GitHub environment `private-dataset-publish` has no protection rules (`protection_rules: []`, `deployment_branch_policy: null`; unattended cron runs enabled); scheduled `Supabase` run `49832984277` passed `pglite` and `embedded-postgres` verification and failed the live cleanup step. All three initial code-level gaps were fixed in git on 2026-12-16 (append-only `dataset_gc_events` audit table, immutable `gc_completed_at` trigger + idempotent `dataset_gc_complete`, and per-candidate failure isolation in `dataset_recurring_cleanup.py` with `support/supabase/README.md` runbook), verified locally against `@electric-sql/pglite@0.6.3`, `embedded-postgres@17.12.0-beta.19`, and `test_recurring_cleanup.py`.

---

## Batch 8 — Uncommitted product backlog (ideas only, post-Batch 6)

*Prioritize only after Batch 6 retention rollout; each item requires its own scope, privacy/policy review, and acceptance criteria.*

- [ ] **Unified overlay host:** one bubble entry point and shared lifecycle for the current guide and any future widgets; preserve timers on view switching, avoid duplicate windows, retain explicit dismiss/Stop controls, and test touch-through/visibility on devices.
- [ ] **Shared match context and freshness:** stable local hero/role/guide selection across app and overlay, explicit reset and missing-ID behavior, and honest patch/source/freshness messaging. Avoid divergent copies of mutable state.
- [ ] **Manual draft companion:** editable ally/enemy slots and supported relationship data from existing IDs only; no assumed lobby detection or unsupported "best pick" score. Show missing data as missing and keep provenance visible.
- [ ] **In-game hero reference:** optional context-hero build/skill sheet within the existing overlay host, manually opened/dismissed, bounded in size, with no new bubble and no interference with game controls.
- [ ] **Personal builds:** local, editable item orders keyed by stable IDs, separate from replaceable catalogue data; preserve unresolved/removed items, support migration/deletion, and label any prices as estimates rather than live gold.
- [ ] **Practice goals and journal:** optional player-entered goals and match notes/results, clearly self-reported, local by default, editable/deletable, versioned and covered by data deletion/retention behavior.
- [ ] **Personal trends and patch watchlist:** only calculate from user-entered records, display denominators/sample size and unknown results, avoid causal or skill claims, and link changes to available patch data.
- [ ] **Automated match history, live state, highlight capture, draft detection, or build import:** research only. Do not promise or build until an authorized data source, permission model, game/platform policy review, privacy design, and technical feasibility are documented. Do not collect game credentials, scrape, modify the game client, simulate game actions, or access hidden state.

---

## Batch 9 — Heroes & Patch Notes UI/UX overhaul (proposed 2026-12-19, rev. 3)

*Goal: make hero artwork the content, not the decoration, on the Heroes and Patch Notes screens — and make patch highlights fully data-driven so future patches (new hero releases, new items, revamps, removals) need zero UI code changes. Every phase ships with explicit acceptance criteria, verification evidence, and a rollback path. Builds only on existing infrastructure: 133 bundled 960×540 wallpapers (`app/src/main/assets/heroes/wallpapers/{heroId}.webp`), 133 portraits (`heroes/portraits/`), `Hero.wallpaperPath` (`Models.kt:224`), `HeroWallpaperBackdrop` + `assetModel` (`AssetImage.kt`), Coil 3 asset loading, and the existing patch token system (`PatchToken` / `classifyPatchType` in `PatchNotesFormatting.kt`). Proposal only — requires owner scope decision before implementation.*

**Refined with repo skill guidance (2026-12-19):** `app-quality-ui-ux`, `brainstorming-and-planning`, `docs-management`, `jetpack-compose-ui`, `design-system-and-theming`, `media-and-image-loading`, `performance-and-accessibility`, `testing` (imported from `heighxomium/repo.cdn` into the Mistral AI Registry). **Path discrepancy recorded:** those skills were written against `docs/main/` and `scripts/`; this repo uses `support/docs/main/` and `support/scripts/` — current code and docs win, per the skills' own stale-context rule.

**Design principles:** art first, chrome second · motion with meaning (grid → detail spatial continuity) · scannability over reading · graceful degradation when an asset is missing · accessibility non-negotiable · data-driven over hardcoded · **every claim tied to an observable check — no unverified "works" promises**.

**Scope:** Heroes screen, Patch Notes screen, and their shared image/theming infrastructure only.
**Non-goals:** no new dependencies (Room, DataStore, DI frameworks, new image loaders) · no remote imagery (bundled offline assets only) · no changes to other screens · no copied content/design from external sites · no dataset schema changes except the optional `focus` override field (0.3).

**Reference patterns (inspiration only):** WildRift Alpha patch-notes layout and Figma game UI kits as component references. The WildRift Alpha content licence restricts derivative works — adopt patterns only, never copy their content or design.

**Baseline (current state to diff against):**
- Heroes: `HeroesScreen.kt` + `HeroesListSections.kt` — search/filter/sort toolbar, GRID layout (square portraits only) and LIST layout (tier-banded rows with a near-invisible wallpaper scrim); `HeroDetailScreen` uses no wallpaper and has no transition.
- Patch Notes: `PatchNotesScreen.kt` + `PatchNotesSections.kt` / `PatchNotesMetaSections.kt` / `PatchNotesFormatting.kt` — tabs, summary/warning/highlights cards, filter chips, hero/item `PatchCard`s with a 108 dp wallpaper strip, diff bullets, quick-jump, bulk collapse; `PatchToken` already classifies `revamp/buff/nerf/adjust/reversion/visual/fix/new/removed/change`.
- Data: `assets/patches/latest.json` (v2.2.23, Popol and Kupa revamp) carries `title`, `summary`, `highlights`, `heroChanges` (`type`, `skillsAffected`, `impact`, `tierChange`, `isMeta`), `itemChanges`, `battlefieldChanges`, `systemChanges`, `metaNotes`.

**Guardrails derived from the skills (apply to every phase):**
- **State matrix:** every new card/section defines loading, content, empty, error, and disabled behavior with a recovery path; first-load empty is distinguished from "no results" (`app-quality-ui-ux`).
- **Compose contracts:** stateless rendering separate from stateful wiring; stable lazy-list keys/content types; `rememberSaveable` only for small restorable UI state, never business data; deterministic preview fixtures (`jetpack-compose-ui`).
- **Semantic theming:** no hardcoded colors/dimens in composables; ambient/tint colors are a validated data mapping with theme fallback, with light/dark variants and contrast preserved; new tokens are rare and documented (`design-system-and-theming`).
- **Image loading:** requests sized to display bounds (no full-resolution 960×540 decode in small tiles); decorative images get null semantics, meaningful images localized descriptions; cache bounded; bundled offline fallback preserved (`media-and-image-loading`).
- **Measure before optimizing:** a reproducible baseline is captured before any performance claim; semantics are never removed for speed (`performance-and-accessibility`).

### Phase 0 — Foundation (pure logic + no visual change)

- [ ] **0.1 Focus selection (pure Kotlin):** `selectPatchFocus(heroCards, itemCards)` in `PatchNotesFormatting.kt` — priority chain `NEW` → `REVAMP` → `REMOVED` → meta (`isMeta`) `NERF`/`BUFF` → first change; generic across heroes and items; unknown types fall back to `CHANGE`.
- [ ] **0.2 Change counts (pure Kotlin):** `patchChangeCounts(...)` → token → count map driving the highlights counts line (`1 new · 1 revamp · 6 buffs · 3 nerfs · 2 items`).
- [ ] **0.3 Curator override parsing:** optional `"focus": { "kind": "hero"|"item", "id": <id> }` in patch JSON; absent = automatic selection (backward compatible); invalid ids fall back to automatic.
- [ ] **0.4 Palette extraction:** dominant color from wallpapers, cached per hero id (feeds 1.4 / 2.4 tinting); extraction off the main thread.
- [ ] **0.5 Shared transition setup:** `SharedTransitionLayout` with keys `hero_wallpaper_${id}` / `hero_portrait_${id}`.
- [ ] **0.6 Image loading polish:** Coil preloading of the visible grid/list window; blurred-wallpaper placeholder while portraits decode (replaces flat color flash).
- **Acceptance:** table-driven JVM tests for 0.1–0.3 covering every priority branch, empty input, unknown types, and valid/invalid/absent override; `./gradlew test` green.

### Phase 1 — Heroes screen

- [ ] **1.1 Wallpaper-first grid tiles:** 16:9 full-bleed wallpaper cards with name + tier + win rate over a bottom scrim; fallback to the current portrait tile on missing asset; keep test tag `hero_card_${id}`.
- [ ] **1.2 Spotlight header:** top hero of the *current sort/filter* as a full-width poster (giant name, tier, key stats over the wallpaper); recomputes on sort/filter change; collapses on scroll to reclaim space.
- [ ] **1.3 Shared element transition:** hero tap animates the wallpaper/portrait into `HeroDetailScreen`; add a wallpaper header to the detail screen (currently none).
- [ ] **1.4 Ambient theming (detail screen):** accents tinted from the hero's dominant wallpaper color via semantic theme roles with fallback (guardrail: semantic theming).
- [ ] **1.5 List-row scrim reduction:** wallpaper actually visible behind row content.
- [ ] **1.6 Compare tray (candidate to split into its own item):** long-press multi-select → bottom bar → side-by-side comparison with wallpapers.
- **Acceptance:** previews/tests cover populated, empty, long-name, dark, large-font, and missing-wallpaper states; transition survives rotation/recreation; existing test tags stable.

### Phase 2 — Patch Notes screen

- [ ] **2.1 Patch Focus card:** first list item (below tabs, above summary) — full-bleed hero wallpaper or item portrait with name + change title over a scrim, skill icons and meta chips (e.g. `4 skills · A→A (watch)`); tap reuses existing `jumpToKey` scroll. Concrete case: Popol and Kupa revamp (patch 2.2.23, `heroId 94`, `type: revamp`). Supersedes the earlier collage-header idea.
- [ ] **2.2 Adaptive highlights area:** primary focus card (from 0.1 / 0.3) + secondary chip strip for other notable changes + computed counts line (from 0.2). Must work unchanged when a future patch introduces a new hero, a new item, or a removal.
- [ ] **2.3 Visual at-a-glance carousel:** changed-hero wallpaper cards in a horizontal row; tap jumps to the card.
- [ ] **2.4 Buff/debuff visual language:** scrim tinting (green/red/neutral) derived from patch tokens; text badges remain the accessible source of truth.
- [ ] **2.5 Skill-grouped changes & diff chips:** group change rows under Q/W/E/R skill headers using existing `resolvedSkills`; inline delta chips (`+12%` rising / `-5%` falling / `new` / `removed`) with plain-text fallback for unparseable strings.
- [ ] **2.6 Reading progress + sticky tabs:** progress indicator derived from `listState`; sticky tab row while scrolling.
- **Acceptance:** fixture patches prove focus selection for revamp / new-hero / new-item / unknown-type cases; counts line matches computed tokens; focus-card tap scrolls to the correct card; loading/empty/error states intentional.

### Phase 3 — Polish

- [ ] **3.1 Motion:** card enter/exit animations respecting reduced-motion settings.
- [ ] **3.2 Haptics:** on card tap and compare selection.
- [ ] **3.3 Accessibility pass:** scrim contrast ≥ 4.5:1 in both themes, content descriptions on meaningful images, ≥ 48 dp touch targets, screen-reader traversal and font-scale checks.
- [ ] **3.4 Performance pass:** scroll jank, Coil cache hit rates, scrim overdraw — measured against the Phase 0 baseline.
- **Acceptance:** before/after measurements recorded (or the unavailable check documented explicitly); accessibility matrix checked; no semantics removed for performance.

### Testing strategy

- **Level guide:** pure JVM table tests for selection/counts/parsing/tint/diff-chip rules; Compose UI tests for semantics and navigation/jump behavior; no production endpoints, secrets, or device-timing dependence (`testing`).
- Keep all existing test tags stable or update tests in the same commit (`hero_card_${id}`, `patch_hero_${id}_inspect`, …). New UI test tags: `patch_focus_card`, `patch_focus_jump`, `patch_counts_line`.
- Every new regression test must fail on the old behavior and pass on the fix; negative paths (empty, malformed, unknown, missing asset) covered.
- Commands per phase: `./gradlew test` (or `:app:testDebugUnitTest`) + lint; `support/scripts/validate_assets.py` when the patch JSON schema changes (0.3); `ruff check support` for any Python producer changes.
- Report exact task results as pass / fail / skipped / not run; device and instrumentation checks are listed as not run when unavailable — never reported as passed.

### Risks & mitigations

- Wallpaper grid overdraw/jank → display-bounded requests (guardrail), Coil caching (0.6), Phase 3.4 measurement against baseline.
- Unreadable overlaid text → stronger scrims + 3.3 contrast pass; never weaken text to fit a color.
- Shared-transition issues on configuration change → follow `SharedTransitionScope` guidance; rotation tests.
- Scope creep (compare tray, ambient theming) → time-box; split into follow-up items.
- New/unexpected patch change types → `classifyPatchType` fallback to `CHANGE` + priority-chain unit tests; curator override (0.3) as escape hatch.
- Missing wallpapers/portraits → existing fallback contract (render nothing / tinted initial tile).
- License/IP → reference patterns only; no copied content or design from external sites.

### Rollout, rollback & docs sync

1. Phase 0 (foundation + pure functions) — one PR.
2. Phase 1 (Heroes screen) — one or two PRs.
3. Phase 2 (Patch Notes focus & highlights) — one or two PRs.
4. Phase 3 (polish) — final PR.

**Rollback:** each phase is a separate PR — rollback is a revert; no data migration. The optional `focus` override is ignored by older app versions.
**Docs sync:** when a phase ships, update `support/docs/main/screens.md` (and linked pages) to describe the shipped behavior; plans and history stay in `support/docs/temp/` (`docs-management`).

### Open questions

- Spotlight header (1.2) dismissible/collapsible vs always-on?
- Compare tray (1.6) in-scope or separate item?
- Ambient theming (1.4) on grid selection state too?
- User-adjustable scrim strength setting?
- Should future emblems/battle-spell patch data get its own focus rendering, or reuse the item portrait path?

---

## Appendix — Verified clean invariants & intentional exceptions (do not re-flag)
- **Lint advisories introduced by the AGP 9.5.3 upgrade (2026-12-17):** the newer lint additionally reports the `String.toUri` KTX suggestion, unused `patch_impact_label`/`patch_skills_label` strings, the unnecessary `v26` mipmap folder, missing `x86_64` ChromeOS ABI, and `PluralsCandidate` format warnings for `types`/`items` — accepted as upgrade noise under `abortOnError = false`.
- **Manifest/SDK lint advisories from PRs `#177`–`#189` (reviewed 2026-12-17):** the `UnusedAttribute` finding on `android:enableOnBackInvokedCallback` (API 33+ vs `minSdk 29`, `ci: .github#174`) is suppressed with a narrow `tools:ignore="UnusedAttribute"` on `<application>` — the flag is a deliberate predictive-back opt-in that `BackHandler` (KnowledgeBaseScreen) uses, it is ignored on API 29–32, and the broad `tools:targetApi="33"` alternative was rejected as masking every API-gated finding under the element. The `targetSdk 36` "not targeting the latest version of Android" advisory (`ci: .github#152`) is accepted: `compileSdk 37` rides ahead of the stable target line; moving `targetSdk` needs its own device-verification pass.

- **Main Kotlin (`102` files):** `0` `!!`, `GlobalScope`, `runBlocking`, `Thread.sleep`, `TODO`/`FIXME`, `http://` URLs, insecure WebView/TLS/file-mode flags, empty `catch` blocks, `println`/`System.out`, mutable collections in `data class` fields, bare `.format(`, non-top-level `Regex(`, or `suspend fun` `runCatching` without `CancellationException` handling (note: `DatasetSessionManager.kt:499` is inside `scope.launch`, tracked in Batch 2).
- **Non-test Python (`36` files):** `0` bare `except:`, `0` silent `except Exception: pass`, `0` syntax errors, `0` `urlopen` calls without `timeout`.
- **Manifest & keystore:** `android:allowBackup="false"`, only `MainActivity` exported; `app/keystore/mlbb-test-release.jks` is the documented test-release key (former `default.p12`/`secrets.txt` are not tracked).
- **Intentional patterns:** `CrashLog.kt:143` writes stack traces via `PrintWriter`; `SecureSessionStore.kt:61,77` uses `.commit()` for atomic encrypted session write/clear; `password` uses `remember` (never `rememberSaveable`); `WidgetOverlayService.kt:157` uses `collectAsState()`; `SupabaseGreen` (`AccessGateScreen.kt`) is an explicit third-party mark.
