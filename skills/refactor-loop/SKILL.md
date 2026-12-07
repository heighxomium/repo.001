---
name: refactor-loop
user: Heighxomium
repo: repo.cdn
location: ./skills/refactor-loop/SKILL.md
description: >-
  Scan, plan, fix, and apply refactoring via /rs -s. Orchestrator loop with two safety sweeps and CI gate.
---

# Skill: refactor-loop

## Description
Activated by the `/rs -s` command. Scan, plan, fix, and apply refactoring to the whole repository in a closed, auditable loop. Uses recommended refactoring only. After applying, runs two separate, independent safety codebase sweeps. Both sweeps must find zero issues. If either sweep finds an issue, or CI fails, restart the loop from Plan. Only report a summary when both sweeps are clean and CI is green. This skill is an orchestrator. It maximizes use of all other skills. It does not replace them.

## Activation - /rs -s command

This skill activates ONLY when sender passes flag `-s` from `/rs -s`. No other command triggers this skill. Flags are parsed by repo-skill, not by task text.

Trigger:
- Sender passes flag `-s` from `/rs -s`
    - Examples: `/rs -s`, `/rs -s knowledge base`, `/rs -s full`, `/rs -s navigation`, `/rs -s help`, `/rs -c -s refactor navigation` (compact scan)

Do NOT activate this skill for normal chat, for a single bug fix, or for a new feature unless sender passes `-s` from `/rs -s`.

### Command syntax

- `/rs -s` - Scan the whole repository, then run the full loop for the first PR-sized batch. Report remaining batches as follow-up.
- `/rs -s <scope>` - Scan only that scope, then run the full loop for that scope. Scope can be a feature, folder, or area. Examples: `/rs -s knowledge base`, `/rs -s navigation`, `/rs -s data layer`, `/rs -s UI`.
- `/rs -s full` - Scan the whole repository and run loops for all batches, one PR per batch, until all batches are clean. Stop and report if max attempts are hit. Also accept `/rs -s --full` as same.
- `/rs -s plan only` - Run Scan and Plan only. Do not Fix, Apply, or open a PR. Report the plan and wait for confirmation. Also accept `/rs -s --plan-only`.
- `/rs -s sweeps only` - Skip Fix and Apply. Run Sweep One and Sweep Two on current branch state, then report. Useful to check a branch before opening a PR. Also accept `/rs -s --sweeps-only`.
- `/rs -s help` - Reply with the command syntax below and do not start a loop. Same as `/rs -help -s`.
- `/rs -c -s <task>` - Compact scan. Same as `/rs -s` but with `compactness` style.

### How to parse the command

1. Check if the message starts with `/rs -s`. If not, do not activate. Do not activate on any other command.
2. Strip the `/rs -s` prefix. Extract the rest of the message as arguments. Trim whitespace.
3. If no arguments, treat as `/rs -s` for the whole repo, first batch only.
4. If arguments trimmed are exactly `help` or `--help` (i.e. `/rs -s help` or `/rs -help -s`), reply with the command syntax below and do not start a loop. Do NOT treat `help` as a scope.
5. If arguments contain `--plan-only`, run Scan + Plan only.
6. If arguments contain `--sweeps-only`, run Sweep One + Sweep Two only.
7. If arguments contain `--full`, run loops for all batches, one by one.
8. Otherwise, treat the remaining text as scope. Scan that scope first. If scope is unclear, ask one short clarifying question and wait, do not guess scope.
9. Acknowledge activation immediately with: `Scan started for: <scope>. Running: scan -> plan -> fix -> apply -> sweep one -> sweep two -> PR -> CI -> report.`
10. Then run the loop exactly as defined below. Do not skip phases unless the flag says so.

### Activation rules

- `/rs -s` always starts on a feature branch, never on main.
- `/rs -s` always requires two clean safety sweeps and green CI before reporting success.
- If the user sends `/rs -s` while another loop is running, ask whether to cancel the previous loop or queue the new one. Do not run two loops on the same branch at once.
- If the user sends `/rs -s help` or `/rs -help -s`, reply with the command syntax above and do not start a loop.
- `/rs -s` is the ONLY trigger. Do not treat `/scan`, `/rs -s full`, `/rs -s plan only`, `/rs -s sweeps only`, or any other `/skill ...` variant as a trigger for this skill.

