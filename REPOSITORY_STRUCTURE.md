# Repository structure

## Current repository map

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
│   └── temp/                       historical notes and working records
├── gradle/                         wrapper and version catalog
├── scripts/                        asset producers, validator, hardening and release helpers
│   └── tests/                      offline Python unit/contract tests
├── ARCHITECTURE.md                 selected architecture and boundaries
├── DATA_ARCHITECTURE.md            data contract, ownership, and migration target
├── IMPLEMENTATION_PLAN.md          phase gates and verified status
├── REPOSITORY_ASSESSMENT.md        forensic baseline
├── REPOSITORY_STRUCTURE.md         this structure/migration map
└── TECHNICAL_DECISIONS.md          decision records and alternatives
```

## Target package structure inside the existing app module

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

## Why the target is not more modular

This repository has one installable app, one data pipeline, and no independent feature delivery. A new Gradle module for every package would add build configuration, public API decisions, and CI cost without a current owner or reuse boundary. Kotlin package-level separation is sufficient initially. If the team later needs isolated builds or separately reusable features, the package boundaries provide a measured extraction path.

## Current-to-target mapping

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

## Directory ownership rules

- `app/src/main/assets`: runtime inputs; only reviewed data producers and image tooling write here.
- `scripts`: deterministic, offline-replayable producers and validators; scripts do not contain runtime UI logic.
- `docs/main`: current product/build/data/security documentation; update with contract changes.
- `docs/temp`: historical material only; do not treat it as source of truth for current behavior.
- `.github/workflows`: build/test automation and publication; release credentials come only from GitHub secrets.
- `app/keystore`: the explicitly public test signing key only. Upload keys, `.p12` bundles, and secret text files do not belong in Git.
- `build/`, `.gradle/`, local SDK files, and Python caches: generated/local and ignored.

## Structural acceptance checks

- No new package depends from `data` into a Compose feature package.
- Feature code does not parse raw JSON or build the CDN URL.
- There is one canonical owner for each application dataset snapshot.
- Assets retain stable ids, source, and version metadata.
- New files are covered by the Android dataset manifest, producer/validator, and release allow-list before becoming required.
- Shared UI components remain domain-neutral and do not grow unrelated responsibilities.
