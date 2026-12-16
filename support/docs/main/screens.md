# Screens and widgets

Every surface the user can reach, what it is made of, and the test tags that instrumentation and Compose UI tests can rely on. Sizes are design tokens from `ui/theme/Dimens.kt`; spacing uses `Space2…Space32`, touch targets are at least `TouchTargetMin` (48 dp), content is capped at `MaxContentWidth` (960 dp) on wide screens.

## 1. Navigation graph

`ui/navigation/AppRoute.kt` defines a `sealed interface` of routes; `ui/AppRoot.kt` (`MLBBPlusApp`) composes the shell and the graph around them. `navigation/AppShell.kt` draws a Material 3 bottom `NavigationBar` on phones and a `NavigationRail` on the start edge once the window is ≥ `NavigationRailBreakpoint` (600 dp); the bar is shown only on the five top-level routes and detail routes keep the parent tab selected — both answered by the pure route functions in `navigation/AppNavigationState.kt` (`activeRoutes()` for the bar, `hierarchyRoutes()` for the selected tab). `navigation/AppNavHost.kt` maps each route to its screen, and `navigation/AppNavigator.kt` is the only holder of the `NavController`: it resolves a hero/item id against the loaded snapshot (`DetailRouteResolver`) before pushing a detail route, so a stale id cannot open an empty destination. Content is centred and capped at `MaxContentWidth` (960 dp) on wide screens. The auth flow is closed: `MLBBPlusApp` composes the shell and the graph only while the access state permits protected content, so a locked app has no tabs, rail, snackbar host or destination graph — the access gate below is the whole screen — and locking discards the back stack above Home (`AppNavigator.resetToHome()`), so a later re-approval lands on Home rather than the screen that was open.

| Route | Tab | Tag | Opens |
|---|---|---|---|
| `HomeRoute` | Home (`nav_tab_home`) | — | — |
| `HeroesRoute` | Heroes (`nav_tab_heroes`) | — | `HeroDetailRoute(heroId)` from a card |
| `HeroDetailRoute(heroId)` | Heroes | — | another hero (counters, synergies, picks) or `ItemDetailRoute` (core items, build items) |
| `ItemsRoute` | Items (`nav_tab_items`) | — | `ItemDetailRoute(itemId)` from a card |
| `ItemDetailRoute(itemId)` | Items | — | `HeroDetailRoute` (who builds it), `ItemDetailRoute` (build path) |
| `PatchRoute` | Patch (`nav_tab_patch`) | — | — |
| `SettingsRoute` | Settings (`nav_tab_settings`) | — | `KnowledgeBaseRoute` |
| `KnowledgeBaseRoute` | Settings (selected) | — | — |

State: `AppViewModel` exposes `AppUiState` (data readiness, hero/item counts, patch version, selected role and type, overlay permission/running flags, integrity state). Screen-local state (query, filters, sort, layout, selected tab) is `rememberSaveable` inside the screen.

**The locked screen** (`ui/screens/AccessGateScreen.kt`, tag `access_gate`) is what a device without an approved session renders. It is laid out as a lock screen, not a settings page: the brand mark in a gold ring (the launcher foreground vector inside a circle) replaces the top bar, then one bordered card — **Welcome back!**, the address and password fields with their own leading icons (`access_email`, `access_password`), an eye that swaps the password's visual transformation (`access_reveal`, described as *Show*/*Hide password*, never copying the text anywhere), one row holding **Remember me** (`access_remember`) and **Forgot password?** (`access_forgot`), the gold primary action (`access_submit`) and an outlined **Create account** (`access_sign_up`), and the test-phase notice — set at body size with a warning icon, because it is the disclosure that signup proves nothing about identity. Below the card, a hairline row says *powered by Supabase*. Because Settings is unreachable while locked, the gate also carries the two Settings surfaces a locked-out user still needs: a signed-in device (approved or not) gets the same two-step **Delete account** card Settings shows (`settings_delete_account*`, shared as `DeleteAccountCard` in `SettingsSections.kt`; its buttons use the destructive red-outline variant — deletion never wears the gold primary), and every locked device gets a single **Need help?** line (`access_help`) that opens the same support share as Settings → Help & support (the `settings_support_*` strings and intent). Sign-out was already on the gate (`access_sign_out`).

