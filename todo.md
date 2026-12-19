# Patch Notes screen — UI/UX overhaul plan

| | |
|---|---|
| **Status** | Phase 0 shipped (Patch Highlight first card + hierarchy). Phases 1–5 planned, not started. |
| **Updated** | 2026-12-19 |
| **Scope** | `PatchNotesScreen` + friends (`PatchNotesSections`, `PatchNotesMetaSections`, `PatchNotesFormatting`, `PatchHighlight*`), `strings.xml`, `support/docs/main/screens.md` §6 |
| **Inspiration** | The attached Wild Rift patch 8.0 deck (wildriftalpha.com) — analysed in §1 |
| **Verify** | `./gradlew :app:testDebugUnitTest --tests "*Patch*"` (needs JDK 17 + Android SDK; not available in this sandbox) |

---

## 1. Why this screen, and what the reference does so well

The reference deck ("Wild Rift patch 8.0 — WildRift Alpha") is a *magazine cover for a
patch*, not a changelog dump. Anatomy worth stealing:

1. **Cover header** — giant version numeral (`8.0`), one-sentence lede ("Aphelios and
   Renata Glasc arrive, every role gets a quest…"), and two KPI stats ("2 new champions /
   54 champions & items changed"). You know the patch in 3 seconds.
2. **Subject-count sections** — every section is labelled `N subjects` ("16 subjects ·
   Champion changes"). Scope is promised before the reader commits to scrolling.
3. **Spotlight decks for the big stories** — new champions get a full-kit spread (P/Q/W/E/R
   blocks) *before* the generic change list. Importance is expressed as **space**.
4. **Diff tables with mono numerals** — `old → new` rows in JetBrains Mono with `+30%` /
   `−0.01%` deltas. Numbers are the content; typography treats them that way.
5. **Colour-coded, clipped-corner cards** — token-coloured radial glows (purple = item,
   green = buff, red = nerf), notched card corners, status chips with icon + text.
6. **Dark ground + one accent** — `--ground:#0a0e15`, paper text, a single teal/gold accent
   system. Restraint makes the colour that *does* appear mean something.
7. **Table of contents** ("07 Contents") — the deck is navigable, not just scrollable.

Our constraints: Jetpack Compose + Material 3, MLBB Plus ink-navy/gold brand, bundled
offline assets (hero portraits/wallpapers, item icons, lane emblems), WCAG AA contrast
rules, 48 dp touch targets, `labelSmall` ≥ 11 sp typography floor. The plan below ports
the *structure* of the reference, not its pixels.

---

## 2. Current screen audit (as-is, 2026-12-19)

Render order inside `LazyColumn` (`PatchNotesScreen.kt`):

| # | Element | Notes |
|---|---|---|
| 1 | Tab row (Current / Advanced / Event) | Data-driven via `buildPatchTabs` |
| 2 | Event card | Event-only tabs |
| 3 | Summary card | Title + `data.summary` |
| 4 | "Testing Only" notice | Only when `data.warning` set |
| 5 | At a Glance (or Highlights) | Quick-jump portraits grouped by token + highlight bullets |
| 6 | Filter chip row | Non-empty token buckets with counts |
| 7 | Hero change cards (`PatchCard`) | Accent bar, portrait, badge, skills, diff bullets, impact |
| 8 | Item change cards | Same shell |
| 9 | Battlefield / System / Equipment / Meta notes | Plain bullet cards |
| 10 | Meta heroes by lane, Overlay coverage, Source footer | |

**Pain points this overhaul addresses**

| Pain | Evidence | Fix phase |
|---|---|---|
| No "what's the big story?" answer at the top | Reader must parse summary → glance → list to find the Popol revamp | **Phase 0 (done)** — Patch Highlight card |
| Flat hierarchy — a new hero looks identical to a one-line bug fix | All entities share the same `PatchCard` chrome | Phase 0 (badge/KPI), Phase 2 (spotlight decks) |
| No cover/lede/KPI moment | Top bar subtitle carries version + date only | Phase 1 |
| No promised scope ("16 subjects") | Section headers show counts only after you reach them | Phase 1–3 |
| Diff numbers not typographically differentiated everywhere | `tnum` exists in bullets; system/battlefield cards are plain prose | Phase 2 |
| Navigation is scroll-only | No section index; jump exists but is undiscoverable beyond At a Glance | Phase 3 |
| Everything is equally loud | Uniform card surfaces; accent colour only on badges | Phase 4 |
| No motion language | Instant state flips | Phase 5 |

---

## 3. Patch Highlight — the first card ✅ Phase 0 (shipped)

### 3.1 Product rule

> **When a patch contains a notable story, the first card on the Patch Notes screen is the
> Patch Highlight: it names the single biggest change, previews it, quantifies the rest of
> the patch in KPI chips, and jumps to the full record.**

"First card" = first item after the tab row (the tab row is chrome, not a card). On
event-only tabs where no story ranks, the event card remains first — the rule applies
*when a highlight exists*; absence falls back to today's behaviour.

### 3.2 Priority hierarchy (the ranking)

Lower rank wins. Ties inside a kind resolve to the **first row in data order**. This is
exactly the order requested: new hero → new item → revamped hero/item → huge mechanics →
game UI, with a last-resort headline.

| Rank | Kind | Source of truth | Detection rule | Example | Jump target | Badge |
|---|---|---|---|---|---|---|
| **1** | `NEW_HERO` | `heroChanges[]` | `classifyPatchType(type)` contains `NEW` (`"new"`, `"added"`) | Aphelios releases | `CURRENT:hero:<id>` | `NEW HERO` · CircleCheck · success |
| **2** | `NEW_ITEM` | `itemChanges[]` | token `NEW` | Voltaic Cyclosword added | `CURRENT:item:<id>` | `NEW ITEM` · CircleCheck · success |
| **3** | `REVAMP_HERO` | `heroChanges[]` | token `REVAMP` (`"revamp"`, `"rework"`) | Popol & Kupa revamp | `CURRENT:hero:<id>` | `HERO REVAMP` · WandMagicSparkles · gold |
| **4** | `REVAMP_ITEM` | `itemChanges[]` | token `REVAMP` | Duskblade rework | `CURRENT:item:<id>` | `ITEM REVAMP` · WandMagicSparkles · gold |
| **5** | `MECHANICS_UPDATE` | `battlefieldChanges[]` + `systemChanges[]` | ≥1 line matches mechanics keywords **or** ≥4 non-UI lines (volume = "huge") | Jungle rework, role quests | `CURRENT:battlefield` or `CURRENT:system` (whichever contributed; battlefield preferred for volume fallback) | `GAME MECHANICS` · Sliders · info |
| **6** | `UI_UPDATE` | `battlefieldChanges[]` + `systemChanges[]` | ≥1 line matches UI/presentation keywords (only when rank 5 didn't fire) | Shop UI layout pass | `CURRENT:system` (or battlefield if the line lives there) | `GAME UI` · Eye · tertiary |
| **7** | `HEADLINE` | `highlights[0]` | free-form first bullet, last resort | "Revamp: Popol and Kupa — ride Kupa…" | none (the card *is* the content) | `PATCH HEADLINE` · Star · gold |
| — | *none* | — | nothing above matches | buff/nerf-only patch with no highlights | — | no card rendered |

**Rationale for the order**

- *New content outranks changed content* — a release is the primary reason players open
  patch notes (reference deck leads with its two new champions for the same reason).
- *Hero revamp outranks item revamp* — hero identity changes reshape more of the game
  (and hero art/portrait makes a far stronger cover image).
- *Revamps outrank systems* — a rework is a designed headline; system notes are usually
  incremental tuning even when numerous (hence the ≥4-line volume escape hatch for the
  genuinely huge patches).
- *Mechanics before UI* — balance-relevant information has higher reader utility than
  presentation changes.
- *Headline last* — producers' own `highlights[]` text is trusted only when nothing
  structured ranks, so the card never invents a story the data doesn't support.

### 3.3 Detection rules (precise)

Implemented in `PatchHighlight.kt` as pure functions, unit-tested in `PatchHighlightTest`:

- **Mechanics line** (`isMechanicsHighlightLine`):
  `rework* | revamp* | overhaul* | restructur* | mechanic* | reintroduc* |
  new (system|objective|mode|map|feature|gameplay) | systems? (rework|overhaul|update|rebalance|change*)`
  (word-boundary, case-insensitive).
- **UI line** (`isUiHighlightLine`): `ui | interface | hud | menus? | layouts? | displays? |
  screens? | quality of life | qol | vfx | visuals? | cosmetics? | icons? | iconography |
  localization | fonts? | art | ux`.
- **Volume rule**: `battlefield + system` lines that do *not* match the UI regex ≥
  `MECHANICS_VOLUME_LINES (4)` ⇒ rank 5 even with zero keyword hits. UI-only walls
  (4 UI lines) intentionally do **not** get promoted to mechanics.
- Volume fallback jump: battlefield card if present, else system card.
- Entity kinds use the already-projected `PatchHeroCardModel` / `PatchItemCardModel`, so
  token classification (`classifyPatchType`) has exactly one owner.

### 3.4 Model

`PatchHighlightModel` (immutable, in `PatchNotesUiState.highlight`):

- `kind`, `jumpKey` (LazyColumn key or null), `headline` (entity name; blank for
  mechanics/UI — the card formats those from string resources), `subline`
  (role • tier-change • META meta line), `detailTitle` (custom change title, e.g.
  "Revamp — Ride Kupa"), `bullets` (≤3 preview lines), `hero`/`item` (for portraits),
  `stats` (`newHeroes`, `newItems`, `revampedHeroes/Items`, `systemLines`,
  `entityChanges`, derived `revampedTotal`).

### 3.5 Visual spec (`PatchHighlightCard`)

Ported from the reference's cover logic, executed in our design tokens:

1. **Card shell** — `AppShapes.CardLarge`, `surfaceContainer`, **accent hairline border**
   (accent @ 45 % alpha) + vertical accent wash (accent @ 14 % → transparent) so it reads
   as a different *class* of card without breaking the surface system.
2. **Eyebrow row** — `PATCH HIGHLIGHT` (`labelSmall`, tracked, accent colour) +
   trailing kind badge (`AppStatusBadge`: text + icon + colour — never colour alone).
3. **Headline row** — 56 dp entity portrait (`HeroImage` / `PatchItemPortrait`, clipped
   `IconTile`) + `displaySmall` (20 sp bold, mono) headline; `bodySmall tnum` subline
   (role • tier change • META) beneath.
4. **KPI chip row** — accent-tinted chips, `labelSmall tnum`, in fixed order:
   `N changes` → `N new hero(es)` → `N new item(s)` → `N revamped` → `N system change(s)`.
   Zero counts are dropped. This is the reference's "2 new champions / 54 changed".
5. **Detail title** (when present) — `bodyMedium` medium, e.g. "Revamp — Ride Kupa".
6. **Preview bullets** — up to 3, `bodySmall`, bullet prefix.
7. **CTA** — `View change` text button (`patch_highlight_jump`), 48 dp target; expands the
   target card (clears its collapsed state), clears an active filter if the target is
   filtered out, and `animateScrollToItem`s to it. Hidden when `jumpKey == null`
   (`HEADLINE`).
8. **Test tags** — root `patch_highlight`, CTA `patch_highlight_jump`.

### 3.6 States & edge cases

| Case | Behaviour |
|---|---|
| No story ranks | Card absent; screen unchanged (summary/event/glance first) |
| Event-only tab | Highlight (if any) renders above the event card; usually absent |
| Advanced tab | Independent hierarchy per tab (`tabPrefix` keys) |
| HEADLINE chosen | First bullet becomes the headline; At a Glance / Highlights cards show `drop(1)` so nothing repeats |
| Unknown hero/item id | Portrait falls back to letter tile; jump still targets the patch card (no inspect link — card itself has none) |
| Filter active | Highlight card is *not* filtered (it's the map, not the territory); CTA clears the filter if needed |
| `data.warning` present | Notice card renders directly after the highlight (highlight stays first per product rule) |
| Empty bullets | Chips + headline still render; bullets block hidden |

### 3.7 Jump-index integrity (refactor shipped with Phase 0)

`jumpToKey` needs the LazyColumn's exact item order. The two hand-maintained key lists
were consolidated into:

- `fixedKeys` — tabs → **highlight** → event → summary → warning → glance/highlights →
  filters → empty states (shared by both views);
- hero/item keys — filtered (`visibleHeroes/Items`) vs unfiltered (`state.heroCards`);
- `tailKeys` — battlefield → system → equipment → meta → meta-lane → coverage → footer
  (**new**: these were previously missing, so any jump to them silently no-opped).

Both indexes are `remember`ed on exactly the inputs that change membership.

### 3.8 Coverage

- `PatchHighlightTest` (pure JVM, 13 tests): rank order, every kind's win condition,
  mechanics-vs-UI disambiguation, UI-volume non-promotion, headline fallback, null cases,
  stats, keyword detectors (incl. "Build" ≠ UI), custom title/meta line.
- `PatchNotesScreenInputsTest.firstCardIsPatchHighlightRankedByHierarchyAndJumpsToItsSource`
  (Robolectric): first-card placement (bounds above summary), badge + KPI text, CTA jump.
- Existing tests untouched by design: none of their fixtures produce a rankable story.
- `support/docs/main/screens.md` §6 documents the card + test tags.

---

## 4. Target information architecture (Phases 1–3)

```
┌ Cover header (Phase 1) ────────────────────────────────┐
│  PATCH 2.2.23 · Season 42 · Nov 11     [Original|Adv] │  ← tab row stays here
│  2.2.23 (giant mono numeral)                          │
│  Lede: 1–2 sentences from summary/highlights[0]       │
│  KPIs: 2 new · 1 revamped · 10 changed · 5 system     │  ← shared with highlight stats
├ Patch Highlight (Phase 0 ✅) ──────────────────────────┤
│  eyebrow · kind badge · headline · KPIs · preview · → │
├ Section index (Phase 3) ──────────────────────────────┤
│  [Spotlight 1] [Heroes 16] [Items 15] [System 7] …    │  ← sticky chip rail / TOC sheet
├ SPOTLIGHT (Phase 2) ──────────────────────────────────┤
│  New hero / revamp decks: portrait art, kit P/Q/W/E/R,│
│  diff table old → new (mono tnum), impact strip       │
├ Champion changes (16 subjects) (Phase 2) ─────────────┤
│  grouped by token: NEW → REVAMP → BUFF → NERF → …     │
│  card: portrait, badge, skill pills, diff rows        │
├ Item changes (15 subjects) (Phase 2) ─────────────────┤
├ Battlefield & System (Phase 4) ───────────────────────┤
│  subject-count header, keyword-tinted rows            │
├ Meta by lane · Overlay coverage · Source (existing) ──┤
└───────────────────────────────────────────────────────┘
```

Section headers gain the reference's **"N subjects"** promise (`patch_section_*` strings
already carry counts; move them above the fold via the section index).

---

## 5. Visual & motion design system (Phases 4–5)

- **Typography**: reserve `displaySmall`/`displayMedium` (mono, 20–28 sp) for version
  numerals, KPI figures and spotlight names; keep `titleLarge` for card titles; diffs use
  `tnum` everywhere a number can change (`→` already normalised by `normalizeTierArrow` /
  `findDeltaRanges`).
- **Colour**: token colours stay the semantic spine (buff/success, nerf/error, revamp/gold,
  adjust/surface, visual/tertiary). Add at most one new surface treatment: *accent wash*
  (used by the highlight card) — do not introduce per-token card backgrounds (contrast +
  noise risk).
- **Card language**: keep `AppShapes.CardLarge` + hairline border; spotlight decks may use
  `AppShapes.Spotlight` (22 dp) + wallpaper backdrop (`HeroWallpaperBackdrop` already
  exists) to signal importance without new chrome.
- **Motion (Phase 5)**: 220 ms `cubic-bezier(.2,.7,.2,1)`-equivalent easing (Compose
  `tween(220, easing = EaseOutCubic)`), chevron rotation already animated via
  `graphicsLayer`; add staggered entrance for section headers only (never per-bullet), and
  honour `Settings.Global.ANIMATOR_DURATION_SCALE == 0` (Compose default) — no custom
  reduced-motion flag needed if all motion is scale-driven.

---

## 6. Component inventory

| Component | Status | Phase |
|---|---|---|
| `PatchHighlightCard` + `PatchHighlightKind`/`Model`/`Stats` | ✅ shipped | 0 |
| `PatchCard` — accept `emphasis` (normal \| spotlight) param for deck variants | planned | 2 |
| `PatchDiffTable` — structured `old → new` rows (mono, delta colouring, `−`/`+` chips) | planned | 2 |
| `PatchSectionHeader` — "N subjects" + token legend + collapse-all | planned | 2 |
| `PatchSectionIndex` — sticky chip rail / bottom TOC sheet | planned | 3 |
| `PatchCoverHeader` — version numeral, lede, KPI row | planned | 1 |
| `PatchTokenLegend` — icon+text+colour key (teaches the token system once) | planned | 3 |

---

## 7. Interaction & UX details

- **Expand defaults**: spotlight decks expanded; entity cards collapsed (unchanged);
  system/battlefield collapsed; footer collapsed (existing contract, tested).
- **Filters**: keep chip row; add long-press → "only this token across sections"; filter
  state stays `rememberSaveable(tab.id)`; highlight card never filtered.
- **Cross-links**: `View change` (highlight), inspect chips (entity cards), At a Glance
  portraits — all funnel into one `jumpToKey` path (expanded in Phase 0).
- **Back to top**: floating pill appears after scrolling past the section index (Phase 3).
- **Empty/loading/error**: existing `PatchEmptyStateCard` paths retained; add a distinct
  "no story this patch" micro-copy only if the highlight absence is confusing in user
  testing (currently: silent fallback is correct).
- **Deep links**: test tags remain the automation surface; add `patch_highlight_*` to the
  docs table (done).

---

## 8. Data & schema roadmap (producer side, additive-only)

Current data suffices for Phase 0. Later phases should negotiate these **optional** keys
(defaults preserve today's behaviour; loaders use `opt*` per `data.md` §1):

| Key | Type | Purpose | Phase |
|---|---|---|---|
| `patchHighlight` | `{ kind, heroId?, itemId?, target? }` | Explicit producer override of the ranked pick (rank rules stay the fallback) | 2 |
| `highlights[]` | stays `string[]` **or** gains `{ text, kind?, refs? }` objects | Structured headlines → KPI/link chips from prose | 2 |
| `heroChanges[].subject` | `string` | Group cards into reference-style subjects ("The jungle rework") | 2 |
| `battlefieldChanges[]` | stays `string[]`; optional `{ text, tags: ["ui"] }` | Removes keyword-guessing from ranks 5–6 | 3 |
| `cover` | `{ lede, kpis[] }` | Curated cover copy instead of summary slicing | 1 |

Validation: extend `support/scripts/validation/check_patches.py` for any new key
(required-none, type-checked, unknown-kind warning — never fatal).

---

## 9. Accessibility (all phases)

- Contrast: accent washes ≤ 14 % alpha keep text at AA (existing tokens documented in
  `Color.kt`); badge = text + icon + colour (already enforced).
- Touch: every action ≥ 48 dp (`AppTextButton`, chip rows, CTA).
- Semantics: headline marked `heading()`; card states announce Expanded/Collapsed
  (`stateDescription`, already on `PatchCard`); KPI chips are informational text, not
  buttons.
- TalkBack order follows visual order (highlight → summary → …); jump CTA announces its
  target ("View change, jumps to Popol and Kupa").
- Font floor: no meaningful text < 11 sp (`Type.kt` contract).

---

## 10. Performance

- Keep the single `remember`ed `buildPatchNotesUiState` projection per (notes, tab,
  indexes) — highlight computation is O(changes + system lines) inside it (done).
- `contentType` per item kind (added `"highlight"`) so recycling groups correctly.
- Portraits: 48/56 dp decode targets only; wallpapers only on expanded spotlight decks.
- Key-order lists are `remember`ed on membership inputs (done) — avoid adding raw lists
  (`visibleHeroes`) as keys where a cheap derived value suffices.

---

## 11. Phased delivery

### Phase 0 — Patch Highlight first card ✅ (this change)
Ship §3: hierarchy, model, card, jump-index refactor, strings, 13 unit + 1 Robolectric
test, docs. **Exit**: `*Patch*` tests green; real `patches/latest.json` renders
`HERO REVAMP · Popol and Kupa` as first card.

### Phase 1 — Cover header & KPI moment
- `PatchCoverHeader`: giant mono version numeral, season/date meta, lede (curated
  `cover.lede` or `summary` first sentence), KPI row (reuse `PatchHighlightStats`).
- Move tab row into the cover; top bar keeps title only.
- **Exit**: version + lede + KPIs visible without scrolling at 360×800 dp.

### Phase 2 — Spotlight decks & diff tables
- `PatchSpotlightSection` for rank 1–4 stories: wallpaper backdrop, full affected-skill
  kit (`AffectedSkillsRow` already resolves icons), `PatchDiffTable` with mono `old → new`
  and coloured deltas.
- Section headers gain "N subjects" + collapse-all; token grouping order NEW → REVAMP →
  BUFF → NERF → ADJUST → REST.
- Optional `patchHighlight` / structured `highlights[]` schema (§8) + validator updates.
- **Exit**: a new-hero patch shows a full-kit deck above the change list; diff tables
  render deltas without layout shift.

### Phase 3 — Navigation: section index & TOC
- Sticky chip rail under the cover (`Spotlight / Heroes / Items / System / Meta`) wired
  to `jumpToKey`; long-press opens a TOC sheet with subject counts.
- Filter ↔ section interplay documented (filter clears only when target hidden).
- **Exit**: every section reachable in ≤2 taps from any scroll position.

### Phase 4 — Visual upgrade of the long tail
- Battlefield/System/Equipment cards become subject cards (count headers, token-tinted
  rows, keyword chips); meta-notes get quote treatment; coverage card compacted.
- Token legend card shown once per tab.
- **Exit**: no plain bullet-only card remains for content with ≥3 lines.

### Phase 5 — Motion, polish, hardening
- Section-header stagger, expand springs, back-to-top pill; screenshot tests for both
  themes; TalkBack pass; perf trace of scroll on a 40-change patch.
- **Exit**: jank-free scroll (frame time), a11y sweep logged, docs/screens.md final.

---

## 12. Acceptance criteria (overall)

1. First card answers "what's big?" in ≤3 s (highlight or cover).
2. Hierarchy is deterministic, documented here, and unit-tested rank-by-rank.
3. No regression: all existing `*Patch*` tests pass unchanged.
4. Every jump lands on the correct card (filtered and unfiltered views).
5. AA contrast, 48 dp targets, ≥11 sp text, no colour-only semantics.
6. Works offline from bundled assets; no new runtime fetches.

## 13. Risks & mitigations

| Risk | Mitigation |
|---|---|
| Keyword regexes misclassify system lines (i18n, producer phrasing) | Ranks 5–6 only run when no entity story exists; §8 `tags` removes guessing; detectors unit-tested with adversarial cases |
| Highlight card competes with warning notice | Warning renders immediately after; product decision logged in §3.1 |
| Key-order drift breaks jumps | Single shared `fixedKeys`/`tailKeys` construction; Robolectric jump test |
| Scope creep across phases | Phase exit criteria above; ship each phase as its own PR |

## 14. Open questions

1. Should the warning ("Testing Only") ever outrank the highlight? (Current: no.)
2. Do we want a producer `patchHighlight` override in Phase 2, or is ranked-pick enough?
3. Cover lede: curated per patch, or auto-slice `summary`? (Auto first; curated when
   producers adopt §8 `cover`.)
4. Spotlight decks: full kit for *every* new hero, or only when `skillsAffected` resolves
   to bundled icons? (Proposal: full kit always, icons degrade to slot pills.)
