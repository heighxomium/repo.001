---
name: local-storage-room-datastore
description: "Chooses and evolves Android persistence deliberately, with atomic writes, versioned migrations, durable fallback, and a clear boundary between local state and remote data."
---

# Local Storage, Room, and DataStore

## Purpose

Chooses and evolves Android persistence deliberately, with atomic writes, versioned migrations, durable fallback, and a clear boundary between local state and remote data. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when adding or changing preferences, JSON generations, Room/DataStore, caches, migrations, or offline persistence.
- Use when deciding whether a value belongs in memory, `SharedPreferences`, a file/generation, DataStore, Room, or the remote dataset.

**Example prompt:** “Persist the selected guide mode without introducing a database and keep an older install readable.”

**Do not use when:** add Room or DataStore by default; this repository currently uses generation files and `SharedPreferences`, so justify any new store.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- Each stored value has an owner, type/schema, durability, sensitivity, consistency, and deletion policy.
- Writes are atomic or transactional; a crash cannot leave the active dataset/preferences in an unusable state.
- Migrations are explicit, backward-compatible where required, idempotent, and tested from representative old states.
- Invalid local data degrades to a safe default or last good generation without silently losing user intent.

## Inputs and preflight

- Read `docs/main/data.md`/`structure.md`, `DatasetStore`, preference helpers, file layout, manifest, and tests.
- Classify data: ephemeral UI, small preference, bundled seed, downloaded generation, user content, queue, or derived cache.
- Record versioning, atomicity, rollback, encryption/sensitivity, backup behavior, and cleanup/retention.
- Define old-state fixtures and failure injection points: partial write, no space, corruption, process death, and upgrade.

## Workflow

1. **Choose the smallest store:** keep simple settings in the existing preference boundary; use generation files for dataset snapshots; introduce DataStore/Room only for requirements the current stores cannot satisfy.
2. **Define schema and ownership:** separate raw/remote models from persisted models, use typed keys/entities, and avoid storing large/derived UI objects.
3. **Write atomically:** temp file + validation + fsync/rename or the store’s transaction; update active pointer only after the complete generation is valid.
4. **Migrate safely:** read old versions, transform once, preserve unknown/forward-compatible values where possible, and make migration retry-safe.
5. **Test recovery:** process death, malformed state, concurrent read/write, rollback, clear data/backup expectations, and upgrade/downgrade policy.

## Decision guide

| Data | Current-safe default |
|---|---|
| Toggle/mode/last choice | Existing `SharedPreferences` boundary |
| Bundled/downloaded datasets | `DatasetStore` generations |
| Large relational/queryable user data | Consider Room with migration plan |
| Reactive structured preferences | Consider DataStore with migration plan |
| Temporary screen state | ViewModel/`rememberSaveable` as appropriate |

## Verification checklist

- Test old/missing/corrupt state, partial writes, process death, retry, rollback, and clear-data behavior.
- Verify the active generation never points to an invalid/incomplete directory and invalid downloads do not replace good data.
- Run relevant Kotlin tests plus asset/Gradle checks; inspect backup rules if sensitive data is stored.
- Document store choice, schema/version, migration, retention, and data-loss behavior.

## Failure modes and recovery

- If migration cannot preserve meaning, stop and ask for a data-loss decision; do not silently discard fields.
- If atomicity is unavailable on the chosen store, do not use it for the active-source-of-truth write.
- If a database is proposed only for convenience, compare it with the existing boundary and defer unnecessary complexity.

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

- data classification/store choice
- schema and migration path
- atomicity/rollback guarantees
- old-state/recovery test evidence