## When to use
Use when the user asks to refactor, clean up, modernize, fix tech debt, improve structure, harden security, improve quality, or sweep the codebase.
Use when the user says: refactor loop, full sweep, clean up the repo, fix everything, or make the codebase safe.

## When NOT to use
- Do not use for a single tiny bug fix unless the user explicitly asks for the full loop.
- Do not use for a new feature unless the user asks to refactor as part of it. If a new feature is requested, finish the feature first, then run this loop as a separate batch.
- Do not use to rewrite the whole app in one commit. Always split into small PR-sized batches.

## Prerequisites
Before starting, confirm:
- Repo host connection works and you can list files.
- You are on a feature branch, never on main.
- You know the target batch scope. If the user did not give scope, scan the whole repo, then propose one batch and wait for confirmation if the change is large.
- You know the allowlist. Never assume an arbitrary URL can be fetched.
- You know the runner is the compiler. There is no local compiler to rely on.

## Inputs and outputs
Inputs:
- User request and scope.
- Repo contents, docs, issues, and PR history.
- Runner logs from prior runs.

Outputs per loop iteration:
- Scan report.
- Plan document.
- Applied commits on a feature branch.
- Sweep One report with verdict.
- Sweep Two report with verdict.
- PR, opened or updated.
- CI result with run reference.
- Final summary, only when all gates pass.

## Hard rules / Invariants
- Never work directly on main. Work on a feature branch.
- Never claim a build passes without a green runner run. The runner is the compiler.
- Never guess file paths or file contents. Verify through repo host operations.
- Never fetch an arbitrary URL. Work under an allowlist. Prefer in-repo files, repo host content, and runner logs. If a URL is blocked, ask for pasted content or an allowlist addition. Never hallucinate fetched content.
- Never do unrelated changes in the same PR.
- Two safety sweeps are mandatory, even if the first sweep is clean. They must be independent. Do not copy Sweep One findings into Sweep Two.
- If any sweep finds any issue, do not open a PR as done. Restart the loop from Plan.
- Keep changes small and atomic, with a short explanation of what changed and why.
- Every finding must have evidence: file path, line context or function name, and runner log line or rule violated. No vague findings.
- No secrets in source, commits, PR descriptions, logs, or summaries. CI Secrets only, with minimal scopes.
- This skill is an orchestrator. It must maximize use of the other skills. Do not reinvent rules that already exist in another skill. Before each phase, apply the skills listed for that phase.

## Terminology
- **Batch**: One PR-sized unit of refactoring. One loop handles one batch.
- **Issue**: Any violation of a skill, any broken behavior, any secret leak, any failing test, lint, or build, any missing loading / empty / error state, any accessibility failure, any hardcoded string / color / dimen.
- **Blocker**: Breaks build, breaks navigation, leaks secret, breaks data, or breaks offline behavior.
- **Major**: Breaks UX, breaks accessibility, breaks performance, breaks tests, or violates architecture.
- **Minor**: Style, naming, docs drift, or small inconsistency. In this loop, even Minor counts as an issue. Zero issues means zero Blocker, Major, and Minor.
- **Clean**: Zero issues found in that sweep.
- **Green**: All CI checks pass: build, test, lint.

## Maximize use of other skills

Apply these skills at each phase. If a skill applies to a file you touch, follow it. If two skills conflict, follow the stricter one and note the conflict in the plan.

### Scan - apply
- **repo-operations**: list, search, and verify exact paths before judging any file.
- **repo-directory-maintainability**: check tree, naming, and placement.
- **docs-management**: check if docs match code.
- **allowlist-aware-web-access**: use in-repo files, repo host content, and runner logs only.
- **skill-authoring-and-maintenance**: check if any skill itself is outdated for what you find.

