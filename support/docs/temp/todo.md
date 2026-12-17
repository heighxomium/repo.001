# MLBB Plus — open work

**Last reviewed:** 2026-12-17

**Rule for this file:** it contains unfinished work only. Completed checkboxes and superseded plans have been removed. Historical decisions and shipped behavior belong in Git history and `support/docs/main/`.

Closed and pruned sections/items:
- Former Home screen UX section (`P0 — Validate and refine the Home screen UX`): closed and pruned at the owner's request on 2026-12-16 (no usability study or physical device pass claimed).
- Former account approval & signup release gate (`P1 — Account approval and signup release gate`): closed and pruned on 2026-12-16; owner policy decisions are recorded in `support/docs/main/setup.md` §7, and the OAuth debug-client/device-checklist and non-team email delivery testing items were marked done at the owner's direction (not executed in this sandbox).
- Former dataset confidentiality verification section (`P1 — Dataset confidentiality verification`, policy decided 2026-12-16: `.json` dataset files only; `.webp` image assets remain bundled by design): implementation merged via PR #173 (`43ab67b`), CI/release build verified in `Worker (Main)` run `49986057728` (`v.2026.1217.1081.49986057728`), and real-device checks marked done and pruned on 2026-12-17 at the owner's confirmation (not executed in this sandbox).
- Former device verification section (`Device verification still owed`): approved-account sign-out/revocation check, patch-notes scroll restoration / timed “find Masha’s EXP build” task, and end-to-end overlay setup walkthrough all marked done and pruned on 2026-12-17 at the owner's confirmation (not executed in this sandbox).

## 1. P2 — Storage retention rollout

**State:** one-off test cleanup and offline inventory tooling exist; recurring cleanup is drafted but is not deployed. Never delete Storage objects by deleting `storage.objects` rows directly.

