# MLBB Plus — Product Overview

> **One companion for every lane. Practical guidance, available when the match is happening.**

**Project snapshot:** 4 December 2026

**Bundled game-data patch:** 2.2.23 · Original Server · Season 42 (patch live 11 November 2026)

**Data snapshot dates:** heroes 2026-11-23 · items 2026-11-26 · patch notes 2026-11-11 · matchups 2026-11-21 · tiers 2026-11-23 · Jungle/Mid/Gold/EXP guides 2026-11-20 · Roam guide 2026-12-04. The Roam guide and hero lane tags were reconciled for Original Server patch 2.2.23 on 2026-12-04; see the source-audit note below.

**Android application ID:** `com.mlbb.plus`

## 1. What MLBB Plus is

MLBB Plus is a fan-made Android companion for Mobile Legends: Bang Bang. It combines an offline reference library with a floating in-game guide overlay. The main app helps players browse heroes, builds, items, matchups, patch changes, and lane-specific plans. The overlay keeps time-sensitive guide steps, objective timers, and enemy spell tracking accessible while the player is in another app or game.

The current build includes five role guide datasets: Roam, Jungle, Mid, Gold, and EXP. The overlay is implemented as a shared role-aware guide surface rather than five separate overlay services.

The project is not affiliated with or endorsed by Moonton. Mobile Legends: Bang Bang and its assets / game data remain the property of their respective rights holders.

## 2. Mission

Help MLBB players make clearer, faster in-match decisions by presenting useful, understandable guidance without forcing them to leave the game to consult long-form guides.

The product aims to:

- **Reduce friction:** surface the relevant guide, hero, item, and patch context in a few taps.
- **Support every lane:** provide practical role and playstyle plans for Roam, Jungle, Mid, Gold, and EXP.
- **Make information actionable:** prioritize rotations, objectives, timings, builds, counters, and team composition context over unstructured walls of text.
- **Work offline for core reference:** bundle the current hero, item, patch, and guide catalogues in the app.
- **Explain uncertainty:** distinguish measured statistical trends from guaranteed outcomes, especially for counters and teammate synergy.
- **Stay lightweight:** use a single Android app module, Compose UI, bundled JSON, and a focused set of dependencies.

## 3. Vision

Become a reliable, easy-to-use companion for the full MLBB match lifecycle—from draft and hero selection through laning, rotations, objectives, team fights, and post-patch adaptation.

A player should be able to:

1. Choose a lane and playstyle.
2. Review a concise plan and hero/item recommendations.
3. Launch the overlay when it is useful.
4. Read the next actionable step and objective timing without losing game context.
5. Explore a hero, matchup, item, or patch change when they want deeper detail.

Long-term, MLBB Plus should make its information easier to maintain and trust through transparent sources, patch-aware data, robust validation, and a safe update mechanism.

## 4. Who it serves

- **Newer / less technical players:** clear labels, quick-start guidance, explanations of why a recommendation matters, and predictable navigation.
- **Experienced players:** searchable catalogues, filters, sorting, compact statistics, hero-specific matchups, item relationships, and concise overlay controls.
- **Players learning a new lane:** structured role types, strengths/weaknesses, win conditions, lose conditions, core items, spells, and timed steps.

The app should avoid assuming that every user understands game abbreviations or Android overlay permissions. Advanced details can remain available without making the first-use path intimidating.

## 5. Current product capabilities

### Main app

