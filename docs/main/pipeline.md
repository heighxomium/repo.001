# Data pipeline: from upstream APIs to the device

```
Rone Arena API ──▶ scripts/build_*.py ──▶ validate_assets.py ──▶ commit to main ──▶ sync_cdn_assets.py ──▶ heighxomium/repo.cdn (main)
 (laptop or CI)     atomic sidecar write       (offline checks)      (6 files)            (JSON only)             repo.001/datasets/<path>
                                                                                                                    │
                                             Settings ▸ Game datasets ▸ update all ──▶ DatasetUpdater ──▶ jsDelivr @<commit>  (fallback raw.githubusercontent.com)
                                                                          │
                                                       DatasetStore.requireNotOlderThanInstalled → validateDataset → installGeneration
```

The split is deliberate: **the network side of the pipeline lives in Python, on a laptop or in GitHub Actions, never in the app.** The app's only runtime request is to the project's own CDN mirror, and only on an explicit user tap.

## 1. Producers (`scripts/`)

| Script | Stages | Upstream | Writes |
|---|---|---|---|
| `build_hero_rankings.py` | one stage | Rone `heroes` rank table (all ranks, 7 days) | `heroes/ranking.json` → `rankings` block (atomic merge; the tier snapshot siblings are preserved; the catalogue is never touched) |
| `build_hero_enrichment.py` | `detail` | `heroes/{id}`, `heroes/{id}/skill-combos` | additive keys in `heroes/skills.json` (`skills[].skillId/cdCost/tags`, `skillOrder`, `combos`) |
| | `matchups` | `heroes/{id}/stats`, `heroes/{id}/counters`, `heroes/{id}/relations` | additive keys in `heroes/synergies.json` (measured `winRateDelta`, provenance) |
| | `trends` | `heroes/{id}/trends` | additive keys in `heroes/ranking.json` tier rows (`trendDays`, `patchTrend`) |
| | `audit` | `heroes`, `heroes/positions` | nothing — roster/lane parity report only |
| `build_academy_assets.py` | `reference` | Academy `meta/version`, `roles`, `spells`, `emblems` | `academy/reference.json` |
| | `equipment` | Academy `equipment`, `equipment/expanded` | `academy/equipment.json` (with the reviewed `catalogId` join) |
| | `buildpath` | Academy `equipment/expanded` (`targetequipid` reverse graph) | `items/buildpath.json` (`buildComponents[]`, exact reverse `buildsInto[]`, `recipeTier`; a row whose live components do not all resolve is left untouched) |
| | `heroes` | Academy `heroes/catalog` (audit), `heroes/{id}/lane`, `heroes/{id}/builds?lane=`, `heroes/{id}/win-rate/timeline` | `heroes/academy.json` (one record per catalogue hero; full data for heroes the API measures) |
| | `audit` | Academy `heroes/catalog` | nothing — id parity report |
| `sync_cdn_assets.py` | — | local assets directory | copies `*.json` into a checkout of `heighxomium/repo.cdn` under `repo.001/datasets/`; never binaries, never outside the prefix |
| `validate_assets.py` | — | bundled assets | offline checks (§3); exit status is the gate |
| `hardening_lanes.py` | `list`, `verify-apk` | release APK, R8 mapping | hardening gate — see [`hardening.md`](hardening.md) |

Every producer writes through the same two shared modules, so the rules cannot drift between scripts:

