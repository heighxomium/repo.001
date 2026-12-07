---
name: agent-editing-discipline
description: "Requires small atomic commits, no unrelated changes in a PR, waiting for the runner result after each edit, and a short explanation of what changed and why."
---

# Agent Editing Discipline

## Instructions

- Inspect the relevant code first, make a focused change, and review the diff for unrelated edits.
- Run the applicable runner checks and wait for completion before claiming success; explain any checks that could not run.
- When commits are requested, make small atomic commits; do not create commits or PRs without authorization.

## Detailed workflow

1. Read relevant files, confirm paths and branch status, then define a minimal change and its verification before editing.
2. Avoid unrelated formatting, dependency updates, or broad refactors. Preserve user changes and inspect the entire diff for accidental or sensitive content.
3. Use the configured runner and wait for applicable checks to finish. Create small atomic commits only when authorized and explain what changed and why.

## Verification and completion

Report exact runner results and limitations; if checks were not run, say so. Never represent a pending or unavailable run as passing.
