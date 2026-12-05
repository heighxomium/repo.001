# Rone Arena Academy API — maximization plan

**Date:** 2026-12-05
**Branch:** `arena/f67bd1b8-repo-001` (base `c43aba4`)
**Scope:** the 17 `/api/academy/*` endpoints: `meta/version`, `heroes/catalog`, `roles`, `equipment`, `equipment/expanded`, `spells`, `emblems`, `ranks`, `ranks/{rank_id}`, `heroes`, `heroes/{id}/stats|lane|win-rate/timeline|builds|counters|teammates|trends`
**Method:** `skills/codebase-quality-review/skill.md` (map the Python → JSON → Kotlin contract, then the five checks). Companion to `rone-api-maximization-plan.md`, which covers the `/api/heroes*` group with the same producers and rules.
**Standing constraints carried over:** the app never calls Rone at runtime (`DatasetUpdater` → CDN mirror stays the only runtime client); every new file is produced offline, validated, committed by `release.yml`, mirrored by `sync_cdn_assets.py`, downloaded through the existing `DatasetStore` manifest, and additive/non-breaking against the shipped generation. The user explicitly allowed an overhaul of the Heroes and Items screens so the datasets have somewhere to go.

---

## 1. Where the Academy API already touches the app

Nowhere. Before this change the app carried no battle-spell, talent, emblem/role, rank-tier or measured-build data from any source: `Hero.recommendedSpells` and `recommendedEmblem` are bare name strings with no descriptions, the Heroes screen shows a tier letter and three rates, the Items screen shows price/category/tier, and rank tiers exist only as a tier letter with no explanation of the rank ladder. The Academy group is reference data plus per-hero measured builds, which is exactly the shape those screens were missing.

---

## 2. Endpoint → asset → consumer map