Two behaviours behind that layout: **Remember me** is real — it travels with the sign-in call and decides whether `DatasetSessionManager.adopt` writes the session to the encrypted store, so unticking it clears the store and the next cold start asks for the password again (`SessionPersistenceTest`); a token refresh goes through the same function, so it cannot undo the choice. The **status card** (`access_status`, or `access_checking`/`access_denied`/`access_unavailable`) is only drawn for a signed-in device — the phase is about *that account*, and a signed-out device has the card's own subtitle instead. There is no offline mode behind this screen: `access_unavailable` (no network, a timeout, a `503`) is a lock with a retry, not a fallback to the bundled dataset, and an approval that stops being re-confirmed within a minute returns the app here. **Retry** (`access_retry`) is offered only when a check finished badly (`DENIED`/`UNAVAILABLE`); while `CHECKING` the status card is the only signal — there is no separate working card, because the submit button carries its own spinner while a request runs. The form scrolls with the keyboard (`imePadding()` plus bring-into-view on focus), so a focused field is never hidden behind it.

## 2. Shared building blocks

`ui/components/AppComponents.kt` and `UiKit.kt`: `AppTopBar`, `AppSearchBar`, `AppCard` (16 dp `CardLarge` shape, optional click), `ExplorerToolbar` (result count + the sort/layout/clear actions), `SectionHeader` (title + optional subtitle), `SectionLabel`, `AppStatusBadge`, `roleColor`, `AppButton` / `AppOutlinedButton` / `AppTextButton`, `AppExposedDropdown`, `EmptyState` / `LoadingState`, `IconTile`, `GradientHairline`, `Modifier.screenBackground`. Every empty and error surface uses `EmptyState` (icon + title + message + optional action); there is no separate error composable, and each detail screen draws its own back affordance from its `onBack` parameter. These stay domain-neutral: the hero tier chip is not one of them — `ui/screens/HeroTierBadge.kt` owns `HeroTierBadge` + `heroTierColor`, and its vocabulary is the typed `HeroTier` band rather than a caller-formatted string. Icons come from the registry in `ui/icons/AppIcons.kt` ([`icons.md`](icons.md)). Images load through `AssetImage` (Coil 3, `file:///android_asset/…` models, letter `FallbackPortrait` when an asset is missing).

Each large screen keeps its feature-private sections in a sibling file — `HomeSections.kt`, `HeroesListSections.kt`, `HeroDetailSections.kt`, `ItemsListSections.kt`, `ItemDetailSections.kt`, `SettingsSections.kt`. The screen file keeps the header, tab row, state and derived lookups; the sections file keeps the rows, tiles, cards and sheets, and its composables are `internal` so a test can render one of them against injected data.

`ui/screens/AcademyComponents.kt` adds the data cards shared by Hero Detail and Item Detail: `AcademyBuildCard`, `CompactBuildRow`, `ApiSourceLink`, `DurationWinRateChart`, `MeterRow`, `TrendChart`, `LabelValueRow`, `ProvenanceLine`, `percentText`. `ApiSourceLink` is the small **"API source"** text button that opens Settings → Data status & troubleshooting, where the app's one consolidated provider credit lives (§7); it replaced every inline credit and source line on Hero Detail, Item Detail, Heroes and Home. `ProvenanceLine` now renders only that credit block.

## 3. Home

