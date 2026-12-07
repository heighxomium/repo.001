---
name: app-quality-ui-ux
description: "Evaluates Android screens as complete user journeys with consistent hierarchy, resilient states, clear actions, and accessible feedback."
---

# App Quality and UI/UX

## Purpose

Evaluates Android screens as complete user journeys with consistent hierarchy, resilient states, clear actions, and accessible feedback. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when building or reviewing a screen, flow, card, overlay, dialog, or user-facing state.
- Use when a feature technically works but feels inconsistent, confusing, fragile, or incomplete.

**Example prompt:** “Review the Settings dataset card and make loading, empty, error, and retry behavior clear.”

**Do not use when:** use to replace the design-system, accessibility, or state-management skill when those are the primary change.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- A screen has a clear purpose, primary action, navigation destination, and back behavior.
- Loading, content, empty, error, disabled, and success states are intentional; failure has a recovery path or explanation.
- Existing Material 3 tokens, component conventions, and terminology are reused rather than locally reinvented.
- User input and context survive recoverable errors; destructive actions are explicit and reversible where possible.

## Inputs and preflight

- Read the screen contract in `docs/main/screens.md`, current theme/components, route definitions, and nearby tests.
- Map the user journey from entry to exit and list data, permissions, network, and lifecycle states.
- Check copy, asset, icon, localization, and accessibility requirements before changing layout.
- Identify small, large, dark, light, long-text, empty, and error representations needed for review.

## Workflow

1. **Define the journey:** state the user goal, entry point, primary action, secondary actions, success, cancellation, and recovery.
2. **Model states:** make loading non-blocking, distinguish first-load empty from “no results,” preserve stale data when useful, and make errors actionable without exposing internals.
3. **Compose the hierarchy:** establish title, context, content, action order, touch affordances, spacing, and visual emphasis using shared components.
4. **Harden interactions:** prevent double-submit, show progress for meaningful work, handle back/rotation/recomposition, and keep focus near the action that changed state.
5. **Review the whole journey:** test real and absent data, slow/failing dependencies, long labels, dark theme, large text, and navigation back-stack behavior.

## Decision guide

| State | Required treatment |
|---|---|
| Initial load | Progress that does not imply content is ready |
| Empty by design | Explain why empty and offer next action if one exists |
| Recoverable error | Plain-language cause + retry/alternate path |
| Stale content | Show content plus freshness/refresh status when relevant |
| Destructive action | Confirm intent and explain consequence |

## Verification checklist

- Every interactive target has an obvious label, state, and result.
- Screen behavior is checked at narrow/wide windows, light/dark themes, large font scale, and long localized strings.
- Loading/error recovery does not lose user input or create duplicate navigation.
- The final review names any visual or product decision that could not be validated in a device/runner environment.

## Failure modes and recovery

- If a design change conflicts with existing tokens or terminology, stop and resolve the conflict rather than introducing a one-off.
- If a state cannot be rendered safely, use a clear bounded fallback and log the missing contract for follow-up.
- If a flow requires product policy, document the decision point instead of guessing copy or destructive behavior.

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

- user journey and state matrix
- screens/components changed
- device/window states checked
- known UX decisions or gaps
