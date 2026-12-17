# MLBB Plus — open work (grouped into major batches)

**Last reviewed:** 2026-12-17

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
- Batch 3 (partial — supply-chain SHA pinning, patch fallback parity, plural fix & unit tests): shipped on 2026-12-17 and pruned (`29/29` external GitHub Actions pinned to 40-char SHAs across `release.yml`, `supabase.yml`, and `.github/actions/android-setup/action.yml` + regression assertions in `test_supabase_workflow.py` and `test_release_dispatch.py`; `validate_assets.py` enforces `Models.kt` `FALLBACK_*_PATCH_VERSION` parity with `patches/latest.json`; `access_password_hint` converted to `<plurals>`; added `SecuritySignalsTest`, `WidgetBootReceiverTest`, `AppViewModelFactoryTest`, `HeroTierBadgeTest`, and `GuideControlsTest`; `BootApprovalWaitTest.kt` already existed). Left open below: separate toolchain/SDK upgrade PR (requires Maven Google access / compatibility testing) and remaining 5 heavy UI/service test gaps.

---

## Batch Roadmap

| Batch | Focus | Core Values | Risk | Typical Size | Gate / Owner |
|---|---|---|---|---|---|
| **Batch 3 (rem.)** | Toolchain/SDK upgrades & 5 remaining heavy UI/service test gaps | Future-Proof · Robust · Quality | Medium | 2 PRs | Code + CI + Maven |
| **Batch 4** | Patch Notes UI/UX overhaul (Phases 0–4) | All 5 values | Medium | 3–5 PRs | Code + tests + device |
| **Batch 5** | Architecture, Compose stability & oversized file splits (Kotlin + Python) | Efficient · Future-Proof · Flexible | Medium | Multi-PR | Code + CI + docs |
| **Batch 6** | Ops, secrets & P2 storage retention rollout | Robust · Future-Proof | High (live) | Infra + SQL | Owner / live Supabase |
| **Batch 7** | On-device & emulator QA verification | Quality · Robust | Low | Manual | Device / owner |
| **Batch 8** | Uncommitted product backlog (ideas only) | Flexible · Future-Proof | TBD | Post-Batch 6 | Owner scope decision |

---

## Batch 3 (remaining) — Toolchain/SDK upgrade PR & heavy UI/service test gaps

*Deferred intentionally from the Batch 3 hardening PR: Gradle/Maven upgrades require `maven.google.com` verification and isolated compatibility testing, and `tools:targetApi="33"` on `<application>` was avoided as an overly broad lint suppression.*

- [ ] **Review Android manifest/SDK lint advisories (PRs `#177`–`#189`):** `enableOnBackInvokedCallback` is API 33+ while `minSdk` is `29` (`ci: .github#174`, harmlessly ignored on API 29–32), and `targetSdk` (`36`) emits a newer-version advisory (`ci: .github#152`).
- [ ] **Dedicated toolchain & dependency upgrade PR (`7` notices + transitive `androidx.fragment`):** `io.coil-kt.coil3:coil-compose` `3.6.3` → `3.7.0`, `org.jetbrains.kotlin.plugin.serialization` `2.4.21` → `2.5.0`, `org.jetbrains.kotlin.plugin.compose` `2.4.21` → `2.5.0`, `androidx.compose:compose-bom` `2026.11.01` → `2026.12.00`, `androidx.core:core-ktx` `1.19.1` → `1.20.0`, `com.android.application` (AGP) `9.1.1` → `9.5.3`, Gradle `9.3.1` → `9.9.4`, and align transitive `androidx.fragment` ≥ `1.3.0` (so `ComponentActivity.registerForActivityResult` can be used without `InvalidFragmentVersionForActivityResult`).
- [ ] **Close remaining `5` test coverage gaps:** `ui/WidgetOverlayService.kt`, `ui/navigation/AppNavHost.kt`, `ui/screens/AccessGateSections.kt`, `ui/widgets/MiniSpellCluster.kt`, and `MLBBPlusApplication.kt`.

