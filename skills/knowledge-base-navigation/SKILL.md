---
name: knowledge-base-navigation
description: "Maintains the repository’s precise card-to-detail-screen navigation contract with one destination per card and resilient data-driven routes."
---

# Knowledge Base Navigation

## Purpose

Maintains the repository’s precise card-to-detail-screen navigation contract with one destination per card and resilient data-driven routes. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when changing the Knowledge Base screen, cards, hero/item/patch/reference destinations, routes, deep links, or back-stack behavior.
- Use when a card opens the wrong detail screen, shares incorrect content, or fails with missing data.

**Example prompt:** “Make each Knowledge Base card navigate to its own detail screen and preserve back behavior.”

**Do not use when:** use for unrelated navigation or UI work unless it changes the Knowledge Base card/detail contract.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- “Card” means each tappable box inside Knowledge Base; “screen” means the Knowledge Base surface; “detail screen” means the page opened from one card; “navigate” means the transition.
- Every card has a stable identity, a distinct intended detail destination, and a safe missing-data path.
- Routes are typed/validated at the existing navigation boundary; payloads do not depend on fragile display labels.
- Back, deep-link/restore, repeated taps, and transitions do not duplicate or lose destinations.

## Inputs and preflight

- Read `docs/main/screens.md`, route definitions, Knowledge Base composables, models/loaders, and existing navigation tests/tags.
- Build a card matrix: label/id, source data, route, detail content, icon/asset, empty/error behavior, and expected back destination.
- Search for string-based route logic, duplicated card content, hardcoded IDs, and shared detail screens that should be distinct.
- Confirm current app navigation/state owner before changing route or screen contracts.

## Workflow

1. **Define identity:** use a stable route id/type separate from localized card label; validate unknown ids and version changes.
2. **Map one-to-one:** implement card → route → detail screen/content mapping. Reuse layout components, not the semantic destination or data accidentally.
3. **Keep loading safe:** load detail data through the existing state boundary; render absent/partial data with a useful empty/error state.
4. **Harden navigation:** prevent duplicate navigation, preserve back stack and restoration, handle deep links/invalid routes, and keep test tags stable.
5. **Verify the matrix:** exercise every card, each detail screen, back, repeated tap, process recreation where applicable, and missing data.

## Decision guide

| Problem | Correct response |
|---|---|
| Same visual layout, different content | Reuse component with distinct typed route/data |
| Localized label changed | Keep stable id/route |
| Unknown card id | Safe error/empty, no crash |
| Duplicate tap | Debounce/route guard as appropriate |
| Missing detail dataset | Detail screen explains unavailable data |

## Verification checklist

- Every card in the source/catalog appears in the mapping and reaches its intended detail screen.
- Route arguments survive process/configuration restoration without using large raw payloads.
- Compose/navigation tests assert card labels/tags, destination, content identity, back, and invalid/missing data.
- Docs/test tags remain synchronized with the route matrix.

## Failure modes and recovery

- If a card lacks a stable data id, fix the data contract before using its display name as identity.
- If one shared detail screen hides distinct semantics, split destination state/content while sharing visual primitives.
- If a dataset is incomplete, preserve the screen and make the limitation explicit rather than routing to unrelated content.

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

- card→route→detail matrix
- route/data changes
- navigation/back/error tests
- deferred cards or data gaps
