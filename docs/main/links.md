# Links, data providers and provenance

Everything the project points at: the services the data comes from (and the terms that come with them), the platform documentation the code relies on, and the project's own documents. Per-field provenance of the bundled data is in §7.

## 1. Maintenance rules

- A link is added here when it explains something the code does or names a source the data came from; a link is removed when the code or data stops using it.
- Provider terms (rate limits, attribution wording, licence) are copied from the provider's own repository/README at the revision named, with the date checked. Re-check on every contract change, not on every data refresh.
- Dated snapshots, audits and plans do not live here — they go to [`../temp/`](../temp/readme.md).
- Internal links are relative Markdown links; the heading `#7-provenance-and-methodology` is referenced from other pages and must keep its number.

## 2. Data providers

| Provider | Where | Used for | Terms / licence |
|---|---|---|---|
| **Rone Arena API** (`ridwaanhall/rone-arena-api`, API 1.9.7, revision `9fa5a03` of 2026-12-03) | primary `https://arena.fastapicloud.dev/api`, mirror `https://arena.rone.dev/api`; no key | measured win/pick/ban rates and the `rankings` block, per-hero skills / combos / matchups / trends, Academy tables (spells, talents, roles, equipment, builds, win rate by match length) | source BSD-3-Clause; service free for **non-commercial community projects with visible attribution**; **written permission for advertising or commercial use**; 50 requests / 10 s; ~300 s public cache; 503 failover to the mirror. Recorded 2026-12-04 in `../temp/hero-ranking-source-audit.md` |
| **MLBBDex** tier list (`https://mlbbdex.com/en/tier-list`) | editorial site | the tier snapshot (patch 2.2.23, updated 2026-11-23, all ranks / all lanes) in `heroes/ranking.json` → `tierSnapshot` and per-hero `tier` / `tierSource` / `tierUpdated` | editorial aggregation; refresh per patch |
| **achedon12/mlbb-tier-list** formula | community repository | the deterministic scoring the `rankings` block applies (`formulaId` `achedon12-mlbb-tier-list-v1`) | documented method, recomputed locally by `scripts/build_hero_rankings.py` |
| **MLBB Meta Analyser** (`lnsdeep/MLBB-Meta-Analyser`, CSV export) | independent third-party project (Moonton GMS-derived, daily) | primary source of the catalogue matchup lists (`counters`, `synergies` / `bestPartners`, reverse-indexed `counteredBy`) | observational data; snapshot 2026-11-21, all ranks / 1 day |
| **MLBBHub** counter picker (`https://mlbbhub.com/counter`) | community site | direct `counteredBy` fallback for the 43 heroes with fewer than three reverse edges | secondary source; pages updated 2026-11-17…20 |
| MLBB.gg, MLBBMeta, MLCounters, MLBB Guides | community sites | secondary cross-checks only — no values imported from them | — |
| **Fandom — Mobile Legends Equipment wiki** (`https://mobile-legends.fandom.com/wiki/Equipment`) | wiki | the 99-item catalogue (`items.json.source`, `fandomFile` artwork references), build tree | fan-maintained; collected 2026-11-21/26 |
| **achedon12/mlbb** lane visuals (`public/visuels/lanes`, commit `4c4b50b`) | community repository | the five lane emblems `assets/lanes/*.webp`, enhanced to 200 px ([`icons.md` §5](icons.md#5-lane-emblems-raster-art)) | game-derived fan art |
| Mobile Legends: Bang Bang — `https://www.mobilelegends.com/`, Play listing `com.mobile.legends` | official | reference only | — |

## 3. Rone Arena API endpoint map

Consumed **only** by `scripts/` producers at build time ([`pipeline.md`](pipeline.md)); the app never calls Rone.

| Group | Endpoint | Producer stage | Output |
|---|---|---|---|
| Heroes | `GET /api/heroes/rank` (all ranks, 7 days) | `build_hero_rankings.py` | `heroes/ranking.json` → `rankings` |
| Heroes | `/api/heroes/{id}`, `/api/heroes/{id}/skill-combos` | `build_hero_enrichment.py --stage detail` | `heroes/skills.json` (`skills[].skillId/cdCost/tags`, `skillOrder`, `combos`) |
| Heroes | `/api/heroes/{id}/stats`, `/api/heroes/{id}/counters` | `--stage matchups` | `heroes/synergies.json` (measured `counters` / `counteredBy` / `synergies`, `winRateDelta`, provenance) |
| Heroes | `/api/heroes/{id}/trends` | `--stage trends` | `heroes/ranking.json` rows (`trendDays`, `patchTrend`) |
| Heroes | `/api/heroes`, `/api/heroes/positions`, `/api/heroes/{id}/relations` | `--stage audit` and validator cross-checks | nothing written |
| Heroes — **not used** | `/api/heroes/{id}/compatibility` (byte-identical to `stats`) | — | — |
| Academy | `/api/academy/meta/version`, `/roles`, `/spells`, `/emblems` | `build_academy_assets.py --stage reference` | `academy/reference.json` |
| Academy | `/api/academy/equipment`, `/api/academy/equipment/expanded` | `--stage equipment` | `academy/equipment.json` |
| Academy | `/api/academy/heroes/{id}/lane`, `/heroes/{id}/builds?lane=`, `/heroes/{id}/win-rate/timeline` | `--stage heroes` | `heroes/academy.json` |
| Academy | `/api/academy/heroes/catalog` | `--stage audit` | nothing written |
| Academy — **not used** | `/api/academy/heroes`, `/heroes/{id}/stats`, `/counters`, `/teammates`, `/trends` (duplicate the Heroes list endpoints) | — | — |
| Academy — **excluded** | `/api/academy/ranks`, `/ranks/{rank_id}` | removed from the app on request; the validator refuses a leftover file | — |

Ten of the seventeen Academy endpoints and the Heroes set above are consumed. Academy `equipid`s are a different id space from `items.json`, so build items are resolved by published name in Kotlin, never by catalogue id.

## 4. Attribution obligations

- **Rone Arena API** requires the visible line *"Statistics provided by Rone Arena API (arena.rone.dev)."* wherever its statistics are shown. The app prints it on Hero Detail through `ProvenanceLine` (Stats / Builds cards); the Heroes list rates and the Settings dataset card do not carry it yet — recorded as an open item in [`../temp/history.md`](../temp/history.md).
- MLBB Plus is distributed free of charge and without ads, which keeps it inside Rone's non-commercial terms; adding advertising or paid features needs Rone's written permission first.
- Tabler Icons (MIT) need no attribution ([`icons.md` §7](icons.md#7-license)). RootBeer (Apache-2.0) and the other libraries keep their notices in the dependency graph; no notice screen exists.
- "Mobile Legends: Bang Bang" and the game art belong to Moonton; the lane tags were reconciled against the Mobile Legends Wiki (CC BY-SA), recorded in `catalog/heroes.json` → `laneSource`. The repository `readme.md` states that MLBB Plus is an independent fan project not affiliated with Moonton; there is no in-app disclaimer.

## 5. Platform and library references

| Topic | Reference |
|---|---|
| Overlay permission and windows | `Settings.ACTION_MANAGE_OVERLAY_PERMISSION` — <https://developer.android.com/reference/android/provider/Settings#ACTION_MANAGE_OVERLAY_PERMISSION>; `SYSTEM_ALERT_WINDOW` — <https://developer.android.com/reference/android/Manifest.permission#SYSTEM_ALERT_WINDOW> |
| Foreground services (`specialUse`) | <https://developer.android.com/develop/background-work/services/fgs/service-types>, <https://developer.android.com/develop/background-work/services/fgs> |
| Notifications / channels | <https://developer.android.com/develop/ui/views/notifications> |
| Jetpack Compose (Material 3, state, side-effects, accessibility) | <https://developer.android.com/develop/ui/compose/documentation>, <https://developer.android.com/develop/ui/compose/state>, <https://developer.android.com/develop/ui/compose/side-effects>, <https://developer.android.com/develop/ui/compose/accessibility> |
| Navigation Compose (typed routes) | <https://developer.android.com/guide/navigation/design> → *Navigation Compose*; typed `NavHost` / `hasRoute` |
| Coil 3 (asset images) | <https://coil-kt.github.io/coil/> |
| Gradle version catalogs / AGP release notes | <https://docs.gradle.org/current/userguide/version-catalogs.html>, <https://developer.android.com/build/releases/gradle-plugin> |
| Kotlin (null safety, collections) | <https://kotlinlang.org/docs/null-safety.html>, <https://kotlinlang.org/docs/collections-overview.html> |
| Tabler Icons / tabler-icons-kmp | <https://tabler.io/icons>, <https://github.com/devseyfarth/tabler-icons-kmp> |
| RootBeer | <https://github.com/scottyab/rootbeer> |
| Hardening options research | [`../temp/hardening-options.md`](../temp/hardening-options.md) |

## 6. Project documentation map

| Document | Content |
|---|---|
| [`../readme.md`](../readme.md) | the shelf: what is where |
| [`readme.md`](readme.md) | reading order and conventions for `docs/main/` |
| [`overview.md`](overview.md) | what the app is, capabilities, stack, quality gates |
| [`screens.md`](screens.md) | every screen, the overlay pieces, test tags, tokens |
| [`structure.md`](structure.md) | repository map, startup, generations, change-impact |
| [`data.md`](data.md) | per-file data contract, seed coverage, limits |
| [`pipeline.md`](pipeline.md) | producers, validator, workflows, CDN mirror, in-app update, provider terms |
| [`setup.md`](setup.md) | requirements, build, signing, verify, device permissions |
| [`hardening.md`](hardening.md) | lane table, applied lanes, release checklist |
| [`icons.md`](icons.md) | Tabler registry, lane emblems, launcher icon, licence |
| `links.md` | this page |
| [`../temp/readme.md`](../temp/readme.md) | dated plans, audits, history and options |

## 7. Provenance and methodology

Current bundled snapshot (2026-12-05). Field definitions are in [`data.md`](data.md#3-hero-record); the dated audit tables are in [`../temp/history.md`](../temp/history.md).

| Data | Source and method | Scope / window | Recorded in |
|---|---|---|---|
| Hero roster, roles, lanes, specialties, lore references | catalogue (`catalog/heroes.json`) + `heroes/lore.json`; lanes reconciled to the Mobile Legends Wiki (CC BY-SA) | patch 2.2.23, Original Server | `version`, `source`, `laneSource`, per-hero `loreSource` / `loreSourceUrl` |
| Tier column | **MLBBDex** editorial tier list, recomputed with the published method (win + 0.25 × ban) | patch 2.2.23, all ranks / all lanes, updated 2026-11-23; S+ 18 / S 16 / A 32 / B 46 / C 21 | `heroes/ranking.json` → `tierSnapshot`, per-hero `tierSource` / `tierSourceUrl` / `tierUpdated`; `isMeta` = tier S+ |
| Measured win / pick / ban, `compositeRank`, `winRateRank`, `lowSample` | **Rone** `heroes/rank` → achedon12 formula ([`pipeline.md` §6](pipeline.md#6-ranking-block)) | all ranks, trailing 7 days, generated 2026-12-05 | `heroes/ranking.json` → `rankings` (`provider`, `sourceEndpoint`, `formulaId`, `calculatorVersion`, `rateUnits`, `reliability`, `attribution`, `generatedAt`) |
| Catalogue matchups (`counters`, `synergies` / `bestPartners`, reverse-indexed `counteredBy`) | **MLBB Meta Analyser** CSV export; **MLBBHub** fallback for 43 heroes (< 3 reverse edges) | all ranks / past 1 day, 2026-11-21; fallback pages 2026-11-17…20; re-verified 2026-11-27 | `heroes/synergies.json` → `matchupData`, `matchupDataset`, per-hero `matchupDataSource(Url)`, `matchupDataRank`, `matchupDataWindow`, `matchupDataUpdated`, `counteredBySource` / `counteredByUpdated` |
| Measured matchup deltas (`winRateDelta`), skills metadata, combos, 7-day trends | **Rone** Heroes API (`detail`, `matchups`, `trends` stages) | all ranks; `generatedAt` per block | additive keys in `heroes/skills.json`, `heroes/synergies.json`, `heroes/ranking.json` |
| Academy tables, per-hero builds, win rate by match length | **Rone** Academy API (10 endpoints, §3) | game version recorded per file | `academy/reference.json`, `academy/equipment.json`, `heroes/academy.json` (`provider`, `sourceEndpoint`, `generatedAt`, `attribution`) |
| Item catalogue and build tree | **Fandom Equipment wiki**; `buildsInto` derived as the reverse of `buildPathIds` | 99 active items, patch 2.2.23, updated 2026-11-23; 66 items added 2026-11-21, legacy entries removed 2026-11-26 | `catalog/items.json` → `source`, `patchChanges`, `notes`, `buildTreeMetadata` |
| Patch notes | patch 2.2.23, Original Server; hero changes merged from the catalogue manifest | 2026-11-11 | `patches/latest.json` (`source`, `previousPatch`, `latest: true`) |
| Role guides | owner-written guides per lane, 26 types, 286 steps; Roam guide for patch 2.2.23 (`latest: true`) | per lane `meta` (`version`, `patch`, `updated`, `based_on`, `source_audit`) | `guides/<lane>/meta.json` |
| Lane emblems | achedon12/mlbb lane visuals, commit `4c4b50b`, enhanced | — | [`icons.md` §5](icons.md#5-lane-emblems-raster-art) |

**Interpretation caveats.** Every rate is an observational all-ranks association without sample counts — not causal proof or guaranteed draft advice. Rank, patch, lane, skill, bans and composition change outcomes; the low-sample flag, the fixed 40–60 % chart window and the seed coverage ([`data.md` §8](data.md#8-seed-coverage)) exist because of that. Tier lists are editorial and move faster than matchup data. Reverse-indexed "toughest matchups" aggregate source-ranked picks rather than a published per-pair score. Record source URL, snapshot date, patch, rank scope, timeframe and fallback provenance whenever data is imported, and keep primary statistical sources distinct from secondary cross-checks and editorial guides.
