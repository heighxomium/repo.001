# MLBB Plus — open work

**Last reviewed:** 2026-12-16

**Rule for this file:** it contains unfinished work only. Completed checkboxes and superseded plans have been removed. The Home screen’s current implementation is recorded as baseline, not as an open task. Historical decisions and shipped behavior belong in Git history and `support/docs/main/`.

## 1. P0 — Validate and refine the Home screen UX

### Outcome

Home should be a **hybrid app overview and task launchpad**, not a screen dedicated only to the floating guide. A new or casual player should quickly understand what MLBB Plus offers and find a useful starting point across its main areas; a returning player should be able to resume a high-value task such as launching the floating guide. The guide remains an important Home module, but it should not crowd out the app’s other core destinations or make every feature equally prominent. Experienced players should still reach detailed reference content efficiently.

This plan applies to the native Android app Home screen; web-homepage guidance below is used for its transferable hierarchy and simplicity principles, not as a prescription to copy a website layout.

### Current baseline in this branch

The current working-tree implementation already makes an initial progressive-disclosure pass:

- Completed setup no longer occupies a separate success card; unmet setup requirements remain actionable.
- The plan card shows one short summary; the full win condition, hero picks and build are behind **Full plan**.
- Timeline and mechanics are grouped behind **During the match**.
- The pinned launch control remains visible and names the selected role/playstyle.

The implementation and focused tests are present in `HomeScreen.kt`, `HomeSections.kt`, `HomeTimelineSection.kt`, `strings.xml`, `HomeLayoutTest.kt`, `HomeRoleSelectorsTest.kt`, and `HomeScreenInputsTest.kt`. On 2026-12-16, the PR #169 CI failure in `HomeScreenInputsTest` (run `49855021555`) was diagnosed and fixed along with four baseline bugs: `RecommendedPicks` saveable state keyed only by `type.id` (which collided on `control` across `mid` and `roam`), `guideStale` firing when `livePatch` is blank, two-pane mode reserving an empty right column when `hasHomeStrategy` is false, and Home setup copy/TalkBack headings/distinct Fix labels. In the follow-up refactor batch on the same branch (`arena/f9892bfb-repo-001`), `HomeTimelineSection.kt` was split out of `HomeSections.kt`, `HomeExploreSection` was added as a quiet hybrid overview (Heroes, Items, Patch, Knowledge Base with live snapshot counts and fallbacks), `homeSlug` consolidated duplicate regex slug logic, `SettingsSections.kt` / `SettingsSubScreens.kt` fixed the CI lint error annotations (`LocalContextGetResourceValueCall`, `RememberInComposition`, `ModifierParameter`), `KnowledgeBaseScreen.kt` removed a duplicate import, `DatasetStore.kt` / `Models.kt` precompiled hot-path regexes, §2 approval/revocation SQL runbook was added to `support/docs/main/setup.md`, and §4 retention was hardened (`dataset_gc_events`, immutable `gc_completed_at`, idempotent `dataset_gc_complete`, per-candidate failure isolation, and `support/supabase/README.md` runbook). No local JDK is installed in the sandbox, so Gradle verification runs in GitHub Actions. Usability validation, policy decisions, non-prod/live Supabase rollout, and device checks remain open.

### Working principles

