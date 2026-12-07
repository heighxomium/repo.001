---
name: local-storage-room-datastore
description: "Defines Room, DataStore, and cache strategy, with migrations, schema checks, and clear rules for what lives locally versus remotely."
---

# Local Storage Room Datastore

## Instructions

- Use Room for structured relational data and DataStore for small settings, following existing project conventions.
- Define source of truth, caching and retention rules, and keep sensitive data out of unprotected storage.
- Provide explicit Room migrations and schema checks; test upgrades and recovery from invalid or missing cache.

## Detailed workflow

1. Classify data by structure, sensitivity, lifetime, source of truth, and offline needs. Use Room for relational records and DataStore for small preference-like values.
2. Define atomic update and invalidation behavior; avoid storing secrets in ordinary preferences or databases without an appropriate security design.
3. Version Room schemas, export schemas where supported, and write explicit migrations. Avoid destructive migration unless data loss is accepted and documented.

## Verification and completion

Test fresh install, each supported upgrade path, concurrent writes, corrupt or absent data, and offline reads. Verify migrations preserve required records.
