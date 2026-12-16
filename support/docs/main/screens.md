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
| `SettingsRoute` | Settings (`nav_tab_settings`) | — | the five subscreens below, `AccountRoute`, `KnowledgeBaseRoute` |
| `SettingsFloatingGuideRoute` | Settings | — | `FloatingGuideSetupRoute` |
| `SettingsDatasetsRoute` | Settings | — | — |
| `SettingsSecurityRoute` | Settings | — | — |
| `SettingsSetupRoute` | Settings | — | `FloatingGuideSetupRoute` |
| `FloatingGuideSetupRoute` | Settings (also pushed from Home) | — | — |
| `AccountRoute` | Settings | — | — |
| `KnowledgeBaseRoute` | Settings (selected) | — | — |

State: `AppViewModel` exposes `AppUiState` (data readiness, hero/item counts, patch version, selected role and type, overlay permission/running flags, integrity state). Screen-local state (query, filters, sort, layout, selected tab) is `rememberSaveable` inside the screen.

**The locked screen** (`ui/screens/AccessGateScreen.kt`, tag `access_gate`) is what a device without an approved session renders. It is laid out as a lock screen, not a settings page: the brand mark in a gold ring (the launcher foreground vector inside a circle) replaces the top bar, then one bordered card — **Welcome back!**, an outlined **Continue with Google** (`access_google_sign_in`, the monochrome Tabler Google mark) above a hairline **or** rule, the address and password fields with their own leading icons (`access_email`, `access_password`), an eye that swaps the password's visual transformation (`access_reveal`, described as *Show*/*Hide password*, never copying the text anywhere), one row holding **Remember me** (`access_remember`) and **Forgot password?** (`access_forgot`), the gold primary action (`access_submit`) and an outlined **Create account** (`access_sign_up`), and no test-phase notice: sign-up now requires the emailed confirmation link, so the card states no disclaimer. Below the card, a hairline row says *powered by Supabase*. Because Settings is unreachable while locked, the gate also carries the one Settings surface a locked-out user still needs: every locked device gets a single **Need help?** line (`access_help`) that opens a contact dialog (`access_help_dialog`) showing the app owner's contact address (`access_help_contact_email`, the `access_help_contact_*` strings) with an **Email** action (`access_help_email`), plus the same diagnostics share as Settings → Help & support one tap away inside it (`access_help_diagnostics`; the `settings_support_*` strings and intent). There is deliberately **no Delete account card on the gate in any phase** (owner decision): deletion lives only on the Account destination after a full sign-in (`DeleteAccountCard` in `SettingsSections.kt`; its buttons use the destructive red-outline variant — deletion never wears the gold primary). Someone not yet fully signed in — still being checked, denied, or offline — asks the owner to delete the account through this help dialog instead. Sign-out was already on the gate (`access_sign_out`).

**Google is a second way in, beside the form rather than instead of it** (owner decision, 2026-12-16). The button never replaces the password path: it sits above the fields, needs nothing typed, and is refused only while another request is running, exactly like **Sign in**. Tapping it hands off to Android's Credential Manager, which draws the device's own Google account chooser (`MainActivity.signInWithGoogle` — the only Activity-side auth code, because the chooser needs an Activity context): the app receives a Google ID token minted for the web OAuth client, and `DatasetRuntime.signInWithGoogle` exchanges it with Supabase (`grant_type=id_token`) for an ordinary session. Every step after the token is the password path — the same `adopt`, the same encrypted store, the same "Remember me" checkbox (it travels with the Google tap too), and the same rule that signing in is not approval: a Google account also starts locked until the coordinator's check approves it. A fresh nonce per attempt binds the token to this device (Google signs its SHA-256, the raw value goes to Supabase, which hashes and compares it), so a captured token cannot be replayed; nothing about the token, the Google account or the address is logged or stored. When the chooser cannot run at all — no Play Services, no account on the device, a provider that refused — the form reports `auth_error_google_sign_in_unavailable` and points at the password fields; dismissing the chooser deliberately says nothing. Signing out also clears the provider's own session (`clearCredentialState`), so the next attempt offers every account.

Two behaviours behind that layout: **Remember me** is real — it travels with the sign-in call and decides whether `DatasetSessionManager.adopt` writes the session to the encrypted store, so unticking it clears the store and the next cold start asks for the password again (`SessionPersistenceTest`); a token refresh goes through the same function, so it cannot undo the choice. The **status card** (`access_status`, or `access_checking`/`access_denied`/`access_unavailable`) is only drawn for a signed-in device — the phase is about *that account*, and a signed-out device has the card's own subtitle instead. There is no offline mode behind this screen: `access_unavailable` (no network, a timeout, a `503`) is a lock with a retry, not a fallback to the bundled dataset, and an approval that stops being re-confirmed within a minute returns the app here. **Retry** (`access_retry`) is offered only when a check finished badly (`DENIED`/`UNAVAILABLE`); while `CHECKING` the status card is the only signal — there is no separate working card, because the submit button carries its own spinner while a request runs. The form scrolls with the keyboard (`imePadding()` plus bring-into-view on focus), so a focused field is never hidden behind it.

