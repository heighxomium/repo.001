# `scripts/` — the pipeline's steps

Python 3 standard library only. **There is no CLI here.** Each script is one step of the pipeline:
a module with a `run()` that does the whole job and a guard so a workflow can run it as

```bash
python3 -m scripts.datasets.build_hero_rankings
python3 -m scripts.delivery.private_dataset_publish
python3 -m unittest discover -s scripts/tests -p "test_*.py"
```

No subcommands, no flags. A step does its real job with its documented defaults; the *workflow*
decides when a step runs, and a step's mode is set through the environment variables listed below.
That is deliberate: with nothing to pass, there is no flag to drift from the workflow that calls it,
which is how `--stage` and `--only` used to rot.

`scripts/tests/test_script_layout.py` enforces the rule: every operational module is either a
declared **step** (guard at the end of the file, a `run()`, no `argparse`) or a declared
**library** (helpers, imported by the steps); no workflow may write `python3 -m scripts <word>`.

Conventions: exit **0** success, **1** a check failed, **2** the step could not run (missing
credential, tool or input — including a library's own precondition, which raises `ValueError` and is
reported as one line, no traceback). Nothing prints a secret. Nothing prompts.

## The steps

| Step | What running it does | Called by |
|---|---|---|
| `scripts.validation.validate_assets` | The asset gate: joins sidecars by id the way the app does, then checks counts, versions, cross-references, portrait files, guide-lane parity, `DatasetStore` manifest sync and the provider credit. `MLBB_ASSETS_DIR` / `MLBB_STRINGS_XML` point it at another tree. | `assets`, twice: before and after the producers |
| `scripts.datasets.build_hero_rankings` | All-ranks and 7-day ranking tables → `heroes/ranking.json`, fixed reference method, deterministic output. | `assets` |
| `scripts.datasets.build_hero_enrichment` | Every per-hero sidecar — stats, skills, build, synergies, trends, audit — in one pass. | `assets` |
| `scripts.datasets.build_academy_assets` | Academy reference datasets: measured build usage, equipment, build paths, hero tables, then the audit. | `assets` |
| `scripts.datasets.build_image_assets` | Icon art → bundled WebP plus `icons/manifest.json`, self-checked against the bytes. | `assets` |
| `scripts.delivery.sync_cdn_assets` | Mirrors the validated JSON into a checkout of the public CDN repo (its own defaults are the source tree, the `cdn/` checkout and the `repo.001/datasets` prefix) and prints the commit message on stdout. | `assets` |
| `scripts.ci.ci_summary` | Renders the `ci` job's diagnostics as a job summary. Reads only; always exits 0. | `ci` |
| `scripts.security.hardening_lanes` | Verifies the release APK's hardening lanes; `EXPECTED_CERT_SHA256` pins the signing certificate when set. | `build`, `release` |
| `scripts.delivery.deploy_private_dataset` | Bundles the Edge Function and compares it with what is deployed. | **manual** |
| `scripts.delivery.private_dataset_publish` | Publishes one dataset generation; `PUBLISH_MODE=inspect\|dry-run`, `EXPECTED_EPOCH`, `PUBLISH_ACTOR`. | `release` |
| `scripts.datasets.fetch_api_testdata` | Crawls the documented API surface into `test/` for study. Generated data — never hand-edited. | **manual** |
| `scripts.datasets.sync_attribution` | Rewrites the provider credit in generated assets to the exact sentence the terms require; idempotent, prints what it changed. | **manual** |
| `scripts.probes.storage_probes` | Storage probes: `PROBE=publisher\|staging\|access`; empty runs all three in registry order. | **manual, live** |
| `scripts.probes.delivery_probes` | Delivery probes: `PROBE=endpoint\|live`; empty runs both. | **manual, live** |
| `scripts.ci.review` | The local pre-PR review harness. `REVIEW_BASE` selects the baseline (default `origin/main`). | **manual** |

A manual step is still a step: it has the same guard and the same "no flags" rule, it just has no
workflow call site. Running one with no arguments is the whole instruction.

## Package layout

