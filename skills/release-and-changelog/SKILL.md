---
name: release-and-changelog
description: "Produces accurate versioned release records from verified changes and artifacts without tagging, publishing, or claiming completion prematurely."
---

# Release and Changelog

## Purpose

Produces accurate versioned release records from verified changes and artifacts without tagging, publishing, or claiming completion prematurely. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when preparing a release, version bump, tag, changelog, release notes, draft/published release, or post-release record.
- Use when deciding whether a PR or dataset update belongs in a public release summary.

**Example prompt:** “Draft release notes for the verified APK/AAB and call out the test-signed limitation without publishing.”

**Do not use when:** use to create a tag/release or state that an artifact is published without explicit authorization and completed checks.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- Release notes reflect merged, user-visible, verified changes—not guesses or all commit titles.
- Version name/code, tag, source revision, artifacts, changelog, and hardening/signing status agree.
- Breaking changes, migrations, known limitations, attribution, and test-only artifacts are explicit.
- Draft, built, uploaded, published, and mirrored are distinct states.

## Inputs and preflight

- Read current versioning/release workflow, previous release/tag/changelog convention, docs/temp history, and PR/issue list available through authorized tools.
- Collect merged changes since the previous release and classify feature, fix, data, security, performance, docs, breaking, and internal changes.
- Verify candidate commit, required CI/hardening/assets, artifact metadata/checksum, signer, and release channel.
- Decide release scope and notes audience; do not publish from an unverified or test-key artifact.

## Workflow

1. **Assemble facts:** derive entries from merged changes and verification evidence; link or reference relevant PRs/issues without private data.
2. **Resolve version:** apply repository date/version policy, monotonic version code, and artifact build inputs; stop on ambiguity.
3. **Write notes:** lead with user impact, include data refresh/compatibility, limitations, permissions, migrations, and rollback/support guidance.
4. **Validate:** cross-check notes against diff, artifact package/version/signer, hardening report, and workflow run.
5. **Publish when authorized:** tag/create/update release and mirror only through the configured workflow; record exact status.

## Decision guide

| State | Report as |
|---|---|
| Local build | Candidate/unverified by runner |
| Runner green, no artifact | Verified checks, not released |
| Artifact built/test-signed | Testing only |
| Upload-key artifact | Release candidate pending publish |
| Release page/mirror confirmed | Published/mirrored |

## Verification checklist

- Notes cover all user-visible merged changes and omit unrelated/internal noise or secrets.
- Version/tag/source/artifact/signer/hardening data match.
- CI and release jobs are complete, not skipped/pending, with run references.
- Publication status is confirmed by the authorized tool, not inferred from a command attempt.

## Failure modes and recovery

- If the release workflow is partially successful, report each stage separately and do not call the release complete.
- If version or signer is ambiguous, stop before tagging/publishing.
- If a change is not user-visible or not verified, keep it out of “fixed” notes or label it accurately.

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

- release/version/source
- notes and included changes
- artifact/checks evidence
- draft/publish/mirror status
