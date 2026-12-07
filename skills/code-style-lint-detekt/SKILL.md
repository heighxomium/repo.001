---
name: code-style-lint-detekt
description: "Enforces ktlint, detekt, and Android Lint, with consistent naming, formatting, import order, and zero new warnings on PRs."
---

# Code Style Lint Detekt

## Instructions

- Follow existing Kotlin formatting, naming, import, and static-analysis configuration.
- Run configured ktlint, detekt, and Android Lint checks on the runner; fix newly introduced actionable warnings.
- Do not suppress checks broadly or claim zero warnings without inspecting the actual results.

## Detailed workflow

1. Inspect existing formatter, static-analysis configuration, baselines, and Gradle tasks before enforcing rules.
2. Follow project naming, import order, formatting, and Android resource conventions; address new warnings at their cause rather than disabling checks broadly.
3. Limit baseline or rule changes to justified, reviewed cases and do not mix repository-wide formatting into unrelated work.

## Verification and completion

Run configured ktlint, detekt, and Android Lint tasks on the runner. Report new and pre-existing warnings separately, including any skipped tasks.
