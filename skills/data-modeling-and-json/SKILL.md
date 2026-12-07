---
name: data-modeling-and-json
description: "Defines data models for data.json with kotlinx.serialization or Moshi, schema validation, defaults for missing fields, and backward compatibility."
---

# Data Modeling And Json

## Instructions

- Model the actual JSON schema with the project’s serializer, such as kotlinx.serialization or Moshi.
- Define required fields, safe defaults, unknown-field policy, and validation deliberately; preserve backward compatibility when possible.
- Test missing, malformed, unknown, and older payloads and prevent invalid responses from replacing good cached data.

## Detailed workflow

1. Inspect representative payloads or the documented schema before defining models. Identify required versus optional fields, nullability, defaults, and versioning rules.
2. Configure the existing serializer deliberately for unknown fields and malformed input; validate semantic constraints after decoding and map transport models to domain models.
3. Define compatibility behavior for missing, added, renamed, and invalid fields. Do not silently substitute a default when it could hide corruption or change meaning.

## Verification and completion

Test representative and legacy payloads, missing required fields, nulls, unknown properties, invalid values, and malformed input. Verify invalid responses cannot replace valid cached data.
