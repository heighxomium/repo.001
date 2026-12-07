---
name: offline-sync-and-conflict
description: "Defines offline-first sync with queueing, idempotency, conflict resolution, and clear sync status in UI."
---

# Offline Sync And Conflict

## Instructions

- Define the local source of truth, durable pending-operation queue, and clear sync status.
- Use idempotency keys or equivalent server support, bounded retries, and explicit ordering; do not assume exactly-once delivery.
- Specify and test conflict resolution, deletion, reconnect, and permanent failure behavior for the actual backend.

## Detailed workflow

1. Define which side owns each field, how local changes are persisted, and when sync occurs. Store queued operations durably with stable identifiers.
2. Use server-supported idempotency, bounded retry with backoff, and explicit ordering where required. Model conflict resolution using versions, timestamps only when reliable, or user choice as appropriate.
3. Handle deletions with tombstones or an equivalent protocol, authentication expiry, permanent rejection, and restart recovery; communicate pending and failed states to users.

## Verification and completion

Test duplicate delivery, concurrent edits, offline restart, deletion, partial success, retries, and server conflict responses. Document assumptions about backend guarantees.
