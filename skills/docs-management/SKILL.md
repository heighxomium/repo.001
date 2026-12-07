---
name: docs-management
description: "Keeps repository documentation current, navigable, self-contained, and synchronized with source, workflows, data contracts, and operational behavior."
---

# Documentation Management

## Purpose

Keeps repository documentation current, navigable, self-contained, and synchronized with source, workflows, data contracts, and operational behavior. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when code, configuration, data schemas, build/release behavior, architecture, setup, or user-facing workflows change.
- Use when adding guides, decision records, runbooks, README maps, or links to repository-owned evidence.

**Example prompt:** “Update the current-build docs after changing the dataset install contract and keep history out of the authoritative page.”

**Do not use when:** use to preserve stale claims for historical context; put history/plans in the repository’s historical shelf instead.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- `docs/main/` describes the current commit; `docs/temp/` is for history, plans, backlog, and superseded records.
- Instructions contain exact repository-relative paths and commands that match source/workflows.
- Docs explain ownership, prerequisites, failure/recovery, and verification—not just the happy path.
- Links are checked locally; external links are supplementary and never the only source for essential operation.

## Inputs and preflight

- Find the authoritative page using `docs/main/readme.md`, then read the relevant source, workflow, tests, and existing docs.
- Classify the proposed text as current truth, historical record, plan, API/schema contract, runbook, or contributor guidance.
- Search for old paths, commands, names, version numbers, counts, and links that the change may invalidate.
- Decide whether a doc change belongs in the same commit as code/config/data or in a separate history entry.

## Workflow

1. **Trace behavior:** derive statements from the current code and workflow. Use “current,” “planned,” and “historical” labels deliberately.
2. **Update the smallest set:** change the canonical page and navigation links; avoid duplicating long instructions across files.
3. **Make it operable:** include prerequisites, exact commands, expected outputs/artifacts, permissions, failure modes, rollback, and what cannot be verified locally.
4. **Preserve provenance:** link to repository files, tests, and workflow jobs. Record dated history in `docs/temp/` rather than polluting current-build pages.
5. **Validate:** search for stale terms/paths, check Markdown links/anchors, and review the rendered flow as a new contributor would.

## Decision guide

| Content | Shelf/location |
|---|---|
| Current behavior/setup | `docs/main/` |
| Change history/backlog/plan | `docs/temp/` |
| Code contract | Near code + linked main doc |
| Generated report | Its workflow output; link from docs |
| External vendor detail | Link + local operational summary |

## Verification checklist

- Every changed claim has a source in the same revision or is explicitly labeled assumption/plan.
- Relative links and code paths resolve; commands use the committed wrapper/scripts.
- Docs mention permissions, secrets, artifacts, and failure recovery where relevant.
- No private URLs, tokens, copied proprietary content, or stale “added on” history appears in current docs.

## Failure modes and recovery

- If code and docs disagree, inspect the source and update current docs; do not paper over the discrepancy.
- If an external page is blocked, write a self-contained limited explanation and mark the external detail unverified.
- If a broad doc rewrite obscures behavior changes, split the change into focused sections/commits.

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

- canonical docs updated
- source/workflow evidence
- links/commands checked
- historical or follow-up records
