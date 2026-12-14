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