---

## Batch 4 — Patch Notes UI/UX overhaul (Phases 0–4)

*Goal: turn `PatchNotesScreen` from a monochrome text wall into a scannable, high-contrast visual changelog powered exclusively by the app's **955 bundled WebP assets** (matching Home's design system, zero remote URLs).*

### 4.1 Core values alignment

| Core value | Design decision locked into this batch | Concrete check / gate |
|---|---|---|
| **Efficient** | Commit to `LazyColumn` (stable `key` + `contentType`, `rememberLazyListState()`); precompute an immutable `PatchNotesUiState` once via `remember(data, heroesById, itemsById, liveHeroes, guides)`; hoist `collapsedKeys: Set<String>` for O(1) bulk toggle; fixed `28–48.dp` Coil image bounds (`AssetImage.kt`) | Zero regex/skill matching during scroll or filter recomposition; smooth jump via `animateScrollToItem(index)`; off-screen cards stay out of composition |
| **Future-Proof** | Tokenize change `type` on `+`/`/`/`,` instead of hardcoding pairs; replace date-bound `PatchTab.NOV01` with data-driven `PatchTabDescriptor`; add optional additive `skillIds: List<Int>` schema path on `PatchHeroChange`; extract `LaneIcon` out of `ui/widgets/` into `ui/components/`; keep `PatchNotesFormatting.kt` pure Kotlin | Unknown future combos (e.g. `REVAMP+NERF`, `ADJUST+FIX`) and future event tabs work without Kotlin edits; zero widget-layer coupling |
| **Robust** | Explicit fallback chain (`item.image` → `icons/equipment/{id}.webp` → `FallbackPortrait`); name-first, slot-fallback skill matching (omits icon on ambiguity); graceful unknown-ID / APK-vs-JSON skew handling; null-safe `normalizeLaneKey()`; soft `validate_assets.py` warning when `skillsAffected` fails to resolve | Never crashes or guesses an icon for missing/skewed data; existing `DatasetStore.kt:453-462` & `validate_assets.py:991-1015` contracts preserved |
| **Quality** | Match Home's tonal cards, hairlines, tabular numbers (`tnum`), `TouchTargetMin` (48 dp), real `Color.kt` patch tokens (`patchRevamp` = Gold), WCAG AA contrast, complete TalkBack semantics, `Locale.ROOT` formatting, `strings.xml` extraction, and focused <350-line files | Pure JVM unit tests + Robolectric narrow-phone (`w360dp`, `fontScale = 1.5f`) & state-restoration tests + `validate_assets` + `lintDebug` + on-device screenshot pass |
| **Flexible** | Declarative filter buckets derived dynamically from present tokens (zero empty dead chips); composable `PatchNotesUiState` works cleanly for `CURRENT`, `ADVANCED`, event-only tabs, compact or 40+ card season patches, and dark/light themes; reusable `LaneIcon` and `PatchBadge` primitives | Same screen handles 0-item empty states, event-only patches, mixed-type patches, and large balance drops without layout changes |

### 4.2 Verified baseline & constraints (2026-12-17)