| Area | Current capability |
|---|---|
| Home | Role and guide-type selection, guide briefing (win/avoid conditions, picks, loadout), launch state, and a collapsible lane-mechanics card. Deliberately minimal since 2026-11-27: the CURRENT META patch banner, QUICK START card, patch movers, quick-action shortcuts and top-meta-hero row were removed so the screen is position → playstyle → launch. Patch and meta content live on the Patch tab and in Hero Explorer; quick-start guidance moved to Settings → Knowledge Base. The setup card also deep-links to the device's **background-autostart / battery-optimization settings** (added 2026-11-28): vendor autostart screens are probed via `PackageManager.resolveActivity` (Xiaomi/MIUI, Oppo/ColorOS, Vivo, Huawei/EMUI, Samsung, OnePlus, Asus — see `ui/BackgroundStartSettings.kt`), falling back to Android's battery-optimization list and finally the app-details page. Vendor battery managers kill the overlay's foreground service unless "Background autostart" / "No battery restrictions" is enabled, and there is no public API to read those switches, so the card explains the step and detects the return via `rememberLauncherForActivityResult`. The restricted `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` dialog is deliberately not used (Play policy) — settings redirects only. |
| Heroes | Search, one chip row (role chips led by a **Filters** chip that opens a bottom sheet with tier bands + sizes and lanes), sorting (recommended, meta rank, win/pick/ban rate, name), grid or list layout (list groups heroes into tier bands and shows the meta rank and a low-sample tag), hero cards (tier, win rate with trend arrow, lanes), hero detail in five tabs — Overview (**skill kit with cooldown, tags and level-up priority**, lore, specialty, combos), Stats (**meta standing: ranks, scores, low-sample flag; 7-day win/pick/ban trend**), Builds (**popular measured builds per lane with pick/win rates — top build expanded, the rest collapsed to one-line rows — win-rate-by-match-length chart**, spell and emblem/talent descriptions from the Academy reference tables, core build), Counters and Synergies (measured deltas with source/date) — plus hero relationships and guide references |
| Items | Search, category chips with counts and an **In builds** toggle, sorting (recommended, price, most-built, build win rate), grid or list layout (list groups items into category bands), item cards (price, category, how many measured builds use it and their average win rate), item details in four tabs — Overview (stats/passives/actives, Academy equipment data where the bundled record has gaps, related items), Build Path, Usage (**measured build count, average win rate, lanes, and the heroes that build it banded by lane**) and Hero Links (catalogue hero/item relationships) |
| Patch | Original Server patch summary, hero/item changes, equipment/battlefield/system notes, links to affected entities |
| Settings | Overlay permission flow, a **STARTUP PERMISSIONS section of status-indicator rows** (autostart and battery/background restrictions open the owning phone-settings screens), Help & Knowledge Base reader, bundled-data diagnostics, display-mode selector, a collapsed-by-default security & integrity card that expands into findings, hardening lanes and the manual re-check action, and a collapsed-by-default dataset card showing all nine dataset-group versions with an all-datasets HTTPS update action plus a live mini download log (downloaded data applies after the app process restarts) |
| Knowledge Base | In-app help library (`KnowledgeBase.kt`): **18 topics**, list + reader with prev/next, related topics, quick-reference tables, common mistakes, and "using this in MLBB Plus" tips. Two-pane on windows ≥840dp, list → reader on phones. The reader opens on the first entry, **Quick Start: Set Up Your Floating Guide** (moved here from Home on 2026-11-27). |

### Floating guide overlay

- Role-aware guide plans sourced from the five `*_guide.json` assets.
- Guide type / playstyle selection.
- Timed instruction steps and phase / callout content.
- Objective timing support for Turtle and Lord.
- Battle-spell defaults and enemy spell cooldown tracking.
- Compact / expanded presentation and touch interaction state.
- **Orientation modes (added 2026-11-27).** Portrait shows only a round bubble, which can be dragged — and dropped onto the trash target at the bottom of the screen to close the widget. Landscape opens the bubble into the full guide with a smooth transition (tap the bubble). Rotating to portrait collapses the guide to the bubble again. The card keeps its clock and objective state while folded. The guide card has **two rows**. Row 1 is the header: a chevron that collapses the card back to the floating bubble (parked beside the timer: `| < | 00:01 | R2 | …`), the timer, role and plan (e.g. `E4`), turtle or lord timer (`T 00:23`, `L UP`), a + / − button that folds the guide, and > to open the spell tracker. When the card idles it still dims to 35%, but the two timers (game clock and objective) and the spell tracker cells never join the fade — they stay fully visible so they can be read mid-fight (added 2026-11-28). There is no x button: the floating widget is dismissed chat-head style — drag the bubble, a trash target appears at the bottom of the screen, and releasing the bubble on it closes the overlay (an intentional drop only; a cancelled gesture never closes it). The tracker is hidden by default; opening it widens the card to 70% of the screen width without making it taller. Its five cells are one letter per enemy lane (E J M G R) and show seconds left while cooling down. Row 2 is the current step, shown while the guide is open. Each orientation's screen size is recorded automatically on launch and on rotation (`ScreenProfiles.kt`), and each orientation keeps its own bubble position as a fraction of the screen.
- Foreground notification with an explicit Stop action.
### Bundled data snapshot

