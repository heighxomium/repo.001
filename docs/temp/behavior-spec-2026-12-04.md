# Expected Behaviour and UI/UX Spec, derived from the source

**Status:** Reference for the rebuild (2026-12-04). Describes what the current app is meant to do, so the rewrite has a target. It does not change any code.
**Source of truth:** the code on branch `arena/fe7ea955-repo-001` (base `61416f4`). File references are to `app/src/main/java/com/mlbb/plus/` unless stated.

**Evidence levels used below:**

- **[T]** Pinned by a unit test. Treat as a hard requirement.
- **[C]** Stated in code or KDoc comments. Treat as the intended behaviour.
- **[X]** Visible in the code, but looks unintended or inconsistent. Do **not** copy it without a decision.

## 1. Product in one paragraph

MLBB Plus is an offline-first Android companion for Mobile Legends: Bang Bang. It has two parts. The **app** is a set of reference screens (Home, Heroes, Items, Patch, Settings) backed by bundled JSON. The **floating guide** is an overlay service that sits over the game: a bubble, and in landscape a guide card with a match timer, objective timers, and enemy battle-spell cooldowns. It is an independent fan project and is not affiliated with Moonton [C: `readme.md`, `docs/main/overview.md`].

## 2. Navigation and app shell

- **Five top-level tabs** [C, `AppRoute.kt`]: Home, Heroes, Items, Patch, Settings. Tab order and labels are fixed. Each tab keeps its own back stack and restores state (`saveState`, `restoreState`, `launchSingleTop`) [C, `MainActivity.kt` `navigateToTab`].
- **Bottom navigation bar** on portrait, **navigation rail** on landscape [C, `MainActivity.kt` ~L270–340].
- **Detail routes** sit above the tabs: hero detail (by hero id), item detail (by item id), knowledge base, diagnostics [C, `AppRoute.kt`].
- **Back behaviour:** predictive back is enabled [C, manifest `enableOnBackInvokedCallback`]. Detail screens show a visible back control (`DetailBackBar`) [C, `docs/main/structure.md` §11].
- **Diagnostics has its own launcher icon** that opens the log screen directly, so logs are reachable even if the main screens fail [C, manifest].
- **Splash:** the window is blank until the catalogue is in memory. Screens are composed only after that [C, `MainActivity.onCreate`].
- **Snackbars:** overlay running, permission needed, return from background-start settings [C, `strings.xml`].

## 3. Home

Sections, in the order the code draws them [C, `HomeScreen.kt`]:

1. **Role selector** (Roam, Jungle, Mid, Gold, EXP) and a **playstyle/position** selector for the role's guide types [C, `RolePanel`].
2. **Guide briefing** for the selected type: step count, type count, and the hero picks, each with tier chip ("Tier S+", etc.) [C, `GuideTypeBriefing`, `PickChip`].
3. **Mechanics card**, collapsed by default, with a 56 dp header, a rotating chevron, a remembered expand state per role, and TalkBack `stateDescription` [C, `MechanicsCard`, `docs/main/structure.md` §11].
4. **Launch control**: "Launch Widget" when the overlay permission is granted; "Enable Widget" otherwise, which opens the Android overlay permission screen [C, `strings.xml`, `MainActivity.launchWidget`].
5. A shortcut to the autostart / battery settings ("Open autostart / battery settings") [C, `HomeScreen.kt`]. The auto-start switch itself lives in Settings (§7).

**Launch rules** [C, `MainActivity.kt` `MLBBPlusApp`]:

- Opening the app with **auto-start-last-role** on, overlay permission granted, and no overlay running starts the guide once per session with the last role and playstyle.
- The overlay state is refreshed on every resume and whenever the service's running flag changes.

## 4. Heroes and hero detail

**Heroes list** [C, `HeroesScreen.kt`]

