---
name: private-repo-access
description: "Accesses private repository content only through authorized, minimally scoped channels and prevents private code/data from leaking into public artifacts or logs."
---

# Private Repository Access

## Purpose

Accesses private repository content only through authorized, minimally scoped channels and prevents private code/data from leaking into public artifacts or logs. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when reading or writing private repositories, private raw URLs, cross-repo release mirrors, or protected branches.
- Use when a private URL returns 404/403 or a workflow needs cross-repository permissions.

**Example prompt:** “Read the private dataset metadata through the approved connection without putting a token in the URL or copying private content into this repo.”

**Do not use when:** use to request credentials in chat, bypass a repository ACL, or infer private content from public mirrors.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- Repository, owner, ref, path, operation, and principal are verified before access.
- Tokens/credentials come from approved secure mechanisms, never command arguments, URLs, source, or logs.
- A private 404 is treated as ambiguous—authorization, path, revision, or resource must be distinguished safely.
- Private content remains separate unless explicit authorization permits a minimal derived/public artifact.

## Inputs and preflight

- Identify exact repo/ref/path and required operation; check local docs/workflows for the canonical access method.
- Inspect connector/GitHub availability and current branch/release permissions; do not invent IDs or tokens.
- Choose a non-sensitive metadata probe if access must be tested and define what response is sufficient.
- Plan redaction and data boundary before reading the response.

## Workflow

1. **Authenticate safely:** use `gh`/approved connector/CI secret mechanism with minimum scope; never put the token in a URL or shell history.
2. **Verify target:** confirm repository identity, ref, path, and authorization without dumping private response bodies.
3. **Read minimally:** retrieve only the needed file/metadata; avoid copying private source/data into public files, prompts, PRs, or logs.
4. **Handle denial:** do not brute force paths or use mirrors/proxies; ask the owner to connect access or provide a sanitized excerpt.
5. **Audit output:** inspect diff/artifacts for private names, URLs, payloads, and generated content before publishing.

## Decision guide

| Result | Interpretation |
|---|---|
| Authorized metadata response | Access path works |
| 401/403 | Permission/credential issue; stop safely |
| 404 private resource | Could be auth, path, ref, or absent |
| Public mirror | Not proof of private current state |
| Token in output | Exposed; revoke/rotate and stop |

## Verification checklist

- Only approved tools/credentials and minimum scopes were used.
- No token, private response, path, or identifier appears in logs/diff unless explicitly safe.
- Public output contains only authorized derived information.
- Access result and unresolved ambiguity are reported without revealing private content.

## Failure modes and recovery

- If GitHub authentication fails, ask the user to reconnect GitHub; never request a PAT/password/2FA in chat.
- If a secret is exposed, revoke/rotate first and follow incident cleanup.
- If authorization is not explicit, do not copy, summarize, or publish private content.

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

- target/access method
- operation and scope
- redaction/data-boundary check
- authorization blockers
