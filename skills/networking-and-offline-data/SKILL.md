---
name: networking-and-offline-data
description: "Handles fetching remote data.json, caching, offline fallback, retry, timeouts, and clear error states, and verifies behavior through runner logs rather than visiting the URL directly when it is outside the allowlist."
---

# Networking And Offline Data

## Instructions

- Fetch remote JSON through an injectable client with explicit timeouts, bounded retry/backoff, and cancellation.
- Persist the last valid response and expose freshness, loading, offline, and actionable error states; never overwrite valid cache with invalid data.
- If an endpoint is outside the allowlist, use authorized runner logs or ask for access or pasted data; do not claim direct verification.

## Detailed workflow

1. Define the endpoint contract, cache source of truth, freshness policy, and UI state before implementation. Keep network and persistence behind injectable interfaces.
2. Set connect/read timeouts and retry only transient failures with bounded exponential backoff and jitter; do not retry permanent authorization or schema errors indefinitely.
3. Validate parsed data before atomically replacing the last known good cache. On offline or refresh failure, serve stale data when allowed and expose its age and recovery action.

## Verification and completion

Test successful refresh, timeout, transient retry, malformed JSON, unauthorized response, offline startup, stale cache, and cancellation using fakes or a controlled server. Report runner evidence.
