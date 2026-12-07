---
name: networking-and-offline-data
description: "Implements bounded, cancellable network refresh with validation, last-known-good fallback, freshness state, and explicit offline recovery."
---

# Networking and Offline Data

## Purpose

Implements bounded, cancellable network refresh with validation, last-known-good fallback, freshness state, and explicit offline recovery. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when fetching or updating remote JSON/data, CDN content, GitHub refs, or any network-backed app state.
- Use when a feature must behave deterministically without connectivity or when refresh failures currently erase valid data.

**Example prompt:** “Refresh the public dataset through the existing updater and keep the current generation when the network or schema fails.”

**Do not use when:** use to introduce a new endpoint or credential flow without the security, allowlist, data-contract, and product decisions it requires.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- Network, parsing, validation, install, and UI state are separate boundaries with injectable/testable contracts.
- Timeouts, cancellation, response size, redirects, retries, and status handling are bounded and explicit.
- Only a fully validated candidate replaces the last-known-good generation; stale data is distinguishable from fresh data.
- Offline/no-network behavior is a supported state, not an exceptional crash path.

## Inputs and preflight

- Read `docs/main/pipeline.md`, `data.md`, `DatasetUpdater`/`DatasetStore`, allowed hosts, manifest/version rules, and tests.
- Trace exact host/ref/fallback order, headers/auth, byte caps, retry/failover, and CDN pinning; do not infer from a URL alone.
- Define freshness, install atomicity, rollback, user-facing status/log, and behavior for offline startup/refresh.
- Prepare fakes for success, timeout, transport, 401/403/404, redirect, malformed/oversized payload, validation failure, cancellation, and partial install.

## Workflow

1. **Define the contract:** endpoint/ref, allowed source, response schema/version, cache generation, freshness and fallback policy.
2. **Fetch safely:** use the existing client, HTTPS/allowlist, connect/read/overall timeouts, bounded retries with backoff, byte limits, redirect rules, and cancellation.
3. **Validate before install:** parse safely, check schema/cross-references/monotonic versions, and write a complete candidate generation atomically.
4. **Expose state:** show current data immediately when allowed, indicate freshness/update status, map failures to retryable/terminal states, and keep logs plain/safe.
5. **Prove recovery:** test restart during download/install, old generation rollback, offline startup, reconnect, repeated refresh, and auth/schema failure.

## Decision guide

| Condition | Behavior |
|---|---|
| Fresh valid data | Serve and optionally refresh by policy |
| Offline + valid cache | Serve cache + age + retry |
| New payload invalid | Keep old generation + report update failure |
| Permanent auth/schema error | Stop retry loop; actionable state |
| Cancellation/process death | Leave old generation active; clean candidate |

## Verification checklist

- Run Python client/validator tests and `python3 scripts/validate_assets.py` for producer/data changes.
- Run Kotlin DatasetStore/updater/state tests and the relevant Gradle/runner gates.
- Simulate every failure fixture without contacting production endpoints or leaking private responses.
- Record host/ref and runner evidence; never claim an external fetch was verified if it was blocked.

## Failure modes and recovery

- If endpoint access is blocked, ask for approved access/pasted fixture and continue with local tests only.
- If a candidate can partially replace active data, fix atomic install before adding retries.
- If retry behavior can duplicate writes or overload the host, bound it and use idempotency/generation checks.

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

- source/fallback contract
- timeout/retry/caching rules
- state and rollback behavior
- fixtures/runner verification
