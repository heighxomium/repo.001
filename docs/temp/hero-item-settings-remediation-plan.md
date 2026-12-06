# Hero, item and settings remediation plan

**Date:** 2026-12-06  
**Status:** Proposed; investigation and implementation have not been completed.

## Problems and planned work

### 1. Collapsible hero lore

Hero Overview currently shows lore expanded. Make Hero Lore a card collapsed by default, with an accessible expand/collapse control and saved state. Preserve the existing text and attribution.

### 2. Collapsible skills

Skills are also fully expanded on Hero Overview. Make Skills a separate card collapsed by default, with an accessible expand/collapse control and saved state. Preserve skill details and priority when expanded.

### 3. Incorrect popular builds

Reported examples include Ice Queen Wand on Hanabi and Masha, and a tank build on Bruno. The current Academy item resolver falls back to the local catalogue by numeric ID when the Academy equipment table lacks an ID. These are separate ID spaces and the fallback can give an incorrect item: Hanabi's `2008`, for example, resolves to Ice Queen Wand via that fallback. This is a likely cause, not yet a verified complete diagnosis.

- Trace the raw source through ingestion, hero association, equipment IDs, ordering and UI resolution. Verify the reported heroes and lane/rank labels against trustworthy source data before changing mappings.
- Replace unsafe assumptions with verified mappings and validation. If the source cannot be verified, show an honest unavailable/unknown state instead of a fabricated item or build.
- Check item usage and statistics, which depend on the same build-to-item mapping. Preserve accurate attribution, rates and source limitations; do not call unverified recommendations measured popular builds.

### 4. Missing bundled icons in popular builds

Unmatched Academy items currently display text chips rather than catalogue icons, in both expanded and compact builds. Audit the affected IDs, names, bundled assets and equipment variants. Resolve verified items and variants to appropriate bundled icons; retain a clear fallback where no reliable mapping or asset exists. Keep item navigation correct and avoid displaying a misleading icon.

### 5. Flawed item build paths

The Item Build Path tab renders a flat list with arrows between components, rather than showing how lower-tier components combine. Audit existing recipes against a reliable source appropriate to the app's patch; check whether the available data supports full recipes, quantities and nested tiers.

Represent verified component relationships and quantities, then render a navigable build tree with branching, nested prerequisites and a separate builds-into section. Handle base items, repeated components, missing or incomplete data and malformed/cyclic relationships safely; don't invent recipes. Preserve usability on small screens.

### 6. Settings cards

Put Floating Guide and Startup Permissions in their own separate, individually expandable cards, collapsed by default, matching the existing Security and Integrity card interaction. Preserve all controls, permission flows and behavior; provide accessible state and saved expansion state.

## Implementation order and verification

1. Trace and validate build and recipe data sources and identifier mappings; establish fixtures for the reported failures before changing the UI.
2. Fix build resolution and bundled icon handling, then repair verified recipe data and render the build tree.
3. Implement the hero and settings collapsible cards without altering their existing functionality.
4. Add regression tests for Hanabi, Masha and Bruno, ID collisions and unknown IDs; item usage, icon and variant resolution; branching, quantities, base/missing/cyclic recipes; and default, toggled and restored card states. Run relevant existing tests and manually check hero, item and settings screens, including narrow displays and accessibility.

This is a plan only. Source availability, recipe completeness and exact mappings must be confirmed during implementation. No refactoring or feature changes are included in this document.
