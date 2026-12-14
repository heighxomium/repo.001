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
| **Rone Arena API** (`ridwaanhall/rone-arena-api`, API 1.9.7 — still `main` at revision `9fa5a03`, 2026-12-03; operator PT RoneAI Teknologi Internasional) | primary `https://arena.fastapicloud.dev/api`, mirror `https://arena.rone.dev/api` (same code and data); no key; OpenAPI at `/api/openapi.json` | measured win/pick/ban rates and the `rankings` block, per-hero skills / combos / matchups / trends, Academy tables (spells, talents, roles, equipment, builds, win rate by match length) | code BSD-3-Clause; the **hosted service has its own terms** (`HOSTED_API_TERMS.md`, re-read 2026-12-05): free for personal projects, community tools, study and own streams **with the visible credit in §4**; selling, ads, paid tournaments, sponsored shows and trading need **written permission** (`hello@rone.dev`, listed at `arena.rone.dev/permissions`); 50 requests / 10 s per IP on `arena.rone.dev` (429 + 10 s block; `UPSTREAM_RATE_LIMITED` means wait minutes); `Cache-Control: public, max-age=300`; a high-traffic 503 names the failover host in `alternative_endpoint`; a `User-Agent` naming the app and a contact is requested; deprecated endpoints are flagged in the OpenAPI schema; paid plans announced for 2027, free use stays. The dated source audit (2026-12-04) is summarised in [`../temp/history.md` §4](../temp/history.md) |
| **MLBBDex** (`achedon12/mlbb`, site `https://mlbbdex.com`, default branch `develop`, deploys from `main`) — tier list `https://mlbbdex.com/en/tier-list` | open-source Next.js knowledge base; tier lists **recomputed at every sync from ranked win and ban rates** (overall, by rank, lane and role) with hand-written placement notes; its measurements come from `arena.rone.dev` (nightly / weekly sync) | the tier snapshot (patch 2.2.23, updated 2026-11-23, all ranks / all lanes) in `heroes/ranking.json` → `tierSnapshot` and per-hero `tier` / `tierSource` / `tierUpdated` | code and texts MIT (`LICENSE`); factual data CC BY-SA (wiki) / CC BY-SA 3.0 (Liquipedia); **`public/visuels/` is excluded from the MIT licence** (see the lane-visuals row). Re-read 2026-12-05 |
| **MLBBDex tier rule** — `src/lib/tier-list.ts` in `achedon12/mlbb` (methodology page: `src/app/[locale]/methodology`) | the rule behind the tier list: `WEIGHT_BAN = 0.25`, `THRESHOLD_RELIABILITY = 0.3`, `GAP_FRAGILE = 2`, tiers S+ 56 / S 53 / A 50.5 / B 48 / C | the deterministic scoring `scripts/datasets/build_hero_rankings.py` applies to a Rone `heroes/rank` slice ([`pipeline.md` §6](pipeline.md#6-ranking-block)); verified constant-for-constant against the source on 2026-12-05. The `formulaId` `achedon12-mlbb-tier-list-v1` is the producer's own label — there is no separate `mlbb-tier-list` repository | MIT (code) |
| **MLBB Meta Analyser** (`lnsdeep/MLBB-Meta-Analyser`, CSV export) | independent third-party project (Moonton GMS-derived, daily) | primary source of the catalogue matchup lists (`counters`, `synergies` / `bestPartners`, reverse-indexed `counteredBy`) | observational data; snapshot 2026-11-21, all ranks / 1 day |
| **MLBBHub** counter picker (`https://mlbbhub.com/counter`) | community site | direct `counteredBy` fallback for the 43 heroes with fewer than three reverse edges | secondary source; pages updated 2026-11-17…20 |
| MLBB.gg, MLBBMeta, MLCounters, MLBB Guides | community sites | secondary cross-checks only — no values imported from them | — |
| **Fandom — Mobile Legends Equipment wiki** (`https://mobile-legends.fandom.com/wiki/Equipment`) | wiki | the original 99-row catalogue seed (`items.json.source`, `fandomFile` artwork references); recipes now come from the live Academy graph | fan-maintained; collected 2026-11-21/26 |
| **MLBBDex lane visuals** (`achedon12/mlbb` → `public/visuels/lanes/{exp,gold,jungle,mid,roam}.webp`, pinned commit `4c4b50b` of 2026-11-28) | same repository | the five lane emblems `assets/lanes/*.webp`, enhanced to 200 px ([`icons.md` §5](icons.md#5-lane-emblems-raster-art)); the five blobs are byte-identical at `main`/`develop` `02bb24d` (2026-12-05) | **Moonton artwork** redistributed from the community wiki; MLBBDex's MIT licence does not cover `public/visuels/` and removes them at the rights holder's request — kept here for illustration only, same condition |
| **MLBBDex public API** (`https://mlbbdex.com/api/v1/…`, read-only JSON, no key; `docs/wiki/API.md`) | same repository | one-off reconciliation of the hero lane / multi-lane tags on 2026-12-04 (`/api/v1/heroes?lane=Roam`, 34 Roam candidates) — recorded in `catalog/heroes.json` → `laneSource` | data CC BY-SA (Mobile Legends wiki): republishing requires credit and share-alike; 90 requests / min / IP; `Cache-Control: max-age=3600` |
| Mobile Legends: Bang Bang — `https://www.mobilelegends.com/`, Play listing `com.mobile.legends` | official | reference only | — |

## 3. Rone Arena API endpoint map

Consumed **only** by `scripts/` producers at build time ([`pipeline.md`](pipeline.md)); the app never calls Rone.

| Group | Endpoint | Producer stage | Output |
|---|---|---|---|
| Heroes | `GET /api/heroes/rank` (all ranks, 7 days) | `build_hero_rankings.py` | `heroes/ranking.json` → `rankings` |
| Heroes | `/api/heroes/{id}`, `/api/heroes/{id}/skill-combos` | `detail` stage of `build_hero_enrichment.py` | `heroes/skills.json` (`skills[].skillId/cdCost/tags`, `skillOrder`, `combos`) |
| Heroes | `/api/heroes/{id}/stats`, `/api/heroes/{id}/counters` | `matchups` stage of `build_hero_enrichment.py` | `heroes/synergies.json` (measured `counters` / `counteredBy` / `synergies`, `winRateDelta`, provenance) |
| Heroes | `/api/heroes/{id}/trends` | `trends` stage of `build_hero_enrichment.py` | `heroes/ranking.json` rows (`trendDays`, `patchTrend`) |
| Heroes | `/api/heroes`, `/api/heroes/positions`, `/api/heroes/{id}/relations` | `audit` stage of `build_hero_enrichment.py` and validator cross-checks | nothing written |
| Heroes — **not used** | `/api/heroes/{id}/compatibility` (byte-identical to `stats`) | — | — |
| Academy | `/api/academy/meta/version`, `/roles`, `/spells`, `/emblems` | `reference` stage of `build_academy_assets.py` | `academy/reference.json` |
| Academy | `/api/academy/equipment`, `/api/academy/equipment/expanded` | `equipment` stage of `build_academy_assets.py` | `academy/equipment.json` |
| Academy | `/api/academy/heroes/{id}/lane`, `/heroes/{id}/builds?lane=`, `/heroes/{id}/win-rate/timeline` | `heroes` stage of `build_academy_assets.py` | `heroes/academy.json` |
| Academy | `/api/academy/heroes/catalog` | `audit` stage of `build_academy_assets.py` | nothing written |
| Academy — **not used** | `/api/academy/heroes`, `/heroes/{id}/stats`, `/counters`, `/teammates`, `/trends` (duplicate the Heroes list endpoints) | — | — |
| Academy — **excluded** | `/api/academy/ranks`, `/ranks/{rank_id}` | removed from the app on request; the validator refuses a leftover file | — |

Ten of the seventeen Academy endpoints and the Heroes set above are consumed (count taken from the OpenAPI schema at `9fa5a03`). Academy `equipid`s are a different id space from `items.json`, so build items are resolved by published name in Kotlin, never by catalogue id. Rone marks retiring endpoints `deprecated` in the OpenAPI schema instead of removing them; check that flag before adding a stage.

## 4. Attribution obligations

- **Rone Arena API — visible credit required wherever its data is shown** (app, site, overlay or published dataset). The required wording (`HOSTED_API_TERMS.md`, 2026-12-05): *"Data from [Rone Arena API](https://arena.rone.dev). Game data © Moonton."*; a shorter form ("Data: Rone Arena API") is accepted where space is tight as long as it links to or names `arena.rone.dev`.
  - **Single-source as of 2026-12-09; consolidated into one in-app block on 2026-12-11.** The prescribed sentence — *"Data from Rone Arena API (arena.rone.dev). Game data © Moonton."* — is defined exactly once, as `RONE_ATTRIBUTION` in `scripts/datasets/rone_assets.py`, and travels two ways from there. Into the data: the three producers import it, `scripts/datasets/sync_attribution.py` rewrites it into generations built before the change (six fields across five files: `academy/reference.json`, `academy/equipment.json`, `heroes/academy.json`, `heroes/ranking.json` ×2, `heroes/synergies.json`), and the CDN mirror republishes whatever the assets carry. Into the UI: it is rendered in **exactly one place**, the DATA SOURCES & CREDIT block (`settings_data_sources_credit`, with `settings_data_sources_rone` and `settings_data_sources_other` saying what each source supplies) at the end of Settings → Data status & troubleshooting. Every screen that shows provider data carries a small **"API source"** link (`ApiSourceLink`, 13 tagged call sites) that selects the Settings tab, expands that section and scrolls to it; tapping it is the whole route to the credit.
  - **That is a deliberate departure from the clause above, decided by the owner on 2026-12-11.** The terms ask for a visible credit *wherever* the data is shown; the app now names the provider one tap away instead of beside each table. Before the change the sentence (or a scoped form of it carrying all three elements) was printed on 7 surfaces — the Heroes list, Home's tier row, four Hero Detail cards, the Matchups tab's source line and the Settings dataset card — plus the data-driven `attribution` lines on Hero Detail and both Item Detail tabs; the owner chose one consolidated block over repeating it on all of them, and chose the label "API source" with no provider name, rank scope, trailing window or snapshot date left beside the data. Recorded here so it reads as a decision, not an oversight. The fallback the terms already allow — the short form "Data: Rone Arena API" beside each surface — is what to restore if the operator reads the clause strictly. The departure is confined to the app's screens: every generated `attribution` field, the CDN mirror, the repository `readme.md` and [`overview.md`](overview.md) still carry the full sentence.
  - The wording is plain text, so the domain is named inline rather than hyperlinked — the form the terms accept. The short form ("Data: Rone Arena API") is not used anywhere; the one rendered placement carries all three elements. `validate_assets.py` is the gate: it fails when a producer restates the sentence instead of importing it, when an asset field that names Rone differs from it, when a superseded wording survives anywhere in the assets, when the consolidated block drifts or stops naming MLBBDex / the wiki / CC BY-SA, when the `api_source_link` label goes missing, or when **any other** string resource names the provider (which would put a second, drifting credit back on a screen the block replaced).
  - The producers identify themselves with `User-Agent: MLBBPlus-DataBuilder/1.0 (dataset snapshot; contact: heighxomium@users.noreply.github.com)` — a reachable address, because "contact via repository" pointed at a **private** repository the operator cannot open.
- **Rone — use:** MLBB Plus is free and without ads, which keeps it inside the terms' allowed list (personal projects, community tools; donations that do not buy access are fine). Selling the app or data, advertising in it, paid tournaments or sponsored broadcasts need written permission from RoneAI first (`hello@rone.dev`; every permission is listed at `arena.rone.dev/permissions`).
- **Mobile Legends wiki (CC BY-SA) via MLBBDex and Fandom:** the hero lane tags (`laneSource` → MLBBDex public API), the item catalogue (`catalog/items.json` → `source`) and the hero facts cross-checked against the wiki are CC BY-SA data. Republishing them requires crediting the wiki and sharing the adapted material under the same licence (the share-alike duty covers the wiki-derived text and tables; the repository declares no licence of its own for its code and guide text). The app keeps exactly one inline source credit — `source_fandom`, printed under a hero's expanded lore — because CC BY-SA wants the attribution next to the reused text; the consolidated Settings block names the wiki as well.
- **Lane emblems** are Moonton artwork (MLBBDex `public/visuels/lanes`, not covered by MLBBDex's MIT licence): illustration only, removed on the rights holder's request ([`icons.md` §5](icons.md#5-lane-emblems-raster-art)).
- Tabler Icons (MIT) need no attribution ([`icons.md` §7](icons.md#7-license)). RootBeer (Apache-2.0) and the other libraries keep their notices in the dependency graph; no notice screen exists.
- "Mobile Legends: Bang Bang", its heroes and artwork belong to Moonton. The repository `readme.md` states that MLBB Plus is an independent fan project not affiliated with Moonton and carries the data credits; there is no in-app disclaimer.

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
| Hardening options research | [`hardening.md` §5](hardening.md#5-resource-and-native-obfuscation--not-in-the-build) (why no packer is used, and what actually protects the release) |
| Rone Arena API docs | endpoint docs + request form <https://arena.rone.dev/docs>; OpenAPI <https://arena.rone.dev/api/openapi.json> (Swagger UI `/api/docs`, ReDoc `/api/redoc`); hosted-service terms [`HOSTED_API_TERMS.md`](https://github.com/ridwaanhall/rone-arena-api/blob/main/HOSTED_API_TERMS.md); permissions register <https://arena.rone.dev/permissions> |
| MLBBDex | repository <https://github.com/achedon12/mlbb> (default branch `develop`); project wiki `docs/wiki/` (`API.md`, `Data-and-sync.md`); tier rule `src/lib/tier-list.ts`; public API `https://mlbbdex.com/api/v1/…` (90 requests / min / IP, CC BY-SA data) |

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
| [`../temp/readme.md`](../temp/readme.md) | index, the change history and the feature backlog |

## 7. Provenance and methodology

Current bundled snapshot (2026-12-07). Field definitions are in [`data.md`](data.md#3-hero-record); the dated audit tables are in [`../temp/history.md`](../temp/history.md).

| Data | Source and method | Scope / window | Recorded in |
|---|---|---|---|
| Hero roster, roles, lanes, specialties, lore references | catalogue (`catalog/heroes.json`) + `heroes/lore.json`; lane / multi-lane tags reconciled to the **MLBBDex public API** (`/api/v1/heroes?lane=Roam`, 2026-12-04; upstream Mobile Legends Wiki, CC BY-SA) | patch 2.2.23, Original Server | `version`, `source`, `laneSource` (name, url, checked, candidateCount, upstreamSource), per-hero `loreSource` / `loreSourceUrl` |
| Tier column | **MLBBDex** tier list — recomputed at each sync from ranked win and ban rates with the MLBBDex tier rule (its measurements come from `arena.rone.dev`), plus hand-written placement notes | patch 2.2.23, all ranks / all lanes, updated 2026-11-23; S+ 18 / S 16 / A 32 / B 46 / C 21 | `heroes/ranking.json` → `tierSnapshot`, per-hero `tierSource` / `tierSourceUrl` / `tierUpdated`; `isMeta` = tier S+ |
| Measured win / pick / ban, `compositeRank`, `winRateRank`, `lowSample` | **Rone** `heroes/rank` → the **MLBBDex tier rule** (`achedon12/mlbb` `src/lib/tier-list.ts`, identical constants; [`pipeline.md` §6](pipeline.md#6-ranking-block)) | all ranks, trailing 7 days, generated 2026-12-07 — a different date from the tier snapshot, so `rankings.heroes[].tier` and the snapshot `tier` can differ for a hero | `heroes/ranking.json` → `rankings` (`provider`, `sourceEndpoint`, `formulaId`, `calculatorVersion`, `rateUnits`, `reliability`, `attribution`, `generatedAt`) |
| Catalogue matchups (`counters`, `synergies`, reverse-indexed `counteredBy` — the legacy `goodAgainst`/`badAgainst`/`goodWith`/`bestPartners` spellings fold into these at load) | **MLBB Meta Analyser** CSV export; **MLBBHub** fallback for 43 heroes (< 3 reverse edges) | all ranks / past 1 day, 2026-11-21; fallback pages 2026-11-17…20; re-verified 2026-11-27 | `heroes/synergies.json` → `matchupData`, `matchupDataset`, per-hero `matchupDataSource(Url)`, `matchupDataRank`, `matchupDataWindow`, `matchupDataUpdated`, `counteredBySource` / `counteredByUpdated` |
| Measured matchup deltas (`winRateDelta`), skills metadata, combos, 7-day trends | **Rone** Heroes API (`detail`, `matchups`, `trends` stages) | all ranks; `generatedAt` per block | additive keys in `heroes/skills.json`, `heroes/synergies.json`, `heroes/ranking.json` |
| Academy tables, per-hero builds, win rate by match length | **Rone** Academy API (10 endpoints, §3) | game version recorded per file | `academy/reference.json`, `academy/equipment.json`, `heroes/academy.json` (`provider`, `sourceEndpoint`, `generatedAt`, `attribution`) |
| Item catalogue and build tree | **Fandom Equipment wiki**; `buildsInto` derived as the reverse of `buildPathIds` | 99 active items, patch 2.2.23, updated 2026-11-23; 66 items added 2026-11-21, legacy entries removed 2026-11-26 | `catalog/items.json` → `source`, `patchChanges`, `notes`, `buildTreeMetadata` |
| Patch notes | patch 2.2.23, Original Server; hero changes merged from the catalogue manifest | 2026-11-11 | `patches/latest.json` (`source`, `previousPatch`, `latest: true`) |
| Role guides | owner-written guides per lane, 26 types, 286 steps; Roam guide for patch 2.2.23 (`latest: true`) | per lane `meta` (`version`, `patch`, `updated`, `based_on`, `source_audit`) | `guides/<lane>/meta.json` |
| Lane emblems | MLBBDex `public/visuels/lanes` (`achedon12/mlbb`), commit `4c4b50b` (2026-11-28; identical at `02bb24d`, 2026-12-05), enhanced; Moonton artwork, not MIT | — | [`icons.md` §5](icons.md#5-lane-emblems-raster-art) |

**Interpretation caveats.** Every rate is an observational all-ranks association without sample counts — not causal proof or guaranteed draft advice. Rank, patch, lane, skill, bans and composition change outcomes; the low-sample flag, the fixed 40–60 % chart window and the seed coverage ([`data.md` §8](data.md#8-seed-vs-bundled-generation-coverage)) exist because of that. Tier lists are recomputed at every sync (weekly for the full catalogue, nightly for measurements) and move faster than matchup data. Reverse-indexed "toughest matchups" aggregate source-ranked picks rather than a published per-pair score. Record source URL, snapshot date, patch, rank scope, timeframe and fallback provenance whenever data is imported, and keep primary statistical sources distinct from secondary cross-checks and editorial guides.
