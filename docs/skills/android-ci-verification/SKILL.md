---
name: android-ci-verification
description: "Verify Android/Kotlin changes without a local compiler: commit to a branch, open a pull request, watch the GitHub Actions run, fix from CI logs until green, then report. Use with the .github/workflows/agent.yml workflow."
risk: safe
source: self
---

# Android CI Verification (No-Compiler Loop)

## Overview

Use this skill when the agent cannot run Gradle, the Kotlin compiler, the Android SDK, or an emulator. GitHub Actions becomes the compiler and test runner. The agent edits code, pushes it through a pull request, reads the CI result, and repeats until the checks pass or the iteration limit is reached.

The workflow file is `.github/workflows/agent.yml`. Make sure it exists in the Android project before the first run.

## When to Use

- The task changes Kotlin, Compose, or Gradle code and no local build is possible.
- The project is hosted on GitHub and the CLI can push branches and open pull requests (through `gh` or an equivalent GitHub tool).
- The user wants checks confirmed before reporting success.

Do not use this skill for pure documentation changes or for work that needs a physical device, unless the emulator job is enabled.

## Prerequisites (check first)

1. The project has a Gradle wrapper (`gradlew`, `gradle/wrapper/`). If not, the CI step fails with a clear message. Ask the user before generating it.
2. `.github/workflows/agent.yml` exists on the default branch or in the PR branch. If missing, add it in the same PR.
3. Git and GitHub access work: `gh auth status` succeeds, or the GitHub tool is connected and can push branches and create PRs.
4. The default branch is known: `gh repo view --json defaultBranchRef -q .defaultBranchRef.name`.

## The Loop

### Step 1: Branch, commit, push, open PR

```bash
BRANCH="ai/<short-topic>-$(date +%Y%m%d-%H%M%S)"
git switch -c "$BRANCH"
git add -A
git commit -m "<imperative summary>"
git push -u origin "$BRANCH"
gh pr create --base "<default-branch>" --head "$BRANCH" \
  --title "<summary>" --body "<what changed, what CI should prove>"
```

Stage only the files the task touched. Review `git diff --staged` before committing. Never commit secrets or local build output.

### Step 2: Find the run for this exact commit

Runs take a few seconds to appear. Match the commit SHA so an old run is never mistaken for the new one.

```bash
SHA="$(git rev-parse HEAD)"
for i in $(seq 1 30); do
  RUN_ID="$(gh run list --workflow agent.yml --branch "$BRANCH" --json databaseId,headSha \
    -q ".[] | select(.headSha==\"$SHA\") | .databaseId" | head -1)"
  [ -n "$RUN_ID" ] && break
  sleep 10
done
echo "run: $RUN_ID"
```

If no run appears after about five minutes, check that the workflow file exists on the branch and that Actions is enabled for the repository. Report this instead of looping.

### Step 3: Wait for the result

```bash
gh run watch "$RUN_ID" --exit-status --interval 20
```

The exit code is 0 on success and non-zero on failure. Alternatively, use `gh pr checks <PR> --watch`.

### Step 4a: On success

Report, then stop:

- PR URL, run URL, and head commit SHA.
- Which jobs ran (build, lint, unit tests, and instrumented tests if enabled).
- Any warnings from the lint output that the user should review.

Do not merge unless the user asked for it.

### Step 4b: On failure

Read the failure. Start with the step summary, then the raw log:

```bash
gh run view "$RUN_ID" --json jobs -q '.jobs[] | select(.conclusion=="failure") | .name'
gh run view "$RUN_ID" --log-failed | tail -n 400
gh run download "$RUN_ID" -D ci-artifacts   # full reports when the log is not enough
```

Read these error patterns:

| Pattern | Meaning | Fix |
|---|---|---|
| `e: file:///...kt:L:C message` | Kotlin compile error | Fix that line; check imports and types |
| `Unresolved reference` | Missing import, wrong name, or missing dependency | Check imports and `libs.versions.toml` |
| `Type mismatch` / `Smart cast ... impossible` | Nullability or type error | Make the type explicit or restructure the check |
| `Test ... FAILED` / `AssertionError` in `build/test-results` | Behavior change | Fix the code, not the test expectation, unless the spec changed |
| `Lint found errors` / `Issues found` | Android lint | Fix the issue; suppress only with a reason in a comment |
| `Could not resolve` / `Could not find` | Dependency or repository problem | Check version coordinates and repository declarations |
| `What went wrong:` | Gradle configuration or task failure | Read the lines under it |

Fix the smallest set of errors. Commit with a message that names the CI error, then push:

```bash
git add -A && git commit -m "fix: <CI error summary>"
git push
```

Then return to Step 2 with the new SHA. Repeat the loop.

## Rules

- **Iteration limit:** Stop after 5 failed runs on the same task. Report the last error, what was tried, and the open question.
- **Never weaken checks to pass.** Do not delete tests, add `@Ignore`, disable lint or detekt, or raise lint baselines without telling the user and getting approval.
- **Never force-push** a branch that has an open PR. Add commits.
- **Do not merge** or change branch protection without explicit user approval.
- **Do not claim success** from local reasoning. Only a green run for the current SHA counts.
- **Protect secrets:** Do not print tokens or secret values from logs. Redact them before quoting logs in the report.
- **Keep fixes scoped.** A CI fix should change the failing code only.

## Report Template

```text
Status: passed | failed after N attempts
PR: <url>
Run: <url> (commit <short SHA>)
Checks: build ✔/✘, lint ✔/✘, unit tests ✔/✘, instrumented ✔/✘/skipped
Changes: <bullet list>
Open issues: <remaining errors or warnings, if any>
```

## Limitations

- CI proves only what the workflow runs. Compose visuals, performance, and device behavior need the optional emulator job or a human check.
- Runner images and Gradle plugin versions change. If a CI error looks like infrastructure (runner setup, SDK licenses, network), report it instead of changing code.
- This loop needs network access to GitHub and permission to push branches and create pull requests.