- Header: "Hero Explorer", subtitle "Patch X • N heroes", a count line "N of M heroes" [C].
- Search by name, title or role. Filters: category, role, tier. Sort control with visible label [C, `docs/main/overview.md` §11].
- Five fixed columns, `GridCells.Fixed(5)`, on phone (a comment records that adaptive grids produced three ~102 dp columns) [C, `docs/main/overview.md` §11].
- Search, filters and sort are saveable across rotation [C].
- Empty states: "No matching results", "Clear filters", "Clear search" [C, `strings.xml`].

**Hero detail** [C, `HeroDetailScreen.kt`]

- Header: role • lane, and rate chips: WIN, PICK, BAN, and a "Tier X" chip with "Meta snapshot <date>" [C].
- Sections: HERO LORE, SPECIALTY, RECOMMENDED SPELLS, CORE BUILD (linking to item detail), BEST PARTNERS, WORKS AGAINST, BAD AGAINST [C].
- Credit line at the foot of the rate area: **"Data from Rone Arena API. Game data © Moonton."** [C; also required by the test "the credit and the non affiliation line are the required wording"] [T].
- Portrait source line: "Source: Mobile Legends Wiki (Fandom)" [C].

**Rates** [T]: every hero carries measured rates; rates are decimals in [0, 1] and are displayed as percentages. The meta flag follows the S+ tier; the tier distribution matches the published snapshot; the snapshot declares when it was measured [T, `HeroMetaSnapshotTest`]. Do not convert rates again; the source notes that a double conversion corrupts every value [C, `docs/temp/review-2026-12-03.md`].

**[X]** Empty states show developer text: "No bad-matchup data available in heroes.json." and "No counter data available in heroes.json." The rewrite should use user-facing wording, for example "No matchup data yet."

## 5. Items and item detail

- **Items list:** "Item Explorer", subtitle "Patch X • N items", count "N of M items", search by name or category, filters and sort [C, `ItemsScreen.kt`].
- Only **active** items are listed. Removed items remain in the data but are excluded from the catalogue [C, `docs/main/overview.md` §11].
- **Item detail** [C, `ItemDetailScreen.kt`]: STATS, BUILD PATH (components), BUILDS INTO, RELATED ITEMS, HERO SYNERGIES, EFFECTIVE AGAINST, BAD AGAINST HEROES, GOOD AGAINST ITEMS, BAD AGAINST ITEMS. Base-tier items say "Base tier item — no component prerequisites."
- **[X]** "No hero synergy data for this item." and "No matchup data for this item." are acceptable empty states. Component names must be resolved by id, and a missing id must show the name, not a blank. Earlier review noted item ids 3004 and 4004 that did not resolve; the current data resolves all 28 hero build ids [C, `docs/temp/launch-crash-review-2026-12-04.md`; checked for this spec].

## 6. Patch notes

Sections in order [C, `PatchNotesScreen.kt`]: Highlights, Battlefield, Equipment Changes, Meta Notes, HERO CHANGES (n), ITEM CHANGES (n), Roam Guide coverage, "Meta heroes by lane (<patch>)".

- Patch numbers are compared and shown by the **patch number only** (`shortVersion`), never the self-declared `latest` flag [T, "versions compare on their patch number", "the status follows the patch and not the latest flag"].
- Hero and item changes link to the entity they change; a wrong id links to the wrong entity [C, `docs/main/structure.md` §12, validator].

**[X]** Developer or event text is visible: "Testing Only", "System", "Nov 01 — Original Server: Event ONLY (no balance patch)". Product wording should replace these, or they should be shown only in a clearly labelled section.

## 7. Settings

Header: "Settings", subtitle "Overlay permissions & data health" [C, `SettingsScreen.kt`]. Sections:

1. **Floating guide**
   - *Widget display mode* with three choices [C, `WidgetDisplayModeCard`, `strings.xml`]:
     - **Full**: guide row, clock corrections, spell tracker.
     - **Simplified**: header card only, no guide row.
     - **Mini**: five lane buttons, timer runs in the background.
   - The choice applies to a running overlay immediately [C, "guide_mode_applied"] [T, "a mode change reaches an overlay that is already open"].
   - **Default for an untouched install is Mini** [T, `untouchedInstallGetsMini`].
   - Every mode round-trips through preferences; an unknown stored value falls back to the default; unknown modes are never stored [T, `FloatingGuideSettingsTest`].
