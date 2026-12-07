---
name: image-asset-fidelity
description: "Preserves supplied image/icon pixels and metadata when exact fidelity is required and separates approved restyling from accidental transformation."
---

# Image Asset Fidelity

## Purpose

Preserves supplied image/icon pixels and metadata when exact fidelity is required and separates approved restyling from accidental transformation. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when adding, replacing, resizing, converting, comparing, or reviewing icons, portraits, logos, WebP/PNG/JPG assets, or visual references.
- Use when the user supplies an image and the request does not clearly say whether it may be restyled.

**Example prompt:** “Use this hero portrait exactly as supplied and wire it into the existing asset manifest.”

**Do not use when:** use AI redraw, smoothing, recoloring, lossy conversion, or padding changes for an exact-copy request.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- Exact-copy versus restyle is confirmed before editing; absence of an answer means preserve the original.
- Source pixels, dimensions, alpha, color profile, framing, and naming are not changed unintentionally.
- Asset ownership/license/provenance and generated-file rules are preserved.
- The consumer receives the correct path/scale/crop without modifying the canonical source.

## Inputs and preflight

- Locate the exact source file, manifest/consumer, target density/size, format, and existing asset conventions.
- Record dimensions, color mode, alpha, checksum, file size, and any required metadata before transformation.
- Check `docs/main/icons.md`, asset generator/validator, and license/provenance.
- Clarify requested change: exact copy, format-only conversion, crop/resize, or deliberate restyle.

## Workflow

1. **Freeze the source:** copy or reference the original and calculate a checksum. Never edit the only copy before the intended operation is agreed.
2. **Choose a lossless path:** preserve alpha and color where possible; avoid interpolation/resampling for exact assets and avoid lossy formats.
3. **Integrate narrowly:** update manifest/path references and density/adaptive wrappers without changing the canonical pixels.
4. **Compare:** use dimensions, checksum/pixel comparison, alpha/color checks, and visual inspection at the actual rendered size.
5. **Validate packaging:** confirm the asset is included once, loaded offline, has correct semantics, and is not replaced by a remote or generated fallback.

## Decision guide

| Request | Treatment |
|---|---|
| Exact copy | Byte/pixel preserve; only path integration |
| Lossless format conversion | Compare decoded pixels/alpha; document metadata change |
| Approved resize/crop | Record dimensions/filter/crop and compare output |
| Restyle | New derivative, preserve original, obtain approval |
| Unclear | Ask; do not transform |

## Verification checklist

- Source and output dimensions/alpha/pixels/metadata are compared at the requested fidelity.
- Manifest, resource path, density, and packaging validation pass.
- No AI redraw, smoothing, unapproved color correction, or accidental crop occurred.
- License/provenance and offline loading are documented.

## Failure modes and recovery

- If the source is missing or corrupt, stop and request it; do not recreate it from memory.
- If a tool changes pixels during an alleged exact copy, discard output and use a lossless path.
- If the asset is generated, update the generator/fixture instead of hand-editing generated output.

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

- source/output paths and checksums
- exact/restyle decision
- transformation metadata
- packaging and license evidence
