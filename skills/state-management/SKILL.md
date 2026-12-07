---
name: state-management
description: "Uses ViewModel and immutable UI state, exposes state with StateFlow, and keeps business logic out of composables."
---

# State Management

## Instructions

- Own screen state in a ViewModel as immutable UI state exposed through StateFlow.
- Handle events and business logic outside composables; collect state lifecycle-aware and keep ephemeral UI state local when appropriate.
- Model loading, content, empty, and errors explicitly and test state transitions with controlled dependencies.

## Detailed workflow

1. Define a single immutable screen state and explicit events for user actions; keep derived values in a clear owner rather than duplicating sources of truth.
2. Use StateFlow with lifecycle-aware collection, update state atomically, and make long-running work cancellable. Represent one-off effects separately and define their delivery semantics.
3. Restore only necessary state using SavedStateHandle or saveable UI state; avoid persisting transient errors or large objects without a requirement.

## Verification and completion

Test initial, loading, success, empty, failure, retry, cancellation, and restoration transitions. Verify state survives expected lifecycle changes without duplicate effects.
