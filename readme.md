# MLBB Plus

MLBB Plus is an offline-first Android companion for Mobile Legends: Bang Bang. It combines hero/item/patch reference screens with a role-aware floating guide overlay for Roam, Jungle, Mid, Gold, and EXP. This is an independent fan project and is not affiliated with Moonton.

Data credits: [`docs/main/overview.md`](docs/main/overview.md#53-data-in-this-build) §5.3.

Build & setup instructions (JDK/SDK/Gradle versions, signing): [`docs/main/setup.md`](docs/main/setup.md) · Current-state documentation: [`docs/main/`](docs/main/readme.md) · Documentation shelf: [`docs/readme.md`](docs/readme.md) · History and backlog: [`docs/temp/`](docs/temp/readme.md)

## Repo map

| Folder | What lives there | What does not |
|---|---|---|
| `app/` | The Android app: Kotlin sources, resources, JNI stub, bundled JSON/WebP assets under `src/main/assets/` | generated build output, test fixtures |
| `scripts/` | Stdlib-only Python producers, the asset validator, CDN sync, hardening tooling — see [`scripts/readme.md`](scripts/readme.md) | the app's assets (they are bundled in `app/`), captured API responses |
| `test/` | Captured Rone API responses, one file per route — replay input for the producers (`--input-dir test/api`) | tests (they are in `scripts/tests/`) |
| `gradle/`, `*.gradle.kts`, `gradlew` | Build configuration, version catalog, wrapper | application code |
| `.github/workflows/` | CI: `release.yml` (tests, lint, APK, release, dataset refresh) and `extract.yml` (manual archive unpack) | build logic that belongs in Gradle |
| `skills/` | The review playbooks this repo is maintained against; read-only reference | code that ships in the app |
| `docs/` | `main/` is the current-state documentation; `temp/` holds the change history and the feature backlog, and is allowed to be out of date | anything that must stay in lock-step with code — that belongs in `docs/main/` |

Every documented gate runs with two commands:

```bash
python3 -m unittest discover -s scripts/tests -p 'test_*.py'   # 270 offline tests
python3 scripts/validate_assets.py                            # asset contract
```