### Plan - apply
- **brainstorming-and-planning**: produce a plan before any edit, split into PR-sized batches.
- **issues-and-tasks**: turn the batch into an issue with acceptance criteria.
- **git-workflow-and-code-review**: define branch, commit style, and PR checks up front.
- **license-and-code-protection**: keep the plan forkable but not reusable elsewhere.

### Fix - apply
- **kotlin-android-architecture**: MVVM, single-activity, UI / domain / data separation, Kotlin idioms.
- **jetpack-compose-ui**: Compose-first, Material 3, state hoisting, reusable components.
- **knowledge-base-navigation**: card, detail screen, screen, navigate, one separate screen per card.
- **state-management**: ViewModel, immutable UI state, StateFlow, no logic in composables.
- **data-modeling-and-json**: kotlinx.serialization or Moshi, validation, defaults, backward compat.
- **local-storage-room-datastore**: Room, DataStore, migrations, what lives locally vs remotely.
- **networking-and-offline-data**: data.json fetch, cache, offline fallback, retry, timeouts.
- **background-work-and-notifications**: WorkManager, services, notifications, permissions, battery-safe scheduling.
- **media-and-image-loading**: Coil, caching, placeholders, vectors, adaptive icons, densities.
- **design-system-and-theming**: tokens for color, typography, shape, spacing, dark and light, no hardcoded values.
- **localization-and-strings**: all text in strings.xml, plurals, formatting, RTL.
- **feature-flags-and-remote-config**: flags with offline defaults, staged rollout, kill switch.
- **error-handling-and-user-feedback**: map errors to user messages with retry, no stack traces to user.
- **offline-sync-and-conflict**: queueing, idempotency, conflict resolution, sync status.
- **image-asset-fidelity**: copy icons exactly pixel-for-pixel, confirm exact-copy vs restyle.
- **iterative-micro-edits**: apply only the requested micro-adjustment, keep everything else unchanged.
- **refactoring-and-migration**: small safe steps, deprecation handling, backward compat.
- **security-hardening**: R8, safe ProGuard, Caddy reverse proxy, no secrecy in client.
- **secrets-and-private-data-access**: no secrets in source, DNS cannot mask hostname, private raw repo URLs need token and 404 without it.
- **private-repo-access**: keep private repo content separate from public repo.

### Apply - apply
- **agent-editing-discipline**: small atomic commits, no unrelated changes, wait for runner after each edit.
- **branch-and-pr-flow**: feature branch only, small focused PR, summary plus files changed plus verification.
- **docs-management**: update docs if files moved or behavior changed.
- **repo-directory-maintainability**: put new files in the correct directories.
- **dependency-and-gradle-management**: version catalog, no duplicate or conflicting versions.

### Safety Sweep One - apply
- **secrets-and-private-data-access**, **private-repo-access**, **ci-secrets-and-tokens**, **security-hardening**: correctness and security.
- **state-management**, **data-modeling-and-json**, **networking-and-offline-data**, **error-handling-and-user-feedback**: correctness of state, data, and errors.
- **knowledge-base-navigation**: every card navigates correctly.
- **debugging-and-logging**: structured logs, no PII, no debug logs left in.

### Safety Sweep Two - apply
- **app-quality-ui-ux**, **performance-and-accessibility**, **design-system-and-theming**, **localization-and-strings**: quality, consistency, performance, accessibility.
- **code-style-lint-detekt**: ktlint, detekt, Android Lint, zero new warnings.
- **testing**: unit tests for ViewModels and repositories, Compose UI tests for navigation, cards, detail screens.
- **analytics-crash-and-privacy**: events, crash reporting, no PII in logs, consent.
- **docs-management**, **repo-directory-maintainability**: docs and tree still hold.
- **refactoring-and-migration**: check the refactoring itself was safe and complete.
- **skill-authoring-and-maintenance**: note if any skill needs an update based on what the sweeps found.

### Open or Edit PR - apply
- **branch-and-pr-flow**, **git-workflow-and-code-review**: PR checks, review rules.
- **issues-and-tasks**: link PR to issue, update status.
- **release-and-changelog**: note version bump and changelog entry if needed.
- **docs-management**: PR description links to updated docs.