- [ ] Review the proposed scheduled retention job’s permissions, retirement ordering, quiet-window protection, retry behavior, audit trail, and operator recovery procedure.
- [ ] Apply the reviewed migration to a non-production environment and verify behavior against the deployed schema and Storage API, including partial failure and activation/retirement race cases.
- [ ] Decide and document rollout/rollback and who monitors pending/failed runs. Confirm that scheduled workflow permissions/environment rules allow the job to run unattended only as intended (note: PR #175 also attaches `environment: private-dataset-publish` to `release.yml` → `build`, so adding required reviewers to that environment would also pause release builds).
- [ ] Deploy the migration/job, verify a scheduled run completes, then monitor retained generations, failed/pending deletions, and staged/unregistered prefixes. Keep manual review for prefixes outside the registered-generation policy.

**Verified code/infra review notes (2026-12-16):**

- Read-only Supabase review (live project `gtevquouqrbubcimpnmn`): migration `20261215190000_dataset_retention.sql` is **not deployed** yet (latest applied migration is `20261216110352_dataset_email_confirmation_approval`); `dataset_generations` currently has 3 `committed` and 6 `retired` rows; no Supabase database branches exist (`list_branches` returned empty); GitHub environment `private-dataset-publish` has no protection rules (`protection_rules: []`, `deployment_branch_policy: null`; unattended cron runs are enabled); scheduled `Supabase` run `49832984277` passed the `pglite` and `embedded-postgres` verification step and failed the live cleanup step. All three code-level retention gaps found in the initial review were fixed in git on 2026-12-16 (append-only `dataset_gc_events` audit table, immutable `gc_completed_at` trigger + idempotent `dataset_gc_complete`, and per-candidate failure isolation in `dataset_recurring_cleanup.py` with `support/supabase/README.md` runbook), verified locally against `@electric-sql/pglite@0.6.3`, `embedded-postgres@17.12.0-beta.19`, and `test_recurring_cleanup.py`. Remaining items require a non-production Supabase branch/environment, environment protection/monitoring ownership, and live deployment approval.

## 2. Known warnings and deferred items (Batches 1–4)

Moved out of `history.md` (2026-12-17) so active warnings and deferred refactoring follow-ups live here with the rest of open work.

- [ ] **Locate and fix Compose lint warning (`ci: .github#241`):** `Modifier parameter should be the first optional parameter` appeared on PRs `#177`–`#180`, but regex scans did not locate the offending composable yet; inspect the Gradle lint XML/HTML report in CI to find and reorder the parameter.
- [ ] **Review Android manifest/SDK lint advisories (PRs `#177`–`#180`):** `enableOnBackInvokedCallback` is API 33+ while `minSdk` is `29` (`ci: .github#174`), and `targetSdk` emits a newer-version advisory (`ci: .github#152`).
- [ ] **Evaluate 7 dependency update notices (PRs `#177`–`#180`):** `io.coil-kt.coil3:coil-compose` `3.6.3` → `3.7.0`, `org.jetbrains.kotlin.plugin.serialization` `2.4.21` → `2.5.0`, `org.jetbrains.kotlin.plugin.compose` `2.4.21` → `2.5.0`, `androidx.compose:compose-bom` `2026.11.01` → `2026.12.00`, `androidx.core:core-ktx` `1.19.1` → `1.20.0`, `com.android.application` (AGP) `9.1.1` → `9.5.3`, and Gradle `9.3.1` → `9.9.4`.
- [ ] **Configure dataset-publish secrets on `private-dataset-publish`:** every post-merge `build` job on PRs `#177`–`#180` logged `SUPABASE_URL and/or SUPABASE_SECRET_KEY are not configured; skipping the dataset publish` (`build: .github#34`). Release page APK publication is unaffected.
- [ ] **Future file-size decomposition candidates (files >500 lines):** `HeroDetailScreen.kt` (739), `OverlayWidgets.kt` (679), `JsonLoader.kt` (628, trimmed in Batch 4C), `BackgroundStartSettings.kt` (627), `DatasetStore.kt` (626), `ItemDetailScreen.kt` (625), `KnowledgeBaseScreen.kt` (624), `AccessGateScreen.kt` (620, trimmed in Batch 4B), `AppComponents.kt` (600), `Models.kt` (588), `AcademyComponents.kt` (583), `DatasetSessionManager.kt` (575), `JetOverlay.kt` (574), `SettingsSubScreens.kt` (571), and `HomeSections.kt` (544, trimmed in Batch 4A).
- [ ] **On-device / emulator UI verification for PRs `#176`–`#180`:** visual rendering, spacing, and accessibility behavior were not exercised in the headless CI/authoring sandbox.

## 3. P2 — Patch Notes UI/UX overhaul plan

**Goal:** turn `PatchNotesScreen` from a monochrome text wall into a scannable, high-contrast visual changelog powered exclusively by the app's **955 bundled WebP assets** (matching Home's design system, zero remote URLs), engineered against the codebase's five core values: **Efficient**, **Future-Proof**, **Robust**, **Quality**, and **Flexible**.

### 3.1 Core values alignment