- **Bundled asset inventory (`app/src/main/assets/`):** `heroes/portraits/` (`133` WebPs → `HeroImage()`), `items/portraits/` (`101` → `ItemImage()`), `icons/skills/` (`590` → `AssetIcon()` via `HeroSkill.iconPath`), `icons/equipment/` (`181`), `icons/talents/` (`26`), `icons/spells/` (`12`), `icons/emblems/` (`7`), `lanes/` (`5`: `exp`, `gold`, `jungle`, `mid`, `roam` → `LaneIcon`, currently in `ui/widgets/EnemySpellTracker.kt:156`). All `10/10` heroes and `2/2` items in `patches/latest.json` resolve to existing `.webp` portraits (`items` also have `icons/equipment/{id}.webp`). No hero splash banners or map art are bundled.
- **Compound/visual change types render gray today:** `patchBadgeColor()` / `patchBadgeIcon()` only match `buff`, `nerf`, `revamp`, `adjust`, and `reversion`; live tags (`BUFF+NERF`, `NERF+BUFF`, `VISUAL`) fall through to gray `CircleInfo`.
- **Real theme colors (`ui/theme/Color.kt:117-121`):** `patchBuff` = green (`SuccessDark`/`SuccessLight`), `patchNerf` = red (`ErrorDark`/`ErrorLight`), `patchRevamp` = **gold** (`Gold`/`GoldDeep`), `patchAdjust` = slate (`InkSecondary`/`#4A5568`), `patchReversion` = amber (`WarningDark`/`WarningLight`).
- **Skill-slot mismatch verified in data:** for **Popol and Kupa** (`id: 94`), `patches/latest.json` labels `"Ultimate: Popol's Surprise"`, while `heroes/skills.json` stores `Popol's Surprise` as `type: "Skill 3"` (`skillId: 9430`) and `We Are Angry!` as `type: "Ultimate"` (`skillId: 9440`).
- **Lane key mismatch & layer boundary:** `laneAssetName()` (`EnemySpellTracker.kt:134`) expects `"EXP"`, `"JG"`, `"MID"`, `"GOLD"`, `"ROAM"` (`LaneRingTest.miniAndTheCardResolveTheSameFiveEmblems`), while `Hero.lane` uses `"EXP Lane"`, `"Jungle"`, `"Mid Lane"`, `"Gold Lane"`, `"Roam"`.
- **Other current gaps:** `PatchTab` hardcodes `CURRENT`/`ADVANCED`/`NOV01`; `Column` + `verticalScroll` composes eagerly; top bar subtitle (`Updated 2026-11-11 • Patch 2.2.23 • Season 4...`) clips on narrow phones; `PatchNotesScreen.kt` is `505` lines; ~`12` inline UI strings remain unextracted.
- **Non-goals:** editing `AppTopBar` globally without checking all screens; breaking `DatasetStore` version/ID checks; fetching remote art; altering `AppRoute.HeroDetail` / `ItemDetail`.

### 4.3 Target wireframe & module layout

```text
┌─────────────────────────────────────────────┐
│ ↺  Patch Notes                              │
│    Patch 2.2.23 • Season 42 • Nov 11        │  ← concise, no "Season 4..." clip
├─────────────────────────────────────────────┤
│ [ Current ]  [ Advanced ]  [ Event ]        │  ← data-driven tabs (when > 1)
├─────────────────────────────────────────────┤
│ AT A GLANCE                       10H · 2I  │  ← replaces prose-only Highlights
│ Revamp   [Popol]                            │     tap auto-expands + scrolls
│ Buff     [Xavier][Lunox][Freya][Aldous]…    │     (status ring = primary token)
│ Nerf     [Gloo][Masha][Atlas]               │
│ Items    [DHS][Dom Ice]                     │
├─────────────────────────────────────────────┤
│ (All 12) (Revamp 1) (Buff 6) (Nerf 3) …     │  ← dynamic chips (count > 0 only)
├─────────────────────────────────────────────┤
│ HERO CHANGES (10)             Collapse all  │  ← O(1) via hoisted collapsedKeys
│ ▌┌───────────────────────────────────────┐  │  ← 3dp accent bar (split if mixed)
│ ▌│ ┌────┐ Popol and Kupa             ^   │  │     48dp portrait + 16dp lane badge
│ ▌│ │img │ Marksman • A → A • META        │  │     title keeps full remaining width
│ ▌│ │  [L]└─                              │  │
│ ▌│ [↻ REVAMP]        Inspect hero >      │  │     FlowRow (wraps at 200% font)
│ ▌│ Affected: [P] [S1] [S2] [S3]          │  │     28dp skill icons (name-first / skillIds)
│ ▌│ ─────────────────────────────────     │  │
│ ▌│ • Popol can now ride Kupa…            │  │     structured diff rows (tnum old → new)
│ ▌│ • Kupa scales with Popol's level…     │  │     optional Impact callout strip
│ ▌└───────────────────────────────────────┘  │
│                                             │
│ ITEM CHANGES (2)                            │  ← ItemImage → equipment icon → fallback
│ META HEROES BY LANE                         │  ← lane emblem + portrait row + WR pills
│ OVERLAY GUIDE COVERAGE                      │  ← lane emblem + role + status badge
└─────────────────────────────────────────────┘
```

