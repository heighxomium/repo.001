# Hero, item and settings remediation plan

**Date:** 2026-12-06  
**Status:** Implemented 2026-12-06 on `arena/05f82ace-repo-001` — all six items; implementation record at the bottom. Kotlin compiles/tests run in CI (`release.yml`), not in the authoring sandbox.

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

---

## Implementation record (2026-12-06)

Branch `arena/05f82ace-repo-001` (from `12342e6`). Python gates run offline in the sandbox: `python3 -m unittest discover -s scripts` (202 tests) and `python3 scripts/validate_assets.py` (passes; one pre-existing warning — six talent names — unchanged). Kotlin was written against the existing patterns but **not compiled locally** (no JDK/Android SDK); the compile gate is `release.yml`'s `ci` job on the pull request.

### Step 1 — trace and validate before touching the UI (fixes the reported failures)

- **Both reported symptoms reproduced and root-caused.** The Academy equipment table bundled until now held only the API's first page (**24 of 184 rows**), because `LiveSource._get` in `scripts/build_academy_assets.py` kept `response[0]` instead of concatenating the paginated `data.records` (the `rone_client.fetch_pages` helper was already correct — the stage simply never used it). With the table that thin, `AcademyData.catalogItemFor` fell back to `itemsById` by numeric id — across two id spaces that overlap numerically. Fixture-grade proof from the bundled catalogue: Hanabi's `2008` (Academy: Corrosion Scythe) resolved to catalogue `2008` = **Ice Queen Wand**; Bruno's `3002/3003/3015` (Academy: Haas' Claws / Berserker's Fury / Malefic Gun) resolved to **Dominance Ice / Antique Cuirass / Valkyrie's Shield** — the reported "tank build". Masha's `2008` was the same Ice Queen Wand bug.
- **The fix is the contract that already shipped in `docs/main/links.md`: name join only.** `catalogItemFor` now looks the id up in the equipment table and joins the table's *published name* to the catalogue with `normalizeAcademyName`; an id the table lacks resolves to nothing (honest chip), never to whichever catalogue row shares its number. `normalizeAcademyName` additionally folds a possessive suffix and a standalone "the" — the two spelling habits the verified data actually shows (`Haas' Claws` ↔ `Haas's Claws`, `Blade of the Heptaseas` ↔ `Blade of the Heptaseas`) — and nothing looser.
- **The full table was rebuilt offline and cross-verified.** Producer pagination fixed (`merge_pages`: first-page envelope + concatenated records, single-page passthrough); the table regenerated from captured Rone Arena responses (`arena.rone.dev/api/academy/equipment` and `/equipment/expanded`) — 184 rows, 152 with expanded details — and independently cross-checked against two other captures of the same feed (184-row name lists agree 184/184). Installed as `academy/equipment.json`, version `academy-2026-12-06`. Validator now reports "184 entries, 87/99 catalogue item names matched" and the former "22 build ids" warning is gone; the warning that remains was narrowed to what it is: build ids absent from the *equipment table* only, with the message stating ids are never resolved by catalogue id.
- **Outcome on the bundled data:** of the **52** distinct build item ids, **50** now join catalogue items (all with bundled portraits — icons and navigation correct), **50 of 50 joins are name-based** (every one crosses id spaces: e.g. Academy `2006`→Demon Hunter Sword `1002`, `2212`→Thunder Belt by name), and **2** stay honest name-only chips because no catalogue row exists for them: `3205` Athena's Shield and `10001` Lantern of Hope. Reported heroes re-checked against the table: Hanabi `2008/2006/2009` → Corrosion Scythe / Demon Hunter Sword / Golden Staff; Masha `2212/2008/3202/3005` → Thunder Belt / Corrosion Scythe / Guardian Helmet / Radiant Armor; Bruno `3002/3003/3015` → Haas's Claws / Berserker's Fury / Malefic Gun. Item *usage* statistics ride the same resolver (`withBuildUsage`), so counts and win rates follow the corrected mapping automatically; rates and attribution text are untouched.

### Step 2 — build resolution, icons, recipes and the tree

