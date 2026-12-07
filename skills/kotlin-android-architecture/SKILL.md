---
name: kotlin-android-architecture
description: "Applies idiomatic Kotlin and the repository’s existing Android boundaries while keeping UI, state, data, lifecycle, and platform concerns testable and comprehensible."
---

# Kotlin Android Architecture

## Purpose

Applies idiomatic Kotlin and the repository’s existing Android boundaries while keeping UI, state, data, lifecycle, and platform concerns testable and comprehensible. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when adding or restructuring Android features, ViewModels, repositories, data readers, services, activities, receivers, or domain logic.
- Use when code mixes UI, network/file parsing, persistence, business rules, or lifecycle work in one class.

**Example prompt:** “Move dataset refresh logic out of the composable without introducing an unnecessary framework.”

**Do not use when:** impose MVVM/DI/clean-architecture layers mechanically when the current repository boundary and task do not need them.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- Follow current module/package and single-activity/navigation boundaries unless a deliberate migration is planned.
- UI renders state and emits events; data access, parsing, validation, and business rules live behind explicit seams.
- Coroutines/Flow are structured and cancellable; no blocking I/O or leaked scope reaches the main thread.
- Nullability, ownership, threading, and lifecycle are explicit; dependencies are testable without production services.

## Inputs and preflight

- Read `docs/main/structure.md`, package tree, `MainActivity`, app state/navigation, model/loaders, services/receivers, and tests.
- Map the current data flow from asset/network/platform event to state to composable.
- Identify existing singletons, `GameData`, `DatasetStore`, `SharedPreferences`, and non-DI conventions before adding abstractions.
- Define the smallest seam needed for the change and its test/failure behavior.

## Workflow

1. **Name ownership:** decide who owns immutable state, events, parsing, validation, persistence, side effects, and lifecycle. One source of truth per concern.
2. **Extract a boundary:** use an interface/fake or focused function where testing needs it; avoid abstracting every class or wrapping a simple local operation.
3. **Use Kotlin safely:** prefer sealed result/state types, null-safe transformations, suspend/Flow, immutable collections where meaningful, and explicit dispatchers for blocking work.
4. **Protect lifecycle:** scope work to ViewModel/service/worker, cancel on replacement/destroy, avoid launching from arbitrary composable bodies, and make receivers/services hand off safely.
5. **Migrate incrementally:** preserve public/persisted contracts, add tests before moving behavior, and update docs/paths with the code.

## Decision guide

| Concern | Preferred owner in this repo |
|---|---|
| Screen/app state | Existing ViewModel/state owner |
| Bundled/downloaded data | `DatasetStore`/existing model readers |
| Simple preference | Existing `SharedPreferences` boundary |
| UI rendering | Compose screen/component |
| Platform overlay/background | Existing service/receiver boundary |
| New abstraction | Only when a test/contract needs it |

## Verification checklist

- Unit-test transformations, state transitions, validation, and cancellation with fakes/test dispatchers.
- Exercise lifecycle/recreation, offline/failure, service/receiver, and navigation paths affected by the change.
- Run Gradle unit/lint/debug tasks and inspect release impact if APIs, resources, or R8-visible classes changed.
- Document intentional deviations from the architecture and avoid claiming a clean architecture the repo does not have.

## Failure modes and recovery

- If a boundary would require a broad rewrite, keep an adapter and plan the migration separately.
- If a coroutine can outlive its owner, move it to the correct scope and add cancellation coverage.
- If a singleton hides mutable state, do not duplicate it; define synchronization or a controlled snapshot.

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

- ownership/data-flow map
- classes/packages changed
- lifecycle/threading risks
- tests and migration notes
