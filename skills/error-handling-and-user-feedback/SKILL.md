---
name: error-handling-and-user-feedback
description: "Maps technical failures to safe, actionable user states while preserving useful data, cancellation, diagnostics, and recovery semantics."
---

# Error Handling and User Feedback

## Purpose

Maps technical failures to safe, actionable user states while preserving useful data, cancellation, diagnostics, and recovery semantics. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when handling network, parsing, persistence, permissions, background work, navigation, or release errors.
- Use when a feature has a catch-all fallback, unclear retry behavior, or a user-visible stack trace/toast.

**Example prompt:** “Show stale dataset content with a clear refresh error and retry without replacing it with invalid data.”

**Do not use when:** use to hide a defect with a generic “something went wrong” or to log raw exceptions to users.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- Errors are classified by recoverability, user action, safety, and whether stale/partial data remains usable.
- User messages are localized, plain-language, non-sensitive, and paired with an appropriate action or explanation.
- Cancellation, offline, permission denial, malformed data, auth expiry, and programmer bugs are not conflated.
- Diagnostic detail stays in structured safe logs/crash reports; the UI never exposes stack traces, tokens, or private URLs.

## Inputs and preflight

- Trace the operation from UI event through ViewModel/repository/worker to the actual failure boundary.
- List failure categories, existing error types, stale data policy, retry/cancel semantics, and current strings.
- Decide whether the operation is safe to retry, idempotent, destructive, or partially completed.
- Check lifecycle/back behavior so error effects are not duplicated after recomposition or recreation.

## Workflow

1. **Classify at the boundary:** map transport/status, parser/schema, persistence, permission, cancellation, validation, and unexpected failures to typed categories.
2. **Preserve state:** keep last-known-good content when valid, mark freshness/error separately, and avoid destructive clearing on recoverable refresh failure.
3. **Choose feedback:** inline error for local content, snackbar for transient action, dialog for blocking/destructive decision, notification for background work; keep one source of truth.
4. **Offer recovery:** retry with bounded policy, sign-in/permission guidance, alternate/offline path, or a clear stop. Prevent repeated auto-retries and duplicate effects.
5. **Test the matrix:** verify UI copy, state transitions, cancellation, back navigation, screen reader announcement, and logging redaction.

## Decision guide

| Failure | User treatment |
|---|---|
| Offline with valid cache | Show cache + age + retry |
| Malformed new data | Keep prior good data + report update failure |
| Permission denied | Explain feature impact + settings/action |
| User cancellation | Quietly restore idle; do not show failure |
| Unexpected programmer error | Safe generic UI + diagnostic id/log |

## Verification checklist

- Every listed failure maps to a deterministic state and localized message/action.
- Retry is bounded/idempotent and does not lose data or duplicate navigation/effects.
- UI never displays raw exception, response body, token, or private endpoint.
- Tests cover loading→error, stale data, retry success/failure, cancellation, recreation, and offline behavior.

## Failure modes and recovery

- If the cause is unknown, use safe generic feedback while preserving diagnostic evidence; do not invent a cause.
- If retry could duplicate a write, require idempotency or user confirmation before enabling it.
- If error policy conflicts with product requirements, document the decision instead of selecting a destructive fallback.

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

- failure taxonomy
- user state/copy/action matrix
- logging/redaction behavior
- test and recovery evidence