| Package | Modules | Responsibility |
|---|---|---|
| `datasets/` | `rone_client`, `rone_assets`, `build_hero_rankings`, `build_hero_enrichment`, `build_academy_assets`, `build_image_assets`, `fetch_api_testdata`, `sync_attribution` | Rone API client, shared asset helpers, and the producers that write the bundled JSON/WebP datasets |
| `delivery/` | `private_dataset_contract`, `private_dataset_staging`, `private_dataset_publish`, `deploy_private_dataset`, `sync_cdn_assets` | The private-dataset contract *and its manifest builder*, staging, publishing, Edge Function bundle/drift-check/deploy, and the public JSON mirror |
| `validation/` | `validate_assets` | Cross-reference, manifest-sync and attribution checks over `app/src/main/assets` |
| `security/` | `hardening_lanes` | Hardening registry and signed-APK verification |
| `ci/` | `ci_summary`, `review` | Job summary, and the local pre-PR review harness *including the pinned native-tool installer it needs* |
| `probes/` | `storage_probes`, `delivery_probes` | Explicit live probes, selected with `PROBE=<name>`. Never part of unit-test discovery |
| `legacy/` | `mirror_release_assets` | Historical public APK mirror; a library, no active workflow calls it |

## Module by module

"Library" means: import it, call a function, get an exit code back. Each module states its inputs,
its exit codes and its safety rules in its docstring.

### `datasets/` — the producers that write `app/src/main/assets`

| Module | What it does |
|---|---|
| `rone_client.py` | The only client for the Rone Arena Heroes API: documented HTTPS hosts only, a hard 50-requests-per-run budget, retries honouring `Retry-After`, `alternative_endpoint` failover, redirect restrictions, byte caps, plain-text log lines. Every producer and the study crawler goes through it. |
| `rone_assets.py` | The asset contract shared by the producers: envelopes, sidecar loading, deterministic JSON (sorted keys, fixed float formatting), atomic replace, id overlays, attribution constants. |
| `build_hero_rankings.py` | All-ranks and 7-day ranking tables → `heroes/ranking.json`; fixed reference method, deterministic output. |
| `build_hero_enrichment.py` | Hero sidecars: stats, skills, build, synergies, lore, Academy. `dry_run=True` reports without writing. |
| `build_academy_assets.py` | Academy reference datasets: measured build usage, equipment, build paths, hero tables, plus an audit. |
| `build_image_assets.py` | Icon art → bundled WebP plus `icons/manifest.json` (build-only provenance; the app never downloads it). Self-checks the manifest against the bytes before returning. |
| `fetch_api_testdata.py` | Crawls the documented API surface into `test/` for study. Generated data — never hand-edited. |
| `sync_attribution.py` | Rewrites the provider credit in generated assets to the exact sentence the terms require; idempotent. |

### `delivery/` — the private dataset and the public JSON mirror

| Module | What it does |
|---|---|
| `private_dataset_contract.py` | Source of truth for schema 1: constants mirrored by the TypeScript backend and the Kotlin client, canonical JSON encoding, path/generation grammar, the expected set read from `DatasetStore.kt`, and the manifest builder (no symlink follow, file/aggregate/manifest caps). Raises `ContractError`; manifest inputs raise its subclass `ManifestError`. |
| `private_dataset_staging.py` | Writes a generation into `datasets/<generation>/`, manifest last, every byte read back. Never registers, commits, activates or deletes; reports exactly which objects a failure left behind. |
| `private_dataset_publish.py` | The publisher. `plan()` is offline and pure; `Publisher` is the HTTP client; `run()` is the step (a dry run is `confirm=False`, `inspect` reads the active epoch, otherwise one confirmed publish with an epoch compare-and-swap). A dry run needs no credentials. |
| `deploy_private_dataset.py` | Bundles the Edge Function with esbuild into the one inline file the connector accepts, then compares it with what is deployed. Exit 0 identical, 1 drift, 2 could not check. |
| `sync_cdn_assets.py` | Mirrors validated JSON into a checkout of the public CDN repo. Never deletes outside its own prefix. |

### `validation/` and `security/`

