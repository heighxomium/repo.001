---
name: ci-secrets-and-tokens
description: "Designs least-privilege CI credentials with safe injection, redaction, rotation, and artifact hygiene."
---

# CI Secrets and Tokens

## Purpose

Designs least-privilege CI credentials with safe injection, redaction, rotation, and artifact hygiene. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when adding or changing GitHub Actions permissions, secrets, tokens, keystores, deploy credentials, or external repository writes.
- Use when a credential may have appeared in source, history, command output, artifacts, or a pull request.

**Example prompt:** “Allow the workflow to mirror a release without exposing the token or granting repository-wide write access.”

**Do not use when:** use to ask the user to paste a token, or to decide business ownership of a credential without the authorized maintainer.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- Credentials enter through the platform secret store or short-lived identity, never source or a committed URL.
- Permissions are least-privilege, job-scoped, event-aware, and denied by default.
- Secrets do not appear in command arguments, logs, PR output, artifacts, caches, or error messages.
- Suspected exposure triggers revocation/rotation before cleanup and an auditable incident path.

## Inputs and preflight

- Map each job, trigger, environment, secret, API operation, repository, and required permission.
- Inspect workflow `permissions`, fork/PR behavior, environment protections, action pinning, and shell quoting.
- Check whether the operation can use `GITHUB_TOKEN` or OIDC instead of a long-lived PAT.
- Define failure behavior when a secret is absent; a missing secret must fail safely, not use a public fallback with write access.

## Workflow

1. **Minimize authority:** grant only required scopes, repository, branch, API verbs, and duration. Separate read-only, mirror, signing, and release identities.
2. **Inject safely:** use `secrets.*`/environment variables or approved files with restrictive permissions; avoid interpolation into `run:` strings and URLs.
3. **Protect logs/artifacts:** disable shell tracing, avoid echoing values, scrub error output, and exclude keystores, env files, and generated reports containing credentials.
4. **Handle events:** treat fork PRs, manual dispatch, push, and release differently; untrusted code must not receive write secrets.
5. **Rotate and audit:** on exposure, revoke/rotate first, identify uses and artifacts, clean history only through approved procedure, and document impact without reproducing the secret.

## Decision guide

| Need | Preferred control |
|---|---|
| GitHub API in same repo | Minimal `GITHUB_TOKEN` permissions |
| Cloud workload | OIDC short-lived identity |
| Cross-repo write | Scoped secret with protected environment |
| Release signing | Protected secret/file + restricted job |
| User-provided token | Secure app/connector flow, never chat |

## Verification checklist

- Workflow permissions and secret references are reviewed line by line.
- A safe negative test proves missing/denied credentials fail without leaking values.
- Logs, artifacts, caches, URLs, and PR annotations contain no secret material.
- Rotation/revocation steps and owners are recorded for every long-lived credential.

## Failure modes and recovery

- If a value appears in output, stop using it, revoke/rotate it, and treat it as exposed even if masked.
- If a third-party action needs excessive permissions, replace or isolate it rather than widening the token.
- If fork behavior is unsafe, gate the job or use a trusted workflow boundary.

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

- credential inventory and scopes
- workflow/event boundary
- redaction/artifact checks
- rotation status and blockers
