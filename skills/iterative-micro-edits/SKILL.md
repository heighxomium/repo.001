---
name: iterative-micro-edits
description: "Applies a narrowly specified change while protecting all unrelated behavior, visuals, assets, contracts, and file structure through a tight verify loop."
---

# Iterative Micro-Edits

## Purpose

Applies a narrowly specified change while protecting all unrelated behavior, visuals, assets, contracts, and file structure through a tight verify loop. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when the user asks for a small wording, spacing, color, alignment, padding, icon, or single-behavior adjustment.
- Use when “keep everything else the same” or exact preservation is an explicit constraint.

**Example prompt:** “Move this button down 4dp and change nothing else.”

**Do not use when:** use for a redesign, architecture change, broad refactor, or issue whose root cause spans multiple boundaries.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- The requested delta is written as a measurable before/after statement.
- Only the minimum file/hunk/assets needed are changed; no opportunistic cleanup or reformatting.
- Adjacent behavior and visuals are checked for regressions, including touch targets and localization.
- If the requested micro-change reveals a larger defect, report it separately instead of expanding scope silently.

## Inputs and preflight

- Read the target file and surrounding call site/component; search for duplicate definitions and tests.
- Record current value/behavior and identify shared tokens or resources that could affect other screens.
- Decide whether the request is exact-copy, theme-token, localized-string, or domain behavior work.
- Define one or two focused checks and a quick rollback.

## Workflow

1. **Pin the delta:** state old value → new value, target state/screen, and explicit non-changes.
2. **Trace scope:** if the value is shared, determine whether changing it globally is intended; otherwise add/use the correct scoped token.
3. **Edit one seam:** preserve formatting and neighboring code. Do not alter imports, assets, or strings unless required by the delta.
4. **Compare immediately:** inspect diff and, for UI/assets, preview/render at the affected size/theme.
5. **Run focused verification:** test the target interaction plus one adjacent state; stop and report if the diff is no longer micro.

## Decision guide

| Observation | Response |
|---|---|
| Target value local | Edit local seam |
| Value shared globally | Ask or use scoped token |
| Asset fidelity unclear | Preserve and ask |
| Test exposes unrelated bug | Keep separate finding |
| Diff expands unexpectedly | Revert/split and re-plan |

## Verification checklist

- Diff/stat show only intended path(s) and lines.
- Requested before/after is observable and adjacent behavior remains unchanged.
- `git diff --check` and focused test/preview/asset comparison pass.
- Any unverified device/render limitation is stated, not assumed away.

## Failure modes and recovery

- If a global token affects unexpected screens, revert the broad change and introduce an explicit scope.
- If the requested result cannot be achieved without behavior change, ask before proceeding.
- If a formatter or generator creates unrelated churn, restore it and use a narrower operation.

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

- exact delta
- unchanged areas protected
- focused verification
- separate follow-up findings
