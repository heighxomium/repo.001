---
name: design-system-and-theming
description: "Maintains semantic Material 3 tokens and consistent light/dark UI behavior without scattering presentation constants across composables."
---

# Design System and Theming

## Purpose

Maintains semantic Material 3 tokens and consistent light/dark UI behavior without scattering presentation constants across composables. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when adding or changing colors, typography, spacing, shapes, component variants, theme behavior, or visual tokens.
- Use when a screen introduces a magic dimension/color or looks inconsistent across light, dark, dynamic, or large-text modes.

**Example prompt:** “Add a warning state that works in both themes and meets contrast without hardcoded screen colors.”

**Do not use when:** use to invent a complete redesign during a single component fix or to override product-approved brand/asset fidelity rules.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- Tokens are semantic roles, not arbitrary screen-specific constants; components consume roles through the theme/design system.
- Light and dark variants remain legible and intentional; dynamic color behavior is preserved or explicitly disabled with a reason.
- Typography and spacing support localization, font scaling, and responsive layouts.
- New tokens are rare, named, documented, and reused before a local value is introduced.

## Inputs and preflight

- Read `themes.xml`, `values-night`, Compose theme files, shared UI components, and current screenshots/previews/tests.
- Inventory color roles, typography scale, spacing, shape, elevation, state layers, and semantic status colors.
- Check contrast and asset/icon constraints; distinguish brand-required exact colors from UI tokens.
- Identify affected states, dark/light behavior, dynamic color, large font, and narrow/wide layouts.

## Workflow

1. **Name the meaning:** choose a role such as surface, content, accent, warning, or disabled rather than a hue name tied to one screen.
2. **Define variants:** supply light/dark values and ensure contrast for text, icons, borders, and state layers. Keep disabled states perceivable without relying only on color.
3. **Consume centrally:** update the theme/token/component layer and replace local magic values in the affected code only.
4. **Check composition:** verify typography, spacing, shapes, ripple/focus/pressed states, and alignment with sibling screens.
5. **Document intentional exceptions:** exact-copy assets, platform surfaces, charts, or game data colors may have different rules; explain rather than silently bypassing tokens.

## Decision guide

| Value type | Location |
|---|---|
| App-wide semantic role | Theme/token definition |
| Reusable component state | Component token/variant |
| One-off geometry truly local | Local constant with reason |
| Remote/game data color | Validated data mapping with fallback |
| User-visible text | Strings resource, not token/code literal |

## Verification checklist

- Preview or exercise light/dark, dynamic-color policy, narrow/wide window, high font scale, pressed/disabled/error states.
- Check contrast and focus/selection visibility with the accessibility skill’s checks.
- Search changed composables for new hardcoded colors/dimens and verify intentional exceptions.
- Run relevant Compose/unit/lint tests and report visual checks that were not possible.

## Failure modes and recovery

- If a token change affects many screens unexpectedly, revert to a new scoped role or split the change.
- If contrast cannot be met with a brand color, add a compliant surface/text treatment rather than weakening text.
- If the theme source is split between XML and Compose, identify the bridge and avoid two conflicting truths.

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

- tokens/variants changed
- components/screens affected
- theme/accessibility states checked
- intentional exceptions