1. **One clear hierarchy, not one-purpose-only:** define one dominant action for the most common task while making a small number of secondary app areas easy to recognize. The overview may support multiple goals, but do not give every module equal visual weight.
2. **Progressive, not hidden:** lead with the content needed for the common task; make further detail visible through clearly named controls. Don’t bury information people need on most visits.
3. **Name the value behind a disclosure:** labels should preview the contents (for example, “Hero picks and build”), not use a vague “More.”
4. **Use player language:** validate words such as “role,” “position,” “playstyle,” “build,” “blessing,” “emblem,” “overlay,” and “autostart” with players of different experience levels. Explain Android permissions in plain language when action is required.
5. **Keep advanced depth available:** avoid a separate “beginner mode” unless research demonstrates a real need. A useful default with optional depth is simpler to maintain and lets experienced users stay in control.
6. **Evidence before extra UI:** do not add onboarding tours, dashboards, badges, or summary statistics merely to fill space. Test whether they help a player complete a real task.
7. **Keep disclosure shallow:** each optional layer needs a clear reason. Avoid chains where a player must open one section, then another section, to reach a common answer; prefer a single labeled disclosure for related secondary content.
8. **Respect sources and freshness:** don’t invent a recommendation for missing data; keep source/patch context where it affects trust, but do not put provenance metadata at the same visual priority as the player’s task.
9. **Use icons as supporting cues, not decoration:** stay within the app’s existing Tabler Outlined icon system; pair destination/action icons with visible player-language labels, and use size, spacing, and restrained color to reinforce—not replace—the content hierarchy. Don’t add a glyph just to make a card feel finished.

### Phase A — Establish the actual top tasks and baseline

- [ ] Review Home events and current code paths to list the real user tasks, not just the data the app can display. At minimum, investigate: first-time understanding of MLBB Plus; finding the main app areas; exploring heroes, items, or patch notes; selecting a role/playstyle; starting the guide; finding hero recommendations/build details; consulting in-game timings; and recovering from missing or stale guide data.
- [ ] Use existing, appropriately collected feature-frequency data if available, but do not add telemetry just to justify hiding content. Pair any frequency signal with observation: repeated visits can mean strong demand or difficulty finding something. If no reliable data exists, base the first pass on moderated tasks and validate the split before release.
- [ ] Identify what “home screen” means for this product: first install, every normal app launch, and return after using the overlay may have different needs. Define the default state and the state after the player has already chosen a role.
- [ ] Capture the current Home screen at representative phone widths and text scales. Record which sections appear before the first scroll, the number of visible decision points, the vertical distance to each common action, and any repeated information.
- [ ] Create a short baseline task script. Example tasks: “What can this app help you do?”; “Find the hero/item reference you need”; “You want to start a guide for your lane”; “Find the recommended hero and build for this playstyle”; “Find what to do around the first Turtle”; “Enable the guide if setup is incomplete.” Do not teach the interface before the task.
- [ ] Recruit a small formative sample across two cohorts: people relatively new to MLBB Plus/MLBB and experienced MLBB Plus or guide users. A team-set starting target of 5–8 participants per cohort is pragmatic if feasible, not a sample-size requirement from the cited docs; treat findings as directional, not statistically representative. Record experience level and device familiarity without collecting unnecessary personal data.
- [ ] For each task, capture completion without help, time-to-completion, wrong turns/backtracks, whether the person understands the selected role/playstyle, and a simple post-task ease rating. Ask participants to explain what they expect each disclosure and launch action to do.
- [ ] Agree on task success criteria **before** evaluating a revised screen. For a small formative round, a proposed team-set directional bar is that at least 80% of each cohort completes each critical task without moderator help; nobody mistakes a setup action for starting the guide or vice versa; and detail-seeking participants can find the intended reference without hunting. This percentage is a project decision, not a published UX benchmark. Adjust it to the actual sample size and report individual failures and cohort differences rather than presenting this as statistical proof.
- [ ] Keep a prioritized findings log with severity, affected cohort, evidence (quote/observation), and proposed change. Separate observations from design opinions.

**Exit check:** we can state the top one or two Home tasks in user language, identify which data supports them, and show where each cohort currently gets stuck.

### Phase B — Decide the first-screen hierarchy and content model