- `ui/components/LaneIcon.kt`: shared `LaneIcon`, `laneAssetName()`, and `normalizeLaneKey()`.
- `ui/screens/PatchNotesFormatting.kt` (pure Kotlin, zero Compose): tokenized `classifyPatchType()`, `PatchTabDescriptor`, `resolveAffectedSkills()`, `formatDeltaLine()`, and `buildPatchNotesUiState()`.
- `ui/screens/PatchNotesScreen.kt` (<350 lines): scaffold, `remember()` UI projection, `rememberSaveable` tab/filter/`collapsedKeys`, `LazyColumn` + `rememberLazyListState()`, `animateScrollToItem`, section headers & empty states.
- `ui/screens/PatchNotesSections.kt` (<350 lines): `PatchCard`, `AtAGlanceCard`, `FilterChipRow`, `MetaByLaneCard`, `OverlayCoverageCard`.

### 4.4 Phases 0–4 checklist

- **Phase 0 — Pure foundation, decoupling & tokenized parsing**
  - [ ] Split `PatchNotesScreen.kt` (505 lines) into `PatchNotesScreen.kt`, `PatchNotesSections.kt`, and pure Kotlin `PatchNotesFormatting.kt` (update `support/docs/main/structure.md`).
  - [ ] Extract `LaneIcon` and `laneAssetName()` from `ui/widgets/EnemySpellTracker.kt` into `ui/components/LaneIcon.kt`; add null-safe `normalizeLaneKey()` (keep `LaneRingTest.miniAndTheCardResolveTheSameFiveEmblems` green).
  - [ ] Implement tokenized `classifyPatchType(raw: String)` splitting on `+`, `/`, `,` (`Locale.ROOT`), mapping known tokens (`buff`, `nerf`, `revamp`, `adjust`, `reversion`, `visual`, `bugfix`/`fix`, `new`, `removed`) to `Color.kt` tokens and degrading unknown tokens to neutral `CHANGE`.
  - [ ] Replace hardcoded `PatchTab.NOV01` with data-driven `PatchTabDescriptor` (`id`, `labelRes`/dynamic label, `isEventOnly`, `PatchData`, `eventNotes`).
  - [ ] Extract remaining inline UI strings into `strings.xml` with `Locale.ROOT` formatting (preserve `"Roam Guide"`, `"Updated %1$s • Patch %2$s"`).
- **Phase 1 — State projection, `LazyColumn`, portraits & accent hierarchy**
  - [ ] Precompute immutable `PatchNotesUiState` via `remember(activeTab.data, heroesById, itemsById, liveHeroes, guides)`.
  - [ ] Migrate scroll container to `LazyColumn` (`rememberLazyListState()`, stable `key`, `contentType`, hoisted tab-scoped `collapsedKeys: Set<String>` defaulting to empty = all expanded).
  - [ ] Add `48.dp` portraits on hero/item cards: `HeroImage` + optional decorative `16.dp` bottom-right `LaneIcon` micro-badge; `ItemImage` → `icons/equipment/{itemId}.webp` → `FallbackPortrait`.
  - [ ] Add optional 2nd metadata line (`tierChange` normalized `->` → `→`, `META`, lane/role) inside `weight(1f)` beside chevron, `3.dp` left accent bar (split top/bottom for compound tags), keep `FlowRow` badge + inspect link below toggle row, and fix top bar subtitle clipping after reconciling `PatchNotesScreenInputsTest.kt:75`.
