---
name: allowlist-aware-web-access
description: "Selects trustworthy local and allowlisted sources and handles blocked network access without bypasses, fabricated content, or false verification."
---

# Allowlist-Aware Web Access

## Purpose

Selects trustworthy local and allowlisted sources and handles blocked network access without bypasses, fabricated content, or false verification. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use whenever a task needs documentation, an API response, a dependency artifact, a private resource, or any other network fetch.
- Use when a tool, runner, or browser reports an unreachable or blocked host.

**Example prompt:** “Check the upstream schema and update the parser if the endpoint is compatible.”

**Do not use when:** use to justify bypassing a network policy or to treat search snippets as authoritative source material.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- The host and access method are checked before a request; a URL is not assumed reachable.
- In-repo source, committed fixtures, authorized GitHub content, and runner logs are preferred over external pages.
- Blocked or ambiguous content is labeled unverified and never filled in from memory.
- Credentials are never placed in URLs, queries, prompts, logs, or committed files.

## Inputs and preflight

- Parse the exact host, path, ref, data needed, and whether the content is public or private.
- Check repository docs, lockfiles, fixtures, tests, and scripts for an existing source of truth.
- Confirm the available allowlist and tool scope; do not probe alternate domains, proxies, mirrors, or redirects to evade it.
- Decide what minimum evidence is needed to continue safely without the fetch.

## Workflow

1. **Prefer local evidence:** read current docs, tests, captured fixtures, lockfiles, and producer code. Identify the age and provenance of each source.
2. **Use an allowed source:** request only the needed resource, follow documented redirects only when the destination remains allowed, and avoid sending user or repository content in the request.
3. **Validate the response:** check status, content type, revision, schema, and integrity before using it. A successful HTTP response is not proof that the content is correct.
4. **Handle denial:** stop at the boundary. Ask for pasted content or an approved allowlist change, or proceed with clearly marked assumptions and independent local work.
5. **Record provenance:** note the source, ref/date, access result, and which claims remain unverified.

## Decision guide

| Need | Preferred evidence | Fallback |
|---|---|---|
| Current repository behavior | Source + tests + `docs/main/` | Runner logs |
| Dependency version | Version catalog + lock/Gradle resolution | Authorized registry/repo |
| Dataset shape | Bundled fixture + validator + producer | Pasted approved payload |
| Private content | Authorized client with scoped secret | Ask user for sanitized excerpt |
| Blocked page | In-repo equivalent | Stop and report limitation |

## Verification checklist

- The host, revision, and response provenance are recorded.
- No request contained a secret, private source content, or unnecessary user data.
- Claims based on a blocked source are explicitly marked unverified.
- Any downloaded schema or fixture is validated before it influences code or generated assets.

## Failure modes and recovery

- On a timeout, retry only through the approved tool and only as permitted; do not loop indefinitely.
- On a 401/403/404, distinguish auth masking from a wrong path without exposing credentials.
- On unexpected content or redirect, discard it and use a local fixture or ask for an approved source.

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

- sources attempted and access result
- local sources used
- claims verified versus unverified
- next access needed