- [ ] Map each Home element to one of: **must act now**, **useful overview**, **occasional reference**, **setup/recovery**, or **belongs elsewhere**. Include the app’s main areas (floating guide, Heroes, Items, Patch Notes, Knowledge Base), current role/playstyle, guide freshness, setup requirements, build/strategy details, and launch action.
- [ ] Define the hybrid information architecture: (1) a concise identity/value cue for first-time or returning users who need orientation; (2) a focused current-guide/launch module; and (3) a small, curated overview of the other core capabilities with useful descriptions or previews and direct routes to their destinations. Do not make a row of generic shortcuts that merely duplicates the existing bottom navigation/rail; each Home module should add context or reduce a real task path.
- [ ] Specify the Home icon/visual treatment using the existing Tabler Outlined `AppIcons` registry and app theme. Use icons as quick recognition cues beside visible labels, not icon-only destinations; keep one consistent size/alignment and mostly low-emphasis icon tint, reserving the existing gold primary treatment for the dominant guide action/selected state. Avoid a separate colored badge and heavy card for every capability. Give the guide launch a clear text label plus the Play icon; use a feature icon only when its meaning and destination are understandable in context. Confirm candidate glyphs (for example, Heroes, Items, Patch Notes, and guide launch) against the registry and test recognition rather than assuming a plausible-looking symbol communicates the intended feature. Keep icons within the established 24dp/18dp sizes and 48dp touch-target conventions; do not create custom glyphs or introduce a second icon family for visual novelty.
- [ ] Keep Home additive to the existing primary navigation. The app already has persistent Home, Heroes, Items, Patch Notes, and Settings destinations. NN/g describes a pure navigation hub as a pattern that can add a return-to-Home step, with its best fit being task-based apps where users usually follow one branch per session. Test an overview with useful previews/context and direct cross-links rather than routing every destination through Home.
- [ ] Decide the hierarchy between app discovery and guide launch using user research. Test first-use tasks (“What can this app do?” / “Where do I explore heroes?”) as well as returning-user tasks (“Launch my selected guide” / “Find the current patch notes”). Keep one dominant action for the most common task, with other useful destinations visually quieter but understandable.
- [ ] Decide whether the guide module’s default question is “Which role guide do you want?” or “Are you ready to launch your last selection?” Use task frequency and user research to choose; do not assume a one-size-fits-all answer. If a remembered selection is introduced, define how it is reset, persisted, and shown to be current before implementation.
- [ ] Evaluate moving the **persistent default role/playstyle for the floating guide** to Settings → Preferences → Floating guide. This is technically feasible: that existing Settings destination already owns floating-guide display mode, permission status, and guided setup. Distinguish a durable default from the per-match guide choice: if players change roles/playstyles frequently, requiring a trip into Settings could make the common launch task slower. Test this variant against the current Home selector before deciding.
  - If the preference moves, keep Home focused on the current selection and a clear launch action; provide a plainly labeled route to change the default, and define what happens when the selected role has no guide or its data is stale.
  - Move **configuration**, not the guide’s strategy/reference content. The win condition, hero picks, build, timeline, and mechanics describe how to play; they should remain in the Home/guide experience rather than being buried in Settings.
  - Define persistence, migration of the existing selection, app/overlay source of truth, reset behavior, and whether a session-specific override is supported. Add tests for setting the default, launching it, changing/resetting it, missing guides, and keeping the Home label in sync.
  - Acceptance: first-time and returning players can identify which guide will launch; changing a frequent per-match selection is no slower or less discoverable than before; deeper strategy remains reachable outside Settings.
