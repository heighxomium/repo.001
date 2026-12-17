# MLBB Plus — open work (grouped into major batches)

**Last reviewed:** 2026-12-17

**Rule for this file:** unfinished work only. Completed checkboxes and superseded plans have been removed. Historical decisions and shipped behavior belong in Git history, [`history.md`](history.md), and `support/docs/main/`.

**Core values every batch enforces:** **Efficient** · **Future-Proof** · **Robust** · **Quality** · **Flexible**.

**Scan provenance:** Kotlin/Python/Gradle/Manifest/Workflow findings come from the `drafnir 0.1.0` audit (`heighxomium/repo.cdn` `820414b13ca85660ef1d99387e4eff3868c5d006`, `12` skills fetched via `drafnir get`: `data-modeling-and-json`, `dependency-and-gradle-management`, `kotlin-android-architecture`, `kotlin-codebase-optimization`, `local-storage-room-datastore`, `localization-and-strings`, `performance-and-accessibility`, `python`, `refactor-loop`, `runner-and-ci`, `security-hardening`, `state-management`). Covered `102` main Kotlin files (`26,195` lines), `36` non-test Python scripts, `app/build.gradle.kts`, `gradle/libs.versions.toml`, `AndroidManifest.xml`, `app/src/main/res/values/strings.xml` (`478` entries), and `.github/workflows/*.yml`.

**Closed and pruned sections:**
- Former Home screen UX (`P0`): closed and pruned at the owner's request on 2026-12-16 (no usability study or physical device pass claimed).
- Former account approval & signup release gate (`P1`): closed and pruned on 2026-12-16; owner policy decisions live in `support/docs/main/setup.md` §7. OAuth debug-client/device-checklist and non-team email delivery items marked done at owner direction (not executed in this sandbox).
- Former dataset confidentiality verification (`P1`, policy decided 2026-12-16: `.json` dataset files only; `.webp` assets stay bundled): merged via PR #173 (`43ab67b`), verified in `Worker (Main)` run `49986057728` (`v.2026.1217.1081.49986057728`), real-device checks marked done and pruned on 2026-12-17 at owner confirmation (not executed in this sandbox).
- Former device verification section: approved-account sign-out/revocation, patch-notes scroll restoration / timed "find Masha's EXP build" task, and end-to-end overlay setup walkthrough marked done and pruned on 2026-12-17 at owner confirmation (not executed in this sandbox).
- Batch 1 (quick hygiene & CI safety guardrails): shipped on 2026-12-17 and pruned (unused imports in `GuideControls.kt`, 4 dead `settings_advanced_*` strings, 3 extracted copy/clipboard labels + `HARDCODED_BASELINE` ratcheted `71` → `32`, `deploy_private_dataset.py` `timeout=60`, `supabase.yml` `timeout-minutes: 10` on `edge-tests`/`function-drift` + `setup-python@v7` unification + regression tests, and `HomeLaunchBar` `modifier` parameter ordering fix for `ci: .github#241`).
- Batch 2 (locale, deletion robustness, notifications & state safety): shipped on 2026-12-17 and pruned (all `57` bare `.lowercase()`/`.uppercase()` calls across `27` Kotlin files migrated to `Locale.ROOT` + Turkish-locale `LocaleSafetyTest`; `DatasetSessionManager.kt:499` silent `runCatching` replaced with `CancellationException`-safe `try/catch` + redacted `Diag.dataset.w` + `AccountUiState.DeletedLocalCleanupFailed` warning UI + unit tests; `DatasetSessionManager.signOut()` moved `SecureSessionStore.clear()` onto `Dispatchers.IO` so zero `.commit()` calls remain on the main thread; non-saveable `remember` states audited and intentionally kept ephemeral; Android 13+ one-time `POST_NOTIFICATIONS` request added in `MainActivity.launchWidget()`; `a11y_hero_usage` converted to `<plurals>`).
- Batch 3 (partial — supply-chain SHA pinning, patch fallback parity, plural fix & unit tests): shipped on 2026-12-17 and pruned (`29/29` external GitHub Actions pinned to 40-char SHAs across `release.yml`, `supabase.yml`, and `.github/actions/android-setup/action.yml` + regression assertions in `test_supabase_workflow.py` and `test_release_dispatch.py`; `validate_assets.py` enforces `Models.kt` `FALLBACK_*_PATCH_VERSION` parity with `patches/latest.json`; `access_password_hint` converted to `<plurals>`; added `SecuritySignalsTest`, `WidgetBootReceiverTest`, `AppViewModelFactoryTest`, `HeroTierBadgeTest`, and `GuideControlsTest`; `BootApprovalWaitTest.kt` already existed). Left open below: separate toolchain/SDK upgrade PR (requires Maven Google access / compatibility testing) and remaining 5 heavy UI/service test gaps.
- Batch 4 (Patch Notes UI/UX overhaul, Phases 0–4): shipped on 2026-12-17 and pruned (`LaneIcon.kt` extracted to `ui/components/` with `normalizeLaneKey()`; additive `skillIds` schema path + `equipmentChanges` parsing; pure `PatchNotesFormatting.kt` with tokenized `classifyPatchType()`, data-driven `PatchTabDescriptor`, 3-tier `resolveAffectedSkills()` fixing Popol & Kupa `9430` vs `9440`, `buildPatchNotesUiState()`; `LazyColumn` + `rememberLazyListState()` + hoisted `listSaver` `collapsedKeys`; `48 dp` hero/item portraits with `LaneIcon` micro-badge and chained `PatchItemPortrait`; `drawBehind` left accent bar split for compound types; `AtAGlanceCard` quick-jump strip; dynamic `FilterChipRow` with empty recovery; O(1) bulk collapse/expand; affected-skill icon pills + `tnum` `old → new` diff bullets + `Impact` callout; `MetaByLaneCard` `LazyRow` tappable portraits; aligned `OverlayCoverageCard`; empty-state cards; soft `validate_assets.py` `skillsAffected` warning; `heroes_result_count` converted to `<plurals>`; `icons.md`, `screens.md` §6, and `structure.md` synced). On-device screenshot verification remains under Batch 7.

