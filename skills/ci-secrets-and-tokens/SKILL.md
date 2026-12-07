---
name: ci-secrets-and-tokens
description: "Requires tokens and keys to live in CI Secrets, never in code or commit history, with minimal scopes and rotation when exposed."
---

# Ci Secrets And Tokens

## Instructions

- Store CI credentials only in the platform secret store and grant minimum necessary scope and lifetime.
- Do not print, commit, embed in URLs, or bake credentials into build artifacts; use masked inputs and environment variables carefully.
- If exposed, revoke and rotate promptly, then follow repository incident and history-remediation procedures.

## Detailed workflow

1. Identify each workflow’s required permissions and scope credentials to the minimum repository, operation, and lifetime. Prefer platform-issued short-lived tokens where supported.
2. Store credentials in the CI secret manager; do not embed them in source, artifact contents, command-line URLs, debug output, or pull request text.
3. If exposure is suspected, revoke or rotate first, assess access and downstream impact, then follow authorized incident response and history cleanup procedures.

## Verification and completion

Review workflow permissions, secret use, log redaction, and artifact contents; test failure behavior without disclosing secret values.
