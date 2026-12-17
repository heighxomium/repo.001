# MLBB Plus — open work

**Last reviewed:** 2026-12-17

**Rule for this file:** it contains unfinished work only. Completed checkboxes and superseded plans have been removed. Historical decisions and shipped behavior belong in Git history and `support/docs/main/`.

Closed and pruned sections/items:
- Former Home screen UX section (`P0 — Validate and refine the Home screen UX`): closed and pruned at the owner's request on 2026-12-16 (no usability study or physical device pass claimed).
- Former account approval & signup release gate (`P1 — Account approval and signup release gate`): closed and pruned on 2026-12-16; owner policy decisions are recorded in `support/docs/main/setup.md` §7, and the OAuth debug-client/device-checklist and non-team email delivery testing items were marked done at the owner's direction (not executed in this sandbox).
- Former dataset confidentiality verification section (`P1 — Dataset confidentiality verification`, policy decided 2026-12-16: `.json` dataset files only; `.webp` image assets remain bundled by design): implementation merged via PR #173 (`43ab67b`), CI/release build verified in `Worker (Main)` run `49986057728` (`v.2026.1217.1081.49986057728`), and real-device checks marked done and pruned on 2026-12-17 at the owner's confirmation (not executed in this sandbox).
- Former device verification section (`Device verification still owed`): approved-account sign-out/revocation check, patch-notes scroll restoration / timed “find Masha’s EXP build” task, and end-to-end overlay setup walkthrough all marked done and pruned on 2026-12-17 at the owner's confirmation (not executed in this sandbox).

## 1. P2 — Storage retention rollout

**State:** one-off test cleanup and offline inventory tooling exist; recurring cleanup is drafted but is not deployed. Never delete Storage objects by deleting `storage.objects` rows directly.