- [ ] Give the Home one dominant action for the top task, while making the app’s other core areas recognizable as secondary paths. Check whether the persistent launch bar and in-card selection controls read as one coherent workflow; if guide launch is not the sole top task, compare a less dominant but still clear launch treatment. The launch action must remain identifiable when setup is incomplete.
- [ ] Review the position/playstyle controls specifically: confirm that visible options, terminology, selected state, and number of rows are understandable at compact widths and large text. If they dominate the first viewport, test a compact selector that still previews the current choice and lets players change it in one clear action. Do not switch to a dropdown solely to save vertical space if it makes choices harder to discover.
- [ ] Decide the minimum overview copy. It should answer “what can I do with MLBB Plus?” briefly for new users, without becoming a marketing paragraph; the current-guide module can separately show a one-sentence plan preview. Avoid repeating the same information in the overview, role selector, card title, and launch status.
- [ ] Audit metadata and alerts. Keep a stale/missing guide explanation actionable and understandable; show patch/update provenance at a quieter level when it is not required for the immediate decision.
- [ ] Group related details by a player’s question. For example, selection and the quick plan together; hero picks/build under a clearly named plan-details disclosure; in-match timing and mechanics under a separate strategy entry. Keep the path to a common answer shallow.
- [ ] Audit both disclosure **depth and count** against actual tasks and frequency. The current pattern can create paths like Home → Full plan → See all picks and Home → During the match → phase/mechanics accordion. NN/g notes that multiple secondary entry points can add complexity even without deep nesting; test whether both belong on Home or whether one concise Guide details destination is clearer. If people repeatedly need a detail, promote it or reduce a layer. Keep the common task path direct and avoid a third disclosure level unless task testing shows the staged sequence is necessary.
- [ ] Verify that disclosure headers remain useful when collapsed: their title/subtitle should say what is inside, and their state should be exposed to TalkBack. Do not rely on chevrons or color alone.
- [ ] Check for duplicate cards, repeated headings, redundant success states, and labels that merely restate the adjacent content. Prefer spacing/headings over another container when the visual grouping is already clear.

**Deliverable:** a one-page Home content map and annotated compact/wide wireframes showing the app overview, guide-launch module, existing navigation relationship, and content hierarchy, including first-use, setup-needed, ready, no-guide, stale-guide, and long-text states.

### Phase C — Copy and interaction refinement

- [ ] Write a small Home copy sheet: title, purpose/value line, role/position label, playstyle label, primary action, setup heading and permission explanations, summary, details labels, empty/stale states. Use the vocabulary players actually use in the target locale; do not assume direct translation of English game terms is clearer.
- [ ] Replace technical Android wording on the Home surface where possible with a brief user-facing explanation plus a specific fix action. Keep the full explanation on the guided setup screen. Never hide an unmet requirement or imply the app can grant a system permission itself.
- [ ] Make each action outcome explicit: what launches, what changes when a player selects a role, why a guide is unavailable, and where a settings action takes them. Preserve a visible recovery path for no-guide and stale-data cases.
- [ ] Check the expanded content on a real task, not just at rest. Expansion must not lose the user’s scroll position unexpectedly, expose a wall of text without headings, or make the collapse/return path hard to find.
- [ ] Check whether remembering disclosure state is useful and predictable. If the selected guide changes, do not carry an unrelated section’s expanded state into the new guide; if state is saved, make the behavior consistent across navigation/recreation.
- [ ] Avoid adding a permanent “expert” toggle by default. If experienced users still make repeated trips through the same disclosures, first consider making that frequently used item directly reachable or remembering a preference; validate the frequency before adding a mode.

### Phase D — Accessibility, adaptive layout, and resilience

- [ ] Verify TalkBack reading order: app purpose, current selection, actionable setup if needed, summary/details, and launch action. Labels should be meaningful when read out of visual context; selected and expanded states must be announced. Decorative icons should not add redundant announcements; icon-only controls need a clear accessible name.
- [ ] Check icon recognizability and findability in context: ask what representative participants expect a proposed glyph to mean, then test whether they can locate and use the labeled destination on the full Home screen. Replace or simplify symbols that mislead, and don’t count aesthetic preference alone as evidence of usability.
- [ ] Verify minimum Android touch targets, visible selected/focus states, adequate text and non-text contrast in light/dark themes, and that state is not conveyed by color alone.
- [ ] Test font scaling at 1.0, 1.3, 1.5, and 2.0; confirm labels and buttons wrap rather than clip, disclosures remain tappable, and launch controls do not obscure scroll content or focus.
- [ ] Test compact, medium, and expanded widths, portrait/landscape where supported, and long/localized labels. A wider layout should improve grouping and scan order—not simply expose every optional detail at once.
- [ ] Check loading, no data, missing role guide, stale guide, setup incomplete, setup complete, overlay already running, and failed launch states. Each state needs a clear next step and must not show contradictory status.
- [ ] Check keyboard/switch access and semantics where supported by the app’s existing accessibility test setup. Ensure every disclosure can open/close without a gesture that excludes assistive technology.

