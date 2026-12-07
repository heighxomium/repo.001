---
name: background-work-and-notifications
description: "Chooses Android background execution primitives deliberately and makes scheduling, retries, permissions, notifications, and cancellation battery-safe and testable."
---

# Background Work and Notifications

## Purpose

Chooses Android background execution primitives deliberately and makes scheduling, retries, permissions, notifications, and cancellation battery-safe and testable. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when adding or changing WorkManager work, foreground services, boot receivers, notification channels, reminders, or background dataset refresh.
- Use when a task must survive process death, reboot, connectivity changes, or user cancellation.

**Example prompt:** “Refresh a dataset periodically without draining the battery or showing a notification the user did not authorize.”

**Do not use when:** use for ordinary in-process coroutines or UI state that does not need to outlive the screen/process.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- The execution primitive matches urgency, durability, user visibility, and Android policy.
- Work is idempotent, cancellable, bounded, and safe to retry; constraints reflect actual requirements.
- Notifications and foreground execution are user-visible, permission-aware, localized, and removable.
- No background path silently bypasses privacy, network, battery, or authentication policy.

## Inputs and preflight

- Inspect `AndroidManifest.xml`, target SDK, existing receivers/services, notification channels, permissions, and current app lifecycle.
- Classify the job: immediate, deferrable, exact, user-initiated, persistent, or ongoing and user-visible.
- Define input/output, unique-work identity, constraints, timeout, retry policy, cancellation, and process-restart behavior.
- Check current Android API requirements for the target through repository docs and authorized runner evidence; do not assume old behavior.

## Workflow

1. **Choose the primitive:** use a coroutine for foreground work, WorkManager for deferrable persistent work, and a foreground service only for an ongoing user-visible task that meets policy. Avoid exact alarms unless the product requirement and permission path justify them.
2. **Make work safe:** use unique work names, idempotency keys or generation checks, bounded exponential backoff with jitter, input/output size limits, and cooperative cancellation.
3. **Apply constraints:** require network type, charging, idle, or battery conditions only when truly necessary; avoid schedules that wake the device unnecessarily.
4. **Handle visibility:** create stable localized channels, request notification permission at the right user moment, declare foreground-service type/permission when needed, and explain denials.
5. **Observe and recover:** expose pending/running/succeeded/failed/cancelled state, recover after reboot/process death, and make manual retry or cancellation deterministic.

## Decision guide

| Requirement | Preferred mechanism |
|---|---|
| UI-bound short task | Structured coroutine in lifecycle scope |
| Deferrable persistent task | WorkManager unique work |
| Ongoing user-visible operation | Foreground service, only if justified |
| Exact user alarm | Exact alarm API only with approved policy/permission |
| “Run often” telemetry | Reconsider; batch or remove |

## Verification checklist

- Test enqueue, replacement/append policy, process death, reboot where applicable, constraints, retry/backoff, cancellation, and duplicate execution.
- Test notification permission granted/denied, channel behavior, API-level differences, and localized content.
- Verify no work runs after account/feature opt-out and no sensitive payload is placed in notification text.
- Inspect battery/network impact and runner/device logs; distinguish scheduled from actually completed.

## Failure modes and recovery

- If a worker is not idempotent, block retries until a durable deduplication or transaction boundary exists.
- If a foreground service cannot satisfy policy or user visibility, redesign as WorkManager or an explicit foreground action.
- If a permission is denied, degrade gracefully and explain what the user can do; never repeatedly prompt.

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

- primitive and rationale
- constraints/retry/cancellation contract
- permission and notification behavior
- test matrix and device/API coverage
