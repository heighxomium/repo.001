---
name: performance-and-accessibility
description: "Measures Android runtime costs and verifies inclusive interaction semantics across rendering, memory, network, text scale, focus, contrast, and assistive technology."
---

# Performance and Accessibility

## Purpose

Measures Android runtime costs and verifies inclusive interaction semantics across rendering, memory, network, text scale, focus, contrast, and assistive technology. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when optimizing startup, Compose recomposition, scrolling, image memory, network/battery, or allocation behavior.
- Use when adding or reviewing content descriptions, touch targets, contrast, font scaling, focus order, keyboard, or screen reader support.

**Example prompt:** “Make the hero list smooth and ensure every card is reachable and understandable at large font scale.”

**Do not use when:** optimize by guesswork, remove semantics for speed, or treat lint as the complete accessibility/performance proof.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- Measure a reproducible baseline before claiming improvement; optimize a confirmed bottleneck.
- No main-thread blocking, unbounded allocation/cache, unstable list identity, or recomposition loop is introduced.
- Meaningful content has semantics, adequate contrast, scalable text, logical focus, and practical touch targets.
- Performance fixes do not remove error/loading states, localization, privacy, or data correctness.

## Inputs and preflight

- Identify device/API/window/font/theme/content-size configurations and establish baseline metrics or a reproducible trace.
- Inspect state stability, list keys, image request sizes, expensive work, dispatcher use, startup initialization, and cache limits.
- Map interactive elements and semantics; check merged/unmerged tree, focus order, keyboard/screen reader actions, and status announcements.
- Choose a small measurable hypothesis and acceptance threshold.

## Workflow

1. **Measure:** capture startup/frame/scroll/memory/network/battery or accessibility baseline under representative data; avoid optimizing synthetic empty screens only.
2. **Fix the cause:** stabilize state/keys, move blocking work, bound images/cache, avoid repeated parsing/derivation, and reduce unnecessary composition while preserving behavior.
3. **Add semantics:** labels/actions/roles, traversal order, headings where supported, state descriptions, live-region announcements, and minimum touch target.
4. **Handle adaptation:** test font scale, RTL, keyboard/focus, dark/light/contrast, narrow/wide windows, long lists, and slow devices.
5. **Compare and regress:** rerun the same measurement and add a test/guardrail for the fixed behavior.

## Decision guide

| Symptom | First check |
|---|---|
| Jank/recomposition | Stable inputs/keys and trace |
| OOM/large memory | Decode size/cache/lifecycle |
| Slow startup | Main-thread work/initialization |
| Unreachable action | Semantics/focus/order/touch target |
| Low contrast | Semantic theme roles and contrast check |

## Verification checklist

- Compare before/after measurements or document why a quantitative check is unavailable.
- Exercise content descriptions, screen-reader traversal, keyboard focus, large text, contrast, touch targets, and state announcements.
- Run Compose/unit/lint/runner checks and test representative real dataset sizes.
- Report device/API/tool limitations and residual accessibility/performance risks.

## Failure modes and recovery

- If a metric does not improve, revert the complexity and revisit the measured cause.
- If a brand color fails contrast, change surrounding role/surface/typography treatment rather than hiding semantics.
- If performance requires dropping content or accessibility, stop and request a product tradeoff.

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

- baseline/target/measurement
- optimization and semantic changes
- device/accessibility matrix
- residual tradeoffs
