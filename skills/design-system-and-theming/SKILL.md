---
name: design-system-and-theming
description: "Defines design tokens for color, typography, shape, and spacing, enforces Material 3 theme with dark and light modes, and forbids hardcoded colors or dimens in composables."
---

# Design System And Theming

## Instructions

- Define or reuse Material 3 color, typography, shape, and spacing tokens for light and dark themes.
- Read design values through theme or shared tokens rather than scattering hardcoded colors and dimensions in composables.
- Check contrast and component consistency in both themes and respect existing project conventions.

## Detailed workflow

1. Inventory existing Material 3 theme, color roles, typography, shapes, and spacing conventions before adding new tokens.
2. Define semantic tokens rather than screen-specific magic values and provide appropriate light and dark variants. Reuse established dimensions; allow justified local values when a shared token adds no value.
3. Use theme roles and shared dimensions in composables, avoiding hardcoded presentation constants that undermine consistency. Preserve accessible contrast and platform dynamic-color behavior if supported.

## Verification and completion

Review representative screens in light/dark modes, large text, and different window sizes; verify contrast and avoid visual regressions.
