---
name: branch-and-pr-flow
description: "Requires work on a feature branch, never direct commits to main, with small focused PRs that include a summary, files changed, and how it was verified."
---

# Branch And Pr Flow

## Instructions

- Use the current authorized feature branch; never work directly on main when that is prohibited.
- Keep pull requests small and focused; include a summary, changed files, and actual verification results.
- Create commits or pull requests only when authorized and follow repository-specific branch and review rules.

## Detailed workflow

1. Inspect the current branch and base before work; use the authorized feature branch and respect any fixed-branch restrictions.
2. Keep a PR cohesive, with problem, solution, changed files, verification, and known risks. Link an existing issue if relevant and authorized.
3. Commit and push only when requested or authorized; never rewrite history, merge, or change the target branch without appropriate permission.

## Verification and completion

Check the remote PR head and base, the diff, and relevant CI results. If checks are pending or inaccessible, describe their status accurately.