2. **Startup permissions**
   - "Permission is enabled" / "Permission is needed" for "Display over other apps", with "Manage Android permission" [C].
   - **Background autostart** and **Autostart / Auto launch**: deep links to OEM security and battery screens. The app tries the vendor screen, then the battery list, then app details. The first resolvable screen wins, and the probes are explicit components [T, `BackgroundStartSettingsTest`]. The `<queries>` block lists the vendor packages so `resolveActivity` can see them [C, manifest].
3. **Game data** (see §9).
4. **Data status & troubleshooting**: per-file rows with statuses **LATEST, OLDER, PARTIAL, MISSING, FAILED, UPDATE, UNKNOWN, CURRENT**. A missing or invalid downloaded file means "overlay runs without a guide" [C].
5. **Diagnostics**: "View and share this run's log" [C].
6. **Help & Knowledge Base** [C].
7. **Version line**: "MLBB Plus v<version>" [C].
8. **Data credits** section ("DATA CREDITS") [C].

**[X]** Developer text is visible on this screen: "Guide core items not in items.json: …" and "Guide picks not in heroes.json: …". Show these only in Diagnostics, not in the user's settings list.

## 8. Knowledge base

- **Eighteen topics** in five categories. Opens on "Quick Start: Set Up Your Floating Guide" [C, `KnowledgeBase.kt`].
- Topic IDs and titles: quick-start, meta, tiers, wr-pr-br, counters-synergy, patch-terms, rotation, roles-lanes, gank-zone-split, wave-control, vision-bushes, cc, resilience-purify, damage-profiles, damage-types-pen, cd-spells, turtle-lord, items-passive-active.
- Each topic has: How it works, Quick Reference, COMMON MISTAKES, Using this in MLBB Plus, Related topics, and an action that navigates to Heroes, Items or Patch [C, `KnowledgeBaseScreen.kt`, `KnowledgeActionTarget`].
- Navigation: Previous / Next, "Topic n of N" [C].

## 9. Game data updates

- The app ships a **bundled baseline**. A downloaded copy in app storage **wins over the bundled file**, and the bundled file is the fallback whenever the download is missing or unreadable [T, "a downloaded file wins over the bundled one and the bundle is the fallback"].
- A **catalogue that mixes patches is refused**. **One broken file keeps the whole set out.** A file that fails validation is never installed. Only changed files are downloaded [T, GameDataUpdateTest].
- An update installs the downloaded files and the app reads them without a restart [T, "an update installs the downloaded files and the app reads them"].
- A file the last check could not read is shown as FAILED [T].
- **Automatic updates** switch: "Check every few hours and install new catalogue data in the background" [C, `GameDataUpdateSettings`, `GameDataUpdateWorker`]. "Check for updates" is a manual action; the card shows "Checking for updates…" while it runs [C].
- Credits and the non-affiliation line are required wording [T, "the credit and the non affiliation line are the required wording"].
- Refresh of rates and tiers is a separate, repository-side pipeline, not an in-app action [C, `docs/temp/canvas-12022026.md`].

## 10. The floating guide (overlay)

### 10.1 Window and lifecycle

- A **foreground service** (`WidgetOverlayService`) owns the overlay. The notification reads "<role> <playstyle> • Tap to open app, or Stop to hide it" with a **Stop** action [C, `strings.xml`].
- It calls `startForeground` **before** any slow work, because a background-started service has about five seconds to do so [C, `WidgetOverlayService.onCreate`].
- The overlay can be started from the app (Launch Widget), on boot if enabled, or by auto-start [C].
- **Boot start** runs only if "Auto start from background" is on **and** the overlay permission is granted. A refused background start is logged and not thrown [C, `WidgetBootReceiver`].
- Without the overlay permission the app shows "Allow 'Display over other apps' for MLBB Plus, then return here", and the overlay is not shown [C, `JetOverlay`].
- The overlay is **draggable**, **dismissible**, and **touch-pass-through** outside its window [C, `docs/main/overview.md`].
- Window size and position are remembered **per orientation** [T, "bubble is remembered per orientation", "launch records the size of its orientation"]. The position is kept when the screen size changes, clamped to the screen, and never off-screen [T].

