---
name: security-hardening
description: "Applies free open source hardening including R8, safe ProGuard rules, and reverse proxy options like Caddy, without relying on secrecy in the client."
---

# Security Hardening

## Instructions

- Apply least privilege, validated inputs, HTTPS, safe logging, and up-to-date dependencies; never rely on client secrecy.
- Enable and test R8 for release with minimal keep rules, mapping-file retention, and regression checks.
- Consider a maintained reverse proxy such as Caddy when server-side TLS or access controls are needed; configure it for the actual deployment.

## Detailed workflow

1. Inventory data, entry points, dependencies, and threat boundaries first; prioritize fixes by impact and likelihood rather than adding cosmetic protections.
2. Enable TLS, least-privilege permissions, input validation, secure transport defaults, and dependency updates consistent with the project. Avoid logging private information.
3. If enabling R8, add narrow keep rules only for demonstrated reflection or serialization needs; retain mapping files securely. Use a reverse proxy only when its server deployment and access policy are understood.

## Verification and completion

Run release builds and smoke-test minified behavior, networking, serialization, and authentication. Document residual risks; do not promise that obfuscation protects secrets.
