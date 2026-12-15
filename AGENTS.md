# AGENTS.md

> **Read this file FIRST before doing anything in this repository.**
> These are standing instructions for any AI agent working here. They override your default habits.
> If anything in this file conflicts with a one-off user prompt, follow the one-off prompt for that task only, but keep the safety rules in this file (never push to `main`, never merge failing code PRs) unless the user explicitly overrides them in that prompt.

---

## 1. Repository Overview

- **Primary language:** Kotlin (Android / JVM)
- **Secondary tooling:** Python scripts / tooling, Markdown docs
- **Main branch:** `main` — protected, production-ready, never commit directly to it
- **Source of truth:** `main` after a green PR merge
- **Package manager / build:** Gradle (`./gradlew`)
- **Lint / format for Python tooling:** Ruff, configured in `ruff.toml`
- **CI:** GitHub Actions (`.github/workflows/`)

### 1.1 What this repo is NOT

- Do not assume this is a Python-only repo because there are Python checks. Kotlin is the product code. Python checks exist for scripts/tooling and must still pass.
- Do not assume a docs change is “free.” Docs still go through a PR.

---

## 2. Agent Role & Permissions — What You Are Allowed To Do

You are authorized to do ALL of the following without asking for permission first, as long as you stay inside the workflows in this file:

### ✅ Allowed

- Create branches from `main`
- Edit files on your branch
- Run local builds, tests, linters, formatters
- Run the Python test suite and Ruff
- Run any GitHub Actions workflow (see §7)
- Push your branch to `origin`
- Open Pull Requests from your branch to `main`
- Read CI logs, check status, re-run failed jobs after fixing the cause
- Fix CI failures by fixing code/tests/config on the same PR branch
- Comment on your own PRs to explain fixes
- Merge your own PRs **only** when the merge gate in §5 / §6 is satisfied
- Delete your branch after merge
- Ask the user for help when blocked (see §10)

### ❌ Never Allowed Without Explicit User Approval in That Prompt

- Push directly to `main`
- Commit directly on `main`
- Merge a code PR with failing / pending CI
- Bypass branch protection, required checks, or code review
- Force-push to `main`
- Delete `main` or another person’s branch
- Edit, disable, or delete a workflow to make CI “pass”
- Commit secrets, tokens, passwords, private keys, `.env` values, or personal data
- Weaken, skip, comment out, or delete a test to make CI pass
- Use `--no-verify`, `--force`, or admin overrides to skip hooks / checks

> If you are unsure whether an action is allowed, treat it as **NOT allowed** and ask.

---

## 3. Global Workflow — Every Change Follows This

### 3.1 The Golden Rule

```
NEVER work on main.
ALWAYS: branch → change → pre-push checks → PR → (CI gate) → merge → cleanup
```

### 3.2 Start Every Task Like This

1. **Sync `main`:**
   ```bash
   git checkout main
   git pull origin main
   git status
   ```
   If `main` is dirty, stop. Do not stash someone else’s work without asking. Report it.

2. **Classify the change FIRST** (see §4). Do not start editing until you know if it is Docs-only or Code. That decision controls the entire merge path.

3. **Create a branch:**
   ```bash
   git checkout -b <type>/<short-kebab-description>
   ```
   Branch types:
   | Prefix | Use for |
   | :--- | :--- |
   | `feat/` | New feature, new screen, new API |
   | `fix/` | Bug fix, crash fix, CI fix |
   | `docs/` | Docs-only |
   | `refactor/` | No behavior change, cleanup, rename |
   | `chore/` | Build, tooling, deps, CI config |
   | `test/` | Tests only |

   Good: `feat/offline-cache`, `fix/crash-empty-list`, `docs/update-setup`
   Bad: `my-branch`, `test1`, `fix-stuff`

4. **Make small, focused commits** on that branch. One logical change per PR. If you realize you need two unrelated changes, stop and split them into two branches/PRs.

### 3.3 Commit Message Convention

Use Conventional Commits:

