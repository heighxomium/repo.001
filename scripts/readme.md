# `scripts/` — operational Python

Python 3 standard library only, one responsibility per module, every entry point runnable as
`python3 -m scripts.<group>.<module>`. Offline unit tests live in `scripts/tests` and are discovered
with `python3 -m unittest discover -s scripts/tests`; they never touch a network, a device or a
live project.

| Package | Modules | Responsibility |
|---|---|---|
| `datasets/` | `rone_client`, `rone_assets`, `build_hero_rankings`, `build_hero_enrichment`, `build_academy_assets`, `build_image_assets`, `fetch_api_testdata`, `sync_attribution` | Rone API client, shared asset helpers, and the staged producers that write the bundled JSON/WebP datasets |
| `delivery/` | `private_dataset_contract`, `private_dataset_staging`, `private_dataset_publish`, `deploy_private_dataset`, `sync_cdn_assets` | The private-dataset contract *and its manifest builder*, staging, publishing (library + CLI), Edge Function bundle/drift-check/deploy, and the public JSON mirror |
| `validation/` | `validate_assets` | Cross-reference, manifest-sync and attribution checks over `app/src/main/assets` |
| `security/` | `hardening_lanes` | APK signer, debuggable and registry lanes |
| `ci/` | `ci_summary`, `native_tools`, `review` | Job summary, checksum-pinned native tools, local pre-PR review |
| `probes/` | `storage_probes`, `delivery_probes` | Explicit live probes, each a subcommand: Storage `publisher`/`staging`/`access`, delivery `endpoint`/`live`. Never part of unit-test discovery |
| `legacy/` | `mirror_release_assets` | Historical public APK mirror; not used by any active workflow |

## Entry points that CI actually calls

```
python3 -m scripts.validation.validate_assets
python3 -m scripts.datasets.build_hero_rankings        --fetch
python3 -m scripts.datasets.build_hero_enrichment      --stage <stage> --fetch
python3 -m scripts.datasets.build_academy_assets       --stage <stage> --fetch
python3 -m scripts.datasets.build_image_assets         --stage all --fetch
python3 -m scripts.ci.ci_summary
python3 -m scripts.delivery.deploy_private_dataset     --build          # bundle for the edge tests
python3 -m scripts.delivery.private_dataset_publish    --dry-run | --inspect | --confirm-publish
python3 -m scripts.probes.delivery_probes              endpoint | live
python3 -m scripts.probes.storage_probes               publisher | staging | access
```

## Module by module

Grouped by package. "CLI" means `python3 -m scripts.<path>`; a module without a CLI is a library
imported by the others and is never invoked directly. Every module states its own inputs and
safety rules in its docstring, and `--help` prints that docstring as the usage text.

### `datasets/` — the producers that write `app/src/main/assets`

| Module | Kind | What it does |
|---|---|---|
| `rone_client.py` | library | The only client for the Rone Arena Heroes API: documented HTTPS hosts only, a hard 50-requests-per-run budget, retries with backoff, byte caps, and plain-text log lines. Every producer and the test-data crawler goes through it, so transport rules live in exactly one place. |
| `rone_assets.py` | library | Shared asset helpers: deterministic JSON writing, asset paths, stage staging/merge. Deterministic output is what makes the producers diff cleanly, so the rules are shared rather than re-implemented per producer. |
| `build_hero_rankings.py` | CLI | Fetches the all-ranks and 7-day hero ranking tables and writes `heroes/rankings*.json`. `--api-base` only; the ranking method is a fixed reference implementation. |
| `build_hero_enrichment.py` | CLI | Enriches the bundled hero sidecars: `--stage detail\|matchups\|trends\|audit\|all --fetch`. Writes stats, skills, build, synergies, lore and Academy sidecars. `--dry-run` reports planned changes without writing. |
| `build_academy_assets.py` | CLI | Builds the Academy reference datasets: `--stage reference\|equipment\|buildpath\|heroes\|audit --fetch`. Produces measured build usage, equipment and build-path tables; `--roster` pins the hero set under study. |
| `build_image_assets.py` | CLI | Image producer: `--stage all\|<family> --fetch` fetches icon art into bundled WebP files and writes `icons/manifest.json` (build-only provenance — the app never downloads it). |
| `sync_attribution.py` | CLI | Rewrites the provider credit baked into generated assets to the exact sentence the terms require. `--assets-dir`, `--dry-run`. Idempotent: re-running changes nothing. |
| `fetch_api_testdata.py` | CLI | Crawls the documented API surface into `test/` for later study (`--out`, `--heroes`, `--only`, `--verbose`, `--quiet`). Study data is generated, never hand-edited. |

