# Architecture

## Status and architectural choice

This document describes the existing application and the target boundaries for a safe reconstruction. The current implementation remains a single Android `:app` module. The recommended architecture is **feature-oriented presentation over a small, explicit data boundary**, using unidirectional UI state flow. It is intentionally not a multi-module Clean Architecture template: a single Android app, bundled datasets, and a small number of platform integrations do not currently justify that build complexity.

The target is an evolution of working behavior, not a claim that every proposed boundary has already been implemented. Current ownership and known migration gaps are marked below.

## Product requirements that drive the design

- Browse heroes, items, patch notes, Academy reference content, and lane guides while offline.
- Present data with trustworthy provenance, version, and date information.
- Allow an explicit user action to update a complete data generation from the CDN; never leave a partially installed generation active.
- Provide the role-aware floating guide, user-controlled overlay permissions, and persisted user preferences.
- Keep the security/integrity lane independent of game-data and screen logic.
- Preserve existing assets and user-facing routes while allowing the presentation and data layers to be tested independently.

## Selected architecture

### Android application boundary

`MLBBPlusApplication` owns process startup checks. `MainActivity` is limited to Android entry-point wiring: edge-to-edge, the launch-time integrity gate, the repository load before the first frame, the ViewModel factory, and the overlay-service intent. It owns no JSON parsing, no gameplay decision, no dataset-update algorithm and no navigation. Composition starts in `ui/AppRoot.kt` (`MLBBPlusApp`); `ui/navigation/` maps typed route keys to feature screens — `AppShell.kt` for the chrome, `AppNavHost.kt` for the destination graph, `AppNavigator.kt` for every navigation action (the only holder of the `NavHostController`), and `AppNavigationState.kt` for the pure route-matching rules behind them.

### Feature presentation

Feature packages own screen composition and feature-specific presentation state:

- `home`: selected role/playstyle, guide overview, launcher action.
- `heroes`: hero list, search/filter/sort, hero detail, matchup and build presentation.
- `items`: item list, item detail, recipe/build presentation.
- `patch`: patch note presentation.
- `settings`: settings, data health/update controls, integrity status.
- `knowledge`: static explanatory content.
- `guide`: reusable guide surface and overlay state.

Composable functions render state and emit intents. ViewModels (or smaller state holders where lifecycle/state restoration warrants them) expose immutable `StateFlow` state and accept user actions. Android APIs remain at the platform boundary. Each large screen is split by stable UI responsibility, not by line count: the screen file keeps the header, tab row, state and derived lookups, and a sibling `<Feature>Sections.kt` holds the rows, tiles, cards and sheets as `internal` composables — `internal` rather than `private` so a test in the package can render one section against injected fixtures. Six such splits exist (Home, Heroes, HeroDetail, Items, ItemDetail, Settings).

### Data boundary

A small repository interface is the only intended owner of application data reads and update commands. Its implementation coordinates:

1. bundled asset sources;
2. the installed, validated dataset generation;
3. typed mapping and cross-reference checks;
4. derived lookup indexes built once per immutable snapshot;
5. user-triggered update and generation installation.

The UI should depend on stable models and repository APIs, not `AssetManager`, file paths, `JSONObject`, or update transport details. Tier, publication status and the shop-recipe ladder are typed at this boundary (`ui/model/HeroTier.kt`, `ui/model/CatalogStatus.kt`) while the raw source strings stay on the records, and every record a reader skips is reported through `ui/model/DatasetDiagnostics.kt` instead of vanishing. The implementation has a `GameDataRepository` contract and `AssetGameDataRepository`, with `GameData` retained as a compatibility facade. Production screens receive a captured `GameDataSnapshot` or explicit inputs, and platform role validation uses repository guide data; the remaining data-source boundary work is separate from eliminating facade reads.

### Android platform integrations

The overlay foreground service and boot receiver remain in the Android app module because they use Android process/service lifecycle and permission APIs. The service uses the shared repository snapshot for role/type validation and does not fetch network data. The visible guide widget still parses guide assets through `GuideLoader`; consolidating that reader with the repository is a separate follow-up, not an accomplished boundary.