### 10.2 Bubble (both orientations)

- A small round button. Tapping it opens the guide card in landscape. In mini it also carries the five lane cooldowns as sectors [C, `FloatingGuide.kt` KDoc].
- Dragging moves it. Dragging it onto the **trash target** at the bottom of the screen dismisses the overlay. The bubble shrinks while armed. Only an intentional drop dismisses; a cancelled gesture never does [T, "dismissArmsOnlyNearTheTrashTarget", "dismissArmRadiusIsGenerousAroundTheTarget"]. Trash label: "Close the floating guide. Release the bubble here to dismiss it." [C].

### 10.3 Orientation

- **The guide card is shown in landscape only.** Portrait never shows it, even when expanded [T, "portraitNeverShowsTheGuide_evenWhenExpanded", "guideOpensOnlyInLandscape"].
- Rotating to portrait closes the card; the bubble remains [C].
- Landscape width is **70% of the screen width**, with a minimum and never filling the screen [T, "landscapeWidgetIsSeventyPercentOfWidth", "landscapeWidgetHasMinimumAndNeverFillsTheScreen"].

### 10.4 Idle behaviour

- After **4 s** without touch, the card chrome, controls and guide text fade to **alpha 0.35**. After **10 s** when the player expanded it to read, the grace period is longer [C, `GuideModel.kt` constants].
- The **two timers and the spell cells never dim** [C, `GuideModel.kt`].

### 10.5 Full mode (landscape card)

- **Header:** role selector ("Roam ▾" with plan number), game clock, collapse control ("Collapse the guide"), and the spell-tracker toggle ("Show spell tracker" / "Hide spell tracker") [C, `OverlayWidgets.kt`].
- **Guide row:** the current step: step time label, description, and **callout**. A fold control shortens the card [T, "guideFoldShortensTheCard"].
- **Clock:** the match timer starts or pauses on tap ("Start or pause timer"). It **stops at 18:00** [C, `GAME_CLOCK_MAX_SECONDS`]. "Reset" resets it. The `+10s` correction adjusts it [C].
- **Objective:** Turtle and Lord timers, with "Mark … as slain" and "Undo slain" [C]. Objective labels: Turtle, Second Turtle, Lord, "Lord slain". The objective button turns gold, then red, inside the urgent window of **10 s** [C, `URGENT_SECONDS`] [T, "urgentWindowIsTheCardsOwnTenSeconds"].
- **Spell tracker** (shown with the toggle): five lane cells, each showing the enemy battle spell and its cooldown [§10.6].