---

## Batch Roadmap

| Batch | Focus | Core Values | Risk | Typical Size | Gate / Owner |
|---|---|---|---|---|---|
| **Batch 3 (rem.)** | Toolchain/SDK upgrades & 5 remaining heavy UI/service test gaps | Future-Proof · Robust · Quality | Medium | 2 PRs | Code + CI + Maven |
| **Batch 5** | Architecture, Compose stability & oversized file splits (Kotlin + Python) | Efficient · Future-Proof · Flexible | Medium | Multi-PR | Code + CI + docs |
| **Batch 6** | Ops, secrets & P2 storage retention rollout | Robust · Future-Proof | High (live) | Infra + SQL | Owner / live Supabase |
| **Batch 7** | On-device & emulator QA verification | Quality · Robust | Low | Manual | Device / owner |
| **Batch 8** | Uncommitted product backlog (ideas only) | Flexible · Future-Proof | TBD | Post-Batch 6 | Owner scope decision |

---

## Batch 3 (remaining) — Toolchain/SDK upgrade PR & heavy UI/service test gaps

*Deferred intentionally from the Batch 3 hardening PR: Gradle/Maven upgrades require `maven.google.com` verification and isolated compatibility testing, and `tools:targetApi="33"` on `<application>` was avoided as an overly broad lint suppression.*

- [ ] **Review Android manifest/SDK lint advisories (PRs `#177`–`#189`):** `enableOnBackInvokedCallback` is API 33+ while `minSdk` is `29` (`ci: .github#174`, harmlessly ignored on API 29–32), and `targetSdk` (`36`) emits a newer-version advisory (`ci: .github#152`).
- [ ] **Dedicated toolchain & dependency upgrade PR (`7` notices + transitive `androidx.fragment`):** `io.coil-kt.coil3:coil-compose` `3.6.3` → `3.7.0`, `org.jetbrains.kotlin.plugin.serialization` `2.4.21` → `2.5.0`, `org.jetbrains.kotlin.plugin.compose` `2.4.21` → `2.5.0`, `androidx.compose:compose-bom` `2026.11.01` → `2026.12.00`, `androidx.core:core-ktx` `1.19.1` → `1.20.0`, `com.android.application` (AGP) `9.1.1` → `9.5.3`, Gradle `9.3.1` → `9.9.4`, and align transitive `androidx.fragment` ≥ `1.3.0` (so `ComponentActivity.registerForActivityResult` can be used without `InvalidFragmentVersionForActivityResult`).
- [ ] **Close remaining `5` test coverage gaps:** `ui/WidgetOverlayService.kt`, `ui/navigation/AppNavHost.kt`, `ui/screens/AccessGateSections.kt`, `ui/widgets/MiniSpellCluster.kt`, and `MLBBPlusApplication.kt`.

---

## Batch 5 — Architecture, Compose stability & oversized file decomposition

*Goal: keep both Kotlin and Python codebases modular, fast to recompose, cleanly layered, and easy to evolve.*

