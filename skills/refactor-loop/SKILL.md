---
name: refactor-loop
description: Orchestrates a bounded repository refactor through scan, plan, implementation, independent correctness and quality reviews, verification, and an evidence-backed report.
---

# Refactor Loop

## Purpose

Run a deliberate refactoring loop for a broad cleanup, modernization, hardening, or quality sweep. The loop is an orchestrator: it chooses a reviewable batch, delegates domain decisions to the relevant skills, and refuses to call the batch complete until the planned gates have evidence. It is not a license to rewrite the repository or to fix every unrelated finding in one pass.

## When to use

- Use when the user explicitly asks for a repository sweep, refactor loop, cleanup batch, technical-debt pass, or broad hardening review.
- Use when the user sends `/scan` or the supported legacy alias `/skill --scan`, with optional scope/flags.
- Use when several domain skills must be coordinated across one reviewable batch rather than applied to a single isolated file.

**Example prompt:** `/scan navigation --plan-only`

**Do not use when:** the user asks for one small bug fix, one feature, a documentation-only edit, or a narrow question without a sweep/loop request.

## Command contract

Supported forms:

```text
/scan                         Whole repository, first PR-sized batch
/scan <scope>                 Scope by feature, folder, or subsystem
/scan --full                  Continue through all planned batches
/scan --plan-only             Scan and plan only; do not edit, commit, or publish
/scan --sweeps-only           Run two independent reviews on current branch state
/scan --help                  Show syntax; do not change files
/skill --scan ...             Supported legacy alias with the same flags
```

Parsing rules:

1. Match `/scan` or `/skill --scan` only at the beginning of the message. Do not infer a loop from “please refactor” unless the user explicitly asks for a broad loop.
2. `--help` wins over other flags and returns this syntax without changing files.
3. `--plan-only` stops after Scan and Plan. Ask for confirmation before implementation if the plan is consequential.
4. `--sweeps-only` does not repair findings; it reports failures against the current branch state.
5. `--full` processes one bounded batch at a time and stops on a failed gate, authorization boundary, or maximum-attempt limit.
6. Remaining words are the scope. If a non-empty scope does not identify a folder/feature/subsystem after inspection, ask one focused question rather than guessing.
7. Acknowledge the selected scope and phases in one line, then keep progress reports evidence-based and compact.

## Scope and authorization

- Work only on the current authorized branch supplied by the session. Never switch, rename, create, or push another branch to satisfy a generic refactor convention.
- Do not commit, push, open/edit/merge/close a PR, create an issue, or publish a release unless the user or repository workflow has authorized that operation. Planning and code changes can be reported without publishing.
- Preserve pre-existing user changes. If the requested batch overlaps an uncommitted change, inspect and ask before overwriting it.
- A “batch” is a small, reviewable unit with one goal, bounded files, explicit non-goals, tests, and rollback. A full-repository scan can yield many batches; it is not one permission to change everything.

## Operating context

Use the repository’s actual current boundaries:

- `docs/main/` is current-build truth; `docs/temp/` is history/plans/backlog.
- Android source/resources/assets are under `app/src/`; Python producers, validators, and tests are under `scripts/`.
- The current app uses Compose, existing state/navigation boundaries, `DatasetStore`, `GameData`, `SharedPreferences`, and current JSON readers. Do not impose Room, DataStore, DI, or a new networking architecture without a specific plan and evidence.
- `.github/workflows/release.yml` defines CI/release gates. Local commands provide fast feedback; a completed green runner check is required for claims that CI/build/release passes.
- Never fetch outside the available allowlist, never put credentials in code/URLs/logs, and never invent inaccessible file contents or runner results.

## Gates and invariants

A successful implementation batch must satisfy all applicable gates:

1. **Scope gate:** the changed files and behavior stay inside the approved batch.
2. **Correctness/security sweep:** an independent review finds no blocker or unverified introduced correctness, data, privacy, secret, navigation, or release issue.
3. **Quality sweep:** a separate independent review finds no introduced test, lint, UI, accessibility, performance, localization, documentation, or maintainability issue relevant to the batch.
4. **Verification gate:** applicable local/runner tests, validators, lint, and build checks complete successfully for the changed revision.
5. **Reporting gate:** evidence, limitations, rollback, and deferred findings are recorded accurately.

A skipped check is not a pass. A clean sweep is not a green build. A green build does not prove requirements the workflow did not execute.

## Delegation map

Load only the supporting skills that materially apply; do not load the entire catalog for every batch.

| Phase | Typical supporting skills |
|---|---|
| Discover | `repo-operations`, `repo-directory-tree-maintainability`, `docs-management`, `allowlist-aware-web-access` |
| Plan | `brainstorming-and-planning`, `issues-and-tasks`, `branch-and-pr-flow`, `skill-authoring-and-maintenance` |
| Implement | `kotlin-android-architecture`, `jetpack-compose-ui`, `state-management`, `data-modeling-and-json`, `networking-and-offline-data`, `local-storage-room-datastore`, `error-handling-and-user-feedback`, `security-hardening`, `refactoring-and-migration`, `iterative-micro-edits` as applicable |
| Apply/review | `agent-editing-discipline`, `dependency-and-gradle-management`, `design-system-and-theming`, `localization-and-strings`, `image-asset-fidelity` |
| Sweep | `secrets-and-private-data-access`, `ci-secrets-and-tokens`, `testing`, `code-style-lint-detekt`, `performance-and-accessibility`, `analytics-crash-and-privacy`, `debugging-and-logging`, `docs-management` |
| CI/release | `runner-and-ci`, `build-and-release`, `release-and-changelog`, `branch-and-pr-flow` |

