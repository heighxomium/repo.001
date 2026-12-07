---
name: localization-and-strings
description: "Keeps user-visible Android copy resource-backed, semantically named, plural-aware, locale-safe, and usable in RTL and long-text layouts."
---

# Localization and Strings

## Purpose

Keeps user-visible Android copy resource-backed, semantically named, plural-aware, locale-safe, and usable in RTL and long-text layouts. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when adding or changing user-visible text, labels, errors, content descriptions, dates, quantities, currencies, or locale behavior.
- Use when a layout breaks with translation, font scaling, RTL, plurals, or missing translations.

**Example prompt:** “Move the dataset refresh messages into strings.xml with retry text, plural counts, and RTL-safe layout.”

**Do not use when:** extract protocol keys, dataset ids, debug-only developer diagnostics, or immutable brand/API terms as ordinary translated UI copy.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- All user-visible copy comes from the project’s resources/formatting conventions; no hidden hardcoded fallback is left in code.
- Keys describe meaning and context, placeholders are typed/ordered safely, and plural rules use locale resources.
- Layout uses start/end and can expand for long translations, larger fonts, and RTL.
- Accessibility labels convey meaning and are localized independently from visual labels when needed.

## Inputs and preflight

- Read `app/src/main/res/values/strings.xml`, `values-night`, resource conventions, and affected composables/tests.
- Classify each literal as UI text, content description, developer log, protocol/data, brand, or test-only text.
- Identify quantities, placeholders, gender/plural/context, newline/markup, and max-length constraints.
- Check whether translations exist or the repository supports only a default locale; do not promise translations not supplied.

## Workflow

1. **Name the concept:** create stable semantic keys and comments/context for ambiguous terms; do not use visible English as an ID.
2. **Format safely:** use resource formatting/plurals and locale-aware date/number APIs; never concatenate translated fragments with grammar assumptions.
3. **Localize semantics:** add content descriptions, announcements, errors, and action labels with the right meaning; keep IDs/brand names separate.
4. **Harden layout:** use start/end, flexible width, wrapping/ellipsis only when acceptable, and avoid clipping important messages.
5. **Audit:** search changed code/resources for literals and test long strings, plural counts, RTL, large text, missing translation fallback, and screen reader output.

## Decision guide

| Literal | Treatment |
|---|---|
| User-visible text | `strings.xml`/plural resource |
| Accessibility description | Localized string with semantic context |
| Date/number/currency | Locale-aware formatter |
| Data id/JSON key/log category | Keep protocol/developer boundary |
| Brand name | Preserve official form unless policy says otherwise |

## Verification checklist

- Search code/resources for new hardcoded user-visible literals and review false positives intentionally.
- Test singular/zero/few/many quantities, long text, placeholders, RTL, font scale, and missing translation fallback.
- Check accessibility announcements and content descriptions are meaningful and not duplicated.
- Run Android lint/resource checks and report unprovided locale coverage honestly.

## Failure modes and recovery

- If a string needs grammar/context not supported by one resource, add explicit variants or redesign copy.
- If text is too long, fix layout/copy hierarchy rather than truncating a critical error.
- If a required translation is unavailable, use a clear default and record the missing locale; do not invent a translation.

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

- resources/keys changed
- formatting/plural/RTL decisions
- literal audit
- locale and accessibility tests
