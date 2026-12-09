# Reconstruction implementation plan

This plan turns the repository assessment into verifiable work. The first safe slice completed in this change is not represented as a finished ground-up rewrite; the Android source migration is deliberately gated on a working JDK/SDK build baseline and will need follow-up implementation.

## Phase 0 — Discovery and baseline

**Status: complete for the current checkout.**

- Inventory current user-facing flows, Android/Kotlin code, data/assets, Python producers, tests, build config, and workflows.
- Preserve the complete asset/data contract documented in `docs/main/data.md` and source pipeline in `docs/main/pipeline.md`.
- Record architecture weaknesses and risks in [`REPOSITORY_ASSESSMENT.md`](REPOSITORY_ASSESSMENT.md).
- Capture local checks: 327 Python tests pass; asset validation passes with nine warnings; Ruff 0.17.6 passes; Android/Gradle tasks blocked by missing Java.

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

**Status: planned.**

- Move by responsibility, not line count: `Home`, `Heroes`, `Items`, `Patch`, `Settings`, and `Knowledge` packages each own UI state/actions.
- Extract navigation graph from the Activity and reduce Activity to lifecycle/platform wiring.
- Split large screens into feature-private sections only where that creates a stable API/test seam.
- Keep shared design system components generic; move feature-specific cards out of `ui.components`.
- Preserve overlay service, receiver, permission flow, and role preference state restoration.

**Exit gate:** destination, search/filter/sort, detail, settings, update, and overlay tests pass; no navigation back-stack regressions.

## Phase 5 — Typed data contracts and quality

**Status: planned.**

- Decide whether to keep `org.json` or move a particular schema to Kotlin serialization only after fixture parity tests.
- Add typed tier/status values at the domain boundary while preserving source metadata and parsing legacy formats.
- Add explicit diagnostics for malformed required data; retain documented defaults for optional enrichment.
- Review long composables and runtime dependencies after behavior is represented by tests; remove only demonstrably unused code/dependencies.

**Exit gate:** full bundled assets parse to the same meaningful records; no fabricated tier/rate edits; all required field/reference tests pass.

## Phase 6 — Build and CI verification

**Status: PR CI debug/unit/lint gate passed; local Android validation is blocked. Manual release builds remain outstanding.**

- Run `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:lintDebug`, `:app:assembleRelease`, and `:app:bundleRelease` using the pinned Gradle/JDK/Android SDK/NDK/CMake toolchain.
- Keep release hardening checks and require the signer pin in automated release jobs.
- Run Python lint, Python tests, asset validation, native sentinel host tests, and release-signing contract tests.
- Investigate and fix failures; do not turn off checks to get green.

**Exit gate:** actual CI run results inspected; debug and release artifacts built and verified, with release signer confirmed.

## Phase 7 — Final audit and delivery

**Status: preliminary audit recorded; full app audit pending.**

- Compare feature inventory against shipped routes and overlay workflows.
- Check data provenance, validation, update atomicity, lifecycle, error handling, security, manifest permissions, and release publication.
- Confirm docs match the final implementation and no secret files are reintroduced.
- Publish the branch in a pull request with verification results and remaining limitations.

## Definition of done

A complete reconstruction is done only when the phases above have passed their exit gates, user-visible functionality remains covered, and the final Android build/test results are inspected. Architecture documents and the security changes alone are not a substitute for that work.
