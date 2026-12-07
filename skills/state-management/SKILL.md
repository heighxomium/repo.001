---
name: state-management
description: "Models Android UI state as immutable, lifecycle-aware flows with explicit events, effects, cancellation, restoration, and testable transitions."
---

# State Management

## Purpose

Models Android UI state as immutable, lifecycle-aware flows with explicit events, effects, cancellation, restoration, and testable transitions. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when changing ViewModel/app state, StateFlow, Compose collection, loading/empty/error handling, one-off effects, or state restoration.
- Use when a composable owns business logic, a screen has duplicate sources of truth, or events repeat after recreation.

**Example prompt:** “Model refresh as immutable state with stale content, retry, cancellation, and a one-time success effect.”

**Do not use when:** move genuinely local visual state into a global ViewModel or persist transient errors without a requirement.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- One owner/source of truth exists for each state; UI receives immutable snapshots and emits explicit events.
- Loading/content/empty/error/stale/refreshing/disabled states are representable without ambiguous booleans.
- Long-running work is cancellable and scoped; one-off effects have defined delivery/replay semantics.
- Only necessary small state is restored; large/remote data is reloaded from its durable source.

## Inputs and preflight

- Read current ViewModels/AppState/navigation, `GameData`/DatasetStore boundaries, composables, effects, SavedState/SharedPreferences, and tests.
- Build a state/event/effect table including initial, refresh, failure, retry, cancellation, recreation, and concurrent-event behavior.
- Identify duplicate sources (local `remember`, singleton, ViewModel, cache) and decide ownership.
- Choose test dispatcher/fakes and deterministic timing; avoid sleeps.

## Workflow

1. **Define state:** use a sealed/immutable model or explicit fields with invariants; avoid impossible combinations and expose derived values from one source.
2. **Define events/effects:** name user/system events and one-off navigation/snackbar/permission effects; specify replay/drop/ack behavior.
3. **Implement transitions:** update atomically, cancel/replace work deliberately, preserve stale content when useful, and handle errors as data.
4. **Collect safely:** lifecycle-aware collection; no business work or side effects in composition body; stable keys for event consumption.
5. **Restore/test:** restore only needed identifiers/input, then assert every transition, duplicate event, cancellation, recreation, and retry.

## Decision guide

| State | Owner |
|---|---|
| Text/query/expanded tab | Local saveable UI state if screen-local |
| Repository result/loading/error | ViewModel/app state |
| Download generation | DatasetStore/updater |
| User preference | Existing preference boundary |
| Navigation/snackbar | Explicit effect/event contract |

## Verification checklist

- Test initial/load/success/empty/error/stale/refresh/retry/cancel and concurrent events.
- Test recreation/restoration without duplicate effects or data reload loops.
- Verify Compose collects lifecycle-aware and does not own repository/business logic.
- Run relevant Kotlin/Compose/runner checks and report untested instrumentation/device behavior.

## Failure modes and recovery

- If two owners can write the same field, remove one or define a synchronization boundary before adding flags.
- If effects repeat, model delivery/ack and test recreation; do not add arbitrary delays.
- If a state combination is impossible, replace booleans with a constrained model.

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

- state/event/effect contract
- owners and persistence
- transition tests
- lifecycle/concurrency risks
