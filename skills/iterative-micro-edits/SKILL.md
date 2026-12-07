---
name: iterative-micro-edits
description: "Applies only the specific micro-adjustment requested, keeps all other features unchanged, and keeps the edit loop tight."
---

# Iterative Micro Edits

## Instructions

- Identify the precise requested adjustment and change the smallest relevant surface.
- Preserve unrelated behavior, assets, formatting, and layout; do not bundle speculative improvements.
- Verify the affected behavior and report the change and any unverified aspects briefly.

## Detailed workflow

1. Restate the requested change internally, identify the minimum affected files, and note nearby behavior that must remain unchanged.
2. Apply the smallest coherent edit; do not opportunistically reformat, rename, redesign, update dependencies, or remove existing functionality.
3. If the request has materially different interpretations, ask a focused question. If the minimal change exposes an unrelated issue, report it separately instead of silently fixing it.

## Verification and completion

Inspect the complete diff and test the changed behavior plus its immediate regression surface. Report precise edits and any checks that could not be run.
