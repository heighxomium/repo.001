---
name: offline-sync-and-conflict
description: "Designs durable offline-first operations with explicit ordering, idempotency, conflict policy, retry limits, and user-visible synchronization status."
---

# Offline Sync and Conflict

## Purpose

Designs durable offline-first operations with explicit ordering, idempotency, conflict policy, retry limits, and user-visible synchronization status. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when local changes must sync to a server after reconnect, including queues, mutations, uploads, edits, or background synchronization.
- Use when concurrent devices/users, retries, deletion, partial success, or duplicate delivery can change correctness.

**Example prompt:** “Queue a user setting change offline and reconcile it after reconnect without sending it twice.”

**Do not use when:** use for a read-only immutable dataset refresh; use networking/offline-data and dataset-store rules instead.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- The local source of truth, durable operation queue, remote authority, and conflict owner are explicit per field/entity.
- Delivery is assumed at-least-once; operations are idempotent or deduplicated by stable keys.
- Retry/backoff, ordering, authentication expiry, permanent rejection, deletion/tombstones, and user resolution are bounded.
- UI communicates pending/synced/failed/conflicted state without exposing raw payloads or losing local edits.

## Inputs and preflight

- Document entity/operation schema, local version, server version/etag, timestamps/clock reliability, ownership, and merge semantics.
- Inspect current persistence/network/background boundaries and whether the backend actually supports idempotency/version preconditions.
- Define queue durability, max age/size, ordering groups, cancellation, account logout, and data deletion behavior.
- Create deterministic fakes for duplicate delivery, out-of-order responses, conflict, timeout, partial success, and reconnect.

## Workflow

1. **Model operations:** assign stable operation/idempotency ids, payload version, creation time, dependency/order, and retry status. Avoid storing secrets or unbounded content in the queue.
2. **Persist atomically:** commit the local change and pending operation consistently; recover queue state after process death.
3. **Sync conservatively:** send bounded batches, honor auth/network constraints, interpret server acknowledgements, and never assume exactly-once delivery.
4. **Resolve conflicts:** use server versions/conditional writes, field ownership, deterministic merge, or explicit user choice; do not use wall-clock timestamps as authority without a clock policy.
5. **Communicate and clean up:** expose status, preserve failed items for retry/export if appropriate, apply tombstones, and delete data/queue on account removal policy.

## Decision guide

| Conflict | Preferred handling |
|---|---|
| Same operation retried | Idempotency key/server dedupe |
| Stale version | Conditional write + merge/user choice |
| Delete versus edit | Explicit tombstone/version rule |
| Permanent validation/auth failure | Mark failed, actionable recovery |
| Offline | Persist local intent + pending status |

## Verification checklist

- Test duplicate/out-of-order delivery, restart, reconnect, conflict, deletion, partial batch, retry exhaustion, and logout/delete.
- Verify local state and queue remain consistent after every simulated crash/failure point.
- Check UI status, accessibility, and errors for pending/conflict/failed operations.
- Document backend guarantees and any unresolved loss/merge risk; do not claim exactly-once without proof.

## Failure modes and recovery

- If backend lacks idempotency/version support, constrain the feature or add server contract before shipping.
- If conflict can lose user data, stop and ask for product policy rather than selecting last-write-wins silently.
- If queue growth is unbounded, apply limits/backpressure and a user-visible recovery path.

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

- operation/queue contract
- conflict and deletion policy
- failure/retry matrix
- backend assumptions and evidence
