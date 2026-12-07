---
name: git-workflow-and-code-review
description: "Shapes repository history and review practice around focused diffs, reproducible evidence, safe commits, and explicit risk/rollback discussion."
---

# Git Workflow and Code Review

## Purpose

Shapes repository history and review practice around focused diffs, reproducible evidence, safe commits, and explicit risk/rollback discussion. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when planning commits, reviewing a diff/PR, resolving review feedback, or deciding what belongs in one change.
- Use when a change affects generated assets, docs, schema, CI, signing, or history-sensitive files.

**Example prompt:** “Review this PR for scope creep, generated-file provenance, missing tests, and rollback risk.”

**Do not use when:** use to rewrite history or merge a PR without the repository’s authorization and branch policy.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- Review the complete diff, not only the intended hunk; status and untracked files are part of the review.
- Each commit is understandable and reversible; generated outputs identify their producer.
- Review comments distinguish correctness blockers, security/privacy issues, maintainability, and preferences.
- Verification is tied to the changed revision and reports skipped/unavailable checks honestly.

## Inputs and preflight

- Read branch/base, status, commit range, PR metadata, changed paths, workflow checks, and repository conventions.
- Classify source, generated, docs, config, binary, and secret-risk files.
- Trace behavior changes and consumers rather than reviewing only line style.
- Prepare a review checklist for correctness, compatibility, tests, security, performance, accessibility, docs, and release impact.

## Workflow

1. **Understand intent:** compare PR goal and actual diff; call out scope drift before debating implementation details.
2. **Review risk-first:** inspect auth/secrets, data migrations, concurrency/lifecycle, navigation, offline behavior, release config, and generated assets before style.
3. **Verify evidence:** run focused checks or inspect runner jobs for the exact head; reproduce important paths and read failure logs to root cause.
4. **Give actionable comments:** cite path/line/symbol, explain impact, state a concrete fix or question, and avoid duplicating lint output.
5. **Close the loop:** re-review changed hunks after feedback, update docs/tests, and confirm all blockers—not just comments—are resolved.

## Decision guide

| Review finding | Severity/action |
|---|---|
| Secret/data loss/build break | Block until fixed and reverified |
| Behavior/compatibility/accessibility defect | Request change with evidence |
| Missing meaningful test | Request or document accepted risk |
| Style preference | Suggest only if repository rule supports it |
| Out-of-scope cleanup | Defer to another PR |

## Verification checklist

- Diff, commit range, generated provenance, and untracked files are understood.
- Required checks are complete/green for the exact head; local checks are labeled supplemental.
- Comments are actionable and privacy-safe; no token/private payload is copied into review.
- Approval/merge status reflects unresolved risk and policy, not politeness.

## Failure modes and recovery

- If the PR base/head is unclear, stop the review rather than reviewing the wrong code.
- If checks are missing or flaky, report the evidence and avoid a blanket approval.
- If a generated diff is huge, review producer/validator and representative output rather than blindly accepting it.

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

- intent versus actual diff
- blocking findings with evidence
- checks and residual risk
- scope-deferred follow-up