`HomeScreen` — the role guide panel and the overlay launcher. Two exposed dropdowns — **Position** (the role: Roam, Jungle, Mid, Gold, EXP from `RoleTypes.roles`, `home_role_dropdown`) and **Playstyle** (the selected role's type, `home_playstyle_dropdown`) — drive everything below. They sit side by side when the card has room and stack below 340 dp of available card width so longer playstyle labels stay readable.

- `AppTopBar` ("$role guide • Patch …") and a **launch card**: `AppButton` **Launch Widget** (`home_launch_button`; **Enable Widget** while the overlay permission is missing — it then opens the Android permission screen and explains "Display over other apps"), a status line "Overlay is currently running" / "Overlay is idle — ready to launch", the permission state, and — when the OEM has a separate autostart/battery switch — a battery/autostart line with "Open autostart / battery settings" (`BackgroundStartSettings.resolveBackgroundStart`). Launching runs the launch gate, checks `Settings.canDrawOverlays` and starts `WidgetOverlayService` with the selected role and type (`MainActivity.launchWidget`).
- The **guide card** ("{Role} Guide", badge **PERMISSION ON** / **SETUP NEEDED**): when the role's guide file is missing, a notice that the overlay still gives the timer, Turtle / Lord tracker and spell cooldowns; otherwise badges "PATCH …" or "GUIDE <patch> • OLDER THAN <live patch>", "{n} TYPES", "{m} STEPS", "UPDATED <date>", then the two `AppExposedDropdown`s — **Position** (the role: Roam, Jungle, Mid, Gold, EXP from `RoleTypes.roles`, `home_role_dropdown`) and **Playstyle** (the selected role's type, `home_playstyle_dropdown`) — and the selected type's blurb and playstyle line.
- `GuideTypeBriefing` for the selected type: **WIN** / **AVOID** lines (`winCondition`, `loseCondition`), **RECOMMENDED PICKS** (`PickChip` `home_pick_<id>`: portrait, name, note, "Tier X" when the hero resolves to a catalogue id, with the `home_tier_api_source` link shown only when at least one chip took that tier fallback; tap opens Hero Detail), and a loadout grid (Blessing, Emblem, Spells, Core items — only the entries the profile has).
- `MechanicsCard` "{ROLE} MECHANICS • PATCH …" (`home_mechanics_toggle`): a 56 dp header row that expands the lane notes and **RULES OF THUMB**; it **starts collapsed** (state saved per role, `rememberSaveable(guide.role)`), with a subtitle counting notes and rules.

Data: `navigation/AppNavHost.kt` passes the selected guide, hero index, and patch version from the one `GameDataSnapshot` the Activity loaded; `AppViewModel` owns the selected role/type and persists it in `SharedPreferences` (also what `WidgetBootReceiver` restores after a reboot). The timed guide steps themselves are shown in the overlay, not on Home.

## 4. Heroes

### 4.1 Heroes list (`HeroesScreen`)

Top to bottom: `AppTopBar` ("Hero Explorer", "Patch … • N heroes") → search (`heroes_search_input`, matches hero name, title, primary role, or secondary role; the keyboard Search action dismisses the IME) → **one chip row**: a leading **Filters** `AssistChip` (`heroes_filters_chip`, "Filters • n" when tier or lane is active) followed by role chips (`hero_role_chip_<role>`) → count / Clear (`heroes_clear_filters`) / layout toggle (`heroes_layout_toggle`) / sort (`heroes_sort_button`) → the `heroes_api_source` link (both layouts are built from provider data — the tier list, plus the measured rates in List — so the pointer to the credit sits above the results rather than at the end of a scroll nobody may reach) → content.

- **Filters sheet** (`ModalBottomSheet`): TIER chips with band sizes ("S+ • 18", `hero_tier_chip_<tier>`), LANE chips (`hero_lane_chip_<lane>`), Clear (`heroes_filters_clear`), "Show N heroes" (`heroes_filters_show`).
- **Sorts:** Recommended (tier, then win rate), Meta rank (`compositeRank`, untracked last), Win rate, Pick rate, Ban rate (live stats first), Name.
- **Grid:** `LazyVerticalGrid` adaptive cells (104 dp — three columns at phone width, so names wrap to two lines instead of truncating); tile = portrait, name, role, tier badge, win rate + trend arrow, lanes (`hero_card_<id>`).
- **List:** rows with the same facts plus `META #n` and `LOW SAMPLE`; when sorted by Recommended or Meta rank the list is grouped into tier sections (`heroes_section_<tier>`).
- Empty: `EmptyState` with "Clear filters" when any filter is active.

### 4.2 Hero Detail

Header: portrait, name, title, role / lane, `META #n` and `LOW SAMPLE` badges when tracked. The body is a `LazyColumn` whose `PrimaryTabRow` (four tabs, `hero_tab_<name>`) is a `stickyHeader`: the header card scrolls away but the tabs stay pinned while the tab content scrolls beneath them:

