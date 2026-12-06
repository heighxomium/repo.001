---
title: Item Build Trees, Hero Skill Icons, and Item Usage Crash — Remediation Canvas
type: Plan
updated: 2026-12-06
status: Draft
tags: items, build-tree, skill-icons, crash, canvas
related: [docs/main/data.md, docs/main/pipeline.md, docs/main/screens.md, docs/temp/hero-item-settings-remediation-plan.md, docs/temp/dataset-task-split-canvas.md]
---

# Canvas: item build trees, hero skill icons, and Item Usage crash (2026-12-06)

**Status:** Canvas / plan only — no code or assets changed.
**Skills:** primary `brainstorming-planning` (`skills/brainstorming-planning/SKILL.md` — clarify → diverge → converge → plan → `[DECIDE]` → confirm; never auto-build), secondary `debugging-error-fixing` (`skills/debugging-error-fixing/SKILL.md` — reproduce from data/code, isolate the exact line, smallest cause fix, regression test per bug). Contract checks follow `codebase-quality-review` and `json`; filing follows `docs/temp/readme.md`.
**Base:** branch `arena/68c66a44-repo-001` at `5fcff0d` (`main` tip after Worker (Main) run [#391](https://github.com/heighxomium/repo.001/actions/runs/47661544147), which ran `update_datasets`, `ci_and_sync_cdn`, and `build_release`).

---

## 0. Executive answer

All three reported problems are real and reproduced from the current checkout's code and bundled JSON. None of them requires guessing:

| # | Reported symptom | Verified root cause | Severity | Evidence in this checkout |
|---|---|---|---|---|
| **3** | Selecting an item and opening **Usage** crashes the app | `ItemDetailScreen.kt:427` keys a `LazyRow` by `"${lane}:${uses[it].hero.id}"`. Academy publishes **3 builds per hero per lane**, and `indexBuildUsage` emits one `HeroBuildUse` per build. When one hero uses the item in 2–3 builds on the same lane, Compose throws `IllegalArgumentException: Key "<lane>:<heroId>" was already used`. | **BLOCKER** | Offline replay of bundled `heroes/academy.json` + `academy/equipment.json`: **119 (item, lane) bands across all 51 built items** contain duplicate keys (e.g. Glowing Wand · Mid Lane: **61 uses, 27 unique heroes**). Overview opens fine because `buildsUsing()` itself succeeds; only the Usage branch composes the crashing `LazyRow`. |
| **2** | Hero skill icons are missing / not wired | UI and `skills.json` **are** wired (509/537 skills across 126/133 heroes carry `skillId`; `HeroDetailScreen.kt:799` renders `icons/skills/{skillId}.webp`). The **image producer crashes before downloading anything**: `build_image_assets.py:366` reads `record.data.id` from `/api/heroes`, but the roster publishes **`record.data.hero_id`**. `release.yml:142` sets `continue-on-error: true`, so run #391 logged `warning: image stage failed; previous files were left untouched` and shipped **no `icons/` directory**. | **MAJOR** (with a **BLOCKER landmine** if run unfixed) | `test/api/heroes/roster.json` record keys are `{hero, hero_id, relation}`; `main` has no `app/src/main/assets/icons/`. Separately, `extract_items` writes `items/portraits/{academyEquipId}.webp` over catalogue-ID portraits — fixing only `hero_id` would corrupt ~89 item icons across the two colliding ID spaces. |
| **1** | Item build paths are illogical: incomplete trees, wrong components, items not in latest patch / outdated entries | `items/buildpath.json` and `catalog/items.json` are a **hand-curated snapshot (`2026-11-23`/`26`, no recurring producer)**, while the live official Academy `targetequipid` graph refreshed today disagrees with it on **35 of 71 joined recipes (~49%)**. Trees also render removed ghost components, strand 7 Tier-2 items as dead ends, mix meta `S`/`A` grades with recipe `Tier 1/2/3`, misfile 2 Magic items under `Roam`, ship 7 non-shop "Blessing" pseudo-items, and omit Floryn's `Lantern of Hope`. | **MAJOR** (data correctness) | Exact edge diff below (§3). Examples: Genius Wand = `Magic Wand + Boots` in bundle vs `Magic Wand + Exotic Veil` live; Sky Piercer = `Blade of Despair Fragment + Boots` vs `Expert Gloves` live; `Regular Spear` has `buildsInto=[]` in bundle vs 5 final items live. |

**Phase 1 (clarify — restated, not re-asked):**
- **Goal:** Item Detail never crashes on Usage; Build Path shows complete, current-patch, navigable recipes; the Items catalogue contains real current equipment in logical tiers/categories; hero skill (and spell/talent/emblem) icons actually render from bundled resources.
- **Who:** MLBB Plus players checking items/builds offline, and future-you / CI running the dataset pipeline each patch.
- **Constraints:** offline-first app (network only in Python producers / explicit CDN JSON update); never fabricate recipes, quantities, prices, or cross-ID joins; keep pre-change dataset generations loadable; fix one bug per commit with a failing-before regression test; this sandbox has **no JDK/Android SDK** and **no outbound route to Rone / wsrv.nl**, so Python tests + `validate_assets.py` run here while Gradle/Robolectric and live fetches run in `release.yml` CI or on the owner's machine.

---

## 1. Issue 3 — Item Usage tab crash (debugging workflow)

### 1.1 Isolate

`app/src/main/java/com/mlbb/plus/ui/screens/ItemDetailScreen.kt:425-430`:

```kotlin
LazyRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)) {
    items(uses.size, key = { "${lane}:${uses[it].hero.id}" }) { index ->
        val use = uses[index]
        HeroBuildTile(use = use, onClick = { onHeroClick(use.hero) })
    }
}
```

`app/src/main/java/com/mlbb/plus/ui/model/Models.kt:1272-1280` (`indexBuildUsage`):

```kotlin
for (hero in heroes) for (build in hero.academyBuilds) {
    build.itemIds.mapNotNull { tables.catalogItemFor(it)?.id }.distinct().forEach { catalogId ->
        usage.getOrPut(catalogId) { mutableListOf() }.add(HeroBuildUse(hero, build))
    }
}
```

`distinct()` deduplicates *within one build's 3 item slots*, not across the hero's 3 builds for that lane. Every hero in `heroes/academy.json` has up to 3 builds per lane. Boots and core items repeat across those builds constantly.

### 1.2 Reproduce (offline from bundled data)

Grouping resolved build uses by `(catalogItemId, lane)` and comparing `uses.size` to `distinct hero.id`:

| Item | Lane | `uses.size` | Unique heroes | Duplicate keys in one `LazyRow` |
|---|---|---:|---:|---|
| Glowing Wand (`2004`) | Mid Lane | 61 | 27 | 34 |
| Dominance Ice (`3002`) | Roam | 56 | 23 | 33 |
| War Axe (`1014`) | Jungle | 47 | 18 | 29 |
| Lightning Truncheon (`2001`) | Mid Lane | 36 | 17 | 19 |

**119 (item, lane) bands across 51/51 items with measured builds** have at least one duplicate key. Compose `LazyRow` enforces unique keys per row and throws `IllegalArgumentException("Key ... was already used")` during composition of the Usage tab. All other `Lazy*` keys in `HeroDetailScreen`, `HeroesScreen`, `ItemsScreen`, and the remaining `ItemDetailScreen` rows were audited and are unique on the bundled data (`buildsInto`, matchup lists, `relatedItems.distinctBy { it.id }`).

### 1.3 Diverge — fix options

- **U1 — Unique build key (minimal hotfix).** Key by `"${lane}:${uses[it].hero.id}:$it"` (or a stable build fingerprint: `hero.id + lane + itemIds + spellId + emblemId + talentIds`).
  - *Pros:* 1–3 line fix, zero layout change, smallest possible hotfix diff.
  - *Cons:* Usage still renders up to **61 near-identical hero tiles** in one horizontal row (the same Mid mage 3 times side by side, differing only in win rate).
  - *Best for:* an emergency crash-only commit if UX change must wait.
- **U2 — One tile per hero per lane, with build detail (recommended).** Group `uses` by `(lane, hero.id)`: render one `HeroBuildTile` per hero per lane showing a `×N builds` badge and a clearly labelled rate (e.g. top-pick build WR, or pick-weighted WR across that hero's builds containing the item), expandable/tappable to see each build's WR and item trio.
  - *Pros:* eliminates duplicate keys *by construction* (key `"${lane}:${hero.id}"` is now genuinely unique); turns a 61-tile duplicate wall into 27 meaningful heroes; matches the section title "BUILT BY".
  - *Cons:* slightly larger UI + summary-stat change; summary card's "Builds" count must keep counting builds while tiles count heroes (label both explicitly).
  - *Best for:* fixing the crash and making the tab readable in one pass.
- **U3 — Vertical list of distinct builds grouped under each hero.** Same grouping as U2, but each hero header expands inline into its 1–3 builds (items + WR + pick rate).
  - *Pros:* maximum transparency (shows *which* build uses the item).
  - *Cons:* most layout work; heavier on small screens.

`[DECIDE #1: U1 minimal key fix vs U2 one-tile-per-hero-per-lane (recommended) vs U3 expandable builds.]`

### 1.4 Regression test (fails before, passes after)

New `app/src/test/java/com/mlbb/plus/ui/screens/ItemUsageTabTest.kt` (Robolectric + Compose, same pattern as `ItemBuildPathTest`):
1. Load bundled `GameData`; open **Glowing Wand** → tap `item_tab_usage` → `composeRule.waitForIdle()` → assert `item_usage_summary` and `BUILT BY • MID LANE` exist and no exception is thrown. (Fails today with duplicate key `"Mid Lane:<id>"`.)
2. Synthetic fixture: one hero with 3 same-lane builds all containing item X → open Usage → assert no crash; under U2 assert exactly 1 hero tile with `3 builds` and summary `Builds = 3`.
3. Item with zero builds → `EmptyState` still renders.

---

## 2. Issue 2 — Hero skill icons (and spell / talent / emblem / item icons)

### 2.1 What is already wired vs what is broken

| Layer | State | Evidence |
|---|---|---|
| Kotlin model → path | ✅ Working | `Models.kt:43` `mediaIconPath("skills", skillId)` → `icons/skills/{skillId}.webp`; `HeroSkill.iconPath` (`:56`). |
| Kotlin UI render | ✅ Working | `HeroDetailScreen.kt:799` (`SkillsBody`), `:450` (recommended spells), `:519` (talents) call `AssetIcon(...)` with tinted-letter fallback (`AssetImage.kt:114`). |
| Text dataset (`skillId`) | 🔶 126 / 133 heroes | `heroes/skills.json` after run #391: **509 of 537 skills** carry `skillId`. Missing on 7 multi-form / extra-skill heroes: Pharsa (52), Lunox (68), Guinevere (80), Cecilion (91), Beatrix (105), Chip (124), Hirara (133). |
| Image producer (live) | ❌ **Fails immediately** | `build_image_assets.py:361-368` `LiveSource.hero_ids()` reads `data.get("id")`; `/api/heroes` returns `data.hero_id`. `positive_int(None)` raises `RoneError("/api/heroes: record id …")` before any icon is fetched. |
| Workflow error visibility | ❌ Masked as green | `release.yml:142` `continue-on-error: true` catches the failure and prints a warning annotation; `Commit image datasets` then prints "unchanged; nothing to commit". Run #391's annotation: `warning: image stage failed; previous files were left untouched`. |
| Bundled `icons/` | ❌ Absent | `app/src/main/assets/icons/` does not exist on `main`; `validate_assets.py` prints `image datasets: manifest absent (image generation not built yet)`. Every `AssetIcon` falls back to the initial tile. |
| Unit tests | ❌ Blind spot | `CapturedSource.hero_ids()` globs `test/api/heroes/<id>.json` filenames and never parses `test/api/heroes/roster.json`, so no test exercises the live roster field name. |

### 2.2 Landmines in `build_image_assets.py` that must be fixed in the same pass

1. **Equipment icon ID-space collision (BLOCKER if producer runs as-is).**
   `FAMILY_DIRS["items"] = "items/portraits"` and `extract_items` (`:256`) keys files by Academy `equipid` → `items/portraits/{academyEquipId}.webp`. But `AssetImage` (`ItemImage`, `AssetImage.kt:98`) loads `items/portraits/{item.id}.webp` where `item.id` is the **catalogue** ID. These ID spaces collide numerically with different meanings:
   - `items/portraits/1001.webp` is **Blade of Despair** (catalogue `1001`); Academy `1001` is **Dagger**.
   - `items/portraits/2008.webp` is **Ice Queen Wand** (catalogue `2008`); Academy `2008` is **Corrosion Scythe** — the exact Hanabi/Masha bug fixed earlier today.

   Running `--stage all` after only fixing `hero_id` would overwrite ~89 item portraits with the wrong items app-wide (Items grid, Build Path tree, Hero core builds).
   **Fix direction:** resolve each equipment row through `catalogId` (normalized name join + reviewed `EQUIPMENT_CATALOG_OVERRIDES` from `build_academy_assets.py`). Only write `items/portraits/{catalogId}.webp` when `catalogId > 0` (never by raw Academy ID). For Academy-only items with no catalogue row (e.g. Lantern of Hope `10001`, blessed boots), either write `icons/equipment/{academyId}.webp` and expose `AcademyEquipment.iconPath`, or skip until a catalogue row exists (`[DECIDE #4]`).
2. **Redirect policy does not match its docstring.** `image_http_get` (`:392`) uses `urllib.request.build_opener()` with default redirects, despite the docstring claiming "with the standard redirect policy". Add an image-host allowlisted redirect handler (initial hosts `wsrv.nl` and Moonton's CDN `akmweb.youngjoygame.com`; reject redirects to anything else).
3. **Format / size policy.** Upstream URLs are `.png` (and `.svg` for emblems, rasterized by `wsrv.nl`) saved under `.webp` filenames. Android/Coil sniffs magic bytes so it decodes, but raw passthrough PNGs can be much larger than needed. Requesting wsrv.nl transcode/resize parameters (`&w=96&h=96&fit=cover&output=webp`, equipment `128`) — or an optional Pillow downscale — keeps the ~1,000-icon bundle in the planned 3–6 MB class rather than tens of MB. Measure on the first live dry-run before choosing (`[VERIFY]`).
4. **Double fetching.** `build_image_assets.py --fetch` re-fetches all 133 `/api/heroes/{id}` pages right after `build_hero_enrichment.py` fetched them. Optional optimization: share a per-run capture directory between text and image stages (`--input-dir`), or leave as-is for v1 (throttled, works).

### 2.3 The 7 heroes without `skillId`

`project_skills` (`build_hero_enrichment.py:193-225`) only reads `heroskilllist[0].skilllist` and skips the hero when its length differs from the sidecar's `skills[]` count.
- Extra-slot kits (Pharsa's *Wings by Wings*, Chip's special skill, Lunox/Beatrix multi-form lists, etc.) break the count guard.
- **Hirara (133)** verified from `test/api/heroes/133.json`: two weapon groups of 3 skills (`13380` shared passive + `13320`/`13310` in group 0, `13391`/`13390` in group 1), while the sidecar has 4 localized English skill names (`Phantom Bloom`, `Phantom Dash`, `Bloom Burst`, `Phantom's Requiem`) that do **not** string-match upstream's Japanese skill names (`Twin Fans: Ukifune`, `Meisen-e`, `Kaerazu`, `Falling Maple`, `Infernal Torrent`).

Options:
- **S1 — Ship 126/133 now; clean placeholder for 7.** Fix producer + download icons; heroes without `skillId` keep the existing type badge (or a consistent slot-icon placeholder) with no broken image. Smallest, zero schema change.
- **S2 — Also wire multi-form / special-slot heroes.** Match by sidecar slot `type` across all `heroskilllist` groups (tolerating extra special skills), storing primary `skillId` plus additive `altSkillIds: [Int]` for alternate forms; `iconPath` uses the primary, and form-specific UIs can use `altSkillIds` later. Needs careful fixtures for all 7 heroes (only 133 is captured in `test/` today; the other 6 need a capture refresh or live validation).

Bonus opportunity (already bundled, zero new fetches): `combos[].skillIds` exist for 132 heroes, but the **COMBOS** card (`HeroDetailScreen.kt:299`) renders text only — it could render the combo's skill-icon sequence using the same `icons/skills/{id}.webp` files.

`[DECIDE #5: S1 ship 126/133 first (recommended as step 1) vs S2 include multi-form matching in the same pass; and whether COMBOS icon sequences are in scope.]`

### 2.4 Regression tests

- `scripts/test_build_image_assets.py`:
  - Feed `test/api/heroes/roster.json` through `LiveSource.hero_ids()` with a fake `fetcher` → must return `[95, 116, 126, 127, 133]` (fails today on `data.id`).
  - Equipment icon mapping: Academy `2008` (Corrosion Scythe → catalogue `1011`) writes `items/portraits/1011.webp` and **never** `items/portraits/2008.webp`; unresolved Academy `10001` never writes `items/portraits/10001.webp` unless that is a verified catalogue ID.
  - Redirect handler rejects an off-allowlist redirect target.
- `validate_assets.py`: once `icons/manifest.json` exists, warn-list every `skillId` referenced by `skills.json` missing from `icons/skills/` so the 7 un-enriched heroes are visible in CI output instead of silent.
- Kotlin `MediaIconConventionTest` / `HeroDetailCardsTest`: expanded Skills card renders `AssetIcon` with `icons/skills/<id>.webp` model for an enriched hero and degrades gracefully for `skillId = 0`.

---

## 3. Issue 1 — Item build trees, outdated / mismatched items, and catalogue logic

### 3.1 Measured audit (bundled `items/*` + `catalog/items.json` vs live `academy/equipment.json`)

**A. Wrong component sets — 35 of 71 joined recipes (~49%) disagree with Moonton's live `targetequipid` graph** (order ignored; resolved through `catalogId` + `Magic Boots→5004`, `Demon Boots→5007`):

| Catalogue item | Bundled `buildPath` | Live Academy components (`buildsFromIds`) |
|---|---|---|
| Demon Hunter Sword (`1002`) | Dagger, Vampire Mallet | Knife, Vampire Mallet, Regular Spear |
| Berserker's Fury (`1003`) | **Blade of Despair Fragment** (removed), Javelin | Javelin, Legion Sword |
| Malefic Roar (`1004`) | Legion Sword, **Pirate's Dagger** (removed) | Legion Sword |
| Corrosion Scythe (`1011`) | Dagger, Vampire Mallet | Regular Spear, Swift Crossbow |
| War Axe (`1014`) | Legion Sword, Vitality Crystal, Vampire Mallet | Iron Hunting Bow, Hero's Ring, Ogre Tomahawk |
| Sky Piercer (`1016`) | **Blade of Despair Fragment** (removed), **Boots** | Expert Gloves |
| Lightning Truncheon (`2001`) | Magic Wand, **Mana Necklace** (wrong name) | Power Crystal, Book of Sages, Magic Wand |
| Genius Wand (`2003`) | Magic Wand, **Boots** | Magic Wand, Exotic Veil |
| Glowing Wand (`2004`) | Magic Wand, Vitality Crystal | Mystery Codex, Vitality Crystal, Exotic Veil |
| Winter Crown (`2006`) | Magic Wand, Vitality Crystal | Expert Gloves, Vitality Crystal, Hero's Ring |
| Dominance Ice (`3002`) | Steel Legplates, Magic Necklace | Leather Jerkin, Magic Resist Cloak, Black Ice Shield |
| Antique Cuirass (`3003`) | Vitality Crystal, Steel Legplates | Ares Belt, Dreadnaught Armor |
| Guardian Helmet (`3008`) | Vitality Crystal ×2 | Ares Belt |
| Starlium Scythe (`6001`) | Magic Wand, Magic Necklace | Book of Sages, Magic Wand, Azure Blade |
| Warrior / Tough / Swift / Rapid Boots (`5002/5003/5001/5005`) | Boots only | Boots + Leather Jerkin / Magic Resist Cloak / Knife / Healing Necklace |

*(Plus 17 more mismatches: Wind of Nature, Blade of Heptaseas, Hunter Strike, Endless Battle, Windtalker, Malefic Gun, Golden Staff, Haas's Claws, Sea Halberd, Holy Crystal, Blood Wings, Radiant Armor, Immortality, Chastise Pauldron, Cursed Helmet, Fleeting Time, Flask of the Oasis. Cursed Helmet's live reverse edge lists 4 IDs — `Vitality Crystal, Magic Resist Cloak, Ares Belt, Molten Essence` — an upstream flattened/legacy edge the audit report should flag rather than silently trust.)*

**B. Incomplete trees — 7 Tier-2 components are dead ends (`buildsInto = []`) in the bundle:**

| Tier-2 component | Bundled `buildsInto` | Live `buildsIntoIds` (resolved) |
|---|---|---|
| Regular Spear (`1107`) | `[]` | Demon Hunter Sword, Corrosion Scythe, Golden Staff, Wind of Nature, Sea Halberd |
| Ogre Tomahawk (`1108`) | `[]` | Endless Battle, War Axe, Blade of Heptaseas |
| Fury Hammer (`1109`) | `[]` | Blade of Heptaseas, Hunter Strike, Malefic Gun |
| Rogue Meteor (`1110`) | `[]` | Windtalker, Haas's Claws |
| Azure Blade (`2110`) | `[]` | Endless Battle, Starlium Scythe |
| Dreadnaught Armor (`3109`) | `[]` | Antique Cuirass |
| Black Ice Shield (`3110`) | `[]` | Dominance Ice |

**C. Split-brain recipe schema + blind validator.**
- `buildPathIds` is **de-duplicated** (`Blade of Despair`: `[1106]`), while `buildPath` names carry quantities (`["Legion Sword", "Legion Sword"]`). 10 rows have `len(buildPathIds) != len(buildPath)`.
- `ItemBuildTree.kt:62` walks **`buildPath` names**; `validate_assets.py:253` checks **only `buildPathIds` / `buildsInto` IDs** and never validates `buildPath` names — which is why `Blade of Despair Fragment`, `Pirate's Dagger`, and `Mana Necklace` pass CI as blank name-only leaves.
- **Quantities are not in the API.** `expanded.json` keys are `{equipicon, equipid, equipname, equipskill1..7, equipskilldesc, equiptips, equiptype, equiptypename, targetequipid}` — no price, no count. `targetequipid` is a unique-ID set (Legion Sword targets `3001;3003;3014;3008;3013`). Price math cannot recover quantities because combine cost absorbs the difference (`2× Dagger (500) + 410 = 910` vs `1× Dagger (250) + 660 = 910`). Any `×2` must come from a **verified override table**, never inferred from price.

**D. Outdated / non-shop entries in the 99-item catalogue (`status = "active"` on all 99):**
- **7 pseudo-items for blessings** (`4106 Conceal`, `4107 Dire Hit`, `4108 Flame Retribution`, `4109 Ice Retribution`, `4110 Bloody Retribution`, `4111 Blessing: Encourage`, `4112 Blessing: Favor`; `price = null`, `priceType = "granted"`). In the current patch these are boot enchantments bought through Roaming Boots / Hunter's boots, not standalone shop items; `Bloody Retribution` is the old name for **Behemoth** (`Behemoth Hunter's Speed Boots`, `1413`). The live API models **28 Roam-blessed boots** (`3511–3574` via `1511–1514`), **21 Jungle-blessed boots** (`3411–3473` via `1411–1413`), 4 Roam masks (`1501`, `3501–3503`), and Hunter's Knife (`1401`).
- **Removed ghost components** (`Blade of Despair Fragment`, `Pirate's Dagger`, `Mana Necklace`) still visible inside Build Path trees even though their catalogue rows were deleted.

**E. Missing current-patch items & failed name joins:**
- **Lantern of Hope (Academy `10001`)** — Floryn's signature item (she cannot buy normal boots). All 3 of Floryn's measured Roam builds (`hero 112`) include `10001`; today it renders as an unresolvable chip on her Builds tab and has no Item Detail page. Its upgrade **Shimmering Lantern (`10000`)** is also absent. (Plain `equipment.json` publishes `id`, `name`, `equipicon` only for `10000`/`10001` — no stats/recipe in `expanded.json`; `Bud of Hope 10002` / `Flower of Hope 10003` are event/non-shop rows — `[VERIFY]` before cataloguing.)
- **Magic Shoes (`5004`) & Demon Shoes (`5007`)** fail the name join because upstream publishes **`Magic Boots` (`2303`)** and **`Demon Boots` (`2308`)**. Adding two reviewed entries to `EQUIPMENT_CATALOG_OVERRIDES` joins them (leaving only the 7 pseudo-blessings unjoined).
- **Stale curated hero loadout text (adjacent):** `validate_assets.py` currently warns `2 recommended talent names have no Academy talent: ['Inspiration', 'Weapon Master']` — retired talent names still hardcoded in curated `heroes/skills.json` `recommendedEmblem`.

**F. Wrong categories and conflated tiers:**
- **Categories:** `Fleeting Time (4001)` and `Flask of the Oasis (4002)` are filed under **`Roam`** — both are `31xx` **Magic** items (live `equiptypename = "Magic"`). Result: the `Roam` chip shows 2 Magic items + 6 pseudo-blessings and **zero real Roam equipment**. Potions (`9101–9103`) sit inside `Attack` / `Magic` / `Defense` as `Tier 3` instead of a `Consumable` grouping; `Attack & Magic` holds a single item (`Expert Gloves 6101`).
- **Tier field mixes two concepts:** 54 finished items/boots carry unmaintained meta grades **`S` (20) / `A` (34)**, while components carry **`Tier 1` (16) / `Tier 2` (19)**, potions **`Tier 3` (3)**, and blessings **`Blessing` (7)**.
  - `ItemsScreen.kt:105` `itemTierRank` maps `S→0, A→1, B→2 (catches "Blessing"!), else→3` — so **all `Tier 1`, `Tier 2`, and `Tier 3` share rank 3** and interleave by price (1500g `Tier 3` potions sort above 250g `Tier 1` Daggers).
  - `ItemDetailScreen.kt:176` prints `"Tier ${item.tier.uppercase()}"` → **`"Tier TIER 1 • 250 Gold"`** for Dagger vs **`"Tier S • 3010 Gold"`** for Blade of Despair.
- **Patch version labels:** bundled patch manifest is **`2.2.23` (Original Server, `2026-11-11`, Popol and Kupa Revamp)**. Academy `reference.json`'s `gameVersion: "2.1.18"` comes from an upstream CMS row last updated **2025-09-28** (`meta/version.json` `updatedAt: 1759044257232`) — it is a stale label, not proof the equipment feed is from 2025 (the live feed fetched 2026-12-06 includes Chastise Pauldron and Hirara). Whether Moonton released a newer Original Server patch between Nov 11 and Dec 6 cannot be checked from this sandbox (`[VERIFY]` on a networked machine / owner input).

### 3.2 Root architectural cause

There are two item worlds with no bridge keeping them in sync:
- **World A (curated):** `catalog/items.json` + `items/{price,stats,description,matchup,buildpath}.json` — split once by `scripts/_migrate_split.py`, hand-edited up to 2026-11-26, **no recurring producer**.
- **World B (live API):** `academy/equipment.json` — refreshed automatically every `update_datasets` run, carries the official component graph, categories (`equiptypename`), stats tips, and passives, but joins World A only by name.

Every patch, World B moves and World A stays frozen.

### 3.3 Diverge — recipe & producer options

- **R-A — Hand-patch the curated JSON once.** Fix the 35 recipes, categories, and tier strings directly in `items/*.json`.
  - *Pros:* smallest immediate diff; no new schema fields.
  - *Cons:* repeats the exact failure mode (no producer, no quantities source, drifts next patch); hard to review 35 hand-typed trees.
  - *Best for:* never recommended alone.
- **R-B — API-graph producer + reviewed overrides (recommended).** Extend `build_academy_assets.py` (or add `scripts/build_item_assets.py`) to generate `items/buildpath.json` from the live `buildsFromIds` / `buildsIntoIds` graph joined through `catalogId`, plus a small reviewed Python override table for verified quantities and known upstream anomalies. Publish one unambiguous component shape — additive `buildComponents: [{id, quantity, quantityVerified}]` — and derive `buildsInto` as exact reverse edges (keeping legacy `buildPath` / `buildPathIds` synthesized or loader-tolerant for older generations). Cross-check `category` against `equiptypename`, derive `recipeTier` (1/2/3) from graph depth, and add an item drift audit report.
  - *Pros:* recipes update every patch automatically; kills ghost components and dead-end Tier-2 items; one shape per thing; validator can enforce ID-level tree consistency and flag upstream anomalies like Cursed Helmet's 4-edge list.
  - *Cons:* quantities still need human verification where >1 (API cannot supply them); must keep `DatasetStore` and old-generation loading compatible.
  - *Best for:* fixing both today's wrong trees and tomorrow's patch drift.
- **R-C — Full canonical item-ID unification (revamp, later).** Re-key `catalog/items.json` and all `items/*` + `heroes/build.json` to Academy IDs with a versioned alias map for legacy IDs.
  - *Pros:* retires dual-ID-space warnings permanently.
  - *Cons:* touches every item sidecar, hero core builds, `DatasetStore` validation, and `ItemDetailRoute(itemId)` saved/back-stack navigation; high regression risk if bundled with crash/icon fixes.
  - *Best for:* a dedicated schema-v3 follow-up after R-B stabilizes.

### 3.4 Diverge — blessings, Roam/Jungle boots, and Floryn's Lantern

- **I-A — Shop catalogue = real base equipment; blessings modeled as enchantments (recommended).**
  Remove the 7 pseudo-blessing rows from the default shop grid (keep legacy IDs `4106–4112` as `status="retired"` tombstones or loader-skipped aliases so old `heroes/build.json` / guide references never dangle). Show Roam/Jungle blessings on Movement/boot detail as an **Enchantments / Blessings** block (4 Roam, 3 Jungle, renamed Behemoth) backed by the live `14xx`/`15xx`/`34xx`/`35xx` rows. Add `Lantern of Hope` (and `Shimmering Lantern`) as `Special` / hero-bound equipment linked to Floryn. Move `Fleeting Time` + `Flask of the Oasis` to `Magic`; potions to `Consumable` (or a filter chip).
  - *Pros:* Items grid matches what you actually buy as standalone items; zero 49-boot duplication; keeps IDs safe.
  - *Cons:* needs a small UI block for boot enchantments; tombstones must be handled in validator and guide/core-build references.
- **I-B — Full in-game shop mirror.** Add all 28 Roam-blessed boots + 21 Jungle-blessed boots as first-class catalogue items under `Roam` / `Jungle` chips (with `icons/equipment/{academyId}.webp` art).
  - *Pros:* mirrors the in-game Roam/Jungle shop tabs literally; makes `Roam` / `Jungle` chips meaningful without a new enchantment UI.
  - *Cons:* catalogue grows 99 → ~150; 7 near-identical icons per blessing family; prices/stats for expanded variants must come from API `equiptips` (many are plain-only rows).
- **I-C — Cosmetic cleanup only.** Rename `Bloody Retribution` → `Behemoth Retribution`, mark the 7 blessings `status="system"` and hide them from the default grid without building enchantment UI.
  - *Pros:* trivial.
  - *Cons:* `Roam` / `Jungle` chips become empty or misleading; doesn't teach how blessings attach to boots.

`[DECIDE #3: I-A (recommended) vs I-B vs I-C.]`

### 3.5 Converge — tradeoff summary

| Workstream | Option | Effort | User complexity | Maintenance | Best if… |
|---|---|---|---|---|---|
| Usage crash | **U1** key-only hotfix | Very low | High (61 duplicate tiles) | Low | hotfix must ship today with zero UX decisions |
| Usage crash | **U2** hero-per-lane tiles + count | Low | Low | Low | you want the crash gone and the tab readable (recommended) |
| Skill icons | **S1** fix `hero_id` + ID-safe item art, 126/133 now | Low | Low | Low | fastest path to real icons (recommended first) |
| Skill icons | **S2** + multi-form `altSkillIds` for 7 heroes | Medium | Low | Low | you want 133/133 icon coverage in the same pass |
| Recipes | **R-A** hand-edit JSON | Low now | Low | **High** (drifts next patch) | one-off only |
| Recipes | **R-B** API-graph producer + verified qty overrides | Medium | Low | **Low** | permanent fix across patches (recommended) |
| Recipes | **R-C** canonical ID unification | High | None | Lowest long-term | dedicated follow-up migration |
| Blessings / boots | **I-A** enchantment block + real shop items | Medium | Low | Low | clean, truthful shop catalogue (recommended) |
| Blessings / boots | **I-B** 49 blessed boots as items | Medium | Medium (long list) | Low | literal in-game shop mirror |

---

## 4. Build plan (Template B adapted — build only on approval)

### 4.1 One-sentence goal

Item Usage opens reliably and shows each building hero once per lane, hero skill/spell/talent/emblem icons load from a working ID-safe image pipeline, and Item Build Path + the Items catalogue are generated from the current official equipment graph with verified quantities, correct categories, and clean recipe tiers.

### 4.2 User flows

1. **Usage:** Items → tap *Glowing Wand* → **Usage** tab → summary (`Builds: 61`, average WR, lanes) → `BUILT BY • MID LANE` shows 27 unique hero tiles (`×N builds` badge + labelled WR) → tap hero → Hero Detail. `[final labels depend on DECIDE #1]`
2. **Skill icons:** Heroes → tap hero → **Overview** → expand **SKILLS** → each skill row shows its real bundled skill icon next to the type badge (un-enriched multi-form heroes show a deliberate slot placeholder, never a broken tile). **Builds** tab shows spell and talent icons.
3. **Build Path:** Items → tap *Corrosion Scythe* → **Build Path** → tree shows `Regular Spear` (→ `Dagger` + `Knife`) and `Swift Crossbow` (→ `Knife`…), no ghost components; tap `Regular Spear` → its **BUILDS INTO** lists all 5 live final items. Boots show their defensive/attack sub-component plus Boots, and (under I-A) their Roam/Jungle enchantment options.
4. **Items list:** Recommended sort groups real categories (`Attack`, `Magic`, `Defense`, `Movement`, `Consumable`/`Special`) and orders `Tier 1 → Tier 2 → Tier 3` inside each category; detail header reads `"Tier 1 • 250 Gold"` (no `"Tier TIER 1"`, no unmaintained `S`/`A` masquerading as recipe tier).

### 4.3 Screens / components touched

| Screen / component | File | Change |
|---|---|---|
| Item Detail — Usage | `ui/screens/ItemDetailScreen.kt` | Fix duplicate `LazyRow` keys; under U2 group by `(lane, hero.id)` and label build count vs hero count. |
| Item Detail — header & Build Path | `ui/screens/ItemDetailScreen.kt` | Read ID-based `buildComponents`; format recipe tier cleanly; show enchantment info on boots (if I-A). |
| Items list — sort / chips / badges | `ui/screens/ItemsScreen.kt`, `ui/components/UiKit.kt` | Separate `recipeTier` rank (`1 < 2 < 3`) from any meta badge; category chips reflect corrected categories; consumables/special handling. |
| Hero Detail — Skills / Combos | `ui/screens/HeroDetailScreen.kt` | Explicit placeholder when `skillId == 0`; optional `altSkillIds` and COMBOS skill-icon strip (if approved). |
| Models / tree | `ui/model/Models.kt`, `ui/model/ItemBuildTree.kt`, `ui/model/DatasetStore.kt` | Parse additive `buildComponents` / `recipeTier` / `altSkillIds` with defaults for old generations; walk components by **ID** (fallback to names for pre-change generations); install-time validation accepts both. |

### 4.4 Data & contract changes (Python → JSON → Kotlin)

| File | Producer | Contract change | Compatibility rule |
|---|---|---|---|
| `icons/{skills,spells,talents,emblems}/*.webp`, `icons/manifest.json` | `build_image_assets.py` | Fix roster `hero_id`; allowlist redirects; optional wsrv transcode/size cap | Additive media only; app already falls back when absent |
| `items/portraits/{catalogId}.webp` (+ optional `icons/equipment/{academyId}.webp`) | `build_image_assets.py` | Key portraits **only by verified `catalogId`**; never raw `equipid` | Prevents overwriting curated-ID portraits |
| `heroes/skills.json` | `build_hero_enrichment.py` | Optional additive `skills[].altSkillIds: [Int]` for multi-form kits (S2 only) | Default `[]`; `skillId` stays primary |
| `academy/equipment.json` | `build_academy_assets.py` | Add rename overrides `"magicboots" → 5004`, `"demonboots" → 5007`; optional `iconPath` convention for Academy-only rows | Additive |
| `items/buildpath.json` | `build_academy_assets.py` or new `build_item_assets.py` (R-B) | Add `buildComponents: [{id, quantity, quantityVerified}]` generated from live `buildsFromIds` + `RECIPE_QUANTITY_OVERRIDES`; `buildsInto` = exact reverse edges; keep/synthesize `buildPath`/`buildPathIds` during transition | Loader prefers `buildComponents`, falls back to `buildPath` names on old generations |
| `catalog/items.json` (+ `price/description/stats` sidecars for new rows) | curated migration + audit | Fix `Fleeting Time`/`Flask of the Oasis` → `Magic`; add `recipeTier` (or normalize `tier`); add Floryn `Lantern of Hope` / `Shimmering Lantern`; retire/convert 7 blessing pseudo-items (I-A); consumable grouping | Keep all historical IDs stable; never reuse retired IDs |
| `scripts/validate_assets.py` | — | Validate `buildComponents` IDs/positive quantities, reverse-edge symmetry with `buildsInto`, no name-only ghosts when `buildComponents` present, category vs `equiptypename` audit, missing skill-icon coverage warning | Must pass before commit and CDN sync |

### 4.5 Edge cases

- **Unknown quantity:** API publishes component sets only → default `quantity = 1, quantityVerified = false`; render `×N` **only** when `quantityVerified` (or agreed policy) so we never print a fabricated `×2` or misleading `×1`.
- **Upstream graph anomalies:** e.g. Cursed Helmet's 4 component IDs (direct + sub-component mix) → surfaced by the drift audit and resolved only via reviewed override, not guessed in code.
- **Floryn (`112`):** builds contain `Lantern of Hope (10001)` instead of boots → must resolve to a real item/special chip with its bundled Academy icon, never to catalogue `10001` by numeric coincidence.
- **Multi-form / extra-skill heroes (7):** no positional guess across mismatched counts without verified slot mapping; placeholder until S2 mapping is verified.
- **Cycles / depth cap:** `ItemBuildTree` keeps ancestor-ID cycle guard and `MAX_DEPTH`; ID-based nodes must preserve the same guard.
- **Partial image fetch failure:** per-file left-untouched + manifest only records successfully fetched bytes; `validate_assets.py` warns on referenced-but-missing icons and fails on hash drift/orphans under `icons/`.
- **Old downloaded generations & back stack:** users with a pre-change generation in `filesDir/mlbb-datasets/` or a saved `ItemDetailRoute(itemId)` for a retired blessing ID must get a graceful "no longer in shop" / redirect state, not a crash.
- **Workflow masking:** `update-datasets` should fail (or emit a loud `::error::` / explicit summary status) when the image stage fails *after* icons have already shipped once, so a regression cannot silently ship an empty/broken icon set again. `[DECIDE: hard-fail vs warning once manifest exists — recommend hard-fail once `icons/manifest.json` is committed.]`

### 4.6 Out of scope for v1 (unless explicitly approved)

- Canonical item-ID unification across every sidecar and route (R-C — separate migration).
- Live game detection, remote runtime image fetching in the app, or CDN binary media sync (phase 3 of `dataset-task-split-canvas.md`).
- Re-scoring item `S`/`A` meta tiers from a new formula (no item-rate endpoint exists; recommend dropping unmaintained item meta grades from recipe tier display).
- Refreshing all curated `items/description.json` / `stats.json` prose beyond what the API provides, and rewriting the 26 lane guides.
- Class/lane/attribute SVG icon families (already deferred in `dataset-task-split-canvas.md` §6).

### 4.7 Build order (separate commits / PRs — one bug per change, easiest & safest first)

- [ ] **PR 1 — Item Usage crash fix + regression test.**
  1. Add `ItemUsageTabTest` reproducing Glowing Wand Mid Lane duplicate keys on bundled data + a 3-builds-same-hero synthetic fixture (confirm it fails before the fix in CI/local Gradle).
  2. Apply U1 (unique build key) or U2 (group by hero+lane, per DECIDE #1) in `ItemDetailScreen.kt`.
  3. Verify `:app:testDebugUnitTest` green in PR CI.
- [ ] **PR 2 — Image producer repair + safe equipment icons.**
  1. Add failing Python tests: `LiveSource.hero_ids()` against `test/api/heroes/roster.json` (`hero_id`); equipment `2008 → 1011` portrait mapping (never `2008.webp`); redirect allowlist rejection.
  2. Fix `hero_id`, route equipment art through shared `catalogId` resolution (+ `magicboots`/`demonboots` overrides), add image redirect allowlist, and decide wsrv size/webp transcode params from a dry-run.
  3. Optional (if DECIDE #5 = S2): multi-form `altSkillIds` in `build_hero_enrichment.py` with per-hero fixtures.
  4. Run `python3 -m unittest discover -s scripts -p "test_*.py"` + `validate_assets.py`; run `update_datasets` in GitHub Actions (network open to Rone + wsrv.nl) to populate `icons/` and verify post-build validation + APK size.
- [ ] **PR 3 — Live item recipe graph + catalogue / tier / category cleanup.**
  1. Add reviewed `RECIPE_QUANTITY_OVERRIDES` + anomaly overrides (verified by owner / in-game / wiki on a networked machine — DECIDE #2) and rename overrides.
  2. Generate `items/buildpath.json` `buildComponents` + exact `buildsInto` from the Academy graph; update `ItemBuildTree` + `Models.kt` + `DatasetStore` to prefer ID components and fall back to legacy names.
  3. Clean catalogue: fix Magic items misfiled as Roam; add Floryn's Lantern items; resolve blessings per DECIDE #3 (I-A/I-B/I-C); separate `recipeTier` (1/2/3) from meta badges and fix `itemTierRank` + detail header text.
  4. Update stale expectations in `ItemBuildPathTest` / `ItemBuildTreeTest` (currently asserting removed `Pirate's Dagger` on Malefic Roar and `Dagger ×2` under Legion Sword) to verified current recipes + ID-based cycle/quantity tests.
  5. Extend `validate_assets.py` (component IDs/quantities/reverse symmetry/category audit); regenerate offline from `test/` where possible, then full live `update_datasets` + PR CI (`testDebugUnitTest`, `lintDebug`, `assembleDebug`).
- [ ] **PR 4 — Docs & follow-ups.** Update `docs/main/data.md`, `pipeline.md`, `screens.md` to match shipped contracts (several counts in `data.md` §8/§11 already lag run #391); move canvas to implementation record; queue R-C ID unification and curated `recommendedEmblem`/`recommendedSpells` refresh (`Inspiration`, `Weapon Master` warning) separately.

### 4.8 Verification matrix

| Gate | Where it runs | Command / check |
|---|---|---|
| Python producers + validator | Sandbox & CI | `python3 -m unittest discover -s scripts -p "test_*.py" && python3 scripts/validate_assets.py` |
| Kotlin compile, unit + Robolectric Compose tests, lint, debug APK | CI (`release.yml` PR `ci`) or local JDK 17 + SDK 37 | `./gradlew --no-daemon :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` |
| Live Rone + icon fetch | GitHub Actions `update_datasets` (or owner machine) | `build_* --fetch`, `build_image_assets.py --stage all --fetch`, post-build `validate_assets.py`, APK size check |
| Device smoke test (owner) | Physical phone | Open Glowing Wand → Usage (scroll Mid Lane); expand Skills on Miya + a multi-form hero; inspect Corrosion Scythe / Genius Wand / Regular Spear / Floryn builds; rotate & process-restore on Item Detail. |

---

## 5. Decisions needed before building

1. **`[DECIDE #1]` Usage tab:** **U2** — one tile per hero per lane with `×N builds` + labelled WR (recommended), **U3** expandable per-build list, or **U1** minimal unique-key hotfix only?
2. **`[DECIDE #2]` Component quantities:** since the API has no counts, use a **small reviewed `RECIPE_QUANTITY_OVERRIDES` table** verified against in-game/current wiki (with `×N` shown only for verified counts; recommended) — and can you confirm in-game counts (e.g. Blade of Despair = 1× or 2× Legion Sword, Legion Sword = 1× or 2× Dagger), or should we leave all counts unbadged until verified?
3. **`[DECIDE #3]` Blessings & Roam/Jungle boots:** **I-A** — remove the 7 pseudo-blessings from the shop grid and show Roam/Jungle enchantments on boots (recommended), **I-B** — add all 49 blessed boots as real catalogue items under `Roam`/`Jungle`, or **I-C** — hide pseudo-items only?
4. **`[DECIDE #4]` Equipment icon paths:** write joined equipment art to `items/portraits/{catalogId}.webp` **only when `catalogId > 0`**, and put Academy-only art (Lantern of Hope, blessed boots) in `icons/equipment/{academyId}.webp` (recommended) — or skip Academy-only art until those catalogue rows exist?
5. **`[DECIDE #5]` Skill icon coverage:** **S1** — ship icons for 126/133 heroes now and keep clean placeholders for the 7 multi-form heroes (recommended first), or **S2** — also add `altSkillIds` multi-form matching in the same pass? Include COMBOS skill-icon sequences?
6. **`[DECIDE #6]` Item `S`/`A` badges:** drop the unmaintained `S`/`A` grades from items and show clean **Tier 1 / Tier 2 / Tier 3** recipe tiers everywhere (recommended), or keep `S`/`A` as a separate explicitly-labelled "meta grade" badge?

**Phase 5 (confirm):** Does this plan look right? If yes, answer the `[DECIDE]`s (or say "use your recommendations") and tell me whether to start with **PR 1 (Usage crash)** alone or run PRs 1–3 in sequence. If not, tell me what to change — one thing at a time.