### Watch CI - apply
- **runner-and-ci**: runner is compiler, watch run to completion, green run is only proof.
- **debugging-and-logging**: read runner logs, map errors to file and line.
- **dependency-and-gradle-management**, **build-and-release**: Gradle, flavors, versioning, signing, release artifacts only from runner.
- **allowlist-aware-web-access**: verify through runner logs, not by visiting blocked URLs.

### Report - apply
- **docs-management**, **release-and-changelog**, **issues-and-tasks**: summary, changelog, issue closure, and what needs a separate loop.

## The loop

Loop diagram:
Scan -> Plan -> Fix -> Apply -> Safety Sweep One -> Safety Sweep Two -> Open or Edit PR -> Watch CI -> Report Summary
If Sweep One finds an issue, or Sweep Two finds an issue, or CI fails: go back to Plan and run the loop again from the beginning for that batch.

Quality gates:
- Gate 1 after Apply: changes are atomic, scoped, and documented.
- Gate 2 after Sweep One: zero issues.
- Gate 3 after Sweep Two: zero issues, independent of Sweep One.
- Gate 4 after CI: green build, test, lint.
- Only when all gates pass, report summary.

### 1. Scan

Goal: Find everything, fix nothing yet.

Do:
- List the full directory tree. Note misplaced files, dead code, duplicate logic, oversized files, and files that violate repo-directory-maintainability.
- Check architecture: MVVM, single-activity, separation of UI, domain, and data layers. Note any business logic in composables, any direct network calls from UI, any God ViewModel.
- Check Kotlin idioms: null safety, coroutines, Flow, StateFlow, ViewModel usage. Note callback nesting, blocking calls, and leaked scopes.
- Check Compose: Material 3 theming, state hoisting, reusable components, previews. Note hardcoded colors, dimens, strings, and duplicated UI.
- Check navigation: every card must navigate to its own detail screen. Use exact terms card, detail screen, screen, navigate. Note broken, missing, or duplicated destinations.
- Check naming, formatting, ktlint, detekt, and Android Lint. Note violations, even if CI currently passes.
- Check data: data models, data.json handling, Room, DataStore, networking, caching, offline fallback, sync, and conflict handling. Note missing defaults, missing validation, missing offline states.
- Check secrets and privacy: tokens, keys, private URLs in source, history, or logs. Private raw repo URLs require a token and will 404 without it. DNS cannot mask a hostname. Note any PII in logs, analytics, or crash reports.
- Check docs: docs-management. Note docs that do not match code.
- Check tests: missing unit tests for ViewModels and repositories, missing Compose UI tests for navigation, cards, and detail screens.
- Check performance and accessibility: startup, recomposition, image size, list performance, memory, content descriptions, contrast, font scaling, focus order, touch targets.

Do not:
- Do not fix during scan.
- Do not guess. Every finding needs file path, function or line context, and rule violated.
- Do not fetch external URLs outside the allowlist.

Output format for Scan:
- Scanned files count and scope.
- Findings table: ID, severity, skill violated, file path, evidence, impact.
- Group findings by area: security, correctness, architecture, UI, data, performance, accessibility, docs, style.
- Explicit list of files NOT scanned, if any, with reason.

### 2. Plan

Goal: Turn findings into one safe, PR-sized batch.

Do:
- Group findings by area. Order by risk: security and correctness first, then architecture, then data, then UI, then performance, then docs and style.
- Choose one batch. A batch should be reviewable in one PR. If the scan is large, split into multiple batches and run one loop per batch. State which batch this loop handles and which batches remain.
- For each item in the batch, write: finding ID, recommended refactoring, files to change, expected result, and how it will be verified.
- State what will NOT be changed. This prevents scope creep.
- State risks: behavior change, migration, data loss, navigation break. For each risk, state mitigation and rollback.
- State verification: unit test, Compose UI test, lint, runner run, manual check via runner logs.
- Create or update an issue with acceptance criteria. Link the plan to the issue.
- Define branch name. Use pattern: refactor/<short-batch-name>, for example refactor/knowledge-base-navigation.
- If the batch touches secrets, private repo access, or release, add extra review step in the plan.

