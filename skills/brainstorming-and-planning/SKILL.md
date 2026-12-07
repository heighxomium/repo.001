---
name: brainstorming-and-planning
description: "Turns an ambiguous request into a decision-ready, scoped implementation plan without silently implementing during exploration."
---

# Brainstorming and Planning

## Purpose

Turns an ambiguous request into a decision-ready, scoped implementation plan without silently implementing during exploration. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when the user asks to brainstorm, compare approaches, plan work, or clarify a feature before coding.
- Use before a consequential migration, release, architecture change, or multi-file refactor when requirements or risks need explicit decisions.

**Example prompt:** “Plan an offline refresh flow and list the smallest safe implementation batches.”

**Do not use when:** use to delay a small, unambiguous edit whose scope and verification are already clear.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- Confirmed facts, assumptions, decisions, constraints, and open questions are labeled separately.
- The plan has explicit scope in/out, acceptance criteria, risks, rollback, and verification.
- Options are compared on user value, complexity, compatibility, failure modes, and maintenance cost.
- Planning-only requests do not modify code, generated data, branches, issues, or external systems.

## Inputs and preflight

- Restate the desired outcome and identify the actual deliverable: plan, prototype, implementation, or decision.
- Inspect relevant source/docs/tests enough to avoid planning against an imaginary architecture.
- Collect hard constraints: branch, platform, data compatibility, allowlist, permissions, deadlines, and non-goals.
- Identify which decisions are blocking and which can safely use a documented assumption.

## Workflow

1. **Frame:** write the problem, user, current behavior, desired behavior, success metric, constraints, and non-goals in plain language.
2. **Discover:** trace the current flow and affected files. Note evidence, unknowns, existing extension points, and likely generated-file owners.
3. **Compare:** propose two or three viable approaches only when the tradeoff is material. Prefer the smallest reversible approach that meets the acceptance criteria.
4. **Sequence:** split into vertical, reviewable steps. Each step names files, behavior, migration/rollback, dependencies, and a verification command or observable check.
5. **Decide:** ask at most the necessary blocking question; otherwise record the assumption and proceed only if the user asked for implementation.

## Decision guide

| Ambiguity | Response |
|---|---|
| Cosmetic preference | Choose existing design convention and note it |
| Data-loss or public-contract risk | Ask before editing |
| Missing path/evidence | Inspect repository; do not guess |
| Large scope | Split into batches and state deferred work |
| Planning-only request | Return plan; make no changes |

## Verification checklist

- Every acceptance criterion maps to a concrete check or review artifact.
- Every plan step has a bounded file scope and a rollback path.
- Open questions are either answered, explicitly assumed, or carried into the implementation checklist.
- The plan does not promise runner, platform, or network results that have not been obtained.

## Failure modes and recovery

- If repository evidence contradicts the initial idea, update the plan and explain the change.
- If no approach is safe without user policy, stop at the decision point and ask one focused question.
- If the plan grows beyond one reviewable change, create batches rather than a rewrite.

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

- goal/constraints/non-goals
- options and decision
- ordered implementation batches
- acceptance and verification matrix
