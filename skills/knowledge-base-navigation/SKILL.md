---
name: knowledge-base-navigation
description: "Enforces precise terms: card for each box inside Knowledge Base, detail screen for the page opened on tap, screen for Knowledge Base itself, and navigate for the transition, with a separate screen per card."
---

# Knowledge Base Navigation

## Instructions

- Use “screen” for Knowledge Base, “card” for each box, “detail screen” for the destination, and “navigate” for the transition.
- Give each card its own identifiable detail screen or route and pass only the data needed to identify it.
- Verify each card opens its intended destination and back navigation returns to the Knowledge Base.

## Detailed workflow

1. Inventory every card and its destination identifier; confirm the content source and expected back-stack behavior before editing.
2. Define a distinct route or distinct parameterized detail destination for each card, with appropriate title and content. Handle unknown or removed identifiers with a safe fallback.
3. Use navigation callbacks rather than coupling reusable cards to a navigation controller. Preserve navigation state on recreation and support deep links only when requested.

## Verification and completion

Test each card-to-destination mapping, unique detail content, back navigation, unknown identifiers, and restored state. Do not claim distinct screens if multiple cards accidentally open identical content.