- **Phase 2 — "At a Glance" quick-jump strip, bulk toggle & dynamic filter chips**
  - [ ] Upgrade `Highlights` into `AtAGlanceCard` (keeping non-entity bullet notes underneath): status-ringed `36.dp` portrait groups where tapping removes key from `collapsedKeys` and runs `animateScrollToItem(indexForKey)` (`"Jump to <name>"` semantics).
  - [ ] Add O(1) `Collapse all / Expand all` action in `HERO CHANGES (n)` header when `heroCards.size >= 3`.
  - [ ] Add dynamic `FilterChipRow` showing only buckets with `count > 0` (tab-scoped via `rememberSaveable`, count per chip, empty-match clear-filter recovery, default `All` preserving existing tests).
- **Phase 3 — Affected skill icons, optional `skillIds` & structured diff rows**
  - [ ] Implement 3-tier `resolveAffectedSkills()`: (1) optional additive `skillIds: List<Int>` on `PatchHeroChange`, (2) normalized skill name after `:` (solves Popol and Kupa `9430` vs `9440`), (3) unambiguous slot `type` fallback; omit icon if ambiguous/missing.
  - [ ] Optionally add a non-fatal `validate_assets.py` warning when `skillsAffected` fails to resolve against `heroes/skills.json`.
  - [ ] Render `28.dp` `AssetIcon(skill.iconPath)` + short slot pill (`P`, `S1`, `S2`, `S3`, `Ult`) in a wrapping `FlowRow`, and format diff bullets with precomputed `AnnotatedString` spans (`tnum` `old → new` deltas, inline `20.dp` skill icon on matched prefixes, quiet separated `Impact` callout).
- **Phase 4 — Lane-emblem sections, empty states & provenance polish**
  - [ ] Upgrade `MetaByLaneCard`: `20.dp` `LaneIcon` + lane label + `LazyRow` of tappable `36–40.dp` hero portraits with name & tabular win-rate pill (update `PatchNotesScreenInputsTest.kt:78` and `screens.md` §6 in the same PR).
  - [ ] Upgrade `OverlayCoverageCard`: aligned rows with `20.dp` `LaneIcon`, `weight(1f)` summary, and trailing `CURRENT` / `OLDER THAN <version>` badge.
  - [ ] Add clean empty-state cards for `ADVANCED` / event tabs with no hero/item entries, optional `OTHER CHANGES` grouping (`Battlefield`, `System`, `Equipment Changes`, `Meta Notes`), and quiet localized provenance footer (`source`, `previousPatch`).

### 4.5 Edge-case matrix & tests

- **Edge cases:** unknown `heroId`/`itemId` or APK-vs-JSON skew (text-only / `FallbackPortrait`, no inspect link); missing item portrait (`icons/equipment/{id}.webp` → `FallbackPortrait`); ambiguous/renamed skill (never wrong icon); unknown/compound `type` (`REVAMP+NERF`, `ADJUST/FIX`, `""` → neutral `CHANGE`); 40+ card patches (`LazyColumn` + O(1) `collapsedKeys`); `320–360 dp` / `fontScale = 1.5–2.0×` (zero letter-by-letter wrapping); light/dark `AppTheme.colors` AA contrast; TalkBack `Role.Button` + `stateDescription` with decorative portraits; state survival across rotation and round-trips to detail screens.
- **Unit tests (`PatchNotesFormattingTest.kt`):** tokenized `classifyPatchType`, 3-tier `resolveAffectedSkills` (incl. Popol and Kupa `9430` vs `9440` & Xavier), `normalizeLaneKey`, `PatchTabDescriptor`, and `formatDeltaLine()`.
- **Compose / Robolectric tests:** keep `patch_tab_<id>`, `patch_hero_<id>`, `patch_hero_<id>_inspect`, `patch_item_<id>`, `patch_item_<id>_inspect`, `"Roam Guide"`, `Roam: 1 types • patch 9.8.7-build`, expand/collapse, and `LazyListState` scroll restoration; add `w360dp` + `fontScale = 1.5f` title-width test, bulk off-screen toggle, quick-jump auto-expand + scroll, dynamic filter chip empty-match recovery, and missing-ID fallback test.
- **Gates:** `validate_assets`, `test_docs_layout`, CI green (`:app:testDebugUnitTest` + `:app:lintDebug`), post-merge hardening build, and `structure.md` + `screens.md` §6 synced.