| Core value | Design decision locked into this plan | Concrete check / gate |
|---|---|---|
| **Efficient** | Commit to `LazyColumn` (stable `key` + `contentType`, `rememberLazyListState()`); precompute an immutable `PatchNotesUiState` once via `remember(data, heroesById, itemsById, liveHeroes, guides)`; hoist `collapsedKeys: Set<String>` for O(1) bulk toggle; fixed `28–48.dp` Coil image bounds (`AssetImage.kt`) | Zero regex/skill matching during scroll or filter recomposition; smooth jump via `animateScrollToItem(index)`; off-screen cards stay out of composition |
| **Future-Proof** | Tokenize change `type` on `+`/`/`/`,` instead of hardcoding pairs; replace date-bound `PatchTab.NOV01` with data-driven `PatchTabDescriptor`; add optional additive `skillIds: List<Int>` schema path on `PatchHeroChange`; extract `LaneIcon` out of `ui/widgets/` into `ui/components/`; keep `PatchNotesFormatting.kt` pure Kotlin | Unknown future combos (e.g. `REVAMP+NERF`, `ADJUST+FIX`) and future event tabs work without Kotlin edits; zero widget-layer coupling |
| **Robust** | Explicit fallback chain (`item.image` → `icons/equipment/{id}.webp` → `FallbackPortrait`); name-first, slot-fallback skill matching (omits icon on ambiguity); graceful unknown-ID / APK-vs-JSON skew handling; null-safe `normalizeLaneKey()`; soft `validate_assets.py` warning when `skillsAffected` fails to resolve | Never crashes or guesses an icon for missing/skewed data; existing `DatasetStore.kt:453-462` & `validate_assets.py:991-1015` contracts preserved |
| **Quality** | Match Home's tonal cards, hairlines, tabular numbers (`tnum`), `TouchTargetMin` (48 dp), real `Color.kt` patch tokens (`patchRevamp` = Gold), WCAG AA contrast, complete TalkBack semantics, `Locale.ROOT` formatting, `strings.xml` extraction, and focused <350-line files | Pure JVM unit tests + Robolectric narrow-phone (`w360dp`, `fontScale = 1.5f`) & state-restoration tests + `validate_assets` + `lintDebug` + on-device screenshot pass |
| **Flexible** | Declarative filter buckets derived dynamically from present tokens (zero empty dead chips); composable `PatchNotesUiState` works cleanly for `CURRENT`, `ADVANCED`, event-only tabs, compact or 40+ card season patches, and dark/light themes; reusable `LaneIcon` and `PatchBadge` primitives | Same screen handles 0-item empty states, event-only patches, mixed-type patches, and large balance drops without layout changes |

### 3.2 Verified baseline & gaps (2026-12-17)

- **Zero images rendered today** despite `PatchNotesScreen` already receiving `heroesById`, `itemsById`, `liveHeroes`, and `guides`. Bundled asset inventory verified under `app/src/main/assets/`:
  - `heroes/portraits/` (`133` WebPs) → `HeroImage()` (`AssetImage.kt`)
  - `items/portraits/` (`101` WebPs) → `ItemImage()` (`AssetImage.kt`)
  - `icons/skills/` (`590` WebPs) → `AssetIcon()` via `HeroSkill.iconPath` (`mediaIconPath("skills", skillId)`)
  - `icons/equipment/` (`181` WebPs), `icons/talents/` (`26`), `icons/spells/` (`12`), `icons/emblems/` (`7`) → `AssetIcon()`
  - `lanes/` (`5` WebPs: `exp`, `gold`, `jungle`, `mid`, `roam`) → `LaneIcon()` (currently in `ui/widgets/EnemySpellTracker.kt:156`)
  - All `10/10` heroes and `2/2` items in `app/src/main/assets/patches/latest.json` resolve to existing portrait `.webp` files (`items` also have `icons/equipment/{id}.webp`). No hero splash banners or map art are bundled.
