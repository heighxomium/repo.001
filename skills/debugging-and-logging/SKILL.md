---
name: debugging-and-logging
description: "Uses reproducible evidence, structured diagnostics, and privacy-safe runner/crash logs to isolate root causes and verify fixes."
---

# Debugging and Logging

## Purpose

Uses reproducible evidence, structured diagnostics, and privacy-safe runner/crash logs to isolate root causes and verify fixes. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use for crashes, failing tests/builds, incorrect state, network/data failures, startup issues, or unexplained user behavior.
- Use when adding temporary or permanent logging, crash breadcrumbs, or diagnostic output.

**Example prompt:** “Trace why a stale dataset replaces a valid generation and add a regression test without logging payloads.”

**Do not use when:** use logging as a substitute for a test, a clear error contract, or a safe debugger when no diagnostic data is needed.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- The report separates reproduction, expected/actual behavior, evidence, hypothesis, root cause, fix, and residual uncertainty.
- Logs are structured, bounded, level-appropriate, and free of credentials, PII, raw payloads, and private URLs.
- The diagnostic path is safe in release builds and removable when it was only temporary.
- A fix is validated against the original failure and at least one adjacent failure mode.

## Inputs and preflight

- Capture exact steps, build variant/version, device/API level, input category, timestamps, and expected versus actual behavior.
- Read the full stack trace/runner log around the first meaningful failure; do not chase only the final symptom.
- Map symbols and paths to the current revision; confirm the failure is reproducible or label it intermittent.
- Check existing log policy, crash/analytics consent, redaction utilities, and release build behavior.

## Workflow

1. **Reproduce and narrow:** reduce the input and isolate the smallest failing boundary—UI, state, persistence, parser, network, build, or environment.
2. **Form a falsifiable hypothesis:** name the invariant violated and the evidence that would confirm/refute it. Add one narrowly scoped diagnostic if necessary.
3. **Fix the cause:** prefer deterministic state/contract fixes over retries, sleeps, broad catches, or log suppression. Preserve user data and cancellation semantics.
4. **Add regression coverage:** encode the failure as a unit, integration, asset, or UI test at the lowest useful level.
5. **Remove or harden diagnostics:** use structured categories and redaction, remove temporary logs/test keys, and rerun the original and adjacent cases.

## Decision guide

| Evidence | Interpretation |
|---|---|
| First exception with current path | Candidate root cause |
| Later cascade | Usually symptom; trace backward |
| One environment only | Check variant/device/toolchain boundary |
| Repro only with timing | Check cancellation/race before adding delay |
| No reproduction | Preserve evidence; do not claim fixed |

## Verification checklist

- The original reproduction no longer fails under the same conditions.
- Regression and negative tests pass; relevant runner logs are inspected to completion.
- Debug output is absent or policy-compliant in release and no sensitive values appear in reports/artifacts.
- The final report names confirmed facts versus remaining hypotheses.

## Failure modes and recovery

- If the log suggests secret/PII exposure, stop logging, scrub/rotate as appropriate, and escalate.
- If a failure is flaky, capture repeated runs and timing evidence rather than declaring it fixed after one pass.
- If the root cause is external/unreachable, make the fallback behavior explicit and report the dependency limitation.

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

- reproduction and environment
- root cause evidence
- fix and regression test
- diagnostic/privacy cleanup