### `delivery/` — the private dataset and the public JSON mirror

| Module | Kind | What it does |
|---|---|---|
| `private_dataset_contract.py` | library | The single source of truth for schema 1 — constants mirrored by the TypeScript backend, the Edge Function tests and the Kotlin client, plus the canonical JSON encoding, the path/generation grammar, the expected set read from `DatasetStore.kt`, and the manifest builder (hashes a tree without following symlinks, under file/aggregate/manifest size caps). Raises `ContractError`; manifest inputs raise its subclass `ManifestError`. |
| `private_dataset_staging.py` | library | Writes a generation into `datasets/<generation>/`, uploading the manifest last and reading every byte back. It never registers, commits, activates or deletes anything, and it reports the exact object names a failure left behind so cleanup is possible. |
| `private_dataset_publish.py` | library + CLI | The publisher: `plan()` is offline and pure; `Publisher` is the HTTP client; `--dry-run` (no credentials needed) prints `PUBLISH_SUMMARY`, `--inspect` reads the active epoch, `--confirm-publish` stages, verifies, commits and activates with a compare-and-swap on the epoch. |
| `deploy_private_dataset.py` | CLI | Bundles the Edge Function's multi-file sources with esbuild into the one inline file the connector accepts, then compares it with what is deployed: `--build` writes the bundle (what CI runs before the Edge test suite), `--check` reports drift, `--print`/`--deploy` emit exactly what to deploy. Exit 0 identical, 1 drift, 2 could not check. |
| `sync_cdn_assets.py` | CLI | Mirrors validated JSON into a checkout of the public CDN repo: `--source`, `--target-repo`, `--prefix`, `--dry-run`, `--print-commit-message`, `--verbose`. Never deletes outside its own prefix. |

### `validation/` and `security/`

| Module | Kind | What it does |
|---|---|---|
| `validate_assets.py` | CLI | The asset gate: joins sidecars by id the way the app does, then checks counts, versions, cross-references, portrait files, guide-lane parity, `DatasetStore` manifest sync and the provider credit. `--assets-dir`, `--strings-xml`; exit 1 on failure, 9 known warnings. Caveat: the check body runs at import (only the exit is guarded), so `main()` re-runs it in a subprocess. |
| `hardening_lanes.py` | CLI | `list` prints the hardening registry (r8, andresguard, obfuscapk, rootbeer, rasp, play-integrity, native) with the lane's stage, status and where it lives; `verify-apk` checks R8 renaming and a non-debuggable flag on a built APK. `--json` for machine output. |

### `ci/`

| Module | Kind | What it does |
|---|---|---|
| `ci_summary.py` | CLI | Renders the `ci` job's diagnostics as a GitHub Actions job summary (`--repo-root`, `--output`). Reads only; makes no network calls. |
| `native_tools.py` | library | Installs checksum-pinned native scanners (ruff, gitleaks, actionlint, semgrep) from pinned archives, verifying sha256 before use. No shell installers, no system writes: everything stays in a local tool directory. |
| `review.py` | CLI | Local pre-PR review: diff whitespace, ruff, gitleaks, actionlint, semgrep, offline Python tests, the asset validator and the Edge Function node tests. `--list-checks`, `--check-tools`, `--only`/`--skip`, `--fail-fast`, `--timeout`, `--offline`, `--format text\|json`, `--output-dir`. Skills can be listed, fetched and rendered but fetched scripts are never executed. |