Validated against the bundled assets on 2026-12-05 (`python3 scripts/validate_assets.py`; two warnings, both about Academy names/ids the trimmed seed cannot join yet — see the Academy rows below).

**Data sources.** Three providers feed the bundled datasets: the curated MLBB catalogue (heroes, items, lore, lane guides — references in [links.md](links.md) §3), **MLBBDex** for the editorial tier snapshot (`tier`, `tierSource`, `tierUpdated`), and the **Rone Arena API** for measured statistics — win/pick/ban rates and the rankings block, per-hero matchups with deltas, skill cooldowns/tags/priority and combos, daily trends — plus the Academy tables (battle spells, talents, roles, equipment, per-hero builds, win rate by match length). Rone is consumed only by the build-time producers and never called by the app; its terms (50 requests / 10 s, visible attribution, non-commercial use) and the endpoint map are in [links.md](links.md) §7, and the producer → JSON → Kotlin chain is in [structure.md](structure.md).

| Dataset | Snapshot contents |
|---|---|
| `catalog/heroes.json` + `heroes/*.json` sidecars | **133** hero records (`version 2.2.23-tier-2026-11-23`, `updated 2026-11-23`, `patchDate 2026-11-11`) split by concern: catalogue identity + patch manifest, tier snapshot (`ranking.json`), lore, skills, matchup provenance (`synergies.json`), stats, build (`build.json`), and Academy measured data (`academy.json`); **13** hero patch changes, **2** equipment changes. Newest roster entries: Obsidia (130), Sora (131), Marcel (132), Hirara (133). Dori (Advance Server 2.2.30) is deliberately excluded — Original Server 2.2.23 only. |
| `catalog/items.json` + `items/*.json` sidecars | **99** item records, **all active** (`totalItems=99`, `totalActiveItems=99`; `version 2.2.23-buildtree-2026-11-23`, `updated 2026-11-26`, build tree 2026-11-23) split by concern: catalogue identity, price, build path, stats, passive/active descriptions, and matchups; plus **10** item patch notes. Categories: Attack 31, Magic 25, Defense 25, Movement 8, Roam 6, Jungle 3, Attack & Magic 1. Grew from the original 41 records: 66 items added 2026-11-21 (Tier 1/2 components + missing Tier 3), then legacy/duplicate entries removed 2026-11-26 (Courage Mask 4003, shop Favor 4004, Athena's Shield 3004 → Valkyrie's Shield 3015, Twilight Armor 3007). |
| `patches/latest.json` | Patch 2.2.23 Original Server, dated **2026-11-11**, Season 42: **10** hero changes, **2** item changes, 3 battlefield, 2 system, 4 highlights, meta notes, Roam guide link. `previousPatch` records 2.2.16a (14 Oct 2026) as archived — only the latest patch is kept in the file. No `originalServer` / `advancedServer` / `nov01` blocks, so the Patch screen shows the Current tab only. |
| `heroes/ranking.json` | Tier snapshot (`version 2.2.23-tier-2026-11-23`) plus the generated Rone `rankings` block (`rone-all-7d-20261204-339234541a93e14c`, 133 hero entries, provider/scope/reliability metadata). The rankings block is generated by `scripts/build_hero_rankings.py`, which merges it into this file; `JsonLoader.loadRoneRankings` overlays it by hero id (tier, win/pick/ban rates, `hasTrackedData`). |
| `academy/reference.json` + `academy/equipment.json` | Academy reference data from `/api/academy/*` (`version academy-2026-12-05`, Academy game version **2.1.18**): **12** battle spells with short and full descriptions, **26** emblem talents with tier and description, **7** roles/emblems with their attribute lists. `equipment.json` lists **23** published equipment entries with type, stat/passive tips and upgrade parent — a trimmed seed; the pipeline's first `update_academy` run fills the remaining published entries. Generated by `scripts/build_academy_assets.py`. |
| `heroes/academy.json` | Per-hero Academy sidecar (`version 2.2.23-academy-2026-12-05`): one record for each of the **133** catalogue heroes (install validation requires id parity); in the seed only hero 122 is populated — three measured Jungle builds (items, emblem, spell, pick/win rates) and a six-bucket win-rate-by-match-length series. The `heroes` stage fills the rest on its first run. |
| `guides/<role>/` guide files | **26** role/playstyle types, **286** timed steps (6 Roam types / 66 steps; 5 each for Jungle, Mid, Gold, EXP / 55 steps each), stored as `<role>/meta.json` plus `<role>/<type>/{profile,steps}.json`. All five guides identify patch **2.2.23** and `latest = true`; the Roam guide was updated 2026-12-04 and audited against the recorded third-party references and bundled 2.2.23 data. This records the guide's declared target, not a claim that every tactical recommendation is authoritative. |
| Hero portraits | **133** bundled WebP portraits under `assets/heroes/portraits/`, one per hero record; all declared paths resolve. |
| Item portraits | **99** bundled WebP portraits under `assets/items/portraits/` (`items/portraits/{id}.webp`), one per active item; all declared paths resolve. Each record also carries a remote `portrait` URL (Fandom) as provenance metadata; the app does not fetch those remote portrait URLs. Coil renders an initials fallback if a bundled asset is unreadable. Artwork is original illustrative art, not official game art. |

