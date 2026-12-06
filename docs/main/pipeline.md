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
| | `equipment` | Academy `equipment`, `equipment/expanded` | `academy/equipment.json` |
| | `heroes` | Academy `heroes/catalog` (audit), `heroes/{id}/lane`, `heroes/{id}/builds?lane=`, `heroes/{id}/win-rate/timeline` | `heroes/academy.json` (one record per catalogue hero; full data for heroes the API measures) |
| | `audit` | Academy `heroes/catalog` | nothing — id parity report |
| `sync_cdn_assets.py` | — | local assets directory | copies `*.json` into a checkout of `heighxomium/repo.cdn` under `repo.001/datasets/`; never binaries, never outside the prefix |
| `validate_assets.py` | — | bundled assets | offline checks (§3); exit status is the gate |
| `hardening_lanes.py` | `list`, `verify-apk` | release APK, R8 mapping | hardening gate — see [`hardening.md`](hardening.md) |

Every producer writes through the same two shared modules, so the rules cannot drift between scripts:

- **`rone_client.py`** — the only HTTP code: documented HTTPS hosts only (primary `arena.fastapicloud.dev/api`, mirror `arena.rone.dev/api`), bounded response bodies, bounded retries that honour `Retry-After`, 503 failover to the alternate base, redirects restricted to the documented hosts, and a throttle inside the published 50 requests / 10 s limit. Transport and sleep are injectable, so the unit tests run offline.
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
python3 -m unittest discover -s scripts -p "test_*.py"           # tooling tests
```

Commit the six generated files (`heroes/ranking.json`, `heroes/skills.json`, `heroes/synergies.json`, `heroes/academy.json`, `academy/reference.json`, `academy/equipment.json`) to `main`. The push triggers the CDN sync (§4).

**GitHub Actions** — *Dataset Update, CI, CDN Sync and Android Release Build* (`release.yml`), manual dispatch from `main` with six checkboxes (all on by default): `update_assets`, `enrich_heroes`, `update_academy`, `run_ci`, `sync_cdn`, `run_release`. Stages run in order and each later stage runs only if the earlier selected ones succeeded:

1. `update_assets` — Python unit tests → pre-flight `validate_assets.py` → `build_hero_rankings.py --fetch` → enrichment stages (`detail`, `matchups`, `trends`, `audit`; a failed stage is a warning and its file is left untouched) → Academy stages (`reference`, `equipment`, `heroes`, `audit`; same rule) → post-build `validate_assets.py` → commit **only the six files** directly to `main` ("Update Rone hero datasets"). Dispatching from any other branch fails the job.
2. `ci` — validator/CDN/hardening tooling tests, `validate_assets.py`, JDK 17 + SDK 37 + NDK 27.2.12479018 + CMake 3.22.1, then `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`; reports and the debug APK are uploaded as artifacts.
3. `sync_cdn` — mirrors the validated JSON to the CDN repo (§4).
4. `build-release` — validates assets, loads the upload key from secrets (`RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD`, optional `KEY_ALIAS`; absent → the committed **test** key), derives `EXPECTED_CERT_SHA256` from that keystore, installs `cmdline-tools` for `apkanalyzer`, runs `./gradlew :app:assembleRelease :app:bundleRelease`, then `hardening_lanes.py verify-apk … --require-signer-pin`; uploads the APK, AAB and `build/hardening/report.json` as artifacts. Nothing is published to Releases automatically.

On **push** and **pull_request** events the same workflow runs only `python-tests` (unit tests + `validate_assets.py`); PRs additionally run `ci`; pushes to `main` additionally run `sync_cdn` when the push touched `app/src/main/assets/**/*.json` or `scripts/sync_cdn_assets.py`.

## 3. Validator (`validate_assets.py`)

Offline, deterministic, run on laptop, in `update_assets`, `ci`, `sync_cdn` and `build-release`. It fails on:

- JSON syntax errors in any catalogue, sidecar, patch or guide file (sidecars are re-joined onto the catalogue records by id before the cross-field checks);
- duplicate hero/item ids, or declared totals that differ from actual counts;
- `coreBuild` / `coreItems` ids that do not resolve in the item catalogue (or disagree with each other), `buildPathIds` / `buildsInto` references that do not resolve;
- any local image path that has no bundled file;
- matchup arrays with self-links, duplicates or unknown ids;
- guide hero picks that do not resolve to the hero catalogue by name; Roam picks and candidate pool that disagree with lane labels;
- `heroes/ranking.json` tier snapshot or `rankings` rows that do not resolve against the hero catalogue;
- when present: Rone enrichment keys that are not measured (`winRateDelta` must come from a measured sample, `combos`, `skillOrder` well-formed).

Warnings (do not fail) — the two on the current seed are: two recommended talent names with no Academy talent entry (`Inspiration`, `Weapon Master`), and one Academy build item id (3007) that resolves to neither the Academy equipment table nor the catalogue (it renders as a bare name).

## 4. CDN mirror

`heighxomium/repo.cdn` (`main`) is a public repository that mirrors the validated JSON datasets under `repo.001/datasets/<same path as assets>`. `sync_cdn_assets.py --source app/src/main/assets --target-repo <checkout> --prefix repo.001/datasets --print-commit-message` copies only `*.json`, prunes empty directories and deletions strictly inside the prefix, and prints a commit message; the workflow commits and pushes with `secrets.CDN_SYNC_TOKEN` (a fine-grained token scoped to `repo.cdn`, Contents read/write). The job is serialised (`concurrency: sync-cdn`). Images are **not** mirrored — a generation is JSON only, so portraits and emblems always come from the APK.

## 5. In-app update (`DatasetUpdater` → `DatasetStore`)

Triggered only by the user: Settings ▸ Game datasets ▸ update. Sequence:

1. `fetchCurrentCommitSha` — `GET https://api.github.com/repos/heighxomium/repo.cdn/git/ref/heads/main` (≈400 bytes; the commits endpoint is avoided because it grows past the size guard). The SHA must match the commit pattern or the update fails.
2. For every path in the `DatasetStore` manifest: `downloadWithRetry` — primary `https://cdn.jsdelivr.net/gh/heighxomium/repo.cdn@<sha>/repo.001/datasets/<path>`, fallback `https://raw.githubusercontent.com/heighxomium/repo.cdn/<sha>/repo.001/datasets/<path>`. 3 attempts per file, 15 s connect/read timeouts, 8 MB per-file cap, `Untrusted dataset URL` unless the address starts with the allowed prefix; transient I/O errors and 5xx/404 retry, deterministic errors fail fast.
3. `requireNotOlderThanInstalled` — every group's downloaded version must not be older than the installed one.
4. Validation and install (`validateDataset`, `validateCrossReferences`, `uniqueIds`, `requireIdReferences`), a new generation directory under `filesDir/mlbb-datasets/`, then the `active-generation` marker is switched; the previous generation stays for rollback; stale `staging-*` directories are removed.
5. Every step appends a `DatasetLogLine` to the plain-text **Download log** in the card, so a bug report can include the whole trace.

