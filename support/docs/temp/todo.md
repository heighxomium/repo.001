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

**Goal:** turn `PatchNotesScreen` from a monochrome text wall into a scannable, high-contrast visual changelog powered exclusively by the app's **955 bundled WebP assets** (matching Home's design system and zero remote URLs), while fixing real screenshot issues and keeping every existing contract, `testTag`, and accessibility invariant intact.

### 3.1 Verified baseline & gaps (2026-12-17)

- **Zero images rendered today** despite `PatchNotesScreen` already receiving `heroesById`, `itemsById`, `liveHeroes`, and `guides`. Bundled asset inventory verified under `app/src/main/assets/`:
  - `heroes/portraits/` (`133` WebPs) → `HeroImage()` (`AssetImage.kt`)
  - `items/portraits/` (`101` WebPs) → `ItemImage()` (`AssetImage.kt`)
  - `icons/skills/` (`590` WebPs) → `AssetIcon()` via `HeroSkill.iconPath` (`mediaIconPath("skills", skillId)`)
  - `icons/equipment/` (`181` WebPs), `icons/talents/` (`26`), `icons/spells/` (`12`), `icons/emblems/` (`7`) → `AssetIcon()`
  - `lanes/` (`5` WebPs: `exp`, `gold`, `jungle`, `mid`, `roam`) → `LaneIcon()` (currently in `ui/widgets/EnemySpellTracker.kt:156`)
  - All `10/10` heroes and `2/2` items in `app/src/main/assets/patches/latest.json` resolve to existing portrait `.webp` files (`items` also have `icons/equipment/{id}.webp`). No hero splash banners or map art are bundled.
- **Compound/visual change types render gray today:** `patchBadgeColor()` / `patchBadgeIcon()` (`PatchNotesScreen.kt`) only match `buff`, `nerf`, `revamp`, `adjust`, and `reversion`. Live data seen on device (`BUFF+NERF`, `NERF+BUFF`, `VISUAL`) falls through to `else` (flat gray `CircleInfo` icon), making mixed/visual changes look identical.
- **Real theme colors (`ui/theme/Color.kt:117-121`):** `patchBuff` = green (`SuccessDark`/`SuccessLight`), `patchNerf` = red (`ErrorDark`/`ErrorLight`), `patchRevamp` = **gold** (`Gold`/`GoldDeep`), `patchAdjust` = slate (`InkSecondary`/`#4A5568`), `patchReversion` = amber (`WarningDark`/`WarningLight`). Use these tokens — do not introduce ad-hoc hues.
- **Skill-slot naming mismatch verified in data:** for 4-skill heroes like **Popol and Kupa** (`id: 94`), `patches/latest.json` labels `"Ultimate: Popol's Surprise"`, while `heroes/skills.json` stores `Popol's Surprise` as `type: "Skill 3"` (`skillId: 9430`) and `We Are Angry!` as `type: "Ultimate"` (`skillId: 9440`). Matching must be **name-first, type-fallback**, never slot-only.
- **Lane key mismatch & layer boundary:** `laneAssetName()` (`EnemySpellTracker.kt:134`) expects `"EXP"`, `"JG"`, `"MID"`, `"GOLD"`, `"ROAM"` (tested by `LaneRingTest.miniAndTheCardResolveTheSameFiveEmblems`), while `Hero.lane` uses `"EXP Lane"`, `"Jungle"`, `"Mid Lane"`, `"Gold Lane"`, `"Roam"`. Screens must not depend on `ui/widgets/`; `LaneIcon` should move to `ui/components/`.
- **Header truncation & file size:** the top bar subtitle (`Updated 2026-11-11 • Patch 2.2.23 • Season 4...`) clips on narrow phones; `PatchNotesScreen.kt` is already **505 lines** (split before adding features); ~12 inline UI strings remain unextracted (`"Updated ..."`, `"Patch ..."`, `"Tap to inspect hero/item"`, `"OLDER THAN ..."`, `"CURRENT"`, `"Previous patch: ..."`, `"Skills: ..."`, `"Impact: ..."`, `"No additional change details supplied."`, `"CHANGE"`, `"NOTICE"`, `"• META"`).
- **Scroll container:** currently `Column` + `verticalScroll(rememberScrollState())`, matching `support/docs/main/screens.md` §6 scroll-restoration contract. Any jump-to-card feature must preserve saveable scroll restoration.

### 3.2 Design principles & non-goals