If two skills conflict, use the stricter safety/compatibility rule and record the decision in the plan. Do not add a secondary skill that only repeats the primary one.

## Phase 0: Preflight

Before scanning:

1. Confirm the command, scope, flags, current branch, base, and working-tree status.
2. List the repository and verify that the intended scope exists. Read current docs and workflow rules for that scope.
3. Confirm available tools/hosts and the runner/CI evidence needed. Do not start an external fetch merely because a plan mentions it.
4. Record pre-existing modifications, untracked files, and generated-output ownership.
5. If scope is large, state that the first loop will handle one batch and list the likely remaining areas.

If preflight cannot establish a safe scope, stop and ask one question. Do not manufacture a “whole repo” plan to avoid clarification.

## Phase 1: Scan — find, do not fix

Scan the approved scope without editing it. Use exact paths and evidence.

Review as applicable:

- architecture and ownership: UI/state/data/platform boundaries, lifecycle, threading, duplicate sources of truth;
- data: schemas, producers, validators, cache/generation install, absent/malformed/legacy behavior;
- navigation and UI: card/route/detail mapping, loading/empty/error states, semantics, theme, localization, responsive behavior;
- security/privacy: secrets, private URLs/data, permissions, exported components, logging, signing, R8/native/integrity boundaries;
- performance: startup, blocking work, recomposition, list keys, images, cache/memory, background work;
- tests/tooling: meaningful regression coverage, fixtures, test discovery, lint/detekt/Android Lint, workflow coverage;
- docs/tree: current docs match code, generated paths have producers, links/commands/allowlists are current;
- dependencies/release: catalog, wrapper, variants, versioning, signer, release-only behavior.

Each finding must include:

| Field | Required evidence |
|---|---|
| ID/severity | Stable ID; blocker/major/minor with reason |
| Path/context | Repository path plus symbol/line or exact asset/schema key |
| Rule/impact | Skill/invariant violated and user/maintenance impact |
| Reproduction | Test, search, fixture, command output, or direct code evidence |
| Recommendation | Smallest safe correction, not an unbounded rewrite |
| Scope | This batch, next batch, or informational |

Never fix during Scan. Do not report “looks messy” without a path and impact. Note files not scanned and why.

## Phase 2: Plan — choose one batch

Turn findings into one bounded plan:

- **Goal:** one user/maintainer outcome.
- **In scope:** finding IDs, paths, behavior, and generated outputs.
- **Out of scope:** tempting adjacent cleanup and why it is deferred.
- **Steps:** ordered edits with owner/boundary and verification after each meaningful step.
- **Risks:** data loss, navigation, lifecycle, release, privacy, migration, compatibility, and performance risks.
- **Rollback:** commit/file/generation reversal and any data/backward-compatibility action.
- **Checks:** focused tests, validators, lint, build, device/preview, and runner jobs.
- **Authorization:** whether committing, PR, issue, or publication is permitted.

Prefer behavior-preserving refactoring. If behavior must change, state old/new behavior and obtain the required decision before editing. For generated data, plan producer → fixture → validator → consumer → docs together.

A plan-only response includes findings, one proposed batch, acceptance criteria, and deferred batches. It does not edit or publish.

## Phase 3: Implement — small, reversible steps

1. Apply the domain skill for each file/boundary. Keep source, generated output, docs, and tests synchronized.
2. Preserve behavior unless the plan explicitly changes it. Use adapters/migrations for public or persisted contracts.
3. Keep user-visible strings localized, theme values tokenized, images fidelity-safe, network work bounded, and errors actionable where those concerns apply.
4. After each meaningful step, inspect the changed files and run the narrowest check. Do not wait until the end to discover a path or syntax error.
5. Do not add dependencies, broad suppressions, workflows, secrets, or server infrastructure as an unplanned side effect.

If the implementation reveals a blocker outside the batch that the change introduced, fix it in the loop. If it is pre-existing and unrelated, record it for a future batch.

## Phase 4: Apply and review the diff

Before any commit or PR operation:

- inspect `git status`, `git diff --stat`, full diff, rename detection, and `git diff --check`;
- search for stale paths, old schema keys, debug logs, secrets, private URLs, TODOs introduced by the batch, and untracked outputs;
- verify generated files came from the named producer and binary assets did not change accidentally;
- run the focused tests/validators and record their exact status;
- ensure docs/tree/CI allowlists match the new paths;
- create atomic commits only if authorized, with one logical change per commit.

Do not claim the batch is complete at this phase; the two independent sweeps and applicable runner gates remain.

## Phase 5: Safety Sweep One — correctness and security

