# MLBB Plus todo — open work

**Date:** 2026-12-16

Only open work lives in this file. Completed items were pruned on 2026-12-16: the closed findings
of the 2026-12-12 review register, the 2026-12-15 UX canvas (Phases 1–3, all implemented), the
2026-12-04 change record, and the consolidated private-delivery / implementation-spec / runner
records. They remain recoverable from git history; current behaviour is documented in
[`../main/`](../main/), and the chronology in [`history.md`](history.md).

## Open release gates (2026-12-12 review register)

The register (`temp.rep.1212.md`) was retired on 2026-12-15; everything it listed as resolved is
recorded by commit in [`history.md`](history.md). What was still open is below — the list a release
should work through.

| Id | What | Gates |
|---|---|---|
| **P1.03** | Signup no longer auto-approves: email confirmation is required (closed in backend 2026-12-16; remaining checklist below) | any broad external onboarding while SMTP is unset |
| **P1.04** | Bundled dataset bytes are extractable without approval | conditional on the confidentiality decision |
| O.2 | Recurring storage retention is not enabled | enabling unattended cleanup |

### P1.03 — Test-phase signup policy grants approval to every new account

**Priority:** P1 · access control (release gate) · **partly closed 2026-12-16.**

**What changed (2026-12-16).** The project now runs with `mailer_autoconfirm=false`, and the
sign-up auto-approval trigger is gone. Migration `20261216000000_dataset_email_confirmation_approval`
(project version `20261216110352`) drops `dataset_on_signup_approval` and adds
`dataset_on_email_confirmed_approval`, which writes the `approved` row only when GoTrue stamps
`auth.users.email_confirmed_at` — on insert of an already-confirmed user, or on the update the
emailed confirmation link makes — keeping INSERT-only, `ON CONFLICT DO NOTHING` (revocation wins)
and `SECURITY DEFINER` with `EXECUTE` revoked from `PUBLIC`, `anon`, `authenticated`. A new account
has no approval row and no access until the link in its inbox is followed. The app handles the
`type=signup` link (`RecoveryLink.Session.fromConfirmation`): it proves the session with a refresh
and signs in, while a `type=recovery` link still asks for a new password; sign-up and resend send
`redirect_to` as a query parameter so the link returns to `mlbbplus://auth/reset`. The test-phase
notice (`access_test_phase_notice`) and its test are removed.

**Still open from this finding:**

- [ ] write down the trusted approval and revocation process (who approves, on what evidence, how a
      revocation is issued and how quickly it takes effect) — approval is now "confirmed address"
      only, and revocation is still a manual row update;
- [x] configure custom SMTP before onboarding anyone outside the organization team — **done
      2026-12-16**: Gmail SMTP (`smtp.gmail.com:587`, sender `heighxomium@gmail.com`, App Password
      in the dashboard only) and `rate_limit_email_sent` raised to 20/hour. Gmail's personal
      ceiling is ~500/day, so this is development/low-volume sending, not a production mail
      service; a delivery test has not been run yet. Google sign-in is also enabled in the
      project (Web OAuth client; no Android client yet — see root `todo.md`);
