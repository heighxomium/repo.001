---
name: data-modeling-and-json
description: "Defines resilient JSON contracts, validation, compatibility, and safe replacement of bundled or downloaded datasets."
---

# Data Modeling and JSON

## Purpose

Defines resilient JSON contracts, validation, compatibility, and safe replacement of bundled or downloaded datasets. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when adding, changing, validating, generating, or consuming any JSON dataset or serialized model.
- Use when a payload may be incomplete, stale, malformed, versioned, or produced by an external pipeline.

**Example prompt:** “Add an optional hero field while keeping older bundled and downloaded payloads safe.”

**Do not use when:** select a serializer or schema policy by habit; inspect the current reader and producer first.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- The schema has explicit required/optional fields, nullability, defaults, version/update semantics, and cross-reference rules.
- Parsing and semantic validation are separate; syntactically valid JSON can still be unusable.
- Invalid or regressive data cannot replace a last-known-good generation or bundled fallback.
- Producer, validator, fixture, consumer, docs, and tests change together for a contract change.

## Inputs and preflight

- Read `docs/main/data.md`, `scripts/validate_assets.py`, the relevant producer, bundled fixture, model/reader, and tests.
- Determine whether the current path uses `org.json`, kotlinx.serialization, Moshi, or a custom schema; do not migrate serializers incidentally.
- List IDs, references, ranges, uniqueness, ordering, version, freshness, size, and absent-field behavior.
- Capture representative valid, legacy, partial, malformed, unknown-field, and semantically invalid fixtures.

## Workflow

1. **Write the contract:** document shape and invariants in code/docs. Treat additive fields as optional until every producer is updated; define explicit version rules for breaking changes.
2. **Decode defensively:** use bounded input and deliberate unknown/null handling. Avoid `!!`, silent coercion, unbounded arrays, or defaults that turn corruption into plausible data.
3. **Validate semantics:** check required sections, unique identifiers, cross-file references, ranges, supported versions, and monotonicity before install/use.
4. **Map safely:** keep transport/raw data separate from UI/domain values where transformation or fallback is needed. Preserve absent-safe rendering and meaningful freshness.
5. **Regenerate and gate:** update producer fixtures, run validators, compare counts/diffs, and atomically install only a fully valid generation.

## Decision guide

| Change | Compatibility rule |
|---|---|
| Additive optional key | Add default/absent behavior + fixtures |
| Rename/remove key | Migration or versioned reader; never silent loss |
| New required cross-reference | Update producer and validator atomically |
| Malformed download | Keep last good/bundled data |
| Older generation | Reject or migrate according to explicit version policy |

## Verification checklist

- Run `python3 scripts/validate_assets.py` and the complete scripts test suite for producer/validator changes.
- Run the relevant Kotlin tests for readers, DatasetStore, and UI absent-safe behavior.
- Test missing/null/unknown/invalid/legacy payloads, duplicate IDs, bad references, regressions, and oversized input.
- Confirm a failed candidate leaves the prior active generation unchanged.

## Failure modes and recovery

- If the schema source is unavailable, stop the contract change and ask for an approved fixture or specification.
- If a required field is missing, fail with a useful diagnostic rather than silently defaulting.
- If producer and consumer disagree, fix the contract at the producer/validator boundary before changing UI fallbacks.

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

- schema and compatibility decision
- producer/consumer/validator paths
- fixtures and invalid cases
- install/fallback behavior and test evidence