- **Bundled offline art only:** never fetch remote splash art, banners, or CDN icons.
- **Portrait + accent + icon hierarchy** (not heavy full-bleed banners), staying consistent with Home's tonal card surface, hairline borders, concentric radii, tabular numbers, and `TouchTargetMin` (48 dp) hit targets.
- **No fabricated data:** if a patch references an unknown hero/item ID, an unmatched skill name, or a missing icon file, omit the icon or fall back to the existing clean text/placeholder tile — never guess.
- **No new JSON schema requirement:** every phase runs on the existing `patches/latest.json`, `catalog/*.json`, `heroes/skills.json`, and `guides/*/meta.json` contracts.
- **Non-goals:** editing `AppTopBar` globally without checking all screens; changing `patch_notes.json` producer output; altering navigation destinations (`AppRoute.HeroDetail` / `ItemDetail`).

### 3.3 Target layout (wireframe)

```text
┌─────────────────────────────────────────────┐
│ ↺  Patch Notes                              │
│    Patch 2.2.23 • Season 42 • Nov 11        │  ← concise, no "Season 4..." clip
├─────────────────────────────────────────────┤
│ [ Current ]  [ Advanced ]  [ Nov 01 ]       │  ← only when tabs.size > 1
├─────────────────────────────────────────────┤
│ AT A GLANCE                       10H · 2I  │  ← replaces prose-only Highlights
│ Revamp   [Popol]                            │     tapping a portrait jumps to card
│ Buff     [Xavier][Lunox][Freya][Aldous]…    │     (colored status ring per type)
│ Nerf     [Gloo][Masha][Atlas]               │
│ Items    [DHS][Dom Ice]                     │
├─────────────────────────────────────────────┤
│ (All 12) (Revamp 1) (Buff 6) (Nerf 3) …     │  ← horizontal scrollable filter chips
├─────────────────────────────────────────────┤
│ HERO CHANGES (10)                           │
│ ▌┌───────────────────────────────────────┐  │  ← 3dp left accent bar = change color
│ ▌│ ┌────┐ Popol and Kupa             ^   │  │     48dp portrait + 16dp lane badge
│ ▌│ │img │ Marksman • A → A • META        │  │     title keeps full remaining width
│ ▌│ │  [L]└─                              │  │
│ ▌│ [↻ REVAMP]        Inspect hero >      │  │     FlowRow (wraps safely at 200% font)
│ ▌│ Affected: [P] [S1] [S2] [S3]          │  │     28dp skill icons (name-first match)
│ ▌│ ─────────────────────────────────     │  │
│ ▌│ • Popol can now ride Kupa…            │  │     structured diff rows (bold old → new)
│ ▌│ • Kupa scales with Popol's level…     │  │     optional Impact callout line
│ ▌└───────────────────────────────────────┘  │
│                                             │
│ ITEM CHANGES (2)                            │  ← ItemImage + equipment-icon fallback
│ META HEROES BY LANE                         │  ← lane emblem + portrait row + WR pills
│ OVERLAY GUIDE COVERAGE                      │  ← lane emblem + role + status badge
└─────────────────────────────────────────────┘
```

### 3.4 Phased implementation plan

#### Phase 0 — Foundation, classification & clean splits *(no visual overhaul yet)*
- [ ] **Split `PatchNotesScreen.kt` (505 lines)** into focused, <350-line files in `ui/screens/` (update `support/docs/main/structure.md` in the same PR):
  - `PatchNotesScreen.kt`: screen scaffold, tabs, filter state, scroll container, section orchestration.
  - `PatchNotesSections.kt`: `PatchCard`, summary/quick-jump portrait strip, meta-by-lane portrait rows, overlay coverage card.
  - `PatchNotesFormatting.kt`: pure Kotlin helpers (change-type classifier, skill matcher, `old → new` delta splitter, lane normalizer bridge) — 100% JVM unit-testable with zero Compose setup.
