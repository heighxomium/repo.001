---
name: license-and-code-protection
description: "Keeps licensing, attribution, forkability, and client-side protection claims accurate without treating obfuscation or hidden endpoints as legal or technical secrecy."
---

# License and Code Protection

## Purpose

Keeps licensing, attribution, forkability, and client-side protection claims accurate without treating obfuscation or hidden endpoints as legal or technical secrecy. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when adding third-party code/assets, changing license/notice files, discussing reuse/forking, or preparing a distributable artifact.
- Use when a request asks to prevent copying, hide source, protect client secrets, or use obfuscation as a policy substitute.

**Example prompt:** “Add a dependency and preserve its license notice while explaining what R8 can and cannot protect.”

**Do not use when:** provide legal advice or invent license permissions; escalate material licensing decisions to the project owner/counsel.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- License text, attribution, provenance, and source obligations are preserved and reviewable.
- A repository’s license/policy is not silently changed by a code or asset import.
- Client-delivered code, resources, keys, URLs, and obfuscated strings are treated as observable.
- Protection claims distinguish technical friction, access control, and legal restrictions.

## Inputs and preflight

- Read existing LICENSE/NOTICE/docs, dependency metadata, asset provenance, and release packaging rules.
- Identify exact license/version/source for each imported code or asset and whether modifications/redistribution trigger obligations.
- Separate public repository copying/forking, reuse in another project, private content, and app runtime extraction.
- Define required notices, source offer, attribution, exclusions, and owner approval before shipping.

## Workflow

1. **Inventory provenance:** record component, version/revision, author/source, license, modifications, and distribution channel. Do not copy unknown assets/code.
2. **Preserve notices:** add or update repository notices and packaged attribution according to the license; keep generated files traceable.
3. **Set honest boundaries:** use server-side authorization for secrets/content access, CI secrets for automation, and R8 only as optimization/obfuscation—not secrecy.
4. **Review release:** inspect APK/AAB resources, dependencies, licenses, URLs, and public strings for accidental private material or contradictory claims.
5. **Document decisions:** record unresolved legal review and use a formal license/policy change process instead of embedding restrictions in code.

## Decision guide

| Goal | Appropriate control |
|---|---|
| Restrict reuse | License/policy and enforcement process |
| Protect server data | AuthN/AuthZ at trusted backend |
| Reduce reverse-engineering ease | R8, without secret claims |
| Protect CI credentials | Secret store/least privilege |
| Hide hostname | Not a valid security control |

## Verification checklist

- All third-party code/assets have recorded license/provenance and required notices.
- Release artifacts contain no credentials/private content and protection statements match reality.
- R8/minification tests prove behavior only; no one claims it makes client secrets safe.
- Material license uncertainty is reported for owner/legal review before distribution.

## Failure modes and recovery

- If provenance/license is unknown, do not ship the material until resolved or replaced.
- If a client secret is present, remove it and rotate it; obfuscation is not remediation.
- If a user asks for legal certainty, provide the factual inventory and ask qualified counsel/owner.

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

- provenance/license inventory
- notice/package changes
- technical versus legal controls
- open approval/legal questions
