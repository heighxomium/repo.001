# History — what happened, in order, and what is still open

This is the chronological record that the current-state pages deliberately leave out. Everything here is dated; where a later entry supersedes an earlier one, the later entry says so. Nothing on this page describes how the app works today — [`../main/`](../readme.md) does.

## 1. Timeline

### 2026-11-20 — role guides written

Jungle, Mid, Gold and EXP guides get their `meta.json` metadata (version, patch, `based_on`, caveats). They have not been re-reviewed since (see §3).

### 2026-11-21 — matchup snapshot, item catalogue growth, UI refactor

- **Matchups.** Full 133-hero relationship snapshot from the MLBB Meta Analyser CSV export (all ranks / past 1 day): `counters` and `synergies` / `bestPartners` from the source's ranked picks, `counteredBy` by reversing favourable-counter edges weighted 5→1 by source rank, and — for the 43 heroes with fewer than three reverse edges — the top three direct MLBBHub counter picks (pages updated 17–20 Nov). Fallback roster: Angela, Arlott, Aulus, Aurora, Badang, Brody, Carmilla, Cecilion, Chou, Claude, Clint, Dyrroth, Guinevere, Gusion, Hayabusa, Hilda, Hirara, Julian, Kadita, Kagura, Lapu-Lapu, Leomord, Lesley, Luo Yi, Martis, Minotaur, Miya, Moskov, Nana, Natan, Nolan, Novaria, Obsidia, Paquito, Pharsa, Selena, Sora, Suyou, Terizla, Vexana, Yi Sun-shin, Yu Zhong, Zetian. Placeholder ids/names (`Hero #133`) were excluded, never guessed. An earlier same-day partial pass (Hayabusa, Saber, Lancelot, Hanabi, Eudora only) was superseded by this snapshot the same day.
- **Items.** 66 entries added to the Fandom-derived catalogue (Tier 1/2 components and missing Tier 3 items). The Equipment wiki blocked direct access; names were cross-checked against its search-indexed mirror, so the removal list in `items.json.notes` may not be exhaustive.
- **UI refactor.** Shared `AssetImage` rendering, item status handling, saveable search/filter/sort, overlay role/type validation. A correction recorded on 27 Nov: the explorers used `GridCells.Fixed(5)` at this point, not adaptive grids — `GridCells.Adaptive(72.dp)` is what ships today ([`../main/screens.md`](../main/screens.md#4-heroes)).
- **App-screen refresh.** Position / Playstyle / Enable Widget / "Display over other apps" terminology; the overlay permission requested through the Android Settings action with an explanation; last position/playstyle remembered; back handling and detail return behaviour; sorting, clear-filter, counts and empty states on the explorers; navigation rail on wide windows; data-file diagnostics grouped under an expandable troubleshooting section; toggle semantics and 48 dp touch targets. The overlay implementation files (`WidgetOverlayService.kt`, `JetOverlay.kt`, `OverlayWidgets.kt`) were not touched by that pass.

### 2026-11-23 — tier snapshot and build tree

- MLBBDex tier list (patch 2.2.23, all ranks / all lanes) recorded as `heroes/ranking.json` → `tierSnapshot` and per-hero `tier` / `tierSource` / `tierUpdated`; distribution S+ 18, S 16, A 32, B 46, C 21; `isMeta` = tier S+.
- `catalog/heroes.json` version becomes `2.2.23-tier-2026-11-23`. (The split of the flat catalogue into `heroes/*.json` and `items/*.json` sidecars was a separate, undated one-off — `scripts/_migrate_split.py`.)
- Item build tree `2.2.23` (`buildTreeMetadata`); `buildsInto` is the reverse of `buildPathIds`.

### 2026-11-26 — item catalogue cleanup

Legacy/duplicate entries removed: Courage Mask 4003 → Blessing: Encourage, shop Favor 4004 → Blessing: Favor, Athena's Shield 3004 → Valkyrie's Shield 3015, Twilight Armor 3007 → Chastise Pauldron. The original 41 records kept their ids, stats and build paths so hero core builds still resolve (0 unlinked core items across 133 heroes). `catalog/items.json` updated 2026-11-26.

### 2026-11-27 — docs sync, data defects fixed, Home simplified, CI green

Data defects found by the refresh and fixed:

| Defect | User-visible effect | Fix |
|---|---|---|
| `patch_notes.json` listed Masha with `heroId: 87` (hero 87 is Baxia; Masha is 88) | Masha appeared twice on the Patch screen; the row opened Baxia | id corrected to 88; the merge de-duplicates by hero id |
| `heroes.json.version` carries a data stamp (`2.2.23-tier-2026-11-23`) and `displayVersion` passed it through | Patch header read "Patch 2.2.23-tier-2026-11-23"; all five guides labelled "older than" the live patch | `PatchNotesFile.shortVersion` (bare patch number) used by Patch, overlay, Settings, Home, Heroes, Items |
| Patch card date came from `heroes.json.updated` (23 Nov) | Implied the patch landed on the refresh date instead of 11 Nov | `loadPatchNotes()` prefers `patchDate`, then `updated`, then the patch file's `date` |
| Guide staleness was `!latest && patch mismatch` | At the 27 Nov refresh `roam_guide.json` said `latest: true` while pinned to 2.2.16a | Staleness keys off patch compatibility; Roam re-targeted to 2.2.23 |

**Home simplification.** Removed the CURRENT META banner, QUICK START card (its plain-language text moved to Settings → Knowledge Base), PATCH MOVERS, QUICK ACTIONS and TOP META HEROES rows: the bottom bar / rail already reached every section and those rows pushed the guide setup below the fold. `HomeScreen` lost its `onOpenHeroes` / `onOpenItems` / `onOpenPatchNotes` callbacks and `GameData.topMetaHeroes` was deleted as dead code; "current meta" is `Hero.isMeta` from the rankings block.

**Theme correction.** `MLBBPlusTheme.kt` holds two themes — `AppUiTheme` / `AppUiColors` for the app (Material 3 redesign, `darkTheme` / `dynamicColor` parameters, token files `Color.kt` / `Type.kt`) and `MLBBPlusTheme` / `MLBBPlusColors` for the overlay. The overlay theme and behaviour were not changed; `AppUiTheme` defaults to dark because screens read `AppUiColors.*` directly.

**Reliability items closed.** Gradle wrapper 9.3.1 committed; JDK 17 / SDK 37 recorded; `validate_assets.py` wired into CI and before every release build; dataset update, CI and release consolidated in one `release.yml` (`update-dataset.yml` removed); PR #28 green (3m56s) closing OPEN-1 of the 2026-11-27 review (that review file is not in this repository); workflow actions moved to Node 24 (checkout v7, setup-python v7, setup-java v6, setup-android v4, upload-artifact v7); `gradle/actions` deliberately held at v5 because v6 relicenses its caching component as proprietary — upgrading is a licensing decision, not a routine bump.

### 2026-11-29 and 2026-12-01 — lane icon experiments reverted

Mini's lane tiles were redrawn as vector glyphs for the pentagon, and the card's emblems for the same reason; both were reverted in favour of the authentic `assets/lanes/*.webp` emblems ([`../main/icons.md` §5](../main/icons.md#5-lane-emblems-raster-art)).

### 2026-12-03 / 2026-12-04 — Rone source audit, lane reconciliation, guide audit

- Rone Arena API revision `9fa5a03` (committed 2026-12-03) inspected; service terms recorded 2026-12-04 and summarised in §4 (50 req / 10 s, ~300 s cache, 503 failover, free non-commercial with visible attribution, written permission for ads/commercial).
- Roam guide and the 34-entry lane candidate pool reconciled to the 2.2.23 Original Server snapshot; scope and caveats in `guides/roam/meta.json` → `meta.source_audit`.
- The five bare `items.json.notes` keys replaced with verified catalogue notes (documentation metadata, not read by the app).
- Hero lane / multi-lane tags reconciled to the MLBBDex public hero API (upstream Mobile Legends Wiki, CC BY-SA), recorded in `catalog/heroes.json` → `laneSource`.
- Validator passed with zero warnings on 2026-12-04.

### Undated, before 2026-12-05 — hardening lanes and Tabler icons

The repository history is squashed, so these carry no date of their own.

- Hardening: RASP signals + verdicts, the Kotlin launch gate, the native sentinel (`libsentinel.so`), RootBeer, the lane registry and the `verify-apk` gate; the option research and the "no packer" conclusion now live in [`../main/hardening.md` §5](../main/hardening.md#5-resource-and-native-obfuscation--not-in-the-build) (comparison checked 2026-12-05).
- Icons switched from the bundled Font Awesome set to Tabler Icons through `tabler-icons-kmp`; registry names kept ([`../main/icons.md`](../main/icons.md)).

### 2026-12-05 — Rone producers, Academy data, docs rebuild

- `scripts/build_hero_rankings.py` (rankings block), `scripts/build_hero_enrichment.py` (skills / combos / matchups / trends) and `scripts/build_academy_assets.py` (reference, equipment, per-hero builds) added with shared `rone_client.py` / `rone_assets.py`; `DatasetStore` generations with install-time validation and `DatasetUpdater` (CDN mirror) replace the "no update layer" boundary of the 21 Nov snapshot. Records: the 2026-12-05 plans and canvases (removed from `temp/` on 2026-12-06; the entries on this page preserve their outcomes) and [`../main/pipeline.md`](../main/pipeline.md) for the current pipeline.
- **Academy `ranks` and `ranks/{rank_id}` endpoints removed from the app on the owner's request**; the validator refuses a leftover ranks file. They are not to be re-added.
- Docs rebuilt: current-state pages under [`../main/`](../readme.md), everything dated under `temp/` (this file, the index, the options research).
- **Upstream README review (later the same day).** Read `achedon12/mlbb` (MLBBDex) and `ridwaanhall/rone-arena-api` READMEs + `HOSTED_API_TERMS.md` at their heads (`02bb24d` and `9fa5a03`) and corrected the docs: MLBBDex *is* `achedon12/mlbb` and its tier list is **recomputed from win/ban rates** (measurements from `arena.rone.dev`), not editorial; there is no separate `mlbb-tier-list` repository — the rule lives in `src/lib/tier-list.ts` (constants verified identical to `build_hero_rankings.py`); the lane emblems come from MLBBDex `public/visuels/lanes`, which its MIT licence **excludes** (Moonton artwork), blobs unchanged at `02bb24d`; Rone's required credit is now *"Data from [Rone Arena API](https://arena.rone.dev). Game data © Moonton."* — the app and the generated `attribution` fields still print the older sentence; Rone asks for a contact in the `User-Agent`; MLBBDex's API data is CC BY-SA (share-alike) and limited to 90 requests / min.

### 2026-12-05 (later) — run #302 failed; dataset tests made bundle-state independent

- The first real `update_assets` run enriched every hero (`winRateDelta`, `trendDays`, Academy builds) and committed it to `main` (`891374b`), but three validator tests asserted the bundled seed was unenriched, so `ci` failed and `sync_cdn`/`build-release` were skipped — the refreshed dataset was never synced or released.
- Fix: the enrichment tests strip the optional keys before asserting, the Academy tests pick a hero from the data and compare unknown build-item counts against the bundle's own baseline, the matchups stage test derives its legacy snapshot from the document it started with, and the `ci` job now runs the whole Python suite against the freshly committed dataset.
- Also fixed: the Academy feed's `<font>`/`<br>` markup was written verbatim into `academy/equipment.json` and `academy/reference.json` and would have shown as literal tags in the app; the producer now strips it and the shipped tables were re-stripped.
- Still open from that run: the `detail` stage failed, so `skills.json` has no `combos`/`skillOrder` yet; re-dispatching the release workflow is needed to sync the refreshed dataset to the CDN and build a release.

### 2026-12-06 — four-ability skill kits restored

- The Skills card only ever showed three actives for the heroes whose real kit has four (a Skill 3 between Skill 2 and the Ultimate): the bundled `heroes/skills.json` capped every hero at four entries. Restored the missing Skill 3 for **Fredrinn** (Energy Eruption), **Yu Zhong** (Furious Dive), **Zhask** (Hive Clones) and **Popol and Kupa** (Popol's Surprise), and rebuilt **Sun**'s 2.2.16 kit (Endless Variety / Swift Exchange / Instantaneous Move / Clone Techniques). Masha is not affected: patch 2.2.16 revamped her to a standard three-active kit (Primal Pact / Feral Swipe / Claw Strike / Savage Maul), and Pharsa, Lunox and the rest of the roster are passive-plus-three as well.
- While those five kits were open their names were aligned to the wiki: Fredrinn's Skill 1 is Piercing Strike (not "Piercing Appraisal"), Zhask's passive is Decimation Summon and his Skill 1 is Nightmaric Spawn, and Popol's released 2.2.23 names replace the pre-release drafts. Sources: Mobile Legends Wiki (Fandom) and Liquipedia, CC BY-SA — the attribution `skills.json` already carries.
- `updated` bumped to 2026-12-06 so existing installs pick the fix up on the next dataset check. `validate_assets.py` now fails on kits shorter than four entries or a blank `name`/`type`/`description`, `test_validate_assets.py` pins the five kits, and `HeroDetailCardsTest` asserts Fredrinn's whole kit reaches the card.

### 2026-12-06 — hero Matchups tab (Counters + Synergies merged)

- The hero detail screen's five tabs became four: **Counters** and **Synergies** collapsed into one **Matchups** tab modelled on the official hero API's relation block (`relation.assist` / `.strong` / `.weak`): **GOOD WITH**, **COUNTERS** and **COUNTERED BY** in that order, each a `LinkedHeroTile` row with the measured win-rate delta, the published `countersReason` shown under **COUNTERS** when the dataset has one (5 heroes today), and a single provenance line covering the whole tab.
- UX rules applied: a group without data is hidden instead of showing the old "available in heroes.json" placeholder (which leaked a file name), a hero with nothing measured gets the shared empty state ("No matchups yet"), and the tab/section labels moved into `strings.xml` (`hero_tab_*`, `matchups_*`) instead of new hardcoded text.
- Test tags: `hero_tab_matchups` replaces `hero_tab_counters` / `hero_tab_synergies`; sections are `hero_matchups_good_with`, `hero_matchups_counters`, `hero_matchups_countered_by`. Covered by `HeroMatchupsTest` (four tabs, three groups in API order, reason line, empty state).

### 2026-12-06 — API study crawl (`test/`)

- **What.** `scripts/fetch_api_testdata.py` fetches every documented Rone Arena endpoint the data layer reads into `test/`, mirroring the API path so a file's URL is its path (`test/api/heroes/126/stats.json` ↔ `GET /api/heroes/126/stats`): roster (`/api/heroes`, `/positions`, `/rank`), per-hero core (`/{id}` plus `skill-combos`, `stats`, `counters`, `relations`, `trends`), per-hero `teammates` from the Academy group (`/api/academy/heroes/{id}/teammates` — the Heroes router has no `teammates` route), and Academy (the 7 collections plus per-hero `lane`, `builds` for every published lane, and the `days=7` win-rate timeline for the primary lane). Study set: Suyou 126, Yu Zhong 95, Julian 116, Lukas 127, Hirara 133.
- **How.** Transport reuses `rone_client` (documented hosts, 50 requests/10 s throttle, retries with 503 failover, `code: 0` validation); writes go through `rone_assets.atomic_write_json`. Required endpoints fail the crawl closed; the Academy timeline — which hard-requires `days` + `lane`, both recorded in the filename `timeline__days7_lane_<slug>.json` — is best-effort and reported as a warning. `.github/workflows/fetch-testdata.yml` runs the crawl on demand: dispatched from `main` it commits `test/**` back to main, otherwise it uploads an artifact. Offline coverage in `scripts/test_fetch_api_testdata.py`; provenance and refresh instructions in [`test/README.md`](../../test/README.md).

### 2026-12-06 — first crawl run failed (HTTP 404), route corrected

- **Symptom.** The first dispatch of **API study crawl** on `main` (run 47636987296) failed in *Fetch the API study set into test/* after 28 s, exit code 1. The job log names the step but not the endpoint; the cause is a wrong route in the crawler.
- **Cause.** `HERO_ENDPOINTS` listed `teammates` as a core Heroes endpoint, so the crawl requested `GET /api/heroes/126/teammates`. That route does not exist — it is an Academy route, `GET /api/academy/heroes/{hero_identifier}/teammates` (upstream `src/app/api/routers/academy.py`, revision `9fa5a03`, API 1.9.7), and the Heroes router publishes only `/heroes`, `/rank`, `/positions`, `/wallpapers`, `/{id}`, `/{id}/stats`, `/skill-combos`, `/wallpapers`, `/trends`, `/relations`, `/counters`, `/compatibility`. The service answered 404, `rone_client` treats anything but 429/503 as terminal, and the crawl is fail-closed, so the whole run stopped at the first hero. Not an auth problem: the public endpoints need no key, and 404 (not 401/403) is the wrong-path signature.
- **Fix.** `teammates` moved to `ACADEMY_HERO_ENDPOINTS` and is written to `test/api/academy/heroes/<id>/teammates.json`, so the file's path is once again the route it documents. `RoneError` for a terminal HTTP error now carries the path (`Rone API returned HTTP 404 for /api/heroes/126/teammates`) — the old message named only the status, which is why the run log pointed at the workflow rather than the endpoint. `scripts/test_fetch_api_testdata.py` pins both the route split and the file layout, and `test/README.md` explains the path-is-the-route rule.
- **Logging.** The same change makes the crawl verbose by default, because the failed run named only the step and not the endpoint: one numbered `OK <path><params> -> <file>` line per request, `section <name>: start` markers, a page count for paginated endpoints, a `crawl done: N requests, N files written, N warnings, N s` total, and a `FAILED <path><params>: <reason>` line where a request errors, with `crawl failed: <reason>` repeated as the last line. Unexpected exceptions are logged with their type before the traceback is re-raised. `-v` adds the absolute write path, `-q` keeps warnings and errors only. Covered by `LoggingTests` in `scripts/test_fetch_api_testdata.py`.
- **Not yet done.** The crawl has not been re-dispatched; `test/` still holds only its README, so the study set appears after the next **API study crawl** run. *(Update 2026-12-06: the crawl was re-dispatched and `test/` now holds the 62-file study set — see the next entry.)*

### 2026-12-06 (later) — the canvas applied: schema v2, item upgrade graph, offline rebuild

- **What.** On the owner's instruction ("using your skill.md do the canvas and apply recommended
  refactoring for it all"), the canvas's recommended refactorings (Parts 2–4 of the 2026-12-06
  canvas, since removed; its Part 5 implementation record is summarised here) landed in one
  pass. Scope was refactoring only; net-new UI (anti-synergy group, chart toggles, font-markup
  rendering, remote icons) and the ranking-rows merge stayed deferred.
- **Schema v2 (one consolidated bump).** Synergies rows shrink to the measured trio plus
  `winRateDelta` (4 dp); alias list spellings and the 42 KB `legacyMatchup` blocks are gone and
  Models.kt synthesises the aliases at load. Per-row provenance hoists to document-level
  `matchupMeta` / `trendMeta` / `snapshotMeta` blocks; `mergedRecords` copies them back onto rows
  as defaults and resolves `{id}` templates. Rates publish at 4 dp, trend series and `patchTrend`
  at 5 dp (4 dp zeroed micro-trends when differenced).
- **Items.** `targetequipid` is a builds-INTO list (verified against the curated trees); equipment
  rows gain `buildsIntoIds` / `buildsFromIds` / `buildsFromId` (first component) / `catalogId`
  (normalized-name join + the verified `athenashield → 3015` rename override). The Item Detail
  "Upgrade of …" badge can render for the first time (87/99 catalogue names join).
- **Producers.** `build_hero_enrichment.py`: positional skill matching with the suffix map as
  ordering hint only, lenient `recommendlevel` parsing, per-hero failure boundaries
  (R1/R7/R8 + `--stage all`); both producers' `CapturedSource` accepts the `test/` route layout,
  so the bundled assets were regenerated offline from the study set (5 heroes enriched).
  Measured: `synergies.json` 289 → 92 KB, `ranking.json` 245 → 199 KB, `heroes/academy.json`
  408 → 386 KB; `skills.json` gained the combos/skillOrder the 2026-12-05 run never wrote.
  `python3 -m unittest discover -s scripts` (228 tests) and `validate_assets.py` are green.
- **Also.** `GameData.load` no longer re-parses the catalogs for the `latest` flags; the
  `bestPartners` loader fallback joins `goodAgainst`/`badAgainst`/`goodWith`. Kotlin was edited
  but not compiled in this environment (no JVM) — additive fields and fallback chains only.

### 2026-12-06 (even later) — ranking rows merged (14.5 KB), fetch discipline pinned

- **Ranking-rows merge (canvas A2 remainder).** `rankings.heroes[]` duplicated the tier
  snapshot's rate/tier fields; the block's rows now fold into `heroes[]` by hero id
  (`score`/`adjustedScore`/`lowSample`/`compositeRank`/`winRateRank` join the row) and the
  published `rankings` block carries metadata only (`schemaVersion` 2). The loader parses the
  rank fields off the rows and still overlays `rankings.heroes[]` for pre-merge generations;
  `DatasetStore` validates either shape; the trends normalizer keeps the merged fields. The
  bundled `ranking.json` was migrated from its own block (values preserved). Verdicts on
  S1–S6/A3 are in the canvas's Part 5 addendum.

### 2026-12-06 — image datasets + release.yml four-task redesign

The split canvas lands end to end. **Image datasets (§6):** `scripts/build_image_assets.py` fetches the API's icon art (skill `skillicon`, spell/talent icons, `emblem_icon`, `equipicon`) into `icons/{skills,spells,talents,emblems}/*.webp` + refreshed `items/portraits/`, keyed by the ids the text datasets already carry — no new dataset fields; the Kotlin models derive paths (`mediaIconPath`, `MediaIconConventionTest`) and `AssetIcon` renders them with the tinted-tile fallback. `icons/manifest.json` (sha256/bytes/width/height/source/fetchedAt) + `validate_assets.py` media section (hard gate on manifest drift, warn on unfetched refs). The class/lane/attr icon families are deferred: upstream serves them as hashed-name SVGs (no stable keys, no rasterizer). **Release workflow (§7):** the six dispatch checkboxes collapse to four tasks (`update_datasets` default off — Python tests + text and image datasets in two commits, media first; `ci_and_sync_cdn` default off; `build_release` default on; `upload_release` default off — new `publish-release` job creating the GitHub release at the exact built commit) plus the owner's versioning spec `v.<YYYY.MMDD>.<run number>.<run id>` with derived `versionCode` (`YYMMDD*1000 + min(run,999)`), exported as `APP_VERSION`/`APP_VERSION_CODE`. 235 + 14 new Python tests green. First live icon fetch runs in CI (`update_datasets` → image stage).

### 2026-12-06 — Item Usage crash, skill-icon producer, live item recipes

The canvas's three measured defects land together, each with the regression test the canvas asked for.

- **Item Usage crash (blocker, fixed).** `ItemDetailScreen` keyed its Usage `LazyRow` by `"<lane>:<hero.id>"` while `indexBuildUsage` emits one `HeroBuildUse` **per build**; a hero with 2–3 same-lane builds containing the item produced duplicate keys and Compose threw `IllegalArgumentException: Key … was already used`. Bundled data hit this on **120 (item, lane) bands** (Glowing Wand · Mid Lane: 61 uses, 27 heroes). Fix: `ui/model/ItemUsageSummary.kt` groups uses by `(lane, hero.id)` (`groupBuildUsesByLane`, `pickWeightedWinRate`), so the key is unique by construction; the tab now shows one tile per hero per lane with a `×N builds` badge and a pick-weighted win rate, and the summary card labels **Builds** and **Heroes** separately. Regression tests: `ItemUsageSummaryTest` (duplicate-key invariant over the whole shipped bundle) and `ItemUsageTabTest` (the Glowing Wand repro, summary counts, empty state).
- **Hero skill icons (major).** The UI and `skills.json` were already wired; the producer crashed. `build_image_assets.py` read `record.data.id` from `/api/heroes`, which publishes **`hero_id`**, so the image stage failed before downloading anything and no `icons/` directory shipped (run #391 logged only a warning). Fix: `LiveSource.hero_ids()` now shares `build_hero_enrichment.project_roster`; the image stage also hard-fails once `icons/manifest.json` has shipped, so a broken build can no longer look green. Related fix: equipment art now uses the plain `/api/academy/equipment` feed (the only one publishing `equipicon`) and is keyed by **catalogue id via `catalogId`** — writing `items/portraits/{equipid}.webp` had been overwriting ~89 item portraits across the two colliding id spaces (Academy `2008` Corrosion Scythe vs catalogue `2008` Ice Queen Wand). New `icons/equipment/{academyId}.webp` holds Academy-only art. Tests: `test_build_image_assets` (real roster parse, equipment route, ID-collision, redirect allowlist), `MediaIconConventionTest`, `HeroDetailCardsTest`.
- **Item build trees (major).** `items/buildpath.json` is now **generated** (`build_academy_assets.py --stage buildpath`) from the live Academy `targetequipid` graph joined through `catalogId`, replacing the hand-curated 2026-11-23 snapshot that disagreed with the live graph on 35 of 71 joined recipes and shipped removed ghost components (`Pirate's Dagger`, `Blade of Despair Fragment`, `Mana Necklace`). Rows carry `buildComponents[{id, quantity, quantityVerified}]`, an exact reverse `buildsInto`, and `recipeTier` (1/2/3, 0 = untiered). `×N` renders **only** for verified counts (API publishes no quantities; `RECIPE_QUANTITY_OVERRIDES` is empty until checked in-game). Catalogue: 7 blessing pseudo-items retired (blessings are boot enchantments — now a Movement-item card), Fleeting Time / Flask of the Oasis moved to Magic, potions to Consumable, Floryn's Lantern of Hope (5201) and Shimmering Lantern (5202) added, `Magic Boots`→`Magic Shoes`/`Demon Boots`→`Demon Shoes` review overrides. `ItemsScreen` sorts and badges now read `resolvedRecipeTier` instead of the unmaintained `S`/`A` grades. `validate_assets.py` enforces component ids/quantities/reverse symmetry/price sanity/ghost names. Tests: `BuildpathProjectionTests`, `test_validate_assets` recipes, `ItemBuildTreeTest`, `ItemBuildPathTest`, `DatasetStoreTest`.

Also fixed while landing the above: `JSONObject.optStr` threw on numeric `statsDetailed[].value`, silently dropping 138 stat rows; `Item.priceLabel()` no longer prints "0 Gold" for unpriced rows. Live verification (`build_* --fetch` + the first icon download) still has to run in `update_datasets` — this sandbox has no route to Rone or wsrv.nl.

### 2026-12-06 — whole-codebase quality sweep, two passes

A repo-wide audit followed by two targeted fix passes, with `app/keystore/` excluded on
instruction. Findings were recorded in a running canvas that was removed on completion, since this
folder now keeps only this chronology, `todo.md` and the index.

- **Pass 1 — dead code and hygiene.** Removed the legacy palette and aliases, half-deleted wrapper
  shells and an orphaned `action_retry`; extracted 61 hardcoded user-visible strings to
  `strings.xml` (115 entries, no undefined or unused keys). Split `Models.kt` (1,366 lines, three
  jobs) into `Models.kt` (565), `JsonLoader.kt` (694) and `GameData.kt` (131) at pre-existing
  section markers, verified with a 42/42 declaration-parity check. Moved the Python tests into
  `scripts/tests/`, added `ruff.toml`, cleaned the whole lint baseline, and gated `ruff check` in
  CI. A `LoadingState()` call inside `NavHost`'s builder lambda (not a `@Composable` context) was
  caught by CI, not locally, because this environment has no JVM or Android SDK.
- **Pass 2 — tier `C` was unmodelled in three consumers and unvalidated in the producer.** The
  ranking data publishes five tiers (`S+ 17, S 16, A 34, B 44, C 22`) and the UI offers `C` as a
  filter, but `normalizedHeroTier` had no `C` branch, so `tierRank` ranked `C` equal to garbage
  (`4`, shared with `""`); `AppExtendedColors` had no `tierC`, so 22 of 133 heroes rendered with the
  "unknown tier" colour. Both fixed, with unknown labels now sorting *after* `C`. On the Python
  side `TIER_ORDER` is canonical and `C` is the implicit fallback below the 48.0 `B` threshold, but
  `validate_assets.py` never checked the vocabulary — a producer bug writing `"B+"` would have
  shipped. `RANKING_TIERS` is now enforced, with tests that bind the validator's copy to
  `build_hero_rankings.TIER_ORDER` via `ast` so the two cannot drift (confirmed to fail on drift).
- **Also.** Deleted an empty `res/values/dimens.xml` whose comment falsely claimed it mirrored
  `AppDimens`; re-enabled release lint (`checkReleaseBuilds = false` had skipped the variant where
  R8 can break reflective access) with all report formats on, keeping `abortOnError = false`
  deliberately since the finding list has never been read; corrected `docs/main` pages that still
  described the pre-split file layout.
- **Known gap.** `abortOnError` should be flipped once `app/build/reports/lint-results-debug.xml`
  has been read from a CI run. Artifact storage is over quota, so reports are not currently
  retrievable — that is the blocking step.

### 2026-12-06 (later) — first live `update_datasets` run failed; image manifest fix

Worker (Main) #47693006311 was the first `update_datasets` dispatch after the image stage
started working. Pre-flight validation passed, every producer ran, then **post-build
validation failed** in `DatasetStore.kt manifest does not match the files on disk`.

- **Cause.** `build_image_assets.py` writes `icons/manifest.json`, but `DatasetStore.allPaths`
  lists only *downloadable* datasets, and the app never reads that manifest — the `.webp`
  files it describes are bundled, not downloaded. The validator's sync check treats every
  `*.json` on disk as a dataset the updater owns, so the freshly written manifest looked like
  an undeclared dataset. It could not surface earlier because the image stage had never
  succeeded (the `data.id`/`hero_id` bug above blocked it), and pre-flight runs on a clean
  checkout with no `icons/`, printing "manifest absent".
- **Fix.** `icons/manifest.json` is exempted from the sync check as build-time provenance, with
  a guard that still rejects any *other* JSON under `assets/icons/` so a genuinely forgotten
  dataset cannot hide there. The producer's own `verify_manifest`/`manifest_orphans` helpers
  (previously defined but never called — dead code) now run at the end of `main()`, so a
  drifted manifest or an unclaimed file in a producer-owned family fails inside the stage
  that caused it instead of after every stage has finished. Unclaimed `items/portraits/`
  files warn, matching `validate_assets.py`, since that set predates the manifest.
- **Verified** by reproducing the failure with one added file, and by replaying the full
  CI sequence (clean checkout → producers → image manifest → post-build validation) locally
  from `test/api` captures. Tests: `ValidateAssetsImageManifestTests` (4) and
  `ProducerSelfCheckTests` (3); the four validator tests fail against the previous code.

### 2026-12-06 — Worker (Main) #386 Kotlin compilation failure

Manually dispatched on `main` at `15f9954`; `update-datasets` passed (Python tests, validation,
commit) and `ci` then failed in *Unit tests, lint and debug build*, so `sync_cdn`/`build-release`/
`publish-release` were skipped. Dataset commits are not rolled back by a later CI failure — worth
noting, since a red CI run can still have moved data to `main`. The dispatch SHA is not necessarily
the SHA `ci` tested: after a selected update the workflow checks out `main`, which had advanced to
`688b781` (the update's own dataset commit). Analysis and a proposed remediation only; the failure
was superseded by later runs and the canvas was removed on 2026-12-06 without a post-fix
verification recorded against it.

### 2026-12-07 — second `update_datasets` run failed: no mirror failover on transport errors

Worker (Main) #47752009351 got further than the last one — pre-flight passed and the
image-manifest fix held — then **`Fetch Rone all-ranks / 7-day data`** failed after
3 seconds, aborting the job before any other stage ran.

- **Cause.** `rone_client._get_with_retries` retried a *transport* failure three times
  against the **same host**. `API_BASES` documents two hosts as mirrors serving the same
  code and data, and the code already fails over on an HTTP 503 that names
  `alternative_endpoint` — but a TLS/connection failure produces no response, so there
  is no body to read a hint from, and the mirror was never tried. Three near-instant
  TLS failures plus 1s + 2s of backoff is exactly the 3 seconds the step took.
- **Fix.** A transport failure now moves the next attempt to the next documented mirror
  host; `MAX_ATTEMPTS` remains the hard ceiling on network calls (3), and a paginating
  caller keeps whichever host answered. Reproduced the CI shape locally (primary
  TLS-dead, mirror healthy): the fetch now succeeds in two calls.
- **Also.** The rankings step was the only Rone-dependent stage **without**
  `continue-on-error`, so an unreachable upstream aborted the entire refresh. It now
  matches the enrichment and Academy stages: the exit code is still emitted as
  `::error::` and still fails the step, but the post-build validator remains the real
  gate. Safe because an untouched `ranking.json` still validates and the commit step
  only commits when bytes changed.
- **Why it was not visible earlier:** this is the first run since 2026-12-05 whose
  rankings stage actually reached the network — the job used to die at the image
  manifest first, and before that the image stage never shipped.

Tests: `test_rone_client` grew two failover cases (mirror switch, and the answered host
being kept for page 2) and the bounded-attempts test now asserts the ceiling *and* that
failover does not sleep; all 19 pass, and 3 of them fail against the previous code.

### 2026-12-07 (later) — releases never published: private-repo artifact quota

Every `build-release` dispatch failed at one step: **`Upload release APK & AAB artifacts`**,
with `Failed to CreateArtifact: Artifact storage quota has been hit`. Compile, signing and the
hardening gate had all passed. Because that step failed, `publish-release` (`needs:
build-release`, requiring `success`) was skipped on every run — which is why the repository
has **no GitHub releases at all**, and why its artifact list was empty.

- **Cause.** `repo.001` is **private**, so Actions artifact storage is metered; `repo.cdn` is
  **public**, where it is not. Releases were being parked in the metered repository, and the
  publish job could only run when that parking succeeded. The `ci` job had already been
  defused for exactly this (`continue-on-error` + a comment naming the quota); the release
  step never got the same treatment.
- **Fix.** Publishing moved **into `build-release`**, straight from `app/build/outputs` — the
  binaries the gate had just verified — so there is no artifact hop and no rebuild. The
  residual artifact upload stays as a diagnostic (`retention-days: 1`,
  `continue-on-error: true`). `publish-release` as a job is gone;
  `permissions: contents: write` moved onto `build-release`.
- **Mirror.** `mirror_release_assets.py` copies the newest APK/AAB into the public
  `repo.cdn/releases/latest`, **emptying that directory first** (a literal reading of "delete
  the contents first, or the directory fills with packages that are not latest"), then writes
  a `manifest.json` with version, commit and per-file sha256. The wipe is refused unless the
  source actually holds a binary, so a failed run cannot destroy the published set.
- **Retention.** `ci` diagnostics 90 → 7 days (the default had been spending private-repo
  quota on logs nobody reads); the release bundle 1 day.

17 new tests (12 mirror, 5 workflow contract). The contract tests were proven live by
reintroducing a `download-artifact` step, which fails them.

**Follow-up (same day) — `release_mode` replaced the `upload_release` checkbox.** The owner
folded the separate "upload to the release page" boolean into a `release_mode` choice directly
after `build_release`: `artifact` (default) uploads the APK/AAB as an Actions artifact, and
`publish release` skips that upload and goes straight to the release + mirror steps. The two
destinations are mutually exclusive, so the metered upload only happens in the mode that wants
it; `build_release` unchecked still skips both because it gates the whole job. Two deliberate
consequences: `continue-on-error` came **off** the artifact step (in artifact mode it is now
the deliverable, and a green build with no downloadable APK is worse than a red one), and its
retention went 1 → **7** days. Three workflow contract tests were added — no `upload_release`
anywhere, the choice input's shape and position, and the per-mode gating of all five
publish/mirror steps — and two of them were proven live by reintroducing the old input and by
un-gating the artifact step.

**Polish pass (same day) — publish is unconditional; the CDN keeps only the APK.** The owner
dropped the `release_mode` choice: the dispatch form is back to the three booleans, and a
successful release build always publishes. The artifact upload step is **deleted** rather than
gated, so no run can produce a downloadable bundle *instead of* a release. On the public side,
`repo.cdn/releases/latest` became a container of projects (matching `repo.001/datasets/…`), so
the mirror writes **`releases/latest/repo.001/`** holding exactly `app-release.apk` and a
generated `changelog.md` (version, publish time, commit, APK size + sha256 — replacing the
`manifest.json`). **The `.aab` is never mirrored**: it is a store package and lives only on the
`repo.001` release page, which still carries the APK, AAB and hardening report. The first live
release had already written a flat `releases/latest/` (APK + AAB + manifest), so the mirror now
prunes stray entries from `latest/` on the next run; that migration is covered by a test. The
APK-only rule is pinned by three tests and was verified live by letting `.aab` back into
`RELEASE_SUFFIXES`, which fails all three.

**Correction (same day) — the file is `release-notes.md`.** The instruction above said
`changelog.md`; the owner corrected it to **`release-notes.md`**. The constant and builder
became `RELEASE_NOTES_NAME` / `build_release_notes`. Because #63 had already merged and the
first CDN run had written a `changelog.md`, a plain rename would have left **two** files
describing the same build, so `changelog.md` went on a `RETIRED_NAMES` retire list applied on
every non-dry run. Worth noting the test history: the first version of that migration test
passed even with the retire list emptied, because the directory wipe below it removed the file
anyway — so the test now calls the retire step directly, and emptying the list fails it.
Writing that test also caught a real bug: the retire step ran before the `dry_run` guard and
deleted files during a dry run.

### 2026-12-09 — presentation boundaries and typed data contracts (PR #72)

The two phases `IMPLEMENTATION_PLAN.md` had left open were implemented on one branch, behind the
existing behaviour: no route changed, no test tag changed, no dataset value changed.

- **`MainActivity` is platform wiring only** (540 → 68 lines): `enableEdgeToEdge`, the launch-time
  `IntegrityGuard.assertUntampered`, the repository load before the first frame, the ViewModel
  factory, and the overlay-service intent. The composition root moved to `ui/AppRoot.kt`
  (`MLBBPlusApp`), the chrome (bottom bar / navigation rail / insets / 600 dp breakpoint) to
  `ui/navigation/AppShell.kt`, the destination graph to `ui/navigation/AppNavHost.kt`, and every
  navigation action to `ui/navigation/AppNavigator.kt` — the `NavController` no longer leaves that
  class.
- **Route questions became pure functions** (`ui/navigation/AppNavigationState.kt`): `activeRoutes()`
  answers "does the bottom bar show" (current destination only) and `hierarchyRoutes()` answers
  "which tab stays highlighted" (destination plus parents, so Hero Detail keeps HEROES selected).
  Both are tested without a NavController. The detail-id guard that used to be an inline
  `containsKey` at two call sites is now `DetailRouteResolver`, which resolves every hero/item id
  a screen emits against the loaded snapshot.
- **The five largest screens split into feature-private section files** — `HeroesListSections`,
  `HeroDetailSections`, `ItemsListSections`, `ItemDetailSections`, `SettingsSections`,
  `HomeSections`. The moved composables are `internal`, not `private`: that is the test seam, so a
  test can render one row, tile, header or card against injected data instead of driving a whole
  screen. The hero tier chip left the generic design system for the hero features as
  `ui/screens/HeroTierBadge.kt`.
- **Tier, publication state and the shop-recipe ladder are typed** (`ui/model/HeroTier.kt`,
  `CatalogStatus.kt`): `TierBand` (S+/S/A/B/C, plus `UNPUBLISHED` for a label the producer never
  published), `HeroStatus`, `ItemStatus` and `RecipeTier`. The raw source strings stay on the
  records, and the old string rules are preserved exactly — labels, band grouping, sort order,
  "isMeta is exactly S+", `active`-only availability, the `T1`/`T2`/`T3` badge. Parity with the
  previous rules is asserted per bundled record.
- **A skipped record is now a reported fact** (`ui/model/DatasetDiagnostics.kt`). Toleration is
  unchanged — one malformed entry is still skipped instead of dropping the list, and optional
  enrichment still falls back to its documented default — but every skip, unreadable file and
  unmatched sidecar row is collected during the load and published with the snapshot. Settings ▸
  Data status shows it (`settings_data_issue_summary`); the validated bundled generation reports
  zero issues.

Kotlin JVM tests went 248 → 292 methods in 39 → 46 files (route/tab ownership, shell chrome, the
typed contracts and their parity, the diagnostics report, and the new section seams). The Python
suite is unchanged at 327.

**What CI caught (four pushes to get there).** None of this could be compiled locally — the
sandbox has no JDK — so `ci` was the only gate, and it earned its keep:

1. `NavDestination.hasRoute` is an extension on a *non-null* destination, so the nullable-receiver
   helpers in `AppNavigationState.kt` needed `this?.hasRoute<T>() == true` (6 errors).
2. `JsonLoader`'s five loaders take an `internal` `DatasetDiagnosticsCollector`, which a `public`
   member may not expose; the object became `internal` (3 errors).
3. `DataIssue.line`'s getter interpolated a bare `$field`, which Kotlin reads as the accessor's
   backing-field soft keyword — "Property must be initialized" on a computed property. `${this.field}`
   names the constructor property.
4. The new section test asserted `"3 heroes"` and the header actually rendered **`3 heros`**: the
   count line was built as `"hero" + "s"`. Every other surface says "heroes" (the explorer subtitle,
   the result counter, the `heroes_filter_show_count` plurals, Item Detail's "n heroes"), so the
   band header was fixed rather than the assertion. This is the one user-visible string the
   refactor changed, and a test caught it.

Two of those were diagnosed from a single line of CI output, which is all the workflow's
`::error::` reporter prints per failure — enough for a compiler diagnostic, not enough for an
assertion. That is why the temporary tree-dump diagnostic existed in push 3 and was removed in
push 4 once it had named the real defect.

**Docs moved with the code** (the `docs/main/` rule: if code changes, these change in the same
commit): `structure.md` (repository map, startup, boundaries, tests, change-impact, known
boundaries), `screens.md` (navigation graph, shared building blocks), plus the phase/decision
records at the root (`IMPLEMENTATION_PLAN.md` phases 4–6, `TECHNICAL_DECISIONS.md` TD-011/TD-012,
`ENGINEERING_AUDIT.md`, `ARCHITECTURE.md`, `DATA_ARCHITECTURE.md`, `REPOSITORY_STRUCTURE.md`,
`REPOSITORY_ASSESSMENT.md`).

**Markdown cleanup in the same pass.** Two claims in `docs/main/` described things that do not
exist and never did at the base commit: `ui/components` was documented as owning `ErrorState`,
`SubHeading` and `DetailBackBar` (every empty/error surface uses `EmptyState`, and each detail
screen draws its own back affordance from its `onBack` parameter), and the repository map listed an
`rs/` directory (`repo-skill.md`, the `/rs` trigger) that is not in the tree. Both were corrected
against the source; the real component list now includes `ExplorerToolbar` and
`Modifier.screenBackground`, which the doc had omitted.

### 2026-12-09 (later) — CI step summary, provider credit, and the data/content list

Three lists from the post-merge review, on one branch. Hardware-only and secret-only
verification was out of scope by instruction; so was the security list (the key material
in the removed `app/keystore/secrets.txt` is still in history and still needs rotating).

**The always-failing `ci` artifact step.** `upload-artifact` ran on every `ci` job and failed
every time — GitHub meters artifact storage on private repositories and the account quota was
exhausted, so the step could only ever add a red ❌ and an annotation to a green build. It is
now opt-in (`workflow_dispatch` input `upload_ci_artifacts`, default false, `continue-on-error`,
7-day retention), and the job's real output goes somewhere that always works:
`scripts/ci_summary.py` parses the JUnit XML, the lint XML and the APK sizes and appends a
`$GITHUB_STEP_SUMMARY` table (unit-test totals and failed names, lint findings by severity,
debug APK size, and an explicit line when an artifact was not uploaded). It runs `if: always()`
and exits 0 even when the build failed, so a red job still produces a readable summary.

**Provider credit (Rone).** The attribution sentence lived in six places as six strings. It is
now one constant, `RONE_ATTRIBUTION` in `scripts/rone_assets.py`, imported by all three
producers; `LEGACY_RONE_ATTRIBUTIONS` names the wording it replaced, and `validate_assets.py`
fails on a producer restating the sentence, on an asset field that names Rone but differs from
it, on the superseded wording surviving anywhere in the assets (list elements count — the
walker used to skip strings nested in lists), and on `strings.xml` drift. The six baked
occurrences were rewritten by `scripts/sync_attribution.py` (exact-match, `atomic_write_json`,
idempotent, `--dry-run`), not by re-running the producers, which would have needed a live crawl
and churned unrelated rows. Credit is now visible where the data is read: the Heroes list
(`heroes_provenance`), the Settings dataset card (`dataset_card_attribution`), Hero Detail
(`provenance_statistics`) and Home's tier row (`home_tier_provenance`, shown only when a chip
took the tier fallback). `rone_client.py`'s User-Agent gained a contact address
(`heighxomium@users.noreply.github.com`), which the provider's terms ask for.

**Four stale lane guides.** `exp`, `gold`, `jungle` and `mid` still carried the 2026-11-20 seed
metadata while `roam` had been audited against patch 2.2.23 — including the game facts every
lane repeats: objective timers, the Turtle cap, Lord's spawn rule, turret-shield wording,
battle-spell notes. The four were re-aligned to roam's audited blocks (24 leaf paths each, exactly the
shared ones — lane picks, types, steps and playstyle prose were left alone), bumped to
`version` 1.1 / `updated` 2026-12-09, with a `changelog` entry naming the re-alignment and
recording that lane content itself is still unaudited. `meta.based_on` says the same, so nobody
reads the bump as a content review that did not happen. One real bug came out of it: the Turtle
tracker stopped at 3 because `parseObjectiveTimers` defaulted `max_count` to 3, and the game
allows 4 — `Guides.kt`'s default now matches the audited block. The guides have no producer and
no API path, so the only durable guard is the validator, which now diffs the shared blocks
across all five lanes leaf by leaf and names up to four differing paths.

**Duplicated relationship fields.** `Hero` declared seven relation lists for three relations and
`Item` eleven keys for three; four hero fields were read by nothing, and 23 items' counter lists
went unread because the legacy item-scoped `counters` key held *hero* ids while the loader
preferred the empty canonical `goodAgainst`. Collapsed to one field per relation (TD-013), with
the legacy spellings folded in at parse time so a pre-collapse generation downloaded from the CDN
still resolves, and validator rules that fail on a record storing one relation twice, warn on a
disagreeing pair or a wrong-id-space key, and fail on an id in neither catalogue.
`items/matchup.json` lost 500 duplicate keys (44.8 → 25.8 KB) and both catalogue glossaries now
document the canonical spelling. Five items were the one case the collapse could not settle
mechanically and were dropped rather than merged — the evidence is in `data.md` §4.

**`items.json.patchChanges`.** Decided: it stays asset-only. The ten entries record how each
sidecar was built and what it replaced, which is provenance for a reader of the JSON; the Patch
screen reads item changes from `patches/latest.json`, and surfacing the same text there would
duplicate the hero and equipment manifests `catalog/heroes.json` already publishes. The dangling
pointer was fixed: entry 8 named a `docs/main/items_portraits.md` that was never written and now
names the portrait path, the fetch stage and the validator check.

Counts after this round: **398 Python tests in 16 modules**, **300 JVM test methods in 47 files**,
`validate_assets.py` passing with the same nine warnings as before it (two talent labels, seven
curated portraits, three unfetched equipment icons). The Kotlin edits are not compiled locally —
no JDK in this environment — so CI is the gate, as recorded in TD-010.

### 2026-12-09 — `python-tests` failed on ruff: findings the attribution commit introduced

Both runs for `6492cb6` failed at the *Lint the Python tooling* step, before the unit tests
ran; the `ci` job failed at the same step, and its new summary step still succeeded and
reported the stages that never ran — which is what `ci_summary.py` is for. Three findings,
all from the attribution commit `a66458c`, none of them a logic error:

- `build_hero_rankings.py` (`I001`, both import branches): patching `RONE_ATTRIBUTION` into
  the producer's dual try/except import block added it as its own statement above the
  existing `iso_utc` one. Two plain imports from the same module must share a statement;
  the aliased imports stay separate, which is why the block looked sorted before. Fixed
  with `ruff check --fix`, which merged `iso_utc` into the `RONE_ATTRIBUTION` statement and
  left the alias statements and the fallback branch alone.
- `test_sync_attribution.py` (`RUF001`): the round-trip fixture used a literal RIGHT SINGLE
  QUOTATION MARK in a hero name, which the rule reads as a typo for a grave accent. The
  character is the point of the fixture — the assets really do carry it — so it is now
  written as `\u2019`: the same code point reaches the file through
  `json.dumps(..., ensure_ascii=False)`, the source has no ambiguous literal, and nothing
  is suppressed.

The cause was environmental: ruff was not installed in the working environment, so "clean"
meant "line length and unused imports checked by hand". It is installable after all —
`python3 -m venv` plus `pip install ruff==0.17.6`, since PEP 668 only blocks system-wide
installs — and `ruff check scripts` is now part of the local pre-push loop rather than
something CI discovers.

### 2026-12-11 — provider credit consolidated behind an "API source" link

Supersedes the credit *placement* recorded on 2026-12-09 (§1, "CI step summary, provider credit,
and the data/content list"). The sentence itself is unchanged and still single-source; it is no
longer printed beside the data.

**What was asked for.** Move the Rone Arena mentions to Settings → Data status & troubleshooting,
refined into a walk-around: every mention becomes a very small clickable **"API source"** text that
opens that section. Three decisions came with it — arriving expands the Data status card and scrolls
to it; the Game-datasets card's credit folds into the same block, so the app has one credit rather
than two; and the label is just "API source", with no rank scope, trailing window or snapshot date
left beside the data (TD-014).

**What changed.** `ApiSourceLink` (`AcademyComponents.kt`, an `AppTextButton` so the touch target
stays at `AppDimens.TouchTargetMin`) now renders at 13 tagged call sites: Heroes
(`heroes_api_source`), Home's tier row (`home_tier_api_source`, still only when a chip fell back to
a tier), Hero Detail's COMBOS / skills / META STANDING / measured rates / 7-day trend / builds /
emblem / Academy footer / Matchups cards, and Item Detail's EQUIPMENT DATA and MEASURED USAGE
sections. Seven string resources were deleted (`source_rone`, `provenance_measured_rates`,
`provenance_statistics`, `heroes_provenance_credit`, `home_tier_provenance`,
`dataset_card_attribution`, `provenance_skill_text`) and five added (`api_source_link`,
`settings_data_sources_title` / `_credit` / `_rone` / `_other`), so `strings.xml` holds 125 strings
instead of 127. The data-driven lines went with them: `reference.attribution` on three Hero Detail
cards and the Item Detail Usage tab, `academy.catalogue.attribution` in the EQUIPMENT DATA header,
the Matchups tab's joined source/rank/window/updated line, and the META STANDING subtitle built
from `Hero.tierSource`/`tierUpdated`. Those fields are parsed but no longer rendered, joining
`trendAttribution` and `counteredBySource`; `matchupDataSource` still gates the Matchups groups.
`ProvenanceLine` keeps one caller, the credit block.

**The trade-off, recorded rather than decided silently.** `links.md` §4 has always read Rone's terms
as requiring a visible credit *wherever* its data is shown. The app now names the provider one tap
away. That is the owner's decision, written into §4 with the fallback the terms already allow — the
short form "Data: Rone Arena API" beside each surface — should the operator read the clause
strictly. Datasets, the CDN mirror, `readme.md` and `overview.md` still carry the full sentence, so
the departure is confined to the app's screens.

**One mention that was prose, not a credit.** The Roam guide's `blessing_unlock` mechanics note read
"the bundled 2.2.23 data and Rone Academy docs both state a 1000-Gold unlock", and it renders on
Home, so it now says "the in-app Academy reference": the note is about two sources disagreeing, and
the provider's name was not what made it useful. The guides' `meta.based_on` and `meta.source_audit`
still name MLBBDex and Rone — provenance records, parsed and never rendered, like
`items.json.patchChanges`.

**Also corrected.** `readme.md` carried neither data credits nor an independent-fan-project line,
although `links.md` §4 said it did; both are there now.

**Gates.** `validate_assets.py` keeps the single-source rules and adds three: the consolidated block
must print `RONE_ATTRIBUTION` verbatim and keep naming MLBBDex, the wiki and CC BY-SA; the
`api_source_link` label must exist; and **no other string resource may name the provider**, which is
what stops a second credit creeping back onto a screen. `--strings-xml PATH` points those rules at a
copy so the harness can exercise them (4 new tests). `sync_attribution.py` is unchanged — it only
ever rewrote asset fields, never `strings.xml`.

Counts after this round: **402 Python tests in 16 modules**, **307 JVM test methods in 48 files**,
`validate_assets.py` passing with the same nine warnings as before it (two talent labels, seven
curated portraits, three unfetched equipment icons). The Kotlin edits are not compiled locally — no
JDK in this environment — so CI is the gate, as recorded in TD-010.

### 2026-12-11 (later) — `ci` failed on one Compose test: a tap below the fold

Run `48709653205` for `e4b8fd6` failed at *Unit tests, lint and debug build* with exactly one
test: `HomeScreenInputsTest.aPickThatFallsBackToItsTierLinksToTheConsolidatedCredit`,
`expected:<1> but was:<0>`. The Kotlin compiled, the other 306 JVM methods passed — including the
new Hero Detail and Settings ones — and `python-tests` was green in 36 s.

The cause was the test, not the code. `performClick()` injects a tap at the node's coordinates and
does not scroll, so Home's tier link — several cards down a `verticalScroll` column, in a
Robolectric window a few hundred dp tall — was clicked in the empty and `onOpenDataStatus` never
ran. `assertExists()` had passed because existence is a semantics question, not a visibility one;
the Heroes list's link sits above its results, which is why the same shape worked there. Fixed with
the house pattern, `performScrollTo().performClick()`, and recorded in `setup.md` §4 next to the
`assertExists` / `assertDoesNotExist` member-versus-extension note: both are cases where copying an
existing test's call shape is cheaper than a CI round trip, because there is no JDK here to compile
against.

The fix took a second round. `performScrollTo()` is an extension in `androidx.compose.ui.test`, and
calling it without importing it is an unresolved reference — run `48710584109` for `959636f` died at
compile time on two lines of the same test, having run no test at all. That is the 2026-12-09
`assertDoesNotExist` failure mirrored: importing a member as if it were top-level, and calling a
top-level extension as if it needed no import, are the same mistake in opposite directions, and only
CI can see either. `setup.md` §4 now names both. A sweep of the whole test source set for extensions
called without an import found this one case and no others.

## 2. Worth noting

- **Image normalisation at build time (wsrv.nl).** Investigated as a way to normalise portrait sizes and formats before bundling; dropped — the bundled WebP set is already uniform and a build-time service adds a network dependency to the asset pipeline for no visible gain.
- **Tracked files that look like a real signing key.** `app/keystore/default.p12` and `app/keystore/secrets.txt` (base64 keystore + passwords) are in the repository since the base commit and are used by nothing. See [`../main/setup.md` §3](../main/setup.md#3-signing-and-the-signer-pin).
- **`POST_NOTIFICATIONS` is declared but never requested at runtime**, so on Android 13+ the foreground-service notification is hidden until the user enables notifications for the app.
- **`heroes/stats.json`** (base stats for 133 heroes) is parsed into `HeroStats` but no screen renders it.
- **`tierSnapshot`** in `heroes/ranking.json` documents the tier method; the app computes tier band sizes and `isMeta` from the live list instead of reading it.

## 3. Open items (as recorded on the roadmap, 2026-11-27, plus later)

Status was recorded on 27 Nov 2026 unless a later date is given; "done" was re-verified against the code on 2026-12-05, and this list was re-verified again on 2026-12-09 during the PR #72 documentation pass.

- [x] Decide whether the ten `items.json.patchChanges` entries should be surfaced on the Patch screen or stay asset-only — **decided 2026-12-09: asset-only.** They record how each sidecar was built and what it replaced; the Patch screen reads item changes from `patches/latest.json`, and rendering the same text there would duplicate the hero and equipment manifests `catalog/heroes.json` already publishes. The dangling pointer is fixed (entry 8 now names `assets/items/portraits/<itemId>.webp`, `build_image_assets.py --stage items --fetch` and `validate_assets.py`). See `data.md` §4.
- [x] Collapse the duplicated hero relationship fields into one canonical pair — **done 2026-12-09, and wider than the 2026-12-09 re-check suggested**: the hero duplication was in the *model* (`bestPartners`, `goodAgainst`, `badAgainst`, `goodWith` declared but unread), while the item side was duplicated in the *data* too — `items/matchup.json` carried up to eleven relation keys for three relations, and 23 items' `counters` lists held hero ids that nothing read. One field per relation per entity now, legacy spellings folded in at parse time so a downloaded pre-collapse generation still resolves (TD-013), with validator rules for a doubled, disagreeing or wrong-id-space relation.
- [x] Consolidate the duplicated guide JSON parsing so screen summaries and overlay execution cannot diverge — done, re-verified 2026-12-09: `GuideLoader.loadAll` has exactly one caller (`AssetGameDataRepository`), and the overlay reads the typed `GuideFile` from that snapshot. `ui/widgets/` contains no JSON or asset reads at all; `GuideModel.kt` is overlay-specific objective maths over the shared model.
- [ ] Visible data-freshness / source-details screen and a consistent stale-data warning. The source-details half landed 2026-12-11 (Settings → Data status & troubleshooting carries the consolidated sources and credit); freshness and stale-data warnings are still open.
- [x] Patch-by-patch review of the Jungle, Mid, Gold and EXP guides — **partly closed 2026-12-09**: the four lanes' shared game facts (objective timers, Turtle cap, Lord spawn rule, turret-shield and battle-spell notes) were re-aligned to the audited roam blocks and are now diffed across all five lanes by `validate_assets.py`; the lanes' own picks, types, steps and playstyle prose are still unaudited seed content, and `meta.based_on` says so.
- [x] Versioned data-update pipeline with integrity checks, rollback and offline fallback — done 2026-12-05 (`DatasetStore` generations + `DatasetUpdater`).
- [x] ABI filtering for release size — done (`arm64-v8a` only).
- [ ] Accessibility, large text, landscape and tablet/foldable layouts verified on real devices.
- [ ] Overlay permission, foreground-service start/stop, notification behaviour and OEM restrictions tested across Android versions.
- [x] **Attribution gaps (2026-12-05)** — all three closed 2026-12-09: (a) the Heroes list, the Settings dataset card **and** Home now carry a credit (`heroes_provenance`, `dataset_card_attribution`, `home_tier_provenance` — the last only when a pick chip actually falls back to a Rone tier); (b) the prescribed sentence *"Data from Rone Arena API (arena.rone.dev). Game data © Moonton."* is defined once as `rone_assets.RONE_ATTRIBUTION`, imported by all three producers, printed verbatim by `strings.xml`'s `provenance_statistics`, and rewritten into the six already-generated fields by the new `scripts/sync_attribution.py`; (c) the User-Agent now carries `contact: heighxomium@users.noreply.github.com`, a reachable address — "contact via repository" pointed at a private repository. `validate_assets.py` fails on any drift, in a producer, an asset or the app's strings. **Placement superseded 2026-12-11:** the credits are consolidated in Settings → Data status & troubleshooting, reached by an "API source" link from every surface that shows provider data (TD-014, §1).
- [ ] **Deferred from the 2026-12-06 canvases** (recorded there, nothing started): anti-synergy group in the Matchups tab; chart period toggles; font-markup rendering in Academy text; remote icon fetching at runtime; source fingerprinting to skip unchanged producer runs (needs a `[DECIDE]` on the fingerprint source); parallel fetch behind a shared token bucket (needs a live API run to validate); lazy per-role guide loading (needs a cold-start measurement on a device).
- Medium-term proposals (not started): rank / server / patch scope filters for matchups and meta statistics; explain matchup direction, sample limits and confidence in the UI; per-hero loadout and draft planning; bookmarks / recently viewed; overlay customisation (size, opacity, position); guide languages and glossary.
- Longer-term proposals (not started): user guide profiles and saved builds; patch-diff history and change notifications; draft assistant with team-composition analysis; local review/training mode; community guide contributions with review, provenance and moderation.

These are proposals, not commitments. Correctness, accessibility and reliability come before more recommendation surfaces.

## 4. Older audits kept for reference

- **Rone Arena source audit (2026-12-04):** provider chosen over the alternatives; hosts
  `arena.fastapicloud.dev` (primary) and `arena.rone.dev` (mirror, same code and data), no key.
  Limits 50 requests / 10 s per IP with a 10 s block on 429, `Cache-Control: max-age=300`, and a
  503 that names a failover host. Free for personal, community, study and own-stream use with a
  visible credit; selling, ads, paid tournaments, sponsored shows and trading need written
  permission (`hello@rone.dev`). A `User-Agent` naming the app and a contact is requested. Scope
  was set to the `/api/heroes*` and Academy groups only. Current terms and attribution obligations are transcribed in
  [`../main/links.md` §4](../main/links.md#4-attribution-obligations) and [`../main/pipeline.md`](../main/pipeline.md).
- **Removed plans and canvases (2026-12-06):** the 2026-12-05/06 plans (`rone-`, `academy-` and
  `ui-dataset-maximization`), the ranking implementation canvas and source audit, the
  `canvas.12062026` collection, and the item-tree / dataset-split / worker-386 / hardening-options
  and quality-sweep canvases were deleted from `temp/` on the owner's instruction. Their outcomes
  are the timeline entries above; their open items are in §3; the hardening research is in
  [`../main/hardening.md` §5](../main/hardening.md#5-resource-and-native-obfuscation--not-in-the-build).
  They remain readable in git history (`git log --diff-filter=D -- docs/temp/`).

- **Matchup coverage audit (2026-11-21, re-verified 2026-11-27):** 133 heroes; every hero has favourable, toughest and ally entries; toughest 3–5 per hero, favourable and ally 4–5; 43 heroes on the MLBBHub fallback; no self-links, duplicates or unresolved ids; `matchupData*` provenance fields consistent. A coverage/shape check, not proof that each recommendation is strategically correct.
- **Portrait audit (2026-11-27):** all local portrait paths resolve for 99 items and 133 heroes.
- **Seed coverage note (2026-12-05):** the bundled seed carries META STANDING for every tracked hero but Academy builds for one hero (122) and no Rone enrichment keys; see [`../main/data.md` §8](../main/data.md#8-seed-vs-bundled-generation-coverage). Do not describe the seed as a full extraction, and do not describe the enrichment data as present before the first `enrich_heroes` run.