- [ ] **Extract `LaneIcon` and `laneAssetName()`** out of `ui/widgets/EnemySpellTracker.kt` into `ui/components/LaneIcon.kt` (keep `EnemySpellTracker.kt` and `MiniSpellCluster.kt` calling it with zero visual change; verify `LaneRingTest.miniAndTheCardResolveTheSameFiveEmblems` still passes).
- [ ] **Add `normalizeLaneKey(lane: String): String?`** mapping `"EXP Lane"`/`"EXP"` → `"EXP"`, `"Jungle"`/`"JG"` → `"JG"`, `"Mid Lane"`/`"Mid"` → `"MID"`, `"Gold Lane"`/`"Gold"` → `"GOLD"`, `"Roam"` → `"ROAM"`; return `null` on unknown values (never guess an icon).
- [ ] **Fix compound & visual change-type parsing (`classifyPatchType(raw: String)`):**
  - Handle `"buff"`, `"nerf"`, `"revamp"`, `"adjust"`, `"reversion"`, `"visual"` (neutral-info icon, muted accent), `"bugfix"`/`"fix"`, and compound tags (`"buff+nerf"`, `"nerf+buff"` → primary + secondary color/badge metadata with split-tone or dual-icon cue so `Freya`, `Kagura`, and `Karrie` are immediately distinguishable).
  - Return a typed `PatchChangeKind` (label, primary color key, optional secondary color key, icon key, filter bucket).
  - Write pure JVM unit tests covering case variations, whitespace, empty string → `"CHANGE"`, and compound types.
- [ ] **Extract remaining inline UI strings** in `PatchNotesScreen.kt` into `app/src/main/res/values/strings.xml` using `Locale.ROOT` for any `.uppercase()` / `.lowercase()` calls; keep existing test assertions verbatim (e.g., `"Roam Guide"`, `"Updated %1$s • Patch %2$s"` format contract).

#### Phase 1 — Portraits, accent bars & header polish *(biggest visual payoff, low risk)*
- [ ] **Add portraits to hero & item `PatchCard`s:**
  - Hero card: `48.dp` rounded `HeroImage(hero, …)` (`AppShapes.Card`, subtle hairline border) beside the title/subtitle column; keep a clean optional `16.dp` lane emblem micro-badge at bottom-right (decorative, `contentDescription = null`) using the shared `LaneIcon`.
  - Item card: `48.dp` rounded `ItemImage(item, …)` with fallback to `AssetIcon(item.iconPath, …)` (`icons/equipment/{itemId}.webp`) if portrait is absent.
  - Keep title/subtitle inside `Modifier.weight(1f)` with full remaining width and the expand chevron anchored right — re-verify narrow-phone regression test (`w360dp-h800dp-xhdpi`, plus `fontScale = 1.5f`).
- [ ] **Add 2-line hero/item card metadata inside the top toggle row:**
  - Line 1: hero/item name (`titleMedium`).
  - Line 2 (only when present): compact secondary text (`tierChange` with `->` normalized to `→`, `• META` pill/tag, or hero lane/role) in `bodySmall` / `onSurfaceVariant` so names stay uncluttered.
- [ ] **Add `3.dp` left vertical accent bar** colored by `classifyPatchType(type)` (or split top/bottom accent for `BUFF+NERF` / `NERF+BUFF`, using `patchBuff` + `patchNerf`).
- [ ] **Compact top bar subtitle (Patch Notes only):** format concisely as `Patch 2.2.23 • Season 42 • Nov 11` (drop verbose `"Updated "` only after checking `PatchNotesScreenInputsTest.kt:75` — if keeping `"Updated ... • Patch ..."` contract for tests, reorder `PatchNotes` header line or allow `subtitle` max 2 lines cleanly in `PatchNotesScreen` without changing shared `AppTopBar` behavior on other screens).
- [ ] **Keep `FlowRow` badge + inspect link cleanly below the toggle row** (`SpaceBetween`, `Space8` trailing gap, `TouchTargetMin` height, visible in both expanded and collapsed states). Consider concise button label `"Hero >"` / `"Item >"` or keep `"Tap to inspect hero >"` depending on width/TalkBack clarity (verify existing tests use `testTag`, not label text!).

#### Phase 2 — "At a Glance" quick-jump portrait strip & filter chips
- [ ] **Upgrade `Highlights` into a visual "At a Glance" summary card** (falling back to bullet text for non-entity highlights like `"System: Roam gold tuning"`):
  - Group hero/item changes by bucket (`Revamp`, `Buff`, `Nerf`, `Mixed`, `Visual / Other`, `Items`), using the exact theme patch colors as `1.5.dp` status rings around `36.dp` portraits (`LazyRow` or `FlowRow`).
  - Tapping a portrait **scrolls smoothly to that card and expands it if collapsed** (also announce `"Jump to <name>"` via semantics).
  - Add a **Collapse all / Expand all** quiet text action in the `HERO CHANGES (n)` section header when `data.heroChanges.size >= 3`.