| Module | What it does |
|---|---|
| `validate_assets.py` | The asset gate (see the step table). The checks run as a module body, so `validate()` re-runs them in a fresh interpreter for each tree it is pointed at. |
| `hardening_lanes.py` | `list_lanes()` prints the registry (r8, andresguard, obfuscapk, rootbeer, rasp, play-integrity, native) with stage, status and location; `verify()` inspects a built APK for R8 renaming and a non-debuggable flag. |

### `ci/`

| Module | What it does |
|---|---|
| `ci_summary.py` | Renders the `ci` job's diagnostics as a GitHub Actions job summary. Reads only; always exits 0. |
| `review.py` | The local pre-PR harness: diff whitespace, ruff, gitleaks, actionlint, semgrep, the offline Python tests, the asset validator and the Edge Function node tests — plus `install()`, which fetches checksum-pinned scanner binaries without a shell installer or a system write. Skills can be listed, fetched and rendered; fetched scripts are never executed. |

### `probes/` — live, configuration-gated, never part of unit-test discovery

| Module | What it does |
|---|---|
| `storage_probes.py` | `publisher_probe()` uploads one synthetic object with the service key, reads it back, confirms an unsigned read is denied and deletes exactly that object. `staging_probe()` runs two synthetic files through the real staging code and removes them with independent confirmation. `access_probe()` downloads `default/test.txt` as approved, unapproved and unsigned callers, with optional revocation and cache diagnostics. |
| `delivery_probes.py` | `endpoint_probe()` checks the deployed function's refusal shape (status, `no-store`, nothing echoed). `live_probe()` signs in and sweeps the active generation — access, manifest, every listed file against the checked-in bytes — plus the refusals that must hold. |

### `legacy/`

| Module | What it does |
|---|---|
| `mirror_release_assets.py` | Historical public APK mirror. No active workflow calls it; kept because the releases it published are still pinned by users. |

### `tests/` — 25 offline modules, no network, no device, no live project

| Area | Modules |
|---|---|
| Layout and release guards | `test_script_layout` (steps vs libraries, guards, workflow module paths, no subcommand form), `test_docs_layout`, `test_release_versioning`, `test_release_signing_hygiene`, `test_sentinel_compiles` |
| Producers | `test_rone_client`, `test_rone_assets`, `test_build_hero_rankings`, `test_build_hero_enrichment`, `test_build_academy_assets`, `test_build_image_assets`, `test_sync_attribution`, `test_fetch_api_testdata`, `test_fetch_discipline` |
| Delivery | `test_private_dataset_contract` (cross-language vectors plus the manifest builder), `test_private_dataset_staging`, `test_publish_private_dataset`, `test_sync_cdn_assets` |
| Probes | `test_storage_probes`, `test_delivery_probes` |
| Validation and hardening | `test_validate_assets`, `test_hardening_lanes` |
| CI | `test_ci_summary`, `test_review` (harness orchestration plus the pinned-tool installer) |
| Legacy | `test_mirror_release_assets` |

Tests call a step's `run()` directly, and the layout test proves every step the workflow names exists
with its guard — so a step renamed or re-armed in one place fails a test instead of failing a release.

### `testdata/`

Shared, language-neutral fixtures: `private-dataset/contract.json` is loaded by the Python, Node and
JVM suites so all three agree with one vector file; `private-dataset/manifest.json` and `fixtures/`
back the publisher tests; `jni-stub/jni.h` lets the sentinel compile test run without a full JNI
toolchain.

## Package layout notes

- **`private_dataset_contract` also builds manifests.** The limits, path grammar and canonical
  encoding are one contract; a separate manifest module only re-declared and re-wrapped them.
- **`deploy_private_dataset` bundles, checks and deploys.** Bundling and drift checking must agree on
  which bytes are under test, so they cannot disagree.
- **`review` installs its own scanners.** The pinned-tool installer has one consumer; splitting it out
  meant two modules to read for one rule ("a tool is used only if its pinned checksum matches").
- **Probes are grouped by the surface they probe, not by script.** Each keeps its own exit codes and
  its own environment gating.
