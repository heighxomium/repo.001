---
name: kotlin-android-architecture
description: "Enforces MVVM, single-activity structure, clean separation of UI, domain, and data layers, and idiomatic Kotlin with null safety, coroutines, and Flow."
---

# Kotlin Android Architecture

## Instructions

- Default to a single activity and MVVM; separate presentation, domain, and data responsibilities where useful.
- Use lifecycle-aware coroutines, immutable models, explicit null handling, and Flow for asynchronous streams. Inject dependencies rather than hiding them in UI code.
- Respect existing architecture and explain any necessary deviation; avoid introducing layers without a clear responsibility.

## Detailed workflow

1. Trace the user action from composable to ViewModel, use case where justified, repository interface, and data source; map data models to domain or UI models at boundaries.
2. Expose one-way events and state; use viewModelScope for screen work and avoid retaining Activity or View references in longer-lived objects.
3. Use a single activity as the default, not a mandate to replace existing activities, deep links, services, or platform entry points. Preserve cancellation and handle failures at an appropriate boundary.

## Verification and completion

Test mapping and business decisions without Android UI; verify lifecycle recreation, cancellation, and repository failures. Confirm the dependency direction and that UI does not directly own persistence or networking.
