---
name: allowlist-aware-web-access
description: "Defines how an agentic coder works under an allowlist: never assumes an arbitrary URL can be fetched, prefers in-repo files, repo host content, and runner logs, and when a URL is blocked asks for pasted content or an allowlist addition instead of guessing."
---

# Allowlist Aware Web Access

## Instructions

- Check whether a host is allowed before relying on network access; never assume arbitrary URLs are reachable.
- Prefer existing repository files, authorized repository-host content, and runner logs.
- If blocked, ask for the content or an allowlist change; report the limitation and do not invent what the resource contains.

## Detailed workflow

1. Check the actual host allowlist and available repo-host or local resources before attempting to retrieve external material.
2. Prefer in-repo specifications, existing dependency metadata, authorized host APIs, and runner output. Do not use proxy or alternate routes to bypass a restriction.
3. When access is blocked, request pasted content or a permitted host change; label unverified assumptions and continue with independent work where possible.

## Verification and completion

Report what was and was not accessible and which claims were verified. Avoid fabricating documentation, endpoint responses, or build results.
