---
name: docs-management
description: "Defines where docs live, how they link to code, and when to update them, and keeps docs self-contained in the repo because external fetching may be allowlist-limited."
---

# Docs Management

## Instructions

- Keep project documentation in the repository, following existing conventions or a clear docs directory.
- Link guidance to relevant code and update it when behavior, setup, architecture, or operations change.
- Make essential instructions self-contained; do not depend on access to non-allowlisted external resources.

## Detailed workflow

1. Locate existing README, docs, and adjacent code documentation before choosing a destination; avoid duplicating an established source of truth.
2. Document prerequisites, exact commands, configuration, expected results, troubleshooting, and relevant security cautions without copying secrets.
3. Link to actual in-repo paths and revise documentation in the same change as behavior. Mark external references as optional when network access may be restricted.

## Verification and completion

Check local links and commands against the repository; distinguish tested instructions from examples and remove stale or conflicting guidance.