- **`rone_client.py`** — the only HTTP code: documented HTTPS hosts only (primary `arena.fastapicloud.dev/api`, mirror `arena.rone.dev/api`), a `User-Agent` naming the tool (`MLBBPlus-DataBuilder/1.0 (dataset snapshot; contact via repository)` — Rone asks for a contact address in it, see [`links.md` §4](links.md#4-attribution-obligations)), bounded response bodies, bounded retries that honour `Retry-After` (429 and 503 are retried), 503 failover to the alternate base **read from the body's `alternative_endpoint`** when it names a documented host, redirects restricted to the documented hosts, and a throttle inside the published 50 requests / 10 s per-IP limit. Transport and sleep are injectable, so the unit tests run offline.
- **`rone_assets.py`** — the sidecar contract: an envelope (`version`, `updated`, container array), records joined to the catalogue by numeric id, deterministic serialisation (sorted keys, fixed float formatting), and atomic replacement (write to a temp file in the same directory, then rename). A failed stage leaves the previous file untouched. Field validators raise the same error type as the client; a writer refuses to edit a document it does not understand.

Flags the producers accept (not every script has every one): `--fetch` (network; without it the script only reports what it would change), `--input-json` / `--input-dir` (replay a captured response), `--dry-run`, `--api-base`, `--assets-dir`, `--roster`, `--output`; `--stage` selects the stage where a script has more than one. `--help` lists the exact set.

## 2. Running a refresh

**Laptop** (repo root, Python 3.12, no extra packages):

```bash
python3 scripts/build_hero_rankings.py --fetch                 # rankings block
python3 scripts/build_hero_enrichment.py --stage detail   --fetch
python3 scripts/build_hero_enrichment.py --stage matchups --fetch
python3 scripts/build_hero_enrichment.py --stage trends   --fetch
python3 scripts/build_hero_enrichment.py --stage audit    --fetch   # report only
python3 scripts/build_academy_assets.py  --stage reference --fetch
python3 scripts/build_academy_assets.py  --stage equipment --fetch
python3 scripts/build_academy_assets.py  --stage heroes    --fetch
python3 scripts/validate_assets.py                               # must pass before committing
python3 -m unittest discover -s scripts/tests -p "test_*.py"           # tooling tests
```

Commit the seven generated text files (`heroes/ranking.json`, `heroes/skills.json`, `heroes/synergies.json`, `heroes/academy.json`, `academy/reference.json`, `academy/equipment.json`, `items/buildpath.json`) to `main`. The push triggers the CDN sync (§4).

**GitHub Actions** — *Dataset Update, CI, CDN Sync and Android Release Build* (`release.yml`), manual dispatch from `main` with three tasks and one diagnostics flag: `update_datasets` (Python tests + text **and image** datasets, committed to `main` — default **off**), `ci_and_sync_cdn` (CI then CDN mirror — default **off**), `build_release` (signed release APK + AAB with the date-based version — default **on**) and `upload_ci_artifacts` (attempt a `ci` artifact upload — default **off**, see item 2). A successful release build **always** publishes; there is no artifact-only path. Stages run in order and each later stage runs only if the earlier selected ones succeeded:

1. `update_datasets` — Python unit tests → pre-flight `validate_assets.py` → `build_hero_rankings.py --fetch` → enrichment stages (`detail`, `matchups`, `trends`, `audit`; a failed stage is a warning and its file is left untouched) → Academy stages (`reference`, `equipment`, `buildpath`, `heroes`, `audit`; same rule) → image stage (`build_image_assets.py --stage all --fetch`; a per-file failure leaves that file untouched, but the stage **hard-fails once `icons/manifest.json` has shipped** so a broken image build cannot look green) → post-build `validate_assets.py` → two commits directly to `main` ("Update image datasets", then "Update Rone hero datasets" — media first, so every pushed state validates). Dispatching from any other branch fails the job.
2. `ci` — validator/CDN/hardening tooling tests, `validate_assets.py`, JDK 17 + SDK 37 + NDK 27.2.12479018 + CMake 3.22.1, then `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`. Diagnostics go into the **job summary**, not an artifact: `scripts/ci_summary.py` (`if: always()`, always exits 0) renders the unit-test totals and failed test names from the JUnit XML, the lint findings by severity and issue id from `lint-results-debug.xml`, and the debug APK's size — and says plainly when a report is absent, so a job that died before Gradle ran cannot look like a clean one. The artifact upload still exists but is **opt-in** behind `upload_ci_artifacts`, because this repository is private, Actions artifact storage is metered, and the quota is exhausted: every upload annotated `Failed to CreateArtifact: Artifact storage quota has been hit` and the repository's artifact list is empty, so an always-on upload only added an error annotation to green runs. It stays `if: always()` + `continue-on-error`, so ticking the box can never decide the job's outcome; the Gradle step's own `::error::` lines remain the primary failure channel. `sync_cdn` (same task) then mirrors the validated JSON to the CDN repo (§4).
3. `build_release` — validates assets, computes the release version (below), loads the upload key from secrets (`RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD`, optional `KEY_ALIAS`; absent → the committed **test** key), derives `EXPECTED_CERT_SHA256` from that keystore, installs `cmdline-tools` for `apkanalyzer`, runs `./gradlew :app:assembleRelease :app:bundleRelease`, then `hardening_lanes.py verify-apk … --require-signer-pin`. The job uploads **no** Actions artifact — the repository is private, so artifact storage is metered against the account quota and has failed outright; publishing reads `app/build/outputs` directly instead.
4. `publish release` — runs **in the same job**, straight from `app/build/outputs`, with no artifact hop. `gh release create` with tag and title = the computed version, targeted at the exact built commit, attaching the **APK, AAB and hardening report**; the APK is then mirrored, with a generated `release-notes.md`, to the public CDN repository's `releases/latest/repo.001` (§4.1). An unchecked `build_release` skips the whole job, so nothing publishes.

**Versioning** (computed once in `build_release`, exported as `APP_VERSION` / `APP_VERSION_CODE` to the Gradle build and shared with the release steps): `VERSION="v.$(date +'%Y.%m%d').<run number>.<run id>"` — e.g. `v.2026.1206.83.1762428582909`. `versionCode` is the derived monotonic int `YYMMDD*1000 + min(run, 999)` (the four-digit-year name cannot fit Play's 2,100,000,000 cap).

On **push** and **pull_request** events the same workflow runs only `python-tests` (unit tests + `validate_assets.py`); PRs additionally run `ci`; pushes to `main` additionally run `sync_cdn` when the push touched `app/src/main/assets/**/*.json` or `scripts/sync_cdn_assets.py`.

## 3. Validator (`validate_assets.py`)

Offline, deterministic, run on laptop, in `update_assets`, `ci`, `sync_cdn` and `build-release`. It fails on:

- JSON syntax errors in any catalogue, sidecar, patch or guide file (sidecars are re-joined onto the catalogue records by id before the cross-field checks);
- duplicate hero/item ids, or declared totals that differ from actual counts;
- `coreBuild` / `coreItems` ids that do not resolve in the item catalogue (or disagree with each other), `buildPathIds` / `buildsInto` references that do not resolve;
- any local image path that has no bundled file;
- matchup arrays with self-links, duplicates or unknown ids;
- a record storing one relation twice under two spellings (`counters` and `goodAgainst`, `synergies` and `bestPartners`, …): the loader folds the legacy name into the canonical field, so a file carrying both publishes redundancy and hides which list the player sees. A *disagreeing* pair only warns — picking between the two needs the upstream source, not a validator (see [`data.md`](data.md) §4 for the one place that was resolved);
- an item relation key holding ids from the wrong catalogue (hero ids under `counters`/`goodAgainst`, item ids under `goodWithHeroes`, …) — warns, because the ids still resolve somewhere and only the loader's preference decides whether they are read; an id in **neither** catalogue fails;
- guide hero picks that do not resolve to the hero catalogue by name; Roam picks and candidate pool that disagree with lane labels;
- the five lanes' shared guide blocks (`meta.objectives`, `meta.battle_spells`, `meta.objective_timers`, `meta.how_to_use`) diverging from each other: a patch that moves the Turtle cap or rewords Lord's reward changes every lane at once, so those copies are diffed leaf by leaf and up to four differing paths are named;
- `heroes/ranking.json` tier snapshot or `rankings` rows that do not resolve against the hero catalogue;
- when present: Rone enrichment keys that are not measured (`winRateDelta` must come from a measured sample, `combos`, `skillOrder` well-formed);
- provider-credit drift ([`links.md`](links.md) §4): an asset field that names Rone but is not the sentence in `scripts/rone_assets.py`, a superseded wording surviving **anywhere** in the assets (a list element counts), a producer that restates the sentence instead of importing it, a consolidated `strings.xml` credit block that drifts / stops naming MLBBDex, the wiki or CC BY-SA / loses the `api_source_link` label, or **any other** string resource that names the provider. `scripts/sync_attribution.py` fixes the asset side; it is idempotent and rewrites nothing else in a file. `--strings-xml PATH` points the credit rules at a copy (the test harness uses it).

Warnings (do not fail) — on the current bundled generation there are two recommended talent names with no Academy talent entry (`Inspiration`, `Weapon Master`), seven curated `items/portraits/*.webp` files the icon manifest does not claim, and three referenced equipment icons the fetch has not delivered (`2010`, `2210`, `3011`; the UI renders the tinted-tile fallback). The relation-spelling and shared-guide-fact rules report nothing: the bundled generation is clean on both. The list is what `validate_assets.py` prints on a clean checkout — read it there rather than trusting a count here. The former "22 Academy build item ids" warning is gone: the bundled equipment table is now the full 184-entry feed, so build item ids either join the catalogue by the table's published name or (for an id no table publishes) render as an honest unknown-item chip — never by catalogue id.

## 4. CDN mirror

`heighxomium/repo.cdn` (`main`) is a public repository that mirrors the validated JSON datasets under `repo.001/datasets/<same path as assets>`. `sync_cdn_assets.py --source app/src/main/assets --target-repo <checkout> --prefix repo.001/datasets --print-commit-message` copies only `*.json`, prunes empty directories and deletions strictly inside the prefix, and prints a commit message; the workflow commits and pushes with `secrets.CDN_SYNC_TOKEN` (a fine-grained token scoped to `repo.cdn`, Contents read/write). The job is serialised (`concurrency: sync-cdn`). Images are **not** mirrored — a generation is JSON only, so portraits and emblems always come from the APK.

### 4.1 Release APK (`releases/latest/repo.001`)

The release APK is mirrored separately, because the app repository is **private**: GitHub meters Actions artifact storage on private repositories and eventually `upload-artifact` fails outright, which is how releases stopped appearing. `mirror_release_assets.py --source app/build/outputs --target-repo cdn --version <version> --commit <sha> --published-at <iso8601>` publishes into **`releases/latest/repo.001/`** in the public `repo.cdn` — one directory per project under `latest/` — containing exactly two things:

| File | Why |
|---|---|
| `app-release.apk` | the side-loadable build |
| `release-notes.md` | generated release record: version, publish time, commit, and the APK's size and sha256 |

**The `.aab` is never mirrored.** It is a store package, not something a user installs by hand, so it exists only on the `repo.001` release page (alongside the APK and the hardening report). The mirror **empties the target directory first** so "latest" can never accumulate older packages; the wipe is confined to the resolved `releases/latest/repo.001` path (a prefix that escapes the checkout is refused) and happens only after the source is confirmed to hold an APK, so a failed run cannot destroy the published set. A flat layout left by an earlier release (`releases/latest/*.apk`, an `.aab`, a `manifest.json`) is pruned on the next run, since `latest/` must hold project directories and nothing else. The first live release also wrote `changelog.md`, which was renamed to `release-notes.md`; that name is on the script's retire list, so a run clears it instead of leaving two files describing the same build.

This is a mirror, not a move: the GitHub release still belongs to `repo.001`, because the tag and generated notes document the app build.

## 5. In-app update (`DatasetUpdater` → `DatasetStore`)

Triggered only by the user: Settings ▸ Game datasets ▸ update. Sequence:

1. `fetchCurrentCommitSha` — `GET https://api.github.com/repos/heighxomium/repo.cdn/git/ref/heads/main` (≈400 bytes; the commits endpoint is avoided because it grows past the size guard). The SHA must match the commit pattern or the update fails.
2. For every path in the `DatasetStore` manifest: `downloadWithRetry` — primary `https://cdn.jsdelivr.net/gh/heighxomium/repo.cdn@<sha>/repo.001/datasets/<path>`, fallback `https://raw.githubusercontent.com/heighxomium/repo.cdn/<sha>/repo.001/datasets/<path>`. 3 attempts per file, 15 s connect/read timeouts, 8 MB per-file cap, `Untrusted dataset URL` unless the address starts with the allowed prefix; transient I/O errors and 5xx/404 retry, deterministic errors fail fast.
3. `requireNotOlderThanInstalled` — every group's downloaded version must not be older than the installed one.
4. Validation and install (`validateDataset`, `validateCrossReferences`, `uniqueIds`, `requireIdReferences`), a new generation directory under `filesDir/mlbb-datasets/`, then the `active-generation` marker is switched; the previous generation stays for rollback; stale `staging-*` directories are removed.
5. Every step appends a `DatasetLogLine` to the plain-text **Download log** in the card, so a bug report can include the whole trace.

Nothing is downloaded in the background; `WidgetBootReceiver` and the overlay never touch the network.

## 6. Ranking block

`build_hero_rankings.py` validates the complete source slice against the bundled roster, then applies **MLBBDex's tier rule** (`achedon12/mlbb`, `src/lib/tier-list.ts` — `WEIGHT_BAN 0.25`, `THRESHOLD_RELIABILITY 0.3`, `GAP_FRAGILE 2`, tiers S+ 56 / S 53 / A 50.5 / B 48 / C; the same rule behind the MLBBDex tier list, whose measurements also come from Rone) deterministically; the constants were re-checked against that file on 2026-12-05. Rates are converted to percentage points first (0.506 → 50.6): `raw = win + 0.25 × ban`; `tier` from fixed thresholds on the raw score (`S+` ≥ 56, `S` ≥ 53, `A` ≥ 50.5, `B` ≥ 48, else `C`); `adjustedWin = 50 + (win − 50) × pick / (pick + 0.3)`; `adjusted = adjustedWin + 0.25 × ban`; `lowSample` when `pick < 0.3 %` or `|win − adjustedWin| ≥ 2`. `compositeRank` sorts by tier order, then non-low-sample first, then adjusted score, raw score, hero id; `winRateRank` by win rate. The block records `formulaId` (`achedon12-mlbb-tier-list-v1`), `calculatorVersion`, `tiers` thresholds, `reliability` thresholds, `provider`, `sourceEndpoint`, `scope`, `rateUnits`, `attribution`, `generatedAt` so the app can print its provenance, and the producer refuses to merge into a block produced by a different formula or calculator version.

## 7. Provider terms

Rone's hosted service has terms of its own (`HOSTED_API_TERMS.md` in `ridwaanhall/rone-arena-api`, separate from the code's BSD-3-Clause licence; re-read 2026-12-05 at revision `9fa5a03`, API 1.9.7):

- **Credit:** *"Data from [Rone Arena API](https://arena.rone.dev). Game data © Moonton."* (short form "Data: Rone Arena API" with a link is accepted). The producers import the sentence from `scripts/rone_assets.py` and `scripts/sync_attribution.py` rewrites it into older generations, so every generated `attribution` field carries it. In the app it is rendered once — the DATA SOURCES & CREDIT block in Settings → Data status & troubleshooting — and every screen that shows provider data links there with a small "API source" label; that consolidation is an owner decision of 2026-12-11 and a deliberate departure from the terms' "wherever its data is shown" wording, recorded in [`links.md` §4](links.md#4-attribution-obligations).
- **Use:** free and not for profit — personal projects, community tools, study, one's own stream are fine; selling, ads, paid tournaments, sponsored broadcasts and trading need written permission (`hello@rone.dev`; permissions are listed at `arena.rone.dev/permissions`). Paid plans are announced for 2027; free use stays.
- **Rate limit:** 50 requests / 10 s per IP on `arena.rone.dev` → HTTP 429 and a 10 s block; a 429 with `UPSTREAM_RATE_LIMITED` means the game's service is throttling — wait minutes. Responses carry `Cache-Control: public, max-age=300`; the producers' one-request-per-200 ms throttle stays well inside the limit.
- **Failover:** a high-traffic 503 names the alternate host in `alternative_endpoint`; the client reads it instead of assuming a host (maintenance 503s have nowhere to fail over to).
- **Identification:** send a `User-Agent` naming the app and a contact — done, minus the contact (open item).
- **Deprecation:** retiring endpoints are flagged `deprecated` in the OpenAPI schema rather than removed; check the schema before adding a stage.
- **No service level / no warranty:** the pipeline therefore commits only validated output and never blocks a release on Rone being reachable (a failed stage leaves its file untouched).

MLBBDex's public API (used once, for the lane reconciliation) is CC BY-SA data from the Mobile Legends wiki with a 90 requests / min limit; see [`links.md`](links.md#2-data-providers). The tier snapshot is MLBBDex's recomputed list on its own sync date, and the item catalogue is wiki material; both carry their own caveats in [`links.md` §7](links.md#7-provenance-and-methodology).

## 8. Adding a producer stage or a new file

1. Add the stage to the right script (or a new script that imports `rone_client` / `rone_assets`); write only additive keys unless the file is new.
2. Register a new file in `DatasetStore.files` (its own group), in the `release.yml` commit list, in `validate_assets.py`, and in the asset tables of [`data.md`](data.md). A new file must never be required for the first release that ships it.
3. Add fixtures and tests under `scripts/tests/test_*.py`; keep `--input-json` replay working.
4. Document the endpoints consumed and the provider terms in [`links.md`](links.md); re-read Rone's `HOSTED_API_TERMS.md` and the OpenAPI `deprecated` flags when the API version changes.