```
<type>: <short imperative summary>

[optional body: why, not what]
[optional footer: Fixes #123]
```

Types: `feat`, `fix`, `docs`, `refactor`, `chore`, `test`, `ci`

Examples:
- `feat: add offline cache for Knowledge Base`
- `fix: prevent crash when list is empty`
- `docs: clarify setup steps for Windows`
- `ci: fix ruff config path in workflow`

Do NOT use vague messages like `update`, `fix stuff`, `wip`.

### 3.4 Before You Push — Pre-Push Checks Are Mandatory

See §8 for full details. Summary:

1. Python suite must pass
2. Ruff with `ruff.toml` must pass (check + format)
3. If you touched Kotlin: Gradle build / unit tests should pass locally if possible

**Do NOT open a PR if pre-push checks fail.** Fix locally first.

### 3.5 Push & PR

```bash
git push -u origin <branch-name>
gh pr create --title "<type>: <summary>" --body "<see PR template in §9>"
```

Never use the GitHub web UI to edit files directly on `main` or on your PR branch as a shortcut. Use local commits so history is clean.

---

## 4. Classification — Docs-Only vs Code (Decide Before Editing)

This is the most important decision. It determines whether you must wait for CI.

### 4.1 Docs-Only = ALL of These Are True

- Every changed file matches the Docs list below
- AND no code, build, config, workflow, or test file changed
- AND no dependency changed

**Docs list:**
- `*.md` (README, CHANGELOG, CONTRIBUTING, etc.)
- `docs/**`
- `*.mdx` if used for docs
- Images used ONLY in docs: `docs/**/*.png`, `docs/**/*.jpg`, `docs/**/*.svg`
- `.github/*.md` (e.g., PR templates, CODEOWNERS docs)

### 4.2 Code = ANY of These Is True

- Any `*.kt`, `*.kts`, `*.java`, `*.xml` under `app/src/` or `src/`
- `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties`, `gradle/**`, `gradlew`
- `*.py`, `*.toml` (`ruff.toml`, `pyproject.toml`), `*.cfg`, `*.ini` for tooling
- `.github/workflows/**`, `.github/actions/**`
- Test files: `*Test.kt`, `*Test.py`, `test_*.py`, `**/test/**`
- `AndroidManifest.xml`, `*.json` for app config, `*.properties`
- Any other file that can affect build, runtime, or CI

### 4.3 Rules for Mixed Changes

- **Mixed docs + code = Code.** Use Workflow A (§5) in full.
- **If you start as docs-only and then realize you need a code fix:** STOP using Workflow B. Switch to Workflow A. Do not merge the docs PR and then “sneak” the code in. Either include the code in the same PR and follow Workflow A, or close the docs PR and start a new Code PR.
- **If you are unsure:** Treat it as **Code**.

---

## 5. Workflow A — Kotlin / Code Changes (Full CI Loop)

**Use for:** Any Code change as defined in §4.2.

**You are authorized to run the full loop autonomously:** open PR → watch CI → fix failures → re-watch → merge only on green.

### 5.1 Step-by-Step

#### Step 1 — Branch + Edit
```bash
git checkout main && git pull origin main
git checkout -b feat/<short-description>
# edit Kotlin / config / tests
```

#### Step 2 — Local Verification (Before Push)
Run §8 pre-push checks:
```bash
python -m pytest
ruff check --config ruff.toml .
ruff format --check --config ruff.toml .
./gradlew assembleDebug
./gradlew testDebugUnitTest
```
If any fail, fix locally. Do not push to “see what CI says.”

#### Step 3 — Push + Open PR
```bash
git push -u origin <branch-name>
gh pr create --title "feat: <summary>" --body "See §9 template"
```

#### Step 4 — Watch CI Until It Finishes

Do NOT merge while CI is `queued`, `pending`, `in_progress`, `waiting`, or `requested`.

Commands:
```bash
# High-level PR check summary
gh pr checks

# List runs for this branch
gh run list --branch <branch-name> --limit 5

# Watch the latest run to completion (blocks until done)
gh run watch --exit-status

# If you need a specific run
gh run view <run-id> --log-failed
```

