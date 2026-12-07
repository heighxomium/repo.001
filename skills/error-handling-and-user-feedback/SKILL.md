---
name: error-handling-and-user-feedback
description: "Maps network and data errors to user-facing messages with retry, avoids showing stack traces, and keeps error states consistent."
---

# Error Handling And User Feedback

## Instructions

- Map transport, authentication, parsing, and storage failures to actionable, localized user-facing states.
- Offer retry only when meaningful, preserve usable cached data, and avoid exposing stack traces or sensitive details.
- Log diagnostic context securely and test recovery and repeated failures.

## Detailed workflow

1. Classify failures into actionable categories such as connectivity, authentication, permission, invalid data, and unexpected errors without exposing internal details.
2. Map each category to localized copy, recovery actions, and retry policy; preserve user input and existing good data when operations fail.
3. Log diagnostic identifiers and sanitized context for debugging, but never display stack traces, secrets, or private server responses to users.

## Verification and completion

Test recoverable and permanent failures, retry success and exhaustion, offline fallback, and accessibility of error feedback.