### Phase E — Implementation, testing, and delivery

- [ ] Run the focused Home UI tests and full `:app:testDebugUnitTest` suite, then `:app:lintDebug` using the repository’s supported JDK/Android SDK environment. Fix test or lint failures; do not mark verification complete because the tests were merely added.
- [ ] Add/adjust tests for: setup card omitted when ready and retained when action is needed; summary/details default state; details reveal and re-collapse; strategy reveal; selected role/playstyle semantics; current selection named in launch UI; no-guide/stale-guide behavior; and state isolation when switching guides.
- [ ] Run a manual device pass covering first launch with missing setup, a ready launch, a player who only wants to start, an experienced player looking up deeper detail, rotation/window resizing if supported, and TalkBack. Capture issues rather than relying only on screenshots.
- [ ] Use a quick “five-second” comprehension check with someone outside the project: after seeing Home briefly, ask what the app helps with and what they would do next. Follow with the task-based check from Phase A; visual polish alone is not acceptance.
- [ ] Compare results to the pre-change baseline. Report by cohort and task; keep conflicting findings visible. If the new disclosure saves visual attention but causes repeated hunting for frequently used content, adjust the default rather than insisting on the pattern.
- [ ] Update `support/docs/main/screens.md` only after the shipped layout/behavior is verified. Update test-tag documentation when tags change. Keep user-visible copy in resources and preserve existing data attribution/source-link behavior.
- [ ] Record test commands, environment limitations, device models/OS and unresolved issues in the delivery note. Do not claim a visual/device check that was not performed.

### Home screen definition of done

- [ ] A new/casual player can explain what MLBB Plus does, name or find its main capabilities, and identify a sensible next action without a walkthrough.
- [ ] The common guide-launch task completes without assistance in the agreed usability sample; setup blockers are explicit and recoverable.
- [ ] Heroes, Items, Patch Notes and other validated core destinations are discoverable from the overview without duplicating navigation without purpose.
- [ ] Optional strategy and build information is discoverable, clearly named, and does not dominate the default Home view.
- [ ] Experienced players can reach commonly needed details efficiently; no frequent task has been buried based only on an “advanced” label.
- [ ] No duplicated status, unexplained jargon, dead-end empty state, or visually competing primary action remains.
- [ ] Accessibility, responsive, automated-test, lint, and device checks above are recorded with pass/fail evidence; outstanding issues are listed rather than silently waived.

## 2. P1 — Account approval and signup release gate

**State:** email-confirmation approval was implemented on 2026-12-16. Remaining decisions and real-world verification are open. See `support/docs/main/setup.md` §7 for the account and recovery flow.

- [ ] Document the trusted approval/revocation process: who may approve, what evidence is accepted, how a revocation is issued, and how quickly it takes effect. Email confirmation proves mailbox access, not that the account owner is known to the organization.
- [ ] Decide whether signup remains open after the development/test phase and what the intended onboarding population is.
- [ ] Decide explicitly whether provider-verified Google sign-in should receive the same automatic approval as confirmed email/password signup. If not, change the approval rule with a migration and document the manual policy; do not treat this as a client-only choice.
- [ ] Create/configure the `com.mlbb.plus.debug` Android OAuth client using the debug signing certificate and run the Google sign-in device checklist: cancellation; new account; returning account; linking behavior for an existing password account; refresh after restart; sign-out/provider state; and confirmation that revocation wins on later sign-in.
- [ ] Run one end-to-end email delivery test with a non-team address: request signup, receive the message, follow its confirmation link, and verify approval appears only after confirmation. Record delivery outcome and any mailbox/link failure.
- [ ] Before broad onboarding, confirm that the configured mail provider and sending limits are appropriate for the expected volume; the current Gmail configuration is development/low-volume, not a production mail-service decision.

