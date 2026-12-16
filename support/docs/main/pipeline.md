# Data pipeline: from upstream APIs to the device

```
Rone Arena API ──▶ support/scripts/build_*.py ──▶ validate_assets.py ──▶ commit to main ──▶ embedded in the APK
 (laptop or CI)     atomic sidecar write       (offline checks)      (6 files)            │
                                                                                         │  bundled: no download
                                                                                         ▼
                              supabase.yml: publish (manual)  ──▶ private generation ──▶ Supabase Edge function
                                     support/scripts/delivery/private_dataset_publish.py         (/access /manifest /file)
                                                                                                 │  session token,
                                                                                                 │  approval required
                     Settings ▸ Game datasets ▸ update ──▶ DatasetUpdater ──▶ PrivateDatasetInstaller ────────────┘
                                                                          │
                                            DatasetStore: verify every digest → validate the whole set → activate one generation
```

The split is deliberate: **the network side of the pipeline lives in Python, on a laptop or in GitHub
Actions, never in the app.** The app makes three kinds of request, all to the project's own Supabase
project: sign-in and refresh through Supabase Auth, the approval check against `/access` (at launch
and every 30 seconds -- not a user action), and the dataset download through the Edge function on an
explicit tap. There is no public dataset URL in the client, and an unauthenticated one is a build
failure (`support/scripts/tests/test_sync_cdn_assets.py`). None of that makes the app offline: while
locked, offline or denied it renders no dataset content at all -- the gate hands the composition an
empty snapshot, so Home shows the sign-in screen and every protected destination the lock screen
([`overview.md` §5.4](overview.md#54-access-decides-whether-the-data-is-shown)).

## 1. Producers (`support/scripts/`)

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
| `sync_cdn_assets.py` | — | local assets directory | **retired publisher-side utility, run by no workflow** (§4): copies `*.json` into a checkout of `heighxomium/repo.cdn` under `repo.001/datasets/`; never binaries, never outside the prefix |
| `validate_assets.py` | — | bundled assets | offline checks (§3); exit status is the gate |
| `hardening_lanes.py` | `run()` (verify), `list_lanes()` | release APK, R8 mapping | hardening gate — see [`hardening.md`](hardening.md) |

Every producer writes through the same two shared modules, so the rules cannot drift between scripts:

- **`rone_client.py`** — the only HTTP code: documented HTTPS hosts only (primary `arena.fastapicloud.dev/api`, mirror `arena.rone.dev/api`), a `User-Agent` naming the tool (`MLBBPlus-DataBuilder/1.0 (dataset snapshot; contact via repository)` — Rone asks for a contact address in it, see [`links.md` §4](links.md#4-attribution-obligations)), bounded response bodies, bounded retries that honour `Retry-After` (429 and 503 are retried), 503 failover to the alternate base **read from the body's `alternative_endpoint`** when it names a documented host, redirects restricted to the documented hosts, and a throttle inside the published 50 requests / 10 s per-IP limit. Transport and sleep are injectable, so the unit tests run offline.
- **`rone_assets.py`** — the sidecar contract: an envelope (`version`, `updated`, container array), records joined to the catalogue by numeric id, deterministic serialisation (sorted keys, fixed float formatting), and atomic replacement (write to a temp file in the same directory, then rename). A failed stage leaves the previous file untouched. Field validators raise the same error type as the client; a writer refuses to edit a document it does not understand.

A producer is a step, not a command: it takes no flags and runs every stage it owns, in order, in one pass. The stages exist as functions on the module (`STAGES`, and one `stage_*` per entry), so a single stage can be re-run by importing it — that is a debugging move, not an interface. Inputs that used to be flags are now either the module's defaults or environment variables (`MLBB_ASSETS_DIR`, `PUBLISH_MODE`, `PROBE`, …), and the workflow decides *when* a producer runs.

## 2. Running a refresh

**Laptop** (repo root, Python 3.12, no extra packages):

```bash
python3 -m support.scripts.datasets.build_hero_rankings     # rankings block
python3 -m support.scripts.datasets.build_hero_enrichment   # detail, matchups, trends, audit
python3 -m support.scripts.datasets.build_academy_assets    # reference, equipment, build paths, tables
python3 -m support.scripts.datasets.build_image_assets      # icons (+ icons/manifest.json)
python3 -m support.scripts.validation.validate_assets       # must pass before committing
python3 -m unittest discover -s support/scripts/tests -t . -p "test_*.py"   # tooling tests
```

Each line is one step and does its whole job; there is nothing to pass. These are the same four
commands the `assets` stage of `release.yml` runs, in the same order.

Commit the seven generated text files (`heroes/ranking.json`, `heroes/skills.json`, `heroes/synergies.json`, `heroes/academy.json`, `academy/reference.json`, `academy/equipment.json`, `items/buildpath.json`) to `main`. The push runs the tooling tests and the validator; it publishes nothing (§4).

**GitHub Actions** — `Worker (Main)` (`release.yml`) runs one pipeline in three stages; publishing is the `build` job's final steps, not a fourth stage. Pull requests run `assets` always and `ci` alongside it unless a change detector proves the PR touches nothing the Kotlin stage can read; both are required checks when they run. Relevant pushes to main run `assets` and then, only if the push changed Kotlin files, a release build that attempts the publish steps. On a dispatch each stage is independent — each reads only its own input — while the publish steps additionally require the `build` job's own build and hardening steps to have succeeded.

| Stage | What it owns | Runs on |
|---|---|---|
| `assets` | the datasets: tooling tests, the validator, the producer stages, and the commit to `main` — nothing is mirrored | every push and PR (tests + validator when asset paths changed); the build/commit on a dispatch with `update_datasets` |
| `ci` | the app *before* it is built: Kotlin unit tests and the lint pass | PRs (in parallel with `assets`; both required), or a dispatch with `run_ci` |
| `build` | the app built, hardening included: debug APK on a non-publish run; release APK + AAB and the hardening gate instead on a publish run (no debug assembly then). Its final steps are the publish: the APK/AAB + notes to the release page, and a dataset generation to the private data server | relevant main-branch pushes after green `assets`, or a dispatch with `run_build` (the publish steps additionally need `publish_release` `yes`) |

**Dispatch is per stage.** `needs:` orders the run; each stage's condition reads only its own input on the dispatch path and no stage pulls another in, so a red or skipped upstream stage never blocks a dispatch — ticking `ci` is the only thing that runs the tests, and ticking `build` the only thing that builds. **Publishing is gated step-wise inside `build` (2026-12-15, owner decision):** the publish steps run only `if: success() && inputs.publish_release == 'yes'`, so they follow a green build and hardening pass in the same job — which is why the build box starts checked. That gate is a precondition for trying, never the evidence: the same job builds the artifacts and runs the hardening gate on the exact bytes its publish steps upload, in one pass with no second build. `support/scripts/tests/test_release_dispatch.py` pins that the publish steps live in `build` and that no job reads a predecessor's result on the dispatch path.

On a pull request, `assets` runs always and `ci` beside it unless the change detector clears the PR (docs-only changes skip the Kotlin stage); both are required checks when they run, so a broken dataset or a red test blocks the merge, and no APK is built either way. On a push to `main` (including a PR merge or direct push), the release build runs after successful asset checks only if the push changes Kotlin sources (`app/src/main/java`, `app/src/test`, `app/src/androidTest`) or Kotlin build scripts (`*.kt`/`*.kts`) — resources, manifests, native code, datasets, docs and workflow-only pushes do not trigger it. The detector compares the entire push range, including renames and deletions; missing or invalid history errs on the side of building. This moves packaging failure detection until after merge; a direct push does not run PR CI.

The dispatch form is one control per stage, and only `release` is a dropdown:

| Control | Kind | Default | Runs |
|---|---|---|---|
| `update_datasets` | checkbox | unchecked | `assets` |
| `run_ci` | checkbox | unchecked | `ci` |
| `run_build` | checkbox | **checked** | `build` |
| `publish_release` | `yes`/`no` dropdown | `yes` | the publish steps at the end of `build` only — it never starts `build` |

So a dispatch with the form untouched runs the assets baseline (tooling tests + validator), builds the app, and publishes a release; a Kotlin change pushed to main publishes the same way without a dispatch. Without the upload keystore, either path downgrades to a debug build with a warning instead of failing — a publish that cannot be signed is skipped, never approximated. Unticking `run_build` while leaving `publish_release` on `yes` skips the whole `build` job — and with it publishing — never publishing something nothing built. Because `publish_release` is a `choice`, its value is the string `"no"`/`"yes"` (a bare read would be truthy for "no"), so every read of it compares — `inputs.publish_release == 'yes'` — while the three checkboxes stay booleans and are read as such. The pre-flight validator is skipped on a push/PR that touches none of its inputs (the bundled assets, `strings.xml`, `DatasetStore.kt`'s manifest, `support/`): its verdict would be the base commit's, and any doubt about the diff resolves to running it.

No job uploads a build artifact. `ci` and `build` each end with a job summary (`support/scripts/ci/ci_summary.py`) — test totals and failed names, lint findings by severity, the debug APK's size when one was built (a publish run skips the debug assembly) — which costs no storage and is readable on the run page. The `build` job's `debug-and-reports` upload and its opt-in dispatch input were removed on 2026-12-15 because the repository's artifact storage quota is exhausted and every upload failed with `Failed to CreateArtifact` on a green run. The debug APK itself stays on the ephemeral runner; what ships is built and uploaded by the `build` job's final steps.

Publishing is never approximated: the `build` job publishes only with the upload keystore (`RELEASE_KEYSTORE_BASE64` + `STORE_PASSWORD`/`KEY_PASSWORD`/`KEY_ALIAS`) configured, because the committed keystore is the public test key and a test-signed APK must never ship. Without it, publishing downgrades to a debug build with a warning, and each upload step (`gh release create`, the private-server dataset publish) is `continue-on-error`: a failed upload — unset secrets, network, server error — warns and skips without failing the run ([`hardening.md` §6](hardening.md#6-release-checklist)). With the real certificate pinned (`EXPECTED_CERT_SHA256` set), `hardening_lanes` requires the signer pin on top of the lane checks. Local version overrides are documented in [setup.md](setup.md#release-version-inputs).

## 3. Validator (`validate_assets.py`)

Offline, deterministic, run on laptop, in the `assets`, `ci` and `build` stages. It fails on:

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
- provider-credit drift ([`links.md`](links.md) §4): an asset field that names Rone but is not the sentence in `support/scripts/datasets/rone_assets.py`, a superseded wording surviving **anywhere** in the assets (a list element counts), a producer that restates the sentence instead of importing it, a consolidated `strings.xml` credit block that drifts / stops naming MLBBDex, the wiki or CC BY-SA / loses the `api_source_link` label, or **any other** string resource that names the provider. `support/scripts/datasets/sync_attribution.py` fixes the asset side; it is idempotent and rewrites nothing else in a file. `MLBB_STRINGS_XML` points the credit rules at a copy (the test harness uses it); `MLBB_ASSETS_DIR` does the same for the asset tree.

Warnings (do not fail) — on the current bundled generation there are seven curated `items/portraits/*.webp` files the icon manifest does not claim, and three referenced equipment icons the fetch has not delivered (`2010`, `2210`, `3011`; the captured API marks them removed and gives no icon URL, so the UI renders the tinted-tile fallback). The relation-spelling and shared-guide-fact rules report nothing: the bundled generation is clean on both. The list is what `validate_assets.py` prints on a clean checkout — read it there rather than trusting a count here. The former "22 Academy build item ids" warning is gone: the bundled equipment table is now the full 184-entry feed, so build item ids either join the catalogue by the table's published name or (for an id no table publishes) render as an honest unknown-item chip — never by catalogue id.

The 50 hero recommendations that contained names absent from the reference table were replaced
on 2026-12-15 with their first recorded primary-lane Academy build's **complete** emblem and
three talents, joined by `giftId` to the API-derived reference. This is a snapshot-derived
fallback, not a claim that `Inspiration` is an alias of `Inspire` or that every first build is
optimal. The source snapshots date to the existing December capture (Academy reference reports
2.1.18), not a live API call. `reconcile_talent_recommendations.py` makes this repeatable and
fails rather than guessing missing or ambiguous ids.

## 4. Public mirror — retired on 2026-12-14

There is no public dataset mirror any more. **No workflow checks out `heighxomium/repo.cdn`, invokes `sync_cdn_assets.py`, or holds `CDN_SYNC_TOKEN`**, and the release workflow's `assets` stage ends at the commit to `main`. The app stopped reading the mirror when in-app updates moved to the authenticated private path in §5; the owner then retired the publisher side too, so the authenticated private server is the only dataset publication path and a publication is live for every approved device as soon as it activates.

What remains is the script as a library: `python3 -m support.scripts.delivery.sync_cdn_assets` still copies the bundled `*.json` into a `cdn/` checkout under the `repo.001/datasets` prefix, prunes empty directories and deletions strictly inside that prefix, and prints a commit message — its own defaults, no flags. Its unit tests stay because they pin the path-containment rules, and `support/scripts/tests/test_sync_cdn_assets.py` plus `support/scripts/tests/test_mirror_release_assets.py` now assert the **absence** of any workflow invocation, so the mirror cannot reappear by a quiet workflow edit. Images were never mirrored: a generation is JSON only, so portraits and emblems always come from the APK.

### 4.1 Android release distribution

The legacy `build-release` job is gone: its version allocator, its external publisher and its artifact uploads do not come back. What replaced it is the `release` stage, which publishes only builds that passed `ci`, `build` and the hardening gate, signs them with the upload key from the repository secrets (never the committed test key), and takes the version from the run itself (`v.<YYYY.MMDD>.<run number>.<run id>`, `versionCode = YYMMDD * 1000 + min(run, 999)`) rather than from an allocator. The formula lives once, in `.github/actions/release-version`, which `build` and `release` both call so neither reads the other's outputs. `support/scripts/tests/test_release_signing_hygiene.py` pins those rules: one publishing job, one `gh release create`, the keystore-gated publish decision before the build, the verifier before the upload, and no legacy allocator or third-party release action anywhere; `support/scripts/tests/test_release_dispatch.py` pins the per-stage dispatch contract (three checkboxes and the one dropdown with their pinned defaults, `release` as the only job reading a predecessor's result on the dispatch path, the shared version action). Neither historical public mirror (the APK one in `support/scripts/legacy/` and the JSON one in §4) is invoked by any workflow.

See the [publisher and embedded-pin audit](../temp/history.md#archive-release-publisher-pin-audit) for scope, verification limits and pending external-runner gates. No remote historical assets or Git history were deleted.

## 5. In-app update (`DatasetUpdater` → `PrivateDatasetInstaller` → `DatasetStore`)

Triggered only by the user: Settings ▸ Game datasets ▸ update — and refused unless the access state is
approved *at that moment*. Sequence (`ui/model/access/PrivateDatasetInstaller.kt`):

1. `GET /access` with the account's own session token. `401` is unavailable, `403` is a denial
   (revocation additionally deletes the app-owned generations once the answer is confirmed).
2. `GET /manifest` — pinned to one generation id; it must name **exactly** the app's expected set
   (no missing, extra or duplicate path), a `g-…` id, a size and a SHA-256 per file, and stay inside
   the contract's per-file and aggregate limits.
3. `GET /file/<generation>/<path>` for every entry, carrying that same generation — **five files at
   a time**, so a 75-file generation is 15 windows instead of 75 round trips (the window is
   `DEFAULT_PARALLEL_FILES`, and the constructor takes it as a parameter so a test can pin it
   small). Each response streams straight into a staging file under a byte budget and is hashed
   while it is written, so a short, long, wrong or cancelled transfer is discarded without holding
   the file in memory. A window is awaited before the next one starts and the approval is
   re-checked first, so a lapse stops the update at a window boundary with at most four extra files
   in flight; a refusal inside a window is ranked (revocation, then unapproved, then expired
   session, then a missing file, then a bad transfer) so the reported outcome does not depend on
   which request happened to finish first.
4. The staged directory is validated (`validateDataset`, `validateCrossReferences`, `uniqueIds`,
   `requireIdReferences`) and *renamed* into `filesDir/mlbb-datasets/`; the `active-generation`
   marker is switched last, so a failure anywhere keeps the previous set. The previous generation
   stays on disk for rollback and stale `staging-*` directories are removed.
   **Rollback policy:** a user-triggered update installs the validated server-selected generation
   even when its dates are older than the currently installed download. There is no installed-date
   monotonicity gate. At read time, however, a whole group falls back to the APK assets if any
   downloaded file in that group is older than its bundled twin, missing or undated. Consequently a
   server rollback can downgrade a downloaded group, but cannot force an older group than the APK;
   the visible result can contain different groups from different sources. An already installed
   generation is not replaced until the user starts an update.
5. Every step appends a `DatasetLogLine` to the **Download log**: one line per file (position,
   path, declared size, duration), one `start` line for the generation and one `done`/`stop` line for
   the outcome — all stamped `mm:ss.t` from the start of the run (`DownloadTrace` decides the shape,
   and it is the only place that does). The lines are coloured by level in the card and are also
   appended to a bounded ring file (`DownloadLogStore`, 300 lines / 64 KB) that outlives the screen,
   so a failure can still be reported after a retry, a rotation or a restart. **Copy log** puts the
   visible lines on the clipboard as plain text: no permission, no share sheet, nothing left behind.
   What a line may contain is bounded by construction — `InstallProgress` carries a path, a size, a
   duration and a reason, and has no field for a token, a header or a URL.

Nothing is downloaded in the background; `WidgetBootReceiver` and the overlay never touch the
network. Publishing is the `publish` job of the manual [`supabase.yml`](../../../.github/workflows/supabase.yml)
workflow (`task=publish`, after `task=publish-inspect` printed the epoch it must pass back); its
post-activation sweep fails rather than skipping when the approved or unapproved test account is
missing, and `task=publish-rollback` re-activates the retained predecessor (finding P2.09).

## 6. Ranking block

`build_hero_rankings.py` validates the complete source slice against the bundled roster, then applies **MLBBDex's tier rule** (`achedon12/mlbb`, `src/lib/tier-list.ts` — `WEIGHT_BAN 0.25`, `THRESHOLD_RELIABILITY 0.3`, `GAP_FRAGILE 2`, tiers S+ 56 / S 53 / A 50.5 / B 48 / C; the same rule behind the MLBBDex tier list, whose measurements also come from Rone) deterministically; the constants were re-checked against that file on 2026-12-05. Rates are converted to percentage points first (0.506 → 50.6): `raw = win + 0.25 × ban`; `tier` from fixed thresholds on the raw score (`S+` ≥ 56, `S` ≥ 53, `A` ≥ 50.5, `B` ≥ 48, else `C`); `adjustedWin = 50 + (win − 50) × pick / (pick + 0.3)`; `adjusted = adjustedWin + 0.25 × ban`; `lowSample` when `pick < 0.3 %` or `|win − adjustedWin| ≥ 2`. `compositeRank` sorts by tier order, then non-low-sample first, then adjusted score, raw score, hero id; `winRateRank` by win rate. The block records `formulaId` (`achedon12-mlbb-tier-list-v1`), `calculatorVersion`, `tiers` thresholds, `reliability` thresholds, `provider`, `sourceEndpoint`, `scope`, `rateUnits`, `attribution`, `generatedAt` so the app can print its provenance, and the producer refuses to merge into a block produced by a different formula or calculator version.

## 7. Provider terms

Rone's hosted service has terms of its own (`HOSTED_API_TERMS.md` in `ridwaanhall/rone-arena-api`, separate from the code's BSD-3-Clause licence; re-read 2026-12-05 at revision `9fa5a03`, API 1.9.7):

- **Credit:** *"Data from [Rone Arena API](https://arena.rone.dev). Game data © Moonton."* (short form "Data: Rone Arena API" with a link is accepted). The producers import the sentence from `support/scripts/datasets/rone_assets.py` and `support/scripts/datasets/sync_attribution.py` rewrites it into older generations, so every generated `attribution` field carries it. In the app it is rendered once — the DATA SOURCES & CREDIT block in Settings → Data status & troubleshooting — and every screen that shows provider data links there with a small "API source" label; that consolidation is an owner decision of 2026-12-11 and a deliberate departure from the terms' "wherever its data is shown" wording, recorded in [`links.md` §4](links.md#4-attribution-obligations).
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
3. Add fixtures and tests under `support/scripts/tests/test_*.py`; keep `--input-json` replay working.
4. Document the endpoints consumed and the provider terms in [`links.md`](links.md); re-read Rone's `HOSTED_API_TERMS.md` and the OpenAPI `deprecated` flags when the API version changes.