---

## Batch 5 — Architecture, Compose stability & oversized file decomposition

*Goal: keep both Kotlin and Python codebases modular, fast to recompose, cleanly layered, and easy to evolve.*

- [ ] **Configure Compose stability (`@Immutable`/`@Stable` + compiler config):** only `1` `@Immutable`/`@Stable` annotation and `0` `derivedStateOf` calls exist across `102` Kotlin files, with no `stabilityConfigurationFiles` in `app/build.gradle.kts`. Add a Compose stability config (or `@Immutable` on snapshot/UI models in `Models.kt` / `ui/model/`) and audit scroll/filter derivations in large screens.
- [ ] **Decouple `ui/screens/` from `ui/model/access/` UI contracts:** `6` screen files (`AccessGateScreen.kt`, `AccessGateSections.kt`, `AccountScreen.kt`, `SettingsScreen.kt`, `SettingsSections.kt`, `SettingsSubScreens.kt`) import `AccountActions`, `AccountNotice`, `AccountUiState`, `DatasetAccessUiState`, `MIN_PASSWORD_LENGTH`, `validEmail`, `validCredentials`, `reportedByRecovery`, `reportedByDeletion` directly from the networking/storage `access/` package. Move pure UI contracts into a dedicated contract package (e.g., `ui/state/`).
- [ ] **Evaluate shared explorer/detail primitives:** compare `HeroesScreen.kt` / `ItemsScreen.kt` (sort-menu state, filter scaffolding, count headers) and `HeroDetailScreen.kt` / `ItemDetailScreen.kt`; extract small parameterized helpers only where behavior matches identically.
- [ ] **Decompose `15` oversized Kotlin files (>500 lines):** `HeroDetailScreen.kt` (739), `OverlayWidgets.kt` (679), `JsonLoader.kt` (628, trimmed in Batch 4C), `BackgroundStartSettings.kt` (627), `DatasetStore.kt` (626), `ItemDetailScreen.kt` (625), `KnowledgeBaseScreen.kt` (624), `AccessGateScreen.kt` (620, trimmed in Batch 4B), `AppComponents.kt` (600), `Models.kt` (588), `AcademyComponents.kt` (583), `DatasetSessionManager.kt` (575), `JetOverlay.kt` (574), `SettingsSubScreens.kt` (571), and `HomeSections.kt` (544, trimmed in Batch 4A). Update `support/docs/main/structure.md` per split.
- [ ] **Decompose `9` oversized Python scripts (>400 lines):** `support/scripts/validation/validate_assets.py` (1,702 — group modularly by contract family: catalog, academy, icons, patches, attribution), `support/scripts/datasets/build_academy_assets.py` (1,323), `support/scripts/datasets/build_hero_enrichment.py` (897), `support/scripts/datasets/build_image_assets.py` (757), `support/scripts/delivery/private_dataset_publish.py` (592), `support/scripts/probes/delivery_probes.py` (554), `support/scripts/datasets/build_hero_rankings.py` (548), `support/scripts/probes/storage_probes.py` (514), and `support/scripts/security/hardening_lanes.py` (460). Keep existing Python test suite green.

---

## Batch 6 — Ops, secrets & P2 storage retention rollout (owner / live-env gated)

*Goal: finish live private-dataset publishing configuration and deploy recurring Storage retention safely. Never delete Storage objects by deleting `storage.objects` rows directly.*