**Objective timing rules** [C, `ObjectiveTimers`, defaults for patch 2.2.23; each guide's `meta.objective_timers` overrides them]:

- First Turtle at 120 s, Turtle respawn 120 s, max 3 Turtles, no new Turtle after 360 s.
- Turtle converts to Lord at 480 s after a 5 s delay if no damage. Lord first at 120 s after the last Turtle. Lord respawn 180 s early or 120 s late. Lord evolves at 1080 s.
- Turtle/Lord timers use **game time** [T, "cooldownIsPureGameTimeSoAPausedClockFreezesIt"], so a paused clock freezes them.

### 10.6 Enemy battle-spell tracker

- **Five lanes:** ROAM, JGL, EXP, GOLD, MID. The labels are spelled the way the HUD spells them. Every spelling of the jungle key becomes "JGL" [T, "theFiveLabelsSpellTheLanesTheWayTheHudDoes", "everySpellingOfTheJungleKeyBecomesJgl"].
- Each lane has one battle spell (for example Flicker, Sprint, Retribution, Purify, Arrival, Execute, Inspire, Revitalize, Aegis, Vengeance, Petrify, Flameshot, Arrow). The spell picker sorts by name, ignores case, and keeps ties in arrival order [T, "pickerSortsSpellsByNameNotByRosterOrder", "pickerIgnoresCaseWhenSorting", "pickerKeepsTiesInTheOrderTheyArrived"].
- **Tap = used.** The cooldown starts at the moment of the tap and counts down in **game time** [T, "cooldownCountsDownFromTheMomentOfTheTap"]. **Hold = change spell** ("Change ROAM battle spell") [C].
- A **ready** lane has no cooldown and no progress [T, "readyLaneHasNoCooldownAndNoProgress"]. Tapping a cooling lane empties it and the cooldown fills back up [T, "theTapEmptiesItAndTheCooldownFillsItBackUp"].
- Rewinding the clock **lengthens** a running cooldown, but never past its cap [T, "rewindingTheClockLengthensTheCooldownButNeverPastTheCap"].
- A cooldown survives switching between the card and mini [T, "aRunningCooldownSurvivesTheSwitchToTheCard"].
- Accessibility: "<lane>, <spell> ready. Tap when used; long-press to change spell." [C, `EnemySpellTracker.kt`].

### 10.7 Lane ring and charge rule (mini)

- Five sectors in a ring around the bubble, one per lane. Each sector charges as its cooldown runs down. Sectors leave gaps so the ring reads as five lanes, not a progress bar [T, "sectorsLeaveAGapSoItReadsAsFiveLanesNotAProgressBar"].
- Lane labels sit on the band, read clockwise for upright names, counter-clockwise for flipped ones, and are centred on their sector [T, "upright_names_run_clockwise_and_flipped_names_run_counterclockwise", "aNameIsCentredOnItsSectorWhicheverWayItReads"].
- A lane that was never used is **already full** (ready) [T, "aLaneThatWasNeverUsedIsAlreadyFull"].
- The ring is shown in **landscape mini only** [T, "theRingBelongsToMiniInLandscapeOnly"].
- The emblem for each lane comes from the bundled lane webp files. If an emblem fails to decode, the one-letter label is used [C, `docs/main/icons.md`] [T, "anUnlistedLaneStillYieldsItsOwnLetter"].

### 10.8 Mini mode

- The bubble, a five-lane cluster, and a **return** control ("Return to the floating bubble") that folds back to the bubble [T, "miniIsFiveLaneButtonsAndAReturnControl", "miniReturnControlFoldsBackToTheBubble"].
- **The game clock runs by itself** in mini, without a timer tap [T, "miniRunsTheGameClockWithoutAnyoneTappingATimer"]. Other modes leave the clock to the timer tap [T, "otherModesLeaveTheClockToTheTimerTap"].
- Mini trades the card for the cluster. Only mini does this [T, "onlyMiniTradesTheCardForTheCluster", "miniTradesTheCardForTheClusterAndRunsTheClockItself"].
- An unknown mode renders as Full [T, "anUnknownModeRendersLikeFull"].

### 10.9 Simplified mode

- The header card alone, with no guide row to fold [T, "simplifiedIsTheHeaderCardAlone", "simplifiedKeepsTheCardButHasNoGuideRowToFold"].

### 10.10 Spell tracker window

- The tracker opens to **70% of the screen width** and stays hidden by default [T, "openingSpellTrackerWidensToSeventyPercent", "spellTrackerIsHiddenByDefault"].
- When the tracker is hidden the header is compact; the header fits inside the compact card. The collapse control sits beside the game timer [T, "headerIsCompactWhileSpellTrackerIsHidden", "allHeaderControlsFitInsideTheCompactCard", "collapseButtonSitsBesideTheGameTimer"].
- Cooldown survives closing the tracker [T, "trackerCellsAreVisibleAndCooldownSurvivesClosing"].
- Resizing keeps the left edge when there is room, and pulls the tracker on-screen near either edge [T, "resizingKeepsLeftEdgeWhenThereIsRoom", "resizingPullsTrackerOnScreenNearEitherEdge"].

### 10.11 Roles and playstyles

- Roles: **Roam, Jungle, Mid, Gold, EXP** [C, `RoleTypes`]. Each role has its own guide file (`<role>_guide.json`).
- Each role has one or more **types** (playstyles / positions). The first type in guide order is the default [C, `RoleTypes.defaultTypeFor`].
- An unknown persisted role or type falls back to a safe default [T, "viewModel falls back safely for unknown persisted role or type"]. The boot receiver defaults to Roam [C].
- Role and playstyle persist across launches [T, "viewModel persists role playstyle and auto start preference"].

## 11. Diagnostics

- Two views, **This run** and **Previous run**, with **Refresh** and **Share full log** [C, `DiagnosticsScreen.kt`].
- Every run is saved to Downloads/MLBB Plus, and the shareable copy is in cache behind a FileProvider [C, `AppLogger.kt`, "Every run is also saved to Downloads/MLBB Plus."].
- The app installs an **uncaught-exception handler** that writes a crash record before the process ends [C, `MLBBPlusApplication`, `AppLogger.initialize`].

## 12. Visual and interaction rules

- **Theme:** Material 3, dark by default. Screens read `AppUiColors.*` directly. Dynamic colour is available but off [C, `docs/main/overview.md` §11].
- **Icons:** all icons are Tabler Outlined icons, 24 dp, 2 dp stroke, through one `AppIcon` renderer and one `AppIcons` registry. Decorative icons have no content description [C, `docs/main/icons.md`].
- **Touch targets** and **semantics:** interactive controls carry roles and state, and expanded/collapsed sections use `stateDescription` [C, `docs/main/links.md` §2, `docs/main/structure.md` §11].
- **Sizes:** the overlay uses fixed sizes; the bubble is `BUBBLE_SIZE` and the mini ring is `LANE_RING_SIZE = 56 dp` [C, `LaneRing.kt`, `FloatingGuide.kt`].
- **Predictive back** and edge-to-edge are enabled [C, `MainActivity`, manifest].

## 13. Anomalies not to copy

| # | Where | Issue | Suggested rewrite |
|---|---|---|---|
| 1 | Hero detail, empty states | Mentions `heroes.json` to the user | User-facing wording |
| 2 | Settings | Lists `items.json` and `heroes.json` gaps to the user | Move to Diagnostics |
| 3 | Patch notes | "Testing Only", "System" headings, event-only note | Product wording, or a labelled section |
| 4 | Docs | Four docs link to `ux-redesign.md`, which is missing. The adaptive-grid proposal and the Material 3 audit cannot be checked | Restore the file, or remove the links |
| 5 | Docs | `structure.md` §9 says there are no tests; there are 12 test files and 116 `@Test` annotations | Correct the docs |
| 6 | Docs | 11 relative links in `docs/main` point to missing files | Remove or restore the links |
| 7 | Overlay | `overlay_*` strings are test tags, not user text | Keep as test tags only |
| 8 | Launch | `GameData.load` runs synchronously in the service after `startForeground` | Keep the order; move parsing off the main thread where the service allows |

## 14. Acceptance criteria for the rewrite

The rewrite is accepted for a behaviour when:

1. Every **[T]** item above has an equivalent test in the rewrite that passes in CI.
2. Every **[C]** item is either reproduced or listed as a deliberate change in the pull request.
3. Every **[X]** item has a recorded decision: keep, fix, or remove.
4. The launch path has tests for: first launch with no overlay permission, first launch with permission and auto-start on, boot start refused, and a corrupt downloaded data file.
5. The release APK is signed with the existing test key, keeps `applicationId` `com.mlbb.plus` and does not reduce `versionCode`.
6. The credit line and non-affiliation line are present on the hero detail and data screens.