| Tab | Cards (each renders only when its data exists) |
|---|---|
| **Overview** | `SkillsCard` (`hero_skills_card`), **collapsed by default**: header shows "Priority Ultimate › Skill 1 › Skill 2" from `skillOrder`, tap (`hero_skills_toggle`, chevron announces Expand/Collapse skills) opens `hero_skills_body` — per skill: type badge, cooldown/cost chip, tag chips, description, then `hero_skills_api_source` when the record is enriched; Hero Lore card (`hero_lore_card`) likewise collapsed by default, `hero_lore_toggle` opens `hero_lore_body` (`loreFirstParagraph` + full lore) with the wiki attribution (`source_fandom` — the one inline credit that stays, because CC BY-SA wants it next to the reused text); then specialty, `COMBOS` list with `hero_combos_api_source` at the foot of the card |
| **Stats** | `hero_meta_standing`: WIN / PICK / BAN meters, composite rank "#n of 133", win-rate rank, meta score, pick-adjusted score, `LOW SAMPLE`, and `hero_meta_api_source` (the card's subtitle used to print provider, rank scope, trailing window and snapshot date); `hero_rates_api_source` under the measured rates; `hero_trend_chart`: 7-day win-rate line with per-day rows, first→last delta and `hero_trend_api_source` |
| **Builds** | "POPULAR BUILDS • <LANE>" — the most-picked build as a full `AcademyBuildCard` (`academy_build_<n>`), the rest as `CompactBuildRow` (`academy_build_<n>_collapsed`) expanding on tap; `WIN RATE BY MATCH LENGTH` (`academy_duration_chart`); `RECOMMENDED SPELLS` with Academy descriptions; emblem and talents with "TIER n" labels; `CORE BUILD` (`hero_core_item_<id>`); `hero_builds_api_source`, `hero_emblem_api_source` and `hero_academy_api_source` (they replaced the Academy `attribution` lines and the Academy version/date footer) |
| **Matchups** | One tab for the official hero API's three relation groups, in API order: **GOOD WITH** (assist), **COUNTERS** (strong — carries the published `countersReason` when the dataset has one) and **COUNTERED BY** (weak), each as `LinkedHeroTile`s — portrait, name, measured win-rate delta when the Rone matchup data is present — with one `hero_matchups_api_source` link covering the whole tab (it replaced the joined source / rank scope / window / updated-date line; `matchupDataSource` still gates the groups); a group without data is hidden, a hero with nothing measured gets the shared empty state (`hero_matchups_good_with`, `hero_matchups_counters`, `hero_matchups_countered_by`) |

## 5. Items

### 5.1 Items list (`ItemsScreen`)

Search (`items_search_input`) → one chip row: **In builds • n** toggle (`items_in_builds_chip`, items at least one measured build contains) then category chips with sizes (`item_category_chip_<category>`) → count / Clear (`items_clear_filters`) / layout (`items_layout_toggle`) / sort (`items_sort_button`; the button shows short labels "Price ↑", "Price ↓", "Build WR", the menu the full ones) → grid (`LazyVerticalGrid` with 104 dp adaptive cells — three columns at phone width, names wrap to two lines instead of truncating — `item_card_<id>`) or category-grouped list (`items_section_<category>`) showing price and category, plus "Built in n builds • 52.1% WR" for items that measured hero builds contain.

Sorts (`ItemSort`): Recommended, Price: low to high (button shows "Price ↑"), Price: high to low ("Price ↓"), Most built, Build win rate ("Build WR").

### 5.2 Item Detail

Header: icon, name, price, category, tier. Four localized tabs (`item_tab_overview`, `item_tab_build_path` = "Build", `item_tab_usage`, `item_tab_hero_links` = "Synergy" — short forms that fit the fixed row), pinned by `stickyHeader` exactly like Hero Detail:

| Tab | Content |
|---|---|
| **Overview** | **STATS** (`statsDetailed`), passive and active blocks, **EQUIPMENT DATA** card from the Academy table when the catalogue has gaps (type, "Upgrade of …" — every component name from `buildsFromIds`, falling back to `buildsFromId`; stat and passive tips) with `item_equipment_api_source` under its header, **RELATED ITEMS** |
| **Build Path** | `item_build_path_card`: component **tree** from `items/buildpath.json` — indented rows (`BuildTreeRows`) with the bundled icon, `×N` badges **only for verified counts** (`showQuantityBadge`), and nested prerequisites. Live-graph rows expand by catalogue id (`buildComponents`); a component id the generation no longer carries reads "Unknown item (#id)" with no link, a base item reads "Base tier item — no component prerequisites.", and a malformed self-reference stops as a leaf; a resolved row opens that item. **BUILDS INTO** stays a separate `LinkedItemTile` row. Legacy name-based rows still render (older generations, fixtures) |
| **Usage** | `item_usage_summary` under **MEASURED USAGE**: **Builds** and **Heroes** counts (they differ — one hero can run several builds), average build win rate, lanes; **BUILT BY • <LANE>** per lane with hero/build counts and per-lane averages, then one `HeroBuildTile` **per hero per lane** (`item_usage_hero_<id>`: portrait, name, `×N builds` badge, pick-weighted win rate). `item_usage_api_source` where the tab used to print the Academy attribution. Grouping by `(lane, hero.id)` is what keeps the `LazyRow` key unique — the pre-fix screen keyed per build and crashed with `IllegalArgumentException: Key … was already used` on 119 item/lane bands |
| **Hero Links** | **HERO SYNERGIES**, **EFFECTIVE AGAINST**, **BAD AGAINST HEROES**, **GOOD AGAINST ITEMS**, **BAD AGAINST ITEMS** (catalogue `matchup.json` lists) |

## 6. Patch Notes

Header "Patch Notes" with the version and server summary; badges for Original / Advanced server and "Testing Only". Tabs `CURRENT` (Original Server) and `ADVANCED`. Sections: Highlights, `HERO CHANGES (n)` and `ITEM CHANGES (n)` (rows link to the hero/item; "• META" when `isMeta`), Battlefield, System, Equipment Changes, Meta Notes, **Meta heroes by lane** (live heroes with `isMeta`), Overlay guide coverage, Roam Guide. Data: `patches/latest.json`.

## 7. Settings

| Card | What it does | Tag |
|---|---|---|
| Floating Guide | **one card, collapsed by default** (header: title + permission status line + chevron, `settings_floating_guide_toggle`): inside — the "Display over other apps" permission action (`settings_overlay_permission_button`) and the guide display mode card (`settings_widget_display_mode_card`, full / simplified / mini via `FloatingGuideSettings`) | `settings_floating_guide_card` |
| Startup Permissions | **one card, collapsed by default** (`settings_startup_permissions_toggle`): inside — Autostart (deep link to the OEM autostart screen, `BackgroundStartSettings.resolveAutostart`) and Background start ("Auto start from background" toggle used by `WidgetBootReceiver` + deep link to background/battery settings) | `settings_startup_permissions_card`, inner cards keep `settings_autostart_card` / `settings_background_start_card` |
| Security (`SecuritySection`) | **HARDENING LANES**: signer verdict, root indicators, RASP signals, Play Integrity (deferred), native `.so`, resources — see [`hardening.md`](hardening.md) | — |
| Game datasets (`DatasetUpdateCard`) | installed dataset versions, "update all", plain-text download log with one line per file and a **Copy log** button; the log is also kept in a bounded ring file, so the last run is still there when the card is reopened. The run itself belongs to `DatasetUpdateRunner`, not to this card: its scope outlives the screen, so leaving Settings for Home or Heroes no longer cancels the transfer, and coming back shows the same progress, log and result (`DatasetUpdateController` holds one run at a time). The provider credit it used to carry moved to the Data status block below (2026-12-11) | `settings_dataset_update_toggle`, `settings_update_all_datasets_button`, `settings_dataset_update_log`, `settings_apply_datasets_button` |
| Data status & troubleshooting (`DataFilesSection`) | per-file versions and validity, loader diagnostics, guide picks missing from the catalogue, and the **DATA SOURCES & CREDIT** block — the prescribed provider sentence plus what Rone, MLBBDex, the wiki (CC BY-SA) and this repository's guides each supply. It is the only provider credit the app renders; every "API source" link opens it, and arriving that way expands the section and scrolls to it (`openDataStatusRequest` tick from `AppRoot`, consumed by `SettingsContent`) | `settings_data_sources_credit` |
| Help & Knowledge Base | opens `KnowledgeBaseRoute` | — |
| Copy diagnostics | puts one block of text on the clipboard: app version and build type, device and Android version, integrity verdict, the download log and the last crash. Clipboard only — no share sheet, no file, no upload ([`hardening.md`](hardening.md) §1) | `settings_diagnostics_card`, `settings_copy_diagnostics_button` |
| Version | "MLBB Plus v1.0.0" | — |

## 8. Knowledge Base

19 explanatory entries from `ui/model/KnowledgeBase.kt` (quick start, hero tiers, rates, counters and synergies, patch tags and servers, rotation, the five roles, macro terms, wave states, vision, CC types…). Each entry shows *How it works*, *Quick Reference*, *Common mistakes*, *Using this in MLBB Plus*, *Related topics*, with Previous / Next navigation.

## 9. Floating guide overlay

| Piece | File | Role |
|---|---|---|
| `WidgetOverlayService` | `ui/WidgetOverlayService.kt` | Foreground service hosting the overlay (`specialUse`); started from **Home ▸ Launch Widget** (`MainActivity.launchWidget`) or by `WidgetBootReceiver` after a reboot when *Auto start from background* is on and the permission is granted; starts foreground immediately, (re)targets the role on `onStartCommand`, tears down on destroy |
| `JetOverlay` | `ui/widgets/JetOverlay.kt` | Generic `WindowManager` + `ComposeView` host: `WRAP_CONTENT` window anchored top-centre, `NOT_TOUCH_MODAL`, drag handling, per-orientation clamping |
| `FloatingGuide` | `ui/widgets/FloatingGuide.kt` | The two shapes — **bubble** (drag to move, drop on the trash target to dismiss; in mini it carries the five lane cooldowns as charging sectors) and the opened **card** / **cluster** |
| `FloatingGuideSettings` | `ui/FloatingGuideSettings.kt` | The display mode preference (`full` / `simplified` / `mini`, default mini) in `SharedPreferences`, with a `revision` counter so the overlay recomposes live |
| `RoamGuideWidget` | `ui/widgets/OverlayWidgets.kt` | The guide card in two rows: header (role → type selector, objective status), body (timer, step plan with −/+, blessings). `simplified` shows the header row only |
| `EnemySpellTrackerWidget` | `ui/widgets/EnemySpellTracker.kt` | Five enemy lanes, each with its battle-spell cooldown; `LaneSpellPickerMenu` assigns spells; lane cooldowns tick with `laneCooldownRemaining` |
| `MiniSpellCluster` | `ui/widgets/MiniSpellCluster.kt` | Mini mode opened: the five lanes as 44 dp circles on a 43 dp-circumradius pentagon with the bundled lane emblems; the centre control folds back to the bubble |
| `LaneRing` | `ui/widgets/LaneRing.kt` | The five lanes as clock-position sectors (EXP at 12, then clockwise), used by both the ring and the pentagon so they read the same |
| `GuideModel` | `ui/widgets/GuideModel.kt` | Overlay-specific objective calculation from the shared `GuideFile` snapshot (`guides/<lane>/meta.json` → `meta.objective_timers`) and step-progress/display helpers; guide parsing lives in `ui/model/Guides.kt` |
| `ScreenProfiles` | `ui/widgets/ScreenProfiles.kt` | Remembers the screen size and bubble position per orientation as fractions |
| `GuideControls` | `ui/widgets/GuideControls.kt` | Small controls shared by the widgets |
| `WidgetLayout` | `ui/widgets/WidgetLayout.kt` | Pure layout rules: the landscape width cap (`landscapeWidgetWidthDp`) and which rows a display mode shows (`widgetModeLayout`), unit-tested in `WidgetModeLayoutTest` |
| `BackgroundStartSettings` | `ui/BackgroundStartSettings.kt` | OEM-specific deep links for autostart / battery optimisation |

The overlay never loads anything from the network. `WidgetOverlayService` loads the shared repository snapshot for launch-time role/type validation; the visible guide is parsed from the active guide assets and uses bundled lane emblems.

## 10. Design tokens

| Token | Value | Use |
|---|---|---|
| `TouchTargetMin` | 48 dp | every chip, button, tab, tile |
| `IconSize` / `IconSizeSmall` | 24 / 18 dp | leading icons, inline icons |
| `CardLarge` / `Card` / `Chip` / `Input` | 16 / 12 / 8 / 12 dp radius | cards, dense cards, chips, text fields |
| `Sheet` / `Dialog` | 28 dp (sheet: top corners only) | bottom sheets, dialogs |
| `ScreenMargin` / `ScreenMarginWide` / `CardGap` / `SectionGap` | 16 / 24 / 12 / 24 dp | page padding, wide padding, card spacing, section spacing |
| `MaxContentWidth` | 960 dp | content cap on tablets |
| Typography | `bodySmall` (dense card text), `bodyMedium`, `labelLarge` (tabs, buttons), `labelMedium` / `labelSmall` (chips, badges, captions), `titleMedium` (names), `titleSmall` (card titles), `titleLarge` (screen headers) | Material 3 scale from `ui/theme/Type.kt` |
| Charts | 96 dp plot height (`TrendChart`, `DurationWinRateChart`), fixed 40–60 % window | see [`data.md` §9](data.md#9-known-limits) |

## 11. Test tag index

Every `testTag` in the screens (prefix tags are listed with their parameter):

| Screen | Tags |
|---|---|
| Navigation | `nav_tab_home`, `nav_tab_heroes`, `nav_tab_items`, `nav_tab_patch`, `nav_tab_settings` |
| Home | `home_role_dropdown`, `home_playstyle_dropdown`, `home_launch_button`, `home_mechanics_toggle`, `home_pick_<heroId>`, `home_tier_api_source` |
| Heroes | `heroes_search_input`, `hero_role_chip_<role>`, `heroes_filters_chip`, `hero_tier_chip_<tier>`, `hero_lane_chip_<lane>`, `heroes_filters_clear`, `heroes_filters_show`, `heroes_clear_filters`, `heroes_layout_toggle`, `heroes_sort_button`, `heroes_api_source`, `hero_card_<heroId>`, `heroes_section_<tier>` |
| Hero Detail | `hero_tab_<tab>`, `hero_matchups_good_with`, `hero_matchups_counters`, `hero_matchups_countered_by`, `hero_skills_card`, `hero_meta_standing`, `hero_trend_chart`, `hero_combos_api_source`, `hero_skills_api_source`, `hero_meta_api_source`, `hero_rates_api_source`, `hero_trend_api_source`, `hero_builds_api_source`, `hero_emblem_api_source`, `hero_academy_api_source`, `hero_matchups_api_source`, `academy_build_<rank>`, `academy_build_<rank>_collapsed`, `academy_build_item_<itemId>`, `academy_duration_chart`, `hero_core_item_<itemId>` |
| Items | `items_search_input`, `items_in_builds_chip`, `item_category_chip_<category>`, `items_clear_filters`, `items_layout_toggle`, `items_sort_button`, `item_card_<itemId>`, `items_section_<category>` |
| Item Detail | `item_tab_<tab>`, `item_usage_summary`, `item_equipment_api_source`, `item_usage_api_source` |
| Patch | `patch_tab_<tab>`, `patch_hero_<heroId>`, `patch_item_<itemId>` |
| Settings | `settings_autostart_card`, `settings_autostart_open_button`, `settings_background_start_card`, `settings_dataset_update_toggle`, `settings_dataset_update_content`, `settings_update_all_datasets_button`, `settings_dataset_update_log`, `dataset_version_<fileName>`, `settings_data_diagnostics_toggle`, `settings_data_issue_summary`, `settings_data_sources_credit` |
| Access gate (locked) | `access_gate`, `access_sign_in`, `access_email`, `access_password`, `access_reveal`, `access_remember`, `access_submit`, `access_sign_up`, `access_forgot`, `access_status`, `access_checking`, `access_denied`, `access_unavailable`, `access_retry`, `access_sign_out`, `access_help`, `settings_delete_account`, `settings_delete_account_confirm`, `settings_delete_account_cancel`, `access_recovery`, `access_recovery_email`, `access_recovery_send`, `access_recovery_back`, `access_reset`, `access_reset_password`, `access_reset_save`, `access_resend_confirmation`, `access_account_notice` |
| Knowledge Base | `kb_topic_<entryId>` |
| Overlay | `overlay_card`, `overlay_header`, `overlay_role_selector`, `overlay_guide_toggle`, `overlay_guide_text`, `overlay_clock_row`, `overlay_timer_button`, `overlay_objective_button`, `overlay_spell_toggle`, `overlay_spell_<lane>`, `overlay_collapse_button`, `overlay_mini_cluster`, `overlay_mini_lane_<lane>`, `overlay_mini_return` |

Tags are part of the contract: keep them stable when a layout changes. Overlay behaviour is additionally covered by JVM tests (see [`structure.md` §6](structure.md#6-tests)); there is no instrumentation suite yet.