## 3. P1 — Dataset confidentiality decision

**State:** unresolved policy decision. Protected JSON/artwork is packaged in the APK and `DatasetStore.open()` can use bundled assets. The approval gate controls app/API access; it cannot make APK-contained bytes confidential.

- [ ] Decide and record whether the dataset is confidential or whether extraction from a distributed APK is an accepted limitation.
- [ ] If it is not confidential: explicitly accept the documented limitation and close this item; no code change is needed.
- [ ] If it is confidential: design and implement a release architecture that does not package protected records or silently fall back to them. Treat first-run connectivity, approved-account access, download completion, recovery and offline behavior as product requirements to resolve before implementation.
- [ ] If the architecture changes, validate the produced APK/AAB contents as a release gate; source-level checks alone do not prove packaged data is absent.

## 4. P2 — Storage retention rollout

**State:** one-off test cleanup and offline inventory tooling exist; recurring cleanup is drafted but is not deployed. Never delete Storage objects by deleting `storage.objects` rows directly.

- [ ] Review the proposed scheduled retention job’s permissions, retirement ordering, quiet-window protection, retry behavior, audit trail, and operator recovery procedure.
- [ ] Apply the reviewed migration to a non-production environment and verify behavior against the deployed schema and Storage API, including partial failure and activation/retirement race cases.
- [ ] Decide and document rollout/rollback and who monitors pending/failed runs. Confirm that scheduled workflow permissions/environment rules allow the job to run unattended only as intended.
- [ ] Deploy the migration/job, verify a scheduled run completes, then monitor retained generations, failed/pending deletions, and staged/unregistered prefixes. Keep manual review for prefixes outside the registered-generation policy.

## 5. Device verification still owed

- [ ] Verify patch-notes scroll restoration on a device; confirm it survives the intended navigation/return path or fix it. Re-run and document the timed “find Masha’s EXP build” task against the current information architecture.
- [ ] Walk through setup end to end: launch without overlay permission → follow the guided path → grant permission in Android settings → return → launch successfully. Include denied/back/revoked cases if feasible.
- [ ] Verify the approved-account sign-out round trip on device and confirm protected screens close when access is revoked.
- [ ] Complete the Home-specific device checks in §1 Phase E before treating the current progressive-disclosure change as shipped.

**Verified code/infra review notes (2026-12-16):**

