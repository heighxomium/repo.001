# Reconstruction implementation plan

This plan turns the repository assessment into verifiable work. It is not a record of a finished ground-up rewrite: phases 0–5 are implemented and CI-verified, while the package-level move, the dependency review, the manual release build and the on-device audit remain open and are marked as such in their own sections.

## Phase 0 — Discovery and baseline

**Status: complete for the current checkout.**

- Inventory current user-facing flows, Android/Kotlin code, data/assets, Python producers, tests, build config, and workflows.
- Preserve the complete asset/data contract documented in `docs/main/data.md` and source pipeline in `docs/main/pipeline.md`.
- Record architecture weaknesses and risks in [`REPOSITORY_ASSESSMENT.md`](REPOSITORY_ASSESSMENT.md).
- Capture local checks: 402 Python tests pass; asset validation passes with nine warnings; Ruff 0.17.6 passes; Android/Gradle tasks blocked by missing Java.

**Exit gate:** assessment describes actual code/data and marks unavailable checks honestly.

## Phase 1 — Architecture and structure design

**Status: design documented; implementation intentionally staged.**

- Select one-module, feature-oriented Compose architecture with explicit repository boundary and immutable snapshots.
- Document responsibilities, dependency direction, alternatives, current-to-target source mapping, and data flow in `ARCHITECTURE.md`, `REPOSITORY_STRUCTURE.md`, `DATA_ARCHITECTURE.md`, and `TECHNICAL_DECISIONS.md`.
- Keep Android module count, dataset formats, routes, and feature behavior stable until the existing app can be built and tested during each move.

**Exit gate for migration work:** architecture decision records match the intended code change; no file-move-only PRs.

## Phase 2 — Release and repository hygiene

**Status: first slice complete in this change.**

- Remove unused tracked `app/keystore/default.p12` and `app/keystore/secrets.txt`; retain only the explicitly public test JKS.
- Fail the automated release workflow before build/publication when upload-key secrets are absent.
- Document that old Git history may still contain the removed material and that real credentials require rotation.
- Add regression tests for release secret gating and permitted keystore files.

**Exit gate:** all new CI runs fail closed without release signing secrets; local developer debug/testing builds remain possible.

## Phase 3 — Data ownership extraction

**Status: snapshot and repository ownership seam implemented; consumer/source migration remains in progress.**

1. **Complete snapshot publication:** implemented `GameDataSnapshot`; the compatibility facade delegates read-only properties to the repository snapshot.
2. **Repository ownership:** introduced `GameDataRepository` and `AssetGameDataRepository`; the implementation owns loading, index construction, idempotence, and atomic snapshot publication. Existing facade callers remain behavior-compatible.
3. **Compatibility fixtures:** added snapshot consistency/idempotence/isolation tests and a legacy Academy optional-field test; broaden parity fixtures before any parser replacement.
4. **Verification:** PR CI run `48230154134` passed on commit `1b59884` after the Hero Detail consumer migration, including the Android debug unit-test, lint, and debug-build gate. Manual release assemble/bundle and signer verification remain outstanding. Local Android commands remain unavailable because this environment has no Java installation.
5. **Consumer migration:** `AppViewModel` receives an injected app-state provider for summary and guide metadata; `MainActivity` loads and passes one `GameDataSnapshot` into the Compose tree, and `HeroesScreen` accepts the hero list and patch version as inputs; `ItemsScreen` accepts its item catalogue, Academy data, and patch version; `HomeScreen` receives its guide, current patch version, and hero index; `PatchNotesScreen` receives patch notes, hero/item indexes, live heroes, and guides; `HeroDetailScreen` receives its lookup indexes, Academy data, item catalogue, and live-hero list; Academy build components receive explicit `AcademyData`; `ItemDetailScreen` receives item/hero indexes, catalogue, and Academy data; Settings diagnostics consume the immutable snapshot directly; `WidgetOverlayService` uses the shared repository snapshot for role/type validation. Current production feature and service consumers have migrated; retain the compatibility facade for older callers/tests until a separately reviewed contract-cleanup step.
6. Move asset and installed-generation reads behind an explicit data source only where this provides a useful test seam; preserve the current `DatasetStore` validation and fallback rules.
7. Add repository tests for bundled-source fallback, successful generation update, rollback on invalid generation, and cross-reference failure.

**Exit gate:** existing screen behavior remains; both old/new read paths compare equal during migration; no feature imports raw JSON APIs.

## Phase 4 — Feature presentation boundaries

