---
name: runner-and-ci
description: "Defines CI checks for build, test, and lint on every PR, treats the runner as the compiler, watches the run to completion, and treats a green run as the only proof a build passes."
---

# Runner And Ci

## Instructions

- Use the configured CI runner as the authoritative compiler and run applicable build, test, and lint checks on pull requests.
- Watch the relevant run to completion and inspect failing logs; distinguish a green run from skipped or unavailable checks.
- Never claim a build passed without a completed successful run for the relevant revision.

## Detailed workflow

1. Identify the configured runner, workflow triggers, target revision, and applicable build, lint, and test tasks before making claims.
2. Start or observe the authorized run, wait for completion, and inspect logs for failures, skipped jobs, missing artifacts, or conditional steps. Treat local results as supplemental when runner proof is required.
3. Fix the underlying failure in scope and rerun relevant checks; never expose secrets in logs or change CI policy merely to manufacture a green result.

## Verification and completion

Record run identity, commit, job outcomes, and skipped checks. A completed green run proves only the checks actually executed, not all possible configurations.
