---
name: agent-editing-discipline
description: "Guides safe, reviewable repository edits with verified paths, narrow diffs, incremental checks, and honest completion reports."
---

# Agent Editing Discipline

## Purpose

Guides safe, reviewable repository edits with verified paths, narrow diffs, incremental checks, and honest completion reports. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use for any task that changes repository files, especially when several files or generated assets are involved.
- Use when deciding whether to format, commit, or run a broad verification step.

**Example prompt:** “Fix the dataset parser without touching unrelated files.”

**Do not use when:** use as a substitute for the domain skill that defines the actual behavior being changed.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- A change has a stated scope, owner, and verification before the first edit.
- Existing user changes are preserved; unrelated formatting and generated churn are not swept in.
- A diff is reviewed as a safety boundary, not just as a record after the fact.
- Commits, pushes, and PRs happen only when the user or repository workflow authorizes them.

## Inputs and preflight

- Read `git status --short --branch` and identify the current branch restrictions.
- List and read the smallest set of relevant files plus nearby tests, docs, and generators.
- Search for every caller, resource, schema key, and generated-file owner before changing a contract.
- Write a one-paragraph scope and a pass/fail verification plan.

## Workflow

1. **Inspect:** establish the current behavior, exact paths, local conventions, and any pre-existing diff. Treat generated files as outputs until their producer is known.
2. **Edit narrowly:** make one coherent change at a time. Preserve whitespace and ordering outside the requested area; use a migration or compatibility step when a contract changes.
3. **Review immediately:** inspect the changed file, then `git diff --check`, status, and the focused diff. Search for accidental secrets, debug output, broad replacements, and files that should not have changed.
4. **Verify incrementally:** run the narrowest relevant tests or validator first, then the configured broader checks. Wait for completion; do not describe a local or partial result as CI proof.
5. **Land only when asked:** if commits are authorized, use atomic imperative commits. If not, leave a clean, reviewable working tree and report the exact diff.

## Decision guide

| Situation | Action |
|---|---|
| One behavior and one boundary | One focused edit and one focused check |
| Multiple independent fixes | Separate them unless the user explicitly wants a batch |
| Generated asset changed | Update the producer/fixture first, regenerate, then validate |
| Existing user diff overlaps | Stop and ask or make a minimal non-overlapping edit |
| Verification unavailable | Report it as unverified; never infer success |

## Verification checklist

- `git diff --check` and `git status --short` are clean apart from intended paths.
- Focused tests/validators pass, and the relevant runner job is green when runner proof is required.
- The final diff contains no credentials, private URLs, temporary logging, or unrelated reformatting.
- A rollback is obvious: revert the atomic commit or restore the affected file from the pre-edit state.

## Failure modes and recovery

- If an edit touches an unexpected path, stop, inspect the diff, and revert only the accidental change.
- If a focused check fails, preserve the failure as evidence, fix the cause, and rerun; do not weaken the check.
- If the task is larger than one reviewable change, split it and state the remaining batch.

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

- changed files and why
- checks actually run
- pre-existing changes preserved
- known limitations