- [ ] **Configure dataset-publish secrets on `private-dataset-publish`:** every post-merge `build` job on PRs `#177`–`#180` logged `SUPABASE_URL and/or SUPABASE_SECRET_KEY are not configured; skipping the dataset publish` (`build: .github#34`). Release page APK publication is unaffected.
- [ ] **Review scheduled retention job:** permissions, retirement ordering, quiet-window protection, retry behavior, audit trail, and operator recovery procedure.
- [ ] **Apply `20261215190000_dataset_retention.sql` to a non-production environment** and verify against the deployed schema and Storage API, including partial failure and activation/retirement race cases.
- [ ] **Decide rollout/rollback, monitoring ownership, and environment rules:** note PR #175 attaches `environment: private-dataset-publish` to `release.yml` → `build`, so adding required reviewers to that environment would also pause release builds.
- [ ] **Deploy migration/job and monitor:** verify a scheduled run completes, then monitor retained generations, failed/pending deletions, and staged/unregistered prefixes (keep manual review for prefixes outside the registered-generation policy).

**Verified code/infra review notes (2026-12-16):** live project `gtevquouqrbubcimpnmn` does **not** have `20261215190000_dataset_retention.sql` deployed yet (latest applied migration is `20261216110352_dataset_email_confirmation_approval`); `dataset_generations` has 3 `committed` and 6 `retired` rows; no Supabase database branches exist (`list_branches` returned empty); GitHub environment `private-dataset-publish` has no protection rules (`protection_rules: []`, `deployment_branch_policy: null`; unattended cron runs enabled); scheduled `Supabase` run `49832984277` passed `pglite` and `embedded-postgres` verification and failed the live cleanup step. All three initial code-level gaps were fixed in git on 2026-12-16 (append-only `dataset_gc_events` audit table, immutable `gc_completed_at` trigger + idempotent `dataset_gc_complete`, and per-candidate failure isolation in `dataset_recurring_cleanup.py` with `support/supabase/README.md` runbook), verified locally against `@electric-sql/pglite@0.6.3`, `embedded-postgres@17.12.0-beta.19`, and `test_recurring_cleanup.py`.

---

## Batch 7 — On-device & emulator QA verification

*Goal: confirm visual layout, contrast, scrolling, and accessibility on real devices/emulators (not exercised in the headless CI/authoring sandbox).*

- [ ] **Verify PRs `#176`–`#180` UI changes:** visual rendering, spacing, and accessibility behavior across screens.
- [ ] **Verify Patch Notes fix (PR `#183`, `v.2026.1217.1103.50040104769`) and each Batch 4 release APK:** confirm `BUFF+NERF`, `VISUAL`, `NERF+BUFF`, and `REVAMP` cards on `360–412 dp` phones, light/dark themes, large font scale, bulk collapse/expand, quick-jump portrait tap, **Meta heroes by lane** portrait tap, and scroll restoration across back-navigation.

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

## Appendix — Verified clean invariants & intentional exceptions (do not re-flag)

- **Main Kotlin (`102` files):** `0` `!!`, `GlobalScope`, `runBlocking`, `Thread.sleep`, `TODO`/`FIXME`, `http://` URLs, insecure WebView/TLS/file-mode flags, empty `catch` blocks, `println`/`System.out`, mutable collections in `data class` fields, bare `.format(`, non-top-level `Regex(`, or `suspend fun` `runCatching` without `CancellationException` handling (note: `DatasetSessionManager.kt:499` is inside `scope.launch`, tracked in Batch 2).
- **Non-test Python (`36` files):** `0` bare `except:`, `0` silent `except Exception: pass`, `0` syntax errors, `0` `urlopen` calls without `timeout`.
- **Manifest & keystore:** `android:allowBackup="false"`, only `MainActivity` exported; `app/keystore/mlbb-test-release.jks` is the documented test-release key (former `default.p12`/`secrets.txt` are not tracked).
- **Intentional patterns:** `CrashLog.kt:143` writes stack traces via `PrintWriter`; `SecureSessionStore.kt:61,77` uses `.commit()` for atomic encrypted session write/clear; `password` uses `remember` (never `rememberSaveable`); `WidgetOverlayService.kt:157` uses `collectAsState()`; `SupabaseGreen` (`AccessGateScreen.kt`) is an explicit third-party mark.
