---
name: secrets-and-private-data-access
description: "Prevents credentials and private data from entering source, logs, artifacts, clients, or public outputs and routes privileged access through trusted boundaries."
---

# Secrets and Private Data Access

## Purpose

Prevents credentials and private data from entering source, logs, artifacts, clients, or public outputs and routes privileged access through trusted boundaries. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when handling tokens, keystores, private URLs/data, authentication, client/server boundaries, release signing, or suspected leakage.
- Use when a feature requests a credential in an Android app or proposes hiding access through DNS/obfuscation.

**Example prompt:** “Move the protected dataset fetch behind an authorized boundary and audit the APK/logs for secrets.”

**Do not use when:** use to request credentials from the user or to treat a private hostname, obfuscated string, or APK resource as confidential.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- Anything shipped to the client—code, resources, URLs, models, strings, and obfuscated bytes—is public to an attacker.
- Privileged calls use a trusted backend/CI boundary with least privilege, short-lived/scoped credentials, and authorization.
- Secrets/private payloads are absent from source, history, logs, crashes, artifacts, caches, PRs, and docs.
- Suspected exposure is handled as exposure: revoke/rotate, contain, assess, then clean up.

## Inputs and preflight

- Trace who holds each credential, where the request originates, endpoint trust, data sensitivity, and authorization decision.
- Search source/history/config/build outputs/logs for secret patterns, private URLs, keystore/password files, and raw payloads without printing matches.
- Read setup/hardening/pipeline docs and CI secret definitions; distinguish public test keys from real upload keys.
- Define redacted negative tests and the safe replacement boundary before editing.

## Workflow

1. **Classify:** credential, identifier, public configuration, private data, or derived public output; define owner, scope, lifetime, and rotation.
2. **Move trust:** put authorization and protected data access server-side/CI-side where possible; authenticate and authorize each operation.
3. **Inject safely:** use secret stores/environment/protected files with minimal permissions; never interpolate secrets into URLs/args/logs or embed them in `BuildConfig`.
4. **Audit client/output:** inspect APK resources, generated assets, logs, crash breadcrumbs, docs, history, and PR text. DNS does not hide a hostname.
5. **Recover exposure:** stop use, rotate/revoke, remove from current tree/history through approved process, invalidate artifacts, and document impact without repeating the value.

## Decision guide

| Proposed protection | Reality |
|---|---|
| Obfuscate client key | Extractable; not secret |
| Hide endpoint via DNS | Hostname still public |
| Private raw URL without auth | May 404; not access |
| CI secret store | Appropriate for automation |
| Backend auth/authorization | Appropriate trust boundary |

## Verification checklist

- Static/source/history/artifact/log audit finds no secret or private payload.
- Authorized and unauthorized paths are tested without printing credentials.
- Client contains only public config; server/CI enforces privilege.
- Rotation/incident status is recorded if any exposure was suspected.

## Failure modes and recovery

- If a real secret is in the tree, do not merely delete the line—rotate/revoke and assess history/artifacts.
- If access requires a token, use approved connector/CI/GitHub auth; never ask for the token in chat.
- If private data cannot be verified, stop and ask for sanitized content/authorization.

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

- data-flow/threat boundary
- findings and containment
- replacement access path
- audit/rotation evidence