### `probes/` — live, configuration-gated, never part of unit-test discovery

| Module | Kind | What it does |
|---|---|---|
| `storage_probes.py` | CLI | `publisher` uploads one synthetic object with the service key, reads it back, confirms an unsigned read is denied and deletes exactly that object. `staging` runs two synthetic files through the real staging code (manifest last, nothing activated) and removes them with independent confirmation. `access` downloads `default/test.txt` as approved, unapproved and unsigned callers, with optional revocation/cache probes (both test accounts). |
| `delivery_probes.py` | CLI | `endpoint` checks the deployed function's refusal shape (status, `no-store`, no credentials echoed). `live` signs in and sweeps the deployed generation: access, manifest and every listed file, against the checked-in bytes, plus the refusals that must hold. |

### `legacy/`

| Module | Kind | What it does |
|---|---|---|
| `mirror_release_assets.py` | CLI | Historical public APK mirror: `--source`, `--target-repo`, `--version`, `--commit`, `--published-at`, `--prefix`, `--dry-run`, `--verbose`. No active workflow calls it; kept because the releases it published are still pinned by users. |

### `tests/` — 26 offline modules, no network, no device, no live project

| Area | Modules |
|---|---|
| Layout and release guards | `test_script_layout` (package entry points, `--help` for every module, repository-relative resources), `test_docs_layout` (temporary docs stay consolidated), `test_release_versioning`, `test_release_signing_hygiene`, `test_sentinel_compiles` |
| Producers | `test_rone_client`, `test_rone_assets`, `test_build_hero_rankings`, `test_build_hero_enrichment`, `test_build_academy_assets`, `test_build_image_assets`, `test_sync_attribution`, `test_fetch_api_testdata`, `test_fetch_discipline` |
| Delivery | `test_private_dataset_contract` (cross-language vectors plus the manifest builder), `test_private_dataset_staging`, `test_publish_private_dataset` (ordering, bounds, refusals, failure semantics), `test_sync_cdn_assets` |
| Probes | `test_storage_probes`, `test_delivery_probes` |
| Validation and hardening | `test_validate_assets`, `test_hardening_lanes` |
| CI | `test_ci_summary`, `test_native_tools`, `test_review` |
| Legacy | `test_mirror_release_assets` |

### `testdata/`

Shared, language-neutral fixtures: `private-dataset/contract.json` is loaded by the Python, Node
and JVM suites so all three agree with one vector file; `private-dataset/manifest.json` and
`fixtures/` back the publisher tests; `jni-stub/jni.h` lets the sentinel compile test run without a
full JNI toolchain.

## Package layout notes


- **`private_dataset_contract` also builds manifests.** The limits, path grammar and canonical
  encoding are one contract; a separate manifest module only re-declared and re-wrapped them.
- **`private_dataset_publish` is both the library and the CLI.** It keeps the pure planner
  (`plan`, offline and fully testable) separate from the HTTP client (`Publisher`); the command
  line is the thin part at the bottom of the same file.
- **`deploy_private_dataset` bundles, checks and deploys.** Bundling and drift checking must agree
  on which bytes are under test, so they live together: `--build` writes the bundle, `--check`
  compares it with the deployed body, `--print`/`--deploy` emit exactly what to deploy.
- **Probes are grouped by the surface they probe, not by script.** `storage_probes` holds the
  publisher upload/read/delete, the staging round-trip and the account access test; `delivery_probes`
  holds the refusal-shape endpoint probe and the authenticated delivery sweep. Each keeps its own
  exit codes and its own environment gating.

## Conventions

- Secrets come from the environment only, never from an argument or a URL, and are never printed.
- A probe that cannot run exits `2`; a check that ran and failed exits `1`. "Incomplete" is never
  reported as success.
- Anything that writes (a dataset stage, a publish, a CDN mirror, an APK mirror) is idempotent or
  refuses to proceed; nothing deletes unless the caller passed exactly what it created.
