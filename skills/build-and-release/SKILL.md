---
name: build-and-release
description: "Manages Gradle, flavors, versioning, signing, release notes, and Play Store checks, with release artifacts built only on the runner."
---

# Build And Release

## Instructions

- Maintain Gradle configuration, flavors, version code and version name consistently with project conventions.
- Keep signing credentials in CI secrets and sign only in an authorized release workflow; never commit keys.
- Build release artifacts on the runner, inspect logs, and verify release notes and applicable Play Console requirements.

## Detailed workflow

1. Inspect Gradle wrapper, SDK versions, variants, versioning policy, and existing release workflow before changing build configuration.
2. Keep signing material in protected CI secrets, restrict release permissions, and ensure the signing key never lands in source or logs. Increment version codes according to the distribution channel.
3. Build the requested release artifact on the authorized runner, retain provenance and mapping files securely, and prepare release notes and applicable store declarations.

## Verification and completion

Inspect completed runner logs and artifact metadata; verify minified startup, signing identity, version, and release configuration. Report unperformed Play Console checks explicitly.
