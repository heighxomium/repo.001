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

The two phases `history.md#archive-implementation-plan` had left open were implemented on one branch, behind the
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

**Docs moved with the code** (the `support/docs/main/` rule: if code changes, these change in the same
commit): `structure.md` (repository map, startup, boundaries, tests, change-impact, known
boundaries), `screens.md` (navigation graph, shared building blocks), plus the phase/decision
records at the root (`history.md#archive-implementation-plan` phases 4–6, `history.md#archive-technical-decisions` TD-011/TD-012,
`history.md#archive-engineering-audit`, `history.md#archive-architecture`, `history.md#archive-data-architecture`, `history.md#archive-repository-structure`,
`history.md#archive-repository-assessment`).

**Markdown cleanup in the same pass.** Two claims in `support/docs/main/` described things that do not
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
pointer was fixed: entry 8 named a `support/docs/main/items_portraits.md` that was never written and now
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

### 2026-12-14 — the public dataset mirror is retired from the release workflow

The owner asked why `release.yml` was still mirroring to `heighxomium/repo.cdn` after saying it should
stop. It was: the `assets` stage still held a scope step, a `CDN_SYNC_TOKEN` gate, a checkout of the
CDN repository, `python3 -m scripts.delivery.sync_cdn_assets` and a commit/push of
`repo.001/datasets`, and the dispatch input that gated `ci`/`build` was called `ci_and_sync_cdn`. The
app had stopped reading the mirror when in-app updates moved to the authenticated private path, so the
publisher side outlived its purpose. A push to `main` ran the mirror whenever JSON datasets or the
sync script changed.

Removed: all five mirror steps, the push scope diff (and the `fetch-depth: 2` it needed) and the
`CDN_SYNC_TOKEN` requirement. Renamed: `ci_and_sync_cdn` → `ci_and_build`, because the input gates the
app stages and no longer syncs anything. Dispatch callers must use the new input name. The `assets`
stage now ends at the commit to `main`, and the private dataset publish in the `release` stage is the
only dataset publication path.

Kept deliberately: `scripts/delivery/sync_cdn_assets.py` as a manual step (its path-containment unit
tests still run), and the client-side guard that no source set contains a public dataset URL. The
workflow contract is now an absence — `test_sync_cdn_assets` and `test_mirror_release_assets` fail if
any workflow references the CDN repository, the sync module or `CDN_SYNC_TOKEN`, and
`test_script_layout` lists the sync module as a manual step with no workflow call site. Docs for
pipeline, setup, structure, overview, data, links and scripts updated to say the mirror is retired;
`CDN_SYNC_TOKEN` can now be deleted from repository secrets and its PAT revoked.

### 2026-12-14 (later) — every stage of `release.yml` is dispatchable on its own

The owner asked for all four stages to be runnable from a workflow dispatch rather than depending
on the earlier jobs' success. Before this, `ci` required `needs.assets.result == 'success'`, `build`
required `needs.ci.result == 'success'`, and `release` required `needs.build.result == 'success'` and
read `needs.build.outputs.version`, so one red or skipped stage made the rest unreachable — including
on a dispatch that had explicitly ticked them.

Changed: one dispatch input per stage — `update_datasets` (assets), `run_ci`, `run_build`,
`publish_release` — replacing the combined `ci_and_build`. Every job-level `if` now starts with
`always()` and, on the dispatch branch, reads no `needs.<job>.result`; `needs:` remains only as
ordering. Ticking `run_build` or `publish_release` also runs `ci` (its tests), and `publish_release`
also runs `build` (its pre-flight), but a red upstream no longer suppresses the ticked stage. The
pull-request pipeline keeps its gates unchanged: a broken dataset still stops `ci`, and a failing
`ci` still stops a PR `build`.

Removed the last dispatch dependency on another job's data: `release` used `needs.build.outputs`
for the version, which is empty when `build` is skipped or fails. The version formula now lives once,
in the composite action `.github/actions/release-version`, which both jobs call — so `release`
computes the same tag/versionCode from the same run without reading `build`, and keeps its own proofs
(keystore refusal, reset build, hardening verifier before `gh release create`).

Guarded by the new `scripts/tests/test_release_dispatch.py`: one input per stage with `default:
false`, a dispatch branch with no `needs.`, the PR gates still present, `needs:` lines still naming
each predecessor, the formula present only in the shared action, and no `needs.build.outputs` in
`release`. `pipeline.md` §2 has the new stage table, and setup.md no longer says a publish waits for
`ci`/`build` to pass.

### 2026-12-14 (later still) — the four Supabase workflows merge into `supabase.yml`

The backend side was four files: `edge-function-tests.yml` (path-triggered on `supabase/functions/**`),
`supabase-access-test.yml`, `supabase-publisher-probe.yml` and `publish-private-dataset.yml` (all
manual). The owner asked whether they could be one file. They are now one: `supabase.yml` with four
jobs and a single `task` choice input (`edge-tests`, `access-test`, `publisher-probe`,
`publish-inspect`, `publish`, `publish-rollback`), plus the `access_state` and `expected_epoch`
inputs the last two need.

What the merge preserves, and why it is safe:

- **Trigger shape.** The path filter moved to the workflow level, so a push or pull request still
  starts only `edge-tests` — and every other job's `if` requires `workflow_dispatch` *and* names its
  own `task` value, so no push or PR can reach a job that writes to the live project.
- **The publish's approval gate.** `environment: private-dataset-publish` stays on the publish job
  (environments with reviewers are configured by name, not by file), and so does the epoch
  compare-and-swap: `publish-inspect` prints the epoch, `publish` refuses without it, and
  `publish-rollback` re-activates the predecessor through the same guarded call.
- **The delivery proof.** `LIVE_SWEEP_STRICT=1`, the endpoint refusal probe and the generation-bound
  live sweep are untouched; only the operator-facing strings changed from `mode=…` to `task=…`.
- **The push path sees no secrets.** `edge-tests` is reachable from a fork's pull request, so the new
  `scripts/tests/test_supabase_workflow.py` asserts its job block contains no `secrets.` reference
  and no `environment:`.

The 17 `run` bodies were diffed against the four deleted files: identical except the renamed input
references and one stale sentence about "retiring the public mirror" (retired on 2026-12-14, §1).
The new test also pins that only `release.yml` and `supabase.yml` remain, so a fifth workflow is a
deliberate decision rather than a drift. The dated audits in `support/docs/temp/` still cite the old
filenames; they are records of what was true at the time and were not rewritten.

### 2026-12-14 (evening) — restoring a session leaves the main thread (P1.01)

Register P1.01. `DatasetRuntime.get()` runs inside `MainActivity.onCreate` (and first-use paths in
the boot receiver and the widget service), and first use called `session.restore()`, which read the
encrypted session and then performed a blocking `auth.refresh()` right there — `HttpURLConnection`
with a 10 s connect / 20 s read timeout. With a stored refresh token and an unreachable Auth host, a
cold launch froze the first frame for up to the read timeout. The retry button could reach the same
blocking refresh through `recheckNow()` → `ensureFreshToken()` while the token was near expiry.

Changed, all inside `app/src/main/java/com/mlbb/plus/ui/model/access/`:

- **`restore()` returns immediately.** The Keystore read, the refresh and the encrypted write of the
  adopted session run on the runtime's own scope, with the blocking parts on `Dispatchers.IO`. The
  Activity no longer waits for the network to draw its first frame.
- **`ensureFreshToken()` is a `suspend` function** and refreshes on `Dispatchers.IO`. `recheckNow()`
  — what the locked screen's retry button calls — hands the freshening and the check to the same
  scope instead of running them on the caller, and no longer returns a launch result nobody read.
- **`AuthUiState.Restoring` fills the window the move opened.** For as long as the refresh runs the
  app knows a stored session *may* exist but not who it is, and `mergeAccessUiState` used to read
  that as "signed out" — the gate would have offered the sign-in form to a user who already holds a
  session, for as long as an offline refresh takes to fail. The window now merges to the CHECKING
  lock screen with `signedIn = true` and the working indicator. It unlocks nothing: only a fresh
  `APPROVED` phase permits protected content.
- **Testability.** `SecureSessionStore` gained an internal `SessionStore` interface with the same
  three methods, so the manager can be handed a stored session without the Android Keystore.
  `current` is `@Volatile`, because it is now written from the runtime's scope and read from the UI
  thread.

The lock behaviour is unchanged: the runtime publishes `CHECKING` before restoring, the coordinator
still needs a server answer, and adoption alone never unlocks anything.

Guarded by `SessionRestoreThreadingTest` (new, 5 methods): `restore()` returns before a slow refresh
answers, and neither the Keystore read, the refresh nor the encrypted write runs on the caller's
thread; a pending restore reports `Restoring` and hands out no token; a device with no stored
session ends `SignedOut` without asking Auth; the retry button's check leaves the caller's thread;
an expiry refresh does too. `AccessGatingTest.aRestoringSessionShowsTheCheckingScreenNotTheSignInForm`
pins the merge. `structure.md` §3 gained the launch step, and the JVM test counts in
`structure.md`, `overview.md` and `setup.md` now read 425 methods in 62 files.

### 2026-12-15 — the `ci` job stops uploading artifacts

The owner asked for the artifact upload to be removed from `release.yml`. It had been opt-in since
2026-12-09 (`workflow_dispatch` input `upload_ci_artifacts`, `continue-on-error: true`) because the
repository's artifact storage quota is exhausted and every upload ended in `Failed to CreateArtifact`
— a red annotation on a job whose compile, tests and lint had passed, plus a dispatch box that
existed only to try again.

Removed: the `Upload test, lint & debug artifacts` step in the `build` job (the `debug-and-reports`
bundle of debug APK, lint HTML and test reports) and the input that gated it. Nothing else changes:
`build` still runs the app build, the hardening gate and its job summary, and `ci` still runs the
unit tests and lint — both end with `scripts/ci/ci_summary.py`, which renders test totals and failed
names, lint findings by severity and the debug APK's size, exits 0 on a red build, and is now the
only place `build` reports what it produced. The debug APK stays on the ephemeral runner; the bytes
that ship are built and uploaded by the `release` stage. The Stage 3 banner that had been left in the
middle of `ci`'s step list now sits above `build:`, where it belongs.

Guarded in `scripts/tests/test_ci_summary.py`: no `actions/upload-artifact` or
`actions/download-artifact` anywhere in the workflow, no `upload_ci_artifacts` string, both summary
steps still `if: always()` and still appending to `$GITHUB_STEP_SUMMARY`, and exactly four dispatch
inputs (`update_datasets`, `run_ci`, `run_build`, `publish_release`) — a fifth box now has to be a
deliberate stage. `pipeline.md` §2 and `setup.md` §3 say no artifact is uploaded; the 2026-12-09
entry above is left as it was written, since it records what was true then.


### 2026-12-15 (later) — one dropdown for `release`, and `build` on by default