- [ ] **Scroll-to-card container decision:**
  - Option A (minimal change, preserves `screens.md` §6 word-for-word): keep `Column` + `verticalScroll(rememberScrollState())` and attach a `BringIntoViewRequester` per card key (works cleanly for typical 10–20 card patches).
  - Option B (scales better for 40+ change patches): migrate to `LazyColumn` with `rememberLazyListState()` (also saveable across rotation/navigation!) + stable `key` + `contentType` + `animateScrollToItem(index)`.
  - Decide explicitly before Phase 2 coding; Option A is lower risk for typical patch sizes, Option B is better long-term if patches grow.
- [ ] **Add filter chip row** (`All`, `Revamp`, `Buff`, `Nerf`, `Mixed`, `Visual`, `Items`) showing only buckets with count > 0, plus a count badge inside each chip:
  - Persist selected filter via `rememberSaveable` **scoped per tab** (`filterKey = tab.name`).
  - Always show `All` + clear-filter button if a filter yields 0 items (e.g., switching tabs).
  - Ensure `patch_hero_<id>` / `patch_item_<id>` remain visible under `All` (default), preserving all existing tests.

#### Phase 3 — Affected skill icon strip & structured diff formatting
- [ ] **Implement `resolveAffectedSkills(rawLabels: List<String>, skills: List<HeroSkill>): List<ResolvedSkillRef>`** in `PatchNotesFormatting.kt`:
  1. Split label on `:` if present (e.g., `"Ultimate: Popol's Surprise"` → slot hint `"Ultimate"`, name hint `"Popol's Surprise"`).
  2. **Match by normalized skill name first** (case-insensitive, punctuation/apostrophe-normalized) — solves `Popol and Kupa`'s `Skill 3` vs `Ultimate` mismatch (`skillId: 9430` vs `9440`).
  3. **Fall back to normalized slot `type`** (`Passive`, `Skill 1`, `Skill 2`, `Skill 3`, `Ultimate`) only when the name hint is absent and exactly one skill matches that `type`.
  4. Never guess if ambiguous or missing; return `skill = null` so UI renders the text label cleanly without a wrong icon.
- [ ] **Render affected skill strip inside `PatchCard`** (between the meta/action row and diff bullets, visible while expanded):
  - `28.dp` rounded `AssetIcon(skill.iconPath, …)` + tiny slot label (`P`, `S1`, `S2`, `S3`, `Ult`) inside a soft hairline pill; `FlowRow` wrapping cleanly.
  - Content description combines slot + full skill name (e.g., `"Skill 1: Infinite Extension"`).
- [ ] **Structure change bullets for fast scanning:**
  - Parse optional leading prefix (e.g., `"Passive:"`, `"Ultimate:"`, `"Stats:"`) into a compact bold label + indented body line; if the line matches a resolved hero skill, show an inline `20.dp` skill icon.
  - Highlight numeric delta arrows (`->` / `→`) with `fontFeatureSettings = "tnum"` (tabular numerals) and subtle primary/patch color emphasis via `AnnotatedString` (keep plain readable text for TalkBack!).
  - Render `ch.impact` as a quiet separated callout strip at the bottom of the card (`Impact` label + icon) rather than trailing raw text.

#### Phase 4 — Visual "Meta heroes by lane", overlay coverage & polish
- [ ] **Upgrade "Meta heroes by lane" card:**
  - Replace plain `Lane: Name 53.2%, Name 52.1%` text with one compact section per lane: `20.dp` `LaneIcon` (via `normalizeLaneKey`) + lane label, followed by a `LazyRow` / `FlowRow` of tappable `36–40.dp` hero portrait chips with name & tabular win-rate pill underneath.
  - Tapping a chip calls `onHeroClick(hero.id)`.
  - Preserve text presence / testability (note `PatchNotesScreenInputsTest.kt:78` currently asserts `"Mid Lane: Injected meta hero"` — update the test alongside the UI change only in that PR, keeping `screens.md` §6 accurate!).
- [ ] **Upgrade "Overlay guide coverage" card:**
  - Add the `20.dp` `LaneIcon` next to each role row (`Roam`, `Mid`, `Jungle`, `EXP`, `Gold`) beside the `CURRENT` / `OLDER THAN <version>` badge.
  - Make rows aligned in a crisp `Row` with `weight(1f)` text and trailing badge so status badges line up vertically across roles.
