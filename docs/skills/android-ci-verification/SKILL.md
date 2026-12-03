---
name: android-ci-verification
description: "Use configured GitHub Actions checks when Android/Kotlin checks cannot run locally; inspect the run and report exactly which checks it covers."
risk: safe
source: self
---

# Android CI Verification

## Overview

Use CI as a fallback when required Android/Kotlin checks cannot run locally. First inspect `.github/workflows/agent.yml` and confirm the needed checks are configured. For ktlint or detekt, follow `../kotlin-static-analysis/SKILL.md` and try to install the missing tool in the terminal before relying on CI.

CI verifies only the steps present in its workflow. The current `agent.yml` runs debug assembly, unit tests, and Android Lint; it does not run ktlint or detekt.

## When to Use

- Gradle, the Kotlin compiler, Android SDK, emulator, ktlint, or detekt cannot be run locally.
- A CI run is available through an already authorized workflow or connected GitHub access.
- The user wants available checks confirmed before the work is reported complete.

Do not push a branch, create a pull request, or change CI configuration solely to work around a missing local tool unless the user has requested or authorized that workflow.

## Workflow

1. Check the workflow file and identify the jobs and commands it actually runs.
2. Find a run for the current commit. Do not treat an older commit's result as verification of current changes.
3. Inspect the run conclusion, failed step logs, annotations, and uploaded reports.
4. Fix failures within the requested scope. If the run fails for infrastructure reasons, report that separately from code failures.
5. Repeat only when another authorized run is available. Do not keep pushing or opening PRs without authorization.

## Rules

- Never claim ktlint or detekt passed unless the tool ran and passed for the current changes.
- A green CI run proves only the checks configured and completed in that run.
- Do not weaken checks, delete tests, add `@Ignore`, or raise baselines to silence failures.
- Protect secrets in logs and reports. Redact secret values before quoting logs.
- Do not merge or change branch protection unless explicitly requested.

## Report

Include the commit or run inspected, checks that passed or failed, checks unavailable locally, and checks absent from CI. For example:

```text
CI: passed | failed | unavailable (commit <sha>)
Checks: build ✔/✘, Android Lint ✔/✘, unit tests ✔/✘, ktlint not run, detekt not run
Changes: <brief summary>
Open issues: <remaining failures or warnings>
```

## Limitations

CI cannot replace device testing, visual review, or a static-analysis tool that the workflow does not invoke. State those gaps plainly.
