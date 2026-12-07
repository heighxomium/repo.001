---
name: media-and-image-loading
description: "Defines Coil image loading, caching, placeholders, vector drawables, adaptive icons, and asset sizing for all densities."
---

# Media And Image Loading

## Instructions

- Use the existing image loader or Coil for remote images with bounded caching, placeholders, and failure states.
- Choose appropriately sized assets and densities, vector drawables where suitable, and compliant adaptive icons.
- Preserve supplied exact-copy assets when required and avoid unnecessary conversions or oversized bitmaps.

## Detailed workflow

1. Identify whether an asset is remote, bundled, exact-copy, vector, or density-specific, then use the existing loading and caching conventions.
2. Size requests for the display target and provide meaningful placeholder, loading, and error behavior. Avoid decoding full-resolution images when a smaller size suffices.
3. Keep exact-copy supplied assets unchanged; create adaptive icons and density variants only when needed and approved. Define content descriptions or mark decorative imagery accordingly.

## Verification and completion

Test slow, failed, cached, and offline loads, representative densities, transparency, and accessibility semantics. Compare supplied originals when fidelity is required.
