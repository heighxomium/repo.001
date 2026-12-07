---
name: code-style-lint-detekt
description: "Applies the repository’s formatting and static-analysis rules without hiding defects or mixing broad churn into focused changes."
---

# Code Style, Lint, and Detekt

## Purpose

Applies the repository’s formatting and static-analysis rules without hiding defects or mixing broad churn into focused changes. This skill is a decision aid: it should produce a small, observable change or a clear, evidence-backed recommendation, not a ritual checklist detached from the repository.

## When to use

- Use when changing Kotlin, Android resources, Gradle lint configuration, detekt/ktlint rules, warnings, or formatting.
- Use before review when a change should prove it introduces no new actionable lint or style violations.

**Example prompt:** “Fix the new Android Lint findings without reformatting the whole app.”

**Do not use when:** use a repository-wide formatter as a shortcut for behavior review or to silence a warning without understanding it.

## Operating context

This repository is an offline-first Android companion app. Before changing a skill's subject, inspect the current source and the current documentation rather than assuming a textbook architecture:

- `docs/main/` is the authoritative description of the current build; `docs/temp/` contains history, plans, and superseded records.
- Android source is under `app/src/main/java/com/mlbb/plus/`; bundled datasets are under `app/src/main/assets/`; Python producers and validators are under `scripts/`.
- Compose, the existing app state/navigation contracts, `DatasetStore`, `GameData`, `SharedPreferences`, and the current `org.json` readers are existing boundaries. Do not introduce Room, DataStore, a DI framework, a network image service, or a new architecture merely because this skill mentions them.
- The workflow in `.github/workflows/release.yml` is authoritative for CI. Local commands are useful feedback; a pending, skipped, or unavailable runner check is never a pass.
- Verify exact paths, symbols, schemas, and generated-file ownership before editing. Preserve unrelated user changes.

If the repository has changed since this context was written, the code and current docs win. Record the discrepancy instead of silently applying stale guidance.


## Non-negotiable invariants

- Existing configuration, baselines, generated-source exclusions, and task names are inspected before running or changing tools.
- New warnings are fixed at source; suppressions are narrow, justified, and documented.
- Formatting changes are isolated from behavior changes where possible.
- A passed task is reported with its exact variant/task and runner revision, not generalized to every configuration.

## Inputs and preflight

- Read `ruff.toml`, Gradle build files, version catalog, lint/detekt/ktlint configuration, baselines, and CI task definitions.
- Identify language/resource files in scope and whether generated code or assets are excluded.
- Run or inspect the focused task before editing to separate pre-existing findings from new ones.
- Choose the smallest formatter/linter invocation that covers the changed files without rewriting unrelated code.

## Workflow

1. **Classify findings:** distinguish formatting, correctness lint, security/privacy lint, baseline debt, generated code, and environment/tool failures.
2. **Fix causes:** use local idioms, null-safety, resource references, lifecycle APIs, stable keys, and bounded suppressions rather than broad disables.
3. **Keep diff reviewable:** do not reformat unrelated files; if a tool requires it, split the format-only change and explain the tradeoff.
4. **Update policy sparingly:** change rules/baselines only when the rule is wrong, migration is intentional, and the change has owner/review evidence.
5. **Run exact gates:** use the repository’s configured tasks and inspect reports, skipped variants, warnings, and generated artifacts.

## Decision guide

| Finding | Action |
|---|---|
| New actionable warning | Fix code/resource |
| Existing unrelated baseline item | Do not expand scope; report |
| False positive | Narrow suppression with reason/test |
| Tool/config defect | Propose isolated config change |
| Tool unavailable | Report unrun; do not claim clean |

## Verification checklist

- For this repo, run the relevant Python `ruff check scripts`, Gradle unit/lint tasks, and any configured formatter/detekt tasks; use runner output as authoritative.
- Inspect HTML/XML/text reports, not only exit code, for skipped checks and new warnings.
- `git diff --check` passes and no generated/build output is accidentally tracked.
- The report names pre-existing versus introduced findings and any unavailable tool.

## Failure modes and recovery

- If the formatter creates broad churn, revert it and use a narrower invocation or isolate the formatting commit.
- If a warning reveals a design problem, hand it to the relevant architecture/state/security skill rather than suppressing it.
- If CI and local tool versions disagree, follow the workflow version and record the mismatch.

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

- tool/task/variant
- new versus pre-existing findings
- suppressions/config changes
- runner evidence
