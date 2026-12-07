---
name: analytics-crash-and-privacy
description: "Defines analytics events, crash reporting, and privacy rules, with no PII in logs, clear naming, and consent handling."
---

# Analytics Crash And Privacy

## Instructions

- Define clear, minimal event names and properties aligned to a documented purpose.
- Do not log personal data, secrets, or identifiers without explicit legal and product approval.
- Respect consent, opt-out, retention, and crash-reporting configuration; verify behavior when consent is absent.

## Detailed workflow

1. Document each event’s purpose, owner, trigger, allowed properties, retention, and consent basis before instrumentation.
2. Minimize data; exclude credentials, raw user content, and personal identifiers by default. Prevent accidental collection in crash breadcrumbs, logs, and third-party SDK configuration.
3. Apply consent and opt-out consistently to initialization and event emission; honor platform and applicable policy requirements without making legal guarantees.

## Verification and completion

Test no-consent, consent granted, revoked, and offline behavior using a fake sink. Inspect event payloads and crash configuration for unnecessary sensitive data.
