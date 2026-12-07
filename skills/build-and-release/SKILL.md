---
name: build-and-release
description: "Builds and prepares Android artifacts through the repository’s Gradle and CI release process with controlled versioning, signing, provenance, and validation."
---

# Build and Release

## Purpose

Builds and prepares Android artifacts through the repository’s Gradle and CI release process with controlled versioning, signing, provenance, and validation. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use for Gradle variants, release APK/AAB, signing, version codes/names, artifact validation, store preparation, or release workflow changes.
- Use when a request could publish or distribute an artifact, even if the source change looks small.

**Example prompt:** “Prepare a release candidate and verify its variant, signer, version, hardening report, and notes.”

**Do not use when:** use for an ordinary debug-only code change unless the release variant or distribution behavior is affected.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- The committed wrapper, current variant configuration, and `.github/workflows/release.yml` are the source of truth.
- Real upload keys are CI secrets; the committed test key is never treated as publishable.
- Release artifacts are built and verified on the authorized runner before a release claim.
- Version, signer, source revision, mapping/hardening reports, and release notes are traceable to the same build.

## Inputs and preflight

- Read `docs/main/setup.md`, `docs/main/pipeline.md`, `docs/main/hardening.md`, `app/build.gradle.kts`, and release workflow sections that apply.
- Identify variant, application id, min/target/compile SDK, version code/name source, ABI filters, R8/resource shrinking, and signing inputs.
- Confirm whether the task is debug, test-signed release, or real upload-key release; never infer this from the filename alone.
- List required artifacts and gates: Python tests/assets, JVM tests, lint, assemble/bundle, hardening, release notes, and publish authorization.

## Workflow

1. **Freeze inputs:** resolve the commit, version, variant, signing mode, environment, and release channel. Do not change versioning or signing as a side effect.
2. **Run preflight:** use the exact wrapper and configured asset validators. Check dataset generation, manifests, resources, dependencies, and release-only code paths.
3. **Build on the runner:** run the workflow’s actual tasks; local builds may catch issues but do not replace runner proof. Do not print keystore contents or secrets.
4. **Inspect artifacts:** verify APK/AAB existence, package/application id, version code/name, signer certificate, minification, native libraries, hardening report, and mapping-file handling.
5. **Publish deliberately:** update notes/changelog, create a draft or release only with authorization, and record the source revision and artifact checksums/provenance.

## Decision guide

| Artifact/state | Meaning |
|---|---|
| Debug APK | Development/test only; not release evidence |
| Test-key release | Hardening/build exercise; never publish |
| Upload-key release | Candidate only after signer and CI gates pass |
| AAB without release verification | Not ready for distribution |
| Green build with skipped release gate | Not fully verified |

## Verification checklist

- Run the same Python, asset, Gradle test/lint/build, and hardening gates defined by the workflow.
- Inspect artifact metadata and signer identity without exposing secrets.
- Confirm version monotonicity, source commit, release notes, and artifacts agree.
- Report store/Play Console checks that cannot be performed from the repository as unverified.

## Failure modes and recovery

- If a release is test-signed, stop before publishing and state why.
- If signing inputs are missing, do not substitute a secret or claim a production artifact.
- If release-only R8/native/hardening checks fail, fix or stop; never disable the gate to create an artifact.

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

- variant/version/source revision
- artifact paths and metadata
- signer/hardening status
- runner jobs and publication status
