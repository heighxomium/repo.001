---
name: refactoring-and-migration
description: "Defines safe refactoring in small steps, deprecation handling, migration paths, backward compatibility, and runner verification after each step."
---

# Refactoring And Migration

## Instructions

- Establish current behavior and tests before changing structure; work in small, reviewable steps.
- Preserve public contracts and data compatibility; document deprecations and migration paths where needed.
- Run relevant runner checks after each meaningful step and clearly report incomplete verification.

## Detailed workflow

1. Identify existing behavior, public APIs, persisted formats, and consumers before modifying structure; add characterization tests when coverage is missing.
2. Make small behavior-preserving steps, with adapters or deprecation periods for external consumers as needed. Document rollout and rollback for data or API changes.
3. Keep refactoring separate from feature changes when feasible and avoid deleting compatibility paths before their users are migrated.

## Verification and completion

Run focused tests after each meaningful step and relevant runner checks before completion. Verify migrations, backward compatibility, and any changes to observable behavior.