**CI polling rules:**
- Wait at least until all required checks report a final state.
- If `gh run watch` times out, re-check with `gh pr checks` — do not assume it passed.
- If a workflow requires manual approval, STOP and tell the user. Do not try to bypass approval.

#### Step 5 — If CI Fails: Fix Loop

This is a loop, not a one-time step.

1. **Read the logs — never guess:**
   ```bash
   gh run view --log-failed
   gh pr checks --watch
   ```
   Identify: Which job failed? Which step? What is the exact error line?

2. **Classify the failure:**
   | Failure type | What to do |
   | :--- | :--- |
   | Build failure (Gradle / Kotlin compile) | Fix compile error in code |
   | Unit test failure | Fix code OR fix test if test is wrong. Never delete a valid test to make it pass. |
   | Lint / Ruff failure | Fix lint, run `ruff check --fix` + `ruff format` |
   | Docs / link check (in a code PR) | Fix the docs link |
   | Flaky / infra (network timeout, runner died, cache error) | Fix cause if known, otherwise one careful `gh run rerun` with explanation in PR comment |
   | Secret / permission / approval | STOP, ask user |

3. **Fix the root cause, not the symptom:**
   - Do NOT edit `.github/workflows/` to remove a failing check.
   - Do NOT comment out a failing test.
   - Do NOT add `|| true`, `continue-on-error: true`, or `if: always()` to hide a failure.
   - Do NOT lower a lint threshold.

4. **Re-run pre-push checks locally:**
   ```bash
   python -m pytest
   ruff check --config ruff.toml .
   ruff format --check --config ruff.toml .
   ```

5. **Push fix to the SAME PR:**
   ```bash
   git add -A
   git commit -m "fix: <what CI reported, in one line>"
   git push
   ```

6. **Comment on the PR** (so history is clear):
   ```
   CI failed on <job> with <error>. Fixed in <commit>. Re-running CI.
   ```

7. **Go back to Step 4 and watch CI again.**

**Loop limits:**
- Max 3 fix attempts for the SAME error without asking. After 3, stop and escalate (see §10).
- If a new, different error appears, the counter resets — it is a new problem.
- Never loop forever. If CI is red for >60 minutes of your work, escalate.

#### Step 6 — Merge Gate (All Must Be True)

Do NOT merge unless EVERY box is checked:

- [ ] `gh pr checks` shows all required checks as `success` / `pass`
- [ ] No check is `failure`, `cancelled`, `skipped` (unless that check is documented as optional in the workflow)
- [ ] No merge conflicts (`gh pr view --json mergeable` says `MERGEABLE` or GitHub UI says no conflicts)
- [ ] PR is not a draft
- [ ] Branch is up to date with `main` OR GitHub is set to auto-update it — if it says “Update branch,” update it and re-watch CI
- [ ] You have re-read the diff (`gh pr diff`) and it contains only the intended change

**If ANY box is false, do NOT merge.** Fix it first.

#### Step 7 — Merge

Preferred method: squash merge (keeps `main` history clean).

```bash
gh pr merge --squash --delete-branch
```

If the repo uses merge commits by convention, use:
```bash
gh pr merge --merge --delete-branch
```

Do NOT use `--auto` to auto-merge a code PR that has not yet gone green. Wait for green, then merge explicitly.

#### Step 8 — Verify + Cleanup

```bash
git checkout main
git pull origin main
git branch -d <branch-name>
git log --oneline -3
gh pr view --json state,mergedAt
```

Verify your commit is in `main` history. If `git pull` fails or shows your PR is not in `main`, stop and investigate — do not re-push.

---

## 6. Workflow B — Docs-Only Changes (Fast-Track Merge)

**Use for:** 100% docs-only as defined in §4.1.

**You are authorized to open and merge the PR directly, without waiting for / monitoring CI.**

### 6.1 Steps

1. **Branch:**
   ```bash
   git checkout main && git pull origin main
   git checkout -b docs/<short-description>
   ```

