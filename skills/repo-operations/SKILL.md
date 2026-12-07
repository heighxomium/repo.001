---
name: repo-operations
description: "Reads, searches, verifies, and edits the repository through exact paths and authorized tools while preserving user changes and exposing access limits."
---

# Repository Operations

## Purpose

Reads, searches, verifies, and edits the repository through exact paths and authorized tools while preserving user changes and exposing access limits. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use at the start of any repository task that requires listing, searching, reading, editing, or reviewing files.
- Use when a path, symbol, generated output, or repository-host resource is uncertain.

**Example prompt:** “Find where the dataset version is installed, read the surrounding code, and change only that path.”

**Do not use when:** use guessed paths, stale catalogs, or destructive commands as substitutes for inspection.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- Current branch/status and exact paths are known before editing.
- Search results are treated as candidates; surrounding context and references are read before conclusions.
- Destructive operations are explicit, bounded, and reversible; repository root and `.git` are never deleted or moved.
- Access failures are reported; missing content is never fabricated.

## Inputs and preflight

- Run `pwd`, `git status --short --branch`, and a bounded tree listing.
- Search for symbols, filenames, routes, schema keys, workflow names, and docs references with `rg`/find.
- Read relevant file ranges and neighboring tests/config/docs; identify generated ownership.
- Record pre-existing diff and sensitive paths before the first edit.

## Workflow

1. **Discover:** narrow by path/domain, then expand only when references or contracts require it.
2. **Triangulate:** confirm a path/symbol through definition, callers/consumers, tests, and docs; do not trust one grep hit.
3. **Edit safely:** use exact replacements or full-file writes only when content is known; preserve user changes and avoid root/destructive operations.
4. **Inspect result:** read changed files, `git diff --check`, status, diff/stat, and search for stale references.
5. **Verify and report:** run relevant tests/validators/runner jobs and disclose inaccessible or unrun checks.

## Decision guide

| Situation | Action |
|---|---|
| Exact path known | Read context, then edit |
| Path ambiguous | Search and inspect references |
| Generated file | Find producer before editing |
| User diff overlaps | Stop/ask or make non-overlapping edit |
| Missing host/file | Report limitation; do not invent |

## Verification checklist

- Only intended files changed; untracked files are accounted for.
- No old path/symbol/reference remains unless intentionally compatible.
- Diff is syntactically/semantically checked by relevant tests or validator.
- Commands and access limitations are reported exactly.

## Failure modes and recovery

- If a search returns too many results, narrow by path/symbol before editing.
- If a path disappears mid-task, re-list and inspect branch changes; do not recreate from memory.
- If a command could delete/move repository root or `.git`, do not run it.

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

- paths/symbols inspected
- pre-existing state
- changed paths
- verification/access limits