- `AppIcons.kt` already exposes Tabler Outlined glyphs for existing destinations and actions (`House`, `UserGroup`, `LayerGroup`, `ClockRotateLeft`, `Gear`, `Play`, `BookOpen`, `TriangleExclamation`, `ShieldHalved`, `Bolt`, `Trophy`, `CircleXmark`, `Star`, `WandMagicSparkles`, `CartShopping`, `MobileScreenButton`). Any future Home overview capability glyph still needs recognition/findability testing with players.
- Current disclosure paths: `Home → Full plan → See all N` (when `heroes.size > 3`, otherwise wrapped inline) and `Home → During the match → phase / mechanics / common mistakes`.
- Implemented on 2026-12-16: `HomeExploreSection` (quiet hybrid overview with live Heroes/Items/Patch/Knowledge Base rows and fallbacks) now sits below **During the match** (or inside the supporting pane on ≥840dp layouts). Still awaiting Phase A usability evidence before changing: moving persistent default role/playstyle to Settings → Floating guide and flattening the two-step strategy/mechanics disclosure.
- Read-only Supabase review for §4 (live project `gtevquouqrbubcimpnmn`): migration `20261215190000_dataset_retention.sql` is **not deployed** yet (latest applied migration is `20261216110352_dataset_email_confirmation_approval`); `dataset_generations` currently has 3 `committed` and 6 `retired` rows; no Supabase database branches exist (`list_branches` returned empty); GitHub environment `private-dataset-publish` has no protection rules (unattended cron runs are enabled); scheduled `Supabase` run `49832984277` passed the `pglite` and `embedded-postgres` verification step and failed the live cleanup step. All three code-level retention gaps found in the initial review were fixed in git on 2026-12-16 (append-only `dataset_gc_events` audit table, immutable `gc_completed_at` trigger + idempotent `dataset_gc_complete`, and per-candidate failure isolation in `dataset_recurring_cleanup.py` with `support/supabase/README.md` runbook), verified locally against `@electric-sql/pglite@0.6.3`, `embedded-postgres@17.12.0-beta.19`, and `test_recurring_cleanup.py`. Remaining §4 items require a non-production Supabase branch/environment, environment protection/monitoring ownership, and live deployment approval.
- Operational SQL runbook for §2 (`public.dataset_access_approvals` inspect/approve/revoke and `disable_signup`) was added to `support/docs/main/setup.md` §7. No live Supabase configuration, migration, or auth policy was modified; §2 (`site_url`/`uri_allow_list` are `mlbbplus://auth/reset`, `mailer_autoconfirm` is `false`, `external_google_enabled` is `true`, `external_google_skip_nonce_check` is `false`, `smtp_host` is `smtp.gmail.com:587`) and §3 remain owner policy decisions / external setup.

## 6. Product ideas — uncommitted backlog, not delivery commitments

These items are not part of the Home UX release plan. Prioritize only after the release gates and user research above; each requires its own scope, privacy/policy review, and acceptance criteria.

### Candidate next capabilities

- [ ] **Unified overlay host:** one bubble entry point and shared lifecycle for the current guide and any future widgets; preserve timers on view switching, avoid duplicate windows, retain explicit dismiss/Stop controls, and test touch-through/visibility on devices.
- [ ] **Shared match context and freshness:** stable local hero/role/guide selection across app and overlay, explicit reset and missing-ID behavior, and honest patch/source/freshness messaging. Avoid divergent copies of mutable state.
- [ ] **Manual draft companion:** editable ally/enemy slots and supported relationship data from existing IDs only; no assumed lobby detection or unsupported “best pick” score. Show missing data as missing and keep provenance visible.
- [ ] **In-game hero reference:** optional context-hero build/skill sheet within the existing overlay host, manually opened/dismissed, bounded in size, with no new bubble and no interference with game controls.
- [ ] **Personal builds:** local, editable item orders keyed by stable IDs, separate from replaceable catalogue data; preserve unresolved/removed items, support migration/deletion, and label any prices as estimates rather than live gold.
- [ ] **Practice goals and journal:** optional player-entered goals and match notes/results, clearly self-reported, local by default, editable/deletable, versioned and covered by data deletion/retention behavior.
- [ ] **Personal trends and patch watchlist:** only calculate from user-entered records, display denominators/sample size and unknown results, avoid causal or skill claims, and link changes to available patch data.
- [ ] **Automated match history, live state, highlight capture, draft detection, or build import:** research only. Do not promise or build until an authorized data source, permission model, game/platform policy review, privacy design, and technical feasibility are documented. Do not collect game credentials, scrape, modify the game client, simulate game actions, or access hidden state.

## References checked against the Home UX plan

