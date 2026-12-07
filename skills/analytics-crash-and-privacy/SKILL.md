---
name: analytics-crash-and-privacy
description: "Designs minimal, consent-aware analytics and crash diagnostics that exclude secrets and unnecessary personal data from events, logs, and reports."
---

# Analytics, Crash, and Privacy

## Purpose

Designs minimal, consent-aware analytics and crash diagnostics that exclude secrets and unnecessary personal data from events, logs, and reports. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when adding, changing, reviewing, or removing analytics events, crash reporting, breadcrumbs, diagnostics, or telemetry SDK configuration.
- Use when a bug report needs additional observability but the data boundary is not yet documented.

**Example prompt:** “Add a dataset refresh event that tells us whether the refresh succeeded without recording user data.”

**Do not use when:** use as legal advice or as permission to collect data merely because an SDK supports it.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- Every event has a product purpose, owner, trigger, schema, retention, and consent basis.
- Telemetry is disabled or minimized when consent is absent or revoked, including SDK initialization and crash breadcrumbs.
- No passwords, tokens, raw user content, precise location, contact data, or stable identifiers are emitted by default.
- A fake sink or captured payload proves the data boundary without contacting a production service.

## Inputs and preflight

- Inventory current SDKs, initialization timing, manifest entries, build variants, and existing consent/preferences.
- Write an event table: name, trigger, allowed properties, prohibited values, sampling, retention, and owner.
- Classify each field as necessary, optional, sensitive, or forbidden; prefer enums and coarse counts.
- Define behavior for first launch, no consent, consent grant, revocation, offline, crash-before-consent, and debug builds.

## Workflow

1. **Minimize:** ask what decision the event enables and remove fields that do not answer it. Use stable event names and version schema changes deliberately.
2. **Gate:** initialize collection only under the repository’s consent policy; ensure queued/offline events cannot bypass revocation. Keep debug inspection separate from production telemetry.
3. **Redact:** use allowlisted fields, bounded lengths, enums, hashes only when approved, and a scrubber before the SDK boundary. Never rely solely on dashboard redaction.
4. **Diagnose safely:** add breadcrumbs that identify state transitions, not payloads. Attach app version, build variant, and coarse failure category rather than raw exceptions or requests.
5. **Document and test:** keep the event contract beside the relevant docs/config and verify no-consent, consent, revocation, retry, and offline paths with a fake sink.

## Decision guide

| Data | Default |
|---|---|
| Build/version, coarse operation result | Allow if useful |
| Dataset id or screen name | Allow only if non-sensitive and bounded |
| User-entered text or raw JSON | Reject |
| Token, cookie, private URL, email, device identifier | Reject by default |
| Crash stack | Send only through approved scrubbed channel |

## Verification checklist

- Captured events match the documented allowlist and contain no sensitive values.
- Consent absent, revoked, offline, and debug behavior are tested.
- Crash reports retain actionable exception class/stack context without raw payloads or secrets.
- Retention, sampling, opt-out, and SDK initialization behavior are documented and reviewable.

## Failure modes and recovery

- If a payload contains forbidden data, disable the event path, redact at source, and treat it as an incident if it escaped.
- If consent semantics are ambiguous, do not ship collection; ask the product/privacy owner.
- If an SDK cannot provide the required opt-out or deletion behavior, replace, isolate, or defer it.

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

- event/crash contract
- consent states exercised
- payload inspection result
- remaining privacy decisions