- [ ] decide whether signup stays open at all once SMTP is on.
- [ ] decide whether a **Google** sign-in should be approved automatically — Google sign-in landed
      in the client on 2026-12-16 (hybrid policy: the password form stays), and the approval rule
      is "approved once `email_confirmed_at` is set", which GoTrue stamps itself for a
      provider-verified email (`external.go` calls `user.Confirm`). A Google account is therefore
      approved by the same trigger that approves a followed confirmation link, with no owner
      action. If that is not wanted, the rule has to change to "email/password confirmation only"
      and Google rows inserted by hand — a migration plus a policy decision, not a client change.
      Recorded in [`../main/setup.md` §7](../main/setup.md#7-accounts-recovery-confirmation-and-deletion)
      and the root `todo.md`.
- [ ] create the `com.mlbb.plus.debug` Android OAuth client (debug SHA-1) and run the device
      checklist for Google sign-in: cancellation, a brand-new Google account, a returning one, the
      same-email link onto an existing password account, refresh after restart, sign-out (provider
      state cleared), and an explicit revocation still winning over a later Google sign-in.
- [ ] run one real delivery test: sign up with a non-team address, confirm the email arrives from
      `heighxomium@gmail.com`, open the link, and verify the approval row appears only after.

**Impact (before 2026-12-16).** While the test-phase policy was live, anyone who could create an
account was authorised to the private delivery API, and with auto-confirmation on,
`email_confirmed_at` was not evidence that an address belonged to the person using it. The client
said so plainly (`access_test_phase_notice`). Approval is now gated on the emailed confirmation
link, so the address is evidence the mailbox was reachable — not that the person is known to the
owner — and the notice is gone.

**Original checklist (for the record):**

- [x] add a migration that drops the `dataset_on_signup_approval` trigger and function, so a new
      account has no approval row and therefore no access;
- [x] turn `mailer_autoconfirm` off (signup stays open; the SMTP question is above);
- [ ] write down the trusted approval and revocation process (moved above);
- [x] set the production `site_url` and the `mlbbplus://auth/reset` allow-list entry
      ([`../main/setup.md` §7](../main/setup.md#7-accounts-recovery-confirmation-and-deletion));
- [x] verify the deployed trigger and Auth settings against the migration list, and remove
      `access_test_phase_notice` from the sign-in card.

### P1.04 — APK-bundled datasets remain extractable without account approval

**Priority:** P1, conditional on the dataset being meant as confidential · **open — one decision left.**

**Evidence.** The dataset JSON and artwork ship in `app/src/main/assets`, and `DatasetStore.open()`
falls back to the APK asset whenever no usable downloaded generation exists. The asset validator
keeps the Kotlin manifest's 74 protected paths matching disk.

**Impact.** Anyone holding the APK can read the bundled bytes without an account, the Edge function
or the gate. The account system protects in-app presentation and the download routes; it does not
make packaged bytes private.

**What is already done (2026-12-15).** The documentation half of the recommendation is in place:
[`../../../README.md`](../../../README.md), [`../main/overview.md` §5.4](../main/overview.md#54-access-decides-whether-the-data-is-shown)
and [`../main/hardening.md` §5](../main/hardening.md#5-resource-and-native-obfuscation--not-in-the-build)
now state that the gate is product access control for the running app, not confidentiality for the
bytes.

**To close it:**

- [ ] decide whether the dataset is confidential.
- [ ] **If it is not:** record the decision here and close the finding as an accepted, documented
      limitation — nothing else is needed.
- [ ] **If it is:** stop shipping the protected records in the APK, remove the bundled fallback for
      protected content, and make produced-APK contents a release gate. Accept the consequence:
      a first run then requires an approved account *and* a completed download, so the app loses the
      "no download needed" behaviour described in `../main/overview.md` §5.4.

### O.2 — Storage retention — recurring cleanup not yet enabled

**State.** The one-off test cleanup is done (2026-12-15): 749 objects pruned to the 225 retained
objects in three generation prefixes, pointer still at epoch 9. The offline review tooling exists
(`support/supabase/queries/dataset_retention_inventory.sql` and
`python3 -m support.scripts.delivery.dataset_retention_plan`; seven-day review threshold, never
deletes). A proposed recurring implementation is drafted on a feature branch, **not deployed**.

**The proposed job** (daily, 04:21 UTC) acts only on registered generations — never automatically
on staged, rejected, or unregistered prefixes, which need a separate operator-reviewed procedure.
A committed generation older than seven days and outside the active pointer and both predecessors
is retired (locked in activation order); seven days after retirement its validated objects are
deleted via the Storage API and completion recorded; the one-day quiet-window check remains.
Rows already retired at migration receive a fresh seven days. A generation becomes
non-activatable immediately on retirement; recover a wrongly retired generation by publishing a
fresh one, not by editing rows back. Partially failed deletion retries next run; audit rows remain.

**To close it:**

- [ ] review the proposed job's permissions and rollout (its PostgreSQL integration tests cover
      both activation/retirement orderings);
- [ ] apply its database migration and verify it against the deployed schema;
- [ ] merge it to the default branch and verify a scheduled run completes — GitHub scheduled
      workflows run only from the default branch, and environment review rules can prevent
      unattended execution;
- [ ] monitor failed/pending jobs and the Storage inventory; unregistered or staged prefixes may
      accumulate and need manual investigation. Never delete `storage.objects` rows directly.

## Device verification still owed

Implemented features whose proof needs a device (everything else in Phases 1–3 is CI-verified):

- [ ] **Phase 2:** patch-notes scroll restoration on a device (left on the saveable
      `rememberScrollState` — prove it survives, or fix it), and the subjective timed task
      (*find Masha's EXP build*) re-recorded against the Phase 2 structures.
- [ ] **Phase 3:** the guided-setup walk end to end (Enable Widget without the overlay permission
      → grant it in system settings → return → launch), and the approved-account sign-out
      round trip.

## Deferred — not in any batch

Compare heroes, Save/Copy build, Recent/Favorites, Demo Mode, haptics and motion, and screenshot
tests. Each is a feature or a new subsystem (persisted user state, or a visual-regression harness)
rather than a fix. Demo Mode is the strongest of them.

---

## Proposed feature backlog: Mobalytics-inspired MLBB companion

**Created:** 2026-12-05
**Status:** ideas for planning; unchecked items are not implemented commitments.
**Product constraint:** MLBB Plus is an independent Android companion, not a desktop integration and not affiliated with Moonton. Adapt the ideas to MLBB and mobile; do not copy proprietary branding, text, or assets. Mobalytics describes a before/during/after loop, builds, matchup advice, overlays and post-game insights ([desktop feature overview](https://www.overwolf.com/app/mobalytics), [LoL app](https://mobalytics.gg/lol/glp/app-download)). Its Riot compliance claims do not establish permission for MLBB.

*Offline-first was the constraint when this backlog was written (2026-12-05); it stopped being true on
2026-12-15. Every reference screen now needs a signed-in, server-approved account, re-checked every
30 seconds, and the bundled dataset is a fallback rather than an offline mode — see
[`../main/overview.md` §5.4](../main/overview.md#54-access-decides-whether-the-data-is-shown). The
items below that assume offline operation should be read with that in mind; nothing in this file is a
record of implemented behaviour.*

### Baseline and design principles

The repo already has hero, item, tier, build, matchup, patch and role-guide data; screens for reference; dataset updates through `DatasetStore`; and a role-aware Android overlay with guide steps, objective timing and manual enemy-spell tracking. `Hero` includes relationship IDs, matchup provenance and `hasLiveStats`; `Item` includes price and build-path information. These proposals extend those features rather than rebuilding them. Data availability varies by hero and relationship; missing data must stay missing, not become an invented recommendation.

- **One floating bubble for all overlay widgets:** the existing role guide and every future overlay widget share a single entry point and lifecycle; new features must not create separate floating bubbles.
- **Bundled or downloaded, never fetched per screen:** proposals should work from the bundled or an already-downloaded generation while the account's approval is current (no longer "offline first" — see the note above). Manual input is the default, not a promise of game detection.
- **Transparent advice:** show source, patch, update date and scope when available. Existing matchup lists are statistical associations with a limited window and mixed methods, not guaranteed counters, matchup win rates or evidence for a whole team.
- **Player control:** no automatic game actions, client modifications, hidden-state access, account credential collection or scraping as a prerequisite. The overlay must remain dismissible and avoid blocking game controls.
- **Data ownership:** keep personal records separate from replaceable catalogue datasets, locally by default; offer delete and clear-data controls. Any later sync or recording requires explicit opt-in and a separate privacy review.
- **Safety gate:** before release, verify current Moonton rules, applicable Android and Play policies, overlay behavior on supported devices, and rights to redistribute any new data. No claim of compliance or ban safety is made here.

### Priority and dependencies

| Order | Feature | Outcome | Estimated effort* | Depends on |
|---|---|---|---|---|
| P0 | Unified overlay bubble | One entry point for existing and future widgets | M–L | Existing overlay service and widget lifecycle |
| P0 | Shared selection and data freshness | Reliable context across app and overlay | M | Existing catalogue and overlay |
| P1 | Manual draft companion | Combine picks, matchups and lane guidance | M–L | P0 |
| P1 | In-game hero cheat sheet | Bring chosen hero's useful reference into overlay | M | P0, overlay UX review |
| P2 | Custom builds and item planning | Save personal item orders and reference them | M | P0; cheat sheet for overlay display |
| P2 | Practice goals and match journal | Turn role guidance into an offline improvement loop | M–L | P0; goals and journal can ship separately |
| P3 | Personal trends and patch watchlist | Highlight player-entered trends and relevant changes | M | Journal for trends; saved heroes for watchlist |
| Research | Live integration and highlights | Explore richer automated insights only if authorized | L / unknown | External access, privacy and policy validation |

*Effort is relative, not a schedule: S = focused change, M = several app components, L = multiple components plus substantial validation.

### P0 — One floating bubble for every overlay widget

**Core concept:** one shared floating bubble is the entry point for all current and future overlay widgets. The existing role guide, objective timing and enemy spell tracker remain accessible through it; future tools, including the hero cheat sheet and build view, join the same overlay rather than adding independent bubbles.

- [ ] Extend the existing `WidgetOverlayService` and floating guide surface into a shared overlay host. Define a consistent way to register or expose widget views so future widgets can be added without creating their own bubble or service lifecycle.
- [ ] Provide a compact, accessible way to open and switch between available widgets from the bubble or expanded overlay. Keep the exact navigation and whether multiple panels can be visible as design decisions to validate on small screens; neither option should introduce another floating bubble.
- [ ] Preserve the existing bubble drag-to-dismiss interaction, portrait bubble-first behavior, landscape expansion, per-orientation position, foreground notification and explicit Stop action. Starting another widget while the host is running must reuse the same bubble, not create a duplicate.
- [ ] Keep widget state separate from its visibility: collapsing the bubble or switching views must not reset the guide clock, objective timing or enemy spell cooldowns. Define explicit reset behavior when the user stops the overlay or starts a new session; do not promise that timers survive a process death without a tested recovery design.
- [ ] Keep controls readable and touchable without blocking unrelated game controls; support permission denial/revocation, orientation changes, overlay teardown and service recreation. Hide or disable unavailable widgets with an understandable explanation.
- [ ] Test repeated launches and widget switching, state preservation, dismiss/Stop cleanup, permission loss, orientation changes and duplicate-window prevention. Smoke-test touch behavior and screen coverage on representative devices.

**Acceptance:** a player can access the existing guide and any enabled future widget through one floating bubble, switch and collapse without resetting active timer state, and dismiss the entire overlay through its existing controls. No additional widget-specific bubble appears.

### P0 — Shared match context and freshness

**Problem:** hero details, lane guides and overlay are useful separately, but a player needs a consistent selection while moving between them.

- [ ] Define a small local match context: selected hero ID, role, guide type and optionally selected build ID. Support an explicit clear/reset; keep existing Home role/type launch working when no hero is selected.
- [ ] Pass or persist context safely for `AppViewModel` and `WidgetOverlayService`; define behavior on process restart, overlay stop, orientation change and catalogue update. Avoid maintaining independent mutable copies that silently diverge.
- [ ] Resolve IDs against the current `GameData` snapshot; show an unavailable state for removed or unresolved heroes/items instead of crashing or substituting another entry. Do not overwrite personal selections during dataset updates.
- [ ] Display relevant dataset patch, date and source where available; label missing metadata as unknown. Warn on a defined, documented mismatch or age threshold, rather than asserting that old data is incorrect. The overlay should use a short status with details in the app.
- [ ] Test context persistence, reset, service restart and missing IDs; test matching, mismatched and absent metadata. Device-test overlay permission denial and rotation.

**Acceptance:** select a hero and role offline, launch the existing guide, return to the app and see the same selection; an unresolved ID or unknown source is visibly handled without blocking the existing guide.

### P1 — Draft companion (manual)

**Problem:** players currently have to navigate between hero detail and guide screens to understand a draft. Inspired by Mobalytics' pre-game scouting and matchup advice, but limited to information the player supplies.

- [ ] Add a draft screen reachable from Home or Heroes, with a selected role, own hero, up to four allied and five enemy slots, and a clear-draft action. Make slots optional, searchable and editable; reject duplicate hero selections across slots and explain the constraint. Do not infer actual lobby players or roles.
- [ ] For the selected hero, display known favorable and difficult enemy relationships and known ally synergies by matching IDs in `Hero` data. Separate direct data from derived relationships and identify the provenance and timeframe where available. No listed relationship means **no recorded insight**, not a neutral or favorable matchup.
- [ ] Offer candidate browsing filtered by role and optionally a user-maintained hero pool. Begin with explainable evidence cards rather than a single "best pick" score: e.g. "listed as favorable against X" and "listed with ally Y". Never add list ranks as if they were comparable win-rate percentages.
- [ ] Link to Hero Detail, existing role guide and build; allow sending the selected hero/role into shared match context. Handle incomplete drafts and no data gracefully.
- [ ] Unit-test ID matching, relationship direction, duplicate handling and missing records. UI-test an empty draft, partial draft and reset; validate the layout on small devices.

**Acceptance:** a player can enter a partial draft offline and see only supported, source-labelled relationships, change a pick, and launch a guide without pretending the draft was detected automatically.

### P1 — In-game hero cheat sheet

**Problem:** Mobalytics surfaces builds and reminders in-game; on a phone, every overlay element competes with touch targets and visibility.

- [ ] Add an optional compact sheet within the unified overlay host for the context hero: hero name, ordered core items, spell/emblem if available, and short skill names. Access it from the shared bubble, never a separate bubble. Link deeper explanations to the main app rather than putting long text over gameplay.
- [ ] If a manual enemy is selected, optionally show an existing relationship label with source/date; do not generate specific matchup tactics where none exist. Fall back to "No matchup data" when appropriate.
- [ ] Preserve existing guide clock, objective timer, spell tracker, bubble collapse and stop controls. Make the sheet explicitly opened and closed by the player, use bounded scrolling/size, and avoid intercepting touches outside its visible area. Keep portrait behavior consistent with the existing bubble-first design.
- [ ] Handle missing hero/build/skill data and overlay permission revocation; do not assume a user can interact with both the game and the overlay simultaneously. Include accessibility labels and readable contrast.
- [ ] Test overlay layout in both orientations, service recreation and no-data cases; manually test game visibility, drag/close, touch pass-through and performance on representative devices.

**Acceptance:** a player can open and dismiss a selected hero's sheet without losing guide/timer state; all data is available offline and missing content is labelled.

### P2 — Custom builds and item planning

- [ ] Allow creating, naming, editing, reordering, duplicating and deleting local builds per hero. Start from the bundled core build or an empty build; explicitly distinguish a personal build from bundled recommendations.
- [ ] Store stable hero/item IDs and order, not copied catalogue records. Use a versioned local schema with atomic writes and a migration strategy; decide between a small local store and a database based on the journal's needs. Preserve user data separately from dataset updates.
- [ ] Display current item names, prices and build paths via `Item`; show missing or inactive items as unresolved/legacy and let the player replace them. Do not silently delete build entries after updates.
- [ ] Show a selected build in the hero sheet. Optional manual item checklist and remaining cost may use current catalogue prices; clearly label estimates and exclude unknown prices or unmodelled discounts. Do not present it as live player gold.
- [ ] Test ordering, edits, deletion, persistence, schema migration and removed items. Test price calculations with unknown values and catalogue updates.

**Acceptance:** create a build offline, restart, see the same order and open it in the cheat sheet; a removed item remains identifiable and editable. No game-client import is assumed.

### P2 — Practice goals and post-match journal

**Practice goals**

- [ ] Offer a small, curated set of role-based goals derived from existing guide concepts, such as preparing before an objective or reviewing positioning. Show the action and why it matters; allow one or more active goals without cluttering the overlay.
- [ ] Let the player manually mark progress/completion, skip or reset. Clearly label all progress as self-reported; do not infer that an action occurred from a timer.
- [ ] Connect goals to the selected role/guide and optionally surface a short reminder at a relevant guide step; make reminders opt-in and dismissible. Validate timing against the current guide patch.
- [ ] Test role changes, reset, persistence, missing guide steps and reminder boundaries.

**Journal**

- [ ] Add an optional local match entry with date, selected hero/role, result (win/loss/other or unknown), optional goals and free-text reflection. Allow editing, deleting one entry and clearing all entries; require neither an account nor connectivity.
- [ ] Record whether each value is manually entered. Validate optional numeric fields if later added; avoid requiring sensitive player identifiers. Do not report journal entries as verified match history.
- [ ] Store entries separately from catalogue updates with a schema version and migration tests; define retention, backup behavior and a user-visible deletion path before release.
- [ ] Offer a post-match review prompt only after an explicit user action, not an assumed game-end detection. Test save/edit/delete, restart, empty fields and local data clearing.

**Acceptance:** a player can set a goal, manually record a result and reflection, revisit or delete it offline. No automatic game tracking is implied.

### P3 — Trends and patch watchlist

- [ ] Summarize journal entries by chosen date range, hero and role: match count and win/loss counts; show a win rate only with its denominator, exclude unknown results and label it self-reported. Make small samples conspicuous and avoid causal claims or comparisons to other players.
- [ ] Summarize goal completion only where the player recorded it. Do not claim to measure skill, generate a Mobalytics-style GPI score, or rank players without a validated model and appropriate data.
- [ ] Allow favoriting heroes locally and show relevant hero/item changes from the existing Patch data, with patch/date and links to details. A missing patch entry means "no listed change," not proof of no change.
- [ ] Test aggregation with zero entries, unknown results, date boundaries and small samples; test watchlist behavior for removed heroes and partial patch data.

**Acceptance:** a user can understand how each displayed number was calculated and navigate from a saved hero to applicable patch notes; no unverified performance score is presented.

### Research only — features requiring external capabilities

- [ ] **Match history and player scouting:** first establish whether an authorized MLBB data source exists, its permitted uses, coverage, access terms and costs. Only then design account linking, consent, data minimization, revocation, error handling and a manual/offline fallback. Do not request passwords or assume a public API.
- [ ] **Live game state, gold-to-item and power-spike alerts:** require an authorized real-time source and documented data fields. A manual calculator is feasible now; automatic gold, inventories, enemy cooldowns or game events are not established as available. Avoid hidden-information access or game interaction.
- [ ] **Automatic highlights:** investigate platform capture consent, actual ability to identify events, storage/battery costs, retention and explicit recording controls, alongside game rules. Android screen capture is not a substitute for verified event data; do not record by default.
- [ ] **Build import or automatic draft detection:** investigate only if an official or otherwise authorized integration supports it. Never simulate taps, modify game files or bypass protections as a shortcut.

**Go/no-go:** document the data contract, permissions, rights and policy review before implementation; without them, keep the manual/offline alternative and do not claim automation is feasible.

### Suggested delivery checkpoints

1. [ ] Agree on overlay space, privacy and data-source rules; implement and test P0 context/freshness without changing existing launch behavior.
2. [ ] Ship manual draft MVP and hero cheat sheet with missing-data and device tests; validate usability in actual gameplay without blocking controls.
3. [ ] Add local custom builds, then separately ship goals and journal; add migration and deletion tests before persisting personal data.
4. [ ] Add transparent trends and watchlist only after the underlying data is available; conduct research gates independently for automated features.
5. [ ] For each release, run relevant unit/UI tests, `python3 scripts/validate_assets.py` if datasets change, a project build, and a real-device overlay smoke test. Record what was and was not tested; update `support/docs/main/` once behavior ships.

## Home screen UX overhaul — plan (2026-12-16)

**Status:** **delivered 2026-12-16** (on `arena/c36381a4-repo-001`, same PR as the Google sign-in
work). **Scope:** `app/src/main/java/com/mlbb/plus/ui/screens/HomeScreen.kt`,
`HomeSections.kt`, shared slices of `ui/components/AppComponents.kt`, `ui/theme/*`, `res/values/strings.xml`,
`support/docs/main/screens.md` §3, and Home tests under `app/src/test/java/com/mlbb/plus/ui/screens/`.

**Resolved on delivery (2026-12-16).**

- **Selection controls (open question 1):** both Position and Playstyle use one wrapping
  single-select chip-style group (`HomeChoiceGroup`) instead of an M3 connected `ToggleButton`
  group — B2's documented fallback, applied to both selectors so the two controls look and behave
  the same. Reasons: Roam exceeds the five-item connected-group guidance with six playstyles, the
  expressive `ButtonGroup`/`ToggleButton` surface is still opt-in, and one wrapping control handles
  long localized labels and 200 % text without a breakpoint.
- **Wide layout (open question 2):** a width-checked `Row` with `weight`s at >=840 dp and no
  `androidx.compose.material3.adaptive` dependency. Recorded in `screens.md` §3.
- **Permission keys (open question 3):** retired. `PERMISSION ON` / `SETUP NEEDED` were hardcoded
  literals, not keys; the setup card replaced them. The metadata-row keys
  (`home_guide_patch_badge`, `home_guide_stale_badge`, `home_guide_types`, `home_guide_steps`,
  `home_guide_updated`) plus `home_role_subtitle`, `home_missing_guide` and
  `home_open_autostart_settings` were deleted with their call sites.
- **A4 bottom padding:** not needed. The launch bar is a layout sibling of the scroll viewport, not
  an overlay, so it cannot cover the last item at any scroll position or text scale; padding equal
  to its height would only add dead space. Commented in `HomeScreen` and stated in `screens.md` §3.
- **A5 snackbar:** the shell already shows one from `SnackbarHostState` in `AppRoot` when a launch is
  attempted; the new inline state is the launch bar's own "Running — {role} · {type}" context line,
  which stays after the snackbar auto-dismisses. No second snackbar was added.
- **A2/A5 placement:** the old "Overlay is currently running / idle" line and the setup sentences
  moved out of the plan card entirely — the running/idle state became the launch bar's context line,
  and the permission/battery copy became setup rows with ≤5-word labels.
- **VISION/DECISION/AVOID/WIN/AVOID labels** moved to `strings.xml` but keep their exact text, so
  `GuideTimelineTest`'s text assertions still hold.
- **Metrics:** `test_ui_strings.py` `HARDCODED_BASELINE` fell from 75 to 71 (Home now has no
  hardcoded user-visible literal). Tests: `HomeRoleSelectorsTest` rewritten around selection
  semantics and wrapping; `HomeLayoutTest` added (setup rows, ready line, launch-bar context, empty
  state, stale notice, picks expansion); `HomeScreenInputsTest` and `AppRootClosedGateTest` updated
  for the new tags and the removed subtitle; `GuideTimelineTest` unchanged and green.

**Frame:** Home is the role guide panel + overlay launcher (see [`../main/screens.md` §3](../main/screens.md#3-home)).
It currently puts every kind of information — selection, briefing, game plan, mechanics, install
status, permission state — inside one scrollable column with roughly equal visual weight. The goal
is a screen that answers three questions in order: **am I set up? → what is my plan? → launch it.**

**Guiding references.** NN/g Usability Heuristic #8 (aesthetic and minimalist design — remove noise,
communicate don't decorate), NN/g Visual Hierarchy (≤3 type sizes, ≤3 contrast levels, ≤2 "big"
elements, 2+2 colors), Material 3 Cards ("don't force content into cards when spacing, headlines,
or dividers would create a simpler visual hierarchy"), Material layout (8dp grid; M3 breakpoint
margins 16dp compact, 24dp medium/expanded; line length 40–60 chars), Gestalt proximity/common
region ("card soup" warning), M3 Button groups (connected groups replace the deprecated segmented
button; the Compose connected-group sample is a `FlowRow` of `ToggleButton`s with
`ButtonGroupDefaults.connected*ButtonShapes()` and `Role.RadioButton`), M3 Canonical layouts
(supporting pane for the wide layout; fixed pane 360dp default), M3 Snackbar accessibility
(auto-dismiss only without an action; also reflect state inline), Compose
`AnimatedVisibility`/`animateContentSize` for disclosure. Compose BOM is `2026.11.01` →
material3 1.5.0 (verified on the BOM mapping page), so `ButtonGroup`/`ToggleButton`/`MotionScheme`
are already on the classpath without a version bump; the adaptive artifacts
(`androidx.compose.material3.adaptive:adaptive*`) map to 1.3.0 and would need an explicit
dependency entry (they are not in the app's `libs.versions.toml` today).

**Also checked (curated source list, 2026-12-16).** Google Play AEP Material UX requirement
(AEP-MU-GAA — apps must use Compose Material 3; this repo complies), Android
["What a great user experience looks like"](https://developer.android.com/quality/user-experience)
("use images, color, and whitespace to express hierarchy, state, and brand identity" — the direct
brief for Workstream E), Android Core App Quality guidelines (live page
`developer.android.com/docs/quality-guidelines/core-app-quality`; the `.../quality-guidelines/archive/
core/core-app-quality-2026-03-20` URL circulating in the list is an archived snapshot), Apple HIG
[Design Principles](https://developer.apple.com/design/human-interface-guidelines/design-principles)
(Purpose, Agency, Responsibility, Familiarity, Flexibility, Simplicity, Craft, Delight — principles
are portable, iOS numbers are not), NN/g Mobile UX Study Guide and *User Experience for Mobile
Applications and Websites* report (713 pp, 374 guidelines), NN/g
[Mobile Accordions](https://www.nngroup.com/articles/mobile-accordions/), and WCAG 2.2 AA:
[1.4.3](https://www.w3.org/TR/WCAG22/#contrast-minimum) contrast, 1.4.11 non-text contrast, 1.4.4
200% text resize, 2.4.11 Focus Not Obscured (Minimum), 2.5.8 Target Size (24×24 CSS px minimum).

Cautions on that list: Android's accessibility guidance puts the **minimum body size at 12sp**
(14sp is the `bodyMedium` default, not a floor); Apple HIG does **not** mandate an 8pt grid
(reverse-engineered convention — Android's 8dp grid is official); "≤4 font sizes / 2 weights",
"60/30/10 color" and "2× group gap" are practitioner heuristics that conflict with the NN/g
figures already used above (≤3 type sizes, ≤3 contrast variations, 2+2 colors) — follow NN/g.
WCAG 2.5.8's 24×24 CSS px floor is weaker than the 48dp target used throughout this plan; keep
48dp.

### Target structure (top → bottom)

```
AppTopBar("MLBB Plus")                     ← title only; drop the duplicated "{role} guide • Patch" subtitle
┌ SetupCard (only while something is incomplete) ────────────────────────────────┐
│ ⚠ overlay permission   "Needs 'Display over other apps'"        [Fix →]        │  checklist row
│ ⚠ background start     "Allow background autostart"             [Fix →]        │  checklist row
│ (all set → compact ✓ "Ready to launch" row, one line, no button)              │
└────────────────────────────────────────────────────────────────────────────────┘
PlanCard (hero)                            ← one card, one boundary level
  "{Role} Guide"  [PATCH x.y]              ← single secondary line; stale-guide → inline Notice row
  Position  [connected ButtonGroup: Roam|Jungle|Mid|Gold|EXP]   (selectableGroup, radio semantics)
  Playstyle [connected ButtonGroup or horizontal FilterChip row, overflow-safe]
  "{playstyle blurb}"  +  playstyle sentence (bodyMedium, width-capped)
  WIN  row     /  AVOID row                ← icon + bold label + text; no tinted badge container
  RECOMMENDED PICKS  (LazyRow, next chip peeks; "see all" when > N)
  LOADOUT  two-column grid: Blessing · Emblem · Spells · Core items (icons where assets exist)
GamePlan (section)
  TLDR  (primaryContainer surface, at most 3 bullets)      ← visually distinct "read this first"
  Phase accordions (timeline rail: clock range + step count), AnimatedVisibility expand
  Common mistakes accordion
Mechanics accordion (collapsed by default; keep)
Sticky launch bar
  ● Ready — Roam · Initiator        [ ▶ Launch Widget ]     ← one-line context + single primary action
```

### Workstream A — Information architecture & hierarchy

- [x] A1. Split `RolePanel` into `SetupCard` (install/permission/overlay state) and `PlanCard`
      (title, badge line, selection, briefing). Move the permission/battery/overlay copy and the
      autostart button out of the plan card.
- [x] A2. `SetupCard` renders one row per *unmet* item (`icon + short label + Fix`); hide the button
      row once satisfied and collapse to a single green "Ready to launch" line when nothing is left.
      Never hide an unmet permission or autostart warning (decision-critical — progressive disclosure
      rule), only hide satisfied ones.
- [x] A3. Remove the top-bar subtitle duplication (`home_role_subtitle`); the card carries
      "{Role} Guide" and the single patch line. Check `HomeScreenInputsTest` which asserts
      `"Roam guide • Patch 9.9.9"` exists — update the assertion to the card title/line instead.
- [x] A4. Stabilise the sticky launch bar: append the current selection to the button context
      ("Ready — Roam · Initiator" when granted; "Finish setup" when not) so the bar states what
      will launch. Keep `home_launch_button` as the tag and keep `onLaunchWidget` wiring unchanged.
      The bar must not obscure a focused/selected element at any scroll position (WCAG 2.4.11 Focus
      Not Obscured, AA) and must accept the extra height at 200% text scaling (1.4.4) without
      covering the last item of the scroll column — add bottom content padding equal to the bar height.
- [x] A5. Add a success snackbar after launch via the shell's `SnackbarHostState` plus an inline
      state change ("Overlay is running"); snackbar has no action (auto-dismiss); do not move focus.

### Workstream B — Selection controls (biggest tap-count win)

- [x] B1. Replace the Position `AppExposedDropdown` with a single-select connected group of
      `ToggleButton`s (5 roles). Follow the official Compose connected-group sample: a `FlowRow`
      with `Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)` and per-index shapes
      from `ButtonGroupDefaults.connectedLeadingButtonShapes()` /
      `connectedMiddleButtonShapes()` / `connectedTrailingButtonShapes()`; each
      `ToggleButton(checked = …, onCheckedChange = …)` carries `Modifier.semantics { role =
      Role.RadioButton }`, and the container carries `Modifier.selectableGroup()`.
      Note the `ButtonGroup(...)` composable itself is the **standard** group (it animates width,
      takes `clickableItem`/`customItem`, and only it has a built-in `overflowIndicator`); the
      connected single-select pattern is the `FlowRow` + `ToggleButton` form, which wraps instead
      of overflowing. Do not mix color styles inside a connected group (M3 guidelines).
- [x] B2. Do the same for Playstyle. Verified counts from `app/src/main/assets/guides`: 5 types
      for exp, gold, jungle and mid; **6 for roam** — Roam exceeds the 5-item guidance that
      connected groups inherit from the segmented button they replace. So: connected `ToggleButton`
      row for roles with ≤5 types; for Roam (and any future >5 role) use a wrapping `FlowRow` of
      single-select `FilterChip`s (selected state shows the checkmark, 48dp touch target is applied
      by Compose). A wrapping `FilterChip` row for all roles is acceptable if localized labels run
      long — record the choice.
- [x] B3. Delete the `HEADER_ROLE_SELECTOR_STACK_BREAKPOINT` `BoxWithConstraints` stack hack in
      `HomeRoleSelectors`; `FlowRow` wraps on its own. Keep `HomeRoleSelectors` as the internal
      composable entry point so tests stay scoped.
- [x] B4. Update `HomeRoleSelectorsTest` (`selectorsStackOnNarrowWindows` / `selectorsStaySideBySideWhenThereIsRoom`)
      for the new layout — assert single-select semantics (selected role announced, one selected
      item) rather than top-alignment. Keep test tags `home_role_dropdown` → rename to
      `home_role_group`/`home_role_<role>` and update `AppRootClosedGateTest` (`home_role_dropdown`
      is asserted at line ~132).
- [x] B5. Confirm selected-state contrast in light and dark themes: a checked `ToggleButton` signals
      selection by fill + shape change (round pill → rounded square; no checkmark) — verify
      gold-on-ink and deep-gold-on-cream read as "selected" without relying on color alone (bold
      label, or the filled-tonal variant). Toggle button size default is 40dp tall; every button
      must still expose a ≥48×48dp touch target (M3: XS/S groups add inner padding — don't strip
      it).

### Workstream C — Briefing & loadout

- [x] C1. Collapse the four-badge metadata row (`PATCH`, `TYPES`, `STEPS`, `UPDATED`) into one
      `bodySmall` line under the card title. Move `TYPES`/`STEPS` counts into the playstyle group and
      game-plan section subtitles where they are contextual. Keep the stale-guide warning as an
      inline `Notice` row (warning icon + text + "Data status" link), not a badge.
- [x] C2. Merge the `"PERMISSION ON" / "SETUP NEEDED"` header badge into Workstream A's `SetupCard`
      (it duplicates the setup rows).
- [x] C3. WIN/AVOID: keep icon + bold label + text; remove the tinted `AppStatusBadge` container so
      color isn't used three ways for one line. Body text to `bodyMedium`.
- [x] C4. Recommended picks: convert the `Row(horizontalScroll)` to a `LazyRow` with a peek of the
      next chip (content padding so the second chip is partially visible) and a "See all (n)" affordance
      when `heroes.size > 3`. Remove per-chip border; keep `132dp`/`188dp` widths or move to fixed
      `widthIn(min=…)`. Keep `home_pick_<id>` tags and the `home_tier_api_source` link contract
      (`links.md §4` — the pointer appears only when a chip falls back to tier data).
- [x] C5. Loadout: render Blessing / Emblem / Spells / Core items as a two-column grid
      (`Row` of two `Column`s or `FlowRow`) instead of four stacked label/value blocks; use the
      bundled spell/item icons where a lookup exists in the snapshot, else text. Delete the inner
      loadout `Surface` — rely on spacing + an inset divider, or a single `surfaceContainerLow`
      panel with no border (one boundary level, not nested cards).

### Workstream D — Game plan & disclosure

- [x] D1. Give TLDR its own visual container (`primaryContainer` / gold-tinted surface, no border)
      so it reads as the "if you read one thing" summary; keep `home_guide_tldr` tag and the
      ≤3-bullet derivation unchanged (`guideTldrBullets`).
- [x] D2. Add a timeline affordance to phase accordions: a left rail with clock range or numbered
      phase marker, phase title (`titleSmall`), subtitle (`steps • time range`, e.g. "3 steps •
      0:00–0:40"). Subtitles are load-bearing: with every phase collapsed by default (see resolved
      question below), NN/g Mobile Accordions says the headers must carry enough real information to
      work as a mini-IA preview, so no generic labels. Distinct icon/tint per phase group if data
      allows (intro/early/mid/late). Do not auto-scroll an expanded accordion to the top of the
      viewport — keep the tapped header in place (NN/g).
- [x] D3. Animate disclosure with `AnimatedVisibility(enter = expandVertically() + fadeIn(), exit =
      shrinkVertically() + fadeOut())` inside `GuideAccordionCard` and `MechanicsCard` (keep
      `rememberSaveable` state keys; keep the `stateDescription` "Expanded/Collapsed" semantics and
      `home_guide_phase_<slug>_*` tags, which `GuideTimelineTest` asserts). Verify with the system
      animator duration scale at 0 (reduced motion): the content must still appear/disappear
      instantly (Compose honours the setting; confirm, don't assume).
- [x] D4. Rotate the chevron with `animateFloatAsState` alongside the expand so the two agree.
- [x] D5. Keep `GuideType.stepsByPhase()`, `guidePhaseSlug`, `guidePhaseSubtitle`, `guideTldrBullets`
      pure helpers and their tests untouched — the overhaul is presentation only.
- [x] D6. Mechanics card: same accordion primitive as phases; keep `home_mechanics_toggle`, the
      56dp header and the `rememberSaveable(guide.role)` key.

### Workstream E — "Neat and clean" system pass

- [x] E1. **Spacing rhythm:** replace `Space6` and `Space10` usages in Home with 4/8/12; keep 4
      (inside a text group), 8 (between controls), 12 (between rows in a card), 24 (between sections).
      Consider adding `Space20` only if a 24 step is too large somewhere; do not add new stops.
- [x] E2. **Margins:** Home content margin 16dp compact, 24dp at medium (600–839dp) and expanded
      (840dp+) — verified on M3 Breakpoints (compact 16dp; medium 24dp; expanded 24dp with a 24dp
      pane spacer). Matches `AppDimens.ScreenMarginWide` (24dp). The earlier 32dp figure came from
      the archived Material 2 layout page and is wrong for M3.
- [x] E3. **Card boundaries:** one boundary level only. Delete the `primary @35%` border on the plan
      card and the 3dp gradient strip (pick at most one decoration, ideally neither); use
      `outlineVariant` border or a `surfaceContainerLow`/`surfaceContainer` tonal split. Remove per-chip borders.
- [x] E4. **Type levels:** within a card use max three: `titleMedium` (card title) → `bodyMedium`
      (content) → `bodySmall` (support). Reduce `labelSmall` uppercase eyebrows to where a title
      doesn't already exist. Drop the card-title `primary` color (title in `onSurface`).
- [x] E5. **Gold = interactive:** reserve `primary` for buttons, selected states, links and the one
      eyebrow accent. Recolor non-interactive titles/blurbs to `onSurface`/`onSurfaceVariant`.
- [x] E6. **Emphasis:** at most one emphasis tactic per element (size OR color OR weight). Remove the
      double treatment on WIN/AVOID (done in C3) and on the patch badge.
- [x] E7. **Line length:** cap prose blocks at ~`640.dp` (`widthIn(max = 640.dp)`) inside the 960dp
      container; allow the header/grids to use the full container width.
- [x] E8. **Copy trimming:** shorten the three setup paragraphs to ≤5-word labels on Home; full
      sentences live on the setup screen. Ensure every literal currently hard-coded in
      `HomeSections.kt`/`HomeScreen.kt` moves to `strings.xml`:
      "PERMISSION ON", "SETUP NEEDED", "WIN", "AVOID", "RECOMMENDED PICKS", "RULES OF THUMB",
      "VISION", "DECISION", "AVOID", the overlay/battery/overlay-idle sentences, "Expand/Collapse
      mechanics" contentDescription, "Hide notes and rules", the phase subtitle's "step(s)",
      "TLDR" usage if not already localized. Keep existing string keys where tests reference them.
- [x] E9. **Empty state:** missing guide (`home_missing_guide`) becomes a proper `EmptyState` block
      (icon + what's missing + the overlay benefit list as 2–3 bullets), not a single sentence.
- [x] E10. **Text scaling:** remove `maxLines = 1` from the plan card title; allow 2 lines/ellipsis.
      Verify all new controls at fontScale 1.3–2.0 (button-group labels can wrap to 2 lines or switch
      to icon+label; chips must not clip).

### Workstream F — Adaptive / large screens

- [x] F1. ≥840dp (expanded): two-pane Home — left primary pane (PlanCard + briefing), right
      supporting pane (Game plan + Mechanics). Use `SupportingPaneScaffold` from
      `androidx.compose.material3.adaptive:adaptive` + `adaptive-layout` (BOM 2026.11.01 maps these
      to 1.3.0; add the dependency entries to `gradle/libs.versions.toml`) or a width-checked `Row`
      with `weight`s if adding the dependency is out of scope now; record the choice. On
      compact/medium keep a single column with supporting content below (the canonical
      supporting-pane behavior: secondary content goes below on compact/medium, beside on expanded).
- [x] F2. ≥600dp: margins 24dp (not 32dp — see E2); keep `MaxContentWidth` 960dp. Fixed pane width
      default per M3 expanded guidance is 360dp if a fixed-and-flexible split is chosen.
- [x] F3. Ensure the sticky launch bar stays pinned across both layouts and does not overlap the
      rail or the right pane.

### Workstream G — Accessibility & feedback

- [x] G1. Selection rows: `Modifier.selectableGroup()` on the container, `Role.RadioButton` per item,
      `selectable(selected = …)` semantics — TalkBack announces "2 of 5".
- [x] G2. Accordion rows: keep `stateDescription`; ensure the whole header is one focusable node with
      the chevron `contentDescription = null` (it is decorative once the row has state) or merged
      semantics — one announcement, not two.
- [x] G3. Touch targets: every new chip/button ≥48×48dp (Compose expands button-group/chip touch areas;
      verify with `minimumInteractiveComponentSize` where labels shrink). WCAG 2.5.8 Target Size
      (Minimum) AA only requires 24×24 CSS px — 48dp is the stricter Android target deliberately kept.
- [x] G4. Contrast: check `warning` text on `surfaceContainer` and `primary` text on selected chip in
      both light/dark; AA 4.5:1 body, 3:1 large text (1.4.3) and 3:1 for icons/borders/state graphics
      (1.4.11 Non-text Contrast).
- [x] G5. Haptics: replace `HapticFeedbackType.LongPress` on the launch tap (a long-press signal on
      a normal tap is semantically wrong). `HapticFeedbackType.Confirm` exists in Compose UI 1.8.0+
      and is the right signal for a successful launch; `ToggleOn`/`ToggleOff`/`SegmentTick` suit
      selection changes if a tick is wanted. Pair with the snackbar confirmation from A5 (announced
      politely, no focus move).
- [x] G6. TalkBack spot-check: setup rows announce action ("Fix, button"), selection group announces
      role + selected, accordions announce state, launch button announces label + any context line.
- [x] G7. Keep all existing test tags and update the ones renamed in B4 in tests only where the
      semantics intentionally changed; do not silently change tags that automated tests or docs
      (screens.md tag table) rely on without updating both.

### Workstream H — Tests & documentation

- [x] H1. Update `HomeRoleSelectorsTest` (semantics/selection assertions; narrow-width stacking test
      becomes wrap/overflow test or is removed with the breakpoint hack).
- [x] H2. Add tests: SetupCard hides satisfied rows / shows unmet rows; launch bar context line changes
      with `overlayGranted`; WIN/AVOID rows render without badge container (text assertions);
      TLDR card distinct; phase accordion expands with animation (state + body tag); missing-guide
      empty state renders.
- [x] H3. Update `HomeScreenInputsTest` assertion for the removed subtitle if A3 lands; keep the
      `home_tier_api_source` contract tests unchanged.
- [x] H4. `GuideTimelineTest` must keep passing unchanged (tags + expansion behavior preserved).
- [x] H5. Update `support/docs/main/screens.md` §3 to describe the new structure, tags, and the
      compact/expanded layout; update the test-tag table (line ~166) and any tag renames.
- [x] H6. Run the CI verification tasks — `./gradlew :app:testDebugUnitTest :app:lintDebug` (the
      exact `TASKS` in `.github/workflows/release.yml` line 312) — and confirm Compose
      previews/screenshots if present are updated; do not commit generated artifacts.

### Suggested landing order (slices, each independently shippable)

| Slice | Contents | Risk | Notes |
|---|---|---|---|
| 1 | Workstream E on the existing structure: spacing stops, one boundary level, gold=interactive, type levels, line-length cap, strings extraction, copy trim | Low | Pure visual/token pass; no behavior change; tests mostly unaffected except text assertions |
| 2 | Workstream A: SetupCard/PlanCard split, launch bar context, snackbar, empty state | Medium | Touches section composition and top-bar subtitle; update screens.md + HomeScreenInputsTest |
| 3 | Workstream C: badge collapse, WIN/AVOID simplification, picks LazyRow, loadout grid | Medium | Tag-preserving; check links.md §4 contract |
| 4 | Workstream B: connected ButtonGroup/single-select chips replacing dropdowns + selector tests | Medium-High | Semantics change; update AppRootClosedGateTest + HomeRoleSelectorsTest + docs tag table |
| 5 | Workstreams D+G: accordion animation + timeline rail, a11y semantics, haptics, snackbar polish | Medium | Keep GuideTimelineTest green |
| 6 | Workstream F: supporting-pane wide layout | Higher (dependency/layout) | Do last; decide adaptive dependency vs plain Row |

### Definition of done

- [x] Home answers "set up? → plan? → launch" in that visual order; no single card contains setup
      state and guide content together; satisfied setup rows are gone; unmet ones remain visible.
- [x] Role/playstyle are single-tap selectable with visible selected state and radio semantics.
- [x] ≤1 card boundary level per content group; no nested surfaces; gold used only for interaction.
- [x] ≤3 type sizes and ≤3 contrast levels inside any one card; prose capped at ~60 chars wide.
- [x] All Home literals are in `strings.xml`; no hard-coded English remains in HomeSections/HomeScreen.
- [x] Accordions animate; state keys and tags preserved; `GuideTimelineTest` passes.
- [x] Launch has inline + snackbar feedback; haptics corrected; TalkBack announces selection/state.
- [x] 840dp+ shows two-pane Home; 600dp+ uses widened margins.
- [x] `screens.md` §3 + tag table updated; new tests cover setup-card visibility, launch-bar context,
      selection semantics, empty state; unit tests pass.
- [x] Manual check at fontScale 1.0/1.5/2.0 and light/dark, plus a blur test: only the plan block and
      Launch button remain prominent.

### Open questions for the owner

- [x] **Resolved (2026-12-16, NN/g Mobile Accordions):** keep **all phases collapsed by default**.
      NN/g frames accordions as a mini-IA that lets users see the structure before committing; an
      all-collapsed start is defensible when the headers are informative. Applied as: D2 headers carry
      real subtitles ("3 steps • 0:00–0:40"), D1's TLDR card gives the big-picture answer with no tap,
      no auto-scroll of an expanded accordion, bodies kept short.
- [x] Should connected `ButtonGroup` be used for Position/Playstyle, or single-select `FilterChip`s
      (chips wrap to multiple rows, which may suit long localized playstyle labels better)?
      **Resolved:** the wrapping single-select chip group, for both selectors (`HomeChoiceGroup`).
- [x] Wide layout: add `androidx.compose.material3.adaptive` (`SupportingPaneScaffold`) or keep a
      lightweight `Row` with width checks? (Adds a dependency vs. a ~40-line composable.)
      **Resolved:** the width-checked `Row` — no new dependency.
- [x] Keep the `PERMISSION ON`/`SETUP NEEDED` string keys for any tests/docs, or retire them with
      the badge? **Resolved:** retired with the badge (they were literals, not keys); no test or doc
      referenced them.
