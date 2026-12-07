---
name: testing
description: "Builds deterministic, behavior-focused coverage across Kotlin state/data, Compose navigation/UI, Python producers/validators, and Android release boundaries."
---

# Testing

## Purpose

Builds deterministic, behavior-focused coverage across Kotlin state/data, Compose navigation/UI, Python producers/validators, and Android release boundaries. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when adding/fixing behavior, refactoring a contract, changing datasets, or deciding what evidence is sufficient for a review/release.
- Use when a test is flaky, implementation-coupled, missing a negative path, or reports pass without proving the relevant variant.

**Example prompt:** “Add a regression test for invalid dataset install while keeping the last valid generation active.”

**Do not use when:** add empty snapshot/tests, assert private implementation details, use sleeps/real production endpoints, or rely on compilation as behavior coverage.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- Tests assert observable contracts and failure behavior at the narrowest useful level.
- Dependencies, clocks, dispatchers, network, filesystem, and randomness are deterministic/injectable or controlled.
- Negative, lifecycle, compatibility, accessibility, and regression paths are covered when relevant.
- Pass/fail/skipped/unrun status and the exact task/runner revision are reported honestly.

## Inputs and preflight

- Read `docs/main/structure.md`/`setup.md`, existing test suites, tags, fixtures, and workflow commands before adding a new test style.
- Classify behavior as pure transformation, persistence/install, network/client, ViewModel/state, Compose UI/navigation, producer/validator, or release/hardening.
- Identify stable observable assertions and required fake seams; avoid over-mocking the unit under test.
- Define the failure the test would catch and the smallest fixture/setup that reproduces it.

## Workflow

1. **Choose level:** pure unit for mapping/rules, integration for persistence/client boundaries, Compose tests for semantics/navigation, Python tests for producers/validators, runner/release checks for packaging.
2. **Arrange deterministically:** use fakes, temporary dirs, captured fixtures, test dispatchers/clocks, bounded virtual time, and controlled API responses.
3. **Assert behavior:** state transitions, files/generations, user-visible semantics, route/content identity, error/fallback, artifacts/signer—not private call counts unless the contract is the call.
4. **Cover boundaries:** malformed/empty/unknown data, cancellation/recreation, duplicate events, offline/retry, large/long content, permissions, R8/release when affected.
5. **Run and maintain:** run focused tests first, then workflow-equivalent suites; remove flakiness at root and keep fixtures/producers/docs synchronized.

## Decision guide

| Contract | Test |
|---|---|
| Pure parser/mapper | JVM/Python unit test with table cases |
| File/generation atomicity | Temp-dir integration test + failure injection |
| ViewModel transition | Coroutine test with fake repository |
| Compose navigation/semantics | Compose UI test with deterministic state |
| Release shrink/signer | Runner assemble/bundle/hardening gate |

## Verification checklist

- For this repo, run Python `ruff check scripts`, script unit tests, `scripts/validate_assets.py`, and affected Gradle test/lint/build tasks per workflow.
- Each new regression test fails for the old behavior and passes for the fix; avoid tautological assertions.
- No real external endpoint, secret, device-specific timing, or network is required for ordinary tests.
- Report exact counts/tasks plus skipped/unrun instrumentation or release checks.

## Failure modes and recovery

- If a test is flaky, reproduce/repeat and isolate timing/resource/shared-state causes; do not increase sleeps indefinitely.
- If a test cannot observe the required contract, improve the seam or test at a higher level rather than asserting internals.
- If a fixture is generated, update its producer/validator and document regeneration.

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

- test level and contract
- fixtures/fakes and failure cases
- tasks/results
- remaining coverage gaps