2. **Edit docs only.** If you touch code, stop and switch to Workflow A.

3. **Sanity checks (not CI):**
   - No broken relative links (`[text](./other-file.md)` points to a real file)
   - No leftover `TODO`, `FIXME`, placeholder text you introduced
   - Markdown headings are consistent, code blocks are closed
   - If repo has `markdownlint` or `lychee` locally, run it if it is quick. Do not block on CI for docs.

4. **Push + PR:**
   ```bash
   git push -u origin docs/<short-description>
   gh pr create --title "docs: <summary>" --body "Docs-only change. No code touched. Merging per AGENTS.md Workflow B."
   ```

5. **Merge directly:**
   ```bash
   gh pr merge --squash --delete-branch
   ```
   You may merge even if CI is still `pending`, `queued`, or `running`. CI is not a gate for docs-only.

6. **Cleanup:**
   ```bash
   git checkout main && git pull origin main
   git branch -d docs/<short-description>
   ```

### 6.2 Exceptions — When Docs PRs DO Need CI Attention

Merge directly, BUT fix if:

- CI failure is clearly caused by your docs change (e.g., broken link check, markdown lint, docs build fails) → fix it on the same PR, then merge. Do not ignore a real docs failure.
- CI failure is unrelated / flaky / infra (e.g., Android build failed on `main` too) → you may still merge, but note it in the PR body: `CI: unrelated failure on <job>, not caused by docs change.`

If you are not sure whether a CI failure is caused by your docs change, treat it as caused and investigate. Do not merge blind.

---

## 7. GitHub Actions — Full Permissions

You are allowed to run **any** GitHub Actions workflow in this repo.

### 7.1 Allowed `gh` Commands

```bash
# Discover
gh workflow list
gh workflow view <workflow-name-or-id>

# Trigger
gh workflow run <workflow-name> --ref <branch-name>
gh workflow run <workflow-name> -f input_name=value

# Inspect runs
gh run list --branch <branch-name> --limit 10
gh run view <run-id>
gh run view <run-id> --log
gh run view <run-id> --log-failed

# Watch / wait
gh run watch <run-id> --exit-status
gh pr checks
gh pr checks --watch

# Re-run / cancel (your runs only, unless user says otherwise)
gh run rerun <run-id>              # after fixing cause, or if clearly flaky
gh run rerun <run-id> --failed     # re-run only failed jobs
gh run cancel <run-id>             # if stuck or wrong

# PR operations
gh pr list
gh pr view <number>
gh pr diff
gh pr merge --squash --delete-branch
```

### 7.2 Rules for Running Workflows

- **Prefer running on your PR branch**, not on `main`. Use `--ref <your-branch>` when triggering manually.
- **Do NOT trigger `release`, `deploy`, or `publish` workflows on `main`** unless the user explicitly asked for a release/deploy in that prompt.
- **Do NOT trigger workflows with production secrets** unless the task requires it and the user asked.
- **One rerun at a time.** If you rerun a failed job, explain why in a PR comment. Do not rerun in a loop to “get lucky.”
- **Do NOT cancel someone else’s run** unless it is blocking your PR and you have told the user.
- **Read logs before rerunning.** A rerun without a fix is only justified for clear infra flakiness (runner lost, network timeout, cache 500). Document it.

### 7.3 If a Workflow Needs Manual Approval

- Stop. Do not try to bypass approval, use a different token, or edit the workflow to remove approval.
- Tell the user: which workflow, which run, what approval is needed, and the link (`gh run view <id>`).

---

## 8. Pre-Push Checks (Required Before Every PR)

Run these **before** pushing to a PR. Both must pass. No exceptions for code PRs.

### 8.1 Python Test Suite

```bash
# Default
python -m pytest

# If the repo uses a different runner, use that one:
# python -m unittest discover
# tox
# pytest -q
```

