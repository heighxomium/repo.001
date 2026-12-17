# MLBB Plus — open work

**Last reviewed:** 2026-12-16

**Rule for this file:** it contains unfinished work only. Completed checkboxes and superseded plans have been removed. The former Home screen UX section (`P0 — Validate and refine the Home screen UX`) was closed and pruned at the owner's request on 2026-12-16 (no usability study or physical device pass claimed). The former account approval & signup release gate (`P1 — Account approval and signup release gate`) was closed and pruned on 2026-12-16: owner policy decisions are recorded in `support/docs/main/setup.md` §7, and the OAuth debug-client/device-checklist and non-team email delivery testing items were marked done at the owner's direction (not executed in this sandbox). The approved-account sign-out and revocation device check was also marked done and pruned on 2026-12-17 at the owner's confirmation (not executed in this sandbox). Historical decisions and shipped behavior belong in Git history and `support/docs/main/`.

## 1. P1 — Dataset confidentiality verification

**Policy decided (2026-12-16):** the confidential contents are the `.json` dataset files (`75` files) only. Image assets (`.webp`, `1055` files) are **not** confidential and remain bundled in release APKs/AABs by design. Implementation is complete in the workspace on 2026-12-16 (`app/build.gradle.kts` `PrepareReleaseAssetsTask`, `DatasetStore` fail-closed mode, `MainActivity` auto-sync/reload/lock clearing, `AppNavHost` retry UX, and `hardening_lanes.py` APK/AAB `.json` release gate); see `support/docs/main/hardening.md`.

**Still unfinished:**

- [ ] **CI and device verification of release artifacts:** once pushed/built on Android CI, verify `prepareReleaseAssets` under Gradle configuration cache, confirm `hardening_lanes.py` passes against the produced release APK and AAB (zero `.json` entries, image assets still bundled and `BundledAssets.verify()` stays `INTACT`), and verify first-run approved download, offline failure/retry, warm offline launch (installed generation), and lock-transition snapshot clearing on a real device.

## 2. P2 — Storage retention rollout

**State:** one-off test cleanup and offline inventory tooling exist; recurring cleanup is drafted but is not deployed. Never delete Storage objects by deleting `storage.objects` rows directly.

- [ ] Review the proposed scheduled retention job’s permissions, retirement ordering, quiet-window protection, retry behavior, audit trail, and operator recovery procedure.
- [ ] Apply the reviewed migration to a non-production environment and verify behavior against the deployed schema and Storage API, including partial failure and activation/retirement race cases.
- [ ] Decide and document rollout/rollback and who monitors pending/failed runs. Confirm that scheduled workflow permissions/environment rules allow the job to run unattended only as intended.
- [ ] Deploy the migration/job, verify a scheduled run completes, then monitor retained generations, failed/pending deletions, and staged/unregistered prefixes. Keep manual review for prefixes outside the registered-generation policy.

## 3. Device verification still owed

- [ ] Verify patch-notes scroll restoration on a device; confirm it survives the intended navigation/return path or fix it. Re-run and document the timed “find Masha’s EXP build” task against the current information architecture.
- [ ] Walk through setup end to end: launch without overlay permission → follow the guided path → grant permission in Android settings → return → launch successfully. Include denied/back/revoked cases if feasible.

**Verified code/infra review notes (2026-12-16):**

- Read-only Supabase review for §2 (live project `gtevquouqrbubcimpnmn`): migration `20261215190000_dataset_retention.sql` is **not deployed** yet (latest applied migration is `20261216110352_dataset_email_confirmation_approval`); `dataset_generations` currently has 3 `committed` and 6 `retired` rows; no Supabase database branches exist (`list_branches` returned empty); GitHub environment `private-dataset-publish` has no protection rules (unattended cron runs are enabled); scheduled `Supabase` run `49832984277` passed the `pglite` and `embedded-postgres` verification step and failed the live cleanup step. All three code-level retention gaps found in the initial review were fixed in git on 2026-12-16 (append-only `dataset_gc_events` audit table, immutable `gc_completed_at` trigger + idempotent `dataset_gc_complete`, and per-candidate failure isolation in `dataset_recurring_cleanup.py` with `support/supabase/README.md` runbook), verified locally against `@electric-sql/pglite@0.6.3`, `embedded-postgres@17.12.0-beta.19`, and `test_recurring_cleanup.py`. Remaining §2 items require a non-production Supabase branch/environment, environment protection/monitoring ownership, and live deployment approval.
- §1 (`P1 — Dataset confidentiality`) policy is resolved (`.json` datasets only; `.webp` image assets stay bundled by design) and implemented in the workspace on 2026-12-16; only CI and device verification of the produced release APK/AAB remain.

## 4. Product ideas — uncommitted backlog, not delivery commitments

These items are uncommitted backlog ideas. Prioritize only after the release gates and device verification above; each requires its own scope, privacy/policy review, and acceptance criteria.

### Candidate next capabilities

- [ ] **Unified overlay host:** one bubble entry point and shared lifecycle for the current guide and any future widgets; preserve timers on view switching, avoid duplicate windows, retain explicit dismiss/Stop controls, and test touch-through/visibility on devices.
- [ ] **Shared match context and freshness:** stable local hero/role/guide selection across app and overlay, explicit reset and missing-ID behavior, and honest patch/source/freshness messaging. Avoid divergent copies of mutable state.
- [ ] **Manual draft companion:** editable ally/enemy slots and supported relationship data from existing IDs only; no assumed lobby detection or unsupported “best pick” score. Show missing data as missing and keep provenance visible.
- [ ] **In-game hero reference:** optional context-hero build/skill sheet within the existing overlay host, manually opened/dismissed, bounded in size, with no new bubble and no interference with game controls.
- [ ] **Personal builds:** local, editable item orders keyed by stable IDs, separate from replaceable catalogue data; preserve unresolved/removed items, support migration/deletion, and label any prices as estimates rather than live gold.
- [ ] **Practice goals and journal:** optional player-entered goals and match notes/results, clearly self-reported, local by default, editable/deletable, versioned and covered by data deletion/retention behavior.
- [ ] **Personal trends and patch watchlist:** only calculate from user-entered records, display denominators/sample size and unknown results, avoid causal or skill claims, and link changes to available patch data.
- [ ] **Automated match history, live state, highlight capture, draft detection, or build import:** research only. Do not promise or build until an authorized data source, permission model, game/platform policy review, privacy design, and technical feasibility are documented. Do not collect game credentials, scrape, modify the game client, simulate game actions, or access hidden state.