- **Compound/visual change types render gray today:** `patchBadgeColor()` / `patchBadgeIcon()` (`PatchNotesScreen.kt`) only match `buff`, `nerf`, `revamp`, `adjust`, and `reversion`. Live data seen on device (`BUFF+NERF`, `NERF+BUFF`, `VISUAL`) falls through to `else` (flat gray `CircleInfo` icon), making mixed/visual changes look identical.
- **Real theme colors (`ui/theme/Color.kt:117-121`):** `patchBuff` = green (`SuccessDark`/`SuccessLight`), `patchNerf` = red (`ErrorDark`/`ErrorLight`), `patchRevamp` = **gold** (`Gold`/`GoldDeep`), `patchAdjust` = slate (`InkSecondary`/`#4A5568`), `patchReversion` = amber (`WarningDark`/`WarningLight`). Use these tokens — do not introduce ad-hoc hues.
- **Skill-slot naming mismatch verified in data:** for 4-skill heroes like **Popol and Kupa** (`id: 94`), `patches/latest.json` labels `"Ultimate: Popol's Surprise"`, while `heroes/skills.json` stores `Popol's Surprise` as `type: "Skill 3"` (`skillId: 9430`) and `We Are Angry!` as `type: "Ultimate"` (`skillId: 9440`). Matching must be **name-first, type-fallback**, never slot-only (with an additive `skillIds` schema path for long-term accuracy).
- **Lane key mismatch & layer boundary:** `laneAssetName()` (`EnemySpellTracker.kt:134`) expects `"EXP"`, `"JG"`, `"MID"`, `"GOLD"`, `"ROAM"` (tested by `LaneRingTest.miniAndTheCardResolveTheSameFiveEmblems`), while `Hero.lane` uses `"EXP Lane"`, `"Jungle"`, `"Mid Lane"`, `"Gold Lane"`, `"Roam"`. Screens must not depend on `ui/widgets/`; `LaneIcon` moves to `ui/components/`.
- **Date-bound tab enum & scroll container:** `PatchTab` hardcodes `CURRENT`, `ADVANCED`, and `NOV01`. The screen uses `Column` + `verticalScroll(rememberScrollState())`, which eagerly composes every card; migrating to `LazyColumn` + `rememberLazyListState()` preserves saveable scroll restoration while scaling cleanly to large season patches.
- **Header truncation, file size & inline strings:** the top bar subtitle (`Updated 2026-11-11 • Patch 2.2.23 • Season 4...`) clips on narrow phones; `PatchNotesScreen.kt` is **505 lines** (split before adding features); ~12 inline UI strings remain unextracted (`"Updated ..."`, `"Patch ..."`, `"Tap to inspect hero/item"`, `"OLDER THAN ..."`, `"CURRENT"`, `"Previous patch: ..."`, `"Skills: ..."`, `"Impact: ..."`, `"No additional change details supplied."`, `"CHANGE"`, `"NOTICE"`, `"• META"`).

### 3.3 Design principles & non-goals

- **Bundled offline art only:** never fetch remote splash art, banners, or CDN icons.
- **Portrait + accent + icon hierarchy** (not heavy full-bleed banners), staying consistent with Home's tonal card surface, hairline borders, concentric radii, tabular numbers, and `TouchTargetMin` (48 dp) hit targets.
- **No fabricated data:** if a patch references an unknown hero/item ID, an unmatched skill name, or a missing icon file, omit the icon or fall back cleanly — never guess.
- **Non-breaking schema evolution:** Phases 0–4 ship with zero required JSON changes. Optional `skillIds: List<Int>` (Phase 3) and dynamic event-tab metadata remain purely additive so older snapshots and APKs stay compatible.
- **Non-goals:** editing `AppTopBar` globally without checking all screens; breaking `DatasetStore` version/ID checks; altering navigation destinations (`AppRoute.HeroDetail` / `ItemDetail`).

### 3.4 Target layout (wireframe)