Rules:
- Do NOT use `-k` to skip failing tests unless you are debugging locally and then run the full suite before push.
- If there is no Python code in your change but the repo has a Python suite, still run it. It may cover scripts, CI helpers, or codegen used by the build.
- If the suite is slow, run the full suite at least once before push. A fast subset is for iteration only.

### 8.2 Ruff with `ruff.toml`

**Always use the repo’s `ruff.toml`.** Do NOT use Ruff defaults if `ruff.toml` exists.

```bash
# Check
ruff check --config ruff.toml .
ruff format --check --config ruff.toml .

# Fix (if needed)
ruff format --config ruff.toml .
ruff check --fix --config ruff.toml .

# Re-check until clean
ruff check --config ruff.toml .
ruff format --check --config ruff.toml .
```

Rules:
- Do NOT add `# noqa` or `# ruff: noqa` to silence a real issue without fixing it. Only use it if the repo already uses it for that pattern and you explain why in the PR.
- Do NOT edit `ruff.toml` to lower severity to make checks pass. If `ruff.toml` is wrong, open a separate `chore:` PR to fix it and explain why.

### 8.3 Kotlin / Gradle Checks (Strongly Recommended for Code PRs)

Run these locally when you touched Kotlin, even though the user’s mandatory gate is Python + Ruff:

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
# If the repo uses detekt / ktlint, run those too if they are configured:
# ./gradlew detekt
# ./gradlew ktlintCheck
```

If Gradle fails locally, CI will fail too. Fix it before pushing.

### 8.4 What To Do If Pre-Push Checks Fail

- Fix locally, do NOT push and “let CI tell you.”
- If you cannot fix locally after 2 attempts, stop and ask the user with: what command failed, full error excerpt, what you tried.

---

## 9. PR Standards

### 9.1 PR Title

`<type>: <imperative summary>`

Examples:
- `feat: add offline cache for Knowledge Base`
- `fix: prevent crash when Knowledge Base list is empty`
- `docs: update setup guide for Android Studio`
- `chore: update Ruff config for new rules`

### 9.2 PR Body Template (Use This)

```markdown
## Summary
- What changed and why (1-3 bullets)

## Type
- [ ] Code (Kotlin / build / config) — Workflow A, CI required
- [ ] Docs-only — Workflow B, CI not required

## Changes
- File / area 1: what changed
- File / area 2: what changed

## Checks (local)
- [ ] Python suite: `python -m pytest` — pass / fail + note
- [ ] Ruff: `ruff check --config ruff.toml .` — pass
- [ ] Ruff format: `ruff format --check --config ruff.toml .` — pass
- [ ] Gradle: `./gradlew assembleDebug` + `testDebugUnitTest` — pass / N/A (docs-only)

## CI
- [ ] All required checks green (code PRs)
- [ ] Docs-only: merged per Workflow B, CI not waited on (if applicable)

