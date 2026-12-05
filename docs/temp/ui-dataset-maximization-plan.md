# UI dataset-maximization plan — Heroes and Items

**Date:** 2026-12-05
**Branch:** `arena/f67bd1b8-repo-001` (base `c43aba4`)
**Request:** render every dataset the two Rone producers add (Heroes API: `rone-api-maximization-plan.md`; Academy API: `academy-api-maximization-plan.md`) in the UI, with deliberate sectioning and grouping so no single view overflows; the Heroes and Items screens may be merged, split, added to or trimmed for UX.
**Method:** `skills/codebase-quality-review/skill.md` — map the Python → JSON → Kotlin contract (§1), design (§2–§4), scorecard (§5), explicit exclusions (§6), record (§7).
**Constraint carried over:** every surface is absent-safe (a generation without the key renders what it rendered before); no runtime Rone calls; provenance stays visible where measured data is shown.

---

## 1. Inventory: produced key → rendered today → action

### 1.1 Heroes API (`build_hero_rankings.py`, `build_hero_enrichment.py`)

| Key | Rendered today | Action |
|---|---|---|
| `skills[].name/type/description` | **no** — `hero.skills` never had a UI | **Skills card** (Hero Detail → Overview): one block per skill, type badge (Passive / Skill 1 / Skill 2 / Ultimate), name, description |
| `skills[].cdCost` | no | chip in the Skills card ("CD: 2.5 • Energy Cost: 25") |
| `skills[].tags` | no | chips in the Skills card |
| `skills[].skillId` | no | **exclude** — upstream identifier; the slot it encodes is already shown as the type badge |
| `skillOrder` | no | Skills card footer "PRIORITY: Ultimate › Skill 1 › Skill 2" (distinct, in order; 1/2/3 = Skill 1/Skill 2/Ultimate as the producer's slot map defines) |
| `combos[]` | yes (COMBOS card) | keep |
| `winRateDelta` | yes (tile deltas) | keep |
| `matchupDataSource/Rank/Window` | yes (Counters provenance) | keep |
| `matchupDataUpdated` | no | add the date to the Counters provenance line |
| `matchupDataSourceUrl`, `matchupDataCoverage`, `counteredBySource` | not parsed | **exclude** — a URL has no in-app renderer and the attribution line already names the source; the other two are prose about the retired curated source |
| `legacyMatchup` | not parsed | **exclude** — rollback copy of the retired curated lists; the producer already falls back to curated lists wherever the measured table is empty, so showing both would double-list |
| `trendDays[]` | only as a trend arrow on grid tiles | **7-day trend card** (Hero Detail → Stats): win-rate line chart + per-day WR/PICK/BAN rows |
| `patchTrend` | arrow only | explicit "Δ +0.4 pp over N days" label on the trend card |
| `metaScore`, `adjustedScore` | no | Stats tab "META STANDING" card: label/value rows |
| `compositeRank`, `winRateRank` | no | Stats tab ("#12 of 133", "#5 by win rate"), header badge, list row label, new **Meta rank** sort |
| `lowSample` | no | "LOW SAMPLE" badge (header, Stats tab, list row) |
| `hasTrackedData` | yes (`hasLiveStats`) | keep |
| `tierSource`, `tierUpdated` | `tierUpdated` only | both on the Stats provenance line |

### 1.2 Academy API (`build_academy_assets.py`)

| Key | Rendered today | Action |
|---|---|---|
| `reference.gameVersion`, `version`, `updated` | no (only `attribution`) | Builds tab provenance footer: "Academy data 2.1.18 • updated 2026-12-05 • attribution" |
| `spells[]` name/short/description | yes (Recommended Spells, build card chip) | keep |
| `talents[]` name/description | yes (Emblem & Talents) | keep; add `tier` as a small label |
| `roles[]` name/attributes | yes (Emblem & Talents) | keep |
| `equipment[]` type/typeName/stats/passives/buildsFromId | yes (Item Detail → Equipment Data) | keep |
| `academyLanes` | yes | keep |
| `builds[]` lane/itemIds/emblem*/spell*/pickRate/winRate | yes (build cards) | keep |
| `builds[].talentIds` | no | **exclude** — upstream rune ids (`111, 122, 631`) are not the emblems table's ids (`6xxxx`), so they cannot be named; a bare id is not content |
| `durationWinRate`, `durationTotalWinRate`, `durationLane` | yes (chart) | keep |

---

## 2. Design rules

1. **The list screens stay browsing tools.** No new rows of controls; new data appears as counts on existing chips, as a sort option, as section headers inside the list, and as one short label per row.
2. **Grouping replaces stacking.** Where a sort has a natural grouping (hero tier, item category), the list layout renders section headers instead of a flat run, so a 133-row list reads as S+ / S / A / B bands.
3. **Detail screens split by question.** Hero Detail: *Overview* (what the hero does: skills, lore, combos), *Stats* (how it is performing), *Builds* (what to build), *Counters* / *Synergies* (who to pair or avoid). Item Detail: *Overview* (what it does), *Build Path* (how it is built), *Usage* (who builds it and how it performs), *Hero Links* (catalogue relationships).
4. **Provenance travels with the data.** Every measured card ends with its source line; the Academy footer carries the Academy game version and update date.
5. **Absent-safe.** A card renders only when its keys are present; an empty tab shows the shared `EmptyState`.

---

## 3. Screen structure after the change

### Heroes (list)
Search → role chips → lane chips → **tier chips with counts** ("S+ · 3") → count / clear / layout / sort row (**sort += Meta rank**) → grid (unchanged) or **list grouped by tier** when sorted by Recommended or Meta rank; list rows add a `META #12` label and a `LOW SAMPLE` tag.

### Hero Detail
Header card (portrait, name, tier, title, role • lanes • WR, meta snapshot date; badges WIN / PICK / BAN / **META #12** / **LOW SAMPLE**). Tabs:
- **Overview** — **SKILLS** (new) → HERO LORE → SPECIALTY → COMBOS
- **Stats** (new) — META STANDING (meters, ranks, scores, provenance) → 7-DAY TREND (chart, Δ label, per-day rows)
- **Builds** — POPULAR BUILDS per lane → WIN RATE BY MATCH LENGTH → RECOMMENDED SPELLS → EMBLEM & TALENTS (talent tier labels) → CORE BUILD → **Academy provenance footer**
- **Counters** — provenance (+ updated date) → WORKS AGAINST → BAD AGAINST
- **Synergies** — BEST PARTNERS

### Items (list)
Search → **category chips with counts**, first chip **"In builds"** toggle (items that appear in any measured build, with count) → count / clear / layout / sort row → grid or **list grouped by category** when sorted by Recommended.

### Item Detail
Header card. Tabs:
- **Overview** — STATS → passive → active → EQUIPMENT DATA → RELATED ITEMS
- **Build Path** — BUILD PATH → BUILDS INTO
- **Usage** (new) — MEASURED USAGE summary (builds, average WR, lanes) → BUILT BY grouped by lane (hero tiles with "#rank • lane • WR") → provenance
- **Hero Links** — HERO SYNERGIES → EFFECTIVE AGAINST → BAD AGAINST HEROES → GOOD/BAD AGAINST ITEMS

---

## 4. Code changes

| File | Change |
|---|---|
| `model/Models.kt` | `Hero.skillPriorityLabels` (pure mapping of `skillOrder` to slot labels, distinct, in order) |
| `screens/AcademyComponents.kt` | shared `TrendChart(days, patchTrend)`, `LabelValueRow(label, value)`, `ProvenanceLine(text)` |
| `screens/HeroDetailScreen.kt` | tab enum += `STATS`; Skills card; Stats tab; header badges; Builds footer; Counters date; talent tier labels |
| `screens/HeroesScreen.kt` | tier chips with counts; `HeroSort.META_RANK`; grouped list sections; row labels |
| `screens/ItemsScreen.kt` | category chips with counts; "In builds" toggle; grouped list sections |
| `screens/ItemDetailScreen.kt` | tab enum += `USAGE`; Usage tab (summary + BUILT BY by lane); BUILT BY removed from Hero Links |
| `test/.../HeroRoneEnrichmentTest.kt` | `skillPriorityLabels` cases |

New test tags: `hero_tab_stats`, `hero_skills_card`, `hero_meta_standing`, `hero_trend_chart`, `item_tab_usage`, `item_usage_summary`, `heroes_tier_chip_<tier>` (unchanged), `heroes_section_<tier>`, `items_section_<category>`, `items_in_builds_chip`.

---

## 5. Skill scorecard for this plan

- **[1. Current use] PASS** — every new surface is gated on its keys; with today's seed (one populated hero, no enrichment keys yet) the screens render as before except for tier counts and the Skills card (catalogue data that always existed).
- **[2. Continuous future use] PASS** — no new state beyond two `rememberSaveable` enums; grouping is derived, never stored.
- **[3. Contribution and reusability] PASS** — three shared components serve both detail screens; the Skills card finally gives `hero.skills` a consumer after being dead data.
- **[4. Future-proof] PASS** — the tab enums drive `when` branches exhaustively; a new dataset key is a new card, not a new layout mode.
- **[5. Flexibility and general use] PASS** — grouping is a sort-dependent presentation, not a separate screen.

Risks: five tabs on narrow phones (mitigated: `PrimaryTabRow` scrolls); Kotlin is **not compiled in this environment** — static checks only (brace balance, `!!`, imports, symbol resolution), CI `testDebugUnitTest` + lint is the gate.

---

## 6. Explicit exclusions (with reasons)

`skills[].skillId` (identifier), `legacyMatchup` (rollback copy of retired data), `matchupDataSourceUrl` / `matchupDataCoverage` / `counteredBySource` (URL or prose about the retired source; not parsed), `builds[].talentIds` (unresolvable id space). Each is a conscious "no surface" decision, not an omission.

---

## 7. Implementation record (2026-12-05)

Applied on branch `arena/f67bd1b8-repo-001`. No dataset, producer or validator change was needed — every key already reached `Models.kt`; this pass only gives each one a surface. Kotlin is **not compiled in this environment** (no JDK/Android SDK); the screens were verified statically (brace balance, `!!` sweep, duplicate/unused imports, symbol resolution against `AppIcons`/`Models.kt`, exhaustive tab `when`s, no `remember` inside a `LazyListScope`, every layout composable has its content lambda). CI's `./gradlew :app:testDebugUnitTest` + lint is the compile gate — verdict and the fixes it forced: §7.6.

### 7.1 What changed

| File | Change |
|---|---|
| `model/Models.kt` | `Hero.skillPriorityLabels` — `skillOrder` → slot labels, distinct, in order, unknown slots dropped |
| `screens/AcademyComponents.kt` | shared `TrendChart` (win-rate line over the published days + per-day WR/PICK/BAN rows + first→last Δ), `LabelValueRow`, `ProvenanceLine` |
| `screens/HeroDetailScreen.kt` | tab `STATS` added (5 tabs); `SkillsCard` at the top of Overview; META STANDING + 7-DAY TREND cards; header badges `META #n` / `LOW SAMPLE`; talent `TIER n` labels; Academy version/date footer on Builds; `matchupDataUpdated` on the Counters provenance |
| `screens/HeroesScreen.kt` | tier chips carry band sizes; `HeroSort.META_RANK`; list layout renders tier sections (`HeroListEntry.Section`/`Row`, `groupedHeroEntries`) when sorted by Recommended or Meta rank; row shows `#rank` and a low-sample tag |
| `screens/ItemsScreen.kt` | category chips carry counts; "In builds • n" toggle (`builtOnly`, counted from `AcademyData.buildsUsing`); Recommended sort is category-first; list layout renders category sections (`ItemListEntry`, `groupedItemEntries`) |
| `screens/ItemDetailScreen.kt` | tab `USAGE` added (4 tabs): MEASURED USAGE summary, BUILT BY banded by lane with per-lane averages and `HeroBuildTile` (hero + that build's win rate), provenance; BUILT BY removed from Hero Links |
| `test/.../HeroRoneEnrichmentTest.kt` | 2 tests: priority labels (order, repeats collapsed, unknown slots dropped) and the empty cases |

### 7.2 Deviations

- `ifBlank { null }`, which the task‑2 pass had introduced in four places and which never appeared in compiled code, was replaced with the codebase's `takeIf { it.isNotBlank() }` to keep the uncompiled surface on idioms already proven to build.
- A `remember` call initially sat inside the `LazyColumn { … }` scope lambda (not a composable scope); hoisted out before any verification run.

### 7.3 Verification run in this environment

```
python3 -m unittest discover -s scripts -p "test_*.py"   -> Ran 196 tests ... OK   (no Python changed)
python3 scripts/validate_assets.py                        -> All checks passed (2 warning(s))
Kotlin static sweep (5 screens + components + Models.kt)  -> braces/parens 0/0, !! 0, no duplicate or new unused imports,
                                                            every new call resolves, every tab enum has an exhaustive when
```

### 7.4 Known gaps

1. Kotlin uncompiled *locally* (as above); CI has since compiled all of it (§7.6). The riskiest constructs are the two sealed `ListEntry` hierarchies and the `key` lambdas that switch on them (stable Kotlin/Compose APIs, mirroring the existing `items(count, key = …)` idiom) and, from §7.5, the `ModalBottomSheet` + generic `FilterChipGroup` in the Heroes filter sheet and the per-hero `expandedBuilds` set on the Builds tab.
2. What the bundled seed exercises (verified key by key during the final review): META STANDING (ranks/scores/low-sample) populates for every tracked hero from the `ranking.json` rankings block; the Academy builds, duration chart and Item Usage populate for hero 122 and the three items it builds; **the task‑1 Rone enrichment keys (`skills[].skillId/cdCost/tags`, `skillOrder`, `combos`, `winRateDelta`, `trendDays`) are present in no bundled file**, because the per‑hero fetch needs network access to Rone that the authoring sandbox does not have and no captures existed for those endpoints. Until the first `update_assets` dispatch with `enrich_heroes=true` runs (after merge — the workflow inputs ship with this branch), the Skills card shows names/types/descriptions only, Counters fall back to the catalogue reasons, the Overview has no combos and the Stats tab has no 7‑DAY TREND card. Every one of those is the absent‑safe path the unit tests cover.
3. The trend chart's 40–60 % window is the same fixed scale as the duration chart; a hero whose daily win rate leaves that range is clamped at the edge rather than rescaled.

### 7.5 Post-review density pass (2026-12-05)

Review question: do the Heroes and Items screens look crowded (too many buttons, tabs or cards), and are the sizes right? Measured from the layout code (nothing renders here):

- Heroes list stacked **five** control rows above the first hero — search, role chips, tier chips, lane chips, count/Clear/Layout/Sort — about 290 dp, roughly 40 % of a phone screen. HEAD had four; the lane row was added in the Academy pass.
- Hero Detail → Builds expanded **every** measured build per lane (the API publishes up to three), so a three-lane hero stacked about 13 full cards in one scroll.
- Items list: the sort button showed the full menu label ("Price: low to high") in the count/Clear/Layout/Sort row, which wraps on a 360 dp phone. `HeroBuildTile` was 84 dp wide while every other linked tile is 68 dp.

Changes (all in the uncompiled Kotlin surface; CI is the gate):

| File | Change |
|---|---|
| `screens/HeroesScreen.kt` | the tier and lane rows move into a Material 3 bottom sheet (`HeroFiltersSheet`) opened from an **Filters** `AssistChip` that leads the single remaining chip row; the chip shows the active secondary-filter count ("Filters • 2") and is tinted when active. The sheet has TIER and LANE `FilterChipGroup`s (wrapping `FlowRow`s — band sizes kept on the tier chips), a Clear that resets both sections and a "Show N heroes" button that dismisses. Count text now `weight(1f)` + ellipsis so the row never wraps. |
| `screens/HeroDetailScreen.kt` | Builds: only each lane's most-picked build renders as a full `AcademyBuildCard`; the rest render as `CompactBuildRow` and expand in place on tap (`expandedBuilds`, keyed on lane + items, remembered per hero). Section subtitle adds "most picked first". |
| `screens/AcademyComponents.kt` | `CompactBuildRow` (rank, items as 36 dp icons in a weight(1f) scrolling row, win rate, chevron) and the non-interactive `BuildItemIcon`. |
| `screens/ItemsScreen.kt` | `ItemSort(label, shortLabel)`: the button shows the short label ("Price ↑", "Price ↓", "Build WR"), the menu keeps the full one; count text `weight(1f)` + ellipsis. |
| `screens/ItemDetailScreen.kt` | `HeroBuildTile` 84 → 68 dp (matches `LinkedHeroTile`/`LinkedItemTile`), label "WR 52.3%". |

Result: Heroes list is three rows (search, Filters + role chips, count/Clear/Layout/Sort, ≈ 190 dp); the Builds tab's worst case drops from ≈ 13 full cards to ≈ 7 (one full + two compact rows per lane). Sizes: every chip/button keeps the 48 dp `TouchTargetMin`, compact item icons are 36 dp (below the 44 dp inline tiles, above nothing interactive), everything else unchanged. All existing test tags are kept; `hero_tier_chip_*` / `hero_lane_chip_*` now exist only while the sheet is open. New tags: `heroes_filters_chip`, `heroes_filters_clear`, `heroes_filters_show`, `academy_build_<rank>_collapsed`. Verified with the same static sweep (balance 0/0, `!!` 0, no duplicate imports, every new symbol resolves, the sheet call sits in the `Column`, not a `LazyListScope`); Python untouched (196 OK).

### 7.6 CI compile record (2026-12-05)

PR #46's `ci` job was the first real compile of this branch. Three rounds, each read from the job's error annotations (the raw log is not reachable from this sandbox):

| Run | Failed at | Errors | Fix |
|---|---|---|---|
| 1 (`48f9ad4`) | `compileDebugKotlin` | `Models.kt` keyed the build-usage index by the catalogue `Item` instead of its `Int` id; `HeroesScreen.kt` `compareByDescending { it.hasLiveStats }.thenByDescending { … }` could not infer `T` through `sortedWith`'s `Comparator<in T>`; `ItemDetailScreen.kt` had `@Composable` twice on `HeroBuildTile` and none on `LinkedItemTile` (dropped when BUILT BY moved tabs) | `catalogItemFor(it)?.id`; explicit `compareByDescending<Hero>`; annotations corrected |
| 2 (`d79b264`, + §7.5 density pass) | `compileDebugKotlin` | `ModalBottomSheet` is `@ExperimentalMaterial3Api` on this BOM; `AssetImage.contentDescription` is non-null (`BuildItemIcon` passed `null`) | `@OptIn(ExperimentalMaterial3Api::class)` on `HeroFiltersSheet`; `item.name` |
| 3 (`856c861`) | `compileDebugUnitTestKotlin` | `HeroAcademyEnrichmentTest.kt` KDoc contained `academy/*.json` — Kotlin block comments nest, so that `/*` left the file unclosed; three "unnecessary safe call" warnings in `ItemDetailScreen.kt` (the compiler already smart-casts `academyEntry`) | glob spelled out; redundant `?.` dropped |
| 4 (`47d2dc0`) | — | **pass** (5m30s): `compileDebugKotlin`, `compileDebugUnitTestKotlin`, `testDebugUnitTest`, lint, `assembleDebug`; no annotations; `debug-and-reports` artifact uploaded | — |

Lesson for later uncompiled work: a `/*` inside any comment (including a path glob) nests; `sortedWith(compareByX { … }.thenByX { … })` needs the explicit type argument; `ModalBottomSheet` needs the M3 opt-in on this BOM.