The owner read the dispatch form and found two problems with it: the four checkboxes' descriptions
overlapped (`run_build` said "…and the release APK/AAB when publishing", `publish_release` said "run
build + release"), so a publish looked like a fifth stage built out of the fourth; and the publish
itself did not check whether the build had passed.

First pass, corrected the same day: all four inputs were converted to `yes`/`no` dropdowns. The owner
clarified the intent — *only* the release stage is a dropdown, `build` starts checked, and `release`
runs on its own while relying on the build — so the form now is:

| Control | Kind | Default | Runs |
|---|---|---|---|
| `update_datasets` | checkbox | unchecked | `assets` |
| `run_ci` | checkbox | unchecked | `ci` |
| `run_build` | checkbox | **checked** | `build` |
| `publish_release` | `yes`/`no` `choice` | `yes` | `release` alone |

Three things follow from that shape, and all three are now what the workflow does:

- **No stage pulls another in.** `build` no longer runs because `publish_release` is set (or because
  `run_build` was ticked), and `ci` no longer runs because `build` was. Each job's dispatch condition
  reads its own input and nothing else. Ticking `ci` is the only way the tests run on a dispatch; the
  pull-request pipeline keeps its `assets > ci > build` gates unchanged.
- **`release` relies on `build`.** `needs.build.result == 'success'` is part of the release job's
  condition, which is exactly why `build` defaults to checked: a dispatch with the form untouched
  builds and publishes. Unticking `build` while leaving `publish_release` on `yes` leaves `release`
  skipped rather than publishing something nothing built. This is the one exception to the 2026-12-14
  "a dispatched job never waits on another job's result" rule, and still only a precondition for
  trying — `release` recomputes the version, rebuilds the APK/AAB and re-runs the hardening verifier
  on the exact bytes it uploads.
- **One value is a string.** A `choice` value is the literal `"no"` / `"yes"`, so a bare
  `inputs.publish_release` in an `if:` or `${{ }}` is truthy even for "no". Every read of it is an
  explicit `== 'yes'` — job conditions, step conditions and the `TASKS` ternary — while the three
  checkboxes stay booleans and are read bare. `test_release_dispatch.py` fails on a bare read of the
  dropdown.

`scripts/tests/test_release_dispatch.py` pins the whole shape: the three checkboxes with their
defaults (including `run_build: true`), `publish_release` as the only `choice`, every read of it
compared, `release` as the only job reading a predecessor's result on the dispatch path, and the
release job still proving its own bytes. `test_build_academy_assets.py` (the `update_datasets` shape)
and `test_release_signing_hygiene.py` (the hardening step's `if:`) follow. `pipeline.md` §2 carries
the control table.

### 2026-12-15 (evening) — the release finally pins the signer, from the keystore it already has

Explaining the hardening (§1 of [`../main/hardening.md`](../main/hardening.md)) turned up a hole the
owner had already tried to close the wrong way: they had set `RELEASE_KEYSTORE_BASE64`,
`STORE_PASSWORD`, `KEY_PASSWORD` and `KEY_ALIAS` in GitHub, and asked whether that replaced `keytool`.
It does not. Those secrets *sign* the build and satisfy the release job's refusal to publish a
test-signed APK; the check that catches a repackaged copy is armed by `EXPECTED_CERT_SHA256` alone,
which is compiled into `BuildConfig` and into the native sentinel. Nothing in the repository ever
computed it — `grep -rn keytool .github/ scripts/` returned no hits, and two documents claimed CI
derived it anyway. So every release built so far shipped `UNPINNED`: `SENTINEL_HAS_PIN=0` compiles the
signer comparison out, `SignerKind.resolve` returns `UPLOAD_KEY` for any non-test signature, and the
hardening step's pin check was skipped — leaving only the renamed-package check, which a repackager
who keeps the package id walks straight past.

Two questions settled the shape. Distribution is **sideload from the release page**, so the certificate
that signs the APK is the certificate that gets installed and the upload keystore is the right source.
Enforcement is **derive the pin in CI when the secret is absent** rather than requiring another secret,
so the owner's existing secrets are enough and a forgotten secret can no longer mean an unpinned
release.

`scripts/security/pin_signer.py` is that step, and it follows the `scripts/` convention (`run(env)`,
no `argparse`). Resolution is `EXPECTED_CERT_SHA256` → the keystore (`KEYSTORE_PATH` + `STORE_PASSWORD`
+ `KEY_ALIAS`, alias `upload`) → a warning and exit 0. It normalises to 64 upper-case hex digits
(colons and case are irrelevant downstream — `hex_equals`, `ignoreCase` and the gate all compare
loosely) and refuses anything else with `::error::` and exit 1: a supplied-but-wrong pin is a mistake
worth failing on, while no pin at all is the honest `UNPINNED` state. The value is written to
`$GITHUB_ENV`, so `build` and `release` each run it immediately after `Prepare the release keystore`
and before their build, and the build steps no longer read the secret themselves. That removal is
load-bearing: a step-level `EXPECTED_CERT_SHA256: ${{ secrets.EXPECTED_CERT_SHA256 }}` resolves to an
empty string when the secret is unset and would have overwritten the derived pin back to `UNPINNED`.

`keystore` was the reason this could be missed twice — the pins of interest are the certificate's
SHA-256, which only `keytool` prints, and `keytool` ships with the JDK the workflow already installs.
The step also tries `-storepass:env STORE_PASSWORD` before the literal `-storepass`, so the password
never lands in the runner's process list, and falls back rather than failing when the older form is
rejected.

Guarded in `scripts/tests/test_pin_signer.py` (14 tests — normalisation, secret-beats-keystore with the
`keytool` runner asserted as never called, the `-storepass:env` → `-storepass` fallback, an unreadable
keystore, a missing `SHA256:` line, `$GITHUB_ENV` export vs stdout, and the invalid-pin failure) and in
`scripts/tests/test_release_signing_hygiene.py` (the pin step runs before the build in both jobs, gated
on `publish_release == 'yes'`, and each job reads the secret exactly once — inside that step).
`hardening.md` §1 and `setup.md` §3 now name the script instead of asserting a derivation that did not
exist, and §1's Play App Signing warning is narrowed to what it is: an override for a distribution this
app does not use, since one pin is compiled into native code and cannot branch per install.

Still open, and unchanged by this: `_pinned_signer_cert()` in the hardening step validates the pin's
syntax only, so a wrong-but-valid fingerprint still passes CI and crashes honest installs at launch.
The real defence remains the signing key itself.


### 2026-12-15 (late) — the app starts checking its own data files

Canvassing runtime hardening produced a table of twelve ideas, four of which the owner asked
for and two of which were worth building. What shipped is the first two; rows 3–5 were
declined on the record. Row 3 (Ed25519-signing the downloaded dataset generations) needed a
long-lived private key on the publishing side — a per-run keypair would be circular, since the
app compiles the public half — and the owner chose to skip it, leaving TLS as the only
protection on the update channel. Rows 4 and 5 (moving more checks into C++, randomised
redundant checks) were declined as friction-for-cost: they buy arm-race time and spend
readability and false-positive surface to get it.

**Bundled-asset digests.** Every file under `app/src/main/assets` now has a recorded SHA-256 in
`integrity/bundled.sha256`, and the app hashes its way through that list once per process
(`BundledAssets`, on `Dispatchers.IO`) and reports the first file that disagrees as
`IntegritySignal.BUNDLED_DATA` → `IntegrityVerdict.DATA_TAMPERED` ("Modified data files"). The
point is not "detect a repackaged APK" — the signer pin does that — but that this check never
looks at the signer at all: it survives an unpinned copy, a copy whose signer check was patched
out, and a half-restored install, and it is the only finding about the *contents* rather than
the certificate.

The manifest is generated by `scripts/security/asset_digests.py` and **committed**, and CI
verifies it in both `build` and `release` before Gradle runs. The step deliberately does not
rewrite a stale manifest: a stale one would mark every honest install as modified, so the
failure has to be loud at build time, and `test_asset_digests.py` fails a pull request that
changes an asset without regenerating it. The `assets` stage, which owns dataset writes, does
regenerate it — and commits `app/src/main/assets/integrity` with the refreshed data, because a
refresh that left the manifest behind would break the next build.

`DATA_TAMPERED` deliberately does not stop the app at launch. `IntegrityGuard` refuses only
what no honest install can produce, and a data mismatch can also come from a manifest that was
regenerated stale — bricking every install to catch that is a worse failure than the one it
prevents. Everything in `BundledAssets` fails open for the same reason: a missing manifest or
an unreadable asset reads `NOT_CHECKED`, never an accusation.

**The ceiling, recorded rather than discovered later.** The manifest travels inside the same APK
it describes, so a rebuild from modified source regenerates it and the check agrees. It catches
the edit-after-build family, not an attacker who builds their own APK. §5 of
[`../main/hardening.md`](../main/hardening.md) says so in the same words.

**The Settings card says it out loud.** A build finding now tints the security card with the
error colour and, above the fold, states "Not the official build", explains that a file inside
the app is not the published one, and prints the release-page address — as plain text, not a
link. The app opens no external intents at all today, and a hardened build is the last place to
add the first one; a tap-to-download needs a deliberate decision about that, not a side effect
of this change.

Two limits belong here. Nothing on the Kotlin side was compiled or run in the sandbox that
produced it — `BundledAssetsTest` covers the parser and the verdict precedence on the JVM, and
CI runs it, but the Android half (asset reads, the new card, the probe wiring) has only been
read, never executed. And the check costs one pass over ~10 MB of assets per process, cached in
memory; if that ever shows up in a cold-start trace, the manifest can be trimmed to the JSON
files, at the price of no longer covering the icons.


### 2026-12-15 (night) — dataset downloads are compressed, and only when asked

Asked whether the whole dataset could be shipped as one `.7z`, the answer was "possible, but 7z is
the wrong container, and the compression is the cheap half". A generation is **75 JSON files,
2.4 MB**, fetched as 75 sequential authenticated requests; the same bytes are **353 KB as zip and
219 KB as solid xz**. Android has no 7z support (`commons-compress` + `xz` for a file the app opens
once), solid blocks forbid ever reading one file out of it, and the container's exotic corners —
absolute paths, odd encodings, multiple streams — would have to be re-validated against the
contract's path rules. So the container idea was parked, and step 1 of a three-step path shipped
instead.

**The server compresses files, opt-in.** `routeFile` now honours `Accept-Encoding` (`q=0` respected,
`*` accepted), sets `Content-Encoding: gzip` and — deliberately — **no `Content-Length`**, because
that header would name the compressed size while the manifest's `size` is the file's. It also sets
`Vary: Accept-Encoding`. Compression happens *after* the object's size and digest are verified, so
what is verified is always the object's own bytes.

**Opt-in is not politeness, it is compatibility.** The app's transport is `HttpURLConnection`, which
decompresses nothing on its own: an unconditional `Content-Encoding` would have been a dataset
update that fails on every installed copy built before this change. Old clients send no
`Accept-Encoding` and receive the exact bytes and the exact length they always did, which the
function's Node test suite now pins.

**The client asks, and decompresses.** `DatasetApiClient` sends `Accept-Encoding: gzip` for streamed
file bodies (small JSON bodies keep `identity`, because they are read into a bounded buffer that
assumes raw bytes), wraps the body in `GZIPInputStream` when the response says gzip, and compares
`Content-Length` with the manifest size **only** when the body was not encoded. What actually
bounds and proves the bytes is unchanged and now load-bearing for compressed responses: the
installer's running SHA-256 and its `entry.size` budget, which a decompression bomb hits and is
deleted by.

Covered by `dataset-delivery.test.mjs` (gzip on demand, `q=0`, the magic bytes, the digest over the
decompressed body, and no encoding for a client that did not ask) and by
`scripts/tests/test_dataset_transport_compression.py`, which pins the Kotlin half as source shape
because no HTTP-level test harness exists for `HttpURLConnection` here: gzip only on the streaming
request, decompression when told, the length comparison gated on "not encoded", the installer's
budget still bounding the decompressed stream, and the live delivery probes still asking for
`identity` so what they assert is what they received.

**Still to do:** the redeploy (done later the same night — next entry) and the app half, which only
reaches users with the next release. Step 2 — fetch 4–6 files concurrently instead of one at a
time — is what makes an update cheap; the content-addressed-blob idea floated in the same
conversation was dropped at the author's request, not deferred.


### 2026-12-15 (later night) — the function is redeployed, and "merged" stops meaning "deployed"

`dataset-delivery` went from version 4 to version 5 with the bundle the repository builds
(20,172 bytes, `7a77d110…`), `verify_jwt: false` unchanged. Deployment is the one step with no
receipt of its own: the connector takes a single inline body and the shell cannot reach the
Management API, so a body pasted by hand is either confirmed by a second opinion or not confirmed
at all. The visible head and tail of the response matched the local bundle byte for byte, which
leaves only the middle — the part the connector omits — unproved.

**So the comparison became a job.** `supabase.yml` now has `function-drift`, dispatch-only: it
rebuilds with CI's esbuild, reads the deployed body with the service key and compares SHA-256 with
the rebuild, in the same script that prints bodies for deployment. Exit 0 is identical, 1 is drift,
2 is "could not compare", and both non-zero values fail the job — an unconfigured secret must
never read as a green tick — with the script's first two lines repeated as a check annotation,
because the log is not always reachable from whatever client dispatched the run.

**The first dispatch is green.** That is the receipt: the function the platform runs is the one this
checkout builds, and the next person to ask "did the deploy happen?" gets an answer from CI instead
of from a paragraph in a history file.

### 2026-12-15 (later still) — an update fetches five files at a time

Step 2 of the same conversation. A generation is 75 files and the installer asked for them one
after another, which is 75 round trips on a phone radio. It now fetches them in windows of five:
the manifest is still pinned to one generation, every request in a window still carries that
generation, and nothing is promoted until every window has streamed, been hashed and matched the
size the manifest declared.

**What did not change, deliberately.** The staging directory, the 64 KiB read block, the running
SHA-256, the `entry.size` budget, the delete-on-reject, "approval expired before install", and the
single atomic pointer switch are the same code. The window is a scheduling detail; the proof of
what may be installed is still a complete, digest-clean set.

**What had to be decided.** Three things a parallel loop forces:

- *Where the approval is checked.* Once per window, from the coroutine that owns the update, not
  once per file from five threads at a time. The predicate is shared state; one caller is cheaper to
  reason about than five. The cost is bounded and stated: a lapse is noticed at the next window
  boundary, with at most four more files already asked for.
- *Which failure is reported.* Requests finish in any order, so the outcome cannot be "whichever
  failed first". Each file returns a ranked result — revocation, unapproved, expired session,
  missing file, bad transfer — and the window reports the strongest, which is what makes two runs
  against the same server produce the same `InstallOutcome`.
- *What the test fake may assume.* It recorded into `MutableList`s and one test asserted the exact
  request order. Both are lies once requests overlap: the recorders became `CopyOnWriteArrayList`s,
  the order assertion became a set comparison, and two new tests carry the proof instead — one that
  peaks at three concurrent requests (pinned to a window of two, a sequential installer could never
  get past one), and one that a lapsed approval stops the second window.

`scripts/tests/test_dataset_parallel_fetch.py` pins the parts the JVM tests cannot be run from here
to prove: the window is a named constant between 4 and 6, the fan-out is `async(Dispatchers.IO)`
awaited inside `coroutineScope`, the promotion still happens once and last, the digest and budget
still bound each file, and cancellation still propagates.

### 2026-12-15 (night, later) — the download log becomes a trace (logging step A)

The question was how to improve the dataset download log and the app's logging in general. The
answer was to separate two things that had been one: a **developer** log (logcat, stripped in
release) and a **player-facing** log (a product feature, kept in release). Step A is the second one.

**What was wrong.** The card showed five lines: "Requesting the active dataset manifest…" and then
the outcome. The 30–60 seconds in the middle — the part a player actually waits through — were
silent, and `DatasetLogLine.Level.FILE` existed without a single caller. The list was `remember`ed
in one composable, so a retry cleared it, rotation or applying a generation lost it, and a restart
erased it: the run you wanted to report was reliably the one that had vanished. Getting it out
meant a screenshot.

**What it is now.** `PrivateDatasetInstaller` reports `InstallProgress` — `Started(generation,
files, bytes)` once the manifest contract holds, then one `FileDone(done, total, path, bytes,
millis, reason)` per file — and `DatasetUpdater` turns those into stamped lines:
`00:01.2  file   6/75  heroes/obsidia.json  41 KB  812 ms`. `DownloadTrace` owns the format (four
kind words, fixed-width column, tenths rather than milliseconds), `DownloadLogStore` owns survival
(300 lines / 64 KB ring file in `filesDir`, appended and trimmed), and the card loads it when
nothing is live. **Copy log** puts the visible lines on the clipboard as text.

**Three decisions worth recording.**

- *Reporting happens on the caller's coroutine, after a window completes.* A `progress` call from
  a worker would race five other workers and print lines in an order that no longer matches the
  manifest. The installer therefore reports from `fetchWindow`, never from `fetchOne`, and a shape
  guard enforces exactly that.
- *The log cannot leak what it never receives.* `InstallProgress` is the only channel a download
  has to the log, and it has no field for a token, a header or a URL. Redaction that has to run is
  redaction that can be forgotten; this one is structural.
- *A broken log file cannot fail a download.* Every store operation swallows I/O failures, and a
  corrupt file reads as empty. The log is evidence, not a dependency.

The clock used for per-file durations is `SystemClock.elapsedRealtime()`, not wall time: a phone
that syncs its clock mid-download would otherwise produce negative durations. This also gave the
installer's long-unused `now` parameter a job.

Covered by `DownloadTraceTest` (formatting, clamping, no tabs), `DownloadLogStoreTest` (survival,
ring trim, corrupt file, level round-trip), three new `PrivateDatasetInstallerTest` cases (order,
per-file reporting, nothing reported before the contract holds) and
`scripts/tests/test_download_trace.py` (13 shape guards).

### 2026-12-15 (night, later still) — one door to logcat (logging step B)

Step A gave the player a log. Step B is the other audience: the developer log, which was thirteen
`android.util.Log` calls with two vocabularies — `"GameData"` spelled out in five files and a
`private const val TAG` in a sixth — and a release build that kept all of it.

**One facade.** `Diag` (`app/src/main/java/com/mlbb/plus/Diag.kt`, ~40 lines, no dependency) has
three areas — `data` (`GameData`), `overlay` (`Overlay`), `dataset` (`Dataset`) — and every message
is a lambda: `Diag.data.e(failure) { "$path parse failed" }`. Fifteen call sites moved; nothing
outside `Diag.kt` mentions `android.util.Log` any more, and a guard fails the build if that changes.

**The release half is the point.** `BuildConfig.DEBUG` is a compile-time constant, so in a release
build the debug branches fold away, and a new `-assumenosideeffects` rule for `Log.v`/`Log.d` makes
it certain: the calls and the messages they would have built are gone from the APK. `Log.i`/`w`/`e`
are deliberately kept — they are what a bug report is made of — and the rule says so where someone
editing it will read it.

**Why not a library.** The shortlist was Square's `logcat` (active, tiny, no stack trace for tags),
Timber (last release 2021), Kermit (multiplatform), and kotlin-logging/Logback (JVM server-shaped;
Log4j2 needs `MethodHandle.invoke`, Logback 1.4+ needs Java 11). None of them solves a problem this
app has: one module, a dozen call sites, no multiplatform ambition. `Diag` is the facade that would
make swapping one in a single-file change, which is the actual requirement.

`DiagTest` proves the tags, levels, throwables and lazy messages under Robolectric;
`scripts/tests/test_diag_logging.py` pins what a unit test cannot see — one door, lambdas not eager
strings, `v`/`d` guarded while `i`/`w`/`e` are not, and the proguard rule that deletes exactly the
two levels it should.

### 2026-12-15 (night, last) — the crash and the blob (logging step C)

Steps A and B gave the player a log and the developer a door to logcat. Step C is what happens when
the app dies: a crash on someone's phone otherwise exists only on that phone's logcat, and nothing
here uploads anything.

**The crash is written before the process goes.** `CrashLog` is armed in `MLBBPlusApplication`, after
the integrity gate and only for a build that ships (`if (!BuildConfig.DEBUG)` — a developer's crash is
already on their logcat, and that `Application` deliberately stays side-effect-free under Robolectric).
The handler writes a bounded block to `filesDir/crash-log.txt` — header, message, 40 stack lines of
300 characters, newest crash only — and then **calls the handler it replaced**, always, from a
`finally`. Swallowing would trade a visible crash for a silent restart loop; a handler that throws
while recording would kill the process twice, so every write sits inside a `try`. `CrashLogTest`
proves the delegation twice: on the happy path, and with a directory where the file should be. The
download ring also gets exactly one marker line — `!! crash  <class>: <message>` — so a run that died
does not simply stop mid-trace; the forty-line stack stays in its own file, where the ring's trimming
cannot evict it.

**Then the blob.** `Diagnostics.text(context, verdict, atMillis)` is one bounded block (32 KiB,
12 KiB of log tail, 8 KiB of stack head): version and build type, device and Android version, the
integrity verdict, the download log and the last crash. It is reachable from **Settings ▸ HELP ▸ Copy
diagnostics** and leaves by the clipboard only — no share sheet, no file, no upload, no new
permission. It is given a context and a verdict string and nothing else, which is why it cannot leak
the session token or the account: there is no account in scope to leak. `DiagnosticsTest` states
that as an assertion (`@`, `token`, `Bearer`, `supabase` absent from the output) rather than a
comment, and `scripts/tests/test_diagnostics.py` keeps the clipboard the only exit and the parameter
list down to three.

`hardening.md` §1 gained both the release-build logging rule and this crash rule, and its release
checklist gained the one check that distinguishes the two ways a crash handler fails: crash the
installed build on purpose and read `files/crash-log.txt` back — a silent handler shows nothing
there *and* no crash dialog.

### 2026-12-15 (night, closing the loop) — what the first green ci found

Three PRs merged today without `ci` ever running. `assets` failed first, on a Python lint error
that predated them (`ruff check scripts`, twelve findings: shebangs without executable bits, an
ambiguous `l`, an unused import, a nested `with`), and on a pull request `ci` requires `assets` to
succeed — so `:app:compileDebugKotlin` had not run since the dataset steps landed. The first
pipeline that reached it reported, in order:

1. `PrivateDatasetInstaller.fetchWindow` never compiled: `minByOrNull { it.rank }` over
   `mapNotNull { it.outcome }`, but the rank lives on `FileOutcome`. Selecting over the files
   rather than over their outcomes is what the rank was always for.
2. `CrashLogTest` had one `assertTrue(condition, "message")` — JUnit 4 wants the message first.
3. Four failing tests, none of them from today's logging work and all of them latent since steps
   2/3: a `bytes()` literal that read 2.4 MB where 2_411_230 bytes is 2.3 MB (now the live
   dataset's 2411.3 KiB); `requireExactSet` comparing sequences, so an *identical* but unsorted
   manifest failed with `missing [], extra []` — a message that names no problem; and two
   `BundledAssetsTest` expectations in the wrong pair order (the parser is right: sha256sum writes
   digest first).
4. Then, one round later, the set comparison quietly accepting a duplicated *expected* path, which
   the existing test caught. It now has its own violation.

The lesson is in the ordering: a red tooling lane does not mean "the tests are fine, just the
linters are cross", it means nothing downstream ran. `assets → ci → build` is a chain for exactly
this reason, and the three logging PRs are the demonstration.

### 2026-12-15 (night, the last one) — `scripts/`, `supabase/` and `test/` move under `support/`

The root of the repository now names what the repository *is* — `app/`, `docs/`, `support/` — instead
of listing its tools one at a time. `scripts/` became `support/scripts/`, `supabase/` became
`support/supabase/`, and the captured Rone API set `test/` became `support/test/`.

**`support/` is a package, not a folder.** `support/__init__.py` is what keeps every step a module
path — `python3 -m support.scripts.validation.validate_assets` — and lets a test import
`support.scripts.security.pin_signer` without a `sys.path` dance. The alternative (leave the code
where it is and put a symlink or a `PYTHONPATH` shim at the root) would have kept the commands
working and the layout lying.

**What the move actually touched,** because "just move the directories" is never just that:

- every `parents[N]` in the tree gained one level — 37 of them — since they walk *up* to the repo
  root, and the whole tree went one level down;
- every import went from `scripts.…` to `support.scripts.…`, which also moved `ruff.toml`'s
  per-file-ignore globs and `known-first-party`;
- the workflow's test command gained `-t .`, so discovered modules keep their fully-qualified names
  instead of being importable only by bare filename;
- `support/supabase/functions/tests/*.test.mjs` needed **nothing**: those fixtures are found with
  `new URL("../../../scripts/testdata/…", import.meta.url)`, and the whole subtree moved together,
  so the relative path stayed true. (Verified: 63 Node tests pass.)
- `PrivateDatasetContractTest.kt` did need changing — it looks for
  `support/scripts/testdata/private-dataset/contract.json` from candidate roots, a *runtime* path,
  not a comment. That is the one Kotlin file whose failure would only have shown up in `ci`.
- docs: the repository map in `structure.md` now shows `support/` with its three children; the
  commands in `setup.md`, `pipeline.md`, `overview.md` and both readmes follow; `support/docs/temp/` keeps
  its old paths on purpose, because a log is a record of what the paths were then.

**The one thing that got worse.** The Supabase CLI looks for `./supabase` in the current directory,
so from the repository root it now needs `supabase --workdir support …`. Nothing in this repository
calls the CLI (deploying is the Management-API path in `deploy_private_dataset.py`), so no lane
changed; `support/supabase/README.md` and `setup.md` §7 say it where someone will read it.

Verified after the move: 662 offline Python tests, 63 Node tests, `ruff check support` clean,
`python3 -m support.scripts.validation.validate_assets` → *All checks passed (9 warnings)*, and
`python3 -m support.scripts.security.asset_digests` → *1130 bundled asset digests match*.

### 2026-12-15 (night, the lock screen) — the sign-in form gets a brand, and "Remember me" gets a meaning

The gate was a settings page with a title bar: "Access / Sign in to load the game datasets", a status
card with a paragraph, a form labelled "Email and password", a text button for sign-up. It now looks
like a lock screen (reference: the owner's mock): the **brand mark in a gold ring** where the top bar
was — the launcher foreground vector inside a circle, because the adaptive icon's composed form would
paint a square inside it — then **one bordered card**: *Welcome back!*, a subtitle, the address and
password fields with their own leading icons, an **eye** that swaps only the visual transformation
(*Show password* / *Hide password* — the typed text is never copied anywhere), one row holding
**Remember me** and **Forgot password?**, the gold primary action and an outlined **Create account**,
and the test-phase notice where it has always been. Below the card, a hairline row says *powered by
Supabase*.

**"Remember me" is not decoration.** The app already wrote every session to the encrypted store, so a
checkbox needed a real meaning: it now travels with the sign-in call
(`AccessGate -> AppRoot -> AppNavHost -> MainActivity -> DatasetRuntime.signIn(email, password, remember)`)
and `DatasetSessionManager.adopt` — the single place a session is written — consults it. Unticked
clears the store instead of writing it (so a previous account's session cannot outlive the choice),
the current process keeps working, and the next cold start asks for the password. A token refresh
goes through the same function, so an hour later it still cannot resurrect what the user chose not to
keep. It defaults to **ticked**: an unticked default would sign most people out at the next launch,
and the data they came for only loads with a session. `SessionPersistenceTest` holds all of that, and
`AccessGateTest` holds the other half — that the checkbox's value is what the form passes on, and that
the eye changes nothing about what is sent.

**What was removed, deliberately.** The gate's `AppTopBar` (and `access_title`, `access_subtitle`,
`access_sign_in_title` with it — the badge and the card's heading say the same thing better), and the
status card *for a signed-out device*: it answered a question only a signed-in device is asking, and
two paragraphs about access above a sign-in form is how a lock screen starts to read like a warning.
Every phase still has its card and its tag when it matters — checking, denied, unavailable, approved.

The *powered by Supabase* line is one string resource (`access_powered_by`) and one glyph; the backend
is a Supabase project, the name tells a reader nothing the APK does not, and dropping or rewording it
is a one-line change if that ever stops being true.

### 2026-12-15 (night, the shelves) — `/docs` moves into `/support`

The repository root now holds two things: `app/` (the Android module) and `support/` (everything about
it — the pipeline, the backend sources, the captured API set, and now the documentation). `docs/main/`
and `docs/temp/` became `support/docs/main/` and `support/docs/temp/`; the root no longer has a
directory that exists only to describe the other two.

**Why.** The rule the last move wrote down — `app/` is the application, `support/` is everything that
is not the application — had one exception left, the folder full of claims *about* both. A docs page
is not a third thing; it is the pipeline's and the app's own reasoning, and it moved to where the
reasoning lives.

**Mechanics.** `git mv` of the whole tree, then 84 files of references rewritten to the full path
(`support/docs/main/hardening.md`) rather than the relative one — the same discipline as the module
paths, so a comment in `app/src/main` or a workflow can be followed from the repository root.
`support/scripts/tests/test_docs_layout.py` and `test_hardening_lanes.py` read the spec by path and
were updated; the layout test gained `test_the_documentation_lives_under_support`, which fails if a
`docs/` directory ever reappears at the root. Inside the tree, sibling links (`../main/setup.md`,
`../temp/history.md`) needed nothing; the four links that climb out (`app/build.gradle.kts` ×2,
`.github/workflows/release.yml`, `.github/workflows/supabase.yml`) gained a third `../`.

**One link repaired on the way.** `history.md` still pointed at `../../test/README.md`, which the
previous move had left dangling at `test/README.md` — nothing checked it, because the link test only
follows `archive-` anchors. From `support/docs/temp/` that path now lands on `support/test/README.md`,
so it is kept as written. An ad-hoc sweep of every relative link in all 19 markdown files (154 links)
found no other broken target.

**Unchanged on purpose.** The dated records keep saying `docs/…` where they describe the repository as
it was on their date; the current pages (`main/`) and every code comment, workflow comment and test
use the new path. `test/` fixtures were not touched, the app did not change, and 662 → 663 offline
tests is the one new assertion.

### 2026-12-15 (night, two defects the device found) — a download that survived the tab, and data that appeared

Two reports from a real device, one morning after the sign-in restyle: a dataset download stopped
when the user switched from Settings to Home, and the app showed no datasets at all — neither after
updating nor on a fresh launch. They had nothing to do with each other except their cause: a value
the app was holding in the wrong place.

**The download belonged to a composition.** `DatasetUpdateCard` launched it with
`rememberCoroutineScope()`, which ties the coroutine to the composable: `NavHost` disposes the
Settings destination the moment another tab is selected, the scope is cancelled, and the installer
— mid-`/file` fetch, with the server already having answered — died with it. Nothing was corrupted
(the install is staged and activated atomically), but the transfer had to be started again from
zero, and a 75-file generation on a phone is not something to redo because someone looked at a hero.

The fix is where the work lives, not a retry: `DatasetUpdateRunner` owns one `DatasetUpdateController`
and a `SupervisorJob` scope that no screen can cancel. `DatasetUpdateCard` is now a *view* of
`DatasetUpdateState` — running, succeeded, message, capped log lines, the version rows read back
after installing — and its button only asks the runner to start. So the run continues while the user
reads a hero, and coming back to Settings shows the same progress, the same log and the same "Apply
now" offer. Two taps cannot start two installs (the second is ignored: two staged generations would
race the activation pointer), and a failed run leaves the object usable for the next tap. The messages
moved to `strings.xml` because the controller — unlike the card — has no `stringResource`.

**The data was published where Compose could not see it.** `MainActivity` defers the dataset load to
the first *approved* access emission, so the frame that sees the approval composes while the parse is
still running; `AppRoot` captured `snapshotGate.snapshotForComposition()` in
`remember(access)`, and `access` never changes again — so the empty snapshot from that in-flight
frame was the one the composition kept, forever. Home drew its "no data" states, the Heroes tab was
empty, and the detail resolver had no ids, with a complete generation sitting in `assets/` or
`filesDir/`. Applying a generation after an update went through the same path (invalidate → recreate
→ load → publish), which is why the second symptom looked like it was about updating.

The fix removes the class of bug rather than the one instance: the gate's lock and the repository's
published snapshot are Compose state (`mutableStateOf`), written through the repository's one
`publish(snapshot)` call, and `MLBBPlusApp` reads `snapshotForComposition()` during composition
instead of remembering it. Anything that publishes — the launch load, an applied generation, a later
refresh — now invalidates exactly the compositions that read it. `AssetGameDataRepository.publish`
is `internal` so a test can publish without parsing the bundled generation; the volatile field and
its KDoc promise ("one volatile write") became "one observable write".

**Tests.** `DatasetUpdateControllerTest` (7) drives the state machine: a run outlives the caller that
started it, the log is in the state while the run is still moving, a second tap cannot start a second
install, a failure keeps the installed data and says why, a reason-less failure still says something,
`clearResult` never hides a moving run, and a fresh run starts with a fresh log.
`SnapshotObservationTest` (3) puts a real composition in front of the real classes and moves them in
the order production does — unlock first, publish second — including the invalidate/re-publish cycle
an applied generation goes through. `DatasetUpdateCardTest` grew from 2 to 7: a run in flight draws
its log with a disabled button, a finished run offers to apply, a failed one says why and stays
usable, and the button asks the runner rather than starting anything itself.

### 2026-12-15 (night, the offline claim) — the docs stop calling the app offline-first

The README opened with "MLBB Plus is an offline-first Android companion". That sentence has been
false since the account gate landed: every screen that shows dataset content needs a signed-in
account the backend has approved, the approval is fresh for 30 seconds and hard-stale at 60, the app
rechecks every 30 seconds, and a timeout or transport error is `Unavailable` — locked, with a retry,
not a fallback to the bundled data. The bundled generation is a *fallback, not an offline mode*, and
the AndroidManifest's `INTERNET` comment had been the only page saying so.

**What changed, and where.** `README.md` — the opening line and a new paragraph stating plainly that
the app is not offline, what the data/access split is, and where the rules live.
`overview.md` — the "offline reference library" framing in §1, the "work offline for core reference"
mission bullet, the "every reference surface works offline" claim in §2, the "offline-first"
principle (now "bundled, not downloaded"), and principle 8 (the app talks to Supabase Auth, `/access`
*and* the Edge function — the old text named one client and "a user action" for all of it). New
**§5.4 "Access decides whether the data is shown"** is the one place the numbers are written down.
`setup.md` — the `INTERNET` row now names the approval check and its recheck, and §6 stops promising
an offline first launch. `pipeline.md` — the diagram says "bundled: no download" instead of "works
offline", the client section counts three kinds of request and says the third is not a user action,
and the sentence that claimed "every reference surface still renders from the bundled generation
while locked, offline or denied" is replaced: while locked the gate hands the composition an empty
snapshot, so nothing dataset-derived renders at all. `structure.md` — the runtime-client boundary
names `DatasetApiClient` and says the app has no offline mode; §3 says a device that cannot reach the
backend never leaves the lock screen. `screens.md` — the locked screen's paragraph says
`access_unavailable` is a lock with a retry, not a fallback. `hardening.md` — "rooted players must
keep the offline promise" became "must keep working"; the Play Integrity lane's blocker is rewritten
(not on Play, no service-account credential — the Supabase backend exists now); and §5's "no server /
no secret worth stealing" became the honest version: the gate decides what the *running app* shows,
the bytes are on the device, a rebuild can ignore the gate, and the only credential involved is the
user's own revocable session. `PlayIntegrity.kt`'s KDoc no longer says the project "has no backend".

**Two small user-facing corrections.** The Settings explainer said "The bundled datasets keep
working offline"; it now says they need no download and that neither the bundled nor a downloaded
generation is readable while the approval is not current. The backlog's "Product constraint:
offline-first" line keeps its 2026-12-05 text but carries a dated note that it stopped being true on
2026-12-15, so the proposals below it are not read as current product rules.

**What was deliberately left alone.** The dated records — this file, the 2026-12-12 review (retired
on 2026-12-15, its open remainder now `todo.md`), the plan sections — still said offline-first where they describe what was true when they were written; that is
what a record is. The pipeline's own "offline" uses (deterministic checks, no-network tests) are
correct and unchanged. No behaviour changed in this pass: `DatasetAccessCoordinator` already did
everything the new text says, and its 30/60/30-second numbers are constants, not prose.

### 2026-12-15 (the register retired) — the review's open remainder moves to `todo.md`

The 2026-12-12 review (`temp.rep.1212.md`, 1,014 lines) had done its job: 28 of its 30 findings were
closed by commit, and only two findings and five operational decisions were still actionable. Keeping
a register alive for that remainder meant every reader paid for 900 lines of closed findings to reach
seven open ones, so the file is deleted.

**What survived, and where.** The seven open items — P1.03 (test-phase signup approves every new
account), P1.04 (bundled bytes are extractable without approval, conditional on the confidentiality
decision) and O.1–O.5 (rollback semantics, storage retention, the unset bucket cap, nine data
warnings, the test-only endpoints) — are now the first section of `todo.md`, "Open work", each with
its evidence, its impact and a closing checklist. The two normative records that code, scripts and CI
cite, `private-dataset-contract.md` and `release-publisher-pin-audit.md`, are appended to this file
(`#archive-private-dataset-contract`, `#archive-release-publisher-pin-audit`) rather than deleted:
eighteen files referenced them by path, and a source comment that cites a document has to keep
pointing somewhere. The closed findings needed no new record — each is already here, under the commit
that fixed it, which is a better citation than a findings list was.

**What changed mechanically.** Eighteen files were repointed from
`…/temp.rep.1212.md#archive-…` to `…/history.md#archive-…`: three Kotlin sources, `strings.xml`, the
Gradle comment, three Kotlin tests, three delivery scripts (including the generated bundle's `HEADER`
constant), three Supabase function files, two Node tests and two docs. The P2.12 anchor `links.md`
cited was never an archived record — it was one finding in a section — so that reference became a
dated note in the same sentence. `test_docs_layout.py` now enforces three retained documents in
`support/docs/temp` instead of four, and the folder's readme says the same.

**Why it needed no review round.** Nothing in the deleted file was executable or normative beyond the
two records, and those were transplanted verbatim rather than paraphrased. No app behaviour,
migration, workflow or test assertion changed; the only source edits are comment URLs. The review's
measurements and assessments are not repeated anywhere because they are not live claims — where a
number still matters (the 30/60/30-second approval windows, the 749-object retention sample, the nine
validator warnings) it is now written next to the item that depends on it.

### 2026-12-16 — approval now requires the emailed confirmation link

The temporary test-phase rule — `mailer_autoconfirm=true` plus the `dataset_on_signup_approval`
trigger on `auth.users` — is gone from the live project (`gtevquouqrbubcimpnmn`):

- **Auth settings:** `mailer_autoconfirm` turned off. Sign-up now returns no session (the obfuscated
  user body); a sign-in with an unconfirmed address answers `email_not_confirmed`. `smtp_host` is
  still unset, so the built-in mailer only reaches organization team-member addresses and is capped
  at 2 mails/hour — the setup doc now says this is a prerequisite before opening sign-up.
- **Database:** migration `dataset_email_confirmation_approval` (project version `20261216110352`)
  drops `dataset_on_signup_approval` and adds `dataset_on_email_confirmed_approval()`, fired
  `AFTER INSERT` (only when `email_confirmed_at` is already set) and
  `AFTER UPDATE OF email_confirmed_at` (only when it goes NULL → NOT NULL). Same body as before
  (`ON CONFLICT (user_id) DO NOTHING`), same `SECURITY DEFINER`, `search_path = ''`, INSERT-only,
  EXECUTE revoked from `PUBLIC`, `anon`, `authenticated`. The repo mirror is
  `support/supabase/migrations/20261216000000_dataset_email_confirmation_approval.sql`.
- **Links:** GoTrue's implicit `/verify` appends `type` (`signup` or `recovery`) to the fragment and
  redirects to `site_url`/`redirect_to`; both mail types land on `mlbbplus://auth/reset`, and the
  email's link is steered by `redirect_to` (read from the query string on `/signup` and `/resend`;
  the app now sends it there). `RecoveryLink.Session` carries `fromConfirmation`: a `type=signup`
  link refreshes the handed-back token and adopts the session (`AccountUiState.Confirmed`), a
  `type=recovery` link still opens *Choose a new password*. `MainActivity` hands the URI to
  `DatasetRuntime.openAccountLink` (renamed from `openRecoveryLink`), and a restore that runs
  concurrently with a link sign-in no longer signs the new session back out.
- **Docs and copy:** `setup.md` §7 rewritten for the confirmation policy and the SMTP prerequisite;
  `screens.md` no longer lists the test-phase notice; `todo.md` P1.03 moved to "partly closed" with
  the approval/revocation-process and SMTP checklist items left; the edge function's comment
  explains the confirm-time trigger. No edge-function code changed, so the rebuilt bundle is
  byte-identical to the one already deployed (`esbuild` strips the source comments).
- **Verification:** live triggers `dataset_on_signup_confirmed` and `dataset_on_email_confirmed` on
  `auth.users`; only `dataset_on_email_confirmed_approval` remains in `public` (no anon/authenticated
  EXECUTE); the existing approved account keeps its row and the unapproved account stays unapproved.

### 2026-12-16 — Google sign-in enabled, Gmail SMTP configured (recheck)

A read-only recheck of the live project (`gtevquouqrbubcimpnmn`) after the owner's cloud
configuration:

- **Auth:** `external_google_enabled=true` with a Web OAuth client
  (`665371464704-2cnhplmuifteigrmbm7hgouml22to6jr.apps.googleusercontent.com`), secret stored,
  `external_google_skip_nonce_check=false`, no `external_google_additional_client_ids` (no Android
  client yet). `mailer_autoconfirm` still false; `rate_limit_email_sent` is now 20.
- **SMTP:** `smtp_host=smtp.gmail.com`, `smtp_port=587`, `smtp_user`/`smtp_admin_email` =
  `heighxomium@gmail.com`, `smtp_sender_name=MLBB Plus`, an App Password stored in the dashboard.
  No delivery test has been run yet.
- **Database unchanged:** migration list still ends at `20261216110352
  dataset_email_confirmation_approval`; triggers `dataset_on_signup_confirmed` and
  `dataset_on_email_confirmed` on `auth.users`; `dataset_on_email_confirmed_approval` is the only
  `dataset_*` function in `public` (SECURITY DEFINER, `search_path=""`, no anon/authenticated
  EXECUTE). No `pg_cron` extension, so storage retention (O.2) is still not scheduled.
- **Edge functions:** `dataset-delivery` v7 ACTIVE, `account` v1, `repo001-webhook` v2.
- **Approvals:** `ph.server@pm.me` approved; `heighxomium@gmail.com` confirmed but not approved;
  no new users.
- **Docs:** `setup.md` §7 SMTP row updated to the live configuration, the SMTP paragraph rewritten
  as configured (with the Gmail ~500/day caveat) and a Google sign-in note added;
  `todo.md` P1.03 custom-SMTP item closed with a delivery-test item added. The root `todo.md`
  (Google sign-in handoff, from PR #167) carries the remaining Android scope.

### 2026-12-16 — Google sign-in reaches the client (the password form stays)

The handoff in the root `todo.md` was implemented under the owner's **hybrid** decision: keep the
email and password form, *Create account* and *Forgot password*, and add **Continue with Google**
beside them. Nothing was removed, so no existing screen, string or test changed meaning.

- **Dependencies (catalog only):** `androidx.credentials:credentials:1.6.0`,
  `androidx.credentials:credentials-play-services-auth:1.6.0` and
  `com.google.android.libraries.identity.googleid:googleid:1.2.1`. No repository is added; the Play
  Services artifact ships its own consumer ProGuard rule (it keeps `CredentialProviderPlayServicesImpl`),
  so `app/proguard-rules.pro` needed nothing.
- **Platform half (`MainActivity`):** `CredentialManager.create(this)` — the *Activity*, because the
  provider launches the chooser (`CredentialProviderController` answers
  `GetCredentialUnknownException` "…ensure the `context` parameter is an Activity-based context"
  otherwise) — then `GetSignInWithGoogleOption` with the **web** OAuth client as `serverClientId`
  and the SHA-256 nonce. The result is accepted only as a `CustomCredential` of type
  `GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL` (the button flow's subtype rides inside
  it) and parsed with `createFrom`, which throws `GoogleIdTokenParsingException` on a bad bundle.
  Cancellation and interruption are silent; no-credential, provider failures and a malformed token
  become `AuthFailure.GOOGLE_SIGN_IN_UNAVAILABLE` through `DatasetRuntime.reportGoogleSignInFailure`,
  and sign-out calls `clearCredentialState`.
- **Nonce (`GoogleSignInNonce.kt`):** 32 `SecureRandom` bytes, lower-case hex, fresh per attempt;
  Google signs `sha256Hex(raw)` and the raw value travels to Auth, which hashes and compares it
  (`skip_nonce_check` is off, so a mismatch is a 400).
- **Exchange (`DatasetAuthClient`):** `POST /auth/v1/token?grant_type=id_token` with
  `{provider:"google", id_token, nonce}`, parsed by the existing `parseSession`; the Google token is
  never a bearer token for the dataset endpoint. `classifyError` now reads all three GoTrue refusal
  shapes — legacy `{code, error_code, msg}`, 2024+ `{code, message}` (string `code` only; a numeric
  one is the HTTP status) and OAuth `{error, error_description}` — and maps
  `provider_email_needs_verification` → `EmailNotConfirmed`, `email_exists`/`user_already_exists` →
  `EmailTaken`, `user_banned`/`signup_disabled` → `Unavailable`.
- **Session half (`DatasetSessionManager`):** `signInWithGoogle(idToken, nonce, remember)` reuses
  `adopt`, so storage, refresh, sign-out, the periodic recheck and the approval question are the
  same code as the password path: a Google account is *signed in, still locked* until the
  coordinator's server answer approves it.
- **Gate:** `AccessGateTags.GOOGLE_SIGN_IN`, an outlined `AppOutlinedButton` with
  `AppIcons.BrandGoogle` (Tabler's monochrome mark, tinted by the button), the new
  `access_continue_with_google` / `access_or_divider` strings and a hairline rule; it needs nothing
  typed, is refused only while another request runs, and carries the form's "Remember me" answer.
  The callback is threaded as `(Boolean) -> Unit` through `MLBBPlusApp` → `AppNavHost` →
  `LockedDestinationSlot` → `LockedDestination` → `AccessGate` → `SignInCard`, each defaulted so a
  caller that predates it still compiles.
- **Tests:** `GoogleSignInTest` (token+nonce reach Auth in one call, the session is adopted and
  persisted, remember-me respected, blank token refused, unconfirmed/taken mapping, chooser failure
  reported, nonce freshness and the published `sha256("abc")` vector) and `GoogleSignInGateTest`
  (Google offered beside the password fields, needs nothing typed, reports remember-me, refused
  while a request runs, copy read from the resource contains no claim). The two existing
  `DatasetAuthService` fakes gained the new method.
- **Docs:** `screens.md` §1 and the tag table; `overview.md` (principle 8 amended for the one third
  party, §7 counts refreshed — they had drifted to 425/62 and 402/16 while the tree held 551 JVM
  tests in 77 files and 702 Python tests in 41 modules); `structure.md` (boundary bullet, repo map,
  §6 counts); `setup.md` §2 and §7; `icons.md` (registry 70 → 75, adding the five names that were in
  code but undocumented — `EyeOff`, `Key`, `Lock`, `Mail`, `BrandGoogle`); `links.md` (the Tabler
  wrapper moved to `timoseyfarth/tabler-icons-kmp`; the Credential Manager and GoogleIdTokenCredential
  references added); root and temp `todo.md`.
- **Verification:** Python suite 702 OK. Gradle could **not** be run in the authoring sandbox (no
  JDK, no Android SDK), so the Kotlin half is CI's: on PR #168 the `ci` job (`.github/workflows/release.yml`,
  "Unit tests and lint") compiled the module and ran `:app:testDebugUnitTest` + `:app:lintDebug`
  **green** in 3m29s — every one of the 551 JVM tests, the new ones included. The chooser itself
  cannot be exercised by a JVM test; the device checklist is in the temp `todo.md`.
- **Found while documenting, not fixed:** the approval trigger approves whatever sets
  `email_confirmed_at`, and GoTrue sets it for a Google-verified email, so a Google sign-in is
  auto-approved exactly like a followed confirmation link. That is consistent with the current rule
  but it widens access to anyone with a Google account; the policy decision is recorded in
  `setup.md` §7, the root `todo.md` and P1.03, and changing it is a migration, not a client change.

### 2026-12-17 — autonomous `drafnir`-guided refactoring (Batches 1–4)

Four small, behavior-preserving refactoring PRs (`#177`–`#180`) executed sequentially on
`arena/f9892bfb-repo-001` following the `drafnir` `refactor-loop` workflow (scan, plan, atomic
commits, static safety sweeps, PR CI, merge, post-merge monitoring) using the 15 skills fetched
from `heighxomium/repo.cdn` (`820414b`).

| Batch | PR | Merge commit (`main`) | Scope | PR CI (`Worker (Main)`) | Post-merge build & release |
|---|---|---|---|---|---|
| Batch 1 | [#177](https://github.com/heighxomium/repo.001/pull/177) | `a8b5208017588b7fbf8ef2079326b05ed309ebed` (`2026-12-17T08:10:54Z`) | 21 files, `+276/-146` (`6293025`, `7ff76b3`, `76b90e8`, `b40b84b`, `d3a99a5`) | `50006755218` `success` (prior attempt `50006261754` failed on nullable `AssetIcon.contentDescription`, fixed in `d3a99a5`) | `50007495972` `success` → `v.2026.1217.1090.50007495972` (`2026-12-17T08:15:32Z`) |
| Batch 2 | [#178](https://github.com/heighxomium/repo.001/pull/178) | `3c34ed5359517db51e7d6e22f9a30e8026a96a18` (`2026-12-17T09:01:42Z`) | 18 files, `+31/-44` (`235d198`, `b6ea204`) | `50015219520` `success` (`changes` 5s, `assets` 59s, `ci` 4m1s) | `50016045079` `success` → `v.2026.1217.1092.50016045079` (`2026-12-17T09:06:23Z`) |
| Batch 3 | [#179](https://github.com/heighxomium/repo.001/pull/179) | `6a894a113dd9ced8808564f2624bab0f03743b21` (`2026-12-17T09:06:27Z`) | 10 files, `+88/-43` (`08a1a64`, `de6932b`) | `50016174242` `success` (`changes` 7s, `assets` 1m1s, `ci` 3m28s) | `50016884657` `success` → `v.2026.1217.1094.50016884657` (`2026-12-17T09:10:54Z`) |
| Batch 4 | [#180](https://github.com/heighxomium/repo.001/pull/180) | `af2a8b3497afe05fe2162051f333c8d41655023c` (`2026-12-17T09:12:54Z`) | 8 files, `+1164/-1042` (`cac6de6`, `3064bef`, `5de243d`, `3d9428e`) | `50017065810` `success` (`changes` 5s, `assets` 1m6s, `ci` 4m48s) | `50018041852` `success` → `v.2026.1217.1096.50018041852` (`2026-12-17T09:18:14Z`) |

- **Batch 1 (PR #177) — concurrency, locale, Compose perf, a11y & strings:**
  - `6293025`: fixed `DatasetUpdateController` start race and `DownloadLogStore` newline corruption.
  - `7ff76b3`: formatted percentages, scores, and traces with `Locale.ROOT`; memoized `PatchNotes` meta summary.
  - `76b90e8`: added `LazyList` keys/`contentType`, hoisted skill `Regex`, and persisted expanded hero builds across recreation.
  - `b40b84b`: accessibility improvements, reused `IconTile` and color tokens, and extracted UI strings into `strings.xml` (439 unique entries after Batch 1).
  - `d3a99a5`: allowed nullable `contentDescription` on `AssetIcon` (fixing CI `50006261754` at `ItemDetailSections.kt:186`) and suppressed decorative fallback semantics.
- **Batch 2 (PR #178) — unused imports, remaining `Locale.ROOT`, `Lazy*` `contentType` & widget a11y:**
  - `235d198`: removed 23 unused imports (`SettingsSections.kt` 15, `WidgetLayout.kt` 4, `EnemySpellTracker.kt` 1, `ItemDetailScreen.kt` 1, `PrivateDatasetInstaller.kt` 1, `DatasetSessionManager.kt` 1) and added `Locale.ROOT` to the remaining 5 `.format(` sites (`GuideModel.kt:42`, `IntegritySignals.kt:49`, `GoogleSignInNonce.kt:33`, `PrivateDatasetContract.kt:78`, `PrivateDatasetInstaller.kt:285`).
  - `b6ea204`: added `contentType` to 12 keyed `Lazy*` `items()` blocks (`HeroDetailSections.kt`, `HeroesScreen.kt`, `ItemsScreen.kt`, `HomeSections.kt`, `ItemDetailScreen.kt` ×8) and `role = Role.Button` to 4 floating-widget `.clickable()` sites (`FloatingGuide.kt`, `GuideControls.kt`, `MiniSpellCluster.kt`, `OverlayWidgets.kt`).
- **Batch 3 (PR #179) — theme token consolidation & section-header extraction:**
  - `08a1a64`: added `AppColorTokens.InkOnGold` (`0xFF171717`) in `Color.kt` (reused by `AppDarkColorScheme` and `MLBBPlusTheme` dynamic dark scheme) and moved `TrackerSurfaceCooling` (`0x663A2E0D`) into `MLBBPlusColors.TrackerCooling`. Retained `SupabaseGreen` (`AccessGateScreen.kt`) as an explicitly documented third-party brand mark.
  - `de6932b`: extracted 39 hardcoded section headers and patch card titles into `app/src/main/res/values/strings.xml` (`478` unique entries, 0 duplicates, 0 missing refs) across `HeroDetailScreen.kt` (9), `HeroDetailSections.kt` (1), `ItemDetailScreen.kt` (15, incl. two `STATS` headers and `UNIQUE PASSIVE`/`ACTIVE SKILL` fallbacks), `ItemDetailSections.kt` (1), `PatchNotesScreen.kt` (11), and `HeroesListSections.kt` (2), using `Locale.ROOT` on `.uppercase(Locale.ROOT)`. Preserved test contracts (`"Roam Guide"`, `"BUILDS INTO"`, `"BUILT BY • MID LANE"`).
- **Batch 4 (PR #180) — structural decomposition (zero behavior change):**
  - `cac6de6`: split `HomeSections.kt` (`1,092` → `544` lines) into `HomeSections.kt`, `HomeBriefingSection.kt` (`348` lines), and `HomeExploreSection.kt` (`271` lines).
  - `3064bef`: split `AccessGateScreen.kt` (`958` → `621` lines) into `AccessGateScreen.kt` and `AccessGateSections.kt` (`381` lines); made shared `BrandBadgeSize`, `BrandMarkSize`, and `SupabaseGreen` `internal`.
  - `5de243d`: restored `getValue`/`setValue` delegate imports in `HomeBriefingSection.kt` and split tolerant `org.json` extension helpers out of `JsonLoader.kt` (`779` → `628` lines) into `JsonParsingHelpers.kt` (`157` lines).
  - `3d9428e`: dropped the unused `androidx.compose.foundation.border` import from `AccessGateScreen.kt` and updated `support/docs/main/structure.md` for all 4 new files (`test_docs_layout`: 4 tests OK).
- **Verified clean invariants across the Kotlin codebase:** 0 `!!`, `GlobalScope`, `runBlocking`, `Thread.sleep`, `TODO`/`FIXME`, HTTP URLs, insecure WebView/TLS/file-mode flags, empty `catch` blocks, non-top-level `Regex(`, empty `contentDescription = ""`, or bare `.format(` calls; all `Log.*` routed through `Diag`; `AssetImage` blocks unsafe paths/schemes; `DatasetAuthClient` enforces HTTPS-only, no redirects, and 64 KB cap.
- **Unchanged / deferred (not acted on in Batches 1–4):**
  - Pre-existing CI warnings (identical on PRs `#177`–`#180`): unlocated `Modifier parameter should be the first optional parameter` (`ci: .github#241`), `enableOnBackInvokedCallback` API 33 vs `minSdk 29` (`.github#174`), `targetSdk` advisory (`.github#152`), and 7 dependency version notices (`coil-compose` 3.7.0, Kotlin 2.5.0, `compose-bom` 2026.12.00, `core-ktx` 1.20.0, AGP 9.5.3, Gradle 9.9.4).
  - Every post-merge `build` job logged `SUPABASE_URL and/or SUPABASE_SECRET_KEY are not configured; skipping the dataset publish` (`.github#34`); release page APK publication is unaffected.
  - Remaining files still over 500 lines (`OverlayWidgets.kt`, `BackgroundStartSettings.kt`, `DatasetStore.kt`, `ItemDetailScreen.kt`, `KnowledgeBaseScreen.kt`, `AppComponents.kt`, `Models.kt`, `AcademyComponents.kt`, `DatasetSessionManager.kt`, `JetOverlay.kt`, `SettingsSubScreens.kt`, plus `HeroDetailScreen.kt` and the trimmed `HomeSections.kt`/`AccessGateScreen.kt`/`JsonLoader.kt`) were left intact as future candidates.
  - On-device/emulator visual rendering of PRs `#176`–`#180` was not exercised in the headless sandbox; open ops items stay tracked in [`todo.md`](todo.md).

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
  They remain readable in git history (`git log --diff-filter=D -- support/docs/temp/`).

- **Matchup coverage audit (2026-11-21, re-verified 2026-11-27):** 133 heroes; every hero has favourable, toughest and ally entries; toughest 3–5 per hero, favourable and ally 4–5; 43 heroes on the MLBBHub fallback; no self-links, duplicates or unresolved ids; `matchupData*` provenance fields consistent. A coverage/shape check, not proof that each recommendation is strategically correct.
- **Portrait audit (2026-11-27):** all local portrait paths resolve for 99 items and 133 heroes.
- **Seed coverage note (2026-12-05):** the bundled seed carries META STANDING for every tracked hero but Academy builds for one hero (122) and no Rone enrichment keys; see [`../main/data.md` §8](../main/data.md#8-seed-vs-bundled-generation-coverage). Do not describe the seed as a full extraction, and do not describe the enrichment data as present before the first `enrich_heroes` run.


---

## Consolidation index — 2026-12-12

The following engineering records are retained as historical context. Current implementation documentation remains in `support/docs/main/`; target designs and old validation statements below are not proof of present behavior.

- [ARCHITECTURE.md](#archive-architecture)
- [DATA_ARCHITECTURE.md](#archive-data-architecture)
- [ENGINEERING_AUDIT.md](#archive-engineering-audit)
- [IMPLEMENTATION_PLAN.md](#archive-implementation-plan)
- [REPOSITORY_ASSESSMENT.md](#archive-repository-assessment)
- [REPOSITORY_STRUCTURE.md](#archive-repository-structure)
- [TECHNICAL_DECISIONS.md](#archive-technical-decisions)


<a id="archive-architecture"></a>
## Consolidated record: `ARCHITECTURE.md`

> Preserved from `ARCHITECTURE.md` during the documentation consolidation on 2026-12-12.
> This is a reference record, not new verification or approval. Original status statements,
> line-number citations and proposed workflows describe their original point in time.

<a id="archive-architecture-architecture"></a>
### Architecture

<a id="archive-architecture-status-and-architectural-choice"></a>
#### Status and architectural choice

This document describes the existing application and the target boundaries for a safe reconstruction. The current implementation remains a single Android `:app` module. The recommended architecture is **feature-oriented presentation over a small, explicit data boundary**, using unidirectional UI state flow. It is intentionally not a multi-module Clean Architecture template: a single Android app, bundled datasets, and a small number of platform integrations do not currently justify that build complexity.

The target is an evolution of working behavior, not a claim that every proposed boundary has already been implemented. Current ownership and known migration gaps are marked below.

<a id="archive-architecture-product-requirements-that-drive-the-design"></a>
#### Product requirements that drive the design

- Browse heroes, items, patch notes, Academy reference content, and lane guides while offline.
- Present data with trustworthy provenance, version, and date information.
- Allow an explicit user action to update a complete data generation from the CDN; never leave a partially installed generation active.
- Provide the role-aware floating guide, user-controlled overlay permissions, and persisted user preferences.
- Keep the security/integrity lane independent of game-data and screen logic.
- Preserve existing assets and user-facing routes while allowing the presentation and data layers to be tested independently.

<a id="archive-architecture-selected-architecture"></a>
#### Selected architecture

<a id="archive-architecture-android-application-boundary"></a>
##### Android application boundary

`MLBBPlusApplication` owns process startup checks. `MainActivity` is limited to Android entry-point wiring: edge-to-edge, the launch-time integrity gate, the repository load before the first frame, the ViewModel factory, and the overlay-service intent. It owns no JSON parsing, no gameplay decision, no dataset-update algorithm and no navigation. Composition starts in `ui/AppRoot.kt` (`MLBBPlusApp`); `ui/navigation/` maps typed route keys to feature screens — `AppShell.kt` for the chrome, `AppNavHost.kt` for the destination graph, `AppNavigator.kt` for every navigation action (the only holder of the `NavHostController`), and `AppNavigationState.kt` for the pure route-matching rules behind them.

<a id="archive-architecture-feature-presentation"></a>
##### Feature presentation

Feature packages own screen composition and feature-specific presentation state:

- `home`: selected role/playstyle, guide overview, launcher action.
- `heroes`: hero list, search/filter/sort, hero detail, matchup and build presentation.
- `items`: item list, item detail, recipe/build presentation.
- `patch`: patch note presentation.
- `settings`: settings, data health/update controls, integrity status.
- `knowledge`: static explanatory content.
- `guide`: reusable guide surface and overlay state.

Composable functions render state and emit intents. ViewModels (or smaller state holders where lifecycle/state restoration warrants them) expose immutable `StateFlow` state and accept user actions. Android APIs remain at the platform boundary. Each large screen is split by stable UI responsibility, not by line count: the screen file keeps the header, tab row, state and derived lookups, and a sibling `<Feature>Sections.kt` holds the rows, tiles, cards and sheets as `internal` composables — `internal` rather than `private` so a test in the package can render one section against injected fixtures. Six such splits exist (Home, Heroes, HeroDetail, Items, ItemDetail, Settings).

<a id="archive-architecture-data-boundary"></a>
##### Data boundary

A small repository interface is the only intended owner of application data reads and update commands. Its implementation coordinates:

1. bundled asset sources;
2. the installed, validated dataset generation;
3. typed mapping and cross-reference checks;
4. derived lookup indexes built once per immutable snapshot;
5. user-triggered update and generation installation.

The UI should depend on stable models and repository APIs, not `AssetManager`, file paths, `JSONObject`, or update transport details. Tier, publication status and the shop-recipe ladder are typed at this boundary (`ui/model/HeroTier.kt`, `ui/model/CatalogStatus.kt`) while the raw source strings stay on the records, and every record a reader skips is reported through `ui/model/DatasetDiagnostics.kt` instead of vanishing. The implementation has a `GameDataRepository` contract and `AssetGameDataRepository`, with `GameData` retained as a compatibility facade. Production screens receive a captured `GameDataSnapshot` or explicit inputs, and platform role validation uses repository guide data; the remaining data-source boundary work is separate from eliminating facade reads.

<a id="archive-architecture-android-platform-integrations"></a>
##### Android platform integrations

The overlay foreground service and boot receiver remain in the Android app module because they use Android process/service lifecycle and permission APIs. The service uses the shared repository snapshot for role/type validation and does not fetch network data. The visible guide widget still parses guide assets through `GuideLoader`; consolidating that reader with the repository is a separate follow-up, not an accomplished boundary.

Integrity detection remains an isolated platform/security concern. It does not decide game data or navigation. The policy must continue to fail open on ambiguous device signals and apply its current narrowly defined refusal rules to confirmed build identity/signature findings.

<a id="archive-architecture-asset-production-boundary"></a>
##### Asset-production boundary

`app/src/main/assets` is the shipped runtime snapshot. Python scripts own producing/updating upstream-derived assets; the asset validator owns static dataset invariants. The Android app does not reach upstream game APIs. Any new field must have a source, an additive compatibility rule, producer coverage, validation, and a documented UI use.

<a id="archive-architecture-state-and-data-flow"></a>
#### State and data flow

```text
Bundled JSON / installed generation
              │
              ▼
        Asset/file sources ── user update ──► CDN transport
              │                                │
              ▼                                ▼
        typed mapping ◄──── validated staged generation
              │
              ▼
       repository snapshot + indexes
              │
              ▼
 feature ViewModel: immutable StateFlow state
              │                         ▲
              ▼                         │ intents
       Compose feature UI ──────────────┘
```

The existing update code already stages and validates complete generations before switching the active marker. That atomicity, rollback affordance, URL allow-listing, size limits, and provenance must be preserved in any refactor.

<a id="archive-architecture-alternatives-evaluated"></a>
#### Alternatives evaluated

| Alternative | Decision | Rationale |
|---|---|---|
| Keep all application logic inside `MainActivity` and screen composables | Rejected, and removed | It makes behavior and platform side effects hard to test and encourages duplicate parsing/derivation. The activity is now platform wiring only and the six largest screens are split into feature-owned section files. |
| Multi-module Clean Architecture (`:domain`, `:data`, each feature as a Gradle module) | Defer | It creates more Gradle/build/API overhead than the current one-app product needs. Package boundaries and tests can establish direction first; modules can be introduced only if independent build ownership or team scale requires them. |
| Hilt/Koin dependency injection | Defer | There are few runtime dependencies and no existing module graph that justifies a DI runtime. Constructor-inject pure collaborators and use a small app-level composition point/factory; revisit if object graph complexity grows. |
| Room database for bundled and downloaded reference data | Reject for current requirements | The shipped data is read-mostly, small enough to load as a validated snapshot, and updates are whole generations. A database would duplicate representations and migration work without a demonstrated query or write need. |
| `GameData` global facade as long-term owner | Retain temporarily, not target | Loading and indexes belong to `AssetGameDataRepository`, and the facade delegates to its atomic immutable snapshot. Current production screens and services no longer read facade data; retain it for compatibility/tests until a separate contract-cleanup step. |
| Replace all JSON parsing in one pass with generated serialization | Reject as one-shot change | The existing tolerant reader handles legacy aliases, numeric/string variation, and optional malformed records. A parser replacement must first establish complete compatibility fixtures and measured startup behavior. |
| Keep Python validation separate from Android runtime validation | Retain | Python can check whole-tree and media invariants cheaply before commit; runtime install validation is still required because downloaded data is untrusted. The validators serve different boundaries. |

<a id="archive-architecture-dependency-direction"></a>
#### Dependency direction

Target dependency direction is:

```text
Android entry point / platform services
                 │
                 ▼
       feature presentation ──► domain models and repository contracts
                                            ▲
                                            │
                          data implementation / platform sources
```

Data producers and CI validate the asset contract outside the Android runtime. Neither screens nor view models should depend on implementation-only CDN URL construction or JSON parsers. Security checks should not depend on feature code.

<a id="archive-architecture-error-and-loading-policy"></a>
#### Error and loading policy

- Bundled data should remain available when network update is unavailable.
- Optional missing/malformed records should degrade only where their schema explicitly permits it; required references and generation integrity must fail installation.
- Report update failures to the Settings update log with a useful, non-secret error reason; do not swallow failures silently.
- Compose state must distinguish loading, empty, ready, and recoverable error states where a feature can be unavailable.
- Cancellation must propagate through coroutine work.
- Never include signing secrets, tokens, or private user content in logs.

<a id="archive-architecture-verification-obligations-for-future-migration"></a>
#### Verification obligations for future migration

Each boundary move must preserve the current route set and JSON contracts, add or update targeted tests, run Python asset tests when data/pipeline code changes, and pass Android unit tests/builds in CI. No package-wide move is considered complete based on source inspection alone; compile and test the affected app variant before proceeding.


<a id="archive-data-architecture"></a>
## Consolidated record: `DATA_ARCHITECTURE.md`

> Preserved from `DATA_ARCHITECTURE.md` during the documentation consolidation on 2026-12-12.
> This is a reference record, not new verification or approval. Original status statements,
> line-number citations and proposed workflows describe their original point in time.

<a id="archive-data-architecture-data-architecture"></a>
### Data architecture

<a id="archive-data-architecture-current-source-of-truth"></a>
#### Current source of truth

The shipped application dataset is under `app/src/main/assets/`. It is read offline at startup and may be replaced only through the explicit Settings update flow. Current files are documented per key in [`support/docs/main/data.md`](../main/data.md); producers, refresh order, and validation are documented in [`support/docs/main/pipeline.md`](../main/pipeline.md).

The asset tree contains:

- hero and item catalogues (`catalog/*.json`);
- hero and item sidecars (`heroes/*.json`, `items/*.json`) merged by stable catalogue id;
- `patches/latest.json` and lane guide manifests/profiles/steps;
- Academy reference and equipment tables;
- bundled WebP portraits and icon families, optionally absent where a documented fallback exists.

Hero tiers are structured in the ranking dataset using the published `S+`, `S`, `A`, `B`, and `C` vocabulary; the ranking producer/validator owns the rule. Preserve the dataset's source, scope, timestamp, and tier metadata. `S+` is the current-patch top classification by the existing data rule; do not infer new tier values or modify rates from memory. An item is active only when its catalogue status says active; retired blessing tombstones can remain for stable id/reference behavior but must not be treated as active shop recommendations.

<a id="archive-data-architecture-existing-runtime-pipeline"></a>
#### Existing runtime pipeline

```text
app/src/main/assets JSON
        │
        ▼
JsonLoader / GuideLoader (org.json-compatible tolerant mapping)
        │
        ├── merge catalogue + sidecars by stable id
        ├── default optional fields and reject unusable entries
        └── resolve catalogue relationships
        ▼
AssetGameDataRepository → immutable GameDataSnapshot + indexes
        │
        ├── hero/item by-id maps
        ├── guide reference indexes
        └── measured build usage index
        ├── GameData compatibility facade (legacy callers/tests)
        └── Compose screens / overlay widgets (snapshot or explicit inputs)
```

For updates, `DatasetUpdater` resolves the CDN generation and downloads declared files. `DatasetStore` checks file and cross-reference contracts, stages a complete generation under app-private storage, and flips the active-generation marker only after validation. The prior generation remains available for recovery. The UI is not permitted to bypass this path or read unvalidated temporary files.

<a id="archive-data-architecture-existing-data-guarantees"></a>
#### Existing data guarantees

1. The catalogue id is the identity key; sidecars merge on id, not row order or display name.
2. Optional fields and optional files are default-safe only where the contract says so.
3. Required ids, references, generation stamps, and asset integrity fail validation when broken.
4. Image path resolution has a visible fallback; missing optional artwork does not invalidate the catalogue.
5. Dataset versions and update provenance are shown to users.
6. Python validation checks global consistency; Android runtime validation independently checks downloaded data.
7. Producers fail safely and avoid overwriting good output when upstream capture/update fails.
8. All mutable writes to runtime datasets use a complete, validated generation rather than independent file replacement.

<a id="archive-data-architecture-target-ownership-and-flow"></a>
#### Target ownership and flow

The target keeps raw wire data separate from domain-facing values and from display formatting:

```text
bundled asset / staged generation
            │
            ▼
AssetDataSource / InstalledGenerationDataSource
            │
            ▼
validated wire mapping → typed domain records
            │
            ▼
GameDataRepository → immutable DatasetSnapshot + prebuilt indexes
            │
            ▼
feature ViewModels → immutable UI state → Compose
```

A repository is warranted here because the former `GameData` singleton combined loading, indexing, and global reads. Loading and index construction now live in `AssetGameDataRepository`, which implements the narrow `GameDataRepository` contract and publishes one immutable `GameDataSnapshot` through a volatile reference. The `GameData` object remains as a compatibility facade; current production screens and service role validation have migrated to snapshot or explicit inputs. `AppViewModel` consumes an injected app-state provider for summary and guide metadata; `MainActivity` loads one immutable repository snapshot and `ui/AppRoot.kt` passes it into the app composition, where `ui/navigation/AppNavHost.kt` hands it to every destination. `HeroesScreen` and `ItemsScreen` receive explicit catalogue and patch inputs; the item explorer also receives its Academy data. `HomeScreen` receives its role guide, patch version, and hero index; `PatchNotesScreen` receives patch data, lookup indexes, live heroes, and guides; `HeroDetailScreen` receives the Academy data, item catalogue/index, hero index, and live-hero list; its Academy build components receive `AcademyData` explicitly; `ItemDetailScreen` receives the item/hero indexes, item list, and Academy data; Settings diagnostics receive the same captured `GameDataSnapshot`. `WidgetOverlayService` loads through the same repository, captures a guide snapshot for role/type validation, and starts foreground before loading; the visible guide widget still parses its guide assets through `GuideLoader`. Keep future consumers on the repository/input path, and remove the facade only as a separate contract-cleanup step. Do not introduce a database, mapper framework, or per-file repository interfaces without a specific use case.

<a id="archive-data-architecture-model-and-validation-guidance"></a>
#### Model and validation guidance

- Keep stable domain identity typed (`HeroId`, `ItemId`) when that reduces accidental cross-catalogue joins; do not force wrapper types across every call before compatibility tests exist.
- Model tier as a closed vocabulary at the domain boundary (`S_PLUS`, `S`, `A`, `B`, `C`) while preserving the source string and wire-compatible parser. Invalid required values should be reported, not silently converted to a plausible tier. **Implemented:** `TierBand` in `ui/model/HeroTier.kt` adds `UNPUBLISHED` for a label the producer never published — it keeps the verbatim text, sorts after C and is reported, rather than being coerced into a band. Item availability (`ItemStatus`) and the shop-recipe ladder (`RecipeTier`) are typed in `ui/model/CatalogStatus.kt` on the same rule: raw string preserved, unrecognised value never promoted.
- Represent patch/source timestamps and sample scope explicitly. Do not use an asset refresh timestamp as if it were the game patch date.
- Preserve the active/retired status on items. Keep retired tombstones when their ids are referenced, but filter them out of active recommendations.
- Treat rates as measured data with explicit units and source/scope metadata; avoid mixing fractional rates and percentage points.
- Separate raw and formatted values. UI formats prices, rates, durations, and names; data classes retain normalized values.
- Keep missing image and absent optional enrichment behavior compatible with current fallback rendering.
- Avoid `catch (Exception) {}` and silent record loss for fields that drive required links. Optional row dropping must be observable through validation/log diagnostics. **Implemented:** `ui/model/DatasetDiagnostics.kt` records every skipped record, unreadable file and unmatched sidecar row during a load and publishes the immutable report with the snapshot; Settings ▸ Data status renders it. The tolerant behaviour itself is unchanged.

<a id="archive-data-architecture-parser-migration-policy"></a>
#### Parser migration policy

The application currently uses `org.json` for broad asset mapping and Kotlin serialization for selected contracts (including typed navigation and dataset update response types). This is not automatically a defect: the current parser tolerates legacy shapes, mixed scalar encodings, and malformed optional rows. A future generated-serialization migration must:

1. capture representative assets and edge cases as fixtures;
2. document required versus optional keys per file;
3. compare old and new mapped models for all bundled datasets;
4. preserve compatibility with existing CDN generations or bump the generation schema deliberately;
5. run dataset and app tests before removing the old path.

No change in this PR rewrites or fabricates the game data. Current asset inventory and known exceptions remain in [`support/docs/main/data.md`](../main/data.md).

<a id="archive-data-architecture-data-update-trust-boundary"></a>
#### Data update trust boundary

The CDN is an input source, not an authority to execute code. Downloaded content is treated as untrusted data. Preserve:

- HTTPS and exact host/path allow-listing;
- redirect/URL validation;
- finite request timeouts, retries for transient failures, and per-file size ceilings;
- generation stamp and not-older-than checks;
- JSON syntax, schema, unique-id, and cross-reference validation;
- staging plus atomic activation and rollback-preserving behavior;
- actionable update status/logging without secret values.

No background service, boot receiver, overlay, or screen should independently fetch the CDN.

<a id="archive-data-architecture-current-validation-results"></a>
#### Current validation results

At the time this baseline was recorded:

- `python3 scripts/validate_assets.py`: passed, with nine existing warnings (two recommended talent labels, seven legacy portrait files, and three missing optional equipment icons).
- `python3 -m unittest discover -s scripts/tests -p 'test_*.py' -v`: 402 tests in 16 modules passed in the current worktree.
- `GameDataSnapshot` parity for the typed contracts: 133 heroes and 101 items parse from the bundled generation with `DatasetDiagnostics.EMPTY`, and every record's typed tier/status/recipe value reproduces the previous string rule (`TypedDataContractTest`, `DatasetDiagnosticsTest`).
- Android/Gradle validation was not available in the local environment because no Java runtime/JDK is installed. The missing Android build is explicitly not reported as passing.


<a id="archive-engineering-audit"></a>
## Consolidated record: `ENGINEERING_AUDIT.md`

> Preserved from `ENGINEERING_AUDIT.md` during the documentation consolidation on 2026-12-12.
> This is a reference record, not new verification or approval. Original status statements,
> line-number citations and proposed workflows describe their original point in time.

<a id="archive-engineering-audit-engineering-audit"></a>
### Engineering audit

**Audit status:** preliminary baseline, not a production-release sign-off. The repository/snapshot and production-consumer migrations are in `main`; the feature-presentation restructuring and the typed data contracts landed in PR #72 and are CI-verified. Android release-artifact verification and the on-device audit remain outstanding.

<a id="archive-engineering-audit-scope-reviewed"></a>
#### Scope reviewed

- Top-level source tree, Android module and package layout.
- Runtime asset families, dataset documentation, producer/validator scripts, and current bundled generation.
- Gradle configuration/version catalog, Android manifest, security and native-sentinel layout.
- Existing Python and Kotlin test file coverage, and GitHub Actions workflow definitions.
- Signing-material paths and their release/build references; no secret values are reproduced in this audit.

<a id="archive-engineering-audit-findings-and-dispositions"></a>
#### Findings and dispositions

| Finding | Severity | Disposition |
|---|---:|---|
| Release workflow could continue without upload-key secrets and produce a public-test-key-signed artifact despite test-only policy. | High | Fixed here: missing signing secrets now fail the manual release step before building/publishing. Regression test added. |
| Play App Signing fingerprint override was documented but not wired into the release workflow, which always derived the pin from the upload key. | High | Fixed here: optional `EXPECTED_CERT_SHA256` secret overrides the derived pin; the value is normalized and validated before build. Static regression assertions and `bash -n` check pass. |
| Unused tracked `app/keystore/default.p12` and `app/keystore/secrets.txt` did not match the documented policy; `secrets.txt` included encoded keystore material and password entries. | High | Removed from the current tree; a regression test permits only the documented public test JKS. Treat the associated key as compromised; rotate/revoke if it was used. Historical blobs are not rewritten by this change. |
| Production screen/service reads of the `GameData` facade. | Resolved in this branch | `MainActivity` loads one snapshot and `MLBBPlusApp` passes it to every destination; production screens take snapshot/explicit inputs; `WidgetOverlayService` loads from the shared repository and passes guide data to the overlay. The `GameData` compatibility facade remains for older callers/tests. Current PR CI is the verification gate for the latest branch head. The separate asset-source boundary remains under `ui.model`. |
| `MainActivity` and several feature screens remain large orchestration/rendering units. | Resolved in PR #72 | `MainActivity` is 68 lines of platform wiring; composition, chrome, graph and navigation moved to `ui/AppRoot.kt` and `ui/navigation/`; the six largest screens split into `internal` `<Feature>Sections.kt` files with direct section tests. Verified by CI run `48304761716`. |
| Data freshness depends on curated, versioned snapshots and upstream update workflow. | Medium | Preserve provenance and validation; no unsupported live-patch data edits made. |
| Local Android checks cannot run: Java/JDK missing. | Blocking for local verification only | `./gradlew testDebugUnitTest` exits before Gradle startup with “JAVA_HOME is not set and no 'java' command could be found”. CI is therefore the Android gate: PR #72 head `6eb19d7` passed `ci` (unit tests, lint, debug build) in run `48304761716` after four compile/test fixes recorded in `support/docs/temp/history.md`. |
| First PR CI run exposed a wide-selector layout test constrained by Robolectric's narrower default window. | Fixed and verified | The test fixture now uses `requiredWidth` so the 400dp case reaches the wide-layout branch; the subsequent CI job passed. |
| Ruff was initially unavailable in the base environment. | Resolved | Installed Ruff 0.17.6 into a temporary virtual environment; `ruff check scripts` passed. |

<a id="archive-engineering-audit-verification-run"></a>
#### Verification run

- `python3 -m unittest discover -s scripts/tests`: **327 tests passed** on the PR #72 worktree, including release-signing hygiene coverage.
- `git diff --check`: **passed** before every commit.
- `python3 scripts/validate_assets.py`: **passed with the same nine warnings** on the PR #72 worktree; no asset byte changed.
- Ruff 0.17.6 passed on a prior review; not rerun for PR #72 (no Python change).
- `./gradlew :app:testDebugUnitTest`: **not run locally**; Java/JDK unavailable.
- GitHub Actions for PR #72 head `6eb19d7` (run `48304761716`): `python-tests` **passed**, `ci` **passed** (`:app:testDebugUnitTest :app:lintDebug :app:assembleDebug`); `update-datasets`, `sync_cdn` and `build-release` were skipped because they are dispatch-only. Kotlin JVM tests are now 292 methods in 46 files.
- Android release assemble/bundle and artifact signer verification: **not run**; the release workflow is manual-dispatch-only and requires configured release secrets.

<a id="archive-engineering-audit-security-notes"></a>
#### Security notes

- Do not expose or reuse contents from removed signing-looking files. `secrets.txt` included encoded keystore material and password entries; treat the associated key as compromised and rotate/revoke it if used. Deletion in this branch only removes current-tree copies; it does not erase reachable Git history.
- The tracked `mlbb-test-release.jks` is a documented public test signer, not a production signing credential. The release workflow now refuses to publish unless a separate upload keystore and passwords are configured.
- No external factual game data was changed as part of this architecture/security slice.

<a id="archive-engineering-audit-remaining-audit-gates"></a>
#### Remaining audit gates

1. ~~Inspect the pending PR CI result~~ — done: PR #71 merged green, and PR #72 head `6eb19d7` is green.
2. ~~Extract navigation from `MainActivity` and split feature UI by stable responsibilities~~ — done in PR #72, with the package-level move (`feature.<name>` / `core.*`) still open as a separate rename.
3. Run the manual release compile/bundle/hardening flow with configured signing secrets and inspect artifact signatures before treating the repository as release-verified.
4. Complete the on-device audit: TalkBack, enlarged text, landscape, tablet/foldable, overlay permission and OEM autostart behaviour across Android versions. Nothing in PR #72 was verified on a device.
5. Rotate or revoke the key material that the removed `app/keystore/secrets.txt` still exposes in Git history.


<a id="archive-implementation-plan"></a>
## Consolidated record: `IMPLEMENTATION_PLAN.md`

> Preserved from `IMPLEMENTATION_PLAN.md` during the documentation consolidation on 2026-12-12.
> This is a reference record, not new verification or approval. Original status statements,
> line-number citations and proposed workflows describe their original point in time.

<a id="archive-implementation-plan-reconstruction-implementation-plan"></a>
### Reconstruction implementation plan

This plan turns the repository assessment into verifiable work. It is not a record of a finished ground-up rewrite: phases 0–5 are implemented and CI-verified, while the package-level move, the dependency review, the manual release build and the on-device audit remain open and are marked as such in their own sections.

<a id="archive-implementation-plan-phase-0--discovery-and-baseline"></a>
#### Phase 0 — Discovery and baseline

**Status: complete for the current checkout.**

- Inventory current user-facing flows, Android/Kotlin code, data/assets, Python producers, tests, build config, and workflows.
- Preserve the complete asset/data contract documented in `support/docs/main/data.md` and source pipeline in `support/docs/main/pipeline.md`.
- Record architecture weaknesses and risks in [`history.md#archive-repository-assessment`](history.md#archive-repository-assessment).
- Capture local checks: 402 Python tests pass; asset validation passes with nine warnings; Ruff 0.17.6 passes; Android/Gradle tasks blocked by missing Java.

**Exit gate:** assessment describes actual code/data and marks unavailable checks honestly.

<a id="archive-implementation-plan-phase-1--architecture-and-structure-design"></a>
#### Phase 1 — Architecture and structure design

**Status: design documented; implementation intentionally staged.**

- Select one-module, feature-oriented Compose architecture with explicit repository boundary and immutable snapshots.
- Document responsibilities, dependency direction, alternatives, current-to-target source mapping, and data flow in `history.md#archive-architecture`, `history.md#archive-repository-structure`, `history.md#archive-data-architecture`, and `history.md#archive-technical-decisions`.
- Keep Android module count, dataset formats, routes, and feature behavior stable until the existing app can be built and tested during each move.

**Exit gate for migration work:** architecture decision records match the intended code change; no file-move-only PRs.

<a id="archive-implementation-plan-phase-2--release-and-repository-hygiene"></a>
#### Phase 2 — Release and repository hygiene

**Status: first slice complete in this change.**

- Remove unused tracked `app/keystore/default.p12` and `app/keystore/secrets.txt`; retain only the explicitly public test JKS.
- Fail the automated release workflow before build/publication when upload-key secrets are absent.
- Document that old Git history may still contain the removed material and that real credentials require rotation.
- Add regression tests for release secret gating and permitted keystore files.

**Exit gate:** all new CI runs fail closed without release signing secrets; local developer debug/testing builds remain possible.

<a id="archive-implementation-plan-phase-3--data-ownership-extraction"></a>
#### Phase 3 — Data ownership extraction

**Status: snapshot and repository ownership seam implemented; consumer/source migration remains in progress.**

1. **Complete snapshot publication:** implemented `GameDataSnapshot`; the compatibility facade delegates read-only properties to the repository snapshot.
2. **Repository ownership:** introduced `GameDataRepository` and `AssetGameDataRepository`; the implementation owns loading, index construction, idempotence, and atomic snapshot publication. Existing facade callers remain behavior-compatible.
3. **Compatibility fixtures:** added snapshot consistency/idempotence/isolation tests and a legacy Academy optional-field test; broaden parity fixtures before any parser replacement.
4. **Verification:** PR CI run `48230154134` passed on commit `1b59884` after the Hero Detail consumer migration, including the Android debug unit-test, lint, and debug-build gate. Manual release assemble/bundle and signer verification remain outstanding. Local Android commands remain unavailable because this environment has no Java installation.
5. **Consumer migration:** `AppViewModel` receives an injected app-state provider for summary and guide metadata; `MainActivity` loads and passes one `GameDataSnapshot` into the Compose tree, and `HeroesScreen` accepts the hero list and patch version as inputs; `ItemsScreen` accepts its item catalogue, Academy data, and patch version; `HomeScreen` receives its guide, current patch version, and hero index; `PatchNotesScreen` receives patch notes, hero/item indexes, live heroes, and guides; `HeroDetailScreen` receives its lookup indexes, Academy data, item catalogue, and live-hero list; Academy build components receive explicit `AcademyData`; `ItemDetailScreen` receives item/hero indexes, catalogue, and Academy data; Settings diagnostics consume the immutable snapshot directly; `WidgetOverlayService` uses the shared repository snapshot for role/type validation. Current production feature and service consumers have migrated; retain the compatibility facade for older callers/tests until a separately reviewed contract-cleanup step.
6. Move asset and installed-generation reads behind an explicit data source only where this provides a useful test seam; preserve the current `DatasetStore` validation and fallback rules.
7. Add repository tests for bundled-source fallback, successful generation update, rollback on invalid generation, and cross-reference failure.

**Exit gate:** existing screen behavior remains; both old/new read paths compare equal during migration; no feature imports raw JSON APIs.

<a id="archive-implementation-plan-phase-4--feature-presentation-boundaries"></a>
#### Phase 4 — Feature presentation boundaries

**Status: implemented (PR #72), verified by CI run `48304761716` on head `6eb19d7`.**

- Extract navigation graph from the Activity and reduce the Activity to lifecycle/platform wiring: `MainActivity` is 68 lines (edge-to-edge, launch gate, repository load, ViewModel factory, overlay intent). Composition is `ui/AppRoot.kt`; chrome is `ui/navigation/AppShell.kt`; the graph is `ui/navigation/AppNavHost.kt`; every navigation action is `ui/navigation/AppNavigator.kt`, the only holder of the `NavHostController`.
- Split large screens into feature-private sections only where that creates a stable API/test seam: six `<Feature>Sections.kt` files (Home, Heroes, HeroDetail, Items, ItemDetail, Settings) of `internal` section composables, each rendered directly by a new test against injected fixtures.
- Keep shared design system components generic; move feature-specific cards out of `ui.components`: the hero tier chip is now `ui/screens/HeroTierBadge.kt`, typed on `HeroTier` rather than on a caller-formatted string.
- Preserve overlay service, receiver, permission flow, and role preference state restoration: unchanged, and now owned by `MLBBPlusApp`'s effects instead of the Activity's.
- Still open: the package move itself (`feature.<name>` / `core.*`), which is a rename with no new seam and is deliberately not bundled into this change.

**Exit gate:** destination, search/filter/sort, detail, settings, update, and overlay tests pass; no navigation back-stack regressions. **Met** — every pre-existing test passes unchanged, and route/tab ownership, the detail-id guard and the shell's bar-vs-rail behaviour gained direct tests (`AppNavigationStateTest`, `AppShellTest`).

<a id="archive-implementation-plan-phase-5--typed-data-contracts-and-quality"></a>
#### Phase 5 — Typed data contracts and quality

**Status: implemented (PR #72) except the dependency review, which stays open.**

- Keep `org.json`: no schema moved to Kotlin serialization, because no parity fixture set justifies it yet. The typed work below happened at the domain boundary instead, which is where the ambiguity actually was.
- Add typed tier/status values at the domain boundary while preserving source metadata and parsing legacy formats: `ui/model/HeroTier.kt` (`TierBand` S+/S/A/B/C plus `UNPUBLISHED`) and `ui/model/CatalogStatus.kt` (`HeroStatus`, `ItemStatus`, `RecipeTier`). The raw strings stay on the records; an unrecognised tier keeps its verbatim text and sorts last; an unrecognised item status is *not* treated as available; an unrecognised hero status stays live and is flagged.
- Add explicit diagnostics for malformed required data; retain documented defaults for optional enrichment: `ui/model/DatasetDiagnostics.kt` collects every skipped record, unreadable file and unmatched sidecar row during one load and publishes an immutable report with the snapshot; Settings ▸ Data status shows it (`settings_data_issue_summary`). Toleration and defaults are unchanged.
- Parity: `TypedDataContractTest` asserts the typed values reproduce the previous string rules (labels, band grouping, sort order, the S+ meta rule, `active` availability, the `T1`/`T2`/`T3` badge) for every bundled record and for edge-case labels, so a behaviour change cannot pass silently.
- Still open: the long-composable and runtime-dependency review. Nothing was removed on a scan; the one dependency question that arose (no DI container) is answered in TD-003.

**Exit gate:** full bundled assets parse to the same meaningful records; no fabricated tier/rate edits; all required field/reference tests pass. **Met** — the bundled generation parses to 133 heroes and 101 items with `DatasetDiagnostics.EMPTY`, no asset byte changed in this PR, and the required-field/reference tests pass in CI.

<a id="archive-implementation-plan-phase-6--build-and-ci-verification"></a>
#### Phase 6 — Build and CI verification

**Status: PR CI debug/unit/lint gate passed on head `6eb19d7` (run `48304761716`: `ci` and `python-tests` green); local Android validation is still blocked because this environment has no JDK. Manual release builds remain outstanding.**

- Run `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:lintDebug`, `:app:assembleRelease`, and `:app:bundleRelease` using the pinned Gradle/JDK/Android SDK/NDK/CMake toolchain.
- Keep release hardening checks and require the signer pin in automated release jobs.
- Run Python lint, Python tests, asset validation, native sentinel host tests, and release-signing contract tests.
- Investigate and fix failures; do not turn off checks to get green.

**Exit gate:** actual CI run results inspected; debug and release artifacts built and verified, with release signer confirmed.

<a id="archive-implementation-plan-phase-7--final-audit-and-delivery"></a>
#### Phase 7 — Final audit and delivery

**Status: preliminary audit recorded and updated for PR #72; the on-device audit remains pending.**

- Compare feature inventory against shipped routes and overlay workflows.
- Check data provenance, validation, update atomicity, lifecycle, error handling, security, manifest permissions, and release publication.
- Confirm docs match the final implementation and no secret files are reintroduced.
- Publish the branch in a pull request with verification results and remaining limitations.

<a id="archive-implementation-plan-definition-of-done"></a>
#### Definition of done

A complete reconstruction is done only when the phases above have passed their exit gates, user-visible functionality remains covered, and the final Android build/test results are inspected. Architecture documents and the security changes alone are not a substitute for that work.


<a id="archive-repository-assessment"></a>
## Consolidated record: `REPOSITORY_ASSESSMENT.md`

> Preserved from `REPOSITORY_ASSESSMENT.md` during the documentation consolidation on 2026-12-12.
> This is a reference record, not new verification or approval. Original status statements,
> line-number citations and proposed workflows describe their original point in time.

<a id="archive-repository-assessment-repository-assessment"></a>
### Repository assessment

**Scope:** forensic baseline for the proposed architecture work. This assessment is based on the checked-out source tree, bundled assets, build configuration, tests, workflow definitions, and locally executable checks. It does not claim that an Android build was run.

<a id="archive-repository-assessment-application-overview"></a>
#### Application overview

MLBB Plus is a single-module, offline-first Android companion for Mobile Legends: Bang Bang. The app combines a Compose reference catalogue (heroes, items, patch notes, Academy data, and lane guides) with a floating guide overlay backed by an Android foreground service. Most content is packaged as JSON and WebP assets. A user-initiated updater can install validated JSON dataset generations from the project's CDN mirror. There is no application backend.

<a id="archive-repository-assessment-functional-inventory-to-preserve"></a>
#### Functional inventory to preserve

- Five primary destinations: Home, Heroes, Items, Patch, and Settings; plus the Knowledge Base route.
- Search, filters, sorting, grid/list presentation, and detailed hero/item reference screens.
- Hero lore, abilities, builds, matchups, measured rates, tier bands, patch provenance, and optional enrichment.
- Item price, status, stats, descriptions, matchup links, usage, and recipe/build graph.
- Role guides for Roam, Jungle, Mid, Gold, and EXP; profile and timed-step data feed both Home and the overlay.
- Overlay permission flow, foreground service, boot handling, floating guide controls, enemy spell cooldowns, and display modes.
- Settings for persisted role preferences, overlay behavior, dataset health/update, and integrity status.
- Offline bundled behavior and safe fallback rendering when optional data or media is missing.
- Data producers, source attribution, asset validation, hardening checks, and release automation.

The repository already contains extensive structured data and media. This work intentionally does not regenerate or hand-edit game statistics; those values require source verification and should continue to enter through the documented producer/validation pipeline.

<a id="archive-repository-assessment-existing-architecture-and-boundaries"></a>
#### Existing architecture and boundaries

- **Android:** one `:app` module; Kotlin, Jetpack Compose, Navigation Compose, a ViewModel with `StateFlow`, and Android lifecycle/platform components.
- **Presentation:** screens and reusable UI live under `com.mlbb.plus.ui`; the activity currently owns the navigation host and initial orchestration.
- **Data:** immutable records, JSON readers, guide loading, repository snapshots, and dataset installation live under `ui.model`; `GameData` delegates to the repository as a compatibility facade.
- **Update path:** user-triggered updater resolves a pinned CDN generation, validates files and cross references, stages a complete generation, then switches an active-generation marker.
- **Platform services:** overlay service/receiver and settings helpers bridge Android APIs to UI.
- **Security:** app integrity checks and a small native sentinel are isolated under `security/` and `src/main/cpp/`.
- **Asset pipeline:** deterministic Python producers and a validator manage the data contract; unit tests cover parsing, transformation, validation, and pipeline invariants.
- **CI:** Python tests and asset validation run on pushes/PRs. Release creation is manual and publishes a signed artifact plus a CDN mirror.

<a id="archive-repository-assessment-strengths-worth-retaining"></a>
#### Strengths worth retaining

- One Android module is appropriate for this app's current size and deployment model; there is no evidence that separate Gradle modules would pay for their build and dependency overhead yet.
- The app has a strong offline-first asset story and a validated, staged update mechanism rather than ad hoc partial file replacement.
- Asset producers are replayable and extensively tested; the Python suite now has 402 tests, including signing-hygiene, CI-summary and attribution-sync regression coverage.
- The JSON contract includes source metadata, ids, versions, optional fields, and cross-reference validation.
- Existing UI has broad behavioral tests, including navigation, search, data model relationships, overlay widgets, and security policy.
- The public test signing key is explicitly treated as test-only in the app. The unused tracked `default.p12` and `secrets.txt` were removed from the working tree. `secrets.txt` included encoded keystore material and password entries; treat the associated key as compromised, rotate/revoke it if it was used, and remember that removal does not erase Git history.

<a id="archive-repository-assessment-weaknesses-and-risks-identified"></a>
#### Weaknesses and risks identified

1. **Presentation/data package coupling:** `ui.model` is a mixed-responsibility package. Screen-facing models, JSON mapping, dataset staging, guide parsing, and shared data state are not represented as distinct architectural boundaries. The responsibilities are now separate *files* with typed contracts between them (`Models.kt`, `JsonLoader.kt`, `HeroTier.kt`/`CatalogStatus.kt`, `DatasetDiagnostics.kt`, `DatasetStore.kt`, `Guides.kt`); the package split is still open.
2. **Global data ownership:** `GameData` remains a process-wide compatibility facade, while `GameDataRepository` and `AssetGameDataRepository` own loading and atomic snapshot publication. All current production screens and the overlay service now use repository snapshots or explicit data inputs; `GameData` remains only for compatibility and dedicated facade coverage. Android asset access still shares the existing `DatasetStore`/`JsonLoader` boundary.
3. **UI orchestration concentration:** resolved in PR #72. `MainActivity` no longer contains navigation or app-level side effects — it is 68 lines of platform wiring, with composition in `ui/AppRoot.kt` and navigation in `ui/navigation/` — and the six largest screens are split into feature-owned `<Feature>Sections.kt` files. The residual coupling is the package layout itself (`ui.screens`, `ui.model`), which is a rename and still open.
4. **Parsing compatibility surface:** assets use custom `org.json` mapping, while Kotlin serialization is used for other contracts such as routes and the updater. Keep the data wire-format behavior explicit; do not migrate parsers without parity fixtures for defaults, aliases, and malformed optional rows.
5. **Data freshness:** the app ships a snapshot and does not independently verify whether game data represents the latest live patch. It must show provenance and date, and must not invent a current meta.
6. **Build verification environment:** the local execution environment has no Java runtime/JDK, so Gradle tests and debug/release builds cannot be run here. This is an environment limitation, not evidence that the build passes.
7. **Release signing safety:** previously, a manual release workflow could fall back to the public test key despite documentation saying test-signed artifacts must not be published. This change makes the workflow fail closed when upload-key secrets are missing.
8. **Repository history:** removed signing material remains in prior Git history. Treat the associated key as compromised and rotate/revoke it if it was used; this change does not rewrite history.

<a id="archive-repository-assessment-dependency-assessment"></a>
#### Dependency assessment

The application uses AndroidX, Compose/Material 3, Navigation Compose, Kotlin serialization, Coil, Tabler icons, RootBeer, coroutines, Robolectric, and JUnit. Existing usage provides a reason for each major runtime dependency. Do not add a dependency-injection or persistence framework solely for architectural appearance. Review whether each screen-level dependency remains used during future refactoring; do not remove dependencies based only on a name or on a superficial scan.

<a id="archive-repository-assessment-assets-resources-and-build-assessment"></a>
#### Assets, resources, and build assessment

- Assets are large and intentionally structured: catalogue JSON, per-entity sidecars, guides, image collections, and icon manifests.
- `scripts/validate_assets.py` checks JSON, IDs, cross references, image paths, guide coverage, dataset contracts, and manifest integrity. It passed in this environment with nine documented warnings.
- Python producer tests passed: 327 tests (re-run on the PR #72 worktree).
- `ruff check scripts` passed using Ruff 0.17.6 installed in a temporary local virtual environment.
- `./gradlew testDebugUnitTest` could not start because neither `JAVA_HOME` nor a `java` executable is available.
- Debug and release Android builds therefore remain unverified locally and must be verified in CI or a JDK/Android-SDK-equipped environment.

<a id="archive-repository-assessment-recommended-direction"></a>
#### Recommended direction

Retain the offline data, existing update transaction, Android platform integrations, security behavior, and working user-facing flows. Evolve the source structure in reversible, tested steps toward feature-oriented presentation and an explicit data boundary. Do not attempt a destructive rewrite of screens or datasets without a successful Android build/test baseline. The architecture and migration sequence are in [`history.md#archive-architecture`](history.md#archive-architecture), [`history.md#archive-repository-structure`](history.md#archive-repository-structure), [`history.md#archive-data-architecture`](history.md#archive-data-architecture), and [`history.md#archive-implementation-plan`](history.md#archive-implementation-plan).


<a id="archive-repository-structure"></a>
## Consolidated record: `REPOSITORY_STRUCTURE.md`

> Preserved from `REPOSITORY_STRUCTURE.md` during the documentation consolidation on 2026-12-12.
> This is a reference record, not new verification or approval. Original status statements,
> line-number citations and proposed workflows describe their original point in time.

<a id="archive-repository-structure-repository-structure"></a>
### Repository structure

<a id="archive-repository-structure-current-repository-map"></a>
#### Current repository map

The repository is a single Android app plus its deterministic data and release tooling. This is the relevant source map (generated build outputs, individual portraits/icons, and each JSON fixture are omitted for readability):

```text
.
├── .github/workflows/             CI, dataset refresh, CDN sync, release automation
├── app/
│   ├── build.gradle.kts            Android configuration and variant signing setup
│   ├── keystore/                   public test keystore only (no upload credentials)
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── assets/             JSON catalogues/sidecars/guides and WebP media
│       │   ├── cpp/                native integrity sentinel
│       │   ├── java/com/mlbb/plus/
│       │   │   ├── MLBBPlusApplication.kt
│       │   │   ├── security/       signer/root/debug policy and native bridge
│       │   │   └── ui/             activity, navigation, screens, widgets, data/model
│       │   └── res/                Android resources
│       └── test/                   JVM and Robolectric tests
├── docs/
│   ├── main/                       product, data, pipeline, setup, security documentation
│   └── temp/                       historical notes, working records and engineering plans
├── gradle/                         wrapper and version catalog
├── scripts/                        asset producers, validator, hardening and release helpers
│   └── tests/                      offline Python unit/contract tests
└── README.md                       project overview and engineering reference links
```

<a id="archive-repository-structure-target-package-structure-inside-the-existing-app-module"></a>
#### Target package structure inside the existing app module

The proposed destination is feature-oriented at the Kotlin package level while the app remains one Gradle module:

```text
app/src/main/java/com/mlbb/plus/
├── app/                            application startup and composition root
├── core/
│   ├── model/                      stable domain/value models
│   ├── data/                       repository contracts and immutable snapshots
│   ├── ui/                         design tokens and shared, domain-neutral components
│   └── navigation/                 typed routes and app-level navigation
├── data/
│   ├── assets/                     bundled-asset source and typed mapping
│   ├── datasets/                   manifest, download, validation, staged install
│   ├── guides/                     guide data source and indexing
│   └── repository/                 concrete repository implementation
├── feature/
│   ├── home/                       home/role presentation
│   ├── heroes/                     hero catalogue and details
│   ├── items/                      item catalogue and details
│   ├── patch/                      patch notes
│   ├── settings/                   preferences, updates, integrity presentation
│   └── knowledge/                 Knowledge Base
├── guide/
│   ├── overlay/                    floating guide service and Android window host
│   └── widgets/                    guide widgets shared by overlay and app
└── security/                       Android integrity probes, policy, native bridge
```

Tests mirror ownership under `app/src/test/java/com/mlbb/plus/`; producer and whole-asset tests remain under `scripts/tests/`. Asset paths should remain stable unless the data-format migration explicitly includes a compatible updater manifest and CDN mirror transition.

<a id="archive-repository-structure-why-the-target-is-not-more-modular"></a>
#### Why the target is not more modular

This repository has one installable app, one data pipeline, and no independent feature delivery. A new Gradle module for every package would add build configuration, public API decisions, and CI cost without a current owner or reuse boundary. Kotlin package-level separation is sufficient initially. If the team later needs isolated builds or separately reusable features, the package boundaries provide a measured extraction path.

<a id="archive-repository-structure-current-to-target-mapping"></a>
#### Current-to-target mapping

| Existing location | Target owner | Migration note |
|---|---|---|
| `com.mlbb.plus.ui.model.Models.kt` | `core.model` | Move only after callers/tests are migrated together; keep wire models separate if schema semantics differ from UI/domain values. |
| `ui.model.JsonLoader.kt` | `data.assets` | Preserve current tolerant defaults and alias behavior with fixtures before changing the parser. |
| `ui.model.DatasetStore.kt`, `DatasetUpdater.kt` | `data.datasets` | Retain strict allow-list, validation, staging/atomic activation, stale cleanup, and update log behavior. |
| `ui.model.GameData.kt`, `GameDataRepository.kt` | `data.repository` + immutable snapshot | Repository contract/asset-backed implementation own loading and indexes; production consumers now use snapshot/provider inputs, while the facade remains for older callers/tests. Typed tier/status/recipe values (`HeroTier.kt`, `CatalogStatus.kt`) and the load report (`DatasetDiagnostics.kt`) live beside them. |
| `ui.model.Guides.kt` | `data.guides` | Keep guide parsing/data separate from overlay rendering and shared UI components. |
| `ui.MainActivity.kt` | `app` + `core.navigation` | Done at the file level, not the package level: the activity is Android lifecycle and platform wiring only; `ui/AppRoot.kt` is the composition root and `ui/navigation/` holds the routes, shell, graph, navigator and route-matching rules. |
| `ui.screens.*` | `feature.<name>` | Split by feature and stable responsibility, keeping state and side effects outside composables. The six largest screens now have a `<Feature>Sections.kt` sibling of `internal` section composables; the package move itself is still open. |
| `ui.components`, `ui.theme`, `ui.icons` | `core.ui` | Keep truly reusable, domain-neutral controls here; feature-specific cards belong to their feature. The hero tier chip moved out to `ui/screens/HeroTierBadge.kt` on that rule. |
| `ui.widgets`, `ui.WidgetOverlayService.kt`, `WidgetBootReceiver.kt` | `guide.overlay` / `guide.widgets` | Preserve Android service lifecycle and overlay permission behavior. |
| `security/*`, `src/main/cpp/*` | `security` | Keep integrity policy independent; avoid copying key material into the repository. |

This is a migration target, not an instruction to move every file mechanically. A class moves only when responsibility and dependency direction are clear, and its current tests follow it.

<a id="archive-repository-structure-directory-ownership-rules"></a>
#### Directory ownership rules

- `app/src/main/assets`: runtime inputs; only reviewed data producers and image tooling write here.
- `scripts`: deterministic, offline-replayable producers and validators; scripts do not contain runtime UI logic.
- `docs/main`: current product/build/data/security documentation; update with contract changes.
- `docs/temp`: historical material only; do not treat it as source of truth for current behavior.
- `.github/workflows`: build/test automation and publication; release credentials come only from GitHub secrets.
- `app/keystore`: the explicitly public test signing key only. Upload keys, `.p12` bundles, and secret text files do not belong in Git.
- `build/`, `.gradle/`, local SDK files, and Python caches: generated/local and ignored.

<a id="archive-repository-structure-structural-acceptance-checks"></a>
#### Structural acceptance checks

- No new package depends from `data` into a Compose feature package.
- Feature code does not parse raw JSON or build the CDN URL.
- There is one canonical owner for each application dataset snapshot.
- Assets retain stable ids, source, and version metadata.
- New files are covered by the Android dataset manifest, producer/validator, and release allow-list before becoming required.
- Shared UI components remain domain-neutral and do not grow unrelated responsibilities.


<a id="archive-technical-decisions"></a>
## Consolidated record: `TECHNICAL_DECISIONS.md`

> Preserved from `TECHNICAL_DECISIONS.md` during the documentation consolidation on 2026-12-12.
> This is a reference record, not new verification or approval. Original status statements,
> line-number citations and proposed workflows describe their original point in time.

<a id="archive-technical-decisions-technical-decisions"></a>
### Technical decisions

Decision records below distinguish currently implemented choices from recommended target changes. They are specific to this repository and should be revised alongside code when implementation changes.

<a id="archive-technical-decisions-td-001--keep-one-android-gradle-module-for-now"></a>
#### TD-001 — Keep one Android Gradle module for now

- **Status:** Accepted.
- **Decision:** Keep `:app` as the only app module; create feature/data ownership with Kotlin packages and tests first.
- **Why:** One installable application owns the UI, overlay service, datasets, and platform policy. No feature has independent release ownership or reuse that merits module APIs/build overhead.
- **Alternatives:** Feature Gradle modules; separate data/domain modules.
- **Prevents:** Premature module graph, duplicated Gradle setup, and forced public interfaces before responsibilities stabilize.
- **Future:** Extract a Gradle module only after a package boundary is stable and an independent build/reuse need is demonstrated.

<a id="archive-technical-decisions-td-002--compose-with-unidirectional-state-flow"></a>
#### TD-002 — Compose with unidirectional state flow

- **Status:** Existing and retained.
- **Decision:** Jetpack Compose/Material 3 render immutable state; ViewModels expose `StateFlow` and accept user actions. Lifecycle-aware collection is preferred.
- **Why:** It aligns with Android lifecycle, supports screen-level state tests, and is already used across the app.
- **Alternatives:** XML/View binding; a custom observable UI framework.
- **Prevents:** UI business logic and ad hoc state mutation spread across Activity and composables.
- **Done:** Feature state moved out of the large screen functions — `MainActivity` is platform wiring, `ui/AppRoot.kt` composes, and the six largest screens keep their state while their sections live in `<Feature>Sections.kt`. Test tags and interaction coverage were retained unchanged (see TD-011).

<a id="archive-technical-decisions-td-003--introduce-a-single-explicit-data-repository-before-broader-di"></a>
#### TD-003 — Introduce a single explicit data repository before broader DI

- **Status:** Repository seam implemented; current production consumers have migrated, with the compatibility facade retained for existing callers/tests.
- **Decision:** `AssetGameDataRepository` builds records and derived indexes locally and atomically publishes one immutable snapshot through `GameDataRepository`. `AppViewModel` consumes an injected app-state provider for summary and guide metadata; `MainActivity` loads the snapshot and `ui/AppRoot.kt` passes it to Compose, where `ui/navigation/AppNavHost.kt` gives every destination its inputs rather than letting any screen read the global facade. `WidgetOverlayService` loads the same repository, captures guide metadata, and enters foreground before asset loading. Keep `GameData` as a compatibility facade for older callers/tests until a separate contract-cleanup step. Do not add Hilt/Koin yet.
- **Why:** Data ownership and test seams are the central boundary problem; a DI framework would not by itself fix the singleton.
- **Alternatives:** Keep `GameData` indefinitely; introduce per-file repositories and a DI container immediately.
- **Prevents:** More screens acquiring direct dependencies on static mutable state, Android `Context`, or parsers.
- **Future:** Revisit DI only when creation/lifecycle of collaborators becomes sufficiently complex to justify it.

<a id="archive-technical-decisions-td-004--keep-json-assets-as-runtime-source-and-python-as-the-data-build-pipeline"></a>
#### TD-004 — Keep JSON assets as runtime source and Python as the data build pipeline

- **Status:** Existing and retained.
- **Decision:** Continue shipping structured JSON and WebP assets; keep source fetching and transformations in deterministic Python producer scripts. Do not fetch game data at ordinary app startup.
- **Why:** It meets offline-first requirements, supports validation and review in Git, and avoids a backend requirement.
- **Alternatives:** Runtime upstream API calls; database-only bundled content; manually hardcoded Kotlin constants.
- **Prevents:** Runtime availability dependency, divergent copies of game data, and unreviewable values.
- **Future:** Any new dataset requires provenance, schema/version policy, a producer, validation, app integration, and an update manifest entry.

<a id="archive-technical-decisions-td-005--preserve-the-validated-generation-installer-do-not-add-room-now"></a>
#### TD-005 — Preserve the validated generation installer; do not add Room now

- **Status:** Existing and retained.
- **Decision:** User-triggered updates download a complete declared generation, validate it in app-private staging, and atomically activate it. No Room/SQL store is introduced.
- **Why:** Data is read-mostly and updates are atomic whole-file snapshots. Current lookup indexes are built at load time.
- **Alternatives:** Replace files individually; use Room as a second source of truth.
- **Prevents:** Partial updates, stale mixed-generation references, and duplicated database/schema migrations.
- **Future:** Consider a database only if measurements show unacceptable load/query cost or the product gains incremental user-authored data.

<a id="archive-technical-decisions-td-006--preserve-tolerant-mapping-only-for-documented-optional-data"></a>
#### TD-006 — Preserve tolerant mapping only for documented optional data

- **Status:** Existing and retained with a migration caution.
- **Decision:** Existing `org.json` mapping remains until fixtures prove a typed parser replacement is behavior-compatible. Required references and generation validity remain strict.
- **Why:** Current assets contain legacy aliases, optional data, mixed scalar representations, and rows that should degrade gracefully.
- **Alternatives:** One-shot conversion to generated Kotlin serialization models; broad exception swallowing.
- **Prevents:** Silent loss of valid catalogue fields or rejection of compatible older CDN generations.
- **Future:** Add schema fixtures and equivalence checks before consolidating parser implementations. The equivalence checks now exist for the vocabulary that was typed (`TypedDataContractTest` asserts the typed tier/status/recipe values against the previous string rules for every bundled record), which is the precondition this decision asked for; no parser was replaced.

<a id="archive-technical-decisions-td-007--keep-android-integrity-and-overlay-platform-code-separate-from-features"></a>
#### TD-007 — Keep Android integrity and overlay platform code separate from features

- **Status:** Existing and retained.
- **Decision:** Keep integrity probes/policy/native sentinel in `security`; keep overlay service/receiver at the Android platform boundary. Features depend on their public state/actions, not internal Android probes.
- **Why:** These are platform-specific concerns with lifecycle/security requirements unlike catalogue/business logic.
- **Alternatives:** Put checks in every screen; have overlay widgets own service/network lifecycle.
- **Prevents:** Security policy and service lifecycle being duplicated in UI.
- **Future:** Preserve current tests and least-privilege behavior when moving packages.

<a id="archive-technical-decisions-td-008--fail-closed-for-automated-release-signing"></a>
#### TD-008 — Fail closed for automated release signing

- **Status:** Implemented in this change.
- **Decision:** The manual release workflow requires `RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, and `KEY_PASSWORD`; it exits before building or publishing when any is missing. Local developers may still build with the documented public test key, but the workflow cannot publish it.
- **Why:** Existing workflow could publish a test-key-signed artifact when secrets were absent, contradicting its own test-only warning.
- **Alternatives:** Continue with a test key and rely on a notice; fail only in a post-build verifier.
- **Prevents:** Accidental publication of a publicly reproducible test-signed artifact.
- **Future:** Keep release verification requiring a signer pin; default to the upload-key fingerprint, but configure optional `EXPECTED_CERT_SHA256` to the Play app-signing fingerprint when Play App Signing is enabled. Rotate upload credentials via GitHub secrets only.

<a id="archive-technical-decisions-td-009--remove-unused-tracked-signing-looking-files-retain-explicitly-public-test-key"></a>
#### TD-009 — Remove unused tracked signing-looking files, retain explicitly public test key

- **Status:** Implemented in this change.
- **Decision:** Remove `app/keystore/default.p12` and `app/keystore/secrets.txt` from the current tree; retain only the documented public `mlbb-test-release.jks`, used by local test signing and integrity labeling. Keep ignore patterns for private key formats and secret files.
- **Why:** The removed files were not referenced by build or CI, and their presence contradicted the documented key policy. The test JKS is intentionally public and is not a production credential.
- **Alternatives:** Leave unused material tracked; delete every keystore including the explicit test signer.
- **Prevents:** Future accidental reuse of unused signing artifacts and confusion about the allowed tracked key.
- **Future:** Treat the key material in the removed `secrets.txt` as compromised and rotate/revoke it if it was used. Deleting a file in a new commit does not erase Git history.

<a id="archive-technical-decisions-td-010--verify-cheaply-and-report-unavailable-checks-honestly"></a>
#### TD-010 — Verify cheaply and report unavailable checks honestly

- **Status:** Applied to this change.
- **Decision:** Run offline Python tests and asset validation locally; do not claim Gradle tests or APK builds passed without a JDK/Android SDK. Use CI for Android verification.
- **Why:** The current environment has no Java executable or `JAVA_HOME`.
- **Alternatives:** Infer build success from source or suppress the missing tool failure.
- **Prevents:** Fabricated verification claims and untested architectural moves.
- **Future:** Add/retain CI tasks for debug compilation, unit tests, release compilation, and hardening verification.

<a id="archive-technical-decisions-td-011--split-screens-by-section-ownership-and-make-the-sections-internal"></a>
#### TD-011 — Split screens by section ownership, and make the sections `internal`

- **Status:** Implemented in PR #72.
- **Decision:** A large screen keeps its header, tab row, state and derived lookups; its rows, tiles, cards and sheets move to a sibling `<Feature>Sections.kt` as `internal` composables. Navigation moved out of the Activity into `ui/navigation/` — `AppShell.kt` (chrome), `AppNavHost.kt` (graph), `AppNavigator.kt` (the only holder of the `NavHostController`), `AppNavigationState.kt` (pure route matching).
- **Why:** `private` sections can only be tested by driving the whole screen, which needs the full dataset and cannot isolate one row. `internal` gives package tests a seam without widening the app's public surface. Extracting the navigator means a screen cannot pop, replace or re-parent the back stack on its own, and route questions ("does the bar show", "which tab stays lit") became pure functions.
- **Alternatives:** Split by line count; keep everything in the screen; introduce a per-feature module; make sections `public`.
- **Prevents:** 700-line composables, tests that can only assert whole-screen behaviour, and navigation rules duplicated at each call site.
- **Future:** The package move (`feature.<name>`, `core.*`) is a rename with no new seam and stays separate. Do not turn `internal` sections into a public API.

<a id="archive-technical-decisions-td-012--type-the-data-vocabulary-keep-the-raw-string-report-every-skip"></a>
#### TD-012 — Type the data vocabulary, keep the raw string, report every skip

- **Status:** Implemented in PR #72.
- **Decision:** Tier, publication status and the shop-recipe ladder are typed at the domain boundary (`TierBand`/`HeroTier`, `HeroStatus`, `ItemStatus`, `RecipeTier`) while the raw source strings stay on the records. A value outside the published vocabulary is never coerced: an unrecognised tier keeps its verbatim text and sorts last, an unrecognised item status is not available, an unrecognised hero status stays live and is flagged. Every record a tolerant reader skips, every file it cannot read and every sidecar row that matches no catalogue id is collected into `DatasetDiagnostics` and published with the snapshot.
- **Why:** The ambiguity was in the vocabulary, not the parser. Before this change four functions re-derived tier meaning from string prefixes (`UiKit.tierSemanticColor`, `HeroesScreen.normalizedHeroTier`, `HeroesScreen.tierRank`, `ItemsScreen.itemTierRank`) and eight call sites compared `status == "active"`; now one `TierBand.of` owns the prefix rule and no site compares the status string. Typing removes the re-derivation without a parser migration, and the report turns "the list is short" from a silent outcome into a stated fact with a reason.
- **Alternatives:** Migrate the assets to Kotlin serialization; keep string comparisons; coerce unknown values into the nearest band; log skips to logcat only.
- **Prevents:** Invented tiers or availability, divergent band rules between screens, and silent record loss.
- **Future:** Extend the same pattern to other published vocabularies only when a second call site needs the rule. Keep `org.json` until fixture parity justifies a parser change (TD-006).


<a id="archive-technical-decisions-td-013--one-canonical-spelling-per-relation-fold-the-legacy-name-at-load"></a>
#### TD-013 — One canonical spelling per relation; fold the legacy name at load

- **Context:** The relationship data grew two vocabularies. Heroes carried `counters` / `counteredBy` / `synergies` **and** `goodAgainst` / `badAgainst` / `goodWith` / `bestPartners`; items carried up to eleven keys for three relations. Both spellings reached the app: `Hero` had seven list fields, four of them unread by any screen, and `Item.counters` held hero ids that the item↔item key of the same name shadowed. 23 items' counter lists went unread because the loader preferred the empty canonical key.
- **Decision:** One field per relation per entity — heroes `counters` / `counteredBy` / `synergies`; items `goodAgainstItemIds` / `badAgainstItemIds` (JSON keys `goodAgainst` / `badAgainst`) and `goodAgainstHeroes` / `badAgainstHeroes` / `goodWithHeroes`. The legacy names are deleted from the models and folded into the canonical field **while parsing**, in a fixed preference order, so a pre-collapse generation downloaded from the CDN — or mirrored there before this change — still resolves instead of rendering an empty Matchups tab. `validate_assets.py` fails on a record that stores one relation twice, warns on a disagreeing pair and on a key whose ids live in the other catalogue, and fails on an id in neither.
- **Why fold rather than cut:** The CDN mirror and any installed override can lag the APK by a generation, and the dataset contract's rule is additive keys with defaults (data.md §10). A loader that only reads the new spelling would turn an old generation into missing content — the failure mode this decision exists to remove.
- **Consequence:** `items/matchup.json` lost 500 duplicate keys (44.8 → 25.8 KB). Five items' legacy `counters` lists disagreed with their canonical `goodAgainstHeroes` and were dropped, not merged, on the evidence in data.md §4; the ids are in git history. Both catalogues' `schema` glossaries now document the canonical spelling and the fold.
- **Future:** When a producer is written for `items/matchup.json` (it has none today — see pipeline.md §2), it must emit canonical keys only; the fold stays as tolerance for downloaded generations, not as a licence to write both.


<a id="archive-technical-decisions-td-014--one-consolidated-provider-credit-linked-from-the-data-instead-of-repeated-beside-it"></a>
#### TD-014 — One consolidated provider credit, linked from the data instead of repeated beside it

- **Context:** Rone's hosted-API terms ask for a visible credit wherever its data is shown ([`support/docs/main/links.md`](../main/links.md) §4). By 2026-12-09 the app satisfied that literally: the sentence, or a scoped form of it carrying all three required elements, was printed on seven surfaces — the Heroes list, Home's tier row, four Hero Detail cards, the Matchups tab's source line and the Settings dataset card — and the data-driven `attribution` lines added six more (Hero Detail's Builds, emblem/talents and Academy footer, the META STANDING subtitle built from `Hero.tierSource`/`tierUpdated`, and both Item Detail tabs). Several of them repeated the rank scope, the trailing window and a snapshot date as well. Thirteen places to keep in step, each a line of small grey text under the table the reader actually came for.
- **Decision:** The credit is rendered **once**, in a DATA SOURCES & CREDIT block at the end of Settings → Data status & troubleshooting (`DataSourcesCredit` in `SettingsSections.kt`), and every surface that shows provider data carries a small **"API source"** text button (`ApiSourceLink` in `AcademyComponents.kt`, 13 tagged call sites) that selects the Settings tab, expands that section and scrolls to it. The label names no provider, and no rank scope, trailing window or snapshot date stays beside the data — the owner's explicit choice, 2026-12-11. The block says more than any inline line did: the prescribed sentence, then what Rone, MLBBDex, the wiki (CC BY-SA) and this repository's guides each supply.
- **Why:** A compliance sentence copied thirteen times is thirteen chances to drift; the asset side had already shipped a superseded wording in six fields before `sync_attribution.py` existed. One block is one place to keep accurate, and it can carry the per-source breakdown an inline footer never could. The cost is one tap between the data and its credit, which the owner accepted.
- **Arrival plumbing:** `AppRoot` owns an `openDataStatusRequest` counter; `AppNavigator.openDataStatus()` only moves the back stack (`selectTab(SETTINGS)`), `SettingsContent` owns the scroll and consumes the tick, and `DataFilesSection` answers it by expanding. A counter rather than a boolean so two taps in a row are two arrivals and a recomposition cannot replay one; the section takes `openRequest` and a `modifier` and consumes nothing itself, so it stays usable and testable on its own. The scroll waits for `scrollState.maxValue` to settle because the section grows in the same pass the tick arrives.
- **Alternatives:** keep the sentence on every surface; use the terms' short form ("Data: Rone Arena API") inline and keep the full block in Settings; add a dedicated Licences/About screen; hyperlink the provider name in place instead of linking to Settings.
- **Consequence:** the app names its providers one tap from the data rather than beside it — a deliberate departure from the terms' "wherever its data is shown" wording, written into [`links.md`](../main/links.md) §4 together with the fallback (restore the short form inline) if the operator reads the clause strictly. The departure is confined to the app's screens: every generated `attribution` field, the CDN mirror, `readme.md` and `overview.md` still carry the full sentence. Seven string resources were deleted and five added (`strings.xml`: 127 → 125); `Hero.tierSource`, `tierSourceUrl`, `tierUpdated`, the `matchupMeta` keys and the Academy `attribution` fields are now parsed but not rendered, joining `trendAttribution` and `counteredBySource`. `ProvenanceLine` survives with one caller: the credit block.
- **Kept inline:** `source_fandom` under a hero's expanded lore. CC BY-SA wants attribution next to the reused text, and the wiki's obligation is not Rone's.
- **Prevents:** a second credit string drifting from `RONE_ATTRIBUTION`, provider names scattered across screens, and a compliance sentence that only a validator reads. `validate_assets.py` fails when the consolidated block drifts or stops naming a source, when `api_source_link` disappears, and when **any other** string resource names the provider (`--strings-xml` points those rules at a copy for the test harness).
- **Future:** a new provider surface (tab, overlay, shared image) links to the block instead of printing its own credit. Do not add a second credit resource; the validator will fail it. If the operator insists on inline credit, restore the short form beside each `ApiSourceLink` rather than the long sentence.

<a id="archive-review-register-records"></a>
## Consolidated record: the 2026-12-12 review's normative appendix

> Migrated verbatim from `temp.rep.1212.md` on 2026-12-15, when the register was retired: its open
> findings and decisions moved to [`todo.md`](todo.md), and these two records — the test-phase
> cross-component contract and the publisher/pin audit — are cited by the code, so they are kept
> here as the archive rather than deleted with the rest. They describe the system and the audit at
> their original point in time; they are not new verification.

<a id="archive-private-dataset-contract"></a>
## Consolidated record: `private-dataset-contract.md`

> Preserved from `private-dataset-contract.md` during the documentation consolidation on 2026-12-12.
> This is a reference record, not new verification or approval. Original status statements,
> line-number citations and proposed workflows describe their original point in time.

<a id="archive-private-dataset-contract-private-dataset-delivery--normative-contract-test-phase-schema-1"></a>
### Private dataset delivery — normative contract (test phase, schema 1)

**Status: this file is the normative cross-component contract.** The publisher (`scripts/private_dataset_*`), the Supabase migrations/functions (`supabase/`), the fixtures (`scripts/testdata/`) and the Android client must all agree with it. Every constant below appears exactly once per language and is pinned by a shared test-vector suite; a change here is a **contract version bump**, not an implementation detail. Where this file and an implementation disagree, the implementation is a bug.

It supplements `todo.md#archive-private-dataset-delivery-plan` (product/security contract) and `todo.md#archive-private-dataset-implementation-spec` (design). It does not claim that any of this is deployed: see §9 for the point-in-time deployment record.

<a id="archive-private-dataset-contract-1-generation-identifier"></a>
#### 1. Generation identifier

- Grammar: `g-` followed by exactly 32 lowercase hexadecimal digits — `^g-[0-9a-f]{32}$` (36 characters total).
- The identifier is chosen **once** by the publisher as `"g-" + uuid4().hex`. It is immutable and is never derived from a branch, commit, date, counter or user input.
- A generation is created by the publisher with `status = 'staged'`. Only the server can move it to `committed`; only a committed generation may be served.
- Reserved/never used: uppercase hex, `g-` with a different length, UUID braces/dashes inside.

<a id="archive-private-dataset-contract-2-object-namespace-supabase-storage-private-bucket-default"></a>
#### 2. Object namespace (Supabase Storage, private bucket `default`)

| Purpose | Object name |
|---|---|
| Dataset file | `datasets/g-<32hex>/files/<relative-path>` |
| Committed manifest | `datasets/g-<32hex>/manifest.json` |

- Objects are written once with `x-upsert: false`. An existing name is never overwritten; a retry that collides with an existing object is an error, not an update.
- The private `dataset-staging/` namespace used by the earlier staging probe is a **test-only** prefix. It is not served, never referenced by the manifest, and the publisher does not use it for schema-1 generations (see §9.4).
- Clients never receive an object name, signed URL, bucket name or any other Storage address. Only `path` values appear in the manifest, and only as keys for `/file` requests against the fixed backend.

<a id="archive-private-dataset-contract-3-dataset-path-grammar"></a>
#### 3. Dataset path grammar

A manifest `path` is a **relative POSIX path** with these rules:

1. 1–512 characters, UTF-8, no NUL and no ASCII control characters (`U+0000–U+001F`, `U+007F`).
2. Not absolute: no leading `/`, and no `\` anywhere (no backslashes, no UNC/Windows forms).
3. Exactly one `/` between segments: no empty segment (`a//b`), no leading or trailing `/`.
4. Each segment is `.`-free as a whole segment: `.` and `..` are rejected; a segment may contain a dot only as part of a normal name (`catalog/heroes.json`).
5. No percent sign: paths are already decoded, so `%2e`, `%2f`, `%5c`, `%25` and double encodings are all rejected at the grammar level **and** independently at the endpoint (raw-then-decode-then-revalidate, §6.3).
6. Extension: `.json` today. The manifest/publisher accepts any extension that satisfies 1–5 so that non-JSON dataset assets (e.g. portraits) can join a future schema version without changing the transport; the app's expected set (§8.1) is what decides which paths may be installed. File content is not interpreted by the transport.
7. Segments are compared byte-for-byte; the transport does no case folding and no Unicode normalization. Two distinct byte strings are two distinct paths.

<a id="archive-private-dataset-contract-4-manifest-schema-version-1"></a>
#### 4. Manifest (schema version 1)

Canonical serialization is UTF-8 JSON produced with sorted keys, `,`/`:` separators and `ensure_ascii=true`; its SHA-256 is the manifest digest.

```json
{
  "schema_version": 1,
  "generation": "g-0123456789abcdef0123456789abcdef",
  "files": [ { "path": "academy/equipment.json", "size": 1234, "sha256": "<64 lowercase hex>" } ]
}
```

- `files` is ordered by `path` ascending (byte order) and contains no duplicates.
- `size` is the exact byte length, `1 ≤ size ≤ MAX_FILE_BYTES`, and `sha256` is the lowercase hex SHA-256 of the exact bytes.
- Extra top-level keys are rejected by the consumer; a publisher that needs metadata adds a schema version.
- The manifest is uploaded **last**, after every file it lists has been independently read back and verified.

<a id="archive-private-dataset-contract-limits-identical-in-publisher-backend-and-app"></a>
##### Limits (identical in publisher, backend and app)

| Constant | Value | Meaning |
|---|---|---|
| `MAX_FILE_BYTES` | 8 MiB (8 388 608) | per dataset file |
| `MAX_TOTAL_BYTES` | 128 MiB (134 217 728) | sum of all file sizes in one generation |
| `MAX_FILES` | 512 | entries in one manifest |
| `MAX_MANIFEST_BYTES` | 128 KiB (131 072) | encoded manifest |
| `MAX_PATH_CHARS` | 512 | a path |
| `GENERATION` | `^g-[0-9a-f]{32}$` | generation identifier |

`MAX_FILE_BYTES` matches the client's existing 8 MiB download bound, so an accepted generation is always installable.

<a id="archive-private-dataset-contract-5-database-model"></a>
#### 5. Database model

<a id="archive-private-dataset-contract-51-approval-authoritative-server-side-state"></a>
##### 5.1 Approval (authoritative server-side state)

`public.dataset_access_approvals(user_id uuid primary key → auth.users(id) on delete cascade, status text check in ('approved','revoked'), created_at, updated_at)`.

- **A row is the only positive authorization.** No row ⇒ not approved. A `revoked` row ⇒ explicit revocation. Duplicate rows are impossible (primary key), and any query returning more than one row is treated as a configuration error and fails closed.
- RLS is enabled and no policy grants `anon` or `authenticated` any access; all privileges are revoked from `PUBLIC`, `anon` and `authenticated`. Only `service_role` (the backend) reads or writes it.
- Ordinary users cannot insert, update or delete approval, generation or activation rows, directly, via RLS, via a function they can call, or via user metadata.
- Revocation is explicit: an operator (not the user, not the signup trigger) writes `status = 'revoked'`. Nothing automatically un-revokes; restoration is a documented operator action (§10.2).
- The temporary test-phase signup trigger inserts `approved` **only** on `auth.users` INSERT (`ON CONFLICT DO NOTHING`). It never fires on login, token refresh or metadata change, and it never overwrites an explicit revocation. It cannot stop a revoked person from registering a new identity — an accepted test-phase limitation, never to be described as email verification.

<a id="archive-private-dataset-contract-52-generations-and-the-active-pointer"></a>
##### 5.2 Generations and the active pointer

`public.dataset_generations(generation pk, status, file_count, total_bytes, manifest_sha256, manifest_path, created_by, created_at, committed_at)` with

- `status in ('staged','committed','retired','rejected')`,
- `check (generation ~ '^g-[0-9a-f]{32}$')`, `file_count between 1 and 512`, `total_bytes between 1 and 134217728`,
- transitions allowed: `staged→committed`, `staged→rejected`, `committed→retired` (and `committed→committed` is a no-op). Anything else raises. A committed row's identity columns are immutable (trigger).

`public.dataset_active_generation(slot boolean primary key default true check (slot), generation references dataset_generations, previous1, previous2, generation_epoch bigint, updated_at)` — a single row (`slot = true`) holding the active generation and the two retained predecessors.

`public.dataset_activation_events(id, generation, previous_generation, action check in ('activate','rollback'), actor, epoch, created_at)` — audit only; never contains secrets or file contents.

<a id="archive-private-dataset-contract-53-activation-is-one-transaction-with-a-compare-and-swap"></a>
##### 5.3 Activation is one transaction with a compare-and-swap

`public.dataset_activate(candidate text, actor text, expected_epoch bigint)` — callable only by `service_role`:

1. Locks the pointer row (`SELECT … FOR UPDATE`).
2. Fails closed if the pointer is missing, the epoch does not match `expected_epoch` (concurrent publisher or stale retry), or the candidate is not `committed`.
3. Verifies the candidate's file count and total bytes against `dataset_generations` (which the publisher filled only after byte verification).
4. Sets `active = candidate`, shifts `previous1`/`previous2`, increments `epoch`, writes the audit row.
5. Returns the new pointer. A lost response after commit is safe to retry with the epoch the caller now reads back: the same candidate is already active, which is a no-op success.

Retention is exactly the pointer plus `previous1` plus `previous2`; a rollback is `dataset_activate(previous1, …, epoch)`, producing an audit row with `action = 'rollback'`. Byte availability is verified by the caller before and after the switch. No public URL is ever produced by a rollback.

<a id="archive-private-dataset-contract-6-endpoints-edge-function-dataset-delivery-gateway-jwt-verification-off-the-function-verifies-the-token-itself"></a>
#### 6. Endpoints (Edge Function `dataset-delivery`, gateway JWT verification **off**; the function verifies the token itself)

All responses carry `Cache-Control: no-store, private`, `Pragma: no-cache`, `X-Content-Type-Options: nosniff` and `Content-Type: application/json; charset=utf-8` **including every error path**. Bodies are small JSON objects; errors never name the caller, the account, a bucket, an object or an upstream status.

Request parsing: exactly one `Authorization: Bearer <token>` header (`^Bearer [A-Za-z0-9._-]+$`), no `?token=`, no cookie. Any other method than `GET` ⇒ 405.

Every request, in order:
1. Parse and verify the bearer token with `GET {SUPABASE_URL}/auth/v1/user` (service key in `apikey` only, caller's token in `Authorization`, `redirect: "error"`, 8 s deadline, `cache: "no-store"`).
2. `401` if the verifier rejects the token (401/403 from Auth) or returns no valid UUID subject.
3. `503` for any other verifier failure or malformed body.
4. Fresh authoritative approval query by the **verified** subject. `403 access_revoked` only for an explicit `revoked` row; `403 not_approved` for absence; `503` for errors, duplicates or unknown status.
5. Then, and only then, the route's own work.

| Route | Success | Notes |
|---|---|---|
| `GET /dataset-delivery/access` | `200 {"schema_version":1,"status":"approved"}` | step 4 only |
| `GET /dataset-delivery/manifest` | `200 {"schema_version":1,"generation":"g-…","files":[{path,size,sha256},…]}` | active **committed** generation only; entries ordered by path; re-validated against §3/§4 limits and its stored digest before returning. The body is **content**, not bytes: the endpoint re-serialises the manifest, so a client must not require the canonical byte form (the app does not). |
| `GET /dataset-delivery/file/{generation}/{path…}` | `200` exact bytes, `Content-Type: application/json`, `Content-Length` | fresh approval on every request; generation must equal the active or a retained generation record and `status = committed`; path must be an exact member of that generation's committed manifest; object name is built server-side from validated values |

| Situation | Status | `{"status": …}` |
|---|---|---|
| Approved | 200 | `approved` |
| Authenticated, explicit revocation | 403 | `access_revoked` |
| Authenticated, no approval | 403 | `not_approved` |
| Missing/invalid/expired token | 401 | `unauthorized` |
| Auth/DB/Storage failure, duplicate or unknown state, configuration error | 503 | `unavailable` + `reason` (see below) |
| Unknown generation/path, non-member, uncommitted/retired generation, unsupported manifest | 404 | `not_found` |
| Wrong method | 405 | `method_not_allowed` |

A `503` body also carries a `reason` naming the stage that failed, and nothing else:
`config` (the function's own environment), `verification` (the caller's token could not be
verified), `approval` (the approval lookup failed, duplicated or returned an unknown state),
`pointer` (the active-generation row could not be read), `generation` (a generation row,
manifest object or manifest digest could not be validated) or `object` (a file object was
missing, oversized or did not match its digest). The stage is not sensitive — it says nothing
about the caller, the account, the bucket or an upstream status — and without it a
misconfigured deployment is indistinguishable from a transient outage. Only `reason` is added;
the other error bodies stay exactly `{"status": …}`.

A `verification` failure may additionally carry `upstream`, the status Auth returned when it
answered with an error (not when it rejected the token — that is a `401`). This exists because
"verification failed" could not be told apart from "Auth dislikes our key" and cost a debugging
round (run 48982109518). It is safe here for a specific reason: the verification step already
failed, so no route ran and no caller reached any data. It is still gated behind
`DATASET_DIAGNOSTICS=1`, which must be unset once the deployment is healthy.

The function verifies a caller's token with the project's **public** key (`SUPABASE_ANON_KEY`,
or `SUPABASE_PUBLISHABLE_KEY`), not the service key: `/auth/v1/user` is an Auth surface, not a
service-role one. The service key stays in `apikey` only for PostgREST and Storage.

No error status is ever translated into `access_revoked`; only a freshly authenticated explicit revocation is. `401`/`403`/`404`/validation failures are never retried by the client; only transport failures and `503` are, with bounded backoff.

<a id="archive-private-dataset-contract-61-manifest--file-authorization-is-server-side-only"></a>
##### 6.1 Manifest / file authorization is server-side only

The client may not choose a bucket, host, scheme, URL or another user's identity, and it never sees a Storage URL. The backend's `service_role` key stays in the function's environment, is used only in `apikey`/`Authorization` to Supabase, and is never echoed, logged or placed in a response or a redirect target.

<a id="archive-private-dataset-contract-62-streaming-and-bounds-file"></a>
##### 6.2 Streaming and bounds (`/file`)

The backend streams the Storage object (no `arrayBuffer`), enforces the manifest `size` before and during the read, aborts on a `Content-Length` that disagrees with the manifest, on short/long bodies, on timeouts, redirects, disconnects and cancellation, and hashes the stream. A digest mismatch aborts the response rather than returning bytes. Client-side, the app streams into an app-private file, hashes while writing, and re-verifies before commit.

<a id="archive-private-dataset-contract-63-raw-and-decoded-path-handling"></a>
##### 6.3 Raw and decoded path handling

The route takes the path from the URL **after** the fixed `/dataset-delivery/file/` prefix. It rejects if the raw substring contains `%`, `\`, `?`, `#`, control characters, an empty or `.`/`..` segment, or is longer than 512 characters; then it percent-decodes once and re-applies §3; a decoded value that differs from the raw value is accepted only if it still satisfies §3 and has no `%` left. Because §3 forbids `%` and `\` outright, any encoding trick is a 404 rather than a normalization question. The generation segment is validated against §1 before use. Edge runtime normalization is not relied on: the function reads the raw path and applies the rules itself.

<a id="archive-private-dataset-contract-64-method-and-payload"></a>
##### 6.4 Method and payload

Only `GET`. A body, a `Content-Type` other than none, or a query string on any route ⇒ 405/400. No route accepts a user id, email, bucket, storage path or generation override from the caller except the generation segment of `/file`, which must be a retained committed generation.

<a id="archive-private-dataset-contract-7-publisher-contract"></a>
#### 7. Publisher contract

`python3 -m scripts.publish_private_dataset --source <dir> --expected <manifest-path-list> --dry-run | --confirm-publish --expected-epoch <n>`

1. **Validate before staging:** the exact expected path set (no missing, extra, duplicate, symlink, non-regular or unsafe path), schema version (`os.environ["PRIVATE_DATASET_CONTRACT"]` or the flag must equal `1`), per-file/aggregate/count limits, and — when `--semantic-validator` is supplied — the repository's semantic validator over the same tree. A failure leaves the active pointer untouched and exits non-zero.
2. **Stage:** `POST` each file to `datasets/<generation>/files/<path>` with `x-upsert: false`, then read every object back and compare length and SHA-256. Upload the manifest last. Any failure leaves a partial prefix; the exact object names are printed (non-secret) for authorized cleanup, and **nothing is activated**.
3. **Activate:** `service_role`-only RPC `dataset_activate(candidate, actor, expected_epoch)`. The caller reads the current epoch first; a mismatch aborts and reports the observed epoch. The candidate must already be `committed` (step 4).
4. **Commit + verify:** a second `service_role` call marks the fully verified candidate `committed` only if its generation row matches the recomputed manifest digest, file count and total bytes. Activation is refused for a non-committed candidate, so this order cannot be inverted.
5. **Retention:** nothing is deleted automatically. Active + `previous1` + `previous2` are retained, plus any generation inside the documented in-flight grace period; garbage collection is disabled until §11 gates are met.
6. **Secrets:** read `SUPABASE_SECRET_KEY` from the environment only; never printed, logged, put in a URL or a request header other than `apikey`. CI invokes this with `workflow_dispatch`/`push` on `main` only, `permissions: contents: read`, explicit `concurrency`, and no `pull_request_target`; an untrusted PR cannot reach the secret.

<a id="archive-private-dataset-contract-8-android-contract"></a>
#### 8. Android contract

<a id="archive-private-dataset-contract-81-expected-set-and-install"></a>
##### 8.1 Expected set and install

- `DatasetStore.allPaths` (74 files today) remains the expected set. A generation is installable only if its manifest lists exactly that set: no missing, extra, duplicate or unsafe path, schema exactly 1, `g-…` generation pinned for the whole update, every `size`/`sha256` valid, every byte verified while streaming, then the existing semantic/cross-reference validation.
- Installation is staged in an app-private directory and switched with one atomic pointer move; any failure keeps the previous complete generation. There is no CDN fallback and no implicit bundled-asset fallback for protected data (§8.4 records the current bundle limitation).

<a id="archive-private-dataset-contract-82-access-state-machine"></a>
##### 8.2 Access state machine

One account-bound coordinator owns `signed_out`, `checking`, `approved`, `denied`, `unavailable`, plus a separately represented `revocation: access_revoked` event.

- Freshness is measured with `SystemClock.elapsedRealtime()`; a session has an identity (user id + a monotonically increasing epoch). Every check carries its session identity and epoch; a response from an older epoch or another account is discarded and can never unlock, refresh or install.
- Bounds: each `/access` request has a 8 s deadline; `approved` is considered fresh for 30 s and forcibly stale at 60 s. A background recheck runs every 30 s while a protected surface or the overlay is active, so the worst-case observed staleness is 60 s plus one in-flight request (see §11 for the test that pins this).
- Any timeout, transport error, `503`, malformed body or unknown state ⇒ `unavailable`, which locks. `401` ⇒ `signed_out` (locks, keeps data). `403 not_approved` ⇒ `denied` (locks, keeps data). **Only** `403 access_revoked` for the current session escalates to the revocation action.
- Persisting `approved` locally is never authorization; a restart starts `checking` → locked until a fresh server answer arrives.

<a id="archive-private-dataset-contract-83-where-the-gate-applies"></a>
##### 8.3 Where the gate applies

- Entry, foreground resume, account change, widget start, and every 60 s while active (bounded by the schedule in §8.2).
- Destination boundary (`AppNavHost`) **and** the shell (bottom bar/rail hides Heroes/Items/Patch while locked), plus data presentation: while locked, no dataset-derived field, image, count, search result or callback is composed. Home shows only non-dataset content, sign-in and access status; Settings shows only non-dataset content (permissions, access, about) and hides dataset diagnostics.
- Widget: `MainActivity` launch, `WidgetBootReceiver`, `WidgetOverlayService.onStartCommand` (including the null-intent `START_STICKY` restart) and notification actions all consult the same coordinator; the service rechecks on its own schedule and on timeout/denial/sign-out/staleness removes the overlay, clears visible content and stops. A stale async result cannot restart it.
- Revocation deletion: only after a fresh authenticated `access_revoked` for the current session, lock first, stop the overlay, cancel transfers, clear in-memory UI, then delete app-owned `filesDir/mlbb-datasets` and the staged/temp caches inside app-owned paths. Failures are logged without data. This is not secure erasure and cannot remove bundled APK assets or outside copies.

<a id="archive-private-dataset-contract-84-current-limitation-bundled-assets"></a>
##### 8.4 Current limitation: bundled assets

The 74 JSON datasets, portraits and icons remain inside `app/src/main/assets` until the owner approves their removal (handoff §3.3). While they remain, a UI gate does not make those bytes private. `AssetImage` is restricted to bundled-relative or app-private file models (§11) so a dataset string cannot reach an arbitrary scheme/host.

<a id="archive-private-dataset-contract-9-deployment-record-point-in-time--re-verify-before-trusting"></a>
#### 9. Deployment record (point in time — re-verify before trusting)

- Project `gtevquouqrbubcimpnmn`, bucket `default` (private). Two accounts: `ph.server@pm.me` (approved) and `heighxomium@gmail.com` (no approval row). Migration `20261212000000_dataset_test_phase_access.sql` created `dataset_access_test_phase` + the insert-only signup trigger; the schema-1 tables in §5 are added by `20261212000100_private_dataset_generation.sql` and supersede it (the test table is kept, read-only, for the transition and is not the release policy).
- Functions deployed before this work: `dataset-access` (v1), `dataset-test-download` (v1).
- `dataset-delivery` (v1) was created from `scripts/build_private_dataset_function.py`'s bundle of
  `supabase/functions/dataset-delivery/` + `_shared/`. **Reconciled conflict:** the deployment
  connector available to this session creates an *inline single-file* function, so the deployed
  body is the esbuild bundle, not the multi-file source tree. A later edit to any source file must
  be re-bundled and redeployed with `update_edge_function`, and the bundled body must be diffed
  against `esbuild`'s output of the same commit. This is a known tooling limitation, not a second
  implementation: `_shared/` remains the only edited source.
- Test-only direct Storage read policy was dropped; a cached direct response remained readable after removal, which is why no client-direct path exists in this contract.

<a id="archive-private-dataset-contract-10-operations"></a>
#### 10. Operations

<a id="archive-private-dataset-contract-101-publish-a-real-generation-after-the-gates"></a>
##### 10.1 Publish a real generation (after the gates)

1. Build/validate the complete set from trusted `main` (`scripts/validate_assets.py` green).
2. `--dry-run` (prints the generation, count, bytes, manifest digest; uploads nothing).
3. `--confirm-publish --expected-epoch <current>` (stage, verify, commit, activate).
4. Verify: manifest and file requests for an approved and an unapproved account, exact count/hashes, and that the app installs exactly that generation.
5. Record the generation, digest, count, epoch and run id.

`publish-private-dataset.yml` does 1, 3, and part of 4 for you: it validates the tree, refuses a
publish without an `--expected-epoch` matching the live pointer, then after activation runs the
refusal probe and a delivery sweep (`scripts/test_private_dataset_live.py`) that fetches
`/access`, `/manifest` and every `/file` and compares each byte with the checked-in file.
Step 4's last clause — the app installing exactly that generation on a device — is still manual.

<a id="archive-private-dataset-contract-102-restore-or-revoke-an-account-operator-service_role-only"></a>
##### 10.2 Restore or revoke an account (operator, service_role only)

```sql
-- approve / restore
insert into public.dataset_access_approvals(user_id, status) values ('<uuid>','approved')
  on conflict (user_id) do update set status='approved', updated_at=now();
-- revoke
insert into public.dataset_access_approvals(user_id, status) values ('<uuid>','revoked')
  on conflict (user_id) do update set status='revoked', updated_at=now();
-- verify
select user_id, status, updated_at from public.dataset_access_approvals where user_id='<uuid>';
```

After any revocation experiment, restore the approved test account and verify it separately (`select`), even if the experiment failed.

<a id="archive-private-dataset-contract-103-turn-off-the-diagnostics-field-after-a-healthy-publish"></a>
##### 10.3 Turn off the diagnostics field after a healthy publish

`DATASET_DIAGNOSTICS=1` makes a `verification` failure include the status Auth returned. It is
safe (the verification step already failed, so no route ran and no caller reached data) but it
is not meant to stay on. After a publish whose delivery sweep passes end to end, unset it:

```sql
-- an edge function secret, not an APK value: use the project's secret store or the dashboard
-- (this repository's only authenticated deployment path is the connector, which cannot run here)
```

Then confirm with a request that has no `x-diag-key`: a forced verification failure must come
back as exactly `{"status":"unavailable","reason":"verification"}` with no `upstream`.

<a id="archive-private-dataset-contract-104-roll-back-a-generation"></a>
##### 10.4 Roll back a generation

Read the pointer, then `select public.dataset_activate('<previous1>', 'operator:<name>', <observed_epoch>)`; verify byte availability of the target before and after; confirm the audit row with `action = 'rollback'`.

<a id="archive-private-dataset-contract-11-verification-matrix-each-line-maps-to-a-named-test"></a>
#### 11. Verification matrix (each line maps to a named test)

| Contract area | Automated test |
|---|---|
| §1/§3 generation and path grammar, limits, manifest canonical form | `scripts/tests/test_private_dataset_manifest.py` |
| §4 shared vectors across Python/TS/Kotlin | `scripts/tests/test_private_dataset_contract.py` (+ `supabase/functions/tests/contract.test.mjs`, `app/src/test/.../PrivateDatasetContractTest.kt` read the same fixtures) |
| §5 RLS, grants, insert-only trigger, revocation precedence, epoch CAS | `supabase/functions/tests/dataset-delivery.test.mjs`; live SQL assertions are run ad hoc against the project (there is no committed `test_private_dataset_backend.py`) |
| §6 access/manifest/file, errors, headers, no-store, bounds | `supabase/functions/tests/dataset-delivery.test.mjs`; live refusals via `scripts/test_delivery_endpoint.py` |
| §7 publisher validation, manifest-last, no activation on failure | `scripts/tests/test_publish_private_dataset.py` |
| §8 state machine, epoch/session, freshness, deletion rules | `app/src/test/.../DatasetAccessCoordinatorTest.kt` |
| §8.2/§8.3 gate coverage, locked Home/Settings, widget stop | `app/src/test/.../AccessGatingTest.kt`, `PrivateDatasetInstallerTest.kt`, `AppShellLockTest.kt` |
| Live delivery after a publish: `/access`, `/manifest`, every `/file` byte, plus inactive/unsigned/unapproved refusals | `.github/workflows/publish-private-dataset.yml` ("Fetch the published generation the way a device would") → `scripts/test_private_dataset_live.py`, with offline tests in `scripts/tests/test_private_dataset_live.py`. Skips, rather than passing, when no approved test password is configured; the device check below is then the remaining proof. |
| Revocation with the same token, and restore | The approval row is read per request (`approvalFor`), so revocation takes effect on the next request with no session change; exercised by `DatasetAccessCoordinatorTest.kt` offline. There is no committed live workflow for it. |

The device check is still required: no automated test here signs in as a person on a phone,
installs a generation over the network and renders it.


<a id="archive-release-publisher-pin-audit"></a>
## Consolidated record: `release-publisher-pin-audit.md`

> Preserved from `release-publisher-pin-audit.md` during the documentation consolidation on 2026-12-12.
> This is a reference record, not new verification or approval. Original status statements,
> line-number citations and proposed workflows describe their original point in time.

<a id="archive-release-publisher-pin-audit-source-release-publisher-and-embedded-pin-audit"></a>
### Source release-publisher and embedded-pin audit

<a id="archive-release-publisher-pin-audit-changes-and-scope"></a>
#### Changes and scope

The source `release.yml` legacy `build_release` input and entire `build-release` job are removed, including its version allocator, signing-secret access and `gh release create`. Local Gradle release builds remain possible. CI, dataset updates, opt-in private debug diagnostic artifacts and public JSON sync remain. Before script grouping, JSON sync was compared byte-for-byte against the Phase A state. The subsequent directory reorganization updates only its script paths/module commands; the JSON sync gates and publication scope are preserved.

All eight local workflow files were searched for Android release tasks and GitHub release publication. The corresponding eight remote workflow registrations were also enumerated read-only. The legacy job was the only identified Android release publisher in these source workflows. Other contents-write jobs support dataset commits or branch deletion; the private dataset publisher is not an APK publisher.

This is not proof that external processes cannot publish. PAT holders, GitHub Apps, authorized people, external CI and workflows in other repositories can potentially publish independently. Those must be inventoried by the owner. Old workflow revisions may also be dispatched on old refs by authorized users. Removal takes effect for the updated workflow revision after merge; it is not a repository-wide server-side publication lock and does not revoke credentials or cancel old runs. No such settings or credentials were changed.

<a id="archive-release-publisher-pin-audit-what-the-current-hardening-gate-actually-proves"></a>
#### What the current hardening gate actually proves

`scripts/security/hardening_lanes.py::_pinned_signer_cert` reads **only** `os.environ['EXPECTED_CERT_SHA256']`. It checks for a nonempty 64-character hex value. It does not read signer certificates, BuildConfig/DEX constants or native pin data from the APK. The output/help now states this explicitly. Existing ZIP entry checks prove only that both `libsentinel.so` entries exist, not their pin values or enforcement logic. R8 mapping and manifest-debuggable checks are independent checks, not signer authorization.

<a id="archive-release-publisher-pin-audit-finished-apk-reliable-checks-and-limitations"></a>
#### Finished APK: reliable checks and limitations

1. Run Android SDK `apksigner verify --verbose --print-certs` on the exact final APK and compare the parsed signer certificate SHA-256 against an independently approved certificate fingerprint. Fail on tool errors, unrecognized output, unexpected extra signers or an unapproved signer. Compare the certificate digest, not the public-key digest. Do not derive the approval solely from the keystore used by the build. This verifies the APK signature and signer identity, **not the embedded application pin**.
2. Extract the manifest application ID, version name and version code from that same APK, rather than trusting build environment variables. For sideloading the approved pin should match the actual APK signer; Play's installed signer is a separate distribution consideration.
3. The Kotlin pin starts as `BuildConfig.EXPECTED_CERT_SHA256`. R8 may inline, rename or eliminate the original field/class, so finding a matching DEX string is only corroboration. Absence of that field or a simple string-search result cannot prove enforcement.
4. Native `sentinel.cpp` defines a 64-byte `kObfPin`, XOR-encoded at compile time using `SENTINEL_SALT`; each ARM ABI has its own binary. Salt comes from versionName's Java hash and versionCode in Gradle, using wrapping unsigned 32-bit arithmetic. CMake builds with `-O2` and hidden visibility; the optimizer may change storage/code layout. There is no stable exported pin getter or verifiable record format. A raw byte search for a recomputed encoding is not reliable proof of the pin used by execution. Checking only one ABI is insufficient.
5. Stronger evidence requires reviewed per-ABI native disassembly/data-flow analysis of the extracted libraries, or a deliberately designed, independently validated artifact inspection interface plus behavioral tests. A future inspectable pin record alone would prove record contents, not that executable code uses them. Do not call the current gate embedded-pin verification.
6. Behavioral installation/launch tests can corroborate a specific device/ABI path, but are not a universal static proof. The native code deliberately treats the public test key as report-only and permits signer parse failures; it is not a fail-closed release-authenticity verifier. Host tests compile the source separately, not the final packaged ARM libraries. No APK was built, re-signed or installed for this investigation.

<a id="archive-release-publisher-pin-audit-pending-gates-and-historical-audit"></a>
#### Pending gates and historical audit

The highest distributed versionCode remains unknown. Ten historical release APK assets were inventoried, but downloads redirect to a host unavailable in this workspace; no manifests were inspected. Distribution outside GitHub is unconfirmed. No baseline or production allocation is established here.

The runner agent may prepare its reviewed preflight and release design, but allocation/signing/publication stay blocked pending the verified baseline, legacy/external publisher coordination, independent signer approval and explicit test-release approval. This document does not authorize release execution.
