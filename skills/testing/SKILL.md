---
name: testing
description: "Writes unit tests for ViewModels and repositories, and Compose UI tests for navigation, cards, and detail screens, with testable dependencies."
---

# Testing

## Instructions

- Unit test ViewModels, repositories, and state transitions with fakes and controlled coroutine dispatchers.
- Write Compose UI tests for navigation, cards, detail screens, and meaningful loading and error states.
- Make dependencies injectable and report which tests actually ran on the runner.

## Detailed workflow

1. Identify critical contracts and choose the narrowest test level: pure unit tests for transformations, integration tests for persistence or network boundaries, and Compose tests for user interactions.
2. Inject clocks, dispatchers, repositories, and clients as appropriate; use deterministic fakes and coroutine test scheduling rather than sleeps or real external services.
3. Assert observable behavior, not implementation details. Include negative cases, lifecycle or navigation changes, and regression coverage for the reported defect.

## Verification and completion

Run the relevant configured runner tasks and report task names and results. Distinguish passing, failing, skipped, and unrun tests; never infer success from compilation alone.