- [ ] **Configure Compose stability (`@Immutable`/`@Stable` + compiler config):** only `1` `@Immutable`/`@Stable` annotation and `0` `derivedStateOf` calls exist across `102` Kotlin files, with no `stabilityConfigurationFiles` in `app/build.gradle.kts`. Add a Compose stability config (or `@Immutable` on snapshot/UI models in `Models.kt` / `ui/model/`) and audit scroll/filter derivations in large screens.
- [ ] **Decouple `ui/screens/` from `ui/model/access/` UI contracts:** `6` screen files (`AccessGateScreen.kt`, `AccessGateSections.kt`, `AccountScreen.kt`, `SettingsScreen.kt`, `SettingsSections.kt`, `SettingsSubScreens.kt`) import `AccountActions`, `AccountNotice`, `AccountUiState`, `DatasetAccessUiState`, `MIN_PASSWORD_LENGTH`, `validEmail`, `validCredentials`, `reportedByRecovery`, `reportedByDeletion` directly from the networking/storage `access/` package. Move pure UI contracts into a dedicated contract package (e.g., `ui/state/`).
- [ ] **Evaluate shared explorer/detail primitives:** compare `HeroesScreen.kt` / `ItemsScreen.kt` (sort-menu state, filter scaffolding, count headers) and `HeroDetailScreen.kt` / `ItemDetailScreen.kt`; extract small parameterized helpers only where behavior matches identically.
- [ ] **Decompose `15` oversized Kotlin files (>500 lines):** `HeroDetailScreen.kt` (739), `OverlayWidgets.kt` (679), `JsonLoader.kt` (628, trimmed in Batch 4C), `BackgroundStartSettings.kt` (627), `DatasetStore.kt` (626), `ItemDetailScreen.kt` (625), `KnowledgeBaseScreen.kt` (624), `AccessGateScreen.kt` (620, trimmed in Batch 4B), `AppComponents.kt` (600), `Models.kt` (588), `AcademyComponents.kt` (583), `DatasetSessionManager.kt` (575), `JetOverlay.kt` (574), `SettingsSubScreens.kt` (571), and `HomeSections.kt` (544, trimmed in Batch 4A). Update `support/docs/main/structure.md` per split.
- [ ] **Decompose `9` oversized Python scripts (>400 lines):** `support/scripts/validation/validate_assets.py` (1,702 — group modularly by contract family: catalog, academy, icons, patches, attribution), `support/scripts/datasets/build_academy_assets.py` (1,323), `support/scripts/datasets/build_hero_enrichment.py` (897), `support/scripts/datasets/build_image_assets.py` (757), `support/scripts/delivery/private_dataset_publish.py` (592), `support/scripts/probes/delivery_probes.py` (554), `support/scripts/datasets/build_hero_rankings.py` (548), `support/scripts/probes/storage_probes.py` (514), and `support/scripts/security/hardening_lanes.py` (460). Keep existing Python test suite green.

---

## Batch 6 — Ops, secrets & P2 storage retention rollout (owner / live-env gated)

*Goal: finish live private-dataset publishing configuration and deploy recurring Storage retention safely. Never delete Storage objects by deleting `storage.objects` rows directly.*

- [ ] **Configure dataset-publish secrets on `private-dataset-publish`:** every post-merge `build` job on PRs `#177`–`#180` logged `SUPABASE_URL and/or SUPABASE_SECRET_KEY are not configured; skipping the dataset publish` (`build: .github#34`). Release page APK publication is unaffected.
- [ ] **Review scheduled retention job:** permissions, retirement ordering, quiet-window protection, retry behavior, audit trail, and operator recovery procedure.
- [ ] **Apply `20261215190000_dataset_retention.sql` to a non-production environment** and verify against the deployed schema and Storage API, including partial failure and activation/retirement race cases.
- [ ] **Decide rollout/rollback, monitoring ownership, and environment rules:** note PR #175 attaches `environment: private-dataset-publish` to `release.yml` → `build`, so adding required reviewers to that environment would also pause release builds.
- [ ] **Deploy migration/job and monitor:** verify a scheduled run completes, then monitor retained generations, failed/pending deletions, and staged/unregistered prefixes (keep manual review for prefixes outside the registered-generation policy).

