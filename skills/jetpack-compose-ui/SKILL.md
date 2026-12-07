---
name: jetpack-compose-ui
description: "Builds resilient Compose and Material 3 UI with explicit state boundaries, stable lists, lifecycle-safe effects, previews, semantics, and responsive layouts."
---

# Jetpack Compose UI

## Purpose

Builds resilient Compose and Material 3 UI with explicit state boundaries, stable lists, lifecycle-safe effects, previews, semantics, and responsive layouts. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when creating or modifying Compose screens, components, previews, navigation surfaces, dialogs, overlays, or UI tests.
- Use when converting XML/interoperability code to Compose or fixing recomposition, state-hoisting, preview, or layout issues.

**Example prompt:** “Add a dataset card with stateless content, loading/error states, previews, and a test tag.”

**Do not use when:** force Compose when an existing platform/interoperability boundary is required; document the reason for XML or view usage.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- Route/stateful wiring is separate from stateless rendering where practical; callbacks describe events, not repositories.
- State is hoisted to the appropriate owner; `rememberSaveable` is limited to small UI state and not business data.
- Dynamic lists use stable keys/content types where appropriate; effects are lifecycle-aware and idempotent.
- Previews and tests use deterministic sample/fake data and cover meaningful states, semantics, and window sizes.

## Inputs and preflight

- Read existing theme, navigation routes, screen contracts, shared components, test tags, and current Compose conventions.
- Trace state source, events, lifecycle, back behavior, configuration restoration, and data loading before adding composable parameters.
- Identify accessibility semantics, localized text length, image loading, scrolling, and responsive breakpoints.
- Check whether the change belongs in `ui/components`, a feature/screen file, model/state, or navigation.

## Workflow

1. **Define the contract:** create a stable state model and event callbacks; keep business/data work in the existing ViewModel/repository boundary.
2. **Build stateless content:** use Material 3 roles/components, explicit modifiers, stable list keys, and semantic labels. Avoid hidden mutable sources of truth.
3. **Wire lifecycle safely:** collect flows with lifecycle awareness, use `LaunchedEffect`/`DisposableEffect` only for keyed side effects, and cancel work with the owner lifecycle.
4. **Design states:** render loading/content/empty/error/stale/disabled states without layout jumps where possible; preserve user input and focus.
5. **Preview and test:** include populated, empty, long text, dark, narrow, large font, and failure previews; use Compose tests for observable interaction/navigation.

## Decision guide

| Need | Pattern |
|---|---|
| Screen business state | ViewModel immutable state |
| Small input/tab/expanded flag | Local `rememberSaveable` if restorable |
| One-off navigation/snackbar | Explicit effect/event channel with defined delivery |
| Dynamic collection | Lazy list + stable keys |
| External side effect | Lifecycle/keyed effect, not composition body |

## Verification checklist

- Relevant preview states render without network/production ViewModel.
- Compose/UI tests assert semantics and observable behavior, not implementation details.
- Check rotation/recreation, recomposition, back navigation, touch/keyboard/focus, dark/light, font scale, and narrow/wide layouts.
- Run `:app:testDebugUnitTest`, lint, or configured runner jobs as applicable; report if instrumentation is unavailable.

## Failure modes and recovery

- If state cannot be made stable, find the duplicate source/side effect before adding `remember` or delays.
- If a composable needs a repository/service, move the dependency to its owner and pass state/events.
- If a preview fails because it needs production data, add a deterministic preview fixture.

## Evidence and completion report

Finish with a compact record containing:

1. **Scope:** files, feature, variant, or workflow inspected and the non-goals.
2. **Decision:** the chosen approach and the important alternative rejected.
3. **Changes:** exact paths and externally visible behavior changed.
4. **Verification:** commands, runner jobs, fixtures, device/API levels, or manual checks actually run; distinguish pass, fail, skipped, and not run.
5. **Risks and follow-up:** migrations, rollout concerns, known limitations, or work intentionally deferred.

A claim such as “works,” “secure,” “localized,” or “offline-safe” needs evidence tied to an observable check. If evidence is unavailable, say so explicitly.

## Do not do

- Do not guess a path, schema, API guarantee, platform behavior, or runner result.
- Do not broaden a focused task into a cleanup or dependency upgrade without an explicit decision.
- Do not hide uncertainty with a broad suppression, a catch-all fallback, a fake fixture, or a green-looking report.
- Do not put secrets, private data, or raw user content into examples, tests, logs, commits, or skill files.
- Do not make a user-visible promise that the implementation and its verification cannot support.

## Completion report fields

- state/event contract
- composable/components changed
- preview/test states
- lifecycle/accessibility gaps