| # | Endpoint | Shape (verified from captured responses) | Decision | Asset | Kotlin consumer |
|---|---|---|---|---|---|
| 1 | `meta/version` | 5 `{data:{game_version}, createdAt}`; newest `2.1.18` | **consume** | `academy/reference.json` `gameVersion` | `AcademyReference.gameVersion` (the group's freshness marker: `DatasetStore` install validation requires it) |
| 2 | `heroes/catalog` | 133 `{hero_id, head, head_big, painting, hero.data{name = TITLE, roadsort[]}}` | **consume (audit only)** | — | — |
| 3 | `roles` | 7 `{emblem_id 20001..20012, emblem_title, emblem_detail.data.emblemattr (multiline), emblem_icon}` | **consume** | `reference.json` `roles[] {id, name, attributes[]}` | `AcademyRole`; Hero Detail → EMBLEM & TALENTS attributes badges; build card emblem name |
| 4 | `equipment` | 184 `{equipid, equipname, equipicon}` (roam/jungle boot variants dominate) | **consume** | `academy/equipment.json` `equipment[]` (id/name) | `AcademyEquipment`; Items/Item Detail name join |
| 5 | `equipment/expanded` | 152 `{equipid, equipname, equipskill1..7, equipskilldesc, equiptips, equiptype, equiptypename, targetequipid}` | **consume** | `equipment.json` `equipment[]` (+`type`, `typeName`, `stats[]`, `passives[]`, `buildsFromId`) | Item Detail → EQUIPMENT DATA card (type, "Upgrade of", stats, passives) |
| 6 | `spells` | 12 `{battleskillid, skillname (broken token), skillshortdesc, __data:{skillname, skilldesc}}` — read `__data` | **consume** | `reference.json` `spells[] {id, name, shortDescription, description}` | `AcademySpell`; Hero Detail → RECOMMENDED SPELLS (joined by name), build card spell chip |
| 7 | `emblems` | 26 `{giftid, gifttiers, emblemskill:{skillid, skillname, skilldesc}}` | **consume** | `reference.json` `talents[] {id, giftId, tier, name, description}` | `AcademyTalent`; Hero Detail → EMBLEM & TALENTS talent descriptions |
| 8 | `ranks` | 29 `{id, caption, data:{bigrank 1..7, bigrank_name, icon, minrank (string), minrank_name, rankid_start, rankid_end}}`; Mythic tiers 136–160 / 161–185 / 186–235 / 236–9999 (no `minrank`) | **exclude — removed on request (§11)**; was consumed until 2026-12-05 | — | — (no screen shows the ladder; shipping the table would be unused data) |
| 9 | `ranks/{rank_id}` | byte-for-byte one row of #8 | **exclude** | — | — (no field the list lacks) |
| 10 | `heroes` | plain 133-row roster | **exclude** | — | — (`catalog/heroes.json` is the roster; `/api/heroes` audit already covers parity) |
| 11 | `heroes/{id}/lane` | `roadsort[]` (1 Exp, 2 Mid, 3 Roam, 4 Jungle, 5 Gold) | **consume** | `heroes/academy.json` `academyLanes[]` | `Hero.hasLane`, Hero Detail header lane list, Heroes lane chips |
| 12 | `heroes/{id}/win-rate/timeline` | **requires** `days` + `lane`; 6 buckets `{time_min, time_max (absent for 20+), win_rate}` + `total_win_rate` | **consume** | `heroes/academy.json` `durationWinRate[] {minutesFrom, minutesTo, winRate}`, `durationTotalWinRate`, `durationLane` | `HeroDurationBucket`; Hero Detail → BUILDS tab → `DurationWinRateChart` |
| 13 | `heroes/{id}/builds?lane=` | ≤3 builds `{equipid[], build_pick_rate, build_win_rate, emblem.data, new_rune_skill[], battleskill.data.__data.skillname, skillid, runeid}`; `hero_name` is Chinese (never displayed) | **consume** | `heroes/academy.json` `builds[] {lane, itemIds, emblemId, emblemName, emblemAttributes, talentIds, spellId, spellName, pickRate, winRate}` | `HeroAcademyBuild`; Hero Detail → BUILDS tab → `AcademyBuildCard`; Items → MOST_BUILT / BUILD_WIN_RATE sorts, "Built in N builds", Item Detail → BUILT BY |
| 14 | `heroes/{id}/stats` | ~129-row ally matrix | **exclude** | — | — (`build_hero_enrichment.py --stage matchups` already publishes the measured slice) |
| 15 | `heroes/{id}/counters` | ~129-row enemy matrix | **exclude** | — | — (same) |
| 16 | `heroes/{id}/teammates` | ~129-row ally matrix | **exclude** | — | — (same; adds nothing over #14) |
| 17 | `heroes/{id}/trends` | 7 daily points | **exclude** | — | — (byte-equal to the Heroes API `/trends` already consumed) |

**Consumed: 10 of 17** (1, 3–7, 11–13 plus the catalog read by `audit`). **Excluded: 7**: `ranks` was removed on request (§11); the other six duplicate a row the app already has or add no field.

---

## 3. Non-negotiable design rules

1. **No runtime Rone client.** Everything below runs in `release.yml` on dispatch; the app only ever downloads the CDN mirror.
2. **Additive only.** New files and new keys; no shipped key is renamed, retyped or removed. A generation built before this producer ran still parses (every new key is optional in both the validator and the Kotlin loader), and a generation built after it still validates against the shipped catalogue.
3. **Id spaces stay separate.** Academy `equipid` (10002, 3573 roam boots…) is not the app's `items.json` id space, and a build's `equipid[]` mixes both. Build ids are stored as published and resolved at read time by name (`AcademyData.catalogItemFor`), falling back to the app id only when the Academy table lacks it. Nothing routes through `requireIdReferences`.
4. **Joins by name where upstream gives names.** Spells (`recommendedSpells: ["Flicker"]`) and talents (`"Weapon Master"`) join case-insensitively on the published name; the validator warns when a recommended name has no Academy row.
5. **One record per catalogue hero in the sidecar.** `DatasetStore` requires id parity for hero sidecars, so the `heroes` stage seeds bare `{"id": n}` rows for every roster hero on its first run and later runs only fill keys in. Keys are a closed set (`id, academyLanes, builds, durationWinRate, durationTotalWinRate, durationLane`) because sidecar keys overlay catalogue keys.
6. **Versions follow the existing convention.** Collection files are stamped `academy-<date>`; the hero sidecar is stamped `<catalogue patch>-academy-<date>` (read from `heroes.json`'s `version` prefix) like every other hero sidecar.
7. **Fail closed per file, never per hero.** A malformed payload aborts the stage before any write (atomic writes); an empty per-hero record set means "unpublished" and is skipped.

---

## 4. Implementation (planned and applied together, per the user's request)

### 4.1 Producer — `scripts/build_academy_assets.py`

Four stages over the shared `rone_client`/`rone_assets` halves, each independently runnable with `--fetch` or `--input-dir <captures>`, plus `--dry-run`:

| Stage | Reads | Writes |
|---|---|---|
| `reference` | `meta/version`, `roles`, `spells`, `emblems` | `academy/reference.json` — `{version, updated, schemaVersion, gameVersion, provider, sourceEndpoint, attribution, spells[], talents[], roles[]}` |
| `equipment` | `equipment` + `equipment/expanded`, joined on `equipid` | `academy/equipment.json` — `{…envelope, equipment[]}`; `stats`/`passives` are the upstream tip lines split and trimmed, `buildsFromId` from `targetequipid` when it is a positive integer |
| `heroes` | `heroes/catalog` (titles), per hero `lane`, then per lane `builds` and `win-rate/timeline?days=7&lane=` | `heroes/academy.json` — `{version, updated, provider, attribution, heroes[]}`; builds sorted by `pickRate` desc; buckets sorted by `minutesFrom`, last bucket open |
| `audit` | `heroes/catalog`, `meta/version`, per hero `lane` | nothing — logs title coverage, academy ids missing from the catalogue, lane disagreements |

Projections are pure functions over the parsed payload and unit-tested with fixtures trimmed from real captures (nested `__data` for spell names, digit-string tolerance for `targetequipid`).

### 4.2 Validator — `scripts/validate_assets.py`

The manifest/disk agreement check already covers the three new paths. New checks: envelope stamps (`academy-<date>`, `updated`, attribution), non-empty reference tables with unique positive ids and names, equipment rows with positive unique ids and a `buildsFromId` that resolves, the sidecar's closed key set and roster parity, build `lane`/`itemIds`/fractions/`spellId`/`emblemId` references, duration buckets strictly ascending with only the last open, and `durationLane` present alongside a series. Unknown build item ids and unjoined spell/talent names are warnings (they degrade to a bare name chip or no description), never failures; so is a stale `ranks` table left over from before §11 (the app never reads it).

### 4.3 Kotlin contract

| Layer | Change |
|---|---|
| `DatasetStore.kt` | `heroSidecarPaths` += `heroes/academy.json`; `academyPaths = [academy/reference.json, academy/equipment.json]`; new `DatasetFile("academy.json", "Academy", academyPaths)`; `validateDataset` branch for the group (reference tables and equipment present and id-unique) |
| `Models.kt` | `AcademySpell`, `AcademyTalent(tier)`, `AcademyRole(attributes)`, `AcademyEquipment(hasDetails, typeName, buildsFromId)`, `AcademyReference(spell()/talent()/role() lookups, isLoaded, attribution)`, `AcademyCatalogue(get, named, isLoaded, attribution)`, `HeroAcademyBuild(hasRates)`, `HeroDurationBucket(label)`, `HeroBuildUse(hero, build)`, `AcademyData(catalogItemFor, itemNameFor, buildsUsing, buildWinRate, withBuildUsage)`; `Hero` += `academyLanes`, `academyBuilds`, `durationWinRate`, `durationTotalWinRate`, `durationLane`, `hasLane`; `JsonLoader.loadAcademyReference/loadAcademyEquipment`; `GameData.academy` and `buildUsage` built in `load()` |
| `AcademyComponents.kt` (new) | `percentText`, `AcademyBuildCard(build, rank, onItemClick)`, `DurationWinRateChart(points, overallWinRate)`, `MeterRow(label, fraction, color)` |

### 4.4 Screen overhaul (allowed by the user)

- **Heroes** — sorts += `PICK_RATE`, `BAN_RATE`; lane filter chips (`hero_lane_chip_<lane>`); grid/list toggle (`heroes_layout_toggle`); list rows (`HeroListRow`) with portrait, name + `TierBadge`, role • lanes, win-rate `MeterRow`, pick/ban line; grid tiles show the win rate and a trend arrow for heroes with live stats.
- **Hero Detail** — new `BUILDS` tab between OVERVIEW and COUNTERS: per-lane "POPULAR BUILDS • lane" cards, "WIN RATE BY MATCH LENGTH" chart, RECOMMENDED SPELLS (now with Academy descriptions), EMBLEM & TALENTS (attributes + talent descriptions), CORE BUILD. Header lists every academy lane.
- **Items** — sorts += `MOST_BUILT`, `BUILD_WIN_RATE`; grid/list toggle (`items_layout_toggle`); list rows with "Built in N builds • X% WR"; tiles show "N builds".
- **Item Detail** — EQUIPMENT DATA card (type, upgrade-of, stats/passives that fill gaps in the bundled data); BUILT BY card (`LinkedHeroTile` row, "N measured builds • X% average win rate").

Every surface is absent-safe: with no `heroes/academy.json` or an unseeded record, the screens render exactly what they rendered before.

### 4.5 Pipeline — `.github/workflows/release.yml`

New `update_academy` dispatch checkbox (default on). In `update_assets`, after hero enrichment and before the post-build validation: `reference`, `equipment`, `heroes` in sequence with per-stage isolation, then `audit`. The commit step's `git add` allow-list gains `heroes/academy.json`, `academy/reference.json`, `academy/equipment.json`. `sync_cdn_assets.py` mirrors every `*.json` automatically, so no change there.

---

## 5. Request and size budget

| Stage | Requests (133 heroes, 165 lane slots) |
|---|---|
| `reference` | ≈ 5 (`meta` 1, `roles` 1, `spells` 1, `emblems` 2) |
| `equipment` | ≈ 18 (184 rows / 20 per page + 152 / 20) |
| `heroes` | ≈ 470 (`heroes/catalog` 7 + 133 lane + 165 builds + 165 timeline) |
| `audit` | ≈ 141 (`heroes/catalog` 7 + `meta` 1 + 133 lane) |
| **Total** | **≈ 635 requests ≈ 2.1 min** at the client's 5 req/s throttle (inside the published 50 / 10 s) |

Shipped seed sizes: `reference.json` 16.6 KB, `equipment.json` 5.4 KB, `heroes/academy.json` 6.6 KB (133 bare rows + one enriched hero). A fully populated sidecar is estimated at 150–250 KB (133 heroes × ≤3 builds × 3 lanes + ≤6 buckets × 3 lanes), well under `DatasetStore.MAX_FILE_BYTES` (8 MB).

---

## 6. CI gates

`python-tests` (unit + contract tests) → `update_assets` (pre-flight validate → rankings → optional enrichment → optional Academy build → post-build validate → commit) → `ci` (`validate_assets.py` again, `./gradlew :app:testDebugUnitTest`, lint, debug build) → `sync_cdn` → `build-release`. A failed Academy stage is a warning that leaves its file untouched; a failed validation is a hard stop before anything is committed.

---

## 7. Explicitly out of scope

- Rendering `stats`/`counters`/`teammates` matrices (already covered by the Heroes enrichment stage).
- A build *planner* or custom builds (P2 in `todo.md`).
- Any change to the overlay widgets.
- Upstream's Chinese `hero_name`, `caption` or icon URLs (never displayed; no new network image loads).

---

## 8. Skill scorecard for this plan

- **[1. Current use] PASS** — three new files travel the existing chain (producer → `validate_assets.py` → `release.yml` → CDN → `DatasetStore` → `Models.kt`); nothing shipped is renamed or retyped; with the seed present every screen renders, and with the files absent every new surface disappears without affecting the old one. **One contract defect was found and fixed during the review itself:** the Kotlin install validator initially keyed the (since removed, §11) `ranks` table by `id`, which its rows did not carry — a real generation would have been rejected at install.
- **[2. Continuous future use] PASS with one RISK** — per-stage isolation, atomic writes and the additive sidecar make repeated runs safe; the RISK is the ≈470-request `heroes` stage on a throttled service, mitigated by the token bucket, bounded retries and the stage being a manual-dispatch job. Each run re-fetches every hero even when nothing changed; a `If-Modified-Since`-style skip is not available upstream, so this is accepted.
- **[3. Contribution and reusability] PASS** — one producer serves four screens through one `AcademyData` façade; `AcademyComponents.kt` is the single home for build cards, the duration chart and the meter row; the reference tables are joined by two screens (Hero Detail and Items) rather than copied.
- **[4. Future-proof] PASS** — `schemaVersion` on every document, closed key sets checked by the validator, ids stored as published, names used only where upstream gives names, and no dependence on upstream's broken `skillname` token or Chinese labels. Upstream adding a spell, talent, role or equipment row needs no code change.
- **[5. Flexibility and general use] PASS** — stages are independently runnable and skippable (`--stage`, `--dry-run`, `--input-dir`); Kotlin resolution is a single function (`catalogItemFor`) that can be re-pointed if upstream ever aligns id spaces; `HeroLayout`/`ItemLayout` are enums a future layout can extend.

### Issues found while mapping the contract (all fixed in this change)

- **BLOCKER [Contract/Kotlin]** *(found and fixed, then mooted by §11)* `DatasetStore.validateDataset` ran `uniqueIds(rows, "id", …)` over `ranks`, but rank bands had no `id`; install of a real generation would have failed with "missing or invalid id". It was re-keyed by `rankIdStart`, then the whole ranks table was removed on request.
- **MAJOR [Python]** the first `heroes` run stamped a fresh sidecar `academy-<date>` even when the catalogue patch was known, breaking the `<patch>-<concern>-<date>` sidecar convention the other hero files follow. Fix: `catalogue_patch(roster)` → `<patch>-academy-<date>`; an existing file keeps its version.
- **MINOR [Python/JSON]** `heroes/academy.json` originally used `lanes` for the academy lane list; because sidecar keys overlay catalogue keys that would have silently shadowed `heroes.json`'s own `lanes`. Fix: renamed to `academyLanes` before the first seed and added a closed-key-set check so it cannot recur.
- **MINOR [Kotlin]** `HeroDetailScreen.kt` had a duplicate `AppStatusBadge` import and `HeroesScreen.kt` a now-unused `layout.width` import after the overhaul; both removed.
- **MINOR [Python]** `scripts/test_sync_cdn_assets.py` hard-coded the bundled JSON count in three places; adding three files broke it. Fix: one `bundled_json` snapshot with a comment on when to bump it.

### What is already good (do not churn)

The shared client and sidecar helpers (`positive_int` rejecting digit strings, `overlay_by_id` refusing unknown ids, `bump_updated`, `atomic_write_json`), the manifest/disk agreement check, `CapturedSource` for offline tests, the `mergedRecords` overlay, `DatasetStore`'s atomic generation switch and its per-group fallback, and the `AppCard`/`SectionHeader`/`PrimaryTabRow` screen idioms the new surfaces reuse.

---

## 9. Decisions needed before the first populated generation ships

1. **Lane chip ordering** — fixed order (EXP, Mid, Roam, Jungle, Gold) today; alphabetical or by roster count would be a one-line change.
2. **Duration chart x-axis** — buckets are upstream's (10-12 … 20+); a resampled 2-minute axis would read better on narrow screens.
3. **Unresolved talent names** — `Inspiration` and `Weapon Master` are recommended by catalogue heroes but have no Academy row (upstream spells them differently). Keep the bare name (current) or add an alias table.
4. **Build item ids** — `3007` (removed Twilight Armor) still appears in measured builds; the chip shows the Academy name via the equipment table once that table is complete, otherwise a bare id.

---

## 10. Implementation record (2026-12-05)

Applied on branch `arena/f67bd1b8-repo-001`. Python is fully tested offline (196 tests); Kotlin is written but **not compiled in this environment** (no JDK/Android SDK), so `./gradlew :app:testDebugUnitTest` in CI is the compile gate.

### 10.1 Deviations from a "plan first" reading

- The user asked for planning and implementation in one pass, so §4 describes what was built rather than what will be; §8 records the review of the result.
- The seed in the repository was built from **captured** responses (`/tmp/academy-captures/`, not persisted), not a live run: this sandbox cannot reach the Rone hosts from `bash`. It carries the full reference tables (12 spells, 26 talents, 7 roles), 23 equipment entries (the capture was trimmed to the first page of each equipment feed) and **one** enriched hero (122, Nolan: three Jungle builds and a six-bucket duration series). The release pipeline fills the rest on its first `update_academy` dispatch.
- `heroes/academy.json` ships with all 133 bare rows so install validation (id parity) passes from day one.

### 10.2 What was implemented

| Area | Files |
|---|---|
| Producer: `reference`/`equipment`/`heroes`/`audit` stages, projections, `CapturedSource`, `catalogue_patch` | `scripts/build_academy_assets.py` |
| Tests: 37 producer/CLI tests + 4 release-pipeline contract tests (every writing stage runs before validation; dispatch checkbox declared; `git add` allow-list == producer outputs; `DatasetStore.kt` lists every output) | `scripts/test_build_academy_assets.py` |
| Validator: Academy envelope, tables, equipment, sidecar key set/parity, build and duration checks; warnings for unjoined names and unknown build items | `scripts/validate_assets.py`, `scripts/test_validate_assets.py` (11 tests) |
| CDN mirror count snapshot bumped 71 → 74 with a note | `scripts/test_sync_cdn_assets.py` |
| Pipeline: `update_academy` input, Academy step with per-stage isolation, extended `git add` | `.github/workflows/release.yml` |
| Kotlin model/loader: Academy types, `Hero` fields, `AcademyData`, `GameData.academy`/`buildUsage` | `app/src/main/java/com/mlbb/plus/ui/model/Models.kt` |
| Kotlin manifest/install validation: new group, sidecar registration, `academy.json` branch | `app/src/main/java/com/mlbb/plus/ui/model/DatasetStore.kt` |
| Kotlin shared components: build card, duration chart, meter row | `app/src/main/java/com/mlbb/plus/ui/screens/AcademyComponents.kt` |
| Screens: Heroes (lane chips, sorts, layouts, trend), Hero Detail (BUILDS tab, spells/emblem descriptions), Items (sorts, layouts, build usage), Item Detail (EQUIPMENT DATA, BUILT BY) | `HeroesScreen.kt`, `HeroDetailScreen.kt`, `ItemsScreen.kt`, `ItemDetailScreen.kt` |
| Kotlin tests: 8 plain-JUnit tests for defaults, `hasLane`, `hasRates`, duration labels, reference and catalogue lookups, build resolution and usage ordering | `app/src/test/java/com/mlbb/plus/ui/model/HeroAcademyEnrichmentTest.kt` |
| Seeds: `academy/reference.json`, `academy/equipment.json`, `heroes/academy.json` | `app/src/main/assets/` |
| Docs synced | `docs/main/structure.md`, `docs/main/overview.md`, `docs/temp/readme.md` |

### 10.3 Known gaps

1. **Only one hero is populated in the shipped seed.** The reference tables are complete; builds and duration series for the other 132 heroes arrive with the first pipeline run (≈2 min).
2. **The equipment seed is partial (23 of 184).** Build item chips for ids outside those 23 fall back to the app catalogue by name, then to a bare id.
3. **Kotlin is uncompiled here.** Beyond the JUnit tests, CI's `testDebugUnitTest` + lint is the first real compile; the screens were checked statically (brace balance, `!!` sweep, import duplicates/unused, symbol resolution against `AppIcons`/`AppShapes`/`AppDimens`/`Models.kt`).
4. **Build cards show items as chips, not icons.** Academy `equipid`s have no bundled portrait; mapping them to `items/portraits/{id}.webp` needs the id join to be complete first.
5. **`academy/reference.json.gameVersion` (`2.1.18`) lags the catalogue patch (`2.2.23`).** It is upstream's own Academy version, displayed as such; it is not used for any version gate.

### 10.4 Verification run in this environment

```
python3 -m unittest discover -s scripts -p "test_*.py"   -> Ran 196 tests ... OK
python3 scripts/validate_assets.py                        -> All checks passed (2 warning(s))
                                                           kotlin manifest: 74 paths match disk
                                                           academy equipment: 23 entries
                                                           academy reference: 12 spells, 26 talents, 7 roles, game version 2.1.18
                                                           academy heroes: 1 with measured builds, 1 with duration series
                                                           WARN: 2 recommended talent names have no Academy talent: ['Inspiration', 'Weapon Master']
                                                           WARN: heroes/academy.json: 1 build item ids resolve to neither table: [3007]
python3 scripts/build_academy_assets.py --stage heroes --input-dir <captures>  -> version 2.2.23-academy-2026-12-05
```

`./gradlew :app:testDebugUnitTest` and the first `update_academy` dispatch remain the gates for the Kotlin side and for the populated generation.

---

## 11. Removal of the rank ladder (user request, 2026-12-05)

The user asked to remove `/api/academy/ranks` and `/api/academy/ranks/{rank_id}` from the app. The second was never fetched (§2 row 9); the first was consumed until this point, so the removal is end-to-end so that no unused data ships:

| Layer | Removed |
|---|---|
| Producer | `project_ranks`, `TIER_NAMES`, `RANK_ID_UNBOUNDED`, `LiveSource.ranks()`/`CapturedSource.ranks()`, the `ranks` key in `stage_reference`/`_validate_reference`, and the endpoint from the document's `sourceEndpoint` |
| Seed | `academy/reference.json` regenerated through the producer from the same captures (`academy-2026-12-05`, 12 spells / 26 talents / 7 roles) — no `ranks` key |
| Validator | the band-monotonicity checks; a stale `ranks` table now produces a warning, not a failure (the app never reads it) |
| Kotlin model | `AcademyRankTier`, `AcademyReference.ranks`, `AcademyReference.tierNames`, the loader's `ranks` parsing, and `ranks` from `isLoaded` |
| Kotlin install validation | the `ranks` branch of `DatasetStore.validateDataset` (the group now requires spells, talents, roles and equipment) |
| Kotlin UI | `RankTiersDialog` (`AcademyComponents.kt`), the Heroes screen's "• All ranks" button (`heroes_rank_tiers`) and its state |
| Tests | 3 producer projection tests and the validator's band-regression test removed; the stale-table warning has its own test; the Kotlin model test for tier labels removed |
| Docs | this section, §2/§4/§5/§8/§10 above, `docs/main/structure.md`, `docs/main/overview.md` |

Backward compatibility: a generation that still carries `ranks` parses unchanged (the loader ignores unknown keys and the install validator no longer requires the table), so nothing already downloaded can break; the file simply shrinks on the next `reference` stage run.
