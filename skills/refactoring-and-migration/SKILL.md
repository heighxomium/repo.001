---
name: refactoring-and-migration
description: "Performs behavior-preserving structural or data changes in small reversible steps with compatibility adapters, characterization tests, and explicit rollback."
---

# Refactoring and Migration

## Purpose

Performs behavior-preserving structural or data changes in small reversible steps with compatibility adapters, characterization tests, and explicit rollback. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when moving code, changing architecture, renaming public/persisted fields, migrating storage/schema, or replacing an implementation behind a contract.
- Use when a cleanup could affect navigation, data generations, release builds, or external consumers.

**Example prompt:** “Move dataset validation behind a focused boundary while keeping old generations readable.”

**Do not use when:** use to hide a new feature, rewrite unrelated modules, or delete a compatibility path before its consumers are migrated.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- Current behavior and consumers are known before moving or renaming anything.
- Each step compiles/tests independently and preserves a rollback point.
- Public, persisted, serialized, deep-link, and generated contracts have an explicit compatibility plan.
- Old and new paths cannot silently disagree; adapters are temporary, observable, and removable.

## Inputs and preflight

- Map callers, reflection/serialization names, resources, routes, persisted versions, generators, docs, CI allowlists, and tests.
- Add characterization tests for behavior not currently covered before changing structure.
- Choose expand/migrate/contract or equivalent rollout and define old/new state handling.
- Split the migration into PR-sized steps with rollback and data backup/retention policy.

## Workflow

1. **Baseline:** record current behavior, metrics, schemas, artifact paths, and tests; do not clean up unrelated issues.
2. **Introduce seam:** add adapter/interface/dual-read or compatibility alias without changing behavior; verify.
3. **Migrate producers/consumers:** update one boundary at a time, preserve old reads/writes as required, and add old/new fixtures.
4. **Switch and observe:** make the new path authoritative only after validation, with rollback/kill switch if data or release risk warrants it.
5. **Contract and remove:** after consumers/versions are migrated and evidence is green, delete old code in a separate deliberate step and update docs.

## Decision guide

| Change | Strategy |
|---|---|
| Internal rename | IDE/search + focused tests |
| Public API | Deprecate/adapter + consumer migration |
| Persisted schema | Versioned migration + old fixtures |
| Generated dataset | Producer/validator/consumer in lockstep |
| Large architecture shift | Multiple batches, not one rewrite |

## Verification checklist

- Run focused checks after each step plus full relevant runner gates at the end.
- Test old/new data, rollback, migration retry, navigation/API compatibility, release/R8, and generated outputs as applicable.
- Search for old names/paths and verify intentional remaining compatibility references.
- Document removed/deprecated contracts and the earliest safe cleanup point.

## Failure modes and recovery

- If characterization reveals undocumented behavior, preserve it or ask for a product decision before changing it.
- If migration is not idempotent, fix that before retrying production data.
- If a step cannot be independently verified, split it smaller or add an observable test boundary.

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

- baseline/contract map
- migration steps and compatibility
- tests per step
- rollback/removal status