Plan template:
- Batch name and goal.
- Scope in, scope out.
- Findings included, with IDs.
- Refactoring steps in order.
- Files to change.
- Risks and mitigations.
- Verification per step.
- Rollback plan: revert commits in reverse order, or close PR without merge.

Do not:
- Do not start fixing without a plan.
- Do not include unrelated changes to make the PR look bigger.
- Do not plan a rewrite of the whole app in one batch.

### 3. Fix

Goal: Apply only what is in the plan, using recommended refactoring.

Do:
- Follow the Fix skills list above. If a file touches multiple skills, apply all of them.
- Apply recommended refactoring. Prefer standard Kotlin and Compose patterns over custom workarounds.
- Keep behavior the same unless the plan explicitly says behavior changes. If behavior must change, note it in the PR.
- Use ViewModel and immutable UI state. Keep business logic out of composables.
- Put all user-visible text in strings.xml. No hardcoded strings.
- Use design tokens for color, typography, shape, and spacing. No hardcoded colors or dimens.
- For data.json, use kotlinx.serialization or Moshi, with validation, defaults for missing fields, and backward compatibility.
- For assets: copy provided icons and images exactly pixel-for-pixel. Confirm exact-copy vs restyle before editing any asset. Apply only the requested micro-adjustment.
- For migrations: add migration, keep backward compat, test with old data shape.
- For navigation: keep card -> detail screen mapping. One separate screen per card. Use terms card, detail screen, screen, navigate.

Recommended refactoring catalog:
- Extract duplicated Compose code into a reusable component.
- Move business logic from composable to ViewModel.
- Replace hardcoded string, color, or dimen with resource or token.
- Replace manual JSON parsing with kotlinx.serialization or Moshi model.
- Split an oversized file into smaller files in the correct directories.
- Replace callback nesting with coroutines and Flow.
- Add missing loading, empty, and error states.
- Fix accessibility: add content description, increase touch target, fix focus order.
- Replace direct network call from UI with repository + ViewModel + StateFlow.
- Add missing test for the changed ViewModel or navigation path.
- Remove dead code only if the plan lists it and tests still pass.

Do not:
- Do not fix findings outside the batch.
- Do not change behavior silently.
- Do not add a new dependency without listing it in the plan and version catalog.
- Do not hardcode secrets, hostnames in logs, or private URLs in client code.

### 4. Apply

Goal: Land changes safely on the feature branch.

Do:
- Make small atomic commits on the feature branch. One logical change per commit.
- Commit message format: short imperative summary, plus files changed and why. Example: Refactor Knowledge Base cards to use shared Card component.
- After each edit, re-check the changed files only for syntax and obvious breakage. Do not run a full sweep yet.
- Update docs and directory notes if the plan moved files or changed where new files go.
- Update version catalog if a dependency changed.
- Do not commit debug logs, test keys, or secrets.
- Do not change unrelated files.
- Keep an audit trail: list commits made in this loop iteration.

Rollback at this stage:
- If an edit breaks something obvious, revert that single commit, not the whole batch. Re-plan that item, then re-apply.

### 5. Safety Sweep One - Correctness and Security

Goal: Prove the batch is correct and safe. Start from scratch. Do not reuse Scan results.

Checklist - must all be clean:
- Navigation: every card navigates to its own detail screen. No broken, duplicated, or missing destinations. Terms card, detail screen, screen, navigate are used correctly.
- Imports and resources: no broken imports, missing resources, dead references, or unused files left by refactoring.
- Logic: no null crashes, no lost state on rotation, no leaked coroutine scopes, no race conditions introduced.
- State: ViewModel state is immutable, StateFlow is correct, UI does not hold business logic.
- Data: models handle missing fields, defaults work, offline fallback works, Room migrations are correct, DataStore reads are safe.
- Errors: network and data errors map to user-facing messages with retry. No stack traces to user.
- Secrets: no secrets in code, commits, PR description, or logs. CI Secrets only, minimal scopes. No private repo content leaked into public repo. No private hostnames in client logs. No PII in logs.
- Privacy: analytics and crash reporting have no PII, consent handling is correct.
- License: changes keep the codebase forkable but not reusable elsewhere. No license header removed.
- Docs: if behavior changed, docs reflect it.

