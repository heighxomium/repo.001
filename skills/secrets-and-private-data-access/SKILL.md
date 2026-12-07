---
name: secrets-and-private-data-access
description: "Keeps secrets out of source and APKs, explains that DNS cannot mask a hostname, and that private raw repo URLs require a token and will 404 without it."
---

# Secrets And Private Data Access

## Instructions

- Never put secrets in source, logs, version control, app resources, or APKs; assume client-delivered credentials can be extracted.
- Use a trusted backend or scoped, short-lived credentials for protected resources; store CI credentials in the CI secret store.
- DNS does not conceal a hostname. Private raw URLs normally require authorization; a 404 can indicate missing access but can also mean a wrong path or absent resource.

## Detailed workflow

1. Classify each credential and data flow: who holds it, where requests originate, and whether a client can extract the credential.
2. Move privileged calls to a controlled backend where possible; authenticate users and authorize each request. Use CI secret storage and narrowly scoped, short-lived tokens for automation.
3. Treat DNS, hidden endpoint names, build constants, obfuscation, and APK assets as public. Investigate a 404 by checking both permissions and the exact path without exposing credentials.

## Verification and completion

Inspect diffs, logs, configuration, and release artifacts for secrets. Test authorized and unauthorized paths without printing tokens or private content.
