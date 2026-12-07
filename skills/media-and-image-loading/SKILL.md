---
name: media-and-image-loading
description: "Loads bundled and remote imagery efficiently and accessibly with correct caching, sizing, placeholders, failures, and offline behavior."
---

# Media and Image Loading

## Purpose

Loads bundled and remote imagery efficiently and accessibly with correct caching, sizing, placeholders, failures, and offline behavior. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when adding or changing Coil/image loading, portraits, icons, WebP/PNG/JPG resources, caching, placeholders, adaptive icons, or image semantics.
- Use when images are slow, oversized, blurry, missing offline, or inaccessible.

**Example prompt:** “Load a hero portrait from the bundled asset with a bounded request, placeholder, error state, and correct content description.”

**Do not use when:** use to alter supplied pixels; exact-copy changes follow the image-fidelity skill.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- The source (bundled, generated, remote, user-selected) and offline/freshness policy are explicit.
- Requests are sized to display bounds, bounded/cancelled with lifecycle, and cached according to privacy/space requirements.
- Loading, missing, failure, transparency, crop, and aspect-ratio behavior are intentional.
- Decorative images have null semantics; meaningful images have localized descriptions.

## Inputs and preflight

- Inspect existing Coil/model loaders, asset paths/manifests, image sizes, cache policy, network policy, and UI components.
- Determine display dimensions/density, crop/content scale, alpha, format, and whether exact pixels must be preserved.
- Check bundled/offline fallback and whether remote URLs are trusted/allowlisted; never expose private URLs.
- Identify memory/scrolling/accessibility impact and tests for missing assets.

## Workflow

1. **Choose source and request:** use resource IDs/verified asset paths for bundled images; use the existing loader for remote images with explicit timeouts/cache keys and no arbitrary URL construction.
2. **Size and transform:** request target dimensions, use stable keys, preserve aspect/alpha, and choose crop/fit deliberately; avoid full-resolution decode in lists.
3. **Render states:** show meaningful placeholder/error/empty behavior without layout jumps, and preserve an offline bundled fallback where the product requires it.
4. **Manage lifecycle/cache:** cancel requests when items leave composition, avoid unbounded memory/disk cache, and prevent stale/private data leakage.
5. **Validate:** compare exact assets when required, exercise slow/failure/offline/density states, and inspect semantics at the rendered size.

## Decision guide

| Source | Policy |
|---|---|
| Bundled WebP/resource | Offline, packaged, cache optional |
| Trusted remote | Existing loader + bounded cache/fallback |
| User/private image | Explicit privacy/retention; do not log/share |
| Icon/brand asset | Fidelity/license rules first |
| Missing image | Stable placeholder + semantic state |

## Verification checklist

- Test cache hit/miss, slow/failure/offline, cancellation, list scrolling, density, transparency, and long lists.
- Verify request size and memory behavior are reasonable for the actual display.
- Check content descriptions/decorative semantics and placeholder/error accessibility.
- Confirm no remote imagery is introduced where current app/docs require bundled offline assets.

## Failure modes and recovery

- If a URL is blocked/untrusted, use the bundled path or ask for approved access; do not proxy around it.
- If a transformation changes exact-copy pixels, preserve the source and separate the derivative.
- If images cause OOM/jank, measure decode/cache/list behavior before lowering quality blindly.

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

- source/cache/request policy
- states and transformations
- performance/accessibility checks
- offline/fidelity evidence