## 2. Shared building blocks

`ui/components/AppComponents.kt` and `UiKit.kt`: `AppTopBar`, `AppSearchBar`, `AppCard` (16 dp `CardLarge` shape, optional click), `ExplorerToolbar` (result count + the sort/layout/clear actions), `SectionHeader` (title + optional subtitle), `SectionLabel`, `AppStatusBadge`, `roleColor`, `AppButton` / `AppOutlinedButton` / `AppTextButton`, `AppExposedDropdown`, `EmptyState` / `LoadingState`, `IconTile`, `GradientHairline`, `Modifier.screenBackground`. Every empty and error surface uses `EmptyState` (icon + title + message + optional action); there is no separate error composable, and each detail screen draws its own back affordance from its `onBack` parameter. These stay domain-neutral: the hero tier chip is not one of them — `ui/screens/HeroTierBadge.kt` owns `HeroTierBadge` + `heroTierColor`, and its vocabulary is the typed `HeroTier` band rather than a caller-formatted string. Icons come from the registry in `ui/icons/AppIcons.kt` ([`icons.md`](icons.md)). Images load through `AssetImage` (Coil 3, `file:///android_asset/…` models, letter `FallbackPortrait` when an asset is missing).

Each large screen keeps its feature-private sections in a sibling file — `HomeSections.kt` (plus `HomeTimelineSection.kt` for the in-match timeline, mechanics, and shared disclosure card), `HeroesListSections.kt`, `HeroDetailSections.kt`, `ItemsListSections.kt`, `ItemDetailSections.kt`, `SettingsSections.kt`. The screen file keeps the header, tab row, state and derived lookups; the sections file keeps the rows, tiles, cards and sheets, and its composables are `internal` so a test can render one of them against injected data.

`ui/screens/AcademyComponents.kt` adds the data cards shared by Hero Detail and Item Detail: `AcademyBuildCard`, `CompactBuildRow`, `ApiSourceLink`, `DurationWinRateChart`, `MeterRow`, `TrendChart`, `LabelValueRow`, `ProvenanceLine`, `percentText`. `ApiSourceLink` is the small **"API source"** text button that opens Settings → Data status & troubleshooting, where the app's one consolidated provider credit lives (§7); it replaced every inline credit and source line on Hero Detail, Item Detail, Heroes and Home. `ProvenanceLine` now renders only that credit block.

## 3. Home

