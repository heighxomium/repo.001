# Repository assessment

**Scope:** forensic baseline for the proposed architecture work. This assessment is based on the checked-out source tree, bundled assets, build configuration, tests, workflow definitions, and locally executable checks. It does not claim that an Android build was run.

## Application overview

MLBB Plus is a single-module, offline-first Android companion for Mobile Legends: Bang Bang. The app combines a Compose reference catalogue (heroes, items, patch notes, Academy data, and lane guides) with a floating guide overlay backed by an Android foreground service. Most content is packaged as JSON and WebP assets. A user-initiated updater can install validated JSON dataset generations from the project's CDN mirror. There is no application backend.

## Functional inventory to preserve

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

## Existing architecture and boundaries

- **Android:** one `:app` module; Kotlin, Jetpack Compose, Navigation Compose, a ViewModel with `StateFlow`, and Android lifecycle/platform components.
- **Presentation:** screens and reusable UI live under `com.mlbb.plus.ui`; the activity currently owns the navigation host and initial orchestration.
- **Data:** immutable records, JSON readers, guide loading, repository snapshots, and dataset installation live under `ui.model`; `GameData` delegates to the repository as a compatibility facade.
- **Update path:** user-triggered updater resolves a pinned CDN generation, validates files and cross references, stages a complete generation, then switches an active-generation marker.
- **Platform services:** overlay service/receiver and settings helpers bridge Android APIs to UI.
- **Security:** app integrity checks and a small native sentinel are isolated under `security/` and `src/main/cpp/`.
- **Asset pipeline:** deterministic Python producers and a validator manage the data contract; unit tests cover parsing, transformation, validation, and pipeline invariants.
- **CI:** Python tests and asset validation run on pushes/PRs. Release creation is manual and publishes a signed artifact plus a CDN mirror.

## Strengths worth retaining

- One Android module is appropriate for this app's current size and deployment model; there is no evidence that separate Gradle modules would pay for their build and dependency overhead yet.
- The app has a strong offline-first asset story and a validated, staged update mechanism rather than ad hoc partial file replacement.
- Asset producers are replayable and extensively tested; the Python suite now has 398 tests, including signing-hygiene, CI-summary and attribution-sync regression coverage.
- The JSON contract includes source metadata, ids, versions, optional fields, and cross-reference validation.
- Existing UI has broad behavioral tests, including navigation, search, data model relationships, overlay widgets, and security policy.
- The public test signing key is explicitly treated as test-only in the app. The unused tracked `default.p12` and `secrets.txt` were removed from the working tree. `secrets.txt` included encoded keystore material and password entries; treat the associated key as compromised, rotate/revoke it if it was used, and remember that removal does not erase Git history.

## Weaknesses and risks identified

1. **Presentation/data package coupling:** `ui.model` is a mixed-responsibility package. Screen-facing models, JSON mapping, dataset staging, guide parsing, and shared data state are not represented as distinct architectural boundaries. The responsibilities are now separate *files* with typed contracts between them (`Models.kt`, `JsonLoader.kt`, `HeroTier.kt`/`CatalogStatus.kt`, `DatasetDiagnostics.kt`, `DatasetStore.kt`, `Guides.kt`); the package split is still open.
2. **Global data ownership:** `GameData` remains a process-wide compatibility facade, while `GameDataRepository` and `AssetGameDataRepository` own loading and atomic snapshot publication. All current production screens and the overlay service now use repository snapshots or explicit data inputs; `GameData` remains only for compatibility and dedicated facade coverage. Android asset access still shares the existing `DatasetStore`/`JsonLoader` boundary.
3. **UI orchestration concentration:** resolved in PR #72. `MainActivity` no longer contains navigation or app-level side effects — it is 68 lines of platform wiring, with composition in `ui/AppRoot.kt` and navigation in `ui/navigation/` — and the six largest screens are split into feature-owned `<Feature>Sections.kt` files. The residual coupling is the package layout itself (`ui.screens`, `ui.model`), which is a rename and still open.
4. **Parsing compatibility surface:** assets use custom `org.json` mapping, while Kotlin serialization is used for other contracts such as routes and the updater. Keep the data wire-format behavior explicit; do not migrate parsers without parity fixtures for defaults, aliases, and malformed optional rows.
5. **Data freshness:** the app ships a snapshot and does not independently verify whether game data represents the latest live patch. It must show provenance and date, and must not invent a current meta.
6. **Build verification environment:** the local execution environment has no Java runtime/JDK, so Gradle tests and debug/release builds cannot be run here. This is an environment limitation, not evidence that the build passes.
7. **Release signing safety:** previously, a manual release workflow could fall back to the public test key despite documentation saying test-signed artifacts must not be published. This change makes the workflow fail closed when upload-key secrets are missing.
8. **Repository history:** removed signing material remains in prior Git history. Treat the associated key as compromised and rotate/revoke it if it was used; this change does not rewrite history.

## Dependency assessment

The application uses AndroidX, Compose/Material 3, Navigation Compose, Kotlin serialization, Coil, Tabler icons, RootBeer, coroutines, Robolectric, and JUnit. Existing usage provides a reason for each major runtime dependency. Do not add a dependency-injection or persistence framework solely for architectural appearance. Review whether each screen-level dependency remains used during future refactoring; do not remove dependencies based only on a name or on a superficial scan.

## Assets, resources, and build assessment

- Assets are large and intentionally structured: catalogue JSON, per-entity sidecars, guides, image collections, and icon manifests.
- `scripts/validate_assets.py` checks JSON, IDs, cross references, image paths, guide coverage, dataset contracts, and manifest integrity. It passed in this environment with nine documented warnings.
- Python producer tests passed: 327 tests (re-run on the PR #72 worktree).
- `ruff check scripts` passed using Ruff 0.17.6 installed in a temporary local virtual environment.
- `./gradlew testDebugUnitTest` could not start because neither `JAVA_HOME` nor a `java` executable is available.
- Debug and release Android builds therefore remain unverified locally and must be verified in CI or a JDK/Android-SDK-equipped environment.

## Recommended direction

Retain the offline data, existing update transaction, Android platform integrations, security behavior, and working user-facing flows. Evolve the source structure in reversible, tested steps toward feature-oriented presentation and an explicit data boundary. Do not attempt a destructive rewrite of screens or datasets without a successful Android build/test baseline. The architecture and migration sequence are in [`ARCHITECTURE.md`](ARCHITECTURE.md), [`REPOSITORY_STRUCTURE.md`](REPOSITORY_STRUCTURE.md), [`DATA_ARCHITECTURE.md`](DATA_ARCHITECTURE.md), and [`IMPLEMENTATION_PLAN.md`](IMPLEMENTATION_PLAN.md).
