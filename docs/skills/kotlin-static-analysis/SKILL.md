---
name: kotlin-static-analysis
description: "Run ktlint and detekt from the terminal for Kotlin changes; install missing tools locally when possible and use CI as the fallback."
risk: safe
source: self
---

# Kotlin Static Analysis

## When to Use

Use for Kotlin source changes and Kotlin code reviews. These checks complement compilation, tests, and Android Lint; they do not replace them.

## Local Workflow

1. Run commands from the repository root. Check `ktlint --version` and `detekt --version` first.
2. If either command is missing, install it in the terminal using the project's package manager or the tool's official installation instructions. Prefer a user-local install; do not install unrelated SDKs or modify project build files just to make a review tool available. Use the installed versions where possible; report the versions used.
3. Run both checks over the Kotlin source and test files:

   ```sh
   ktlint "app/src/**/*.kt"
   detekt --input app/src --report txt:build/reports/detekt.txt
   ```

   If the shell or tool does not expand recursive globs, pass explicit `.kt` paths from `rg --files app/src -g '*.kt'`, or use the tool's supported recursive-directory option. Keep reports in ignored build output where possible.
4. Read findings in context. Fix findings in changed code when appropriate; distinguish formatting or project-wide legacy findings from defects. Do not mass-reformat unrelated files or suppress rules merely to get a clean report.
5. Run the relevant Gradle build, unit tests, and Android Lint when the environment supports them.
6. Report each tool's version, command, result, and any skipped check.

## CI Fallback

If a tool cannot be installed or run in the terminal, continue with the checks available in CI and state that ktlint or detekt did not run locally. Confirm from the workflow and run logs which checks CI actually includes. Do not claim CI covered ktlint or detekt unless those jobs are configured and passed for the current commit. Do not create a PR, push a branch, or change CI configuration solely to work around an unavailable local linter unless the user asked for that workflow.

## Rules

- Do not disable, weaken, or broadly suppress ktlint, detekt, Android Lint, or compiler checks to silence findings.
- Do not fix pre-existing findings outside the requested scope without a clear reason.
- Keep generated reports and downloaded tool artifacts out of source control.
- CI is a fallback for checks that cannot run locally; it does not make an unrun check a passing check.
