---
name: private-repo-access
description: "Defines how to access a private repo with a scoped token, treats a 404 on a private raw URL as an auth problem, and keeps private repo content separate from the public repo."
---

# Private Repo Access

## Instructions

- Use authorized access and a minimally scoped token supplied through a secure credential mechanism; never put it in a committed URL.
- A private raw URL returning 404 may conceal an authorization failure, but also check the repository, revision, and path.
- Keep private content out of public repositories and logs unless explicitly authorized.

## Detailed workflow

1. Verify the exact repository, ref, and path and confirm the principal has access before interpreting a 404. Private hosts may deliberately mask unauthorized resources.
2. Use a supported authenticated client and a minimally scoped credential from an approved secret mechanism; avoid tokens in command arguments, URLs, and logs.
3. Do not copy private code, data, or metadata into public artifacts without explicit permission. Request access through the approved process when necessary.

## Verification and completion

Test access with a non-sensitive operation and report only status and relevant path information; never reveal credentials or private response bodies.
