---
name: feature-flags-and-remote-config
description: "Introduces controlled, typed feature configuration with safe offline defaults, staged rollout, kill switches, ownership, and removal plans."
---

# Feature Flags and Remote Config

## Purpose

Introduces controlled, typed feature configuration with safe offline defaults, staged rollout, kill switches, ownership, and removal plans. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when behavior must be rolled out, disabled, experimented on, or configured remotely without an app update.
- Use when a remote value can affect data parsing, navigation, security, performance, or user-visible behavior.

**Example prompt:** “Gate the new dataset updater with a safe default and a kill switch that still works offline.”

**Do not use when:** use flags to avoid designing a stable contract or to leave permanent dead branches without an owner/removal date.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- Every flag has typed values, owner, purpose, default, scope, rollout/expiry, and removal plan.
- Offline, missing, malformed, stale, and unauthorized config resolve to a safe local default.
- Security and data-integrity boundaries cannot be weakened by an untrusted remote value.
- Flag evaluation is observable and testable without a production service or real user identity.

## Inputs and preflight

- Inventory current config storage, fetch/update cadence, cache/fallback policy, build variants, and consent/privacy constraints.
- Classify the flag as release, operational kill switch, experiment, or user setting; choose the least powerful mechanism.
- Define value schema, allowed range/enums, default, precedence, rollout audience, freshness, and rollback.
- Identify code paths to delete when the flag expires; avoid nesting flags around unrelated behavior.

## Workflow

1. **Define the contract:** use a typed key/value model with validation, versioning, and explicit source precedence (local default, bundled, cached, remote, user setting).
2. **Fail closed where needed:** reject invalid config, clamp only documented safe ranges, and make security/data-critical defaults conservative.
3. **Fetch safely:** apply timeouts, bounded retry, signature/integrity/auth policy where required, atomic cache replacement, and stale-age limits.
4. **Evaluate centrally:** expose a stable snapshot to UI/domain code; avoid network calls or mutable flag checks inside composables.
5. **Operate and retire:** log coarse evaluation/result, test kill switch/offline behavior, record rollout controls, and remove the flag and docs when no longer needed.

## Decision guide

| Concern | Rule |
|---|---|
| UI experiment | Typed local/remote flag, default old behavior |
| Kill switch | Conservative offline default + tested emergency path |
| Security control | Cannot be relaxed solely by remote config |
| Data schema | Versioned parser/contract, not a Boolean |
| User preference | Local setting, not a remote flag |

## Verification checklist

- Test absent/malformed/stale/remote/offline values and each precedence rule.
- Test rollout boundaries, disabled/enabled transitions, process restart, and cache rollback.
- Verify flag state is not logged with user identity or sensitive payload and is available in deterministic tests.
- Every flag has an owner, expiry/removal issue, and documented safe default.

## Failure modes and recovery

- If remote config fails, preserve the last safe config only within an explicit freshness policy.
- If a value can cause data loss or security weakening, block remote control or add signed/authorized validation.
- If flags multiply or conflict, consolidate into a typed policy rather than adding another Boolean.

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

- flag contract/owner/default
- source precedence and offline behavior
- rollout/kill-switch controls
- tests and removal plan
