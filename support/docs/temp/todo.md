# Android Release Build #148: todo and change record

**Date:** 2026-12-04
**Branch recorded in the original canvas:** `arena/fe7ea955-repo-001`
**Base (stable):** commit `466dc0c`, built as Android Release Build #148 (run `47097573479`, passed 2026-12-03). Its `release-apk-and-aab` artifact is still downloadable.
**Revert commit:** `0f2ecd5`. Its tree is identical to `466dc0c`'s tree, except for one file (see *The exception*).
**Head before the revert:** `b79b574` (checkpoint 4).

The first section is **live open work** (the part of the 2026-12-12 review that is not done yet); everything after it is a proposal, not a record of implemented features, and the later sections preserve the original change canvas and historical verification notes. For current product and architecture documentation, see [`../main/`](../main/).

## Open work — the live items in this file (2026-12-15)

The 2026-12-12 review register (`temp.rep.1212.md`) was retired on 2026-12-15. Everything it listed as
resolved is recorded by commit in the timeline of [`history.md`](history.md); its two normative
records moved into that file's consolidated archive
([`#archive-private-dataset-contract`](history.md#archive-private-dataset-contract) and
[`#archive-release-publisher-pin-audit`](history.md#archive-release-publisher-pin-audit)); and what was
**still open** is below. That is the only part of the register that was still actionable, and it is
the list a release should work through.

**Closed before the register was retired — 28 of its 30 findings:** all of P2, P3 and P4, plus P1.01
(`6808133`: session restore off the main thread), P1.02 (`40f917c`: a workflow input is passed as an
environment variable, never interpolated into `run:`) and P1.05 (`539c731`, PR #127: the public dataset
mirror is retired and guarded against reintroduction).

**Status — 2 findings and 1 operational item:**

| Id | What | Gates |
|---|---|---|
| **P1.03** | Test-phase signup approves every new account | any broad external onboarding |
| **P1.04** | Bundled dataset bytes are extractable without approval | conditional on the confidentiality decision |
| O.2 | Test cleanup completed; unattended retention is not enabled | enabling recurring cleanup |

### P1.03 — Test-phase signup policy grants approval to every new account

**Priority:** P1 · access control (release gate) · **open.**

**Evidence.** Signup and email/password auth are enabled with `mailer_autoconfirm=true`, and
`support/supabase/migrations/20261212000200_dataset_signup_approval_trigger.sql` inserts `approved`
for every new `auth.users` row. The trigger keeps three properties worth not losing when it is
replaced: it fires on `INSERT` only (so a sign-in or a metadata edit can never re-approve an
account), it is `ON CONFLICT DO NOTHING` (so an explicit `revoked` row always wins), and it is
`SECURITY DEFINER` with `EXECUTE` granted to nobody but its owner and `service_role`.

**Impact.** While this is live, anyone who can create an account is authorised to the private
delivery API, and with auto-confirmation on, `email_confirmed_at` is not evidence that an address
belongs to the person using it. The client says so plainly (`access_test_phase_notice`), which is
what makes it a documented test phase rather than drift — but it must not survive into a release.

**To close it:**

- [ ] add a migration that drops the `dataset_on_signup_approval` trigger and function, so a new
      account has no approval row and therefore no access;
- [ ] turn `mailer_autoconfirm` off, and decide whether signup stays open at all;
- [ ] write down the trusted approval and revocation process (who approves, on what evidence, how a
      revocation is issued and how quickly it takes effect);
- [ ] set the production `site_url` and the `mlbbplus://auth/reset` allow-list entry
      ([`../main/setup.md` §7](../main/setup.md#7-accounts-recovery-confirmation-and-deletion));
- [ ] verify the deployed trigger and Auth settings against the migration list, and only then remove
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

### O.2 — Storage retention — one-off test cleanup completed; recurring cleanup open

On 2026-12-15 the live inventory still contained 749 objects in 14 generation prefixes. The active
pointer at epoch 9 named three complete committed generations (75 objects each); six other complete
prefixes correspond to retired rows (450 objects); five prefixes have no generation row (one has 62
objects and four have 3 each, 74 objects total). All observed objects were last updated on 2026-12-12.
These observations are a snapshot, not a deletion list: a new publisher or rollback may race it.

A read-only snapshot query (`support/supabase/queries/dataset_retention_inventory.sql`) and a
fail-closed offline review tool now classify retained, recent, retired and orphan prefixes:

```bash
DATASET_INVENTORY_JSON=inventory.json python3 -m support.scripts.delivery.dataset_retention_plan
```

The review threshold is seven days after the newest object update; it is **not** a deletion grace
guarantee or proof of retirement time. The live query was verified on 2026-12-15; all non-retained
prefixes were younger than seven days. The tool never deletes or authorizes deletion.

At the owner's request, a **one-off test cleanup** ran via GitHub Actions run 49609480619 on
2026-12-15. It explicitly targeted the 11 non-retained prefixes, rechecked the pointer, state and
24-hour quiet window before each deletion, and used the Storage API. The job completed successfully.
A subsequent independent database inventory found **225 objects in exactly three prefixes** — the
active generation and its two retained predecessors — with the pointer unchanged at epoch 9.
Compared with the preceding 749-object snapshot, 524 objects were removed. Generation and audit
rows were retained. The one-off command is `support/operations/test_storage_cleanup.py`; the
manual `cleanup-test` workflow input requires explicit generation IDs and is not scheduled.

An age cutoff alone is not a safe in-flight lease: staging writes objects before creating its
database row, and an abnormally long paused publisher can still race cleanup of an orphan. The
owner accepted that risk for the one-off test. **Recurring cleanup is not yet enabled.**

A proposed recurring implementation is on the feature branch, not deployed. A fresh inventory at
2026-12-15 18:18 UTC still showed the same three 75-object retained prefixes at epoch 9, and no
other dataset prefixes. It is a snapshot, not permission to delete.

The proposed daily job (`.github/workflows/supabase.yml`, 04:21 UTC) only acts on
registered generations. It never automatically deletes staged, rejected, or unregistered prefixes;
these require a separate operator-reviewed recovery/cleanup procedure. For a committed generation
older than seven days and outside the active pointer and both predecessors, an RPC locks the same
rows in the same order as activation and changes it to retired. Seven days after retirement, the
job claims it again and deletes only its validated objects through the Storage API, confirms the
prefix is empty, and records completion. Rows already retired at migration receive a fresh seven
days. The one-day object quiet-window check also remains in force. A generation becomes
non-activatable immediately on retirement. A publisher paused over seven days after commit can
therefore fail closed; recover by publishing a fresh generation, not by changing retired rows back
to committed. Partially failed Storage deletion is retried on the next run. Audit rows remain.

This assumes all publishers follow the existing commit-after-verification contract and do not
write to a generation after commit; service-role clients can bypass application protocols. Separate
PostgreSQL integration tests exercise both orders of activation versus retirement; still review
permissions and rollout before trusting unattended deletion. Apply the database migration and verify
it before enabling the workflow. GitHub scheduled workflows run only from the default branch, and
environment review rules can prevent unattended execution: merging and a successfully completed
scheduled run must be verified before marking O.2 enabled. Monitor failed/pending jobs and Storage
inventory; unregistered or staged prefixes may accumulate and need manual investigation. Never
delete `storage.objects` rows directly.

---

## UX canvas — the 2026-12-15 recording review

**Source:** an outside UI/UX review of two screen recordings (a ~5-minute walkthrough and a ~1-minute
login focus), scored UI 6.6 / UX 6.1 / overall 6.4. **Scope taken:** the seven defects the review gets
right (`Phase 1`) plus the structural work on Home, the detail headers, the Knowledge Base and Settings
(`Phase 2`). Compare, Save/Copy, Recent/Favorites, motion and screenshot tests are deferred, not
rejected. The closed-auth-flow ruling below is implemented (PR #155, merged 2026-12-15); the rest of this canvas is the plan the next PRs implement.

**How to read it.** A recording is not a measurement. Every claim below was checked against source and
is marked **confirmed** (the code behaves as described), **partly** (the instinct is right, the
description is not) or **refuted** (do not spend a PR). Sizes and contrast ratios are quoted from
`Color.kt`, `Type.kt` and `Dimens.kt`, not from the video.

### The "redesign" the review asks for is already in the repository

Its "New Design System" chapter is, almost line for line, the system already in the repository: ink
navy `#0B0E14` with gold `#FFD45A` and the WCAG ratios written into the file (body ≈ 15:1, secondary
≈ 8:1); a sans scale at 16/24 and 14/20 with nothing below 11sp for meaningful text; 16dp page padding,
12dp card gap, 16dp card radius, 48dp minimum touch target. `Type.kt` says what the review says. So
there is **no new palette, typeface or spacing scale** in this plan — the failures are (a) components
that opt out of the tokens locally and (b) structure, which no token can fix.

The one number worth stealing from the review is its task test, not its score: *find Masha's EXP build
in under 20 seconds*. That is measurable, and it is what Phase 2 exists to move.

### Rulings taken with the owner (2026-12-15)

**The auth flow becomes closed.** Today the sign-in screen renders inside `HomeRoute` and the shell
offers the two SAFE tabs, so a locked device sees Home and Settings in its chrome; that is a documented
design (`AccessGate.kt`, contract §8.3), and it is the "2 tabs versus 5 tabs" and "bottom bar on auth"
observation in the review. It changes: `AppRoot` composes `AppShell` only when the state permits
protected content, so a locked app has no tabs, no rail and no snackbar host, and the gate is the whole
screen. `AppShell`'s `canShowProtectedTabs` goes away with it. **Status: implemented** (PR #155) — `AppRoot` composes the shell only when access permits protected content, `canShowProtectedTabs` and `visibleWhileLocked()` are gone, and the gate carries the delete-account card and the "Need help?" line described below.

What has to move, because Settings stops being reachable while locked:

| Surface | Who needed it | Where it goes |
|---|---|---|
| Delete account | a signed-in but never-approved or denied user, who has no other way to delete | an account sheet on the gate, reusing the confirm/cancel flow and `AccountSectionTest` |
| Help & support (`settings_support_*`) | someone who cannot sign in at all | one "Need help?" line on the gate |

Accepted cost, to be written down rather than glossed: a hard-stale session (60s) now returns to the
gate and **discards the navigation back stack**, so re-approval lands on Home rather than the open
screen. Sign-out already lives on the gate (`access_sign_out`). `AppShellLockTest` and
`AccessGatingTest.theChromeOffersOnlySafeTabsWhileLocked` pin the opposite rule and are rewritten; the
per-route protection assertions are unaffected and keep passing.

**The "powered by Supabase" footer stays — removal rejected (owner ruling, 2026-12-15).** An earlier
ruling the same day reversed the standing instruction and ordered the footer removed; the owner has
since reversed that reversal. The footer is kept exactly as it is and the removal proposal is
**rejected**: do not delete `PoweredByFooter`, `SupabaseGreen`, the `AppIcons.Bolt` use or
`R.string.access_powered_by`, and no `screens.md` removal note is owed — `screens.md` already
documents the footer as present. (The fact that the backend is Supabase remains documented in
`readme.md`, `setup.md` and `links.md` regardless.)

**Housekeeping in the same pass — done (2026-12-15):** `Type.kt` cited `support/docs/main/ux-redesign.md`
§2 and §4 — a document that exists nowhere in this repository's history. Both comments are retargeted
to documents that exist: the overlay-monospace note to `MLBBPlusTheme.kt` and `screens.md` §9, the
11sp-minimum note to `screens.md` §10.

### Phase 1 — the seven confirmed defects

| # | Defect, as the code has it | Fix | Where |
|---|---|---|---|
| 1 | Detail tabs scroll away: `PrimaryTabRow` sits inside the scrolling column, and there is no `stickyHeader` anywhere in the UI | convert both detail bodies to `LazyColumn` and pin the tab row with `stickyHeader`; the tab index is already `rememberSaveable` — **verified on device 2026-12-15** (timed task *find Masha's EXP build* re-recorded) | `HeroDetailScreen.kt:206`, `ItemDetailScreen.kt:196` |
| 2 | Tab labels cut mid-word: fixed 4-tab row at ~82dp/tab, `Build Path` and `Hero Links` need ~70dp at 14sp minus 32dp of padding, `maxLines = 1` | shorten the two long labels (`Build`, `Synergy`), keep `maxLines = 1` with an explicit ellipsis, and move to a scrollable tab row the moment a fifth tab appears | `strings.xml:55,57`, both detail screens |
| 3 | 4-column grid truncating names: `Adaptive(72.dp)` yields 4 columns at 360dp, tiles are 76dp with a 12sp single-line name and an 11sp win rate | `Adaptive(104.dp)` (3 columns), name at `maxLines = 2`, keep the 11sp number; same change for items | `HeroesScreen.kt:419`, `ItemsScreen.kt:370`, `HeroesListSections.kt:200-240` |
| 4 | The test-phase notice is the smallest text on the lock screen: `labelSmall`, tracked, `onSurfaceVariant` — and it is the disclosure that signup proves nothing about identity | `bodyMedium` on `onSurface` with the warning icon; same tag, so the existing test still finds it | `AccessGateScreen.kt:687` |
| 5 | Two signals during an access check: the status card offers Retry for every phase that is not APPROVED (CHECKING included) while a second card shows a spinner | Retry only for DENIED and UNAVAILABLE; drop the separate working card, since the submit button already renders its own spinner | `AccessGateScreen.kt:246-256,502` |
| 6 | Delete account wears the gold primary: the component set has no destructive variant, so the action that cannot be undone looks like the one that updates datasets | new destructive button (red outline or red label, never a gold fill, per the one-primary rule), keep the existing two-step confirm | `SettingsSections.kt:475`, `AppComponents.kt` |
| 7 | The login form does not follow the keyboard: the screen scrolls, but with `enableEdgeToEdge()` and `adjustResize` nothing pads for the IME or brings the focused field into view, which is what the reported ghost and clip look like | `imePadding()` on the scroll container plus a bring-into-view request on the focused field — **verified on a device 2026-12-15** (this one cannot be proven in Robolectric) | `AccessGateScreen.kt:164-178` |

**Status: implemented and verified (2026-12-15)** — all seven fixes above, with the CHECKING-retry
access test rewritten, a short-tab-labels test, and a destructive-button semantics test. The two
device-only proofs passed on-device the same day: #1's sticky tabs (including the timed re-recording
of *find Masha's EXP build*) and #7's keyboard behavior, which cannot be proven in Robolectric.

### Phase 2 — structure, in two PRs

**Home and the detail headers.** The role guide becomes accordions by phase (Early, Mid, Teamfight,
Warding, Mistakes) with a three-bullet TLDR on top. The copy needs no authoring: `GuideTimelineStep`
already carries `phase`, `checklist`, `vision`, `dont` and `decision`, and `GuideNote`/`MechanicsCard`
carry the rules of thumb, so the TLDR is a selection over fields that exist. Hero and item detail get a
summary card above the tabs — portrait, name, role/lane, then win/pick/ban as three large numbers — and
a TLDR that is derived from skill priority and the measured rates rather than written by hand. The
selectors stay as they are: they are popup menus, so the "expands inline and pushes the page" note is a
video artifact.

**The Knowledge Base, Settings and patch notes.** Articles get the same accordion treatment, and their
tables stop being 130dp columns in a horizontal scroll — below 600dp they become stacked step cards,
reusing the wide/narrow split the screen already has. Settings grows an **Advanced** disclosure that
shelters the download log and the integrity detail, so the player-facing view keeps the plain-language
cards it already has. Patch notes get a full-width 48dp expand row; scroll restoration is verified on a
device before anything is changed for it, because `rememberScrollState` is saveable and may already
survive.

**Status: implemented (2026-12-15)** — both halves above, as grouped commits in one PR: Home's
GAME PLAN phase accordions under a derived TLDR; hero/item summary rows (large win/pick/ban numbers
for heroes; build-derived win rate, build count and price for items, which carry no pick/ban) and
derived Overview TLDRs; Knowledge Base section accordions with the reference table stacking below
600 dp pane width; Settings' Advanced disclosure sheltering the download log and the integrity
detail (the security summary card and its build-finding warning stay always visible); and patch-note
48 dp expand rows, expanded by default with navigation on the inspect chip. Scroll restoration was
left exactly as the saveable `rememberScrollState` — proving it (and the subjective timed task)
still needs a device.

### Phase 3 — Settings overhaul: list, subscreens, separate account, guided permissions

Owner review 2026-12-15: "I messed up the settings screen presentation." Research against the
AOSP settings guidelines, the Material settings pattern and NN/g progressive disclosure found the
bones right (grouping, status subtitles, two-level disclosure) but the presentation model wrong:
a stack of collapsible cards containing cards, mixing four jobs (preferences, permission health,
dataset/account admin, diagnostics) on one screen, with no identity block and sign-out visible
only inside the not-approved locked card. Owner decisions, via the option questions (split /
subscreens / separate account / guided setup with status-row fallback):

- **Split:** Settings holds preferences and live status only; admin depth lives behind labeled
  subscreens (Datasets, Setup & diagnostics), never as cards in the list.
- **Subscreens:** list rows (title + current-value summary, chevron) push detail destinations —
  the Phase 2 Advanced disclosure dissolved into its tenants' natural homes (download log →
  Datasets, integrity detail → Security). `CollapsibleSettingsCard` deleted.
- **Account destination:** identity block (phase + locked notice + sign out — fixes the
  approved-user sign-out gap), delete-account danger zone at the foot, reachable signed-in
  regardless of approval; signed-out/missing state fails closed to the locked card.
- **Permissions (option C + A fallback):** guided setup screen walks overlay → autostart →
  background start, pushed from Home's Enable Widget when the overlay permission is missing
  (moment of intent) and from the permanent status rows in Setup & diagnostics. The checks gate
  only the floating-guide path, never the whole app.
- **Security invariants (non-negotiable):** the dataset gate still fails closed at list and
  subscreen; "permissions granted" never implies "account approved"; diagnostics copy still
  cannot reach the session token or account identity; the security verdict + build-finding
  warning stay visible (list-row summary, then the subscreen card header).

**Status: implemented (2026-12-15)** — production, tests and docs in this PR; Python suite green
locally (signature/shape pins re-pointed to the moved diagnostics card, hardcoded-copy baseline
82 → 75). Still owed on a device: the guided-setup walk end to end (Enable Widget without
permission → grant in system settings → return → launch) and the approved-account sign-out
round trip.

### Claims that were checked and refuted

| Claim | What the code says |
|---|---|
| Body copy is 11–12sp pixel type | sans at 16/24 and 14/20 with measured contrast; no custom font is bundled. The small text is confined to `bodySmall`/`labelSmall` in specific components, and Phase 1 fixes the one place where it carries a disclosure |
| Search scrolls away on the explorers | search and chips sit in a fixed column above the scrolling grid (`HeroesScreen.kt:186-225`) |
| Dropdowns expand inline and push the page | `ExposedDropdownMenuBox` popup (`AppComponents.kt:382`) |
| There is no list view | toggle exists, default is GRID (`HeroesScreen.kt:98`) |
| Delete account has no confirmation | two-step inline confirm (`SettingsSections.kt:459-473`); only its styling is wrong |
| BUFF/NERF rely on colour alone | `AppStatusBadge` carries a text label and a leading icon by design |

**Partly true, and handled above rather than dismissed:** "Sign in and Create account compete" (both
are full-width and stacked; the destructive/secondary hierarchy work covers it); "the eye toggle is
small" (the target is a 48dp `IconButton`, the glyph is 18dp — a glyph problem, not a target problem);
"Forgot password hierarchy is inverted" (Back is already a text button; the real defect is the grey
disabled primary with no hint, fixed by an inline hint in Phase 1's form pass).

### Not in this batch

Compare heroes, Save/Copy build, Recent/Favorites, Demo Mode, haptics and motion, and screenshot tests.
Each is a feature or a new subsystem — persisted user state, or a visual-regression harness — rather
than a fix, and Compare's value depends on the grid being scannable first. Demo Mode is the strongest of
them.

### How each PR is proven

No screenshot harness exists, so "it looks right" cannot be asserted in CI; every claim in this canvas
is either an arithmetic fact about the layout or something a Robolectric test can pin. The proof per PR
is: existing compose tests still pass (31 files), one new test per defect where a test can exist
(`AppShellLockTest` and the gate tests rewritten for the closed flow, a tab-label test over the new
short-form function, an access-state test asserting Retry is absent while CHECKING, a destructive-button
semantics test), `screens.md` updated in the same PR, and the subjective half verified by recording the
task test again — *find Masha's EXP build*, timed.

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

---

## Status at the 2026-12-04 review

- The current build is the new stable baseline; the old `#148` versus `61416f4` device comparison is superseded. The user reports the current build no longer crashes.
- The boot-start receiver and setting are implemented in this checkout; the exact behavior-spec §10.1 checklist item cannot be identified because that spec is not present in the tracked docs.

## Change record

At the time of the original canvas, the current working tree was `#148`, plus the `extract.yml` exception described below. Parts A and B were not in that working tree; they are the changes that had been reverted and were recorded for possible re-application. This record was generated from git diffs, not written from memory.

### How to reproduce the change lists

```text
git diff --shortstat 0f2ecd5 61416f4     # A: changes that came from main
git diff --shortstat 61416f4 b79b574     # B: changes made on that branch
git diff --name-status 0f2ecd5 b79b574   # A + B together
```

`466dc0c` is not in this clone's history. Its parent is not reachable from `main` either, so `main` was rewritten or the commit was dropped. The tree at `466dc0c` was fetched from the GitHub tarball endpoint, and `0f2ecd5` contains that tree.

### The exception: `extract.yml`

Restored from `b79b574`, not from `#148`. The `#148` copy triggers on `push` for `*.zip` and `*.tar.gz` and pushes its result to `main`, which deletes the checkout. The user asked for that trigger to be removed. The file is `workflow_dispatch` only and refuses to run on `main`.

Everything else in the tree matches `466dc0c`. The check was: the file list is identical, and every file in `466dc0c` matches byte for byte except `extract.yml`.

### Part A: changes that came from `main` (`466dc0c` → `61416f4`)

Shortstat: 125 files, +9479 / −9563.

| Area | Change |
|---|---|
| Voice Guide | Removed. The `tts/` package (9 files), `VoiceGuideSection.kt`, `ic_voice_stop.xml`, `tts-models.json` and `TtsTextNormalizerTest` / `VoiceGuideManagerTest` / `VoicePackUnpackerTest` are gone (`ff84ebe`). `FloatingGuide` and `WidgetLayout` lost the voice parameters. |
| Game-data updates | Added: `GameDataAssets`, `GameDataFiles`, `GameDataOverlay`, `GameDataSource`, `GameDataStatus`, `GameDataUpdateSettings`, `GameDataUpdateWorker`, `GameDataUpdater`, `GameDataValidator`, `GameDataVersion`, `GameDataCredits`, `GameDataUpdateSection`, and `GameDataUpdateTest`. |
| Diagnostics | Added: `AppLogger`, `MLBBPlusApplication`, `DiagnosticsActivity`, `DiagnosticsScreen`, `ic_logs_launcher_foreground`, `ic_launcher_logs`, `file_paths.xml`. The manifest gets the Diagnostics launcher entry and the FileProvider. |
| Overlay crash fix | `LaneRing.kt` returns early when the angle count differs from the label length. Crash-review finding 1. **Not in `#148`.** |
| Launch path | `MainActivity`, `WidgetBootReceiver`, `WidgetOverlayService`, `BackgroundStartSettings`, `AppViewModel`. |
| CI | `agent.yml` removed. `ci.yml`, `refresh.yml`, `update-hero-rates.yml`, `detekt.yml`, `.editorconfig` and `scripts/refresh*` added. `release.yml` and `extract.yml` modified. |
| Data | `heroes.json` modified (hero rates refresh). Scripts for the refresh pipeline added (`refresh_plan.py`, `requirements.txt`, Rone fixture, `test_refresh.py`). |
| Docs | `docs/skills/*` removed. `support/docs/main/*` modified. `support/docs/temp/*`: `canvas-12022026`, `launch-crash-review`, `review-2026-12-03` added. |
| Build | `app/build.gradle.kts`, `proguard-rules.pro`, `libs.versions.toml`, `AndroidManifest.xml`, `strings.xml`, `data_extraction_rules.xml`. |

### Part B: changes on that branch (`61416f4` → `b79b574`)

Shortstat: 15 files, +787 / −83. Commits, oldest first:

| Commit | Change | Files |
|---|---|---|
| `7185689` | Rebuild canvas (survey and plan) | `support/docs/temp/rebuild-canvas-2026-12-04.md`, `support/docs/temp/readme.md` |
| `a0589aa` | `extract.yml` is manual-only and refuses `main` | `.github/workflows/extract.yml` |
| `eafa966` | Expected behaviour and UI/UX spec from source | `support/docs/temp/behavior-spec-2026-12-04.md` |
| `08566ef` | Index the behaviour spec | `support/docs/temp/readme.md` |
| `7978269` | **Checkpoint 1: launch path.** `LaunchPolicy.kt` (new, pure rules); `LaunchPolicyTest`; `MainActivity` uses the policy and catches a refused background start; `WidgetOverlayService` refuses to run without "Display over other apps"; `WidgetBootReceiver` uses the policy; `MLBBPlusApplication` survives an `AppLogger` failure | 6 files |
| `ee192d0` | **Checkpoint 2: atomic game-data publish.** `GameData` keeps the catalogue as one immutable `Catalogue`. `prepare()` reads off the main thread. `publish()` writes once and posts to the main looper when called off it. `MainActivity` reads on `IO` and publishes on main. `CatalogueSnapshotTest`. The overlay service keeps its load order on purpose (spec §13 row 8). | 3 files |
| `6aaf074` | **Checkpoint 3: docs corrections.** 11 broken relative links in `docs/main` become labelled text. `structure.md` tree and CI names corrected. The "no test suite" claim is removed. | 4 files |
| `b79b574` | **Checkpoint 4: scaffolding check.** Canvas records Phase 3: 30 text files rewritten and diffed, zero differences. Phase 4 not started. | 1 file |

### Verification status at the time of the original canvas

| Commit | CI | Release build | Device |
|---|---|---|---|
| `466dc0c` (#148) | Release only; passed 2026-12-03 | run `47097573479`, passed | The user reports it worked |
| `61416f4` (main) | Not checked here | run `47321426892`, passed | The user's current install crashes. The build it came from is not confirmed |
| `b79b574` | run `47315548621`, passed | run `47315548730`, passed | Not tested |

No change on that branch had run on a device. CI proved the code compiled, linted and passed unit tests on the CI image. It did not prove the app started.


---

## Consolidation index — 2026-12-12

The following proposals and runbooks retain their original requirements and unresolved decisions. They do not authorize deployment or release execution. The runner YAML is a historical, unapproved blueprint; current source publication is removed and the distributed version-code baseline is still unverified.

- [private-dataset-delivery-plan.md](#archive-private-dataset-delivery-plan)
- [private-dataset-implementation-spec.md](#archive-private-dataset-implementation-spec)
- [repo-runner-build-implementation.md](#archive-repo-runner-build-implementation)


<a id="archive-private-dataset-delivery-plan"></a>
## Consolidated record: `private-dataset-delivery-plan.md`

> Preserved from `private-dataset-delivery-plan.md` during the documentation consolidation on 2026-12-12.
> This is a reference record, not new verification or approval. Original status statements,
> line-number citations and proposed workflows describe their original point in time.

<a id="archive-private-dataset-delivery-plan-private-dataset-delivery-and-online-access-refactoring-plan"></a>
### Private dataset delivery and online access: refactoring plan

**Status: implementation authorized, with phased test gates.** The user is currently the sole tester and is not releasing the app yet. Test the backend and publisher with non-sensitive data before real-data activation; no public release until the temporary approval policy is replaced and reviewed.

<a id="archive-private-dataset-delivery-plan-1-objectives-and-decisions"></a>
#### 1. Objectives and decisions

<a id="archive-private-dataset-delivery-plan-confirmed-choices"></a>
##### Confirmed choices

- Use **email and password** sign-in.
- Make **all future datasets private**, using the existing private Supabase bucket `default`; do not create a separate bucket by default.
- When offline, signed out, not approved or unable to verify access, permit only **Home and Settings**. Protect Heroes, Items, their detail screens and other dataset-dependent features. The floating widget must not run without a signed-in, approved user and online verification.
- For the **temporary test phase only**, allow email/password signup without a verification link and automatically approve new accounts. Anyone able to sign up can obtain access, and an unverified email does not prove identity; revoking one account cannot prevent a new signup. Replace and security-review this rule before public release.
- For each new protected download request, verify the user's current server-side approval. Fail closed if verification is unavailable.
- Stop public distribution of protected datasets and remove current public copies where possible. A repository being obscure is not an access control: public URLs, Git history, caches, clones and old APKs may expose copies even if discovery seems unlikely. Do not presume an actual leak occurred.
- Retain the current dataset generation plus **two previous generations** server-side, subject to the safe deletion and rollback rules below.
- Preserve and review the existing security hardening, including signer/package checks, native sentinel and release hardening; do not mistake client-side hardening for server authorization.

<a id="archive-private-dataset-delivery-plan-clarifications-and-unresolved-decisions--implementation-blockers"></a>
##### Clarifications and unresolved decisions — implementation blockers

1. **Post-test approval rule:** open signup and automatic approval with no email verification are explicitly authorized only for testing. A rule based on a trusted source must replace this before public release; specify who changes it, verification, abuse protection, revocation precedence, reapproval and audit trail. In the temporary setup a revoked person can sign up with another account; do not claim otherwise.
2. **Verification freshness:** recheck every 60 seconds while protected screens or the widget are open. Lock promptly when verification fails or becomes stale; background scheduling and network delays can make observed timing longer. Define a bounded request timeout and monotonic freshness enforcement in the detailed design.
3. **Deletion of local data:** on explicit server-confirmed revocation, lock and best-effort delete the app-owned downloaded dataset and related caches. Never erase data merely because a network request times out. Existing copies and bundled APK assets cannot be recalled.
4. **Home and Settings content:** while locked show only non-dataset information, sign-in, access status and settings. Inventory all dataset-derived content and navigation callbacks on these screens; Home currently receives guides, hero and patch data. No protected data or links to protected details should leak through the allowed screens.
5. **Source/bundled data and public removal:** decide whether any bootstrap assets are safe and non-sensitive, which release and historical paths need cleanup, and whether repository/history rewriting is justified. Avoid rewriting public history, deleting releases, changing visibility, or removing unrelated APKs without a reviewed inventory and explicit approval. Existing data already copied cannot be recalled.
6. **Generation retention vs in-flight users:** define a minimum grace period and disk/egress budget so a newly pinned generation isn't removed while an allowed update is running. Two previous generations is the steady-state target; temporary extra generations may be retained to satisfy that grace period.
7. **Play Integrity:** decide later whether distribution and threat model justify server-verified Play Integrity; it is currently deferred. Specify enforcement vs reporting, eligible distribution, service credentials, recovery and false-positive handling before enabling it.

<a id="archive-private-dataset-delivery-plan-2-threat-model-and-boundaries"></a>
#### 2. Threat model and boundaries

Protect against unauthenticated/unapproved requests and accidental public distribution; make basic app repackaging harder while respecting legitimate test devices. The backend—not an app UI flag, local root check, client-supplied user ID, URL obscurity, or user-editable profile metadata—is the authority for access to new downloads.

An approved or compromised device can copy data, patched clients can bypass UI checks, and a previously issued/cached response or already-started request may outlive revocation. `no-store`, app-private storage, R8, signer checks and Play Integrity are risk reductions, not digital-rights guarantees. Network failures must not be represented as proof of revocation.

The Supabase test has demonstrated a cached direct Storage response remaining accessible after revocation. A separate Edge Function proof of concept passed approved/unapproved/unsigned-in and same-session revocation workflow checks; exact timing and older cached URLs were not proven because detailed workflow logs were unavailable to the agent. Treat those results as evidence for the design, not a production security certification.

<a id="archive-private-dataset-delivery-plan-3-current-system-and-preservation-requirements"></a>
#### 3. Current system and preservation requirements

- `DatasetStore.allPaths` owns the app's expected file set. `DatasetUpdater` resolves the public CDN branch to an immutable commit, downloads files using two public mirrors, enforces the 8 MiB/file limit, and hands the complete set to validation and installation. It currently follows redirects automatically.
- `DatasetStore` performs JSON/schema and cross-reference checks, compares dates where present, stages a generation, switches an active pointer and keeps the prior generation on failure. Preserve these guarantees and improve explicit version/rollback checks rather than assuming date comparison alone is a complete anti-rollback mechanism.
- The release workflow can sync JSON into the public `repo.cdn`; APK/release mirroring is a separate path. Distinguish dataset publishing from public APK distribution so changes do not accidentally remove or expose unrelated release artifacts.
- The current app is designed for offline data, and existing Home, navigation and overlay paths may load bundled or installed data without authorization. Inventory them all before design changes.
- `supabase/functions/dataset-test-download` serves only `default/test.txt`. It is a test, not a production generalized file endpoint. Direct test-file Storage policy was removed; existing cached direct responses are a separate risk.

<a id="archive-private-dataset-delivery-plan-4-proposed-architecture"></a>
#### 4. Proposed architecture

<a id="archive-private-dataset-delivery-plan-41-trust-boundaries"></a>
##### 4.1 Trust boundaries

1. **Android client:** untrusted by the server. Holds the user's session, verifies online status for UI behavior, and requests protected manifest/files using the user access token. Never embeds a service-role key, publishing credential, or database admin secret.
2. **Supabase Auth:** authenticates users and supports email/password and session renewal. Verify current behavior for revoked/disabled users rather than assuming JWT expiration instantly invalidates sessions.
3. **Authorization backend:** validates each caller's credential, verifies current approval against trusted server-controlled state and fails closed on errors. A general-purpose Edge Function or equivalent endpoint is acceptable after production review.
4. **Private Storage (`default`):** stores immutable, generation-scoped objects. Clients have no direct read policy for protected paths. Server-side access must use tightly scoped credentials where supported; any service-role credential stays in the backend and its bypass privileges are explicitly reviewed.
5. **Publishing CI:** validates and uploads a complete set, then atomically activates it with a separately controlled publishing identity. Authentication secrets live in the CI secret store, not repository files or logs.

<a id="archive-private-dataset-delivery-plan-42-generation-and-manifest-contract"></a>
##### 4.2 Generation and manifest contract

- Store each set under a newly generated, immutable namespace such as `datasets/<generation-id>/...` inside `default`. Define a strict grammar and length for generation IDs and clean relative POSIX paths; reject traversal, encoded separators, duplicate paths, absolute paths and unsupported characters.
- A bounded, versioned manifest contains generation ID, format/schema version, creation metadata, and for each expected file its relative path, byte size and SHA-256. Define canonical serialization and digest semantics; hashes cover exact bytes. Do not embed privileged credentials, signed Storage URLs or arbitrary external URLs.
- The manifest endpoint verifies the caller's session and current approval and identifies exactly one committed generation. A download endpoint takes the pinned generation ID and a validated path, checks approval on **every request**, and serves only objects listed in that generation's committed manifest.
- The backend must be the authority for published generations; never let the caller choose arbitrary buckets, paths, URLs or user IDs. It must distinguish an approved generation from one still staging. Use a transactional database pointer to atomically switch to a fully verified generation.
- The app requires compatible schema versions, exactly the expected path set (or an explicitly versioned compatible contract), no duplicates, bounded count and manifest size, valid digest/size, and an immutable generation for the full update. Reject unknown/missing or unsafe entries rather than installing a partial set.
- Hashes protect against corruption or an object/manifest mismatch, not an attacker who can replace both. Decide if a signed manifest and independently protected key are necessary in the threat model; if chosen, specify signing, rotation, rollback and key recovery before implementation.

<a id="archive-private-dataset-delivery-plan-43-request-and-cache-security"></a>
##### 4.3 Request and cache security

- Authenticate with a verified user identity, check current approval on each manifest/file request, return controlled `401` for invalid sessions, `403` for known denied approval, and non-success for dependency failures. Never return a cached 200 in place of an authorization failure. Avoid leaking account information in general errors.
- Response and error paths should use `Cache-Control: no-store` and other appropriate headers; test actual CDN, browser and client behavior. Do not assume a request's `no-cache` header, a cache-busting query, or removing a Storage policy invalidates old responses everywhere.
- Audit **all** Storage policies, bucket visibility, grants, signed URL issuance and alternate download routes. No client-direct access for protected paths and no public fallback. Use new paths for protected generations; previously cached/public URLs remain historical exposure.
- Fix the updater's redirect issue before sending session credentials: preferably disable redirects; otherwise validate scheme, exact host and path at every hop, bound hops and never forward authorization to another origin. Apply comparable restrictions to any credential-bearing network client.
- Add request/response timeouts, concurrency and rate limits, bounded retries, maximum manifest/file/aggregate sizes and bounded streaming. Enforce limits while reading, not after `arrayBuffer()`. Treat `401`/`403` and validation errors as non-retryable; back off on `429`/transient failures. Review cost and denial-of-service behavior.
- For the test Edge Function, gateway JWT verification is disabled and its own Auth verification is security-critical. Do not generalize or deploy it as production without review, automated negative tests and an explicit decision on gateway verification. Never assume verification succeeded from a locally decoded token.

<a id="archive-private-dataset-delivery-plan-5-identity-access-state-and-android-behavior"></a>
#### 5. Identity, access state and Android behavior

<a id="archive-private-dataset-delivery-plan-51-emailpassword-lifecycle"></a>
##### 5.1 Email/password lifecycle

- Define signup, email verification, login, password reset, logout, refresh and account recovery flows, including rate limiting, brute-force protections and non-enumerating messages where applicable. Verify actual Supabase configuration and quotas before implementation.
- Store refresh/session credentials using an Android-supported approach appropriate to the project's min SDK, with keys protected by Android Keystore where applicable; no credentials in URLs, logs, analytics, backups or public files. Clear local credentials on logout; define server-side session invalidation separately.
- Protect administrative approvals from user mutation using grants, RLS and server-side policy. Check service-role bypass paths and audit changes. Temporary auto-approval is intentionally open to all signups and must be replaced before release.

<a id="archive-private-dataset-delivery-plan-52-fail-closed-access-state"></a>
##### 5.2 Fail-closed access state

Design one centralized state machine shared by UI, data loading and widget/service: `signed_out`, `checking`, `approved`, `denied`, `verification_unavailable`, with session identity, last successful server verification, freshness bound and reasons. A local enum, cached approval or locally decoded JWT is not a server authorization decision. Model clock changes and process death safely; a restart or uncertain verification must start locked.

| Situation | Home / Settings | Protected screens, detail navigation and protected data | Widget |
|---|---|---|---|
| Signed in, freshly verified approved and online | Accessible, with approved content | Available | May run |
| Signed out / no session | Accessible, safe content only | Locked | Stop / do not start |
| Explicitly denied or revoked | Accessible, safe content and actionable message | Lock and navigate away or replace content | Stop, remove overlay and notification as appropriate |
| Offline, verification unavailable, stale or check in progress | Accessible, safe content and retry/sign-in actions | Locked; do not show cached protected content | Stop / do not start |

A successful verification must be checked on protected entry, resume, account change and widget start, with periodic rechecks while protected UI/widget is open. Use the chosen 60-second recheck and specify a bounded timeout, then test both. Do not rely only on connectivity indicators: a network can be present while the authorization endpoint is unreachable. A transient failure locks features but must not be labeled revocation or trigger destructive deletion.

<a id="archive-private-dataset-delivery-plan-53-complete-feature-and-widget-coverage"></a>
##### 5.3 Complete feature and widget coverage

- Audit `AppNavHost`, `AppShell`, `AppNavigator`, Home cards/callbacks, restored back stacks, deep links, Heroes/Items and their detail/related routes, Academy/Knowledge/Patch pages and data loaders. Deny access at the destination and data presentation boundaries, including alternate navigation and process restoration—not merely by hiding navigation buttons. Explicitly classify every screen other than Home and Settings as protected or safe before coding.
- Audit the overlay's manual launch in `MainActivity`, `WidgetOverlayService.onStartCommand`, null-intent `START_STICKY` restart, `WidgetBootReceiver`, notification actions and any other launch paths. The service must independently verify the shared access state and stop/hide the overlay on invalidation; a prior UI approval must not let it resurrect while offline.
- Ensure a locked Home does not display dataset-backed hero/guide information or expose detail callbacks. Avoid retaining rendered protected content during state transitions, screen restoration, recent-app snapshots or overlay teardown; evaluate screenshots/recent-task policy as a separate product/security choice.
- On explicit server-confirmed revocation, delete only app-owned downloaded datasets and related caches after the server-confirmed denial, safely handle partial deletion, and do not claim to erase copies or immutable APK assets. Keep network failures distinct from confirmed revocation.

<a id="archive-private-dataset-delivery-plan-6-publishing-migration-and-rollback"></a>
#### 6. Publishing, migration and rollback

1. Inventory all sensitive paths: source assets, APK/AAB contents, `scripts/sync_cdn_assets.py`, release sync and public mirror paths, releases and Git history. Identify dependencies of public APK and release notes mirrors. Assess licensing and operational impact.
2. Build and validate a complete generation from trusted CI source. Enforce expected file set, schema/cross-references, version, file and aggregate size limits. Never upload local test secrets or credentials.
3. Upload to a new private, immutable staging namespace with a limited publisher identity. Verify every object's length and hash against the generated manifest and confirm app compatibility.
4. Publish the manifest and atomically activate the generation only after all checks pass. Serialize concurrent publishers; make retries idempotent and report partial failures without activating them. Preserve the previous active pointer.
5. Keep current and two prior committed generations, plus any extra generations needed for in-flight grace/rollback. Garbage collect only after safe retention and reference checks; never delete the currently active generation. Record who published/activated and when without secrets or file contents.
6. In a separate reviewed step, stop public dataset mirroring and remove currently reachable public copies where possible, preserving unrelated APK/release workflow behavior. Account for old public Git commits, release attachments, clones, CDNs and bundled historical APKs; no promise of erasure.
7. Deploy behind an explicit test/rollout flag. Roll back by switching the backend generation pointer and/or restoring a compatible app build without re-enabling public delivery. Define compatibility between old and new app versions, and never silently fall back to a public source for protected data.

<a id="archive-private-dataset-delivery-plan-7-preserve-and-improve-existing-hardening"></a>
#### 7. Preserve and improve existing hardening

- Keep release minification/resource shrinking, non-debuggable release, correct installed-signer fingerprint and native/Kotlin signer/package checks. Maintain the explicit difference between public test-signing key and a real release signing key; validate the actual resulting APK, including both supported ABIs, rather than inferring it from build configuration.
- Root/debugger checks and local anti-tamper remain bypassable and may false-positive; do not equate them with approval. The current guard deliberately fails open on ambiguous probe errors. Review the trade-off without changing behavior implicitly.
- Keep Play Integrity explicitly **deferred** until its distribution and backend prerequisites exist. If added, validate verdict server-side, bind it to the request and define nonce/replay handling, quotas, availability and recovery. Integrity remains a signal, not absolute confidentiality.
- Review `AssetImage.kt`: restrict dataset-provided image references to validated bundled-relative paths or an explicitly approved scheme/host/path allowlist, reject arbitrary `file:`, `content:` and external URLs unless a reviewed use case requires them. Test parser/loader and redirect behavior and assess existing datasets for compatibility.
- Keep non-exported service and receiver, immutable pending intents, app-private files and backup exclusions. Re-audit merged manifests, permissions, dependency and supply-chain security, CI action versions, least privilege and logging once implementation exists.

<a id="archive-private-dataset-delivery-plan-8-test-plan-and-acceptance-gates"></a>
#### 8. Test plan and acceptance gates

<a id="archive-private-dataset-delivery-plan-unit-and-local-integration"></a>
##### Unit and local integration

- State-machine transitions for sign-in, expired/invalid session, account switch, confirmed revocation, checking, no network, timeout, restored network, reapproval, clock changes, process death and stale responses. Confirm errors never silently become approval or deletion.
- Every protected route and alternate navigation path: direct destination, back stack restoration, Home actions, detail-to-detail navigation, rotation, background/foreground and process recreation. Home/Settings remain functional without exposing protected fields.
- Widget manual launch, boot receiver, service restart/null intent, notification actions, background/foreground behavior, revocation while visible and connectivity loss. Overlay is removed and cannot restart until successful verification.
- Manifest/path validation: traversal and encoded variants, duplicates, unexpected or missing entries, unknown schema, mixed generations, altered bytes/hash, size/count limits, invalid JSON and cross-reference failures. Preserve active generation on all failures, cancellation and crashes.
- URL redirect chains including cross-origin credential stripping/refusal, downgrade, loops and excessive hops; malicious image URLs and `file:`/`content:` payloads. Test that error/log output contains no sensitive URLs, credentials or payloads.
- Function tests for missing, forged, expired and unrelated tokens, no approval, approval DB failure, Storage failure, malformed upstream data, size streaming limits, timeouts, method restriction, path allowlist and no-store headers. Test service credentials cannot be returned to callers.

<a id="archive-private-dataset-delivery-plan-controlled-live-supabase-tests"></a>
##### Controlled live Supabase tests

- Disposable approved and unapproved accounts plus unsigned requests: manifest, each file endpoint and all direct/bypass paths. Test approved → revoke with the **same token** → restore, checking approval is always restored even on failure/cancellation. Verify test object existence when interpreting 404-like responses.
- Test the old cached direct URL where feasible and new-generation paths separately; explicitly report what was and was not proved. Test cache headers and observed behavior with an existing token and fresh sign-in; do not use cache-busting as the security control.
- Exercise best-effort deletion on confirmed revocation, login expiry/refresh, a mid-update revocation, intermittent networks, publisher failure, concurrent publishers, retention and rollback using non-sensitive test generations.
- Never use unmasked workflow-dispatch password fields. The current test workflow uses a repository secret; use separate disposable credentials/secrets where feasible. Rotate passwords previously entered through dispatch inputs.

<a id="archive-private-dataset-delivery-plan-real-device-and-release-gates"></a>
##### Real device and release gates

- Build and inspect the merged release manifest and the actual signed/minified artifact; run unit, instrumented and UI tests on supported Android versions/ABIs and at least one real device. Validate the signer pin for the actual installed certificate and test both foreground and background widget behavior.
- Run dependency and secret scans, review SQL/RLS/grants and CI permissions, measure runtime/egress costs and run a security review. Verify logs and diagnostics never contain credentials or file contents. Passing tests do not demonstrate protection against a patched client or data copying.
- Release only after the test-only open approval rule is replaced and reviewed, bundled-data migration decisions are approved; all critical security tests pass; known exceptions are recorded; rollback and recovery are exercised.

<a id="archive-private-dataset-delivery-plan-9-execution-phases-and-gates"></a>
#### 9. Execution phases and gates

1. **Requirements and threat model:** resolve section 1 blockers, define automatic approval and screen inventory; approve this plan. No code refactor yet.
2. **Detailed specification:** finalize schema, endpoint contract, object namespace, authorization/error semantics, UI/widget state machine, threat model, data retention and publisher permissions; review before deployment.
3. **Isolated backend test:** implement a bounded production-like backend for non-sensitive test objects, audit policies and exercise negative/revocation/cache tests. Retain the current approved test user state and explicitly restore it after each revocation experiment.
4. **Publisher prototype:** publish immutable test generations, atomically activate, test concurrency, failures and retention. Do not delete public data yet.
5. **Android implementation:** build centralized access state and complete UI/widget enforcement; integrate authenticated manifest and generation downloads while preserving atomic install and hardening. No direct/public fallback.
6. **End-to-end validation:** execute offline, live and real-device gates, inspect release artifacts and resolve security findings. Test failure and restoration paths.
7. **Reviewed migration:** stop public protected-data publishing, remove reachable copies per approved inventory, deploy protected future generations and keep rollback procedures. Do not perform destructive history or release cleanup without explicit authorization.
8. **Operational review:** monitor non-sensitive access/denial/failure metrics, signing and credential rotation, rate limits, retention and incident response. Review false positives and update compatibility before any release.

<a id="archive-private-dataset-delivery-plan-10-immediate-next-step"></a>
#### 10. Immediate next step

Proceed with the detailed endpoint/manifest and Android state-machine specification and test-only implementation. Inventory bundled files and ask before removing them; preserve historical public releases and Git history pending separate approval. Do not activate real datasets until private delivery and agreed security gates pass. Replace the temporary open approval rule before any public release.


<a id="archive-private-dataset-implementation-spec"></a>
## Consolidated record: `private-dataset-implementation-spec.md`

> Preserved from `private-dataset-implementation-spec.md` during the documentation consolidation on 2026-12-12.
> This is a reference record, not new verification or approval. Original status statements,
> line-number citations and proposed workflows describe their original point in time.

<a id="archive-private-dataset-implementation-spec-private-dataset-implementation-specification--test-phase"></a>
### Private dataset implementation specification — test phase

**Status: staged implementation, not yet deployed for real datasets.** This specification supplements `todo.md#archive-private-dataset-delivery-plan`. Where a detail remains undecided it is identified explicitly; this file is not evidence that endpoints, authorization, session handling, publishing or UI gates already exist.

<a id="archive-private-dataset-implementation-spec-decisions-and-release-boundary"></a>
#### Decisions and release boundary

- Test phase: email/password signup without email confirmation; newly registered accounts are automatically approved. **This grants access to any person who can sign up and cannot prevent a revoked person from registering another account.** Never claim an email is verified. This policy is temporary and must be replaced and independently reviewed before any public release. Do not use valuable secrets or non-disposable user credentials in the test phase.
- All future datasets private in `default`; no direct Storage read or public fallback for protected paths. Current public and bundled datasets remain publicly obtainable until separately migrated; previous copies can never be recalled.
- Home and Settings only, with non-dataset content, while signed out, unverified, offline or denied. Gate all other routes and the widget; recheck every 60 seconds while active and lock on failed or stale checks. For each protected backend request, verify current server-side approval. Best-effort deletion only on explicit server-confirmed revocation, not on timeout, `401`, network failure or ambiguous errors.
- Retain current plus two previous server generations, with a grace period for in-flight downloads. Two previous is a steady-state target, not permission to remove data before references expire.
- Use existing configured secrets; do not rotate credentials or publish a release. Separate approval is required before removing bundled files, rewriting public history or removing old releases/APKs, or other severe/critical destructive operations.

<a id="archive-private-dataset-implementation-spec-authorization-contract"></a>
#### Authorization contract

- The client supplies the access token only as an HTTPS `Authorization: Bearer` header, never as a URL parameter. All endpoints verify it through Supabase Auth or an equivalent reviewed verifier, obtain the authenticated user ID from the verified response, and query authoritative server-controlled approval. Do not trust client-provided user ID, email, metadata or locally decoded JWT.
- `GET /access`: `200` with a small versioned JSON object `{ "status": "approved" }` only after a fresh server-side approval check. Return `403` with a stable code `access_revoked` only when a trusted explicit revocation record is present; return a distinct `403` code `not_approved` for other denial. Return `401` for invalid session and `503` for Auth/database failure. All responses use `Cache-Control: no-store`. A test-phase `dataset-access` function implements this status distinction; it is not a production access solution.
- Approval data must distinguish explicitly revoked from other denials. The test-only auto-approval trigger must insert on user creation only, never overwrite an existing explicit revocation or reapprove on token refresh. It cannot prevent a newly registered identity from being approved; this is accepted only during testing. RLS/grants must prevent ordinary users from changing approval or creating revocation records. Use schema constraints and negative tests; audit changes without logging tokens.
- Fail closed for missing configuration, malformed upstream responses, unrecognized states and errors. Never translate an upstream error or ambiguous HTTP status into the `access_revoked` deletion signal. The admin authority and recovery path for accidentally revoked test accounts must be documented.

<a id="archive-private-dataset-implementation-spec-manifest-and-file-contract"></a>
#### Manifest and file contract

- `GET /manifest`: fresh verified user and current approval required. Return the active committed generation with schema version 1, generation ID and a bounded ordered collection of `{path, size, sha256}`. The generation ID identifies a published, immutable generation and is pinned across the entire update. `Cache-Control: no-store`; no direct or signed Storage URLs.
- `GET /file/<generation>/<path>`: fresh verified user and approval required for every request. Validate the raw and decoded path, exact published-generation manifest membership, and generation retention state before reading from `default`. Never accept caller-controlled host, scheme, bucket, or arbitrary Storage URL. Strictly define generation/path grammar, percent decoding and slash handling in implementation; reject traversal and double-encoding. Treat unsupported paths as failure, not as a fallback to public CDN.
- App rejects missing, extra, repeated, malformed or unsupported entries, unknown schema, unsafe paths, mismatched sizes/digests and generations that change mid-update. Bound manifest bytes and file count. The existing `DatasetStore.allPaths` remains the expected set until an explicit versioned compatibility design changes it. Enforce 8 MiB/file both before and during reading, plus a reviewed aggregate limit, in both app and backend. No mixed or partial installation.
- Responses and errors are non-cacheable. Disable redirects for credential-bearing requests. Never forward authorization to another origin. Use streaming with bounds and controlled timeouts; do not buffer an unbounded upstream object and then check its size. Account for no `Content-Length`, bad lengths, slow streams and disconnects. Hashes detect mismatch, not compromise of both file and manifest; manifest signing is deferred for the test phase.

<a id="archive-private-dataset-implementation-spec-publishing-contract"></a>
#### Publishing contract

1. The existing producer and validator produce the complete expected file set. A separate publisher identity uploads to a new random, strictly validated generation namespace in `default`; it cannot accept paths outside the contract. No public URL or client credential is involved.
2. Upload all objects without overwriting immutable generation paths. Independently verify bytes, hashes, file list, metadata and app compatibility. Persist the versioned manifest as a candidate; a candidate is never served as current.
3. In a transaction, atomically mark the verified candidate committed and switch the single active-generation pointer, with concurrency control and idempotent retry. Activation fails closed on incomplete verification. Preserve previous active generation on any failure.
4. Keep current and two previous generations plus in-flight grace. Define and measure the grace period and actual Storage limits before implementing deletion; until then do not garbage collect. Rollback moves the active pointer to a compatible committed generation, never exposes direct Storage URLs.
5. The public CDN sync is stopped for protected datasets only after private publisher test gates pass. Preserve unrelated APK/release mirror behavior. Remove current public dataset paths only under the user's authorization; do not rewrite Git history or remove releases/APKs without separate approval.

<a id="archive-private-dataset-implementation-spec-android-access-and-data-lifecycle"></a>
#### Android access and data lifecycle

- Implement a single account-bound state machine with `signed_out`, `checking`, `approved`, `denied`, and `unavailable`. Use a monotonic clock for freshness; initialization, process restart, ambiguous state, account switch, or verification in progress must be locked. Store tokens safely using Android Keystore-backed encryption where appropriate, exclude from backups and redact diagnostics. Do not store a reusable approved boolean as authorization.
- Verify on protected entry, app resume, account change and widget startup. While active, recheck every 60 seconds and enforce a finite deadline for each request and for stale state; a timeout locks and stops the widget but does not delete data. A late successful response from an old session or earlier request must not unlock a new session; use session identity and request generation checks. Define exact timeout only after testing Android lifecycle/background limits.
- Protected routes include Heroes, Items, detail routes, dataset-derived Academy, Knowledge and Patch pages and related actions. Audit route restoration, direct navigation, callbacks and Home content. Home/Settings show only non-dataset content while locked; ensure no protected information remains visible in overlays, old composables or cached UI.
- Gate `MainActivity` launch, `WidgetBootReceiver`, `WidgetOverlayService.onStartCommand`, null-intent `START_STICKY` restart and notification actions. The service must stop and remove the overlay on denial, timeout, stale verification or sign-out. Foreground-service lifecycle constraints must be tested on supported versions and actual devices.
- Explicit `access_revoked` from a freshly authenticated server check triggers lock and best-effort deletion of app-owned downloaded generations and relevant caches, including backups/staging and overlay state. Do not claim secure erasure or delete immutable bundled assets. `401`, `not_approved`, offline and `503` lock without destructive deletion. Log deletion failures without sensitive data; preserve security state as denied.
- Update flow downloads one immutable generation, verifies bytes and digest per entry, preserves `DatasetStore` semantic/cross-reference validation and no-partial-install staging. On any denial, interruption, timeout or mismatch, leave the previous installed generation intact except where confirmed revocation requires deletion.

<a id="archive-private-dataset-implementation-spec-test-ci-and-deployment-gates"></a>
#### Test, CI and deployment gates

1. Unit and negative tests for authorization, signup/approval trigger and revocation semantics; grants/RLS and service-role bypass audit. Run with test accounts only and restore approval even on failure.
2. Manifest/publisher tests for unsafe paths, duplicates, size/digest, partial uploads, concurrent activation, rollback and retention. No public sync for test generation.
3. Android state-machine, navigation, process recreation, widget restart, background scheduling and revocation tests; request redirect, image URI and credential-handling tests. Validate actual signed APK and real-device behavior in addition to JVM/CI tests.
4. Live tests with non-sensitive objects and actual user sessions: approved/unapproved/unsigned-in, each request after same-session revocation, bypass, cached URLs, no-store behavior, failure cases, restoration, generation consistency, and best-effort deletion. Verify results rather than inferring unavailable logs.
5. Test costs, rate limits, logging redaction, operational rollback and compatibility. Only then activate real data as authorized. Record release blocker: open signup/no email verification must be replaced and reviewed before any release. Ask before removing bundled files and before destructive history/release cleanup.


<a id="archive-repo-runner-build-implementation"></a>
## Consolidated record: `repo-runner-build-implementation.md`

> Preserved from `repo-runner-build-implementation.md` during the documentation consolidation on 2026-12-12.
> This is a reference record, not new verification or approval. Original status statements,
> line-number citations and proposed workflows describe their original point in time.

> **Script-layout update:** operational scripts now live in responsibility-based packages. Use `python3 -m scripts hardening-lanes` for APK checks and `python3 -m scripts validate-assets` for asset validation. Old flat paths are removed; external runner workflows must update before adopting this source revision. See `scripts/readme.md`.

<a id="archive-repo-runner-build-implementation-public-reporunner-builder-for-private-repo001-apk-releases"></a>
### Public `repo.runner` builder for private `repo.001` APK releases

**Superseding source-side update:** the legacy release input/job/allocator/publisher are now removed entirely on this branch. Earlier default-off and legacy-publication descriptions below are historical; see [the current audit](history.md#archive-release-publisher-pin-audit). The YAML remains undeployed design material.

**Status:** source-repository preparation implemented on this branch; external release workflow remains an **unapproved blueprint, not ready to deploy**. No runner workflow, secrets, settings, tags or releases are changed by this work. The YAML below is historical design material, not a production-ready template: its version-code allocator can collide and it still needs actual APK signer/metadata verification, tag validation and verified action SHA pins before use.

**Intended path**

```text
heighxomium/repo.001 (private source, reviewed commit SHA)
        │ GH_ACC: Contents: read
        ▼
heighxomium/repo.runner (public GitHub Actions workflow)
        │ build and verify on an ephemeral GitHub-hosted runner
        │ GH_ORG: Contents: write, only for the final publish step
        ▼
app-release.apk attached to a release in private repo.001
```

The APK is uploaded directly to the private release. Do **not** upload it as a workflow artifact in the public runner repository or mirror it to `repo.cdn` if the APK must stay private.

<a id="archive-repo-runner-build-implementation-1-current-repository-facts-and-boundaries"></a>
#### 1. Current repository facts and boundaries

Checked on 2026-12-12:

- `heighxomium/repo.runner` is public. Its manual `test.yml` smoke workflow passed run #5 (`49009446036`), including checkout, unit tests, lint execution and debug assembly, without uploaded artifacts. This does not test signing or release write permission.
- `heighxomium/repo.001` is private. The source build is an Android Gradle project with wrapper Gradle 9.3.1, JDK 17, compile SDK 37, build-tools 37.0.0, NDK 27.2.12479018, and CMake 3.22.1.
- The current app build embeds a Supabase **publishable** key in `BuildConfig`. It does not need the Supabase secret/service-role key. See [`app/build.gradle.kts`](../../../app/build.gradle.kts).
- The app now reads validated paired `releaseVersionName` / `releaseVersionCode` Gradle properties, with paired `APP_VERSION` / `APP_VERSION_CODE` environment fallback and local defaults `1.0.0` / `1`. See §4.
- The source [`release.yml`](../../../.github/workflows/release.yml) retains manual private APK/AAB publication, but defaults `build_release` to off. Its public APK mirror steps are removed. The independent public JSON dataset sync is unchanged. Do not run both release paths for the same version.
- The current release build falls back to a committed **test key** when no real upload key is supplied. The external release workflow must fail closed unless all required signing inputs are present and must run the release hardening verifier. See [`support/docs/main/hardening.md`](../main/hardening.md).

This design publishes only the APK. It does not publish an AAB, change dataset hosting, or move any Supabase backend publishing into `repo.runner`.

<a id="archive-repo-runner-build-implementation-2-token-and-secret-mapping"></a>
#### 2. Token and secret mapping

Use the secrets already configured in `repo.runner`; names must match exactly. If a value is configured as an organization secret rather than a repository secret, the organization must explicitly allow `repo.runner` to use it. If it is an environment secret, the job must select that environment.

| Secret | Use in the runner workflow | Required scope / treatment |
|---|---|---|
| `GH_ACC` | Check out and verify a commit from private `repo.001` | Fine-grained token limited to `repo.001`, **Contents: read**. Pass it only to the checkout/validation steps; set `persist-credentials: false`. |
| `GH_ORG` | Create the release and upload its APK to `repo.001` | Must be authorized for the private target repository with **Contents: write**. Use it only in the final publish step. A read-only token cannot create a release. |
| `R1_RELEASE_KEYSTORE_BASE64` | Decode the Android upload keystore | Required for a production-signed release. Decode to `$RUNNER_TEMP` with restrictive file permissions; never print it or commit it. |
| `R1_STORE_PASSWORD`, `R1_KEY_PASSWORD`, `R1_KEY_ALIAS` | Sign the release APK | Map to the environment names read by `app/build.gradle.kts`: `STORE_PASSWORD`, `KEY_PASSWORD`, and `KEY_ALIAS`. Only the release Gradle invocation needs them. |
| `R1_EXPECTED_CERT_SHA256` (optional) | Pin the installed signing certificate when it differs from the upload-key certificate | Not listed in the current runner README. For sideloaded APKs, deriving the fingerprint from the upload key matches the current source workflow. If Play App Signing is used, add this optional secret/variable for the Play app-signing certificate and use it instead. |
| `R1_SUPABASE_PUBLISHABLE_KEY` | Optional override for the client publishable key | The app accepts this as Gradle property `datasetPublishableKey`. It is public by design and is embedded in the APK. The app already has a production default, so the override can be omitted if that default is intended. |
| `R1_SUPABASE_SECRET_KEY` | **Not used by this Android build** | Keep it out of the app-build job and APK. It is a server-side credential, not a client key. |

The `GH_ACC` / `GH_ORG` labels and “medium” / “low” tuning are not GitHub permission names. Confirm the actual selected repositories and permissions in GitHub. In particular, the release token needs write permission for the target repository; keep that permission restricted to `repo.001` if possible.

<a id="archive-repo-runner-build-implementation-3-configure-reporunner-before-enabling-releases"></a>
#### 3. Configure `repo.runner` before enabling releases

1. Protect `repo.runner`'s `main` branch: require review for workflow changes and restrict who can push or merge them.
2. Create an Actions environment named `repo001-production-release` in `repo.runner`. Add required reviewer approval before a release job can access signing/release secrets. Put environment secrets there where practical; otherwise use the repository secrets already configured.
3. Add the workflow below at `.github/workflows/repo001-release.yml` on `repo.runner`'s `main` branch. Trigger it manually only. Do not add `pull_request`, `pull_request_target`, or automatic branch-push triggers.
4. Before enabling it, pin every third-party Action to its verified full commit SHA. The version tags shown below match the versions currently used by `repo.001`; tags are shown for readability and are **not** the final pinning recommendation.
5. Run a non-release checkout/build smoke test first, without signing or publish credentials. The previously observed GitHub block was an account payment/spending-limit restriction; moving the job to a public repository may not bypass that account-level block.

<a id="archive-repo-runner-build-implementation-4-required-app-version-wiring"></a>
#### 4. Required app version wiring

The version hook is implemented in [`app/build.gradle.kts`](../../../app/build.gradle.kts). Supply both `-PreleaseVersionName="$RELEASE_VERSION"` and `-PreleaseVersionCode="$RELEASE_VERSION_CODE"`. Properties take precedence as a pair; if neither exists, the paired legacy environment variables are accepted. Without any overrides the defaults remain `1.0.0` / `1`.

Names must match `[A-Za-z0-9][A-Za-z0-9._-]{0,127}`; codes must be canonical positive decimal integers from 1 through 2,100,000,000. Empty, partial and invalid input fails configuration. The resolved version also feeds the native sentinel salt. Full precedence and validation rules: [setup.md](../main/setup.md#release-version-inputs).

This validates inputs only. Phase B must allocate monotonically increasing unique codes across release workflows, validate the APK's actual version/signature, and ensure the release tag targets the selected source SHA. The capped date/run formula in the historical blueprint below is **not sufficient**.

<a id="archive-repo-runner-build-implementation-5-workflow-blueprint-for-reporunner"></a>
#### 5. Workflow blueprint for `repo.runner`

This single-job version keeps the APK on the ephemeral runner workspace and uploads it directly to the private target release; it creates no public Actions artifact. It uses the exact source commit selected at dispatch, rejects commits that are not in `repo.001/main`, and uses `GH_ORG` only for release publication.

The workflow intentionally suppresses full test/build logs because logs from a public repository should be treated as public and compiler/test output can reveal private source details. A failed run reports that the gate failed; investigate the full output through a private build path rather than printing source-bearing logs to the public run.

```yaml
name: Build repo.001 APK and publish private release

on:
  workflow_dispatch:
    inputs:
      source_sha:
        description: Full 40-character commit SHA from heighxomium/repo.001 main
        required: true
        type: string

permissions:
  contents: read

concurrency:
  group: repo001-release-${{ inputs.source_sha }}
  cancel-in-progress: false

jobs:
  build-and-publish:
    if: github.ref == 'refs/heads/main'
    runs-on: ubuntu-latest
    timeout-minutes: 60
    environment: repo001-production-release

    steps:
      - name: Validate dispatch and require source commit in repo.001 main
        env:
          SOURCE_SHA: ${{ inputs.source_sha }}
          GH_TOKEN: ${{ secrets.GH_ACC }}
        shell: bash
        run: |
          set -euo pipefail
          [[ "$GITHUB_REF" == "refs/heads/main" ]] || {
            echo "::error::Dispatch this workflow from repo.runner main."
            exit 1
          }
          [[ "$SOURCE_SHA" =~ ^[0-9a-f]{40}$ ]] || {
            echo "::error::source_sha must be a full 40-character lowercase commit SHA."
            exit 1
          }
          # Compare source_sha (base) to main (head). 'ahead' means main contains it;
          # 'identical' means it is the current main tip. Reject diverged/future refs.
          status="$(gh api "repos/heighxomium/repo.001/compare/${SOURCE_SHA}...main" --jq .status)"
          [[ "$status" == "ahead" || "$status" == "identical" ]] || {
            echo "::error::The requested source commit is not an ancestor of repo.001/main."
            exit 1
          }

      - name: Check out the private source at the requested SHA
        uses: actions/checkout@v7 # Replace with a reviewed full commit SHA before enabling.
        with:
          repository: heighxomium/repo.001
          ref: ${{ inputs.source_sha }}
          token: ${{ secrets.GH_ACC }}
          path: source
          persist-credentials: false
          fetch-depth: 1

      - name: Verify exact checkout
        working-directory: source
        env:
          SOURCE_SHA: ${{ inputs.source_sha }}
        run: |
          set -euo pipefail
          test "$(git rev-parse HEAD)" = "$SOURCE_SHA"
          echo "Checked out requested source commit."

      - name: Compute unique release version and Android versionCode
        id: version
        env:
          RUN_NUMBER: ${{ github.run_number }}
          RUN_ID: ${{ github.run_id }}
        shell: bash
        run: |
          set -euo pipefail
          VERSION="v.$(date -u +'%Y.%m%d').${RUN_NUMBER}.${RUN_ID}"
          VDATE="$(date -u +'%y%m%d')"
          RUN_PART="$RUN_NUMBER"
          if (( RUN_PART > 999 )); then RUN_PART=999; fi
          VERSION_CODE=$((10#$VDATE * 1000 + RUN_PART))
          if (( VERSION_CODE > 2100000000 )); then
            echo "::error::versionCode exceeds Android's supported maximum."
            exit 1
          fi
          git check-ref-format "refs/tags/$VERSION"
          {
            echo "version=$VERSION"
            echo "version_code=$VERSION_CODE"
          } >> "$GITHUB_OUTPUT"
          echo "Release version computed."

      - name: Set up Python
        uses: actions/setup-python@v7 # Replace with a reviewed full commit SHA before enabling.
        with:
          python-version: "3.12"

      - name: Lint and test Python tooling without publishing source-bearing logs
        working-directory: source
        shell: bash
        run: |
          set -euo pipefail
          if ! python3 -m pip install --disable-pip-version-check "ruff==0.17.6" \
              > "$RUNNER_TEMP/python-install.log" 2>&1; then
            echo "::error::Python lint dependency install failed; full logs are withheld from the public runner."
            exit 1
          fi
          if ! ruff check scripts > "$RUNNER_TEMP/ruff.log" 2>&1; then
            echo "::error::Python lint gate failed; full logs are withheld from the public runner."
            exit 1
          fi
          if ! python3 -m unittest discover -s scripts/tests -p 'test_*.py' -v \
              > "$RUNNER_TEMP/python-tests.log" 2>&1; then
            echo "::error::Python test gate failed; full logs are withheld from the public runner."
            exit 1
          fi
          echo "Python lint and unit tests passed."

      - name: Validate bundled assets without publishing source-bearing logs
        working-directory: source
        shell: bash
        run: |
          set -euo pipefail
          if ! python3 -m scripts validate-assets > "$RUNNER_TEMP/assets.log" 2>&1; then
            echo "::error::Asset validation failed; full logs are withheld from the public runner."
            exit 1
          fi
          echo "Bundled asset validation passed."

      - name: Set up JDK 17
        uses: actions/setup-java@v6 # Replace with a reviewed full commit SHA before enabling.
        with:
          distribution: temurin
          java-version: "17"

      - name: Set up Android SDK and native build tools
        uses: android-actions/setup-android@v4 # Replace with a reviewed full commit SHA before enabling.
        with:
          packages: "platform-tools platforms;android-37.0 build-tools;37.0.0 ndk;27.2.12479018 cmake;3.22.1"

      - name: Run Android unit tests and debug lint without signing secrets
        working-directory: source
        shell: bash
        run: |
          set -euo pipefail
          chmod +x gradlew
          if ! ./gradlew --no-daemon :app:testDebugUnitTest :app:lintDebug \
              > "$RUNNER_TEMP/gradle-checks.log" 2>&1; then
            echo "::error::Android test/lint gate failed; full logs are withheld from the public runner."
            exit 1
          fi
          echo "Android unit tests and debug lint passed."

      - name: Decode the release keystore in runner temp
        env:
          R1_RELEASE_KEYSTORE_BASE64: ${{ secrets.R1_RELEASE_KEYSTORE_BASE64 }}
        shell: bash
        run: |
          set -euo pipefail
          [[ -n "$R1_RELEASE_KEYSTORE_BASE64" ]] || {
            echo "::error::Missing R1_RELEASE_KEYSTORE_BASE64; refusing a test-key release."
            exit 1
          }
          umask 077
          printf '%s' "$R1_RELEASE_KEYSTORE_BASE64" \
            | base64 --decode > "$RUNNER_TEMP/repo001-upload-key.jks"
          test -s "$RUNNER_TEMP/repo001-upload-key.jks"

      - name: Derive the release signer fingerprint
        id: signer
        env:
          KEYSTORE_PATH: ${{ runner.temp }}/repo001-upload-key.jks
          STORE_PASSWORD: ${{ secrets.R1_STORE_PASSWORD }}
          KEY_ALIAS: ${{ secrets.R1_KEY_ALIAS }}
        shell: bash
        run: |
          set -euo pipefail
          [[ -n "$STORE_PASSWORD" && -n "$KEY_ALIAS" ]] || {
            echo "::error::Missing release keystore password or alias."
            exit 1
          }
          fingerprint="$(keytool -list -v -keystore "$KEYSTORE_PATH" \
            -alias "$KEY_ALIAS" -storepass "$STORE_PASSWORD" 2>/dev/null \
            | awk -F': ' '/SHA256:/{print $2; exit}' | tr -d ':[:space:]')"
          [[ "$fingerprint" =~ ^[[:xdigit:]]{64}$ ]] || {
            echo "::error::Could not derive a valid SHA-256 signer fingerprint."
            exit 1
          }
          echo "sha256=$fingerprint" >> "$GITHUB_OUTPUT"

      - name: Build the signed release APK
        working-directory: source
        env:
          KEYSTORE_PATH: ${{ runner.temp }}/repo001-upload-key.jks
          STORE_PASSWORD: ${{ secrets.R1_STORE_PASSWORD }}
          KEY_PASSWORD: ${{ secrets.R1_KEY_PASSWORD }}
          KEY_ALIAS: ${{ secrets.R1_KEY_ALIAS }}
          EXPECTED_CERT_SHA256: ${{ steps.signer.outputs.sha256 }}
          DATASET_PUBLISHABLE_KEY: ${{ secrets.R1_SUPABASE_PUBLISHABLE_KEY }}
          RELEASE_VERSION: ${{ steps.version.outputs.version }}
          RELEASE_VERSION_CODE: ${{ steps.version.outputs.version_code }}
        shell: bash
        run: |
          set -euo pipefail
          [[ -n "$KEY_PASSWORD" && -n "$KEY_ALIAS" ]] || {
            echo "::error::Missing signing credentials; refusing to build a release."
            exit 1
          }
          # The version Gradle properties require the app/build.gradle.kts change in §4.
          if ! ./gradlew --no-daemon :app:assembleRelease \
              -PreleaseVersionName="$RELEASE_VERSION" \
              -PreleaseVersionCode="$RELEASE_VERSION_CODE" \
              -PdatasetPublishableKey="$DATASET_PUBLISHABLE_KEY" \
              > "$RUNNER_TEMP/gradle-release.log" 2>&1; then
            echo "::error::Release build failed; full logs are withheld from the public runner."
            exit 1
          fi
          echo "Release APK build passed."

      - name: Require exactly one APK and verify its signer/hardening
        id: apk
        working-directory: source
        env:
          EXPECTED_CERT_SHA256: ${{ steps.signer.outputs.sha256 }}
        shell: bash
        run: |
          set -euo pipefail
          shopt -s nullglob
          apks=(app/build/outputs/apk/release/*.apk)
          [[ ${#apks[@]} -eq 1 ]] || {
            echo "::error::Expected exactly one universal release APK; found ${#apks[@]}."
            exit 1
          }
          apk_path="$PWD/${apks[0]}"
          mapping_path="$PWD/app/build/outputs/mapping/release/mapping.txt"
          test -s "$mapping_path"
          "$ANDROID_HOME/build-tools/37.0.0/apksigner" verify --verbose "$apk_path" \
            > "$RUNNER_TEMP/apksigner-verify.log" 2>&1 || {
              echo "::error::APK signature verification failed."
              exit 1
            }
          python3 -m scripts hardening-lanes verify-apk "$apk_path" \
            --mapping "$mapping_path" \
            --apkanalyzer "$ANDROID_HOME/cmdline-tools/latest/bin/apkanalyzer" \
            --report "$PWD/build/hardening/report.json" \
            --require-signer-pin \
            > "$RUNNER_TEMP/hardening.log" 2>&1 || {
              echo "::error::Release hardening verification failed."
              exit 1
            }
          echo "path=$apk_path" >> "$GITHUB_OUTPUT"
          echo "APK signature and hardening checks passed."

      - name: Publish APK to the private repo.001 release
        env:
          GH_TOKEN: ${{ secrets.GH_ORG }}
          RELEASE_VERSION: ${{ steps.version.outputs.version }}
          SOURCE_SHA: ${{ inputs.source_sha }}
          APK_PATH: ${{ steps.apk.outputs.path }}
        shell: bash
        run: |
          set -euo pipefail
          [[ -n "$GH_TOKEN" ]] || {
            echo "::error::Missing GH_ORG release token."
            exit 1
          }
          if gh release view "$RELEASE_VERSION" --repo heighxomium/repo.001 >/dev/null 2>&1; then
            echo "::error::Release $RELEASE_VERSION already exists; refusing to overwrite it."
            exit 1
          fi
          gh release create "$RELEASE_VERSION" \
            --repo heighxomium/repo.001 \
            --target "$SOURCE_SHA" \
            --title "$RELEASE_VERSION" \
            --generate-notes \
            "$APK_PATH"
          echo "Published APK to the private repo.001 release."

      - name: Remove signing material
        if: always()
        shell: bash
        run: rm -f "$RUNNER_TEMP/repo001-upload-key.jks"
```

<a id="archive-repo-runner-build-implementation-notes-on-the-template"></a>
##### Notes on the template

- Pin action references to immutable full commit SHAs before use; keep the versions current with the source build's toolchain.
- The `source_sha` input is a full commit, not an arbitrary branch name. The API comparison verifies that it is reachable from `repo.001/main` before checkout.
- The workflow uses the existing date/run-based release naming pattern and passes it as Gradle properties. Those properties only work after the §4 app build change.
- `:app:assembleRelease` produces the APK; this template intentionally does not build or publish an AAB.
- No `actions/upload-artifact` step is present. The APK remains on the ephemeral runner and is sent directly to `repo.001` with `GH_ORG`.
- Keep full Gradle/Python logs in `$RUNNER_TEMP` only. Do not print them, upload them, or enable step-debug logging in the public runner.
- The sample uses the signing secrets in the release Gradle invocation. Gradle build scripts and plugins execute as code and can read environment variables supplied to that process. Only run a reviewed commit after approval. Step-level environment mapping is useful least privilege, but it is not a hard isolation boundary against malicious source code that can tamper with a later step in the same job.

<a id="archive-repo-runner-build-implementation-6-security-and-privacy-controls"></a>
#### 6. Security and privacy controls

1. **Trusted trigger only:** manual dispatch from protected `repo.runner/main`; required environment approval; no fork-PR event receives secrets.
2. **Separate token roles:** `GH_ACC` can only read the private source; `GH_ORG` is not provided to checkout, tests, lint, or Gradle. The final `gh release create` step gets `GH_ORG` as `GH_TOKEN`.
3. **No service-role key:** do not reference `R1_SUPABASE_SECRET_KEY` anywhere in the app build workflow. The app uses a publishable key and its own authenticated user token.
4. **No public binary transfer:** no runner release, artifact upload, or public CDN copy. The final release lives in the private `repo.001` repository and is visible only to people who can access that repository.
5. **Logs are public-facing:** do not echo secret values, key material, private source files, or full compiler/test output. GitHub masking is not a protection against transformed or encoded secret output.
6. **Actions supply chain:** pin Actions to full SHAs, minimize third-party actions, and review workflow changes before merging to `main`.
7. **Signing trust:** source Gradle code receives the keystore path and signing passwords for a production-signed build. If those secrets must never be visible to build code, use a separate signer job and encrypted artifact handoff (or a trusted private runner); the simple direct-publish workflow above is not sufficient for that stronger isolation requirement.
8. **Private release is not DRM:** anyone who can download/install the APK can extract its contents. The APK includes bundled data; a private GitHub release controls access to the initial download, not extraction after distribution.

<a id="archive-repo-runner-build-implementation-7-avoid-duplicate-or-public-release-paths"></a>
#### 7. Avoid duplicate or public release paths

The source `repo.001` manual release path no longer mirrors APKs publicly. For the external builder to become the private APK release path:

- Do not manually dispatch the old source-repository `build_release` workflow for the same version.
- Keep the public APK mirror removed. The historical mirror utility is not a release step; the JSON dataset sync remains separate. Removing the current path does not revoke historical public copies.
- Do not put the APK in a release or Actions artifact under public `repo.runner`.
- Treat the source `release.yml` path as a separate legacy/fallback route until it is intentionally retired; avoid two workflows trying to create the same tag.

Creating a release in `repo.001` does not make the release public; repository access controls apply. The `GH_ORG` token must have write permission to that private repository for release creation and asset upload.

<a id="archive-repo-runner-build-implementation-8-rollout-and-acceptance-checklist"></a>
#### 8. Rollout and acceptance checklist

<a id="archive-repo-runner-build-implementation-phase-a--non-privileged-smoke-test"></a>
##### Phase A — non-privileged smoke test

- Add a temporary/manual workflow that checks out a fixed `repo.001` SHA with `GH_ACC` only.
- Set up JDK/Android SDK and run unit tests, lint, and a debug assemble. Do not expose signing secrets or `GH_ORG` in this phase.
- Confirm GitHub Actions can start jobs in `repo.runner`; this does not assume the account-level billing restriction is resolved.

<a id="archive-repo-runner-build-implementation-phase-b--private-release"></a>
##### Phase B — private release

- Apply the Gradle version-property change and run the regular source-repository checks.
- Protect `repo.runner/main` and configure the release environment reviewer.
- Run the manual workflow with a reviewed SHA reachable from `repo.001/main`.
- Confirm tests, lint, release assemble, APK signature verification, and `hardening_lanes.py verify-apk --require-signer-pin` all pass.
- Confirm the version embedded in the APK matches the release tag, the tag points at the selected source SHA, and exactly one APK is attached to the private `repo.001` release.
- Confirm no APK was uploaded to `repo.runner` artifacts/releases or mirrored to `repo.cdn`.
- Install the APK on a test device and verify launch/update behavior before treating the workflow as production-ready.

<a id="archive-repo-runner-build-implementation-9-implementation-status"></a>
#### 9. Implementation status

Source-repository preparation (Phase A of the current rollout) is implemented on this branch: validated version wiring, explicit legacy Gradle property arguments, private-only legacy release output, default-off release selection, regression contracts and documentation. JSON sync is unchanged. No remote settings, credentials, workflows, tags or releases were changed or executed.

External runner preparation, protected branch/reviewer setup, safe version allocation, actual signer/tag/APK verification and an explicitly approved test release remain Phase B/C work. The earlier “Phase A/B” smoke/release checklist above is retained as the original blueprint sequence; it is not evidence that release testing has occurred.

<a id="archive-repo-runner-build-implementation-source-preparation-validation"></a>
##### Source-preparation validation

- `python3 -m unittest discover -s scripts/tests -p 'test_*.py'`: 540 tests passed, including structural version-input and private-release regression guards.
- Ruff 0.17.6: `ruff check scripts` passed.
- `python3 -m scripts validate-assets`: passed with the existing nine warnings.
- Workflow YAML parsed; every inline shell script passed `bash -n` without execution. The `sync_cdn` job was verified byte-for-byte unchanged from the base commit.
- No JDK/Android SDK is available in the local workspace, so Gradle configuration, Android compilation and embedded APK metadata were **not** validated here. Run reviewed non-publishing CI before enabling release publication; the regression guards are structural, not a substitute for compiling the Gradle script.
