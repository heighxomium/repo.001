---
name: feature-flags-and-remote-config
description: "Defines feature flags and remote config with defaults for offline, staged rollout, and kill switches without app updates."
---

# Feature Flags And Remote Config

## Instructions

- Give each flag a documented owner, purpose, safe default, and retirement plan.
- Make offline and failure behavior deterministic; validate remote values and never place secrets in remote config delivered to clients.
- Support staged rollout and kill switches where the provider allows, and test enabled, disabled, and unavailable states.

## Detailed workflow

1. Record flag key, owner, purpose, default, rollout audience, dependencies, and planned removal date; prefer safe behavior when configuration is missing.
2. Validate remote values and cache according to an explicit freshness policy. Treat client-delivered flags as public and do not use them as the sole authorization control.
3. Provide deterministic offline behavior and a server-side kill switch where supported; avoid branching throughout the codebase by centralizing flag access.

## Verification and completion

Test enabled, disabled, invalid, stale, offline, and rollout-change paths. Verify the kill switch and remove obsolete flags after rollout.