- [ ] Review the proposed scheduled retention job’s permissions, retirement ordering, quiet-window protection, retry behavior, audit trail, and operator recovery procedure.
- [ ] Apply the reviewed migration to a non-production environment and verify behavior against the deployed schema and Storage API, including partial failure and activation/retirement race cases.
- [ ] Decide and document rollout/rollback and who monitors pending/failed runs. Confirm that scheduled workflow permissions/environment rules allow the job to run unattended only as intended (note: PR #175 also attaches `environment: private-dataset-publish` to `release.yml` → `build`, so adding required reviewers to that environment would also pause release builds).
- [ ] Deploy the migration/job, verify a scheduled run completes, then monitor retained generations, failed/pending deletions, and staged/unregistered prefixes. Keep manual review for prefixes outside the registered-generation policy.

**Verified code/infra review notes (2026-12-16):**

- Read-only Supabase review (live project `gtevquouqrbubcimpnmn`): migration `20261215190000_dataset_retention.sql` is **not deployed** yet (latest applied migration is `20261216110352_dataset_email_confirmation_approval`); `dataset_generations` currently has 3 `committed` and 6 `retired` rows; no Supabase database branches exist (`list_branches` returned empty); GitHub environment `private-dataset-publish` has no protection rules (`protection_rules: []`, `deployment_branch_policy: null`; unattended cron runs are enabled); scheduled `Supabase` run `49832984277` passed the `pglite` and `embedded-postgres` verification step and failed the live cleanup step. All three code-level retention gaps found in the initial review were fixed in git on 2026-12-16 (append-only `dataset_gc_events` audit table, immutable `gc_completed_at` trigger + idempotent `dataset_gc_complete`, and per-candidate failure isolation in `dataset_recurring_cleanup.py` with `support/supabase/README.md` runbook), verified locally against `@electric-sql/pglite@0.6.3`, `embedded-postgres@17.12.0-beta.19`, and `test_recurring_cleanup.py`. Remaining items require a non-production Supabase branch/environment, environment protection/monitoring ownership, and live deployment approval.

## 2. Known warnings and deferred items (Batches 1–4)

Moved out of `history.md` (2026-12-17) so active warnings and deferred refactoring follow-ups live here with the rest of open work.

- [ ] **Locate and fix Compose lint warning (`ci: .github#241`):** `Modifier parameter should be the first optional parameter` appeared on PRs `#177`–`#180`, but regex scans did not locate the offending composable yet; inspect the Gradle lint XML/HTML report in CI to find and reorder the parameter.
- [ ] **Review Android manifest/SDK lint advisories (PRs `#177`–`#180`):** `enableOnBackInvokedCallback` is API 33+ while `minSdk` is `29` (`ci: .github#174`), and `targetSdk` emits a newer-version advisory (`ci: .github#152`).
- [ ] **Evaluate 7 dependency update notices (PRs `#177`–`#180`):** `io.coil-kt.coil3:coil-compose` `3.6.3` → `3.7.0`, `org.jetbrains.kotlin.plugin.serialization` `2.4.21` → `2.5.0`, `org.jetbrains.kotlin.plugin.compose` `2.4.21` → `2.5.0`, `androidx.compose:compose-bom` `2026.11.01` → `2026.12.00`, `androidx.core:core-ktx` `1.19.1` → `1.20.0`, `com.android.application` (AGP) `9.1.1` → `9.5.3`, and Gradle `9.3.1` → `9.9.4`.
- [ ] **Configure dataset-publish secrets on `private-dataset-publish`:** every post-merge `build` job on PRs `#177`–`#180` logged `SUPABASE_URL and/or SUPABASE_SECRET_KEY are not configured; skipping the dataset publish` (`build: .github#34`). Release page APK publication is unaffected.
- [ ] **Future file-size decomposition candidates (files >500 lines):** `HeroDetailScreen.kt` (739), `OverlayWidgets.kt` (679), `JsonLoader.kt` (628, trimmed in Batch 4C), `BackgroundStartSettings.kt` (627), `DatasetStore.kt` (626), `ItemDetailScreen.kt` (625), `KnowledgeBaseScreen.kt` (624), `AccessGateScreen.kt` (620, trimmed in Batch 4B), `AppComponents.kt` (600), `Models.kt` (588), `AcademyComponents.kt` (583), `DatasetSessionManager.kt` (575), `JetOverlay.kt` (574), `SettingsSubScreens.kt` (571), and `HomeSections.kt` (544, trimmed in Batch 4A).
- [ ] **On-device / emulator UI verification for PRs `#176`–`#180`:** visual rendering, spacing, and accessibility behavior were not exercised in the headless CI/authoring sandbox.

## 3. Product ideas — uncommitted backlog, not delivery commitments

These items are uncommitted backlog ideas. Prioritize only after the retention rollout above; each requires its own scope, privacy/policy review, and acceptance criteria.

### Candidate next capabilities

- [ ] **Unified overlay host:** one bubble entry point and shared lifecycle for the current guide and any future widgets; preserve timers on view switching, avoid duplicate windows, retain explicit dismiss/Stop controls, and test touch-through/visibility on devices.
- [ ] **Shared match context and freshness:** stable local hero/role/guide selection across app and overlay, explicit reset and missing-ID behavior, and honest patch/source/freshness messaging. Avoid divergent copies of mutable state.
- [ ] **Manual draft companion:** editable ally/enemy slots and supported relationship data from existing IDs only; no assumed lobby detection or unsupported “best pick” score. Show missing data as missing and keep provenance visible.
- [ ] **In-game hero reference:** optional context-hero build/skill sheet within the existing overlay host, manually opened/dismissed, bounded in size, with no new bubble and no interference with game controls.
- [ ] **Personal builds:** local, editable item orders keyed by stable IDs, separate from replaceable catalogue data; preserve unresolved/removed items, support migration/deletion, and label any prices as estimates rather than live gold.
- [ ] **Practice goals and journal:** optional player-entered goals and match notes/results, clearly self-reported, local by default, editable/deletable, versioned and covered by data deletion/retention behavior.
- [ ] **Personal trends and patch watchlist:** only calculate from user-entered records, display denominators/sample size and unknown results, avoid causal or skill claims, and link changes to available patch data.
- [ ] **Automated match history, live state, highlight capture, draft detection, or build import:** research only. Do not promise or build until an authorized data source, permission model, game/platform policy review, privacy design, and technical feasibility are documented. Do not collect game credentials, scrape, modify the game client, simulate game actions, or access hidden state.
