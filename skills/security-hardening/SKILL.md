---
name: security-hardening
description: "Reduces realistic Android and CI attack surfaces through least privilege, secure data flow, validated inputs, safe release shrinking, and evidence-based hardening."
---

# Security Hardening

## Purpose

Reduces realistic Android and CI attack surfaces through least privilege, secure data flow, validated inputs, safe release shrinking, and evidence-based hardening. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use for security reviews, R8/ProGuard, manifest/permissions, transport/authentication, integrity checks, dependency risk, logging, release hardening, or threat modeling.
- Use when a proposed fix relies on obscurity, client-side secrets, DNS, or an untested “security” toggle.

**Example prompt:** “Harden the release path while keeping serialization and native integrity checks functional and verifiable.”

**Do not use when:** promise absolute protection, add obfuscation without threat/behavior tests, or deploy a reverse proxy without an actual server policy/deployment.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- Threat, trust boundary, asset, attacker capability, mitigation, residual risk, and verification are explicit.
- Client secrecy is never a control for credentials or server authorization; least privilege and input validation are.
- R8/ProGuard rules are narrow and evidence-based; mapping files are protected and release behavior is tested.
- Security changes fail closed only where safe and preserve availability/data recovery where required.

## Inputs and preflight

- Read `docs/main/hardening.md`/`setup.md`, manifest, Gradle/R8 rules, native sentinel/security code, workflows, dependency catalog, and logs.
- Inventory exported components, permissions, network/data boundaries, signing variants, secrets, serialization/reflection, and failure behavior.
- Prioritize threat likelihood/impact; distinguish test key/report-only behavior from pinned production signer policy.
- Define adversarial tests and release artifacts needed to prove each mitigation.

## Workflow

1. **Model threat:** state protected asset, trust boundary, attacker, capability, consequence, and acceptable residual risk.
2. **Reduce exposure:** remove secrets/private data, minimize permissions/components, validate input/schema, enforce HTTPS/authz, redact logs, and update vulnerable dependencies.
3. **Harden release:** enable minification/shrinking as configured, add only necessary keep rules, preserve mapping securely, verify signer/native/integrity lanes, and do not disable checks for convenience.
4. **Test failure modes:** tampered/re-signed/renamed package as applicable, malformed input, unauthorized access, offline, key/config absence, and R8/serialization startup.
5. **Document residuals:** record what hardening detects/prevents, what it cannot, deployment assumptions, incident/rollback plan, and owner.

## Decision guide

| Control | Use when | Limitation |
|---|---|---|
| R8/shrinking | Reduce reverse-engineering/size | Does not hide secrets |
| TLS/authz/input validation | Protect data flow | Needs trusted endpoint/policy |
| Native check | Raise tamper signal | Client code remains inspectable |
| Reverse proxy | Server TLS/routing/access policy | Requires maintained deployment |
| Obscurity/DNS | None as security boundary | Public/defeatable |

## Verification checklist

- Run release assemble/bundle and hardening tooling; inspect signer/package/native/R8 behavior.
- Exercise auth, malformed input, logging redaction, permission, offline, and rollback paths relevant to the change.
- Review dependencies/permissions/workflow scopes and verify no secret/private data enters artifacts.
- State residual risk and untested platform/deployment assumptions.

## Failure modes and recovery

- If a hardening gate fails, fix the mechanism or stop; never make the gate non-fatal just to publish.
- If a keep rule is broad, narrow it using a failing release test and document why reflection/serialization needs it.
- If a control depends on unavailable server infrastructure, report it as a recommendation, not an applied mitigation.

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

- threat/control map
- files/config/artifacts changed
- adversarial/release checks
- residual risk and rollback