**Status: implemented (PR #72), verified by CI run `48304761716` on head `6eb19d7`.**

- Extract navigation graph from the Activity and reduce the Activity to lifecycle/platform wiring: `MainActivity` is 68 lines (edge-to-edge, launch gate, repository load, ViewModel factory, overlay intent). Composition is `ui/AppRoot.kt`; chrome is `ui/navigation/AppShell.kt`; the graph is `ui/navigation/AppNavHost.kt`; every navigation action is `ui/navigation/AppNavigator.kt`, the only holder of the `NavHostController`.
- Split large screens into feature-private sections only where that creates a stable API/test seam: six `<Feature>Sections.kt` files (Home, Heroes, HeroDetail, Items, ItemDetail, Settings) of `internal` section composables, each rendered directly by a new test against injected fixtures.
- Keep shared design system components generic; move feature-specific cards out of `ui.components`: the hero tier chip is now `ui/screens/HeroTierBadge.kt`, typed on `HeroTier` rather than on a caller-formatted string.
- Preserve overlay service, receiver, permission flow, and role preference state restoration: unchanged, and now owned by `MLBBPlusApp`'s effects instead of the Activity's.
- Still open: the package move itself (`feature.<name>` / `core.*`), which is a rename with no new seam and is deliberately not bundled into this change.

**Exit gate:** destination, search/filter/sort, detail, settings, update, and overlay tests pass; no navigation back-stack regressions. **Met** — every pre-existing test passes unchanged, and route/tab ownership, the detail-id guard and the shell's bar-vs-rail behaviour gained direct tests (`AppNavigationStateTest`, `AppShellTest`).

## Phase 5 — Typed data contracts and quality

**Status: implemented (PR #72) except the dependency review, which stays open.**

- Keep `org.json`: no schema moved to Kotlin serialization, because no parity fixture set justifies it yet. The typed work below happened at the domain boundary instead, which is where the ambiguity actually was.
- Add typed tier/status values at the domain boundary while preserving source metadata and parsing legacy formats: `ui/model/HeroTier.kt` (`TierBand` S+/S/A/B/C plus `UNPUBLISHED`) and `ui/model/CatalogStatus.kt` (`HeroStatus`, `ItemStatus`, `RecipeTier`). The raw strings stay on the records; an unrecognised tier keeps its verbatim text and sorts last; an unrecognised item status is *not* treated as available; an unrecognised hero status stays live and is flagged.
- Add explicit diagnostics for malformed required data; retain documented defaults for optional enrichment: `ui/model/DatasetDiagnostics.kt` collects every skipped record, unreadable file and unmatched sidecar row during one load and publishes an immutable report with the snapshot; Settings ▸ Data status shows it (`settings_data_issue_summary`). Toleration and defaults are unchanged.
- Parity: `TypedDataContractTest` asserts the typed values reproduce the previous string rules (labels, band grouping, sort order, the S+ meta rule, `active` availability, the `T1`/`T2`/`T3` badge) for every bundled record and for edge-case labels, so a behaviour change cannot pass silently.
- Still open: the long-composable and runtime-dependency review. Nothing was removed on a scan; the one dependency question that arose (no DI container) is answered in TD-003.

**Exit gate:** full bundled assets parse to the same meaningful records; no fabricated tier/rate edits; all required field/reference tests pass. **Met** — the bundled generation parses to 133 heroes and 101 items with `DatasetDiagnostics.EMPTY`, no asset byte changed in this PR, and the required-field/reference tests pass in CI.

## Phase 6 — Build and CI verification

**Status: PR CI debug/unit/lint gate passed on head `6eb19d7` (run `48304761716`: `ci` and `python-tests` green); local Android validation is still blocked because this environment has no JDK. Manual release builds remain outstanding.**

- Run `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:lintDebug`, `:app:assembleRelease`, and `:app:bundleRelease` using the pinned Gradle/JDK/Android SDK/NDK/CMake toolchain.
- Keep release hardening checks and require the signer pin in automated release jobs.
- Run Python lint, Python tests, asset validation, native sentinel host tests, and release-signing contract tests.
- Investigate and fix failures; do not turn off checks to get green.

**Exit gate:** actual CI run results inspected; debug and release artifacts built and verified, with release signer confirmed.

## Phase 7 — Final audit and delivery

**Status: preliminary audit recorded and updated for PR #72; the on-device audit remains pending.**

- Compare feature inventory against shipped routes and overlay workflows.
- Check data provenance, validation, update atomicity, lifecycle, error handling, security, manifest permissions, and release publication.
- Confirm docs match the final implementation and no secret files are reintroduced.
- Publish the branch in a pull request with verification results and remaining limitations.

## Definition of done

A complete reconstruction is done only when the phases above have passed their exit gates, user-visible functionality remains covered, and the final Android build/test results are inspected. Architecture documents and the security changes alone are not a substitute for that work.
