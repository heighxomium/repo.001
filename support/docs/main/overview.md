# MLBB Plus — product overview

*Current build: versionName 1.0.0, patch 2.2.23 datasets. This document describes what exists now; the change history is in [`../temp/history.md`](../temp/history.md).*

## 1. What MLBB Plus is

MLBB Plus is a fan-made Android companion for Mobile Legends: Bang Bang. It combines an **offline reference library** with a **floating in-game guide overlay**:

- the main app lets players browse heroes, measured statistics, builds, items, matchups, patch notes and role guides;
- the overlay is a shared, role-aware guide surface drawn over the game: objective timers, step plans, blessings, enemy spell and lane cooldowns.

The project is not affiliated with or endorsed by Moonton. Mobile Legends: Bang Bang and its assets / game data remain the property of their respective rights holders.

## 2. Mission

Help MLBB players make clearer, faster in-match decisions by presenting useful, understandable guidance without forcing them to leave the game to consult long-form guides.

- **Reduce friction:** the relevant guide, hero, item and patch context is a few taps away.
- **Support every lane:** practical role and playstyle plans for Roam, Jungle, Mid, Gold and EXP.
- **Make information actionable:** rotations, objectives, timings, builds, counters and team composition over walls of text.
- **Work offline for core reference:** hero, item, patch, guide and Academy datasets are bundled in the APK.
- **Explain uncertainty:** measured statistical trends are labelled with their source, scope and date and are never presented as guaranteed outcomes.
- **Stay lightweight:** one Android module, Compose UI, bundled JSON, and one backend -- a Supabase
  project whose Edge function does nothing but serve the private dataset generation to an approved
  account. Every reference surface works offline from the bundled data.

## 3. Vision

A reliable companion for the full match lifecycle — draft, laning, rotations, objectives, team fights, post-patch adaptation — whose information stays trustworthy through transparent sources, patch-aware data, validation, and a safe update mechanism.

## 4. Who it serves

- **Newer players:** plain-language explanations, a Knowledge Base, predictable navigation, no assumed jargon.
- **Experienced players:** searchable catalogues, filters, sorting, measured rates, per-hero matchups with deltas, item build paths and usage, compact overlay controls.
- **Players learning a lane:** structured role types, strengths/weaknesses, win and lose conditions, core items, spells and timed steps.

## 5. What the app does today

### 5.1 Main app (five bottom tabs)