`HomeScreen` — the role guide panel and the overlay launcher, read top to bottom as **am I set
up? → what is my plan? → launch it.** The top bar carries only "MLBB Plus"; the role and patch are
stated once, in the plan card. The open validation and refinement plan is recorded in
[`../temp/todo.md`](../temp/todo.md#1-p0--validate-and-refine-the-home-screen-ux).

- **Setup card** (`HomeSetupCard`, above the plan): heading semantics on **Finish setup**; one row
  per *unmet* install item — overlay permission (`home_setup_overlay`, "Allow guide over your game")
  and, when the OEM has a separate switch, background execution (`home_setup_battery`, "Allow
  running in background", via `BackgroundStartSettings.resolveBackgroundStart`) — each with a
  compact **Fix** button (`home_setup_fix`) whose `contentDescription` names the row
  (`home_setup_fix_named`) so TalkBack distinguishes the two actions out of context. The guided
  setup screen keeps the exact Android/OEM setting names. Once nothing is unmet, the card is
  omitted because the pinned launch bar already communicates readiness. The overlay row's Fix
  reuses the launch handler, which routes a missing permission to the guided setup screen.
- **Plan card** (`HomePlanCard`, the hero of the screen, one boundary level): heading semantics on
  `{Role} Guide` (`titleMedium`, `onSurface`, up to two lines), a single `bodySmall` meta line
  ("Patch … · Updated …"), then — when both `guide.patch` and `livePatch` are non-blank and the
  guide's patch is older than the live dataset — an inline `home_guide_stale_notice` row (warning
  icon, "Guide is for X, game data is Y") whose `home_stale_api_source` link opens Settings → Data
  status & troubleshooting (`links.md` §4).
- **Selectors** (`HomeRoleSelectors`, inside the plan card): **Position** (`label_position`) and
  **Playstyle** (`label_playstyle`) as single-tap single-select groups (`HomeChoiceGroup`). Each
  group is a `FlowRow` of segments — the selected one filled with `primaryContainer`, marked with a
  check, `selectableGroup` on the container and `Role.RadioButton` + `selectable` on every segment,
  so TalkBack announces "2 of 5, selected". Tags `home_role_group` / `home_role_<role>` and
  `home_playstyle_group` / `home_playstyle_<typeId>`. **Decision:** both selectors are the wrapping
  chip-style group rather than an M3 connected `ToggleButton` group — Roam ships six playstyles
  (connected groups carry five) and the expressive `ButtonGroup`/`ToggleButton` surface is still
  opt-in, so one wrapping control used twice beats two controls that change shape. There is no
  width breakpoint: groups wrap on their own, which is also what long localized labels and 200 %
  text scale need. The playstyle group carries the playstyle count (`home_playstyle_types`), and
  the group is omitted for a role whose guide file has no types.
- **Missing guide**: `home_empty_plan` — an empty-state block (icon, "No {role} guide yet", what the
  overlay still gives you as three bullets). The position group stays visible above it, so a role
  with a guide is still one tap away.
- **Quick summary & Full plan disclosure** (`HomePlanCard` → `home_plan_details*`): the plan card
  keeps one short summary visible (`guideType.blurb`, falling back to `guideType.playstyle`). Win /
  avoid conditions, recommended picks, and loadout sit behind the **Full plan** disclosure
  (`home_plan_details_toggle` → `home_plan_details_body`), collapsed by default and keyed by
  `details:<role>:<typeId>` so switching guides never leaks expanded state. Inside it,
  `GuideTypeBriefing` renders **WIN** / **AVOID** as icon + label + text (no tinted badge
  container), **RECOMMENDED PICKS** (`PickChip` `home_pick_<id>`: portrait, name, note, "Tier X"
  when the hero resolves to a catalogue id; tap opens Hero Detail) as a peeking `LazyRow` that
  becomes a wrapping grid through **See all (n)** (`home_picks_see_all`, state keyed by
  `<role>:<typeId>` because Mid and Roam share `control`) when the type has more than three picks,
  with the `home_tier_api_source` link shown only when at least one chip took the tier fallback;
  and a two-column loadout grid (Blessing, Emblem, Spells, Core items — only the entries the profile
  has, separated from the picks by an inset divider, no nested surface).
- **During the match** (`HomeStrategyDisclosure` → `home_strategy_details*`, omitted when
  `hasHomeStrategy` is false): groups the timeline and role mechanics behind one collapsed-by-default
  disclosure keyed by `strategy:<role>:<typeId>`. Inside it:
  - **GAME PLAN** (`GuideTimelineSection`, absent when the type has no steps): a heading with the
    step count, a **TLDR** on a filled `primaryContainer` surface (`home_guide_tldr` — the first
    step's decision, the first vision priority and the first rule of thumb; a selection over
    existing fields, never authored copy), then one accordion per published phase
    (`home_guide_phase_<slug>_toggle` opens `home_guide_phase_<slug>_body`: clock range,
    description, checklist, then **VISION** / **DECISION** / **AVOID** lines). The collapsed header
    is the mini-outline: a clock gutter (`guidePhaseMarker`), the phase title and a
    "3 steps • 0:00 – 1:20" subtitle, so the closed column still answers "what does my game look
    like". A final **Common mistakes** accordion (`home_guide_mistakes*`) gathers every step's
    `dont`. All phases start collapsed and the state is saved per role/type/phase. Bodies animate
    with `AnimatedVisibility` (expand + fade) while the chevron rotates over the same state; the row
    keeps `stateDescription` (Expanded/Collapsed) and the chevron is decorative, so the header is
    one announcement.
  - `MechanicsCard` (`home_mechanics_toggle` → `home_mechanics_body`, card tag `home_mechanics`):
    the same disclosure primitive — a 56 dp header with the patch line, expanding the lane notes and
    **RULES OF THUMB**; starts collapsed, state saved per role (`rememberSaveable(guide.role)`).
- **Explore MLBB Plus** (`HomeExploreSection` in `HomeSections.kt`, card tag
  `home_explore_section`): a quiet hybrid overview placed below **During the match** (or in the
  supporting pane on expanded layouts) so new and casual players see MLBB Plus's other core areas
  without duplicating a colorful shortcut grid or competing with **Launch Widget**. Heading
  semantics on **Explore MLBB Plus**; one bordered card with divider-separated `Role.Button` rows
  (`TouchTargetMin` height, outlined Tabler icons at 18 dp, no extra badges): **Heroes**
  (`home_explore_heroes`, live hero count plural or fallback), **Items** (`home_explore_items`,
  active item count plural or fallback), **Patch** (`home_explore_patch`, live patch version or
  fallback), and **Knowledge Base** (`home_explore_kb`, direct route that was previously only under
  Settings). Rows render only when their navigation callback is wired.
- **Pinned launch bar** (`HomeLaunchBar`): a context line naming what will launch —
  "Ready — Roam · Initiator", "Running — Roam · Initiator" once the overlay is up, "Ready — Roam"
  / "Running — Roam" when no playstyle label is present, or "Finish setup to launch" while the
  overlay permission is missing (`home_launch_context`) — above the one primary
  `AppButton` **Launch Widget** (`home_launch_button`; **Enable Widget** while the overlay
  permission is missing). The tap uses `HapticFeedbackType.Confirm`. The bar is a layout sibling of
  the scroll viewport, not an overlay, so it cannot obscure content at any scroll position or text
  scale (WCAG 2.4.11); the success/failure snackbar comes from the shell's `SnackbarHostState` in
  `AppRoot` (no action, auto-dismiss) and the bar's own state line keeps the result visible after
  it goes. Launching runs the launch gate, checks `Settings.canDrawOverlays` and starts
  `WidgetOverlayService` with the selected role and type (`MainActivity.launchWidget`).

**Layout.** One scroll column with a 16 dp margin on compact windows and 24 dp at 600 dp and wider,
inside the existing 960 dp `MaxContentWidth`; section gap 24 dp, in-card gaps 8/12/16 dp. At
**840 dp and wider** (when `hasHomeStrategy(guide, guideType)` is true or `HomeExploreSection` has
at least one wired route) the screen becomes two panes — setup card + plan card on the left,
**During the match** and **Explore MLBB Plus** on the right — using a width-checked `Row` with
`weight`s rather than `androidx.compose.material3.adaptive` (no new dependency; recorded choice).
When neither supporting module has content to show, Home stays single-pane so no empty supporting
column is reserved. The launch bar stays pinned below both panes. Prose blocks are capped at
640 dp. All Home copy lives in `strings.xml`. Test tags and phase slugs share the compiled
`homeSlug` helper (`Locale.ROOT`).

Data: `navigation/AppNavHost.kt` passes the selected guide, hero index, and patch version from the
one `GameDataSnapshot` the Activity loaded; `AppViewModel` owns the selected role/type and persists
it in `SharedPreferences` (also what `WidgetBootReceiver` restores after a reboot). The timed guide
steps are shown on Home as the GAME PLAN accordions above and in the overlay widget.

## 4. Heroes

### 4.1 Heroes list (`HeroesScreen`)

Top to bottom: `AppTopBar` ("Hero Explorer", "Patch … • N heroes") → search (`heroes_search_input`, matches hero name, title, primary role, or secondary role; the keyboard Search action dismisses the IME) → **one chip row**: a leading **Filters** `AssistChip` (`heroes_filters_chip`, "Filters • n" when tier or lane is active) followed by role chips (`hero_role_chip_<role>`) → count / Clear (`heroes_clear_filters`) / layout toggle (`heroes_layout_toggle`) / sort (`heroes_sort_button`) → the `heroes_api_source` link (both layouts are built from provider data — the tier list, plus the measured rates in List — so the pointer to the credit sits above the results rather than at the end of a scroll nobody may reach) → content.

- **Filters sheet** (`ModalBottomSheet`): TIER chips with band sizes ("S+ • 18", `hero_tier_chip_<tier>`), LANE chips (`hero_lane_chip_<lane>`), Clear (`heroes_filters_clear`), "Show N heroes" (`heroes_filters_show`).
- **Sorts:** Recommended (tier, then win rate), Meta rank (`compositeRank`, untracked last), Win rate, Pick rate, Ban rate (live stats first), Name.
- **Grid:** `LazyVerticalGrid` adaptive cells (104 dp — three columns at phone width, so names wrap to two lines instead of truncating); tile = portrait, name, role, tier badge, win rate + trend arrow, lanes (`hero_card_<id>`).
- **List:** rows with the same facts plus `META #n` and `LOW SAMPLE`; when sorted by Recommended or Meta rank the list is grouped into tier sections (`heroes_section_<tier>`).
- Empty: `EmptyState` with "Clear filters" when any filter is active.

### 4.2 Hero Detail

Header: portrait, name, title, role / lane; when the hero has measured rates, win / pick / ban as three large numbers (`hero_summary_stats`, replacing the old rate badges and the role line's "• WR%" suffix) with `META #n` and `LOW SAMPLE` chips below them. The body is a `LazyColumn` whose `PrimaryTabRow` (four tabs, `hero_tab_<name>`) is a `stickyHeader`: the header card scrolls away but the tabs stay pinned while the tab content scrolls beneath them:

| Tab | Cards (each renders only when its data exists) |
|---|---|
| **Overview** | **TLDR** card first (`hero_tldr_card`): derived bullets — skill priority (`skillOrder`), the 7-day trend direction (called only past half a point either way), tracked standing with meta rank — each shown only when its source exists; then `SkillsCard` (`hero_skills_card`), **collapsed by default**: header shows "Priority Ultimate › Skill 1 › Skill 2" from `skillOrder`, tap (`hero_skills_toggle`, chevron announces Expand/Collapse skills) opens `hero_skills_body` — per skill: type badge, cooldown/cost chip, tag chips, description, then `hero_skills_api_source` when the record is enriched; Hero Lore card (`hero_lore_card`) likewise collapsed by default, `hero_lore_toggle` opens `hero_lore_body` (`loreFirstParagraph` + full lore) with the wiki attribution (`source_fandom` — the one inline credit that stays, because CC BY-SA wants it next to the reused text); then specialty, `COMBOS` list with `hero_combos_api_source` at the foot of the card |
| **Stats** | `hero_meta_standing`: WIN / PICK / BAN meters, composite rank "#n of 133", win-rate rank, meta score, pick-adjusted score, `LOW SAMPLE`, and `hero_meta_api_source` (the card's subtitle used to print provider, rank scope, trailing window and snapshot date); `hero_rates_api_source` under the measured rates; `hero_trend_chart`: 7-day win-rate line with per-day rows, first→last delta and `hero_trend_api_source` |
| **Builds** | "POPULAR BUILDS • <LANE>" — the most-picked build as a full `AcademyBuildCard` (`academy_build_<n>`), the rest as `CompactBuildRow` (`academy_build_<n>_collapsed`) expanding on tap; `WIN RATE BY MATCH LENGTH` (`academy_duration_chart`); `RECOMMENDED SPELLS` with Academy descriptions; emblem and talents with "TIER n" labels; `CORE BUILD` (`hero_core_item_<id>`); `hero_builds_api_source`, `hero_emblem_api_source` and `hero_academy_api_source` (they replaced the Academy `attribution` lines and the Academy version/date footer) |
| **Matchups** | One tab for the official hero API's three relation groups, in API order: **GOOD WITH** (assist), **COUNTERS** (strong — carries the published `countersReason` when the dataset has one) and **COUNTERED BY** (weak), each as `LinkedHeroTile`s — portrait, name, measured win-rate delta when the Rone matchup data is present — with one `hero_matchups_api_source` link covering the whole tab (it replaced the joined source / rank scope / window / updated-date line; `matchupDataSource` still gates the groups); a group without data is hidden, a hero with nothing measured gets the shared empty state (`hero_matchups_good_with`, `hero_matchups_counters`, `hero_matchups_countered_by`) |

## 5. Items

### 5.1 Items list (`ItemsScreen`)

Search (`items_search_input`) → one chip row: **In builds • n** toggle (`items_in_builds_chip`, items at least one measured build contains) then category chips with sizes (`item_category_chip_<category>`) → count / Clear (`items_clear_filters`) / layout (`items_layout_toggle`) / sort (`items_sort_button`; the button shows short labels "Price ↑", "Price ↓", "Build WR", the menu the full ones) → grid (`LazyVerticalGrid` with 104 dp adaptive cells — three columns at phone width, names wrap to two lines instead of truncating — `item_card_<id>`) or category-grouped list (`items_section_<category>`) showing price and category, plus "Built in n builds • 52.1% WR" for items that measured hero builds contain.

Sorts (`ItemSort`): Recommended, Price: low to high (button shows "Price ↑"), Price: high to low ("Price ↓"), Most built, Build win rate ("Build WR").

### 5.2 Item Detail

Header: icon, name, price, category, tier; when measured builds contain the item, three large numbers (`item_summary_stats`) — build-derived win rate, builds using it, price (items carry no pick/ban rates, so the row shows what is measured). Four localized tabs (`item_tab_overview`, `item_tab_build_path` = "Build", `item_tab_usage`, `item_tab_hero_links` = "Synergy" — short forms that fit the fixed row), pinned by `stickyHeader` exactly like Hero Detail:

| Tab | Content |
|---|---|
| **Overview** | **TLDR** card first (`item_tldr_card`): headline stats, passive identity and measured-build presence, each only when its source exists; then **STATS** (`statsDetailed`), passive and active blocks, **EQUIPMENT DATA** card from the Academy table when the catalogue has gaps (type, "Upgrade of …" — every component name from `buildsFromIds`, falling back to `buildsFromId`; stat and passive tips) with `item_equipment_api_source` under its header, **RELATED ITEMS** |
| **Build Path** | `item_build_path_card`: component **tree** from `items/buildpath.json` — indented rows (`BuildTreeRows`) with the bundled icon, `×N` badges **only for verified counts** (`showQuantityBadge`), and nested prerequisites. Live-graph rows expand by catalogue id (`buildComponents`); a component id the generation no longer carries reads "Unknown item (#id)" with no link, a base item reads "Base tier item — no component prerequisites.", and a malformed self-reference stops as a leaf; a resolved row opens that item. **BUILDS INTO** stays a separate `LinkedItemTile` row. Legacy name-based rows still render (older generations, fixtures) |
| **Usage** | `item_usage_summary` under **MEASURED USAGE**: **Builds** and **Heroes** counts (they differ — one hero can run several builds), average build win rate, lanes; **BUILT BY • <LANE>** per lane with hero/build counts and per-lane averages, then one `HeroBuildTile` **per hero per lane** (`item_usage_hero_<id>`: portrait, name, `×N builds` badge, pick-weighted win rate). `item_usage_api_source` where the tab used to print the Academy attribution. Grouping by `(lane, hero.id)` is what keeps the `LazyRow` key unique — the pre-fix screen keyed per build and crashed with `IllegalArgumentException: Key … was already used` on 119 item/lane bands |
| **Hero Links** | **HERO SYNERGIES**, **EFFECTIVE AGAINST**, **BAD AGAINST HEROES**, **GOOD AGAINST ITEMS**, **BAD AGAINST ITEMS** (catalogue `matchup.json` lists) |

## 6. Patch Notes

Header "Patch Notes" with the version and server summary; badges for Original / Advanced server and "Testing Only". Tabs `CURRENT` (Original Server) and `ADVANCED`. Sections: Highlights, `HERO CHANGES (n)` and `ITEM CHANGES (n)` (rows link to the hero/item; "• META" when `isMeta`), Battlefield, System, Equipment Changes, Meta Notes, **Meta heroes by lane** (live heroes with `isMeta`), Overlay guide coverage, Roam Guide. Data: `patches/latest.json`. Every `PatchCard` sits behind a full-width 48 dp expand row (`TouchTargetMin` height: title, change badge, chevron with Expand/Collapse state); cards start expanded so the notes open complete, and collapsing is saved per tab-scoped key. Hero/item navigation is the header's **Tap to inspect…** chip (`patch_hero_<id>_inspect` / `patch_item_<id>_inspect`), not the whole card, so inspecting never fights the toggle. Scroll restoration is the column's saveable `rememberScrollState`, unchanged.

## 7. Settings

Settings is a list of status rows pushing subscreens (Phase 3, owner decisions after the
2026-12-15 research pass: split the screen so Settings holds preferences and live status,
present it as subscreen navigation, give the account its own destination, and run the
permission checks as guided setup at the moment the floating guide is enabled, with status
rows as the permanent fallback). Security invariants that survive the restructure: the
dataset gate still fails closed on a missing or unapproved access state at both the list
(a missing Datasets row) and the subscreen (the locked card); "permissions granted" never
implies "account approved" — two gates, two statuses; the diagnostics copy still cannot
reach the session token or the account identity; deletion stays a two-step deliberate
choice reachable by every signed-in account.


| Screen | What it does | Tag |
|---|---|---|
| Settings list (`SettingsScreen`) | **one row per group, each showing its live status** and pushing a detail subscreen on tap (Phase 3): Account (summary = the access phase label), Floating guide (summary = display mode · overlay permission status), Datasets (**approved accounts only** — the row's absence is the list-level half of the fail-closed gate), Security & integrity (summary = the verdict label, warning-tinted on build findings), Setup & diagnostics (summary = the worst permission state), Help & Knowledge Base. The version line closes the list. There are no collapsible cards any more | `settings_row_account`, `settings_row_floating_guide`, `settings_row_datasets`, `settings_row_security`, `settings_row_setup`, `settings_knowledge_base_card` |
| Floating guide preferences (`FloatingGuideSettingsScreen`) | the overlay-permission status card (status + hand-off to the Android screen that owns the switch + steps), the guide display mode card (full / simplified / mini via `FloatingGuideSettings`), and a row into guided permission setup | `settings_overlay_card`, `settings_overlay_permission_button`, `settings_widget_display_mode_card`, `settings_widget_display_mode_menu`, `settings_row_guided_setup` |
| Guided permission setup (`FloatingGuideSetupScreen`) | the two Android permissions the floating guide needs, walked in order — overlay permission, then autostart and background start (deep links via `BackgroundStartSettings`, never an in-app toggle: Android owns both). Pushed from Home's **Enable Widget** when the overlay permission is missing (the moment of intent, Phase 3 option C), and from the status rows below as the permanent fix path | `settings_overlay_card`, `settings_autostart_card`, `settings_autostart_open_button`, `settings_background_start_card`, `settings_background_start_open_button` |
| Datasets (`DatasetsSettingsScreen`) | installed dataset versions and "update all" (`DatasetUpdateCard`), the plain-text download log below it (one line per file, **Copy log**, bounded ring file so the last run survives a restart; live lines win over the stored log), and Data status & troubleshooting — per-file versions/validity, loader diagnostics, and the **DATA SOURCES & CREDIT** block that is the app's only provider credit. Every "API source" link opens this destination (`AppNavigator.openDataStatus` selects the Settings tab then pushes it) and the `openDataStatusRequest` tick from `AppRoot` expands the section and scrolls to the credit, consumed here. Not approved (or no access state) fails closed to the locked card. The update run belongs to `DatasetUpdateRunner`, not this screen: its scope outlives the screen | `settings_dataset_update_toggle`, `settings_dataset_update_content`, `settings_update_all_datasets_button`, `settings_apply_datasets_button`, `settings_dataset_update_log`, `settings_dataset_copy_log`, `dataset_version_<fileName>`, `settings_data_diagnostics_toggle`, `settings_data_issue_summary`, `settings_data_sources_credit`, `settings_access_locked` |
| Security & integrity (`SecuritySettingsScreen`) | the verdict summary card — signer verdict, root indicators, RASP signals, and the loud build-finding warning (`settings_security_official_warning`) — with the detail directly below it on the same screen: findings, signer line, **HARDENING LANES** (Play Integrity deferred, native `.so`, resources — see [`hardening.md`](hardening.md)) and the re-run. The list row's summary carries the verdict label, so the finding state is visible before the tap | `settings_security_card`, `settings_security_official_warning`, `settings_security_run_again`, `settings_hardening_lanes` |
| Setup & diagnostics (`SetupDiagnosticsScreen`) | the two permission health checks as **status rows** (live overlay/background state, warning-tinted when blocked; tapping opens guided setup — the permanent way back when a permission is revoked later), then Copy diagnostics (one text block on the clipboard: app version and build type, device and Android version, integrity verdict, the download log and the last crash — clipboard only, no share sheet, no file, no upload, and never the session token or account identity, see [`hardening.md`](hardening.md) §1) and the support-report card (share sheet chosen by the owner; payload is app version and access phase only) | `settings_setup_row_floating`, `settings_setup_row_startup`, `settings_diagnostics_card`, `settings_copy_diagnostics_button`, `settings_support`, `settings_support_action` |
| Account (`AccountScreen`) | its own destination, outside the Settings list. An identity block answers whose account this is: **Signed in** + the access phase label, the locked notice when not approved, and **Sign out** — visible to every signed-in account (the flat screen only showed sign-out inside its locked card, which approved accounts never saw). Below it, the separated two-step **Delete account** danger zone (`DeleteAccountCard`) — the only place deletion is offered, reached after a full sign-in; the locked gate has no delete card and directs not-yet-fully-signed-in accounts to the owner via its help dialog. Signed out (or no access state) fails closed to the locked card | `settings_account_identity`, `settings_sign_out_button`, `settings_access_locked`, `settings_account`, `settings_delete_account`, `settings_delete_account_confirm`, `settings_delete_account_cancel` |

## 8. Knowledge Base

19 explanatory entries from `ui/model/KnowledgeBase.kt` (quick start, hero tiers, rates, counters and synergies, patch tags and servers, rotation, the five roles, macro terms, wave states, vision, CC types…). The reader opens with the entry's progress, title, summary and action; each section below it is a disclosure card (`KbSectionCard`, collapsed by default with per-article saveable state — *How it works* opens expanded because it is the article body): *How it works* (`kb_details_*`), *Quick Reference* (`kb_table_*`), *Common mistakes* (`kb_mistakes_*`, warning border), *Using this in MLBB Plus* (`kb_tip_*`), then *Related topics* cards and Previous / Next navigation. The quick-reference table (`KbReferenceTable`) is columnar in a horizontal scroll only at 600 dp pane width and above; narrower panes get stacked step cards (`kb_table_stacked`, `kb_table_row_<n>` — first cell as the card title, the rest header-labelled), so phone readers never pan sideways.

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
| Home | `home_setup_overlay`, `home_setup_battery`, `home_role_group`, `home_role_<role>`, `home_playstyle_group`, `home_playstyle_<typeId>`, `home_empty_plan`, `home_guide_stale_notice`, `home_stale_api_source`, `home_plan_details`, `home_plan_details_toggle`, `home_plan_details_body`, `home_picks_see_all`, `home_pick_<heroId>`, `home_tier_api_source`, `home_strategy_details`, `home_strategy_details_toggle`, `home_strategy_details_body`, `home_explore_section`, `home_explore_heroes`, `home_explore_items`, `home_explore_patch`, `home_explore_kb`, `home_launch_context`, `home_launch_button`, `home_guide_tldr`, `home_guide_phase_<slug>`, `home_guide_phase_<slug>_toggle`, `home_guide_phase_<slug>_body`, `home_guide_mistakes`, `home_guide_mistakes_toggle`, `home_guide_mistakes_body`, `home_mechanics`, `home_mechanics_toggle`, `home_mechanics_body` |
| Heroes | `heroes_search_input`, `hero_role_chip_<role>`, `heroes_filters_chip`, `hero_tier_chip_<tier>`, `hero_lane_chip_<lane>`, `heroes_filters_clear`, `heroes_filters_show`, `heroes_clear_filters`, `heroes_layout_toggle`, `heroes_sort_button`, `heroes_api_source`, `hero_card_<heroId>`, `heroes_section_<tier>` |
| Hero Detail | `hero_summary_stats`, `hero_tldr_card`, `hero_tab_<tab>`, `hero_skills_toggle`, `hero_skills_body`, `hero_lore_card`, `hero_lore_toggle`, `hero_lore_body`, `hero_matchups_good_with`, `hero_matchups_counters`, `hero_matchups_countered_by`, `hero_skills_card`, `hero_meta_standing`, `hero_trend_chart`, `hero_combos_api_source`, `hero_skills_api_source`, `hero_meta_api_source`, `hero_rates_api_source`, `hero_trend_api_source`, `hero_builds_api_source`, `hero_emblem_api_source`, `hero_academy_api_source`, `hero_matchups_api_source`, `academy_build_<rank>`, `academy_build_<rank>_collapsed`, `academy_build_item_<itemId>`, `academy_duration_chart`, `hero_core_item_<itemId>` |
| Items | `items_search_input`, `items_in_builds_chip`, `item_category_chip_<category>`, `items_clear_filters`, `items_layout_toggle`, `items_sort_button`, `item_card_<itemId>`, `items_section_<category>` |
| Item Detail | `item_summary_stats`, `item_tldr_card`, `item_tab_<tab>`, `item_usage_summary`, `item_equipment_api_source`, `item_usage_api_source` |
| Patch | `patch_tab_<tab>`, `patch_hero_<heroId>`, `patch_item_<itemId>`, `patch_hero_<heroId>_inspect`, `patch_item_<itemId>_inspect` |
| Settings | `settings_row_account`, `settings_row_floating_guide`, `settings_row_datasets`, `settings_row_security`, `settings_row_setup`, `settings_knowledge_base_card`, `settings_overlay_card`, `settings_overlay_permission_button`, `settings_widget_display_mode_card`, `settings_widget_display_mode_menu`, `settings_row_guided_setup`, `settings_autostart_card`, `settings_autostart_open_button`, `settings_background_start_card`, `settings_background_start_open_button`, `settings_dataset_update_toggle`, `settings_dataset_update_content`, `settings_update_all_datasets_button`, `settings_apply_datasets_button`, `settings_dataset_update_log`, `settings_dataset_copy_log`, `dataset_version_<fileName>`, `settings_data_diagnostics_toggle`, `settings_data_issue_summary`, `settings_data_sources_credit`, `settings_security_card`, `settings_security_official_warning`, `settings_security_run_again`, `settings_hardening_lanes`, `settings_setup_row_floating`, `settings_setup_row_startup`, `settings_diagnostics_card`, `settings_copy_diagnostics_button`, `settings_support`, `settings_support_action`, `settings_account_identity`, `settings_sign_out_button`, `settings_access_locked`, `settings_account`, `settings_delete_account`, `settings_delete_account_confirm`, `settings_delete_account_cancel` |
| Access gate (locked) | `access_gate`, `access_sign_in`, `access_email`, `access_password`, `access_google_sign_in`, `access_reveal`, `access_remember`, `access_submit`, `access_sign_up`, `access_forgot`, `access_status`, `access_checking`, `access_denied`, `access_unavailable`, `access_retry`, `access_sign_out`, `access_help`, `access_help_dialog`, `access_help_contact_email`, `access_help_email`, `access_help_diagnostics`, `access_help_close`, `access_recovery`, `access_recovery_email`, `access_recovery_send`, `access_recovery_back`, `access_reset`, `access_reset_password`, `access_reset_save`, `access_resend_confirmation`, `access_account_notice` |
| Knowledge Base | `kb_topic_<entryId>`, `kb_details_card`, `kb_details_toggle`, `kb_details_body`, `kb_table_card`, `kb_table_toggle`, `kb_table_body`, `kb_table_wide`, `kb_table_stacked`, `kb_table_row_<n>`, `kb_mistakes_card`, `kb_mistakes_toggle`, `kb_mistakes_body`, `kb_tip_card`, `kb_tip_toggle`, `kb_tip_body` |
| Overlay | `overlay_card`, `overlay_header`, `overlay_role_selector`, `overlay_guide_toggle`, `overlay_guide_text`, `overlay_clock_row`, `overlay_timer_button`, `overlay_objective_button`, `overlay_spell_toggle`, `overlay_spell_<lane>`, `overlay_collapse_button`, `overlay_mini_cluster`, `overlay_mini_lane_<lane>`, `overlay_mini_return` |

Tags are part of the contract: keep them stable when a layout changes. Overlay behaviour is additionally covered by JVM tests (see [`structure.md` §6](structure.md#6-tests)); there is no instrumentation suite yet.