```text
┌─────────────────────────────────────────────┐
│ ↺  Patch Notes                              │
│    Patch 2.2.23 • Season 42 • Nov 11        │  ← concise, no "Season 4..." clip
├─────────────────────────────────────────────┤
│ [ Current ]  [ Advanced ]  [ Event ]        │  ← data-driven tabs (when > 1)
├─────────────────────────────────────────────┤
│ AT A GLANCE                       10H · 2I  │  ← replaces prose-only Highlights
│ Revamp   [Popol]                            │     tapping a portrait auto-expands
│ Buff     [Xavier][Lunox][Freya][Aldous]…    │     and animates scroll to card
│ Nerf     [Gloo][Masha][Atlas]               │     (status ring = primary token)
│ Items    [DHS][Dom Ice]                     │
├─────────────────────────────────────────────┤
│ (All 12) (Revamp 1) (Buff 6) (Nerf 3) …     │  ← dynamic chips (count > 0 only)
├─────────────────────────────────────────────┤
│ HERO CHANGES (10)             Collapse all  │  ← O(1) via hoisted collapsedKeys
│ ▌┌───────────────────────────────────────┐  │  ← 3dp accent bar (split if mixed)
│ ▌│ ┌────┐ Popol and Kupa             ^   │  │     48dp portrait + 16dp lane badge
│ ▌│ │img │ Marksman • A → A • META        │  │     title keeps full remaining width
│ ▌│ │  [L]└─                              │  │
│ ▌│ [↻ REVAMP]        Inspect hero >      │  │     FlowRow (wraps safely at 200% font)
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

### 3.5 Target module architecture

- **`ui/components/LaneIcon.kt`:** shared `LaneIcon`, `laneAssetName()`, and `normalizeLaneKey()` (removes screen → widget coupling; keeps `LaneRingTest` green).
- **`ui/screens/PatchNotesFormatting.kt` (pure Kotlin, zero Compose):**
  - `PatchChangeToken` / `PatchChangeKind` + **tokenized** `classifyPatchType(raw: String)` (splits on `+`, `/`, `,`).
  - `PatchTabDescriptor` builder replacing hardcoded `PatchTab.NOV01`.
  - `resolveAffectedSkills()` (optional `skillIds` → normalized name match → unambiguous slot-type fallback).
  - `formatDeltaLine()` (prefix extraction + `old → new` delta spans).
  - `buildPatchNotesUiState(data, heroesById, itemsById, liveHeroes, guides)` → immutable `PatchNotesUiState` (`heroCards`, `itemCards`, `glanceGroups`, `filterBuckets`, `metaByLane`, `coverageRows`).
- **`ui/screens/PatchNotesScreen.kt` (<350 lines):** scaffold, `remember()` UI projection, `rememberSaveable` tab/filter/`collapsedKeys`, `LazyColumn` + `rememberLazyListState()`, `animateScrollToItem` coordinator, section headers & empty states.
- **`ui/screens/PatchNotesSections.kt` (<350 lines):** `PatchCard` (with accent bar, portrait/fallback chain, skill strip, diff rows, `Impact` callout), `AtAGlanceCard`, `FilterChipRow`, `MetaByLaneCard`, `OverlayCoverageCard`.
- Update `support/docs/main/structure.md` and `support/docs/main/screens.md` §6 in the same PRs.

### 3.6 Phased implementation plan

#### Phase 0 — Pure foundation, decoupling & tokenized parsing *(no visual overhaul yet)*
- [ ] **Split `PatchNotesScreen.kt` (505 lines)** into `PatchNotesScreen.kt`, `PatchNotesSections.kt`, and pure Kotlin `PatchNotesFormatting.kt` (update `support/docs/main/structure.md`).
- [ ] **Extract `LaneIcon`, `laneAssetName()`** from `ui/widgets/EnemySpellTracker.kt` into `ui/components/LaneIcon.kt`; add `normalizeLaneKey(lane: String): String?` (`"EXP Lane"`/`"EXP"` → `"EXP"`, `"Jungle"`/`"JG"` → `"JG"`, `"Mid Lane"`/`"Mid"` → `"MID"`, `"Gold Lane"`/`"Gold"` → `"GOLD"`, `"Roam"` → `"ROAM"`, else `null`). Keep `EnemySpellTracker.kt` and `MiniSpellCluster.kt` unchanged visually and verify `LaneRingTest.miniAndTheCardResolveTheSameFiveEmblems`.
- [ ] **Implement tokenized `classifyPatchType(raw: String)`:**
  - Split `raw` on `+`, `/`, `,`, trim + lowercase (`Locale.ROOT`), deduplicate preserving order.
  - Map known tokens (`buff`, `nerf`, `revamp`, `adjust`, `reversion`, `visual`, `bugfix`/`fix`, `new`, `removed`) to semantic color/icon/filter-bucket descriptors using existing `Color.kt` tokens.
  - Unknown tokens degrade gracefully to neutral `CHANGE` (never throw, never lose original label); multi-token tags like `BUFF+NERF`, `NERF+BUFF`, `REVAMP+NERF` carry both primary and secondary visual cues automatically.
- [ ] **Replace hardcoded `PatchTab.NOV01` with `PatchTabDescriptor`** (`id`, `labelRes`/dynamic label, `isEventOnly`, `PatchData`, `eventNotes`) so future event-only or archive tabs need no enum changes.
- [ ] **Extract remaining inline UI strings** into `app/src/main/res/values/strings.xml` with `Locale.ROOT` formatting; keep existing test contracts verbatim (`"Roam Guide"`, `"Updated %1$s • Patch %2$s"`).

#### Phase 1 — State projection, `LazyColumn`, portraits & accent hierarchy
- [ ] **Precompute immutable `PatchNotesUiState`** via `remember(activeTab.data, heroesById, itemsById, liveHeroes, guides)` — zero regexes, sorting, or skill lookups during scroll or filter changes.
- [ ] **Migrate scroll container to `LazyColumn`** with `rememberLazyListState()`, stable `key`s, explicit `contentType`s, and hoisted `collapsedKeys: Set<String>` (tab-scoped, `rememberSaveable`, default empty = all expanded).
- [ ] **Add portraits with safe fallback chain on hero & item `PatchCard`s:**
  - Hero card: `48.dp` rounded `HeroImage(hero, …)` (`AppShapes.Card`, hairline border) + optional decorative `16.dp` bottom-right `LaneIcon` micro-badge (`contentDescription = null`).
  - Item card: `48.dp` rounded `ItemImage(item, …)` → fallback `icons/equipment/{itemId}.webp` (`AssetIcon`) → `FallbackPortrait` (handles live `.json` updates referencing items newer than the APK).
  - Keep title + optional 2nd metadata line (`tierChange` normalized `->` → `→`, `META`, lane/role) inside `Modifier.weight(1f)` beside the expand chevron.
- [ ] **Add `3.dp` left accent bar:** solid primary patch token for single-token tags; split top/bottom accent using primary + secondary tokens for compound tags (`BUFF+NERF`, `NERF+BUFF`, etc.).
- [ ] **Keep `FlowRow` badge + inspect link below the toggle row** (`SpaceBetween`, `Space8` trailing gap, `TouchTargetMin` height, visible expanded or collapsed).
- [ ] **Fix top bar subtitle clipping (Patch Notes only):** concise `Patch 2.2.23 • Season 42 • Nov 11` (or allow 2-line wrap scoped to `PatchNotesScreen`) after reconciling `PatchNotesScreenInputsTest.kt:75`.

#### Phase 2 — "At a Glance" quick-jump strip, bulk toggle & dynamic filter chips
- [ ] **Upgrade `Highlights` into `AtAGlanceCard`** (keeping non-entity bullet notes such as `"System: Roam gold tuning"` cleanly underneath):
  - Group hero/item portraits by bucket using `PatchNotesUiState.glanceGroups`, with `1.5.dp` status rings colored by each entry's primary token (`LazyRow` / `FlowRow`, `36.dp` portraits).
  - Tapping a portrait executes: remove key from `collapsedKeys` (auto-expand in O(1)) → `lazyListState.animateScrollToItem(indexForKey)` (including a clear TalkBack action label `"Jump to <name>"`).
- [ ] **Add `Collapse all / Expand all` action** in `HERO CHANGES (n)` header when `heroCards.size >= 3`, toggling all active keys in `collapsedKeys` in one update — works for off-screen `LazyColumn` cards.
- [ ] **Add dynamic `FilterChipRow`** built strictly from present buckets with `count > 0` (`All`, plus active token buckets + `Items`), tab-scoped via `rememberSaveable`:
  - Show a count inside each chip and a clear-filter recovery state if a switch yields 0 matches.
  - Default `All` keeps every `patch_hero_<id>` / `patch_item_<id>` present for existing tests.

#### Phase 3 — Affected skill icons, optional `skillIds` & structured diff rows
- [ ] **Implement `resolveAffectedSkills()`** in `PatchNotesFormatting.kt` with 3-tier priority:
  1. Optional additive `skillIds: List<Int>` on `PatchHeroChange` (matches `HeroSkill.skillId` directly — immune to future skill renames).
  2. Normalized skill name after `:` (handles **Popol and Kupa**: `"Ultimate: Popol's Surprise"` → `skillId: 9430`, not `9440`).
  3. Unambiguous slot `type` fallback (`Passive`, `Skill 1`, `Skill 2`, `Skill 3`, `Ultimate`) when no name hint is given; omit icon if ambiguous or missing.
- [ ] **Soft asset-validator guard (optional, additive):** add a non-fatal warning in `support/scripts/validation/validate_assets.py` when a `patch_notes.json` `skillsAffected` entry fails to match any skill in `heroes/skills.json` (catches renames before shipping).
- [ ] **Render affected skill strip inside expanded `PatchCard`:** `28.dp` `AssetIcon(skill.iconPath, …)` + short slot pill (`P`, `S1`, `S2`, `S3`, `Ult`) in a wrapping `FlowRow`, with full skill name in semantics.
- [ ] **Format diff bullets via precomputed `AnnotatedString` spans:** split leading label prefix (`Passive:`, `Stats:`), show inline `20.dp` skill icon when matched, emphasize `old → new` deltas with `fontFeatureSettings = "tnum"` (plain readable text preserved for TalkBack), and render `ch.impact` as a quiet separated callout strip.

#### Phase 4 — Lane-emblem sections, empty states & provenance polish
- [ ] **Upgrade `MetaByLaneCard`:** `20.dp` `LaneIcon` (via `normalizeLaneKey`) + lane label + `LazyRow` of tappable `36–40.dp` hero portrait chips with name & tabular win-rate pill (`onHeroClick(hero.id)`). Update `PatchNotesScreenInputsTest.kt:78` (`"Mid Lane: Injected meta hero"`) and `screens.md` §6 in the same PR.
- [ ] **Upgrade `OverlayCoverageCard`:** aligned rows with `20.dp` `LaneIcon`, `weight(1f)` role summary text, and trailing `CURRENT` / `OLDER THAN <version>` status badge.
- [ ] **Tab empty states & section rhythm:** clean empty-state card when `ADVANCED` or event tabs have no hero/item entries; optional `OTHER CHANGES` header grouping `Battlefield`, `System`, `Equipment Changes`, and `Meta Notes`; localized quiet provenance footer (`source`, `previousPatch`).

### 3.7 Edge-case & accessibility matrix

| Case | Expected behavior |
|---|---|
| Unknown `heroId` / `itemId` or APK-vs-JSON skew | Text-only card (or `FallbackPortrait`), no inspect link if missing from catalog, no crash |
| Missing portrait `.webp` | Heroes → `FallbackPortrait`; items → `icons/equipment/{id}.webp` → `FallbackPortrait` |
| Ambiguous/unmatched skill or future rename | Prefer `skillIds` when present; otherwise name-first → unambiguous slot → omit icon (never show wrong skill) |
| Unknown/compound `ch.type` (`REVAMP+NERF`, `ADJUST/FIX`, `""`) | Tokenized parser assigns semantic primary/secondary colors and filter buckets; unknown falls back to neutral `CHANGE` |
| Large season patch (40+ hero/item cards) | `LazyColumn` recycles off-screen cards; `PatchNotesUiState` parses once; bulk toggle updates `collapsedKeys` in O(1) |
| Narrow phone (`320–360 dp`) / `fontScale = 1.5–2.0×` | Portrait stays fixed `44–48.dp`; title keeps full remaining width; badge, inspect chip, skills, filters, and quick-jump strip wrap via `FlowRow`/`LazyRow` with zero letter-by-letter wrapping |
| Dark & light themes | All patch accents read exclusively from `AppTheme.colors` (`patchBuff`/`patchNerf`/`patchRevamp`/`patchAdjust`/`patchReversion`); verify AA contrast |
| TalkBack / Semantics | Toggle row stays `Role.Button` with `stateDescription` (`Expanded`/`Collapsed`); portraits & lane emblems are decorative (`contentDescription = null`) inside labeled rows; inspect chip keeps independent `Role.Button` |
| State preservation | Active tab, filter bucket, `collapsedKeys`, and `LazyListState` scroll position survive rotation and round-trips to `HeroDetail` / `ItemDetail` |

### 3.8 Testing & verification plan

- **Pure JVM unit tests (`PatchNotesFormattingTest.kt`):**
  - Tokenized `classifyPatchType`: single tokens, `BUFF+NERF`, `NERF+BUFF`, `REVAMP+NERF`, `ADJUST/FIX`, whitespace/case, unknown token, empty → `CHANGE`.
  - `resolveAffectedSkills`: optional `skillIds` priority, **Popol and Kupa** (`"Ultimate: Popol's Surprise"` → `9430`, not `9440`), **Xavier** (`"Skill 1"`, `"Ultimate"`), ambiguous/missing labels, empty `skills`.
  - `normalizeLaneKey`: all 5 catalog lane names + short codes + unknown → `null`.
  - `PatchTabDescriptor` builder (current only, current + advanced, event-only patch) and `formatDeltaLine()` (`tnum` arrow formatting preserving plain text).
- **Compose / Robolectric tests (`PatchNotesScreenInputsTest.kt` + new layout tests):**
  - Preserved contracts: `patch_tab_<id>`, `patch_hero_<id>`, `patch_hero_<id>_inspect`, `patch_item_<id>`, `patch_item_<id>_inspect`, `"Roam Guide"`, `Roam: 1 types • patch 9.8.7-build`, expand/collapse toggle, and `LazyListState` scroll restoration.
  - Narrow-phone regression (`w360dp-h800dp-xhdpi`, plus `fontScale = 1.5f`): title keeps ≥60–65% width **with** `48.dp` portrait, compound badge, and inspect chip present.
  - Bulk **Collapse all / Expand all** collapses and expands off-screen `LazyColumn` cards via `collapsedKeys`.
  - Quick-jump portrait tap removes target from `collapsedKeys` and animates scroll to it.
  - Dynamic filter chips omit zero-count buckets, filter cards cleanly, and recover empty matches.
  - Missing hero/item ID and missing portrait fallback render cleanly with zero crash.
- **Repo gates:** `python3 -m support.scripts.validation.validate_assets` (with optional soft `skillsAffected` warning in Phase 3), `python3 -m unittest support.scripts.tests.test_docs_layout`, CI green (`:app:testDebugUnitTest` + `:app:lintDebug`), post-merge hardening build, and `support/docs/main/structure.md` + `support/docs/main/screens.md` §6 kept in sync.
- **Manual device check (after each release APK):** verify `BUFF+NERF`, `VISUAL`, `NERF+BUFF`, and `REVAMP` cards on `360–412 dp`, light/dark & large font, bulk collapse/expand, quick-jump tap, **Meta heroes by lane** portrait tap, and scroll restoration across back-navigation.

## 4. Product ideas — uncommitted backlog, not delivery commitments

These items are uncommitted backlog ideas. Prioritize only after the retention rollout above; each requires its own scope, privacy/policy review, and acceptance criteria.

### Candidate next capabilities

- [ ] **Unified overlay host:** one bubble entry point and shared lifecycle for the current guide and any future widgets; preserve timers on view switching, avoid duplicate windows, retain explicit dismiss/Stop controls, and test touch-through/visibility on devices.
- [ ] **Shared match context and freshness:** stable local hero/role/guide selection across app and overlay, explicit reset and missing-ID behavior, and honest patch/source/freshness messaging. Avoid divergent copies of mutable state.
- [ ] **Manual draft companion:** editable ally/enemy slots and supported relationship data from existing IDs only; no assumed lobby detection or unsupported “best pick” score. Show missing data as missing and keep provenance visible.
- [ ] **In-game hero reference:** optional context-hero build/skill sheet within the existing overlay host, manually opened/dismissed, bounded in size, with no new bubble and no interference with game controls.
- [ ] **Personal builds:** local, editable item orders keyed by stable IDs, separate from replaceable catalogue data; preserve unresolved/removed items, support migration/deletion, and label any prices as estimates rather than live gold.
- [ ] **Practice goals and journal:** optional player-entered goals and match notes/results, clearly self-reported, local by default, editable/deletable, versioned and covered by data deletion/retention behavior.
- [ ] **Personal trends and patch watchlist:** only calculate from user-entered records, display denominators/sample size and unknown results, avoid causal or skill claims, and link changes to available patch data.
- [ ] **Automated match history, live state, highlight capture, draft detection, or build import:** research only. Do not promise or build until an authorized data source, permission model, game/platform policy review, privacy design, and technical feasibility are documented. Do not collect game credentials, scrape, modify the game client, simulate game actions, or access hidden state.
