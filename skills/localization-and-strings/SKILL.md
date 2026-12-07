---
name: localization-and-strings
description: "Requires all user-visible text in strings.xml with no hardcoded strings, handles plurals, formatting, and RTL, and keeps keys consistent."
---

# Localization And Strings

## Instructions

- Place user-visible text in Android string resources; reuse consistent, descriptive keys.
- Use plurals and positional formatting instead of concatenation; avoid translating machine identifiers.
- Check RTL layout, text expansion, locale-aware formatting, and accessibility labels.

## Detailed workflow

1. Move user-facing labels, errors, accessibility descriptions, and notification text into resources using consistent keys and translator context where helpful.
2. Use Android plurals for quantity-sensitive strings and positional placeholders for reorderable arguments. Format dates, numbers, and currencies with locale-aware APIs.
3. Use start/end instead of left/right for directional layouts; keep protocol values, IDs, and untranslatable brand names separate from localized text.

## Verification and completion

Test a long-string locale, RTL layout, plural quantities, formatted placeholders, and missing translations; verify no user-visible messages are accidentally hardcoded.