- [ ] **Polish tab edge cases & provenance footer:**
  - Ensure `ADVANCED` and `NOV01` tabs display clear empty-state cards when their hero/item lists are empty (never blank space).
  - Keep `source` / `previousPatch` footer quiet and localized; optionally group `Battlefield`, `System`, `Equipment Changes`, and `Meta Notes` under a crisp `OTHER CHANGES` section header for clearer visual rhythm.

### 3.5 Edge-case & accessibility matrix

| Case | Expected behavior |
|---|---|
| Unknown `heroId` / `itemId` (not in catalog) | Text-only card (or neutral fallback tile), no inspect link, no crash |
| Missing portrait `.webp` | `HeroImage` / `ItemImage` fallback tile; items also try `icons/equipment/{id}.webp` |
| Missing/unmatched skill in `skillsAffected` | Text-only chip or omitted icon — never show a mismatched skill icon |
| Compound/unknown `ch.type` (`BUFF+NERF`, `VISUAL`, `""`) | Distinct badge + accent styling; unknown values fall back gracefully to `CHANGE` |
| Narrow phone (`320–360 dp`) / `fontScale = 1.5–2.0×` | Portrait shrinks/stays fixed `44–48.dp`; title keeps full remaining width; badge, inspect chip, skills, and quick-jump strip wrap via `FlowRow` with zero clipping or letter-by-letter wrapping |
| Dark & light themes | All patch accents read from `AppTheme.colors` (`patchBuff`/`patchNerf`/`patchRevamp`/`patchAdjust`/`patchReversion`); verify AA contrast for pill text on tinted backgrounds |
| TalkBack / Semantics | Toggle row stays `Role.Button` with `stateDescription` (`Expanded`/`Collapsed`); portraits & lane emblems are decorative (`contentDescription = null`) inside labeled rows; inspect chip keeps independent `Role.Button` |
| State preservation | Tab, expanded card states (`expandKey`), active filter chip, and scroll position survive rotation and round-trips to `HeroDetail` / `ItemDetail` |

### 3.6 Testing & verification plan

- **Unit tests (`PatchNotesFormattingTest.kt`):**
  - `classifyPatchType` covers `buff`, `nerf`, `revamp`, `adjust`, `reversion`, `visual`, `BUFF+NERF`, `NERF+BUFF`, whitespace/case, empty → `CHANGE`.
  - `resolveAffectedSkills` verifies **Popol and Kupa** (`"Ultimate: Popol's Surprise"` → `skillId: 9430`, NOT `9440`), **Xavier** (`"Skill 1"`, `"Ultimate"`), duplicate/missing labels, and empty `skills`.
  - `normalizeLaneKey` maps all 5 catalog lane names + short codes + unknown → `null`.
  - `old → new` delta formatter preserves plain string content and handles non-numeric arrows.
- **Compose / Robolectric tests (`PatchNotesScreenInputsTest.kt` + new layout tests):**
  - Existing contracts preserved: `patch_tab_<name>`, `patch_hero_<id>`, `patch_hero_<id>_inspect`, `patch_item_<id>`, `patch_item_<id>_inspect`, `"Roam Guide"`, `Roam: 1 types • patch 9.8.7-build`, expand/collapse toggle, and scroll restoration.
  - Narrow-phone regression (`w360dp-h800dp-xhdpi`, plus `fontScale = 1.5f`): title keeps ≥60–65% width even **with** the `48.dp` portrait, compound badge, and inspect chip present.
  - Quick-jump portrait tap expands a collapsed target card and scrolls to it.
  - Filter chips narrow displayed cards and clear-filter recovers empty matches.
  - Missing hero/item ID renders without crashing and hides the inspect chip.
- **Repo gates:** `python3 -m support.scripts.validation.validate_assets`, `python3 -m unittest support.scripts.tests.test_docs_layout`, CI green (`:app:testDebugUnitTest` + `:app:lintDebug`), post-merge hardening build, and `support/docs/main/screens.md` §6 updated in the same PR.
- **Manual device check (after each release APK):** check a `BUFF+NERF`, `VISUAL`, `NERF+BUFF`, and `REVAMP` card on the phone (`360–412 dp`), test light/dark & large font, tap a quick-jump portrait, tap a hero portrait in **Meta heroes by lane**, and confirm scroll position survives back-navigation.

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