| Tab | Screen | What it shows |
|---|---|---|
| Home | [`HomeScreen`](screens.md#3-home) | The overlay launcher (Launch Widget, permission and autostart status) and the selected role's guide: Position / Playstyle selectors, win and lose conditions, recommended hero picks with tier, loadout, collapsible lane mechanics with rules of thumb. |
| Heroes | [`HeroesScreen`](screens.md#4-heroes) → [`HeroDetailScreen`](screens.md#42-hero-detail) | 133 heroes with tier, win/pick/ban rates, trend arrow, lanes; role chips plus a Filters sheet (tier bands with sizes, lanes); sorts (recommended, meta rank, win/pick/ban rate, name); grid or tier-grouped list. Detail: header badges, then **Overview** (skills with cooldown/tags/level-up priority when published, lore, specialty, combos), **Stats** (meta standing — ranks and scores, low-sample flag — and a 7-day trend), **Builds** (measured builds per lane, win rate by match length, spells, emblem and talents, core build), **Matchups** (good with, counters, countered by — the official API's three relation groups on one tab). |
| Items | [`ItemsScreen`](screens.md#5-items) → [`ItemDetailScreen`](screens.md#52-item-detail) | 94 active items (+ 7 retired blessing tombstones kept for id stability) with price, category, recipe tier and measured build usage; category chips with sizes and an "In builds" toggle; sorts (recommended, price, most built, build win rate); grid or category-grouped list. Detail: **Overview** (stats, passive/active text, Academy equipment data, boot enchantments on Movement items, related items), **Build Path** (live recipe graph with verified `×N` only), **Usage** (one tile per hero per lane showing pick-weighted win rate, with build/hero counts), **Hero Links**. |
| Patch | [`PatchNotesScreen`](screens.md#6-patch-notes) | Original Server and Advanced Server notes: highlights, hero and item changes (with META tags), battlefield and system changes, equipment changes, meta notes, meta heroes by lane, overlay guide coverage, roam guide status. |
| Settings | [`SettingsScreen`](screens.md#7-settings) | Overlay permission and data health, guide display mode (full / simplified / mini), autostart and background-start deep links and the boot auto-launch toggle, Security & integrity lanes, dataset versions with "update all" and a download log, per-file data status, the Knowledge Base entry point, version. |

A sixth route, **Knowledge Base** (19 explanatory entries: quick start, tiers, rates, counters, servers, rotation, roles, macro terms, vision, CC), opens from Settings.

### 5.2 Floating guide overlay

A foreground service draws a `WindowManager` overlay hosting Compose content, in three display modes chosen in Settings:

- **Mini (default):** a bubble that carries the five lane cooldowns as charging sectors; opening it shows the enemy spell tracker as a pentagon of five lane circles with a centre control that folds back to the bubble.
- **Full:** the whole guide card — objective timer (Turtle / Lord) computed from game time and recorded slays, step plan with −/+, blessings, lane ring.
- **Simplified:** the header row only.

The bubble drags anywhere, docks to remembered positions per orientation, and is dismissed by dropping it on the trash target. The service starts from the app, from the boot receiver when "auto start from background" is enabled, and survives the game. See [`screens.md`](screens.md#9-floating-guide-overlay).

### 5.3 Data in this build

| Dataset | Records | Source | Refresh |
|---|---|---|---|
| Hero catalogue + lore, skills, stats, build, synergies | 133 | curated catalogue; matchups from the MLBB Meta Analyser snapshot with MLBBHub fallback | bundled; refreshed by the producers |
| Tier snapshot | 133 (S+ 18, S 16, A 32, B 46, C 21) | MLBBDex tier list, 2026-11-23 | per patch |
| Measured rates + rankings block | 133 tracked heroes | Rone Arena API, all ranks, trailing 7 days | `update_datasets` |
| Rone enrichment (skill cooldowns/tags/priority, combos, matchup deltas, 7-day trend) | in the bundled generation since the 2026-12-05 refresh, including combos (132 of 133 heroes) and skill order (126 of 133) | Rone Arena API | `update_datasets` |
| Academy tables | 12 spells, 26 talents, 7 roles, 184 equipment entries | Rone Academy API | `update_datasets` |
| Academy per-hero builds and duration series | 133 rows, all populated in the bundled generation (hero 122 only in the captured seed) | Rone Academy API | `update_datasets` |
| Item catalogue + price, stats, description, build path, matchups | 99 | Fandom Equipment wiki snapshot (2026-11-26) | bundled |
| Patch notes | 2.2.23 | curated | per patch |
| Role guides | 5 lanes, 26 playstyle types, 286 steps | curated (`guides/<lane>/`) | per patch |
| Images | 133 hero portraits (224 px), 94 item icons (≈100 px), 5 lane emblems (200 px), WebP; `icons/{skills,spells,talents,emblems,equipment}` after the image task | bundled / optional | with the catalogue |

The contract for every file is in [`data.md`](data.md); the pipeline that produces and validates it is in [`pipeline.md`](pipeline.md).

**Data credits:** statistics (win, pick and ban rates, rankings, builds, matchups, Academy tables) — Data from [Rone Arena API](https://arena.rone.dev). Game data © Moonton. Tier list rule and lane emblems — [MLBBDex](https://mlbbdex.com) (`achedon12/mlbb`); hero and item facts cross-checked against the [Mobile Legends wiki](https://mobilelegends.fandom.com) (CC BY-SA). Full source list and terms: [`links.md`](links.md).

## 6. Product principles

1. **Useful before clever:** the next action is obvious; nothing decorative competes with gameplay information.
2. **Progressive disclosure:** plain-language first, statistical detail on demand (tabs, expandable rows, sheets).
3. **Trust through provenance:** the sources, dates, rank scope and limitations behind volatile data are consolidated in Settings → Data status & troubleshooting, one tap from the "API source" link on every screen that shows them.
4. **Offline-first reference:** the bundled generation is complete and readable without a network.
5. **One source of truth per dataset:** hero/item ids and shared metadata resolve the same way everywhere.
6. **Protect the game experience:** the overlay is predictable, dismissible, readable and respects Android permission controls.
7. **Patch-aware, not patch-assumptive:** stale data is identifiable; nothing implies an old build reflects the live patch.
8. **No runtime third-party APIs:** the app's only network client is the dataset updater, which talks to the project's own authenticated Edge function.

## 7. Technology stack

| Layer | Choice |
|---|---|
| Language / UI | Kotlin 2.4, Jetpack Compose (BOM 2026.11.01), Material 3, Navigation Compose 2.10 |
| Data | Bundled JSON under `app/src/main/assets/`, parsed with `org.json` into immutable models; a generated dataset is downloaded as a pinned generation and overlaid on the bundled one |
| Images | Bundled WebP via Coil 3 |
| Native | A tiny C++ sentinel (`libsentinel.so`, NDK 27.2 + CMake) that re-checks the signer and package at library load |
| Build | AGP 9.1.1, Gradle 9.3.1 (wrapper), JDK 17, R8 + resource shrinking, universal `arm64-v8a` + `armeabi-v7a` release packaging |
| Tooling | Python 3 standard library only: producers, validator, hardening gate; GitHub Actions for CI, dataset refresh, private publication and release |
| Tests | 425 JVM test methods in 62 files (JUnit 4, Robolectric), 402 Python tests in 16 modules |

## 8. Quality gates

A change is ready when:

- `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` succeeds (CI job `ci`).
- `python3 -m unittest discover -s support/scripts/tests -t . -p "test_*.py"` passes and `python3 -m support.scripts.validation.validate_assets` reports no failures (the `assets` stage of `release.yml`).
- Every referenced hero/item id resolves; matchup arrays have no self-links or duplicates; guide picks and core items either resolve or are documented as unlinked.
- `catalog/heroes.json`, `catalog/items.json` and `patches/latest.json` agree on the bare patch number; no guide declares `meta.latest = true` on an older patch.
- Every new dataset key is either rendered, consumed by a validator/lookup, or listed as an intentional exclusion in the plan that introduced it; every surface stays usable when the key is absent.
- Kotlin carries no `!!`; layout composables have content lambdas; no `remember` inside a lazy list scope; test tags are kept stable.
- Screens remain usable with TalkBack, enlarged text, narrow phones and landscape.
- Data source, snapshot date, patch, rank scope and known limitations are documented in [`links.md`](links.md#7-provenance-and-methodology).