Start from the applied branch state and review independently; do not copy Scan or another sweep’s findings. Check:

- buildable references, imports, resources, routes, package paths, generated outputs, and migration ordering;
- state ownership, cancellation, lifecycle/recreation, races, duplicate effects, and invalid/null inputs;
- JSON/schema validation, cache/generation atomicity, last-known-good fallback, offline behavior, and sync/idempotency if touched;
- every changed card/route/detail path and back behavior if navigation is touched;
- errors/retry/cancellation and user data preservation;
- secrets/private content, CI permissions, logs/PII, permissions/exported components, signing/R8/native behavior, and dependency risk;
- license/provenance and current docs for changed behavior.

Pass means zero introduced blockers or unverified high-risk behavior. Any finding stops the loop: add it to Plan, fix it, then rerun Sweep One and later Sweep Two from the new state.

## Phase 6: Safety Sweep Two — quality and consistency

Start again with fresh questions, independent of Sweep One. Check:

- UI hierarchy, loading/empty/error/recovery, theme tokens, localization/plurals/RTL, semantics, touch targets, font scale, and long content;
- recomposition/list/image/memory/startup/background-work implications;
- meaningful tests for changed state/data/navigation/assets and flaky/sleep-based tests;
- Kotlin/Python formatting, detekt/ktlint/Android Lint/Ruff, warnings, generated/build output, and repository tree;
- docs links/commands/source truth, changelog/release impact, and skill guidance if the change exposed stale instructions.

Pass means zero introduced issues within the batch. Any finding restarts at Plan, then requires both sweeps again.

## Phase 7: Runner and publication gates

Run or observe the configured workflow for the exact changed revision. For this repository, the relevant CI path commonly includes:

```text
ruff check scripts
python3 -m unittest discover -s scripts/tests -p 'test_*.py'
python3 scripts/validate_assets.py
./gradlew --no-daemon :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Release changes additionally require the workflow’s release build/hardening/signer checks, including `:app:assembleRelease` and `:app:bundleRelease` where applicable. Use the workflow as the source of truth; do not assume a local command covers all release gates.

- Watch checks to terminal state and read relevant logs/artifacts.
- Distinguish green, failed, skipped, cancelled, timed out, queued, and unavailable.
- If CI fails, record task/log evidence, fix the cause, rerun both sweeps, and watch the new revision.
- Open/update a PR, issue, commit, or release only when authorized. Never merge/close or publish as an automatic loop step.
- A PR description must state scope, files, findings, tests, sweep verdicts, runner status, limitations, risks, and rollback without secrets.

## Verification checklist

- [ ] Scope and authorization are confirmed for the exact current branch.
- [ ] Findings have path-level evidence and one bounded batch has explicit acceptance criteria.
- [ ] Implementation, generated outputs, docs, and tests are synchronized.
- [ ] Correctness/security Sweep One is independently clean.
- [ ] Quality/consistency Sweep Two is independently clean.
- [ ] Applicable runner checks complete green for the exact revision; skipped/unavailable checks are reported.
- [ ] Rollback, deferred work, and publication status are explicit.

## Phase 8: Report

Report success only when the scope gate, both sweeps, and applicable runner checks are complete and green. Include:

- scope/files scanned and files changed;
- findings fixed by ID and deferred findings/batches;
- key design/migration decisions and non-goals;
- Sweep One and Sweep Two verdicts with date/scope/evidence;
- exact runner run/job/task/revision and any skipped/unavailable checks;
- tests/assets/docs/release impact;
- branch/commit/PR/issue status only if actually performed;
- rollback and remaining risk.

If a gate failed, report the failure and next action instead of a success summary.

## Failure modes and recovery

- Default to one batch and at most three implementation attempts for that batch. Do not loop silently.
- If the same failure persists, stop, show evidence, and ask for direction or split the batch smaller.
- If a sweep finds an unrelated pre-existing issue, defer it; if the batch introduced it, fix it now.
- If a secret is exposed, stop normal work, rotate/revoke through the authorized process, remove it from current outputs/history as permitted, and rerun security review.
- If data migration/installation is unsafe, keep the previous active generation, restore the last safe commit/state, and do not publish.
- If access/allowlist/runner is unavailable, report exactly what remains unverified; never substitute a guessed result.

## Compact loop checklist

- [ ] Command/scope/authorization/current branch confirmed.
- [ ] Scan completed without edits and all findings have evidence.
- [ ] One batch plan has scope in/out, risks, rollback, and acceptance checks.
- [ ] Implementation is narrow, synchronized, and incrementally verified.
- [ ] Full diff/status/secret/generated/path review is clean.
- [ ] Sweep One is independently clean.
- [ ] Sweep Two is independently clean.
- [ ] Applicable runner checks are complete and green for the exact revision.
- [ ] Publication/commit/PR actions were authorized and accurately reported.

## Do not do

- Do not turn a scan into an unbounded rewrite or silently expand the selected batch.
- Do not reuse one sweep’s findings as proof for the independent second sweep.
- Do not claim green CI from local output, a skipped job, a queued run, or a partial release.
- Do not switch branches, publish, merge, close, or request credentials outside the session’s authorization and repository policy.