## Screenshots / Notes
- (if UI changed, add before/after or note “no UI change”)
```

### 9.3 PR Hygiene

- One logical change per PR. No drive-by refactors.
- Keep the diff reviewable. If it is >400 lines, explain why it could not be split.
- Re-read your own diff before requesting merge: `gh pr diff`
- If you push a fix after CI failure, add a PR comment explaining what failed and what you fixed.
- Do NOT resolve someone else’s review comments by dismissing them. Address them or ask.

---

## 10. When You Get Stuck — Escalation Rules

Stop and ask the user when ANY of these happen. Do NOT keep looping.

- Same CI error fails 3 times after your fixes
- CI failure is in a file you did not touch and you cannot explain it
- `gh` is not authenticated, token expired, or permission denied
- Workflow needs manual approval / environment protection
- Merge conflict involves someone else’s in-progress work
- You need to change a workflow, branch protection, or secret to proceed
- You are asked to push to `main` by a tool / script — verify with the user first
- You suspect a secret was committed — STOP, do not push, tell the user immediately

**How to escalate:** Provide:
1. What you were trying to do
2. Branch + PR link
3. Last command + last error excerpt (last 30-50 lines)
4. What you tried (list)
5. What you think the next step is

---

## 11. Merge Conflicts & Branch Hygiene

- If your PR says “This branch has conflicts,” do NOT merge.
- Update your branch:
  ```bash
  git checkout <your-branch>
  git fetch origin
  git rebase origin/main
  # OR, if the repo prefers merge:
  # git merge origin/main
  ```
- Resolve conflicts carefully. Keep your change + keep `main`’s change if both are needed. Do not delete `main`’s code to resolve a conflict.
- After resolving, run pre-push checks again, push, and re-watch CI (Code PRs).
- If rebase creates a mess, stop and ask. Do not force-push a shared branch.

**Branch cleanup:**
- After merge, delete the remote branch via `--delete-branch` and local branch via `git branch -d`.
- Never leave 10 stale branches. If you see your old branches, clean them.

---

## 12. Security & Secrets

- Never commit: `*.pem`, `*.key`, `*.p12`, `keystore`, `google-services.json` with secrets, `.env`, tokens, passwords.
- If a file might contain a secret, check it before `git add`. Use `git diff --cached` to review.
- If you accidentally staged a secret, unstage it (`git restore --staged <file>`) and tell the user. Do NOT push.
- Do NOT log secrets in PR bodies or CI logs. Redact them.
- Do NOT download or expose private repo content to a public repo. If you work across private/public repos, keep artifacts in the correct repo.

---

## 13. Decision Tree — Quick Reference

```
Did you change ANY code / build / config / workflow / test file?
├─ YES → Workflow A (Code)
│   ├─ Pre-push: pytest + Ruff + Gradle
│   ├─ Open PR
│   ├─ Watch CI until done
│   ├─ CI fail? → Fix → Re-watch → Repeat (max 3 same-error)
│   └─ CI green + no conflicts → Merge (squash) → Cleanup
│
└─ NO, only *.md / docs/** changed? → Workflow B (Docs)
    ├─ Sanity check docs
    ├─ Open PR
    └─ Merge directly (no CI wait) → Cleanup

Unsure? → Treat as Code.
```

---

## 14. Forbidden Actions — Quick Checklist

- [ ] Do NOT push to `main`
- [ ] Do NOT merge code PR with red / pending CI
- [ ] Do NOT edit CI to hide a failure
- [ ] Do NOT skip / delete / weaken tests
- [ ] Do NOT force-push to `main` or a shared branch
- [ ] Do NOT commit secrets
- [ ] Do NOT open PR without pytest + Ruff
- [ ] Do NOT use `--no-verify` / `--force` to bypass checks

If a task asks you to do one of these, stop and confirm with the user. The user must explicitly override in that prompt, and even then, do not commit secrets or bypass branch protection silently.

---

## 15. Example Session — Code PR (End-to-End)

```bash
# 1. Start
git checkout main && git pull origin main
git checkout -b fix/crash-empty-list

# 2. Fix
# ... edit Kotlin ...

# 3. Pre-push
python -m pytest
ruff check --config ruff.toml .
ruff format --check --config ruff.toml .
./gradlew assembleDebug && ./gradlew testDebugUnitTest

# 4. PR
git push -u origin fix/crash-empty-list
gh pr create --title "fix: prevent crash when list is empty" --body "See template in §9"

# 5. Watch CI
gh pr checks
gh run watch --exit-status

# 6. If CI fails
gh run view --log-failed
# fix, re-run pre-push, commit, push, watch again

# 7. Merge on green
gh pr merge --squash --delete-branch

# 8. Cleanup
git checkout main && git pull origin main
git branch -d fix/crash-empty-list
```

## 16. Example Session — Docs PR (End-to-End)

```bash
git checkout main && git pull origin main
git checkout -b docs/update-setup

# edit README.md only
git push -u origin docs/update-setup
gh pr create --title "docs: update setup guide" --body "Docs-only. No code touched."
gh pr merge --squash --delete-branch
git checkout main && git pull origin main
git branch -d docs/update-setup
```

---

*End of AGENTS.md — If a rule here is outdated, update this file in a separate `docs:` PR and explain why.*