**Cross-check outcome (2026-12-16):** the sources support a Home that both orients users and helps them reach priority tasks, but do not imply that every app needs a dashboard or that all destinations should be repeated on Home. The plan includes four safeguards: (1) audit disclosure depth against common tasks so nested accordions do not become a maze; (2) test with both new and experienced users; (3) keep the overview additive to the existing persistent navigation rather than making Home a mandatory navigation hub; and (4) treat icons as labeled, tested supporting cues rather than decoration or substitutes for wording. Progressive disclosure is a hypothesis for reducing competition, not a rule to hide anything labelled “advanced.” Keep high-frequency content readily available and use observed tasks/frequency to decide what stays on the default surface. Material’s hierarchy guidance supports emphasis through size, placement, spacing, containment, and restrained color; use that to create one clear focal action instead of styling every module as equally prominent. The NN/g homepage article is web-specific; use only its transferable advice about purpose, hierarchy, scanability and simplicity. The Think with Google mobile-app report is an older 2015 expert review and explicitly excludes gaming apps, so treat it as adjacent mobile guidance, not game-specific evidence. The icon guidance does not decide which glyph best represents MLBB Plus features: test the actual Tabler candidates with players in and out of context.

- [NN/g — Homepage Design: 5 Fundamental Principles](https://www.nngroup.com/articles/homepage-design-principles/) — clarity, scannability, prioritized tasks and simplicity. Web-specific; apply principles, not website patterns.
- [Think with Google — Mobile App UX Principles (2015)](https://www.thinkwithgoogle.com/_qs/documents/2081/Mobile_App_UX_Principles_3.pdf) — app Home should support priority tasks, make the app’s purpose/journeys clear, and keep secondary content from competing by default. Expert review, not a user study; gaming/social/messaging were excluded.
- [NN/g — Basic Patterns for Mobile Navigation](https://www.nngroup.com/articles/mobile-navigation-patterns/) — explains the trade-offs of a navigation hub: it can fit task-based apps with one branch per session, but can add a return-to-Home step; useful for deciding how Home relates to the app’s persistent tabs.
- [NN/g — Progressive Disclosure](https://www.nngroup.com/articles/progressive-disclosure/) — keep core tasks visible, defer secondary detail, label disclosure clearly, and use actual feature frequency to decide what belongs in each layer.
- [Material Design 3 — Usability](https://m3.material.io/foundations/usability) — hierarchy, one primary task, grouping, reducing visual overload, and iterative testing.
- [Android Developers — What a great user experience looks like](https://developer.android.com/quality/user-experience) — Android platform quality guidance, including designing onboarding for target audiences (which may include new and expert users), localization, adaptive form factors, accessibility, and using whitespace/color/images to express hierarchy.
- [Tabler — Icon design guide](https://tabler.io/icons/icon-design-guide) — the icon set’s shared 24px canvas, consistent 2px stroke, padding, and shape rules support the app’s existing coherent outlined style. Follow the library’s established visual language; do not invent a second glyph style for Home.
- [Material Design 3 — Icons](https://m3.material.io/styles/icons/applying-icons) — recommends visible labels when icon meaning is abstract or navigation-related, and adequate size/space for recognition and interaction. These general principles apply to the app’s Tabler icons; Material’s icon assets themselves are not the app’s icon set.
- [Material Design 3 — Icon buttons](https://m3.material.io/components/icon-buttons/guidelines) — use visual emphasis sparingly to distinguish key actions; don’t make every icon/button equally prominent.
- [NN/g — Icon Usability](https://www.nngroup.com/articles/icon-usability/) — icons beyond a few familiar symbols are often ambiguous; pair them with visible text labels and test what users think they mean.
- [NN/g — Usability Testing of Icons](https://www.nngroup.com/articles/icon-testing/) — distinguish recognition testing from full-screen findability/information-scent testing; check whether users understand the symbol and can locate the labeled action in context.
- [NN/g — 10 Usability Heuristics](https://www.nngroup.com/articles/ten-usability-heuristics/) — plain language, recognition over recall, minimalist design, and flexibility for experienced users.
- [NN/g — Vanguard Mobile App case study](https://www.nngroup.com/articles/vanguard-mobile-app/) — example of serving basic and advanced needs through a summary-first mobile experience; also a reminder to validate whether power users can still reach what they need.