Integrity detection remains an isolated platform/security concern. It does not decide game data or navigation. The policy must continue to fail open on ambiguous device signals and apply its current narrowly defined refusal rules to confirmed build identity/signature findings.

### Asset-production boundary

`app/src/main/assets` is the shipped runtime snapshot. Python scripts own producing/updating upstream-derived assets; the asset validator owns static dataset invariants. The Android app does not reach upstream game APIs. Any new field must have a source, an additive compatibility rule, producer coverage, validation, and a documented UI use.

## State and data flow

```text
Bundled JSON / installed generation
              │
              ▼
        Asset/file sources ── user update ──► CDN transport
              │                                │
              ▼                                ▼
        typed mapping ◄──── validated staged generation
              │
              ▼
       repository snapshot + indexes
              │
              ▼
 feature ViewModel: immutable StateFlow state
              │                         ▲
              ▼                         │ intents
       Compose feature UI ──────────────┘
```

The existing update code already stages and validates complete generations before switching the active marker. That atomicity, rollback affordance, URL allow-listing, size limits, and provenance must be preserved in any refactor.

## Alternatives evaluated

| Alternative | Decision | Rationale |
|---|---|---|
| Keep all application logic inside `MainActivity` and screen composables | Rejected, and removed | It makes behavior and platform side effects hard to test and encourages duplicate parsing/derivation. The activity is now platform wiring only and the six largest screens are split into feature-owned section files. |
| Multi-module Clean Architecture (`:domain`, `:data`, each feature as a Gradle module) | Defer | It creates more Gradle/build/API overhead than the current one-app product needs. Package boundaries and tests can establish direction first; modules can be introduced only if independent build ownership or team scale requires them. |
| Hilt/Koin dependency injection | Defer | There are few runtime dependencies and no existing module graph that justifies a DI runtime. Constructor-inject pure collaborators and use a small app-level composition point/factory; revisit if object graph complexity grows. |
| Room database for bundled and downloaded reference data | Reject for current requirements | The shipped data is read-mostly, small enough to load as a validated snapshot, and updates are whole generations. A database would duplicate representations and migration work without a demonstrated query or write need. |
| `GameData` global facade as long-term owner | Retain temporarily, not target | Loading and indexes belong to `AssetGameDataRepository`, and the facade delegates to its atomic immutable snapshot. Current production screens and services no longer read facade data; retain it for compatibility/tests until a separate contract-cleanup step. |
| Replace all JSON parsing in one pass with generated serialization | Reject as one-shot change | The existing tolerant reader handles legacy aliases, numeric/string variation, and optional malformed records. A parser replacement must first establish complete compatibility fixtures and measured startup behavior. |
| Keep Python validation separate from Android runtime validation | Retain | Python can check whole-tree and media invariants cheaply before commit; runtime install validation is still required because downloaded data is untrusted. The validators serve different boundaries. |

## Dependency direction

Target dependency direction is:

```text
Android entry point / platform services
                 │
                 ▼
       feature presentation ──► domain models and repository contracts
                                            ▲
                                            │
                          data implementation / platform sources
```

Data producers and CI validate the asset contract outside the Android runtime. Neither screens nor view models should depend on implementation-only CDN URL construction or JSON parsers. Security checks should not depend on feature code.

## Error and loading policy

- Bundled data should remain available when network update is unavailable.
- Optional missing/malformed records should degrade only where their schema explicitly permits it; required references and generation integrity must fail installation.
- Report update failures to the Settings update log with a useful, non-secret error reason; do not swallow failures silently.
- Compose state must distinguish loading, empty, ready, and recoverable error states where a feature can be unavailable.
- Cancellation must propagate through coroutine work.
- Never include signing secrets, tokens, or private user content in logs.

## Verification obligations for future migration

Each boundary move must preserve the current route set and JSON contracts, add or update targeted tests, run Python asset tests when data/pipeline code changes, and pass Android unit tests/builds in CI. No package-wide move is considered complete based on source inspection alone; compile and test the affected app variant before proceeding.