Nothing is downloaded in the background; `WidgetBootReceiver` and the overlay never touch the network.

## 6. Ranking block

`build_hero_rankings.py` validates the complete source slice against the bundled roster, then applies the documented achedon12/mlbb-tier-list calculation deterministically. Rates are converted to percentage points first (0.506 → 50.6): `raw = win + 0.25 × ban`; `tier` from fixed thresholds on the raw score (`S+` ≥ 56, `S` ≥ 53, `A` ≥ 50.5, `B` ≥ 48, else `C`); `adjustedWin = 50 + (win − 50) × pick / (pick + 0.3)`; `adjusted = adjustedWin + 0.25 × ban`; `lowSample` when `pick < 0.3 %` or `|win − adjustedWin| ≥ 2`. `compositeRank` sorts by tier order, then non-low-sample first, then adjusted score, raw score, hero id; `winRateRank` by win rate. The block records `formulaId` (`achedon12-mlbb-tier-list-v1`), `calculatorVersion`, `tiers` thresholds, `reliability` thresholds, `provider`, `sourceEndpoint`, `scope`, `rateUnits`, `attribution`, `generatedAt` so the app can print its provenance, and the producer refuses to merge into a block produced by a different formula or calculator version.

## 7. Provider terms

The Rone Arena API is free for non-commercial use with **visible attribution** ("Statistics provided by Rone Arena API (arena.rone.dev).") and asks for written permission for advertising-funded or commercial use; 50 requests / 10 s, ~300 s server cache, 503 → failover. The tier snapshot and lane labels come from the MLBBDex tier list; equipment text from the Fandom wiki; matchups from MLBB Meta Analyser (primary) and MLBBHub (fallback). Full source list, endpoints and attribution wording: [`links.md`](links.md).

## 8. Adding a producer stage or a new file

1. Add the stage to the right script (or a new script that imports `rone_client` / `rone_assets`); write only additive keys unless the file is new.
2. Register a new file in `DatasetStore.files` (its own group), in the `release.yml` commit list, in `validate_assets.py`, and in the asset tables of [`data.md`](data.md). A new file must never be required for the first release that ships it.
3. Add fixtures and tests under `scripts/test_*.py`; keep `--input-json` replay working.
4. Document the endpoints consumed and the provider terms in [`links.md`](links.md).
