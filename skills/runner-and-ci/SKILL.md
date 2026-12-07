---
name: runner-and-ci
description: "Treats the configured CI runner as authoritative for the relevant revision, watches checks to completion, and distinguishes pass, skip, failure, and unavailable evidence."
---

# Runner and CI

## Purpose

Treats the configured CI runner as authoritative for the relevant revision, watches checks to completion, and distinguishes pass, skip, failure, and unavailable evidence. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when running, observing, debugging, or documenting CI/build/test/lint/release checks.
- Use whenever a user asks whether the build passes, a PR is ready, or a release gate is green.

**Example prompt:** “Run the same CI gates as the PR and report the exact job/task status without treating skipped checks as green.”

**Do not use when:** use a local command or a queued run as proof that all CI configurations pass.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- The workflow, revision, event, job, matrix/variant, and required checks are identified before claims.
- A run is watched to terminal state; skipped, cancelled, timed out, and unavailable are not pass.
- Logs are read to root cause, with secrets/private data redacted.
- Fixes are applied to the cause and rerun on the relevant revision; policy is never weakened to manufacture green.

## Inputs and preflight

- Read `.github/workflows/release.yml` and any required workflow rules; identify PR/push/manual differences.
- Map this repo’s core gates: Python lint/tests/asset validation, Gradle unit tests, lint, debug build, and release/hardening where applicable.
- Confirm target branch/commit/PR head and available GitHub/runner access.
- Decide which local checks are fast feedback and which claims require runner evidence.

## Workflow

1. **Select exact run:** use the configured workflow/event and ensure it tests the requested revision, not an earlier main tip or a stale PR head.
2. **Run/observe:** wait for all relevant jobs and steps; note queue, cancellation, conditional skips, artifact-upload failures, and timeouts separately from code results.
3. **Read evidence:** inspect logs around the first failure, test XML/lint reports/artifacts, and environment/tool versions. Map to path/line/task.
4. **Repair:** make the smallest fix, rerun focused local checks, update branch/PR, and rerun CI. Never skip a required gate.
5. **Report status:** provide run/job/check names, revision, terminal result, and limitations.

## Decision guide

| CI state | Claim |
|---|---|
| Green completed | Only executed checks passed |
| Skipped | Not evidence for that check |
| Queued/running | Pending; no pass claim |
| Failed | Not ready; inspect/fix |
| Unavailable | Unverified; report limitation |

## Verification checklist

- For this repo, check Python lint/tests/assets and Gradle `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug` as the workflow requires.
- For release, verify `assembleRelease`, `bundleRelease`, hardening, signer, and publication stages separately.
- Read all relevant jobs to completion and tie the result to the exact commit.
- Report artifact-upload failure separately when compile/tests passed; do not hide it.

## Failure modes and recovery

- If authentication prevents checking GitHub, ask the user to reconnect GitHub; do not ask for credentials.
- If a runner is flaky, rerun only as policy permits and record both runs; repeated failure is real until explained.
- If the workflow does not run a required check, report the coverage gap instead of declaring green.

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

- workflow/run/revision
- job/task statuses
- failure evidence/fix
- remaining unverified checks
