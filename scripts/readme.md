# `scripts/` — producers, validator, tooling

Stdlib-only Python 3.10+. Run everything from the repo root as `python3 scripts/<name>.py`;
nothing here is imported by the Android app.

| File | Job |
|---|---|
| `rone_client.py` | Thin HTTPS transport: documented hosts only, throttle, retries, redirect allowlist |
| `rone_assets.py` | Shared helpers: `atomic_write_json`, rate rounding, `RoneError` |
| `fetch_api_testdata.py` | Captures live Rone responses into `test/api/` (the path is the route) |
| `build_hero_enrichment.py` | `heroes/*.json` sidecars: skills, combos, matchups, trends |
| `build_hero_rankings.py` | `heroes/ranking.json` from the all-ranks / 7-day slice |
| `build_academy_assets.py` | Academy reference, equipment, builds, item build-path graph |
| `build_image_assets.py` | Icon/portrait WebP datasets and `icons/manifest.json` |
| `validate_assets.py` | The gate: fails on any contract violation in `app/src/main/assets` |
| `sync_cdn_assets.py` | Mirrors the JSON datasets into the public CDN repo |
| `hardening_lanes.py` | Release-hardening lane registry and APK verification |
| `tests/` | The suite: 323 offline tests in 13 modules, one per producer/module above |
| `testdata/` | Small fixtures (JNI stub header) used by the sentinel compile test |

**Do not put here:** app assets (they live in `app/src/main/assets`), captured API
responses (`test/api/`), or scratch notebooks.

**Tests:** `python3 -m unittest discover -s scripts/tests -p 'test_*.py'`
**Lint:** `ruff check scripts` (config in the repo-root `ruff.toml`)
**Formatting:** deliberately not enforced. CI runs `ruff check` only, so `ruff format` is not a
house style here — do not reformat a file as a side effect of another change; formatting changes
belong in their own commit if they happen at all.
**Release gate:** `python3 scripts/validate_assets.py` must exit 0.