Pass criteria: Zero issues. Any issue, even Minor, fails the sweep.

On failure:
- Stop. Do not proceed to Sweep Two.
- Record: sweep one failed, list issues with evidence, then go back to Plan.
- In Plan, add the new issues, adjust refactoring, then Fix, Apply, and run Sweep One again from scratch.

### 6. Safety Sweep Two - Quality and Consistency

Goal: Prove the batch is high quality. Independent of Sweep One. Assume Sweep One missed something.

Checklist - must all be clean:
- UI and UX: visual consistency, spacing, touch targets, loading, empty, and error states. No regressions.
- Theming: design tokens used, Material 3 theme, dark and light modes work, no hardcoded colors or dimens.
- Strings: all user-visible text in strings.xml, plurals, formatting, RTL correct.
- Accessibility: content descriptions, contrast, font scaling, focus order, large touch targets.
- Performance: startup, recomposition, image size, list performance, memory. No new recomposition loops, no uncached images.
- Style: ktlint, detekt, Android Lint, naming, formatting, import order. Zero new warnings.
- Tests: unit tests for changed ViewModels and repositories, Compose UI tests for changed navigation, cards, detail screens. Tests must exist and be meaningful, not empty.
- Media: Coil loading, caching, placeholders, vectors, adaptive icons, densities correct.
- Background work: WorkManager, notifications, permissions, battery-safe scheduling correct if touched.
- Docs and tree: docs match code, directory tree and naming rules hold.
- Refactoring quality: no leftover TODOs from this batch, no commented-out code, no duplicate logic reintroduced.
- Skills: note if any skill needs an update based on what this sweep found.

Pass criteria: Zero issues.

On failure:
- Stop. Do not open a PR as done.
- Record: sweep two failed, list issues with evidence, then go back to Plan.
- In Plan, add the new issues, then Fix, Apply, then Sweep One again, then Sweep Two again. Both sweeps must be re-run after any fix.

### 7. Open or Edit PR

Only when Sweep One is clean and Sweep Two is clean.

Do:
- If no PR exists for this branch, open a new PR. If a PR already exists for this branch, edit it. Do not open a duplicate PR.
- Branch must be a feature branch, never main.
- PR title: clear and scoped, for example Refactor Knowledge Base navigation to separate detail screens.
- PR description must include:
  - Goal and batch scope.
  - Findings fixed, with IDs.
  - Files changed.
  - What was NOT changed.
  - Refactoring applied.
  - Sweep One result: clean, with date and scope.
  - Sweep Two result: clean, with date and scope.
  - Verification: tests, lint, runner reference if available.
  - Risks and rollback: how to revert.
  - Linked issue.
- Keep the PR focused on one batch. No unrelated changes.
- Request review if the workflow requires it. Do not merge without green CI.

Do not:
- Do not mark a PR as ready if a sweep found an issue and you have not re-run both sweeps.
- Do not include secrets, tokens, or private URLs in the PR description.

### 8. Watch CI

Goal: Use the runner as the compiler and verifier.

Do:
- Watch the run to completion. Do not assume it will pass.
- Watch all checks: build, test, lint. All must be green.
- Read runner logs fully for this PR. Map any error back to file and line. Do not guess.
- If CI is slow, wait and re-check. Do not report success before the run finishes.
- If CI is flaky: re-run once, note flakiness in the PR, and check if the failure is related to your batch. If the same failure repeats, treat it as a real failure, not flaky.
- If CI fails: do not report success. Record failure with log evidence, then go back to Plan. Fix, Apply, Sweep One, Sweep Two, update PR, and watch CI again. Restart the full loop for that batch.
- If CI passes: record run reference, then proceed to Report.

