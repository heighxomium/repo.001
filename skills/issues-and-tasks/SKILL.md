---
name: issues-and-tasks
description: "Converts work into traceable tasks with clear acceptance criteria, ownership, dependencies, status, and links to implementation evidence."
---

# Issues and Tasks

## Purpose

Converts work into traceable tasks with clear acceptance criteria, ownership, dependencies, status, and links to implementation evidence. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when a request needs tracking across commits/PRs, spans multiple batches, or has unresolved decisions and follow-up.
- Use when opening, updating, linking, or closing an issue or task in an authorized project system.

**Example prompt:** “Turn the dataset compatibility work into a small issue with acceptance criteria and a rollback note.”

**Do not use when:** create an issue for a trivial one-step edit unless the user or repository workflow requires one.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- The task describes an observable outcome, not only an implementation idea.
- Acceptance criteria are testable and include failure/compatibility behavior where relevant.
- Scope, non-goals, dependencies, owner, status, and evidence links are explicit.
- Issue updates never contain secrets, private payloads, unverified claims, or redundant historical noise.

## Inputs and preflight

- Check whether an existing issue/task already covers the request; avoid duplicates.
- Gather current behavior, affected paths, constraints, risk, and verification evidence.
- Decide whether the work is one task or should be split into independently deliverable batches.
- Confirm the authorized project system and available issue/PR identifiers before writing.

## Workflow

1. **Title the outcome:** use a concise verb + subject + boundary, such as “Preserve last valid dataset generation on refresh failure.”
2. **Write context:** current behavior, desired behavior, user/maintainer impact, evidence, and non-goals. Separate facts from hypotheses.
3. **Specify acceptance:** include happy path, negative path, compatibility, tests, docs, security/privacy, and release implications that must be true.
4. **Plan delivery:** list dependencies, smallest implementation steps, owner/reviewer, branch/PR link, and rollback.
5. **Maintain truth:** update status only when the linked work actually reaches it; close only with evidence and link the final verification.

## Decision guide

| Task shape | Action |
|---|---|
| One bounded fix | One issue with acceptance criteria |
| Independent features | Split into separate issues |
| Discovery/unknown | Research task with decision output |
| Blocker | Link dependency and owner; do not hide it |
| Completed | Link commit/PR and exact verification |

## Verification checklist

- Acceptance criteria are observable and map to tests/review checks.
- Issue links point to the correct branch/PR/revision without exposing private information.
- Status reflects actual workflow state and unresolved risks remain visible.
- Closed work has evidence; deferred work has a reason and next owner/action.

## Failure modes and recovery

- If the system/identifier is unavailable, keep a local task note or ask the user rather than inventing an ID.
- If acceptance criteria are not testable, return to the outcome and rewrite them.
- If scope expands, split or update with explicit approval rather than silently changing the original promise.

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

- issue/task link or local record
- acceptance criteria
- dependencies/risks
- status/evidence
