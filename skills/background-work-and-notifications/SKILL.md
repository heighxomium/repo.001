---
name: background-work-and-notifications
description: "Defines WorkManager, foreground services, notifications, permissions, and battery-safe scheduling for background tasks."
---

# Background Work And Notifications

## Instructions

- Use WorkManager for deferrable persistent work with appropriate constraints, retries, and battery-aware scheduling.
- Use foreground services only when justified and compliant with the current target Android requirements.
- Handle notification channels, runtime permissions, denial, cancellation, and platform-version differences.

## Detailed workflow

1. Classify the task by urgency, durability, user visibility, and platform restrictions before selecting WorkManager or a foreground service.
2. Set suitable network, charging, and timing constraints; make work idempotent and configure bounded retry/backoff. Avoid exact scheduling unless justified and permitted.
3. Handle notification channels, runtime permissions, foreground-service type and permission requirements for supported Android versions, and denial or cancellation gracefully.

## Verification and completion

Test scheduling, process restart, retries, cancellation, permission denial, and relevant OS versions using controlled workers or platform test tools.
