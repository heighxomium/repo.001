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
| **P1.03** | Test-phase signup approves every new account | any broad external onboarding |
| **P1.04** | Bundled dataset bytes are extractable without approval | conditional on the confidentiality decision |
| O.2 | Recurring storage retention is not enabled | enabling unattended cleanup |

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