- **Icons (#4):** the chip/tile split is unchanged in behaviour — resolved slots render the bundled portrait and navigate; a verified table name with no catalogue row renders a name chip; an id no table publishes renders `Unknown item (#id)` (never a bare id, never a guessed icon). Navigation stays on the resolved catalogue item only.
- **Recipe data (#5):** `items/buildpath.json` audited: 99 rows; `buildPathIds` is not positional (quantities live **only** in the repeated `buildPath` names — e.g. `["Legion Sword","Legion Sword"]` = ×2); three component names have no catalogue row (Blade of Despair Fragment, Pirate's Dagger, Mana Necklace) and stay name-only leaves; one malformed row — tier-1 **Dagger self-referenced** (`buildPath`/`buildPathIds`/`buildsInto`) — was repaired (components cleared, self removed from `buildsInto`), file re-versioned `2.2.23-buildtree-2026-12-06`. No recipe was invented; the repair only removes an impossible self-loop.
- **Tree rendering:** new `ItemBuildTree` model (`BuildTreeNode`: resolved / name-only / cycle states, quantities, ancestor-id cycle guard + depth cap) and `BuildTreeRows` in the Item Detail **Build Path** tab: depth-indented rows, 32dp icon (or a deliberately blank placeholder for name-only components, with TalkBack "… not in the item catalogue"), `×N` badges, ≥48dp targets, tap-to-open on resolved rows. Base items read "Base tier item — no component prerequisites."; **BUILDS INTO** stays a separate row of tiles. The old flat arrow row is gone.

### Step 3 — collapsible cards

- **Hero (#1/#2):** Skills (`hero_skills_card`) and Hero Lore (`hero_lore_card`) are separate cards **collapsed by default**, each with a header toggle (`hero_skills_toggle` / `hero_lore_toggle`, chevron rotating 180°, content description "Expand/Collapse skills|hero lore", `Role.Button`, ≥48dp row) and `rememberSaveable` state. The priority line stays visible as the Skills header subtitle; bodies (`hero_skills_body`, `hero_lore_body`) keep the original content, including the wiki attribution.
- **Settings (#6):** FLOATING GUIDE and STARTUP PERMISSIONS each became one card — `settings_floating_guide_card` / `settings_startup_permissions_card` — collapsed by default behind `settings_floating_guide_toggle` / `settings_startup_permissions_toggle`, same header interaction as the SECURITY & INTEGRITY card. Everything inside is byte-for-byte the old content and tags: `settings_overlay_permission_button`, `settings_widget_display_mode_card`, `settings_autostart_card`, `settings_background_start_card` (the activity-result launcher stays composed at the section's top level, not inside the collapsed body). The SECURITY section itself was not touched.

### Step 4 — tests

- Rewritten/added model tests: `HeroAcademyEnrichmentTest` — name-only resolution, the `2008` collision fixture (Corrosion Scythe wins over Ice Queen Wand), possessive/"the" folding with a non-collapse guard (`Queen's Wings`), table-absent ids asserting **null** (the old test asserted the unsafe fallback); new `ItemBuildTreeTest` — base, quantities, branching with shared components, name-only leaves, self-loop and mutual cycles, null resolver, blank entries.
- New Compose/Robolectric tests: `HeroDetailCardsTest` (default collapsed, independent toggles, priority subtitle visible while collapsed, saveable-state restore both directions), `SettingsCardsTest` (each section collapsed → expand shows the original tagged controls → collapse removes them; restore keeps the choice; Security toggle unaffected), `ItemBuildPathTest` (tree with `×2` and nested Dagger navigating to Legion Sword; name-only "Pirate's Dagger" with no link; base-item message; no `×2` for quantity one).
- Existing suites: Python 202 tests green; the Kotlin suites (`AppStateAndNavigationTest`, `SecuritySectionTest`, widget tests, …) were re-read for contract overlap — no test referenced the tags or layouts changed here, and all pre-existing tags were preserved.

### Known limits and follow-ups

- Two build ids stay chips by design: **Athena's Shield** and **Lantern of Hope** — no catalogue row exists (missing data stays missing).
- The six recommended-talent-name warnings are unchanged; completing `academy/reference.json` (26 upstream talents) was judged out of scope for this plan.
- `.github/workflows/academy-snapshot.yml` (dispatch-only snapshot producer) was added but cannot be dispatched until it exists on the default branch — GitHub registers workflows only from `main`. The offline `--input-dir` producer path used here works regardless.
- Manual verification still owed by a human on a device: narrow displays and TalkBack on the new toggles/tree, and the permission deep-links from inside the collapsed settings cards (the flows themselves are unchanged code).
