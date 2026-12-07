---
name: dependency-and-gradle-management
description: "Changes Android/Gradle dependencies and build configuration through the existing wrapper and version catalog with compatibility, provenance, and rollback checks."
---

# Dependency and Gradle Management

## Purpose

Changes Android/Gradle dependencies and build configuration through the existing wrapper and version catalog with compatibility, provenance, and rollback checks. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when adding, removing, upgrading, downgrading, or configuring Gradle plugins, libraries, SDKs, repositories, or build tasks.
- Use when dependency resolution, configuration cache, variant, signing, or toolchain behavior changes.

**Example prompt:** “Upgrade one Compose dependency without changing the repository’s Kotlin, AGP, or release toolchain accidentally.”

**Do not use when:** use to make an opportunistic version sweep unrelated to the requested behavior or to add a repository because resolution is inconvenient.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- The committed wrapper, `gradle/libs.versions.toml`, repository restrictions, and module build files are inspected first.
- Versions are changed in the smallest compatible set with a reason, provenance, and rollback path.
- No dependency repository, plugin, or transitive license/security risk is accepted implicitly.
- Build, test, lint, release, and R8 behavior are verified for affected variants.

## Inputs and preflight

- Read `gradle/libs.versions.toml`, root/app Gradle files, `gradle.properties`, wrapper properties, settings repositories, and CI toolchain.
- Identify current Kotlin/Compose/AGP/Gradle/SDK compatibility and any constraints or duplicate declarations.
- Check direct consumers, APIs used, release/minified behavior, licenses, and known security advisories using allowed sources.
- Define target version, reason, expected API changes, lock/verification files, and tasks needed to prove compatibility.

## Workflow

1. **Resolve the graph:** change the version catalog or central declaration, not scattered literals. Inspect dependency insight/resolution output for conflicts and unexpected repositories.
2. **Migrate APIs deliberately:** compile against the new version, update behavior/tests, and retain compatibility only when the project’s public boundary needs it.
3. **Control repositories:** keep `FAIL_ON_PROJECT_REPOS` and repository content filters; never solve a missing artifact by adding an unreviewed source.
4. **Verify all relevant variants:** run unit tests, lint, debug assemble, and release assemble/bundle when shrink/signing/native behavior may change.
5. **Document and isolate:** record version/provenance and split a broad upgrade from feature work unless the user asked for a coordinated migration.

## Decision guide

| Situation | Action |
|---|---|
| One library API fix | Minimal catalog update + migration tests |
| Transitive conflict | Inspect graph; align root cause |
| Missing artifact | Verify coordinates/allowed repo; do not add random repo |
| Security update | Prioritize, test release/minified path |
| Toolchain upgrade | Separate plan with CI/SDK impact |

## Verification checklist

- Use the committed wrapper; run exact affected Gradle tasks and inspect dependency resolution failures/warnings.
- Run Python/asset checks too when build or generated datasets are involved.
- Verify debug and release/minified behavior, license/provenance, and no accidental lock/config churn.
- Report unverified external compatibility or unavailable runner tasks explicitly.

## Failure modes and recovery

- If a version requires a broad toolchain upgrade, stop and plan it separately.
- If resolution selects an unexpected repository/version, fail closed and inspect settings/catalog.
- If release/R8 behavior differs, keep the dependency change out of a feature PR until resolved.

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

- coordinates and versions changed
- compatibility/API impact
- tasks/variants run
- licenses/security and rollback notes
