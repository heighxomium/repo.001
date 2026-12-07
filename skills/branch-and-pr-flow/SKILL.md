---
name: branch-and-pr-flow
description: "Keeps changes on the authorized branch and presents focused, reviewable pull requests with accurate scope, evidence, and rollback information."
---

# Branch and Pull Request Flow

## Purpose

Keeps changes on the authorized branch and presents focused, reviewable pull requests with accurate scope, evidence, and rollback information. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use for any task involving branch choice, commits, pushing, pull requests, reviews, or merge readiness.
- Use when the repository supplies a fixed current branch or explicit restrictions that override ordinary branch conventions.

**Example prompt:** “Prepare this fix for review and summarize the exact checks that support it.”

**Do not use when:** use to invent a new branch when the session explicitly fixes the current branch, or to merge without authorization.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- The current branch and base are inspected before work; never switch, rename, or push to an unauthorized branch.
- The PR contains one coherent goal, bounded scope, actual verification, risks, and rollback.
- No merge, close, force-push, or unrelated cleanup happens without explicit authorization and repository policy.
- Secrets and private implementation details do not appear in commits, PR text, or logs.

## Inputs and preflight

- Run `git status --short --branch`, `git branch --show-current`, and inspect the base commit/remote only through authorized commands.
- Read repository contribution/CI rules and identify required checks, reviewers, issue links, and protected branches.
- Separate pre-existing changes from the requested diff and record whether the working tree is clean.
- Choose a commit/PR size that a reviewer can understand and revert.

## Workflow

1. **Confirm target:** use the current authorized branch. If the user requests another branch but session policy fixes this branch, explain the restriction and continue only on the fixed branch.
2. **Shape the diff:** keep commits logically atomic, preserve history when possible, and separate generated outputs from source changes when the workflow requires it.
3. **Verify before publishing:** inspect diff/stat, run focused checks, and confirm no sensitive data or unrelated files are included.
4. **Describe accurately:** write goal, scope in/out, files, behavior, tests/runner jobs, known failures or skips, risks, rollout, and rollback.
5. **Publish only when authorized:** push only the current branch; open or update one PR rather than duplicating it. Wait for checks to finish before calling it ready or merged.

## Decision guide

| State | Action |
|---|---|
| User asked for code only | Leave changes uncommitted unless policy says otherwise |
| User authorized commit | Make focused atomic commit(s) on current branch |
| User authorized PR | Open/update one focused PR |
| Checks pending | Report pending; do not claim ready/green |
| Merge requested | Verify explicit PR number, policy, and green required checks first |

## Verification checklist

- Branch, remote, base, and PR head are the intended ones.
- PR files and commit history contain only scoped changes.
- Required checks are complete and green, or their exact unavailable/pending status is reported.
- Rollback is described as a commit revert or PR closure without claiming it was performed.

## Failure modes and recovery

- If a push or PR operation fails for authentication, stop and ask the user to reconnect GitHub; never request a token in chat.
- If the branch has unexpected divergence, inspect before rebasing or rewriting history.
- If CI fails, link the log evidence and fix/reverify rather than disguising the failure.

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

- branch/base and PR number/link
- commits and changed files
- checks and statuses
- review/merge blockers
