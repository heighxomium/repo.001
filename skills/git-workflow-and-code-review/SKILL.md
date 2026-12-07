---
name: git-workflow-and-code-review
description: "Defines branching, commit style, PR checks, and review rules for keeping a public codebase clean and forkable but not reusable elsewhere."
---

# Git Workflow And Code Review

## Instructions

- Follow the active branch and repository instructions; never commit directly to main when a feature branch is required.
- Keep changes focused, review diffs for secrets and unrelated edits, and use the established commit style.
- Run or request relevant PR checks, document verification, and respect the actual repository license rather than assuming a public repo restricts reuse.

## Detailed workflow

1. Inspect branch status and diff before editing; honor the active branch and any higher-priority repository or session constraints.
2. Keep commits and PRs focused and review behavior, tests, security, compatibility, and documentation. Do not commit, push, merge, or create PRs without the required authorization.
3. Check the actual license and platform policy when discussing forks and reuse; avoid presenting review rules as a technical barrier to copying.

## Verification and completion

Confirm the intended branch, changed files, secret-free diff, and CI outcomes. Summarize risks and unresolved review points rather than overstating approval.
