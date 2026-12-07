---
name: image-asset-fidelity
description: "Copies provided icons and images exactly pixel-for-pixel without AI redrawing or smoothing, and confirms exact-copy vs restyle before editing."
---

# Image Asset Fidelity

## Instructions

- When exact reproduction is requested, copy original image bytes without redrawing, resampling, compression, smoothing, or format conversion.
- Ask whether exact copy or restyling is intended before making an ambiguous visual edit.
- Verify byte equality or a matching cryptographic hash for exact copies; preserve originals and document any required transformations.

## Detailed workflow

1. Identify the original file, target path, and whether exact bytes or a deliberately transformed asset are required before changing anything.
2. For an exact copy, use a byte-preserving file copy and avoid opening and re-exporting through tools that alter metadata, dimensions, transparency, or color profiles.
3. If platform resource constraints require a conversion or density variant, explain the tradeoff and obtain approval when it conflicts with exact fidelity. Keep the original intact.

## Verification and completion

Compare SHA-256 hashes and dimensions for byte-identical copies; if transformation is approved, compare appearance and transparency separately and disclose that hashes will differ.
