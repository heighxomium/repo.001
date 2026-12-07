---
name: performance-and-accessibility
description: "Covers startup time, recomposition, image size, list performance, and memory, plus content descriptions, contrast, font scaling, focus order, and large touch targets."
---

# Performance And Accessibility

## Instructions

- Measure startup, recompositions, list scrolling, image memory, and other relevant bottlenecks before optimizing.
- Use stable state, lazy lists and appropriately sized images when warranted; verify improvements rather than guessing.
- Check meaningful content descriptions, contrast, scalable text, focus order, and touch targets, including assistive technology behavior.

## Detailed workflow

1. Establish a reproducible baseline on representative devices or configurations before optimizing startup, frame time, memory, network, or battery use.
2. Profile expensive composition, unstable list keys, blocking main-thread work, image decoding, and unnecessary allocations; change only confirmed bottlenecks.
3. Provide meaningful semantics and content descriptions, minimum practical touch targets, sufficient contrast, adaptable text, logical focus order, and accessible loading/error announcements.

## Verification and completion

Compare measurements before and after where possible. Test screen reader traversal, large font scale, keyboard focus, contrast, and scrolling with representative content.
