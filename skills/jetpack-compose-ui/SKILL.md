---
name: jetpack-compose-ui
description: "Builds Compose-first UI with Material 3 theming, state hoisting, reusable components, previews, and responsive layouts, and avoids XML unless there is a specific reason."
---

# Jetpack Compose Ui

## Instructions

- Build with Compose and Material 3; use XML only for an explicit interoperability or platform need.
- Hoist state and events, extract reusable components, and provide representative previews.
- Adapt layouts to available window space and test relevant screen sizes and state variations.

## Detailed workflow

1. Inspect the existing theme, navigation, and screen contracts before building. Separate stateful route wiring from stateless content where practical.
2. Use stable keys for dynamic lists and rememberSaveable only for small, saveable UI state. Collect flows with lifecycle awareness and avoid side effects during composition.
3. Preview representative content, empty, long-text, dark-mode, and narrow layouts using sample data; do not require real network or a production ViewModel in previews.

## Verification and completion

Exercise interaction, state restoration, accessibility semantics, and screen resizing. Check that previews and UI tests cover the states actually introduced.