**Merged Patch view:** `JsonLoader.loadPatchNotes()` treats `catalog/heroes.json` as the authoritative hero-change manifest and merges its 13 entries with the 10 in `patches/latest.json`, de-duplicated by hero ID. The Patch screen therefore lists **13** hero changes (the 10 from the patch file plus Lukas, Karrie and Kagura from the manifest); where both files carry the same hero, the manifest entry wins.

The matchup snapshot is dated 2026-11-21, all ranks, past one day. It contains three relationship concepts: toughest matchups, favorable matchups, and best measured allies. The derivation and fallback approach are documented in [links.md](links.md#3-mlbb-game-data-and-matchup-references). These are statistical associations, not deterministic advice.

The tier snapshot is dated 2026-11-23 (all ranks, all lanes): S+ 18, S 16, A 32, B 46, C 21. `isMeta` is true exactly when tier is S+. Provenance and method are in [links.md](links.md).

#### Current data notes and open issues

1. **Roam guide source review completed (2026-12-04).** `roam_guide.json` targets Original Server patch 2.2.23 and is marked `latest = true` based on MLBBDex's patch index, which distinguishes it from Advanced Server 2.2.32. Its 34-entry Roam candidate pool and the bundled hero lane arrays were reconciled to MLBBDex; third-party scope and remaining provenance notes are recorded in `meta.source_audit`.
2. **`items.json.notes` clarified (2026-12-04).** Replaced the five bare keys with verified catalogue notes for the Broadsword alias, per-item portrait URL pattern, blessing records, equipment source, and lack of a separate portrait-overrides map. The notes remain unused by app code.
3. **`items.json.patchChanges` (10 entries) is not surfaced anywhere.** `loadPatchNotes()` merges only `heroes.json.patchChanges` and `heroes.json.equipmentPatchChanges` (2 entries), so item removal notes and the Chastise Pauldron / Antique Cuirass / Twilight Armor details in `items.json` never reach the Patch screen. Decide whether to merge them (with de-duplication) or drop the duplicate copy in `heroes.json`.
4. **Dangling reference.** `items.json.patchChanges` points to `items_portraits.md`, which is not in the repository.
5. **Duplicate relationship fields.** Each hero carries both `counters`/`counteredBy`/`synergies` and `goodAgainst`/`badAgainst`/`goodWith`/`bestPartners` with identical values. The UI reads the second set. Keep one pair, or document which is canonical, before the two can drift.

## 6. Product principles

1. **Useful before clever:** the next action should be obvious; avoid decorative complexity that competes with gameplay information.
2. **Progressive disclosure:** beginners see plain-language explanations first; technical/statistical detail remains accessible on demand.
3. **Trust through provenance:** show source, update date, rank scope, and limitations for volatile data.
4. **Offline-first reference:** core catalogue and guide reading should remain available without a network connection.
5. **One source of truth per dataset:** hero/item IDs and shared metadata should resolve consistently across screens and guide references.
6. **Protect the game experience:** overlay behavior should remain predictable, dismissible, readable, and respectful of Android permission controls.
7. **Patch-aware, not patch-assumptive:** stale data must be identifiable; do not imply that an old build reflects the current live patch.

## 7. Technology stack

| Layer | Current implementation |
|---|---|
| Language | Kotlin 2.4.21 |
| Android build | Android Gradle Plugin 9.1.1; Gradle wrapper 9.3.1 (committed `gradlew`) |
| Android SDK | compile 37, target 36, min 29 |
| Runtime | Single Activity + Android foreground Service |
| UI | Jetpack Compose, Material 3, Compose BOM 2026.11.01 |
| Lifecycle / Activity | AndroidX Lifecycle 2.11.1; Activity Compose 1.13.0 |
| Images | Coil Compose 3.6.3; bundled WebP portraits |
| Data format | Local JSON assets parsed with `org.json` into Kotlin data classes |
| Preferences | `SharedPreferences` for last role, last guide type, and auto-start setting |
| Overlay | `WindowManager` / `TYPE_APPLICATION_OVERLAY` host with ComposeView (`JetOverlay`) |
| Service | Android foreground service declared as `specialUse` for the overlay use case |
| Release optimization | R8 minification and resource shrinking enabled for release |
| Runtime hardening | RootBeer 0.1.2 root indication; in-app RASP (signer, debuggable, debugger, tracer) shown in Settings; Play Integrity deferred; see [hardening.md](hardening.md) |

There is no remote backend, authentication, analytics SDK, database, dependency-injection framework, or repository layer in this snapshot. The repository does include JVM unit tests (including Robolectric and Compose tests); these do not replace device/OEM verification.

## 8. Roadmap

Roadmap status is based on code and bundled assets in this repository snapshot, not on an external project board.

### Current baseline — Catalogue + five-role guide (implemented)

- [x] Single Android app module and launcher experience.
- [x] Compose main app with Home, Heroes, Items, Patch, and Settings sections.
- [x] Hero and item catalogue with detail screens and cross-links.
- [x] Five role guide assets: Roam, Jungle, Mid, Gold, and EXP.
- [x] Shared role-aware floating overlay and foreground notification / Stop action.
- [x] Objective timers and enemy battle-spell tracking in overlay.
- [x] Kotlin unit tests (JVM, including Robolectric): widget layout rules and overlay card composition. The spoken-coach tests were removed with the feature.
- [x] Patch-note integration and guide references on hero/item details.
- [x] Matchup and synergy fields for all 133 heroes, with methodology and source notes.
- [x] UX refinements for quick start, search/filter/sort, navigation, and settings diagnostics.
- [x] Asset validator (`scripts/validate_assets.py`): JSON syntax, declared totals, unique IDs, portrait paths, matchup self-links/duplicates/unresolved IDs, guide pick linking, patch-change ID ↔ roster name cross-checks, and cross-file patch-version agreement.

### Next priorities — reliability and maintainability

- [x] Reproducible build: the Gradle wrapper (9.3.1) is committed, CI runs `./gradlew`, and JDK 17 / SDK 37 are recorded in `docs/main/setup.md`. The CI workflow is green on GitHub (PR #28: 3m56s, all steps passed), closing OPEN-1 in `docs/temp/review-2026-11-27.md`.
- [x] Wire `scripts/validate_assets.py` into CI and release builds: the unified `release.yml` workflow runs it on every PR and before every release build.
- [x] Consolidate dataset update, CI, and release builds in `release.yml`: PRs run CI only; manual dispatch exposes three checkboxes (update assets, CI, release build) all enabled by default, selected stages run in order (update assets → CI → release), and each later stage waits for every earlier selected stage to succeed. Unchecking CI permits a build-only manual run. The push/PR Python test job (`python-tests`) lives in this workflow as well; `update-dataset.yml` was removed.
- [x] Workflow actions run on Node 24: checkout v7, setup-python v7, setup-java v6, setup-android v4, upload-artifact v7, setup-gradle v5. `gradle/actions` is deliberately held at v5 — v6 relicenses its caching component (`gradle-actions-caching`) as proprietary commercial software, so upgrading is a licensing decision, not a routine bump.
- [x] Reconcile the Roam guide and 34-entry lane candidate pool to the 2.2.23 Original Server snapshot (2026-12-04), with source scope and caveats recorded in the asset metadata. This is a provenance/content review, not a guarantee that tactical advice applies to every match.
- [x] Replace the five bare `items.json.notes` keys with verified catalogue notes (2026-12-04). The notes remain documentation metadata and are not read by the app.
- [ ] Decide whether the ten `items.json.patchChanges` entries should be surfaced on the Patch screen or remain asset-only; document the decision and avoid duplicate display with the existing patch manifests.
- [ ] Collapse the duplicated hero relationship fields (`counters`/`counteredBy`/`synergies` vs `goodAgainst`/`badAgainst`/`goodWith`/`bestPartners`) to one canonical pair.
- [ ] Add Kotlin unit tests for JSON parsing, guide linking, matchup resolution, and patch merging.
- [ ] Consolidate the duplicated guide JSON parsing logic so screen summaries and overlay execution cannot silently diverge.
- [ ] Add a visible data freshness / source details screen and a consistent stale-data warning.
- [ ] Continue patch-by-patch reviews of guide recommendations; the 2026-12-04 Roam audit is recorded in `guides/roam/meta.json` (`meta.source_audit`). Jungle, Mid, Gold and EXP still carry their 2026-11-20 metadata and should be reviewed when their content is next changed.
- [~] `./gradlew assembleDebug`, `assembleRelease` and `bundleRelease` pass on JDK 17 / SDK 37 in the 2 GB sandbox (2026-11-27 later pass). The release is test-signed unless upload-key secrets are set. Remaining: a green GitHub run, and reducing native size by ABI filtering (review DEC-1).
- [ ] Verify accessibility, large text, landscape, and tablet/foldable layouts on real devices or emulators.
- [ ] Test overlay permission, foreground-service start/stop, notification behavior, and OEM-specific restrictions across supported Android versions.

### Medium-term roadmap — content and user control

- [ ] Add a versioned data-update pipeline with integrity checks, rollback, and offline fallback; keep the bundled assets as the safe baseline.
- [ ] Add rank / server / patch scope filters to matchup and meta statistics when reliable source data supports them.
- [ ] Explain matchup direction, sample limitations, and recommendation confidence in the UI.
- [ ] Add per-hero role/loadout recommendations and draft planning that accounts for the full team composition.
- [ ] Add bookmarks / favorites and recently viewed heroes or items.
- [ ] Add overlay customization for size, opacity, position, and compactness, with sensible defaults.
- [ ] Add optional guide-language support and clearer glossary explanations for game terms.

### Longer-term possibilities — only after data quality and reliability are established

- [ ] User-configurable guide profiles and saved builds.
- [ ] Patch-diff history and notifications when tracked heroes/items change.
- [ ] More advanced draft assistant and team-composition analysis.
- [ ] Local analytics / training mode to help users review their own decisions without collecting sensitive account data.
- [ ] Optional community guide contributions with review, provenance, versioning, and moderation.

These are proposals, not commitments or implemented functionality. Prioritize correctness, accessibility, and reliability before adding more recommendation surfaces.

## 9. Quality gates for future releases

A release should not be considered ready until:

- The app assembles in both debug and release configurations.
- `python3 scripts/validate_assets.py` passes with zero failures.
- JSON parsing tests pass and every referenced hero/item ID resolves.
- Every guide hero pick and core item either resolves or is explicitly documented as unlinked.
- Matchup arrays contain no self-links or duplicate IDs, and their direction is tested.
- Every patch-change entry's ID matches the roster ID for its name (`patch_notes.json` and `heroes.json.patchChanges`), so Patch rows link to the right hero/item.
- `heroes.json`, `items.json`, and `patch_notes.json` agree on the bare patch number, and any version data-stamp suffix is stripped before it is compared with a guide's `meta.patch`.
- No guide declares `meta.latest = true` while pinned to an older patch.
- Asset paths resolve or show a designed fallback.
- The overlay starts, updates, hides, and stops correctly; notification and permission flows work.
- Screens remain usable with TalkBack, enlarged text, narrow phones, landscape, and larger windows.
- Data source, snapshot date, patch, rank scope, and known limitations are documented.

## 10. Where to go next

- Read [structure.md](structure.md) for the current file map, dependencies, and runtime/data flow.
- Read [links.md](links.md) for platform/library references, game-data sources, and matchup methodology.
- Read [setup.md](setup.md) for build, test, signing, and asset-validation instructions.
- Read [icons.md](icons.md) for the app icon registry and lane-emblem provenance.


## 11. UX / UI implementation record

The current app-screen refresh improves first-use clarity and navigation while intentionally preserving the floating overlay implementation.

Implemented refinements:
- Home guides the player through choosing a position, selecting a playstyle, and enabling the floating guide. *(The plain-language QUICK START card that explained those three steps moved to Settings → Knowledge Base on 2026-11-27; the flow itself is unchanged and the guide card still drives it.)*
- Setup terminology uses clearer labels such as **Position**, **Playstyle**, **Enable Widget**, and **Display over other apps**.
- Overlay permission is requested through a direct Android Settings action with an explanation, rather than a misleading in-app permission switch.
- The startup preference remembers the last selected position and playstyle and can start the guide on app launch when overlay permission is already granted.
- Back handling, section navigation, and detail-page return behavior were improved.
- Hero and item explorers include sorting, clear-filter actions, result counts, and useful empty states; search/filter/sort state and the selected patch tab are preserved during navigation.
- Wider windows use a responsive navigation rail; phones retain bottom navigation. Home content width is constrained on larger screens.
- Technical data-file diagnostics are grouped in an expandable troubleshooting section.
- Compose toggle semantics and practical minimum touch sizes support accessibility.

The refresh did not change the overlay implementation files: `WidgetOverlayService.kt`, `JetOverlay.kt`, and `OverlayWidgets.kt`.

### Home simplification (27 November 2026)

Home was cut back to the core task. Removed: the **CURRENT META** patch banner (a clickable card at the top that opened Patch notes), the **QUICK START** card, the **PATCH MOVERS** row, the **QUICK ACTIONS** row (Hero Explorer / Item Explorer / Patch Notes shortcuts) and the **TOP META HEROES** row. Rationale: the bottom navigation bar (and rail on wide windows) already reaches every section, so the shortcuts duplicated it; and the banner/movers/meta rows pushed the guide setup below the fold on small phones.

Home is now: header → guide setup card (position, playstyle, briefing, picks, loadout, status chips, Launch) → collapsible lane-mechanics card → floating Launch button. The mechanics card **starts collapsed**, with its section title inside a 56dp header row that toggles it and a subtitle reporting how many notes and rules are inside; expand/collapse state is saved and resets when the role changes.

Two follow-on corrections: `HomeScreen` no longer accepts `onOpenHeroes` / `onOpenItems` / `onOpenPatchNotes` (their only consumers were removed, and an accepted-but-unwired callback is a silent no-op), and `GameData.topMetaHeroes` had no caller after that removal — it has since been deleted rather than left as dead code; the equivalent "current meta" signal is now `Hero.isMeta`, driven by the generated Rone rankings block (see `structure.md` §4).

> **Correction (27 November 2026):** this section previously stated that `MLBBPlusTheme.kt` was unchanged. It has since been extended: the file holds two separate themes — `AppUiTheme` / `AppUiColors` for the main app and `MLBBPlusTheme` / `MLBBPlusColors` for the floating overlay. The Material 3 redesign pass added `darkTheme` / `dynamicColor` parameters to `AppUiTheme` and pointed it at the new `Color.kt` / `Type.kt` token files. **The overlay theme and overlay behaviour were not changed**, and `AppUiTheme` still defaults to dark because screens read `AppUiColors.*` directly. See [structure.md](structure.md).

## 12. Matchup snapshot audit summary

The 2026-11-21 matchup audit reports:
- 133 heroes total; all 133 have favorable-matchup entries, toughest-matchup entries, and best-measured-ally entries.
- All 133 have at least three toughest matchups.
- Toughest-matchup lists contain 3–5 entries; favorable-matchup and best-measured-ally lists contain 4–5 entries.
- Direct MLBBHub counter fallback was used for 43 heroes.

The fallback roster is: Angela, Arlott, Aulus, Aurora, Badang, Brody, Carmilla, Cecilion, Chou, Claude, Clint, Dyrroth, Guinevere, Gusion, Hayabusa, Hilda, Hirara, Julian, Kadita, Kagura, Lapu-Lapu, Leomord, Lesley, Luo Yi, Martis, Minotaur, Miya, Moskov, Nana, Natan, Nolan, Novaria, Obsidia, Paquito, Pharsa, Selena, Sora, Suyou, Terizla, Vexana, Yi Sun-shin, Yu Zhong, and Zetian.

The audit is a coverage/shape check, not proof that every recommendation is strategically correct. Interpret the relationship fields using the methodology summarized in the Sources section of `links.md`; matchup associations are not guarantees.


## 13. Refactoring snapshot (21 November 2026, re-verified 27 November 2026)

The current implementation includes shared `AssetImage` rendering, item status handling, saveable catalogue filters/sorting, and overlay role/playstyle validation. The bundled asset validator currently reports all local portrait paths resolving for 99 item and 133 hero records. See [structure.md](structure.md) for the runtime/file map and [setup.md](setup.md) for build and validation commands.

> **Correction (27 November 2026):** this section previously said the refactor "switches hero/item catalogues to adaptive grids". The shipped code uses `GridCells.Fixed(5)` in both `HeroesScreen.kt` and `ItemsScreen.kt`, with an explicit comment that `Adaptive` produced three ~102dp columns on a phone. Fixed(5) is the current reality; an adaptive grid (`GridCells.Adaptive(64.dp)`, which equals five columns on a 360dp phone) is a *proposal* in [structure.md](structure.md), not implemented behaviour.

## 14. Data refresh record (27 November 2026)

The bundled JSON was refreshed after the 21 November documentation pass (heroes 2026-11-23, items 2026-11-26, guides 2026-11-20). The docs were out of date; they are now synced to the assets, and the refresh exposed three defects that were fixed in this pass:

| Defect found in the refreshed data | User-visible effect | Fix |
|---|---|---|
| `patch_notes.json` listed Masha with `heroId: 87`; hero 87 is **Baxia** (Masha is 88) | Masha appeared **twice** on the Patch screen, and tapping that row opened **Baxia's** detail screen | Corrected the ID to 88 in `patch_notes.json`; the merge now de-duplicates to a single Masha row (13 hero changes total) |
| `heroes.json.version` now carries a data stamp (`2.2.23-tier-2026-11-23`) and `displayVersion` passed it through unmodified | Patch header read "Patch 2.2.23-tier-2026-11-23"; the guide-coverage card and the **in-match overlay** labelled all five guides as "older than" the live patch, even the four written for 2.2.23 | Added `PatchNotesFile.shortVersion` (bare patch number) and used it in `PatchNotesScreen`, `OverlayWidgets`, `SettingsScreen`, `HomeScreen`, `HeroesScreen`, `ItemsScreen` — replacing three copies of the same `substringBefore("-")` expression |
| The Patch card date came from `heroes.json.updated` (2026-11-23, the data refresh) | The patch card implied 2.2.23 landed on 23 Nov instead of **11 Nov** | `loadPatchNotes()` now prefers `heroes.json.patchDate`, falling back to `updated`, then to `patch_notes.json.date` |
| Settings judged guide staleness as `!g.latest && patch mismatch` | At the 27 November refresh, `roam_guide.json` incorrectly declared `latest: true` while pinned to 2.2.16a | Staleness keys off patch compatibility; the Roam asset now targets 2.2.23 and declares `latest: true`, with the source-audit scope recorded in its metadata |

The validator is maintained at `scripts/validate_assets.py`; the current version checks asset syntax, counts, IDs and cross-file references. On 2026-12-04, it passed against this checkout with zero warnings. Run it again after changing bundled data; validation checks structure and references, not gameplay truth.

Remaining data/content follow-ups: decide whether `items.json.patchChanges` should be surfaced on the Patch screen (without duplicating the existing hero/equipment manifest); remove or document the dangling `items_portraits.md` pointer in `items.json.patchChanges`; and choose/document a canonical representation for the duplicated hero relationship fields. The Roam guide/source review and notes-field clarification are complete for the stated 2.2.23 scope; other role guides retain their 2026-11-20 metadata and should be rechecked when updated.