Timeouts and retries:
- If the runner is queued, wait and note queue time in the PR.
- If the runner times out, re-run once and note timeout. If it times out again, treat as CI failure and investigate logs and batch size. Split the batch if needed.
- Do not bypass CI checks. Do not merge with failing checks.

### 9. Report Summary

Only report when Sweep One is clean, Sweep Two is clean, and CI is green.

Report must include:
- What was scanned: scope and files count.
- What was planned and applied: batch name, findings fixed, refactoring applied.
- What was NOT changed.
- Sweep One result: clean, with scope and date.
- Sweep Two result: clean, with scope and date.
- CI result: green, with run reference and checks.
- Files changed and PR link.
- Tests added or updated.
- Risks and rollback plan.
- Follow-up that needs a separate loop, if any.
- Skills used: list the skills applied in this loop.

Do not report success if any gate failed. If gates failed, the loop restarts, not the report.

## Loop control, limits, and escalation

- Max attempts: 3 full loop iterations for the same batch. If after 3 iterations sweeps or CI still fail, stop and escalate.
- Escalation report must include: batch, all issues found across iterations, what was tried, runner logs, and what is blocking. Ask the user for guidance. Do not keep looping silently.
- Rollback: if a batch cannot be made clean, revert commits in reverse order, close the PR without merge, and report what was reverted and why.
- Large batches: if a batch keeps failing, split it into smaller batches. Run one loop per smaller batch.
- New findings during sweeps: if sweeps find findings outside the original batch, do not expand the batch silently. Add them to the next batch plan, unless they are Blockers introduced by this batch. Blockers introduced by this batch must be fixed in this loop.

## Failure modes and recovery

- Sweep One finds issue: go to Plan, add issue, Fix, Apply, Sweep One again, then Sweep Two.
- Sweep Two finds issue: go to Plan, add issue, Fix, Apply, Sweep One again, then Sweep Two again.
- CI fails: go to Plan, add CI failure with log evidence, Fix, Apply, Sweep One, Sweep Two, update PR, Watch CI again.
- PR already exists with conflicts: resolve conflicts on the feature branch, re-run Sweep One and Sweep Two, update PR, Watch CI again.
- Runner timeout: re-run once, check batch size, split if needed, then re-run sweeps and CI.
- Secret leaked in a commit: stop, rotate the secret via CI Secrets, remove it from history if the workflow allows, re-plan, and re-run sweeps. Never leave a secret in the branch.
- Allowlist blocked fetch: stop that fetch, ask for pasted content or allowlist addition, do not guess content.

## Evidence rules
- Every finding, sweep issue, and CI failure must have evidence: file path, function or line context, rule or skill violated, and log line if from CI.
- Every fix must have evidence: commit, file changed, and verification.
- Every sweep must have a written verdict: clean or failed with issues listed.
- Every CI watch must have a run reference and list of checks.

## Examples

Good loop:
- Scan finds 12 findings. Plan picks batch of 4 navigation findings. Fix moves logic to ViewModel, extracts shared Card component, fixes card -> detail screen mapping. Apply in 3 atomic commits. Sweep One clean. Sweep Two clean. PR opened. CI green. Report lists 4 findings fixed, 8 deferred to next batch.

Bad loop:
- Scan, fix everything in one commit, skip sweeps, open PR, claim done. This violates this skill. Do not do this.
- Sweep One finds a secret, but agent proceeds to Sweep Two and opens PR anyway. This violates this skill. Stop and restart from Plan.
- CI fails, but agent reports success because sweeps were clean. This violates this skill. CI must be green.

## Do not do
- Do not refactor by rewriting the whole app in one commit.
- Do not use obfuscation as a substitute for license-based protection.
- Do not rely on DNS to hide a hostname.
- Do not fetch docs from non-allowlisted sites to justify a change.
- Do not skip a sweep to save time.
- Do not reuse Sweep One results for Sweep Two.
- Do not report success when any gate failed.
- Do not merge with failing CI.
- Do not leave secrets, PII, or debug logs in the branch.