**Verified code/infra review notes (2026-12-16):** live project `gtevquouqrbubcimpnmn` does **not** have `20261215190000_dataset_retention.sql` deployed yet (latest applied migration is `20261216110352_dataset_email_confirmation_approval`); `dataset_generations` has 3 `committed` and 6 `retired` rows; no Supabase database branches exist (`list_branches` returned empty); GitHub environment `private-dataset-publish` has no protection rules (`protection_rules: []`, `deployment_branch_policy: null`; unattended cron runs enabled); scheduled `Supabase` run `49832984277` passed `pglite` and `embedded-postgres` verification and failed the live cleanup step. All three initial code-level gaps were fixed in git on 2026-12-16 (append-only `dataset_gc_events` audit table, immutable `gc_completed_at` trigger + idempotent `dataset_gc_complete`, and per-candidate failure isolation in `dataset_recurring_cleanup.py` with `support/supabase/README.md` runbook), verified locally against `@electric-sql/pglite@0.6.3`, `embedded-postgres@17.12.0-beta.19`, and `test_recurring_cleanup.py`.

---

## Batch 7 — On-device & emulator QA verification

*Goal: confirm visual layout, contrast, scrolling, and accessibility on real devices/emulators (not exercised in the headless CI/authoring sandbox).*

- [ ] **Verify PRs `#176`–`#180` UI changes:** visual rendering, spacing, and accessibility behavior across screens.
- [ ] **Verify Patch Notes fix (PR `#183`, `v.2026.1217.1103.50040104769`) and each Batch 4 release APK:** confirm `BUFF+NERF`, `VISUAL`, `NERF+BUFF`, and `REVAMP` cards on `360–412 dp` phones, light/dark themes, large font scale, bulk collapse/expand, quick-jump portrait tap, **Meta heroes by lane** portrait tap, and scroll restoration across back-navigation.

---

## Batch 8 — Uncommitted product backlog (ideas only, post-Batch 6)

*Prioritize only after Batch 6 retention rollout; each item requires its own scope, privacy/policy review, and acceptance criteria.*

- [ ] **Unified overlay host:** one bubble entry point and shared lifecycle for the current guide and any future widgets; preserve timers on view switching, avoid duplicate windows, retain explicit dismiss/Stop controls, and test touch-through/visibility on devices.
- [ ] **Shared match context and freshness:** stable local hero/role/guide selection across app and overlay, explicit reset and missing-ID behavior, and honest patch/source/freshness messaging. Avoid divergent copies of mutable state.
- [ ] **Manual draft companion:** editable ally/enemy slots and supported relationship data from existing IDs only; no assumed lobby detection or unsupported "best pick" score. Show missing data as missing and keep provenance visible.
- [ ] **In-game hero reference:** optional context-hero build/skill sheet within the existing overlay host, manually opened/dismissed, bounded in size, with no new bubble and no interference with game controls.
- [ ] **Personal builds:** local, editable item orders keyed by stable IDs, separate from replaceable catalogue data; preserve unresolved/removed items, support migration/deletion, and label any prices as estimates rather than live gold.
- [ ] **Practice goals and journal:** optional player-entered goals and match notes/results, clearly self-reported, local by default, editable/deletable, versioned and covered by data deletion/retention behavior.
- [ ] **Personal trends and patch watchlist:** only calculate from user-entered records, display denominators/sample size and unknown results, avoid causal or skill claims, and link changes to available patch data.
- [ ] **Automated match history, live state, highlight capture, draft detection, or build import:** research only. Do not promise or build until an authorized data source, permission model, game/platform policy review, privacy design, and technical feasibility are documented. Do not collect game credentials, scrape, modify the game client, simulate game actions, or access hidden state.

---

## Appendix — Verified clean invariants & intentional exceptions (do not re-flag)

- **Main Kotlin (`102` files):** `0` `!!`, `GlobalScope`, `runBlocking`, `Thread.sleep`, `TODO`/`FIXME`, `http://` URLs, insecure WebView/TLS/file-mode flags, empty `catch` blocks, `println`/`System.out`, mutable collections in `data class` fields, bare `.format(`, non-top-level `Regex(`, or `suspend fun` `runCatching` without `CancellationException` handling (note: `DatasetSessionManager.kt:499` is inside `scope.launch`, tracked in Batch 2).
- **Non-test Python (`36` files):** `0` bare `except:`, `0` silent `except Exception: pass`, `0` syntax errors, `0` `urlopen` calls without `timeout`.
- **Manifest & keystore:** `android:allowBackup="false"`, only `MainActivity` exported; `app/keystore/mlbb-test-release.jks` is the documented test-release key (former `default.p12`/`secrets.txt` are not tracked).
- **Intentional patterns:** `CrashLog.kt:143` writes stack traces via `PrintWriter`; `SecureSessionStore.kt:61,77` uses `.commit()` for atomic encrypted session write/clear; `password` uses `remember` (never `rememberSaveable`); `WidgetOverlayService.kt:157` uses `collectAsState()`; `SupabaseGreen` (`AccessGateScreen.kt`) is an explicit third-party mark.
