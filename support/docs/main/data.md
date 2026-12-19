# Data: what the app reads

Everything the app displays comes from JSON and WebP files bundled under `app/src/main/assets/`. This page is the per-file contract: what each file contains, which keys the app reads, and what happens when a key is absent. How the files are produced and refreshed is [`pipeline.md`](pipeline.md); how they are installed at runtime is [`structure.md` §4](structure.md#4-dataset-generations).

## 1. Rules every file follows

| Rule | Where it is enforced |
|---|---|
| A file is **identified by path** and grouped in the install manifest (`DatasetStore.files`) so a download can only replace whole, validated groups. | `DatasetStore` |
| Every file carries `version` and `updated` at the top level; the Settings dataset card shows the installed version per group. | `DatasetStore.versionStatuses`, producers |
| Records are keyed by the catalogue id (`heroes[].id`, `items[].id`); sidecar files carry **only** `id` plus their own keys and are merged into the catalogue record by id. Unknown ids are skipped with a log line, never fatal. | `JsonLoader.mergedRecords`, install-time `requireIdReferences` |
| Every record a reader skips, every file it cannot read and every sidecar row that matches no catalogue id is collected into a report published with the snapshot; Settings ▸ Data status shows the summary and the first three lines. Toleration is unchanged — the report is what changed. | `DatasetDiagnostics.kt`, `GameDataRepository`, `settings_data_issue_summary` |
| The provider credit is written once and travels with the data: every generated `*attribution` field carries the prescribed sentence, and the app renders it in exactly one place — the DATA SOURCES & CREDIT block in Settings → Data status & troubleshooting — with an "API source" link on every screen that shows provider data (owner decision 2026-12-11). | `rone_assets.RONE_ATTRIBUTION`, `sync_attribution.py`, `validate_assets.py`, `settings_data_sources_credit` / `settings_data_sources_rone` / `settings_data_sources_other` / `api_source_link` |
| Published vocabularies are typed at the domain boundary while the raw string stays on the record: tier (`S+`/`S`/`A`/`B`/`C`), hero status (`live` / `advanced-server-only`), item status (`active` / `retired`), item recipe level (`Tier 1..3`). A value the producer never published is **not** coerced — it keeps its text, sorts last, and is reported. | `HeroTier.kt`, `CatalogStatus.kt`, `Models.kt` accessors |
| Optional keys are read with `opt*` and default values; a missing or malformed **optional** file yields defaults. Only `guides/<lane>/meta.json` is strict (`types` index required) and only for the lane it names. | `Models.kt` (data classes), `JsonLoader.kt` (reader), `Guides.kt` |
| Images are referenced by **file name** inside the JSON (`portrait`, `image`, `file`) and resolved to `assets/<dir>/<file>`; a missing image renders the letter fallback. | `AssetImage`, `validate_assets.py` |
| No file is fetched at runtime except from the project's authenticated Edge function, and then only as a complete, validated generation — streamed, digest-checked, and gzip-encoded only when the client asks for it. | `DatasetUpdater`, `DatasetStore`, `PrivateDatasetInstaller`, `DatasetApiClient` |

## 2. File map

Sizes and `version` strings are the bundled generation at this commit (refreshed by `update_assets` on 2026-12-07; the captured seed the tests model is smaller — see §8). "Group" is the install-manifest group the file belongs to.

| Path | Size | `version` | Records | Read by |
|---|---|---|---|---|
| `catalog/heroes.json` | 108.9 KB | `2.2.23-tier-2026-11-23` | 133 heroes (+ `patchChanges`, `equipmentPatchChanges`) | `JsonLoader.loadHeroes` (base record), `loadPatchNotes` (patch manifest: `patchChanges`, `equipmentPatchChanges`, `patchDate`, `patchName`, `season`) |
| `heroes/ranking.json` | 179.1 KB | `2.2.23-tier-2026-11-23` (updated 2026-12-07) | 133 rows + `tierSnapshot` + `rankings` block | merged into heroes; `rankings` read separately for the META STANDING card |
| `heroes/lore.json` | 129.0 KB | — | 133 | merged (`lore`, `loreSource`, `loreSourceUrl`) |
| `heroes/skills.json` | 326.8 KB | `2.2.23-tier-2026-11-23` (updated 2026-12-06) | 133 | merged (`skills[]`, `recommendedSpells`, `recommendedEmblem`) |
| `heroes/stats.json` | 33.6 KB | — | 133 | merged into `Hero.stats` (`HeroStats`: hp, hpGrowth, attack, attackGrowth, defense, magicDefense, movementSpeed, attackSpeed) — parsed, **not rendered** in the current UI |
| `heroes/build.json` | 25.8 KB | — | 133 | merged (`coreBuild`, `coreItems`) |
| `heroes/synergies.json` | 92.8 KB | `2.2.23-tier-2026-11-23` (updated 2026-12-07) | 133 | merged (`counters`, `counteredBy`, `synergies`, reasons, provenance) — one canonical spelling per relation; the legacy list names are folded in at load (§3) |
| `heroes/academy.json` | 386.1 KB | `2.2.23-academy-2026-12-05` (updated 2026-12-07) | 133 full rows | merged (`builds[]`, `durationWinRate[]`, `durationLane`, `durationTotalWinRate`, `academyLanes`) |
| `catalog/items.json` | 52.0 KB | `2.2.23-livegraph-2026-12-06` (updated 2026-12-06) | 101 items — 94 `active` + 7 `retired` blessings (+ `patchChanges`, 7 `notes`) | `JsonLoader.loadItems` (base record) |
| `items/price.json` | 13.2 KB | — | 101 | merged (`price`, `sellPrice`, `priceType`, `priceNote`) |
| `items/buildpath.json` | 43.7 KB | `2.2.23-livegraph-2026-12-06` (`buildTreeMetadata` 2026-12-06) | 101 | merged (`buildComponents[]`, `buildPath`, `buildPathIds`, `buildsInto`, `recipeTier`); **generated** by the `buildpath` stage of `build_academy_assets.py` from the live Academy `targetequipid` graph joined by `catalogId`; `buildsInto` is the exact reverse edge, `quantityVerified` gates every `×N` badge |
| `items/stats.json` | 31.3 KB | — | 101 | merged (`stats[]`, `statsDetailed[]`); numeric `value` scalars coerce to text instead of dropping the row |
| `items/description.json` | 41.8 KB | — | 101 | merged (`description`, `passive`, `active`, `lore`) |
| `items/matchup.json` | 25.8 KB | — | 101 | merged (`goodAgainst`, `badAgainst` → item↔item; `goodAgainstHeroes`, `badAgainstHeroes`, `goodWithHeroes` → item↔hero; `recommendedFor`) |
| `academy/reference.json` | 10.9 KB | `academy-2026-12-07` (gameVersion 2.1.18) | `spells` 12, `talents` 26, `roles` 7 | `AcademyData` — spell/talent descriptions, role attributes |
| `academy/equipment.json` | 112.0 KB | `academy-2026-12-07` | 184 | `AcademyData.indexEquipment` — type, builds-from, stats, passives for the EQUIPMENT DATA card; build-item ids join the catalogue by published name only |
| `patches/latest.json` | 6.5 KB | `2.2.23` (`latest: true`) | 10 hero changes | `JsonLoader.loadPatchNotes` |
| `guides/<lane>/meta.json` × 5 | — | per lane (`version`, `patch`, `updated`) | `types` index, objective timers, spell data/defaults | `GuideLoader` builds the shared `GuideFile` snapshot |
| `guides/<lane>/<type>/profile.json` | — | — | 1 per type | `GuideLoader` |
| `guides/<lane>/<type>/steps.json` | — | — | steps per type (286 total) | `GuideLoader` |
| `heroes/portraits/<slug or id>.webp` (133), `items/portraits/<id>.webp` (101), `lanes/<lane>.webp` (5), `icons/{skills,spells,talents,emblems,equipment}/` (816) | 1.3 MB + 470 KB + 78 KB + 3.2 MB | — | 224 px hero portraits (one 128 px), 128 px item icons (seven legacy 100 px), 200 px emblems, 96 px skill art, 128 px equipment art | `AssetImage` via Coil (`file:///android_asset/…`); hero portrait path = `heroes/portraits/<slug, else id>.webp`, item = `items/portraits/<id>.webp`; [`icons.md` §5](icons.md#5-lane-emblems-raster-art) |

Sidecar files (`heroes/*`, `items/*`) are the unit of refresh: a producer rewrites one sidecar, the catalogue stays the spine.

## 3. Hero record

After the merge, `JsonLoader.loadHeroes` reads these keys from each `heroes[]` record (defaults in parentheses):

| Key | Type | Used for |
|---|---|---|
| `id`, `name`, `title`, `role`, `secondaryRole` (`null`), `lane`, `lanes` (`[]`), `specialty` (`[]`), `difficulty` (5), `releaseYear` (2016) | catalogue | list tile, header, role/lane filters |
| `portrait`, `image`, `file`, `slug` | catalogue | portrait lookup (`heroes/<file>`), letter fallback |
| `description`, `tags`, `patchNotes`, `patchVersion`, `isMeta`, `isOP` | catalogue | Patch "Meta heroes by lane", badges |
| `winRate`, `pickRate`, `banRate` (0), `tier`, `tierLegacy`, `tierPatch`, `tierSource`, `tierSourceUrl`, `tierUpdated` | `ranking.json` `heroes[]` (the three source/url/updated keys arrive as `snapshotMeta` row defaults) | list rates, tier chips. `tierSource` / `tierSourceUrl` / `tierUpdated` are **parsed only** since 2026-12-11: the Stats tab shows `hero_meta_api_source` instead of the provider/scope/date line |
| `patchTrend` (0) | `ranking.json` (5 dp, derived first→last of `trendDays`) | trend arrow in the grid |
| `compositeRank`, `winRateRank`, `adjustedScore`, `score`, `lowSample` | `ranking.json` `heroes[]` (schema v2 — the rankings block's rows are merged into the snapshot rows; pre-merge generations carry them under `rankings.heroes[]` by `heroId`, which the loader still overlays) | META STANDING, "Meta rank" sort, `LOW SAMPLE` badge |
| `rankings` (block) | `ranking.json` top level | formula id, tier thresholds (`tiers`), provider, scope, `rateUnits`, `reliability`, attribution |
| `lore`, `loreSource`, `loreSourceUrl` | `lore.json` | Overview tab |
| `skills[]` {`name`, `type`, `description`} | `skills.json` | Skills card |
| `skills[]` {`skillId`, `cdCost`, `tags`}, `skillOrder`, `combos[]`, `winRateDelta`, `trendDays[]` | Rone enrichment (present in the bundled generation except `combos`/`skillOrder` — see §8) | cooldown chips, tags, priority subtitle, COMBOS, Stats tab trend chart |
| `recommendedSpells[]`, `recommendedEmblem` {…} | `skills.json` | Builds tab |
| `coreBuild[]`, `coreItems[]` | `build.json` | CORE BUILD |
| `stats` {…} | `stats.json` | parsed only |
| `counters`, `counteredBy`, `synergies` (id lists), `countersReason`, `winRateDelta` (4 dp) | `synergies.json` rows (schema v2) | Matchups tab. **One canonical spelling per relation:** `JsonLoader` folds the legacy list names into these three (`counteredBy` ← `badAgainst`; `counters` ← `goodAgainst`; `synergies` ← `goodWith` ← `bestPartners`, in that preference order), so a downloaded pre-collapse generation still resolves. `Hero` carries no field for the second spelling any more — `validate_assets.py` fails on a record storing one relation twice, and warns when the two spellings disagree |
| `matchupDataSource`, `matchupDataUpdated`, `matchupDataWindow`, `matchupDataRank`, `matchupDataRateUnits`, `counteredBySource`, `matchupDataSourceUrl`, `matchupAttribution` | `synergies.json` `matchupMeta` block (schema v2) | **Parsed only** since 2026-12-11 — the Matchups tab shows `hero_matchups_api_source` instead of the joined source line; `matchupDataSource` still gates the tab's groups. `mergedRecords` copies the block's keys onto rows as defaults (row keys win) and resolves the `{id}` in `matchupDataSourceUrl` |
| `trendUpdated`, `trendWindow`, `trendAttribution`; `tierSource`, `tierSourceUrl`, `tierUpdated` | `ranking.json` `trendMeta` / `snapshotMeta` blocks (schema v2) | Trend/patch provenance — parsed only, same row-default mechanism as `matchupMeta` |
| `builds[]` {`itemIds`, `emblemId`, `emblemName`, `emblemAttributes`, `spellId`, `spellName`, `talentIds`, `lane`, `pickRate`, `winRate`}, `durationWinRate[]`, `durationLane`, `durationTotalWinRate`, `academyLanes` | `academy.json` | POPULAR BUILDS, WIN RATE BY MATCH LENGTH, spells, emblem, talents |

`tierSnapshot` (counts, tier definitions, method, meta flag rule, patch, scope, source, url) documents how the tier column was produced; the app does not read it — tier band sizes and `isMeta` are computed from the live hero list through `hero.tierValue` (`HeroTier`/`TierBand`), which is the single owner of the prefix rule that used to be re-derived in four places. One tier value lives on each row: at every regeneration the rankings run folds its all-ranks/7-day slice (the same MLBBDex formula) over the snapshot's values (schema v2 merges the block's rows into the snapshot; pre-merge generations reached the same end state through the loader's `rankings.heroes[]` overlay), while `tierLegacy`/`tierPatch` stay snapshot-sourced. Lists, filters and the detail header read `hero.tier`; the META STANDING card reads the rank fields (`compositeRank`, `winRateRank`, `metaScore`, `adjustedScore`).

## 4. Item record

| Key | Type | Used for |
|---|---|---|
| `id`, `name`, `category`, `tier`, `status`, `tags`, `patchVersion`, `portrait`, `image`, `fandomFile`, `slug` | catalogue | list tile, category chips, detail header |
| `price`, `sellPrice`, `priceType`, `priceNote` | `price.json` | price sort and header |
| `buildPath[]` (names), `buildPathIds[]`, `buildsInto[]` | `buildpath.json` | Build Path tab tree (indented components with quantities), related items |
| `stats[]`, `statsDetailed[]` {`stat`, `value`} | `stats.json` | Overview tab |
| `description`, `passive`, `active`, `lore` | `description.json` | Overview tab |
| `goodAgainst`, `badAgainst` → `goodAgainstItemIds` / `badAgainstItemIds` | `matchup.json` | item↔item links (the JSON key and the field name differ on purpose: `counters`/`counteredBy` would have collided with the hero id space) |
| `goodAgainstHeroes`, `badAgainstHeroes`, `goodWithHeroes` | `matchup.json` | item↔hero links — Hero Links tab; the legacy `worksAgainstHeroes`/`synergiesHeroes`/`counters`/`counteredBy` item keys fold into these at load |
| `recommendedFor` | `matchup.json` | hero recommendations |
| derived: build count, average win rate, lanes | `GameDataSnapshot.academy.indexBuildUsage` (from `heroes/academy.json` builds) | "In builds" toggle, Usage tab, Most built / Build win rate sorts |

**One canonical spelling per relation (collapsed 2026-12-09).** Item rows used to carry up to eleven relation keys for three relations, and hero rows seven for three: the same list under a legacy and a canonical name. `Item` and `Hero` now have one field per relation, `JsonLoader` folds a legacy spelling into it while parsing (so a pre-collapse generation already installed on a device still resolves), and `validate_assets.py` fails on a record that stores one relation twice. `items/matchup.json` lost 500 duplicate keys and 19 KB.

Five items (1015 Sea Halberd, 2004 Glowing Wand, 2006 Winter Crown, 4002 Flask of the Oasis, 5003 Tough Boots) were the one case the collapse could not settle mechanically: their legacy `counters` key held **hero** ids that disagreed with `goodAgainstHeroes`. The direction was not in doubt — in the other 18 rows whose item-scoped `counters` held hero ids, the list was byte-identical to `goodAgainstHeroes` (and to `worksAgainstHeroes`) — only the vintage was, and in all five the two canonical spellings agreed with each other and disagreed with the legacy list. They were dropped rather than merged: a union would have re-published ids the later pass had replaced (Floryn on 1015 and Rafaela on 2004, each superseded by Yu Zhong) and would have listed Tigreal as both countered by Tough Boots and synergistic with it. The dropped ids remain in git history; 4002's `goodAgainstHeroes` is now empty, which 67 other rows already are and which the Hero Links card renders as `item_no_matchups`.

The catalogue `patchChanges` (10 entries) and `notes` blocks are **asset-only**: they describe how each sidecar file was built (`load_academy_livegraph.py`, the `buildpath` stage of `build_academy_assets.py`, the `items` stage of `build_image_assets.py`, `validate_assets.py`) and what it replaced, so that a reader of the JSON can trace a number to its producer. The Patch screen reads item changes from `patches/latest.json` instead — surfacing the same content there would duplicate the hero and equipment manifests that `catalog/heroes.json` already publishes as `patchChanges` / `equipmentPatchChanges`. Each entry must point at a path that exists: `patchChanges[8]` used to name a `support/docs/main/items_portraits.md` that was never written and now names the portrait path, the fetch stage and the validator check.

## 5. Academy tables

`academy/reference.json` — `spells[]` {`id`, `name`, `description`, `shortDescription`}, `talents[]` {`id`, `giftId`, `name`, `tier`, `description`}, `roles[]` {`id`, `name`, `attributes`}, plus `provider`, `sourceEndpoint`, `gameVersion`, `schemaVersion`, `attribution`.
`academy/equipment.json` — `equipment[]` {`id`, `name`, `type`, `typeName`, `stats`, `passives`, `buildsIntoIds[]`, `buildsFromIds[]`, `buildsFromId`, `catalogId`}; used to fill the EQUIPMENT DATA card when the catalogue row is thin. `buildsIntoIds` is the published `targetequipid` list (the items this one builds into); `buildsFromIds` is the derived reverse edge (every component it upgrades from) and `buildsFromId` its first entry (0 = leaf) — the "Upgrade of …" badge reads the list, falling back to the scalar on old generations. `catalogId` joins this row to `catalog/items.json` through the normalized name (`normalize_academy_name`, mirrored in Kotlin) plus the reviewed rename overrides in `build_academy_assets.py` (`Magic Boots`→`Magic Shoes`, `Demon Boots`→`Demon Shoes`, Floryn's Lanterns); 0 means unresolved. 89 of 101 catalogue names join on the bundled copy; the remainder are the 7 retired blessing tombstones and rows the Academy feed does not publish. The bundled copy is the full 184-entry table (version `academy-2026-12-06`); build item ids in `heroes/academy.json` resolve through this table's published name, never by numeric id across the two id spaces.

Both are read with `readAcademyJson`, which returns an empty table when the file or block is missing.

## 6. Patch notes

`patches/latest.json` (flat layout — the root *is* the Original Server block): `version`, `latest`, `date`, `server`, `season`, `title`, `summary`, `highlights[]`, `heroChanges[]` {`heroId`, `heroName`, `type`, `title`, `impact`, `changes[]`, `skillsAffected[]`, `tierChange`, `isMeta`}, `itemChanges[]` {`itemId`, `itemName`, `type`, `changes[]`}, `battlefieldChanges[]`, `systemChanges[]`, `metaNotes`, `roamGuideLink`, `source`, `previousPatch`. `loadPatchNotes` also accepts a nested `originalServer` / `advancedServer` layout and an optional `nov01` event block (`details[]`, `livePatchOnNov01`) — none of which the shipped file uses.

The Original Server block is then **overlaid with the catalogue manifest** (`catalog/heroes.json`): its `patchChanges[]` ({`id`, `hero`, `type`, `detail`}) are merged into `heroChanges` by hero id (the richer entry wins, result sorted by id), and `version` (minus a `-fixed` suffix), `patchDate`, `season`, `patchName`, `source` and `equipmentPatchChanges` replace the file's values — so the card title shows the patch date, not the snapshot refresh date.

The Patch screen has two tabs: **Original Server** (always) and **Advanced Server** (only while `PatchNotes.advancedServer.hasContent`; the shipped file has no `advancedServer` block, so the tab is absent). "Equipment Changes" comes from `equipmentPatchChanges`; "Meta heroes by lane" from live heroes with `isMeta`; "Overlay guide coverage" counts guide types per lane; `source` and `previousPatch` sit inside the collapsible "Source & notes" card at the bottom (collapsed by default). `roamGuideLink` is still parsed from JSON for backward compatibility but is no longer rendered as a card.

## 7. Guides (Home panel and overlay)

One directory per lane under `guides/` — `roam`, `jungle`, `mid`, `gold`, `exp` — with the same shape:

```
guides/<lane>/meta.json            index + lane-wide tables
guides/<lane>/<type>/profile.json  one playstyle type
guides/<lane>/<type>/steps.json    timed steps for that type
```

`meta.json` → `meta` {`game`, `title`, `version`, `patch`, `latest`, `season`, `updated`, `based_on`, `how_to_use`, `objective_timers`, `roam_mechanics`, `global_rules`, `compact_mode`, `beginner_friendly`, `adaptive_height`, `roam_types_verified`, `hero_pool_rule`, `source_audit`}, `types` (ordered ids), `blessings`, `changelog`, `objectives`, `battle_spells`.

`profile.json` → `id`, `label`, `playstyle`, `heroes[]`, `strengths[]`, `weaknesses[]`, `win_condition`, `lose_condition`, `blessing`, `blessing_id`, `blessing_alt`, `battle_spells`, `battle_spells_note`, `emblem`, `emblem_note`, `objective_templates` (plus `version`, `updated`). On Home the **Position** dropdown is the role (lane) selector and **Playstyle** selects the type; neither value is stored in the profile.

`steps.json` → `steps[]` {`phase`, `timeLabel`, `startSeconds`, `endSeconds`, `instruction`, `callout`, `description`, `decision`, `checklist[]`, `dont[]`, `vision`, `objective_contest`, `objective_trade`, `compact`}.

Lane types in the seed: **exp** bruiser, control_mage_exp, duelist, tank_exp, teamfight · **gold** burst_gold, crit, dps, early_fighter_gold, utility_gold · **jungle** assassin, fighter, mage_burst, marksman, tank · **mid** assassin_mid, burst, control, poke, sustain_push · **roam** charge, control, crowd_control, heal, initiator, support — 26 types, 286 steps.

`meta.objectives`, `meta.battle_spells`, `meta.objective_timers` and the lane-agnostic `meta.how_to_use` are **game facts and schema prose, not lane advice**: a patch that moves the Turtle cap or rewords Lord's reward changes every lane at once. All five `meta.json` files therefore carry byte-identical copies (verified 2026-12-09 against the audited roam block, which was the only lane whose notes were reconciled with patch 2.2.23 — the other four were rewritten from the stale seed, e.g. "max 3 Turtles" where the game now allows 4). `validate_assets.py` diffs those blocks across the lanes and fails on divergence; `Guides.kt`'s `turtleMax` default matches the audited block.

`GuideLoader` parses the timeline, objective templates, `meta.objective_timers` (Turtle / Lord schedule, overriding the patch-2.2.23 defaults) and battle-spell data into the same immutable `GuideFile` values used by the screens and overlay. The overlay adds the player's recorded slays. A role absent from the loaded snapshot still gets the timer, objective tracker and fallback spell tracker.

## 8. Seed vs bundled generation coverage

The captured seed (the generation the Python tests model) is a snapshot, not a full extraction. The bundled generation was refreshed by `update_assets` on 2026-12-07 and carries the full enrichment for every hero:

| Surface | Captured seed | Bundled generation (2026-12-07) |
|---|---|---|
| META STANDING (`rankings.heroes[]`) | every tracked hero (133) | every tracked hero (133) |
| Tier / win / pick / ban columns | every hero | every hero |
| Academy builds, duration chart, item usage | hero 122 and its three build items only | every hero (133) |
| Rone enrichment (`winRateDelta`, `trendDays`) | **absent** — the keys default, the cards degrade (see §9) | every hero (133) |
| Rone enrichment (`skills[].skillId/cdCost/tags`, `skillOrder`, `combos`) | **absent** | **present** — `combos` on 132 of 133 heroes, `skillOrder` on 126, `skillId` on 509 of 537 skills (written by the 2026-12-06 enrichment run) |
| Lore, base stats, core build, synergies | every hero | every hero |
| Guides | all five lanes, 26 types | all five lanes, 26 types |

A fresh install therefore shows the full list, tiers, META STANDING, POPULAR BUILDS, COMBOS and trend charts for every hero; one hero has no recorded combos, seven no recorded skill order, and 28 individual skills carry no `skillId`, so those cells fall back to the absent-safe rendering below rather than an empty card. The captured seed still lacks all of it, which is why the producer tests assert on the seed and the bundled generation is checked by `validate_assets.py` ([`pipeline.md`](pipeline.md)).

## 9. Known limits

- **Fixed chart window.** `TrendChart` and `DurationWinRateChart` always draw 40–60 % on the y axis; a point outside clamps at the edge rather than rescaling.
- **Absent-safe enrichment.** Without the Rone keys the Skills card shows name/type/description only (no cooldown chip, no tags, no priority line), COMBOS is hidden, and the Stats tab has no 7-day chart.
- **One-hero Academy seed.** Item "built by n builds" is computed only from measured builds in `heroes/academy.json`; in the captured seed that is hero 122's builds (the bundled generation has all 133).
- **Low-sample rows.** `lowSample` (pick rate below 0.3 %, or the pick adjustment moves win rate by ≥ 2 points) flags the row and sorts it after reliable rows in its tier instead of hiding it.
- **Credit placement is deliberate, not decorative.** The app names its providers in one place — the DATA SOURCES & CREDIT block at the end of Settings → Data status & troubleshooting — and the 13 `ApiSourceLink` call sites point at it: Heroes above its results in both layouts, Home only when a pick chip has actually fallen back to a tier, Hero Detail's COMBOS / skills / META STANDING / measured rates / 7-day trend / builds / emblem / Academy footer / Matchups cards, and Item Detail's EQUIPMENT DATA and MEASURED USAGE tabs. The owner chose the single block over repeating the sentence on every surface on 2026-12-11; [`links.md`](links.md) §4 records the wording, the departure from the provider's "visible credit wherever its data is shown" clause, and the gate that keeps it single-source. The one inline credit that stays is `source_fandom` under a hero's lore, which CC BY-SA wants next to the reused text.
- **`heroes/stats.json`** is parsed into `HeroStats` but no screen renders base stats.
- **Unpublished values stay visible, never invented.** A tier label outside `S+`/`S`/`A`/`B`/`C` renders its own text, sorts after C and lands in `TierBand.UNPUBLISHED`; an item whose status is neither `active` nor `retired` is treated as *not* available; a hero whose status is unrecognised stays live (the documented rule is "everything except `advanced-server-only`") and is flagged `UNRECOGNISED`. None of these occurs in the validated bundled generation, which reports zero diagnostics issues.

## 10. Changing a file

Additive keys with defaults only; bump `version`/`updated`; keep ids stable; update the producer, `validate_assets.py`, `DatasetStore` validation when the key becomes required, and the tables above. The full checklist is in [`structure.md` §7](structure.md#7-change-impact-guide).

## 11. Media datasets (icons)

Bundled icons are **optional everywhere**: `icons/manifest.json` exists only after the image task (`release.yml` → `assets` → `update_datasets` → `support/scripts/datasets/build_image_assets.py`) first runs, and an unbuilt generation simply renders the app's tinted-tile fallback. The datasets carry only ids; each model derives its icon path from the id (Kotlin `mediaIconPath`, `MediaIconConventionTest`):

| Family | Id source | Bundled path |
|---|---|---|
| Skill icons | `heroes/skills.json` `skills[].skillId` | `icons/skills/{skillId}.webp` |
| Spell icons | `academy/reference.json` `spells[].id` | `icons/spells/{id}.webp` |
| Talent icons | `academy/reference.json` `talents[].id` | `icons/talents/{id}.webp` |
| Emblem-set icons | `academy/reference.json` `roles[].id` | `icons/emblems/{id}.webp` |
| Equipment icons (Academy id space) | `academy/equipment.json` `equipment[].id` | `icons/equipment/{id}.webp` |
| Item portraits (catalogue id space) | `catalog/items.json` `items[].id`, joined through `equipment[].catalogId` only | `items/portraits/{catalogId}.webp` |
| Default hero wallpapers | `GET /api/heroes/{id}/wallpapers` (`skinid == "skin00"`, single-hero only, excluding `"/"` shared banner) | `heroes/wallpapers/{heroId}.webp` |

`icons/manifest.json` (schemaVersion 1) records per file `sha256`, `bytes`, `width`, `height`, `source` and `fetchedAt` under `families.{skills,spells,talents,emblems,equipment,items,wallpapers}`. The two equipment families are deliberately separate: the Academy and catalogue id spaces collide numerically (Academy `2008` is Corrosion Scythe, catalogue `2008` is Ice Queen Wand), so `items/portraits/` is written **only** under a verified `catalogId` — never a raw `equipid`. Default hero wallpapers are requested through `wsrv.nl` as aspect-preserving landscape WebP (`w=960&output=webp&q=78`) so the Heroes list rows and Patch Notes hero cards stay crisp without bundling full-resolution skin galleries. Identical content is never rewritten (content-hash skip). `validate_assets.py` fails on manifest drift or unclaimed files under `icons/` / `heroes/wallpapers/` (items/portraits orphans only warn — the original set is curated), and warns on referenced media the fetch never delivered. Provenance and policy: the icons and wallpapers are Moonton artwork proxied through the Rone API's image URLs — same non-commercial fan posture as the portraits (the repository LICENSE excludes visual assets).
