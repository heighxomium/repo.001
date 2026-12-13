# Drafnir-guided exhaustive review

**Review date:** 2026-12-12 (UTC)
**Repository:** `heighxomium/repo.001`
**Review baseline:** `559ad0febad421efd916343ebf1b8d59665cdb30` (`main`)
**Review branch:** `arena/7e15527b-repo-001`

## Executive summary

At review start, the branch was exactly at the same commit as `main`, with a clean worktree and no branch-specific diff. Accordingly, this is a review of the **existing baseline**, not a claim that this report branch introduced the findings. This PR adds only this report.

The most important follow-ups are:

1. **Returning-user launch can block or fail:** session restoration makes a synchronous Auth refresh from `MainActivity.onCreate` on Android's main thread.
2. **A privileged workflow interpolates an untrusted string into shell:** `expected_epoch` is a `workflow_dispatch` string substituted directly into a `run:` script that receives the Supabase service key.
3. **The current access policy is still test-phase:** new signups are automatically approved and Auth email auto-confirmation is enabled. This is clearly disclosed as temporary, but is a release blocker if access is meant to be restricted.
4. **Bundled dataset bytes are not confidential:** protected JSON remains in the APK and can be extracted without signing in. The repository's private-dataset contract already records this limitation.
5. **Some locked-state and boot flows do not match their stated behavior:** the locked Settings tab is visible but never renders Settings, and the boot receiver checks approval immediately after starting an asynchronous check.
6. **The public dataset mirror can be repopulated:** the public `repo.cdn` tree was recently cleared, but the active main-branch workflow still copies all bundled JSON assets back to that public path on qualifying pushes or manual dispatch.
7. **A private-data publish can be green without live client verification:** the authenticated delivery sweep exits successfully when test-account credentials are absent, and no device-check step is enforced by that workflow.

The database and Storage read-only checks did **not** find direct client-role grants to the six `dataset_*` tables or public Storage-object policies. The bucket is private. The local delivery handler verifies the caller through Supabase Auth and checks approval before using its service role; deployed `verify_jwt=false` is not, by itself, evidence of an auth bypass. Byte-for-byte parity between the active deployed bundle and the reviewed local source was not checked.

No product code was changed and no Supabase writes were made during this review.

**Severity key:** P1 = release/security blocker or broad failure; P2 = important user-facing, operational or security issue; P3 = lower-impact follow-up. A conditional P1 is a blocker only if the stated confidentiality/product requirement applies.

## Scope and method

Drafnir was installed and used to guide the review. The review applied its guidance across Compose UI/UX, accessibility, Android/Kotlin, security and privacy, storage/networking, data validation, backend authorization, testing, CI/release, documentation, provenance and licensing.

Reviewed areas included:

- Compose screens, shell/navigation, access gate, settings and dataset update UI; data presentation and accessibility-related labels.
- Android session persistence, access coordinator, runtime initialization, dataset installer/store, repository loading, foreground service and boot receiver.
- Supabase Auth configuration, Edge Function handlers, SQL migrations, RLS/direct grants, Storage bucket/policies, active-generation metadata and object counts.
- Dataset publisher/validator, bundled assets and warnings, workflows/actions, signing/build configuration, and the current setup/pipeline/product documentation.

Supabase checks were read-only. No credential was used in a request or copied into this report/workspace. A read-only secrets-inventory connector response contained only opaque hash-like placeholder fields (including for the URL field); I did not use or persist them, and did not inspect the underlying credentials. Account passwords were not retrieved. Account findings below use aggregate counts only; no live sign-in or dataset download was attempted.

## Findings

### P1 — Session restoration performs network I/O synchronously on the main thread

**Evidence:** `MainActivity.onCreate` calls `DatasetRuntime.get()` (`app/src/main/java/com/mlbb/plus/ui/MainActivity.kt:50`). First initialization calls `session.restore()` synchronously (`ui/model/access/DatasetRuntime.kt:107`); `restore()` directly calls `auth.refresh()` (`DatasetSessionManager.kt:56-65`). The Auth client performs blocking `HttpURLConnection` writes and reads with 10-second connect and 20-second read timeouts (`DatasetAuthClient.kt:49-53,87-120`). This call is not wrapped in `Dispatchers.IO`; the error handler catches `IOException`, not a main-thread network exception. The app targets Android SDK 36 (`app/build.gradle.kts:30-31`).

**Impact:** On a cold launch with a saved refresh token, the UI thread can block for the network timeout or Android can throw `NetworkOnMainThreadException`, taking down the launch. This can also affect whichever main-thread component first initializes the runtime (the Activity, boot receiver or service). `retry()` can also reach a synchronous refresh when the token is near expiry (`DatasetRuntime.kt:137-139`, `DatasetSessionManager.kt:127-148`).

**Recommendation:** Make runtime initialization non-blocking and perform restore/refresh on IO; keep the app locked while it runs and publish the result asynchronously. Add a regression test that verifies restoration and expiry refresh never execute network calls on the main dispatcher.

### P1 — `expected_epoch` permits shell injection in the secret-bearing publish workflow

**Evidence:** `expected_epoch` is declared as an arbitrary string input (`.github/workflows/publish-private-dataset.yml:19-30`) and inserted directly into a shell script at line 102: `--expected-epoch "${{ inputs.expected_epoch }}"`. The same step exposes `SUPABASE_SECRET_KEY` to the process environment (`:90-103`). The workflow checks only that the input is non-empty, not that it is decimal digits (`:81-88`).

**Impact:** A user allowed to dispatch the workflow can supply shell metacharacters or a newline that becomes executable shell text in a job holding the Supabase service key. This is avoidable command injection in a privileged publishing path, even though the workflow is manual-only.

**Recommendation:** Pass the input through a step environment variable rather than embedding it in `run:` text, then validate it against an anchored decimal-only expression before invoking the publisher. Keep the existing compare-and-swap epoch check.

### P1 — Test-phase signup policy currently grants approval to every new account (release gate)

**Evidence:** The live Auth configuration has signup and email/password auth enabled, with `mailer_autoconfirm=true`; the signup approval trigger inserts `approved` for every new `auth.users` row (`supabase/migrations/20261212000200_dataset_signup_approval_trigger.sql:1-28`). The client itself labels this test phase and says that email is not confirmed as an identity (`AccessGateScreen.kt:178-184`, `strings.xml:181`).

**Impact:** While this configuration remains active, anyone who can create an account is automatically authorized to the private delivery API. An Auth row with `email_confirmed_at` set is not evidence of an independently verified address when mailer auto-confirmation is on. The current state is consistent with the documented test phase, not an unexplained configuration drift; it must not be treated as a production approval policy.

**Recommendation:** Before any general release, disable automatic approval and auto-confirmation, define the trusted approval/revocation process, configure production redirect URLs, and verify the deployed trigger and Auth settings. Keep the test-phase warning in the UI until those gates are complete.

### P1 — APK-bundled datasets remain extractable without account approval (conditional confidentiality blocker)

**Evidence:** The private-dataset contract explicitly says the dataset JSON and artwork remain under `app/src/main/assets` and that a UI gate cannot make those bytes private (`docs/temp/temp.rep.1212.md#archive-private-dataset-contract:205-207`). `DatasetStore.open()` falls back to the APK asset when no usable downloaded override exists (`app/src/main/java/com/mlbb/plus/ui/model/DatasetStore.kt:98-102`). The current asset validator reports the Kotlin manifest's 74 protected paths matching disk.

**Impact:** A person who obtains the APK can extract the bundled JSON without using the access gate, Supabase account or Edge Function. The account system protects in-app presentation/download routes, not confidentiality of those packaged bytes. This is an acknowledged limitation, but it conflicts with any requirement that the dataset itself be private.

**Recommendation:** Decide whether the data is intended to be confidential. If yes, do not ship those records in the APK and remove bundled fallback for protected content; verify the produced APK contents as a release gate. If offline access is intentionally retained, document that the gate is product access control rather than data secrecy.

### P2 — Boot auto-start checks approval before the asynchronous check can complete

**Evidence:** On boot, `WidgetBootReceiver` calls `DatasetRuntime.get(...).isApprovedNow()` and returns immediately if false (`app/src/main/java/com/mlbb/plus/ui/WidgetBootReceiver.kt:25-40`). A newly initialized coordinator starts locked; restoring a saved session starts an asynchronous access check in the runtime's background scope (`DatasetRuntime.kt:68-89,107-108`; `DatasetSessionManager.kt:163-180`). The receiver does not wait for or observe that answer before returning.

**Impact:** After a reboot or process death, the receiver will normally see `Checking` rather than a fresh approval and exit, so the configured “Auto start from background” behavior is not reliable. At best this is a race against network completion; the service never gets a chance to perform its own recheck when the receiver exits first.

**Recommendation:** Rework boot startup so a bounded asynchronous restore/check can complete before the launch decision (using a platform-appropriate worker/service handoff), then start the overlay only after a fresh approval. Otherwise remove or clarify the setting's reboot guarantee. Add a cold-process boot test.

### P2 — Locked Settings tab is visible but its destination is not composed

**Evidence:** The shell intentionally offers Home and Settings while locked (`ui/navigation/AppShell.kt:53-58`; `ui/navigation/AccessGate.kt:18-28`). The Settings screen documents a reduced locked view (`ui/screens/SettingsScreen.kt:67-73`). However, `AppRoot` replaces the entire `AppNavHost` with `AccessGate` whenever access is not approved (`ui/AppRoot.kt:221-257`), so selecting Settings cannot display `SettingsScreen`.

There is also a latent fail-open default in the Settings component: `DatasetUpdateCard()` is rendered unconditionally (`SettingsScreen.kt:370-372`), and `access == null || access.permitsProtectedContent` exposes data files when `access` is null (`:409-413`), despite the KDoc saying null is the reduced view. The current root lock branch prevents this component from being reached while locked, so this is **not a currently reachable dataset leak**, but it must be corrected if the promised reduced Settings route is restored.

**Impact:** The user sees a Settings tab that does not open Settings while signed out/denied/unavailable. In particular, non-dataset controls and support/troubleshooting that are supposed to remain available are inaccessible in that state.

**Recommendation:** Keep the safe Home/Settings routes composed while locked and gate dataset sections, diagnostics and updater behind an explicit approved state (fail closed for null). Add an integration Compose test that taps Settings while signed out, denied and unavailable.

### P2 — Dataset parsing/index construction runs on the main thread

**Evidence:** `MainActivity`'s default `lifecycleScope.launch` collector calls `gameDataRepository.load()` directly after approval (`ui/MainActivity.kt:55-63`). The repository synchronously reads and parses datasets and builds several indexes (`ui/model/GameDataRepository.kt:52-99`). The foreground service also calls `repository.load(this)` from `onCreate` (`ui/WidgetOverlayService.kt:82-86`).

**Impact:** The first approved frame and a cold overlay start can synchronously read and parse the JSON set on the UI/service main thread. The current data set is small, but the work grows with records/files and can cause launch or frame jank.

**Recommendation:** Move repository loading/indexing to an injected IO dispatcher, then publish the immutable snapshot back to the main state owner. Measure cold-start and overlay-start time on a low-end device.

### P2 — Dataset downloads are buffered as whole files/sets despite streaming claims

**Evidence:** `PrivateDatasetInstaller` creates a staging directory but does not write file responses into it; instead, it collects each verified file into a `ByteArray`, retains the complete set in a `LinkedHashMap`, then passes it to `DatasetStore.installGeneration()` (`ui/model/access/PrivateDatasetInstaller.kt:67-94,104-124`). The store then holds parsed `JSONObject`s while writing another staging copy (`ui/model/DatasetStore.kt:143-167`). The contract permits up to 128 MiB aggregate (`PrivateDatasetContract.kt:21-27,141-155`). On the server, `_shared/backend.ts:getObject()` retains incoming chunks and assembles a second full `Uint8Array` before the response is wrapped as a `Blob` (`supabase/functions/_shared/backend.ts:312-372,455-463`). This is not end-to-end streaming as described in `docs/temp/temp.rep.1212.md#archive-private-dataset-contract:161`.

**Impact:** Current generation size is about 2.07 MB, so this is not an observed current-memory failure. But the accepted contract ceiling is 128 MiB, and client-side byte arrays, copies, parsed objects and staged files can multiply peak memory on low-RAM Android devices; the Edge Function also buffers each object up to its 8 MiB per-file limit.

**Recommendation:** Stream each file to a bounded app-private staging file while hashing, validate from staged files, and avoid duplicating the entire generation in memory. On the server, hash and size-check incrementally and stream only after verification, or tighten documented/accepted limits to measured safe bounds.

### P2 — Password field is saveable, then is discarded during an unsuccessful auth attempt

**Evidence:** `SignInCard` stores both email and password with `rememberSaveable` (`ui/screens/AccessGateScreen.kt:172-175`). When `authWorking` becomes true, `AccessGate` removes the card from composition (`:99-104`); on an error it is recreated. The password field is submitted directly from that saved state (`:194-215`).

**Impact:** A password can be placed in Android saved-instance state for configuration/process restoration, even though the encrypted session store intentionally documents that it never persists a password. Conversely, once a request starts, the form is unmounted and a failed sign-in/signup can return with empty fields, forcing re-entry. This is a privacy and UX inconsistency, not evidence of a password being placed in the app's regular backup.

**Recommendation:** Do not save the password with `rememberSaveable`; keep the form mounted but disabled while the request runs, preserve only the email if desired, and clear the password deliberately after success or on leaving the gate.

### P2 — Account lifecycle is incomplete for a general release

**Evidence:** The app exposes sign-up, sign-in, refresh and sign-out only (`ui/model/access/DatasetAuthClient.kt:30-35`; `AccessGateScreen.kt:172-216`). No password-recovery/reset or account-deletion flow was found. The private delivery plan itself calls out signup, email verification, reset, logout, refresh and account recovery as flows to define (`docs/temp/todo.md#archive-private-dataset-delivery-plan:76`).

**Impact:** A user who loses a password has no in-app recovery route; the product also has no account deletion path. This is acceptable only as an explicitly limited test phase, not a complete consumer account system. The current test Auth configuration's localhost site URL and empty redirect allow-list also need production configuration before email-link recovery is introduced.

**Recommendation:** Before opening account creation broadly, specify and implement password recovery, email verification, account deletion and support/reporting flows; test their redirect, token and revocation behavior end to end.

### P2 — Current app-update documentation misstates private delivery; the separate public mirror still exists

**Evidence:** `docs/main/overview.md:23` says “no backend”; `docs/main/setup.md:102-104` says app updates come from a public CDN with no account/key; `docs/main/pipeline.md:7-12,105-115` conflates the public build-time mirror with the runtime client and says the app never contacts a backend. `strings.xml:81` says the update card fetches public JSON. Current app code uses the authenticated private installer (`ui/model/DatasetUpdater.kt:21-32,49-79`) and Supabase Auth/Edge delivery. The `sync_cdn` publisher job is a distinct path and remains active; see the second-pass addendum below.

**Impact:** Maintainers and users following the main docs receive incorrect security, setup, recovery and operational guidance. The stale copy also undermines the current account gate by implying app updates are public and account-free, while the still-active CI mirror is not clearly separated from that client flow.

**Recommendation:** Update the canonical overview/setup/pipeline and in-app explainer to distinguish private runtime delivery from any explicitly authorized build-time mirror. Document account approval, the offline bundled-data limitation, test-phase policy and failure behavior; mark obsolete client CDN instructions as superseded without misrepresenting the separate publisher job.

### P2 — Third-party action is mutable in a destructive workflow; cleanup scopes are broad

**Evidence:** `.github/workflows/delete-workflow-runs.yml:9-15` runs `Mattraks/delete-workflow-runs@main` with `github.token`, `retain_days: 0`, and no explicit least-privilege `permissions` block. `.github/workflows/delete-branches.yml:6-7,18-34` grants `contents: write` and deletes every branch except `main` on manual dispatch.

**Impact:** The action's code can change without a repository diff, while the workflow performs destructive cleanup. A mistaken branch-cleanup dispatch can remove every non-main branch, including active work branches. These are manual-only tools, so this is a guardrail/supply-chain risk rather than an automatic deletion path.

**Recommendation:** Pin the third-party action to a reviewed full commit SHA, declare only the required token permissions, and add an explicit target/confirmation or allowlist to branch cleanup. Keep the destructive scope visible in the dispatch UI and run summary.

### P2 — Rone attribution is intentionally one tap away from data, not beside it

**Evidence:** `docs/main/links.md:50-53` records that the hosted terms call for visible credit wherever data appears, while the app now consolidates the full credit in Settings and uses a small “API source” link at data surfaces. The same document records this as an explicit owner decision and says the terms' short form (“Data: Rone Arena API”) is the fallback if the provider reads the clause strictly.

**Impact:** This is a known policy decision, not an unnoticed implementation regression. However, the current one-tap-away placement may not satisfy the quoted “wherever shown” clause; the report cannot establish provider consent or provide legal advice.

**Recommendation:** Obtain written confirmation that the consolidated placement is acceptable, or restore the permitted short source credit beside each relevant surface. Re-review if the app adds ads, sales, sponsorship or paid access, which the repository says require written permission.

## Design decisions / operational follow-ups

- **Version rollback semantics need one source of truth.** `DatasetStore.requireNotOlderThanInstalled()` still rejects older dataset dates and has tests, but the current private path (`DatasetUpdater.updateAll()` → `PrivateDatasetInstaller.update()` → `installGeneration()`) never calls it. The main pipeline guide still promises this guard, while the private-generation backend explicitly supports pointer rollback. Decide whether a server rollback is allowed to downgrade an installed client; then either restore the guard and document its interaction with rollback, or remove/update the obsolete promise and test the intended behavior.
- **Storage retention is accumulating.** The live private bucket contained 749 objects under `datasets/%` across 14 generation prefixes: nine complete prefixes with 75 objects each (74 data files plus manifest), one 62-object prefix, and four 3-object partial prefixes. The active pointer names the active generation plus two predecessors, so 11 prefixes are outside those three pointer IDs. The contract intentionally disables garbage collection pending retention gates; no objects were deleted. Reconcile these prefixes and the in-flight grace period before enabling a reviewed cleanup job.
- **Bucket-level upload cap is unset.** The private `default` bucket's `file_size_limit` is null. Publisher/backend/client checks currently enforce their own 8 MiB per-file and 128 MiB aggregate contract, so this is defense-in-depth rather than an observed public-write path. Consider setting the Storage limit to the contract's per-file bound.
- **Data warnings are non-fatal but user-visible in edge cases.** `scripts/validate_assets.py` passed with nine warnings: recommended talents `Inspiration` and `Weapon Master` are absent from Academy's talent list; seven legacy item portraits (`4106`–`4112`) are not claimed by the icon manifest; and equipment icons `2010`, `2210`, `3011` are unfetched and use the documented tile fallback. The Kotlin 74-path dataset manifest matches disk, hero/item image paths resolve, and the relation/cross-reference checks passed. Confirm whether the two recommendations are stale names and whether the seven legacy files should be kept or removed.
- **Test-only server surfaces remain deployed.** At review time, `dataset-access` v1 and `dataset-test-download` v1 were active alongside `dataset-delivery` v3, all with gateway JWT verification disabled. The reviewed local delivery handler independently verifies bearer tokens via Supabase Auth and checks approval; the old test-download handler serves only the fixed `default/test.txt` object. Deployed-bundle parity was not checked. Retire legacy test endpoints and tables before release if they are no longer needed, and retain the custom-auth check if gateway verification remains off.

## Read-only live backend/account snapshot

Checked on 2026-12-12 against the connected Supabase project; these are point-in-time observations, not a substitute for a production access review.

- Auth, database, REST and Storage health checks reported healthy. Email/password sign-in and signup are enabled; `mailer_autoconfirm` is true, `site_url` is localhost, and the redirect allow-list is empty (test-phase configuration).
- Two Auth users were present and both had `email_confirmed_at`; the authoritative approval table had one `approved` row and zero `revoked` rows. Auto-confirm means the confirmation timestamp must not be read as proof of identity.
- RLS was enabled on the six reviewed `dataset_*` tables. The direct privilege query found privileges only for `service_role`; no `PUBLIC`, `anon` or `authenticated` table grants were found. The activation function's `EXECUTE` privilege was also service-role-only.
- The `default` Storage bucket was private and had no `storage.objects` policies in the queried schema. Its `file_size_limit` was unset. No direct client Storage read was identified in the live bucket policy state.
- The active generation was `g-16f5516f8b88448f923431be7fdc5c49`, epoch 9, committed, with 74 files / 2,073,661 data bytes. The active pointer retained two previous generations. Storage contained 749 `datasets/%` objects; see the retention follow-up above.
- No credential was used in a request or copied into this report/workspace. The read-only secrets-inventory connector response contained only opaque hash-like placeholders; no underlying credential was inspected or used. Live account login, live download/denial probes and deployment-bundle byte-for-byte parity checks were not performed in this review.

## Verification performed and limits

**Passed locally:**

- Python dataset/tooling suite: **533 tests passed**.
- Edge Function suite under Node: **52 tests passed**.
- Ruff: **all checks passed**.
- Asset validation: **passed with the nine warnings listed above**.

**Not completed:**

- Android Gradle tests, lint and debug APK build (`:app:testDebugUnitTest :app:lintDebug :app:assembleDebug`) could not start because this environment has no Java/JDK (`JAVA_HOME` unset and no `java` executable). Therefore Compose integration behavior, Android thread-policy behavior and APK contents were not device/build-verified here.
- No live Supabase sign-in, live file transfer, boot/reboot test, low-memory install test, accessibility-service audit or Play/release validation was run.

## Overall assessment

The reviewed backend source has several strong controls: service-role-only table grants, a private Storage bucket, explicit caller verification and per-request approval checks, immutable generation manifests, path and size bounds, hash verification, and denial-by-default access-state handling. Deployed bundle parity still needs verification. The highest risks are at the integration/release edges: the synchronous startup refresh, the privileged workflow input interpolation, the intentionally open test-phase approval policy, and the fact that protected bytes are still shipped in the APK. The UI/navigation, operational docs and account lifecycle should be addressed before broad external onboarding.

## Second-pass addendum (2026-12-12)

This follow-up used Drafnir guidance from `security-hardening`, `jetpack-compose-ui`, `performance-and-accessibility`, `testing`, `networking-and-offline-data`, `ci-secrets-and-tokens`, `secrets-and-private-data-access` and `private-repo-access`. It revisited the app's access/navigation and tracker widgets, auth/session and update/install path, Compose semantics/resources/tests, Supabase migrations and delivery function, publish/live-test scripts, and release/CDN workflows. Candidate observations were compared against the findings above; the following two are distinct from the existing report.

### P1 (conditional) — The active workflow can republish the cleared dataset mirror

**Evidence:** The public `heighxomium/repo.cdn` repository's current `main` commit `0f653b57c9dac4942abcc5112bcad29b6dcf966c` (“Delete repo.001/datasets directory”, 2026-12-12 15:49 UTC) removes 75 files from the current tree, but the parent commit remains reachable, so the deletion does not erase historical copies. The `Worker (Main)` workflow is still active. Its `sync_cdn` job (`.github/workflows/release.yml:346-371`) runs after successful Python tests on pushes to `main`; the scope step selects it when any `app/src/main/assets/**/*.json` or `scripts/sync_cdn_assets.py` path changes (`:395-417`). The manual `ci_and_sync_cdn` option can also run it (`:361-371`). The job then calls `scripts/sync_cdn_assets.py` on the bundled asset directory with the public `repo.001/datasets` prefix and commits/pushes the result (`:435-480`). The sync utility copies every non-hidden `*.json` under that source; 75 such files remain in the checked-out app assets. Its validation checks JSON/data correctness, not whether a file is authorized for public distribution.

**Impact:** A qualifying future dataset/tooling push or an explicit CI+sync dispatch can recreate the public dataset tree after its current-head deletion, without a separate privacy classification or confirmation. This is a distinct exposure path from the already-reported APK-bundled copy. If protected data is intended to be confidential, the current mirror deletion is not a durable control; historical blobs are already public as well. This is conditional on the private-data requirement applying—the repository's test-phase contract still documents the bundled-data limitation.

**Recommendation:** If public dataset mirroring is no longer authorized, disable the JSON sync trigger/job and its manual release option before considering the mirror retired; preserve the separate APK/release-notes mirror if that remains intended. Add a workflow-level regression guard against reintroducing dataset publishing. Treat historical public commits as already disclosed; do not imply that deleting the current tree recalls them. If the JSON mirror is intentionally retained during testing, state plainly that its contents are public and non-confidential.

### P2 — A private-dataset publish can succeed without authenticated delivery or device verification

**Evidence:** In `.github/workflows/publish-private-dataset.yml`, `mode=publish` activates the generation first (`:90-127`), then runs the authenticated live sweep (`:138-160`). `scripts/test_private_dataset_live.py:327-337` prints `SKIP account checks` and returns exit code 0 if approved-account credentials are absent, so the GitHub step remains successful on that path. Even with an approved account configured, `check_refusals` checks the unapproved account only when `config.unapproved` is true (`:301-313`), while `run()` prints that inactive, unsigned **and unapproved** callers were all denied unconditionally (`:316-324`). The workflow contains no device-check step after this sweep; its “verify a device” text is advisory, while `docs/temp/temp.rep.1212.md#archive-private-dataset-contract:282-286` says a device check is still required and that the live sweep may skip.

**Impact:** A green publish workflow does not necessarily prove that an approved client can fetch the just-activated generation, that an unapproved account is rejected, or that Android can install/render it. If the post-activation sweep fails, the workflow has no automatic rollback; the new generation remains active until an operator switches the pointer. The current presence of the test-account secrets and the outcome of any particular live-account branch were not inspected, so this is a conditional gate weakness, not a claim that a specific run skipped.

**Recommendation:** For `mode=publish`, require the approved and unapproved test-account configuration and fail (not succeed) when either check is skipped; emit separate outcomes so a `PASS` cannot imply an unexecuted denial test. Make the required Android device/install check an explicit protected approval or verifiable step before treating publication as complete, and define rollback if any post-activation verification fails.

### Second-pass verification and limits

- Read-only GitHub metadata confirmed the workflow is active and the public mirror's current-head deletion; the latest main workflow run (`48989966821`) did not republish data because its change-scope check found no dataset/tooling change. The republish behavior above is therefore a reachable path, not an observed new publication in that run.
- The expanded frontend review covered auth/access navigation, tracker/mini widgets, settings, Compose semantics/resources and related tests; no additional distinct UI defect was validated for this addendum.
- Supabase function/project metadata and source remained read-only; no backend data or product code was changed. Deployed function byte-for-byte parity with this checkout remains unverified.
- Focused offline Python tests passed: `scripts.tests.test_private_dataset_live` (31 tests) and `scripts.tests.test_sync_cdn_assets` (14 tests). The first pins the skip-and-exit-zero behavior; neither test executes the GitHub Actions workflow or verifies a real Android device. `git diff --check` also passed. The earlier full Python/Edge/Ruff/asset results and their limitations remain as recorded above; Android Gradle verification still cannot run here without Java. The latest PR run (`48997135404`) did not start `python-tests` because of failed payments/spending-limit restrictions; `ci` was skipped, so this is an infrastructure block, not a test failure.

## Third-pass addendum (2026-12-13) — exhaustive `app/` review

This third pass is a Drafnir skill-driven review of the `app/` directory alone, run on 2026-12-13 from branch `arena/eb5c6fd4-repo-001` (base `e26d65e`). Drafnir skills were fetched from `Heighxomium/repo.cdn` (47 indexed, 24 applied as criteria across Compose UI/UX, accessibility, Android/Kotlin, security/privacy, storage/networking, data validation and testing). Scope: all 85 main Kotlin files (19,395 lines) plus `AndroidManifest.xml`, `app/build.gradle.kts`, `proguard-rules.pro` and backup rules; the 56 unit-test files under `app/src/test` were consulted for coverage gaps. Every candidate below was checked against everything recorded above — the original findings, the second-pass addendum and the consolidated contract — and each is new; the second-pass note that "no additional distinct UI defect was validated" is superseded for this scope. The severity key above is reused, extended here with **P4** for cosmetic/minor items. Verification is static only: no Java/JDK is available in this environment, so the Gradle build and unit tests could not run — the same limitation recorded above. Each code finding cites exact file:line, and the behavioral ones carry a suggested regression test.

### P2 — Cold start always discards the saved playstyle; the state is never re-validated after the dataset loads

**Evidence:** `MainActivity.kt:66` calls `appViewModel.loadPreferences(this)` inside `onCreate`, before the dataset is loaded — the approval collector that runs `gameDataRepository.load()` only fires on a later `Approved` emission, and a cold start always begins in `Checking`. `AppViewModel.kt:105-108` then computes `validTypes = RoleTypes.typesFor(validRole, currentGuides())` against an empty guide map, so `validType = savedType.takeIf { it in validTypes } ?: validTypes.firstOrNull().orEmpty()` evaluates to `""`: the saved `last_role_type` is dropped from state on every cold start (the preference file itself is not overwritten). `refreshDataState()` (`AppViewModel.kt:152-155`) only applies the data summary and never re-validates `selectedRoleType`; `AppRoot.kt:115-116` also calls `loadPreferences`, but it early-returns on `preferencesLoaded` (`AppViewModel.kt:100`), which `MainActivity` already set. Nothing else calls the re-validating `selectRole`/`selectRoleType` until the user touches a dropdown or chip. Tests mask the ordering: `AppStateAndNavigationTest.kt:92-113` constructs the view model with a provider whose `currentGuides()` already returns fixture guides before `loadPreferences` runs, and no test asserts `selectedRoleType` after a late guide load.

**Impact:** Until the user re-picks a playstyle, every cold start shows the blank sentinel (`—`) in Home's Playstyle dropdown instead of the remembered archetype; the briefing falls back to `guide.types.firstOrNull()`, so the user sees a different archetype's win conditions and picks than the one they chose; and auto-start / Launch Widget passes `roleType=""`, which `WidgetOverlayService.kt:113-117` resolves to the first archetype — the overlay can open a different playstyle than the one saved. This contradicts the documented behavior "last position/playstyle remembered" (`docs/temp/history.md:16`).

**Recommendation:** Re-run validation when data becomes ready (e.g. in `refreshDataState()` or an `AppRoot` effect keyed on `isDataReady && preferencesLoaded`), or invoke `loadPreferences` after the first successful load. Add a regression test with a provider that returns `emptyMap()` first and guides only after a later load.

### P2 — `AssetImage` passes dataset-supplied absolute URLs to Coil, contradicting the contract's §8.4 claim

**Evidence:** `ui/screens/AssetImage.kt:29-38` — `assetModel()` explicitly returns any `http://`, `https://`, `file://`, `content://` string unchanged; only other strings become `file:///android_asset/…`. `HeroImage` (`:76`) and `ItemImage` (`:97`) feed it `hero.image` / `item.image` raw, and those fields are parsed without any scheme or host validation (`JsonLoader.kt:421-422`, `:559`). `DatasetStore.validate` checks versions, dates, id parity and cross-references but never inspects `image`/`portrait` values, and no test pins scheme handling. The consolidated contract §8.4 above states the opposite: *"`AssetImage` is restricted to bundled-relative or app-private file models (§11) so a dataset string cannot reach an arbitrary scheme/host."*

**Impact:** A downloaded generation (or a future producer bug) carrying `"image": "https://tracker.example/x.png"` makes every render of that record issue a network request from the client — leaking usage/IP to a dataset-chosen host and breaking the offline, no-beacon posture — while `file://`/`content://` values read arbitrary local URIs into the UI. Today's bundled assets contain only relative paths and `scripts/datasets/build_image_assets.py` validates `https` hosts at build time, so this is an absent client-side control rather than an observed live defect.

**Recommendation:** Enforce the contract in `assetModel()` (allow only bundled-relative paths for dataset-supplied fields, or an explicit host allowlist if remote images are intended) and add a unit test pinning rejected schemes; alternatively amend §8.4/§11 and the contract record above to describe the actual pass-through.

### P3 — Auth `Working` state never exits after success; `AuthUiState.AwaitingApproval` is unreachable

**Evidence:** `DatasetSessionManager.kt:80`, `:99` and `:177` set `AuthUiState.Working` (signIn, signUp and `adopt()` during `restore()`). The only other writers are failures (`Error`, `:77`, `:85-89`, `:96`, `:104-108`) and sign-out (`SignedOut`, `:60`, `:118`, `:186`); on the success path nothing ever replaces `Working`. `DatasetRuntime.kt:73-81` maps it to `authWorking`, and `screens/AccessGateScreen.kt:104-112` renders the "Contacting the server…" spinner card whenever `authWorking` is true (`:101` also hides the sign-in form). `DatasetSessionManager.kt:18` declares `data object AwaitingApproval : AuthUiState`, which is referenced nowhere in `app/src` — a state clearly meant for "signed in, waiting for the approval answer" is dead. No test drives `DatasetSessionManager` (grep of `app/src/test` for it is empty); `AccessGatingTest` passes `authWorking` as an explicit literal.

**Impact:** After any successful auth operation, `authWorking` stays true for the life of the process unless an error or sign-out occurs. Whenever the approval answer is `DENIED` or `UNAVAILABLE` (revoked account, offline), the locked screen shows a permanent spinner next to the denial/unavailable card and keeps the sign-in form hidden. Retry and Sign-out remain usable, so this is misleading UI rather than a functional block.

**Recommendation:** Set a terminal non-working state when the post-success check completes (`AwaitingApproval` while it is in flight), and add a test asserting `authWorking == false` after a successful signIn+check for Approved, Denied and Unavailable outcomes.

### P3 — The 30-second recheck tick can clobber a concurrent merge emission

**Evidence:** `DatasetRuntime.kt` runs two coroutines on `Dispatchers.Default`, i.e. concurrently: the `combine(coordinator.state, session.authState)` collector (`:73-81`) writes the fully merged value, while the freshness tick (`:86-92`, every `RECHECK_INTERVAL_MILLIS = 30_000`, `DatasetAccessCoordinator.kt:48`) does `val current = uiAccess.value; uiAccess.value = current.copy(phase = phaseOfAccess(coordinator.snapshot()))`. If the tick reads `current` before a merge write and writes after it, the merged `authWorking`/`authMessage` are reverted to pre-merge values. The phase itself re-derives on the next tick, but `authWorking`/`authMessage` only heal on the next coordinator/auth emission — which, in the stuck-`Working` case above, never comes.

**Impact:** A rare interleaving (microsecond read→write window) that can keep the sign-in card hidden or the spinner shown incorrectly until an unrelated access emission; with the `Working` fix above the blast radius shrinks to one tick.

**Recommendation:** Derive the tick from the same merge function (re-run `mergeAccessUiState` with the current coordinator snapshot and auth state) instead of `copy(phase=…)`, or serialize both writers on one dispatcher.

### P3 — `WidgetOverlayService` can process start commands before `dataSnapshot` is initialized

**Evidence:** `WidgetOverlayService.kt:42` declares `private lateinit var dataSnapshot`. `onCreate` returns early with `stopSelf()` when `!runtime.isApprovedNow()` (`:76-80`), before the assignment at `:86`. `onStartCommand` re-checks approval independently (`:104-107`); `stopSelf()` during `onCreate` does not cancel the already-queued start request, so if the background recheck flips approval to current between the two checks, `onStartCommand` proceeds to `dataSnapshot.guides` (`:115`, `:132`) and throws `UninitializedPropertyAccessException`.

**Impact:** Narrow window (framework dispatch gap versus a recheck completing on another thread), but the crash path is real and the service fails to start the overlay until a later attempt. Distinct from the boot-receiver race above, which concerns the receiver returning before any answer exists.

**Recommendation:** Assign `dataSnapshot` unconditionally (it is just `repository.snapshot`, safe when locked) or guard `onStartCommand` with `::dataSnapshot.isInitialized` (stop and return otherwise), and add a test that drives onCreate-not-approved → onStartCommand-approved.

### P3 — Guide load failures are silent: no log, no diagnostics record

**Evidence:** `model/Guides.kt:204-393` — `GuideLoader.load` wraps the whole parse in `runCatching { … }.getOrNull()` (`:393`) with no `onFailure`, no `Log` and no `DatasetDiagnosticsCollector` record, unlike `JsonLoader`, which logs and records (`JsonLoader.kt:508`, `:731`).

**Impact:** A corrupt `guides/<role>/meta.json` silently drops the whole role guide. The Home missing-guide card appears, but the Settings diagnostics card never explains why and logcat is empty — the exact invisibility the diagnostics feature was built to remove.

**Recommendation:** Route failures into `Log.e` plus `diagnostics.recordFileFailure("guides/<role>/…", …)` the way `JsonLoader` does, threading the collector through `GuideLoader.loadAll`.

### P3 — The floating bubble can be dragged to the bottom half but is only ever restored to the top half

**Evidence:** The drag (`widgets/JetOverlay.kt:304`, `moveWindow`) clamps `params.x` only for the expanded card; `params.y` has no clamp, so the bubble can be dropped anywhere, and `:288-292` persists that full position (`ScreenProfiles.kt:79` documents the y fraction as running 0 to 1). Restore clamps instead: `clampedOffset` (`:85-86`) applies `y.coerceIn(0, screenHeightPx / 2)` on every `show()` (`:492`) and rotation (`:495-496`).

**Impact:** A bubble the user drags to the bottom jumps to the vertical middle after every overlay restart, service restart, or rotation into an orientation with a saved spot — contradicting both the save semantics and the overview's promise that the bubble "drags anywhere, docks to remembered positions per orientation" (`docs/main/overview.md:57`).

**Recommendation:** Either clamp the drag to the range the restore enforces or restore with `0..height - bubbleHeight`; document the chosen range in `ScreenProfiles` and add a save→restore round-trip test.

### P3 — Large hardcoded-English surface contradicts the localized-string criterion

**Evidence:** 166 `R.string.` call sites coexist with at least 30 single-line `text = "` literals plus many hardcoded labels and content descriptions, for example: `SecuritySection.kt` ("SECURITY & INTEGRITY", "Checking…", "Run checks again", the `signalLabel`/`signerLine` verdict strings), `PatchNotesScreen.kt` (`PatchTab` labels, "Highlights", "HERO CHANGES (…)", "Testing Only"), `KnowledgeBaseScreen.kt` ("Knowledge Base", "Tap Back for all topics", "Topic X of Y"), `ItemsScreen.kt` (`ItemSort` labels), `Guides.kt:386` (`buffsLabel` "Blessings"/"Retribution"), the `DatasetUpdateCard`/`SettingsSections`/`HomeSections`/`HeroesScreen` chips, sorts and filters, and auth error strings held as literals in `DatasetSessionManager.kt:77-108`. Only `res/values/strings.xml` exists (no other locale; `values-night` holds themes only), so nothing is currently untranslated — but any future locale cannot cover this surface, and two copy systems must be maintained.

**Impact:** The app is only partially localized against the review criterion "no hardcoded user-visible strings"; a future locale would silently miss Settings/Home/AccessGate/Heroes chrome, patch/KB copy and accessibility descriptions. Nothing recorded above covers localization.

**Recommendation:** Decide one strategy (document English-only, or migrate user-visible literals to `strings.xml`, starting with Settings/Home/AccessGate/Heroes chrome and all `contentDescription`s, and move auth copy out of `DatasetSessionManager`).

### P4 — `DatasetStore.versionStatuses()` re-parses the whole generation on every update-card expand

**Evidence:** `DatasetStore.kt:104-126` reads each of the nine primary files in full and then reads and parses every sidecar just to extract `updated`; triggered from `DatasetUpdateCard.kt:76` on every expand of the update card (on `Dispatchers.IO`, so not a jank issue).

**Impact:** Roughly the entire ~2 MB generation is re-read and re-parsed per expand, growing with the generation; wasteful but not a correctness bug.

**Recommendation:** Read only the date key (stream scan) or cache the parsed `updated` per path behind a file-mtime guard.

### P4 — Sign-in form submits blank input without client-side validation

**Evidence:** `AccessGateScreen.kt:171-215` passes raw `email`/`password` to `onSignIn`/`onSignUp`, and the submit button is never disabled for empty fields. Pre-check messages exist (`DatasetSessionManager.kt:77`, `:96`), so an empty form produces an error card rather than bad handling. Distinct from the `rememberSaveable` password P2 above, which concerns saving rather than validation.

**Recommendation:** Disable submit until `email.isNotBlank() && password.length >= 6` (mirroring the regex), or validate inline before dispatch.

### P4 — Installed dataset updates are never applied in-process

**Evidence:** `DatasetUpdateCard` reports an installed generation and instructs the user to force-stop to apply it; `GameDataRepository.load()` early-returns when already loaded, and nothing reloads the repository after `PrivateDatasetInstaller.update()` succeeds during the session.

**Impact:** Disclosed in the UI rather than hidden, but the app downloads, validates and commits a new generation and then keeps rendering the old one until process death.

**Recommendation:** Make the choice deliberate — reload on the next approval emission, or expose an explicit "restart to apply" action instead of a force-stop instruction.

### P4 — Broad R8 keep of the entire widgets package

**Evidence:** `proguard-rules.pro:8` has `-keep class com.mlbb.plus.ui.widgets.** { *; }` (all classes, all members). `JetOverlay`/`OverlayLifecycleOwner` are instantiated statically from `WidgetOverlayService`, which is itself kept (`:5`), so R8 would trace them; the navigation `@Serializable` keeps are appropriately targeted.

**Impact:** Renaming and member shrinking are forfeited across the overlay package (size and reverse-engineering surface), against the narrow-keeps criterion; not recorded above.

**Recommendation:** Verify with an R8 run (impossible here without Java), narrow to classes actually created reflectively if any, and keep the comment honest about why each keep exists.

### P4 — Stale `INTERNET` permission comment

**Evidence:** `AndroidManifest.xml:11-12` — "Optional user-triggered refresh for the bundled JSON datasets. Core app use stays offline." Since private delivery, every launch requires network (session restore, access check, approval recheck, updater).

**Recommendation:** Update the comment to state that networking is required every launch (consistent with the stale-docs findings above).

### P4 — `AppButton` loading spinner uses the enabled content color on the disabled pill

**Evidence:** `components/AppComponents.kt:98-113` — the gold gradient is applied only when `enabled && !loading`; otherwise Material 3's default disabled container paints, while the loading spinner is hardcoded `color = MaterialTheme.colorScheme.onPrimary` (the enabled content color) instead of the disabled content color.

**Impact:** Spinner/text contrast on the grey disabled pill is off-token, worst in light theme; cosmetic.

### P4 — `build.gradle.kts` comment documents the wrong override property name

**Evidence:** `app/build.gradle.kts:175` says override with `-PdatsetApiBase=...` (missing an "a"); the property actually read at `:176` is `datasetApiBase`, so anyone copying the comment gets a silent no-op.

**Recommendation:** Fix the comment typo.

### Addendum to the locked-Settings P2 (same root cause — not a new finding)

**Evidence:** The locked-Settings P2 above records that `AppRoot` replaces the entire `AppNavHost` with `AccessGate` while locked (`AppRoot.kt:226-239`). Consequences it does not spell out, all confirmed: `AppNavHost.kt:80-88` computes `canShowDataset` and builds a `LockedDestinationSlot`, and every protected destination wraps content in `Protected(canShowDataset, locked)` — but `AppNavHost` only composes when `canShowDataset` is already true, so it is a constant `true` inside and the `Protected`/`LockedDestination` machinery (including its KDoc "restored back stacks and deep links land here too", `AccessGateScreen.kt:221-224`) can never fire in production. `HomeScreen.kt:62` declares `hasDatasetAccess: Boolean = true` and never reads it (single occurrence in main; no test references it either).

**Impact:** No security hole — the shell gate is strictly stronger — but comments claim a per-destination enforcement (the contract §8.3 wording in `AppNavHost.kt:77-79`) that cannot occur, and the dead layer will confuse the fix for the P2 above: when Home/Settings are kept composed while locked, this layer must become real or be deleted deliberately.

### Candidates reviewed and excluded as already documented

| Candidate | Why excluded |
|---|---|
| `PrivateDatasetInstaller` dead staging directory + all-files-in-memory buffering | The whole-file-buffering P2 above records it verbatim |
| `rememberSaveable` password, sign-in card unmount during auth | The password P2 above |
| Main-thread session restore / dataset parsing in Activity and service | The session-restore P1 and parsing P2 above |
| Boot-receiver approval race | The boot-receiver P2 above |
| Locked Settings tab not composed; `access == null` fail-open in Settings | The locked-Settings P2 above (new detail recorded separately above) |
| Updater log lines as a logging concern | Documented rationale in the updater |
| POST_NOTIFICATIONS never requested | Documented in setup/history |
| `WidgetBootReceiver` roleType default | Service fallback at `WidgetOverlayService.kt:113-117` |
| Atomic install, whole-file buffering, APK-bundle fallback, stale docs vs private delivery, mutable third-party action pin, Rone attribution | Listed P2s / second-pass items above |
| `retry()` reaching a synchronous refresh on the main thread | Recorded in the session-restore P1 evidence |

### Candidates investigated and retracted

- `HeroDetailScreen.academyMeta` "dead variable" — it gates the API source link (`HeroDetailScreen.kt:665-669`); used.
- `AppButton` "transparent container when disabled" — M3 `disabledContainerColor` still paints; only the gradient is skipped (residual contrast nit recorded as P4 above).
- Bottom-bar taps while locked crashing navigation — the bottom bar is part of `AppShell`, which is not composed while locked; no path exists.
- `KnowledgeBaseScreen.entries.first()` crash — `KnowledgeBaseData.entries` is a compile-time non-empty list.

### Third-pass verification and limits

- Static review only — no Java/JDK in the environment, so the Gradle build and the 56 unit-test files could not be executed; this is the same limitation recorded above. The behavioral findings (playstyle restore, stuck `Working` state, service `lateinit` race, bubble round-trip) are each reproducible with a focused test as described in their recommendations.
- The playstyle-restore and stuck-`Working` findings are masked by current tests (guides injected pre-load; `authWorking` passed as a literal), noted in their evidence.
- No product code, workflows or Supabase resources were changed or written during this pass; only this document is updated.


---

## Consolidation index — 2026-12-12

The following references preserve the complete test-phase cross-component contract and the source publisher/pin audit. Distinguish contract requirements from deployment observations: the original exhaustive review and later audits are point-in-time evidence, not guarantees that every issue is resolved. The pin-audit observations precede later review-tool fixes.

- [private-dataset-contract.md](#archive-private-dataset-contract)
- [release-publisher-pin-audit.md](#archive-release-publisher-pin-audit)


<a id="archive-private-dataset-contract"></a>
## Consolidated record: `private-dataset-contract.md`

> Preserved from `private-dataset-contract.md` during the documentation consolidation on 2026-12-12.
> This is a reference record, not new verification or approval. Original status statements,
> line-number citations and proposed workflows describe their original point in time.

<a id="archive-private-dataset-contract-private-dataset-delivery--normative-contract-test-phase-schema-1"></a>
### Private dataset delivery — normative contract (test phase, schema 1)

**Status: this file is the normative cross-component contract.** The publisher (`scripts/private_dataset_*`), the Supabase migrations/functions (`supabase/`), the fixtures (`scripts/testdata/`) and the Android client must all agree with it. Every constant below appears exactly once per language and is pinned by a shared test-vector suite; a change here is a **contract version bump**, not an implementation detail. Where this file and an implementation disagree, the implementation is a bug.

It supplements `todo.md#archive-private-dataset-delivery-plan` (product/security contract) and `todo.md#archive-private-dataset-implementation-spec` (design). It does not claim that any of this is deployed: see §9 for the point-in-time deployment record.

<a id="archive-private-dataset-contract-1-generation-identifier"></a>
#### 1. Generation identifier

- Grammar: `g-` followed by exactly 32 lowercase hexadecimal digits — `^g-[0-9a-f]{32}$` (36 characters total).
- The identifier is chosen **once** by the publisher as `"g-" + uuid4().hex`. It is immutable and is never derived from a branch, commit, date, counter or user input.
- A generation is created by the publisher with `status = 'staged'`. Only the server can move it to `committed`; only a committed generation may be served.
- Reserved/never used: uppercase hex, `g-` with a different length, UUID braces/dashes inside.

<a id="archive-private-dataset-contract-2-object-namespace-supabase-storage-private-bucket-default"></a>
#### 2. Object namespace (Supabase Storage, private bucket `default`)

| Purpose | Object name |
|---|---|
| Dataset file | `datasets/g-<32hex>/files/<relative-path>` |
| Committed manifest | `datasets/g-<32hex>/manifest.json` |

- Objects are written once with `x-upsert: false`. An existing name is never overwritten; a retry that collides with an existing object is an error, not an update.
- The private `dataset-staging/` namespace used by the earlier staging probe is a **test-only** prefix. It is not served, never referenced by the manifest, and the publisher does not use it for schema-1 generations (see §9.4).
- Clients never receive an object name, signed URL, bucket name or any other Storage address. Only `path` values appear in the manifest, and only as keys for `/file` requests against the fixed backend.

<a id="archive-private-dataset-contract-3-dataset-path-grammar"></a>
#### 3. Dataset path grammar

A manifest `path` is a **relative POSIX path** with these rules:

1. 1–512 characters, UTF-8, no NUL and no ASCII control characters (`U+0000–U+001F`, `U+007F`).
2. Not absolute: no leading `/`, and no `\` anywhere (no backslashes, no UNC/Windows forms).
3. Exactly one `/` between segments: no empty segment (`a//b`), no leading or trailing `/`.
4. Each segment is `.`-free as a whole segment: `.` and `..` are rejected; a segment may contain a dot only as part of a normal name (`catalog/heroes.json`).
5. No percent sign: paths are already decoded, so `%2e`, `%2f`, `%5c`, `%25` and double encodings are all rejected at the grammar level **and** independently at the endpoint (raw-then-decode-then-revalidate, §6.3).
6. Extension: `.json` today. The manifest/publisher accepts any extension that satisfies 1–5 so that non-JSON dataset assets (e.g. portraits) can join a future schema version without changing the transport; the app's expected set (§8.1) is what decides which paths may be installed. File content is not interpreted by the transport.
7. Segments are compared byte-for-byte; the transport does no case folding and no Unicode normalization. Two distinct byte strings are two distinct paths.

<a id="archive-private-dataset-contract-4-manifest-schema-version-1"></a>
#### 4. Manifest (schema version 1)

Canonical serialization is UTF-8 JSON produced with sorted keys, `,`/`:` separators and `ensure_ascii=true`; its SHA-256 is the manifest digest.

```json
{
  "schema_version": 1,
  "generation": "g-0123456789abcdef0123456789abcdef",
  "files": [ { "path": "academy/equipment.json", "size": 1234, "sha256": "<64 lowercase hex>" } ]
}
```

- `files` is ordered by `path` ascending (byte order) and contains no duplicates.
- `size` is the exact byte length, `1 ≤ size ≤ MAX_FILE_BYTES`, and `sha256` is the lowercase hex SHA-256 of the exact bytes.
- Extra top-level keys are rejected by the consumer; a publisher that needs metadata adds a schema version.
- The manifest is uploaded **last**, after every file it lists has been independently read back and verified.

<a id="archive-private-dataset-contract-limits-identical-in-publisher-backend-and-app"></a>
##### Limits (identical in publisher, backend and app)

| Constant | Value | Meaning |
|---|---|---|
| `MAX_FILE_BYTES` | 8 MiB (8 388 608) | per dataset file |
| `MAX_TOTAL_BYTES` | 128 MiB (134 217 728) | sum of all file sizes in one generation |
| `MAX_FILES` | 512 | entries in one manifest |
| `MAX_MANIFEST_BYTES` | 128 KiB (131 072) | encoded manifest |
| `MAX_PATH_CHARS` | 512 | a path |
| `GENERATION` | `^g-[0-9a-f]{32}$` | generation identifier |

`MAX_FILE_BYTES` matches the client's existing 8 MiB download bound, so an accepted generation is always installable.

<a id="archive-private-dataset-contract-5-database-model"></a>
#### 5. Database model

<a id="archive-private-dataset-contract-51-approval-authoritative-server-side-state"></a>
##### 5.1 Approval (authoritative server-side state)

`public.dataset_access_approvals(user_id uuid primary key → auth.users(id) on delete cascade, status text check in ('approved','revoked'), created_at, updated_at)`.

- **A row is the only positive authorization.** No row ⇒ not approved. A `revoked` row ⇒ explicit revocation. Duplicate rows are impossible (primary key), and any query returning more than one row is treated as a configuration error and fails closed.
- RLS is enabled and no policy grants `anon` or `authenticated` any access; all privileges are revoked from `PUBLIC`, `anon` and `authenticated`. Only `service_role` (the backend) reads or writes it.
- Ordinary users cannot insert, update or delete approval, generation or activation rows, directly, via RLS, via a function they can call, or via user metadata.
- Revocation is explicit: an operator (not the user, not the signup trigger) writes `status = 'revoked'`. Nothing automatically un-revokes; restoration is a documented operator action (§10.2).
- The temporary test-phase signup trigger inserts `approved` **only** on `auth.users` INSERT (`ON CONFLICT DO NOTHING`). It never fires on login, token refresh or metadata change, and it never overwrites an explicit revocation. It cannot stop a revoked person from registering a new identity — an accepted test-phase limitation, never to be described as email verification.

<a id="archive-private-dataset-contract-52-generations-and-the-active-pointer"></a>
##### 5.2 Generations and the active pointer

`public.dataset_generations(generation pk, status, file_count, total_bytes, manifest_sha256, manifest_path, created_by, created_at, committed_at)` with

- `status in ('staged','committed','retired','rejected')`,
- `check (generation ~ '^g-[0-9a-f]{32}$')`, `file_count between 1 and 512`, `total_bytes between 1 and 134217728`,
- transitions allowed: `staged→committed`, `staged→rejected`, `committed→retired` (and `committed→committed` is a no-op). Anything else raises. A committed row's identity columns are immutable (trigger).

`public.dataset_active_generation(slot boolean primary key default true check (slot), generation references dataset_generations, previous1, previous2, generation_epoch bigint, updated_at)` — a single row (`slot = true`) holding the active generation and the two retained predecessors.

`public.dataset_activation_events(id, generation, previous_generation, action check in ('activate','rollback'), actor, epoch, created_at)` — audit only; never contains secrets or file contents.

<a id="archive-private-dataset-contract-53-activation-is-one-transaction-with-a-compare-and-swap"></a>
##### 5.3 Activation is one transaction with a compare-and-swap

`public.dataset_activate(candidate text, actor text, expected_epoch bigint)` — callable only by `service_role`:

1. Locks the pointer row (`SELECT … FOR UPDATE`).
2. Fails closed if the pointer is missing, the epoch does not match `expected_epoch` (concurrent publisher or stale retry), or the candidate is not `committed`.
3. Verifies the candidate's file count and total bytes against `dataset_generations` (which the publisher filled only after byte verification).
4. Sets `active = candidate`, shifts `previous1`/`previous2`, increments `epoch`, writes the audit row.
5. Returns the new pointer. A lost response after commit is safe to retry with the epoch the caller now reads back: the same candidate is already active, which is a no-op success.

Retention is exactly the pointer plus `previous1` plus `previous2`; a rollback is `dataset_activate(previous1, …, epoch)`, producing an audit row with `action = 'rollback'`. Byte availability is verified by the caller before and after the switch. No public URL is ever produced by a rollback.

<a id="archive-private-dataset-contract-6-endpoints-edge-function-dataset-delivery-gateway-jwt-verification-off-the-function-verifies-the-token-itself"></a>
#### 6. Endpoints (Edge Function `dataset-delivery`, gateway JWT verification **off**; the function verifies the token itself)

All responses carry `Cache-Control: no-store, private`, `Pragma: no-cache`, `X-Content-Type-Options: nosniff` and `Content-Type: application/json; charset=utf-8` **including every error path**. Bodies are small JSON objects; errors never name the caller, the account, a bucket, an object or an upstream status.

Request parsing: exactly one `Authorization: Bearer <token>` header (`^Bearer [A-Za-z0-9._-]+$`), no `?token=`, no cookie. Any other method than `GET` ⇒ 405.

Every request, in order:
1. Parse and verify the bearer token with `GET {SUPABASE_URL}/auth/v1/user` (service key in `apikey` only, caller's token in `Authorization`, `redirect: "error"`, 8 s deadline, `cache: "no-store"`).
2. `401` if the verifier rejects the token (401/403 from Auth) or returns no valid UUID subject.
3. `503` for any other verifier failure or malformed body.
4. Fresh authoritative approval query by the **verified** subject. `403 access_revoked` only for an explicit `revoked` row; `403 not_approved` for absence; `503` for errors, duplicates or unknown status.
5. Then, and only then, the route's own work.

| Route | Success | Notes |
|---|---|---|
| `GET /dataset-delivery/access` | `200 {"schema_version":1,"status":"approved"}` | step 4 only |
| `GET /dataset-delivery/manifest` | `200 {"schema_version":1,"generation":"g-…","files":[{path,size,sha256},…]}` | active **committed** generation only; entries ordered by path; re-validated against §3/§4 limits and its stored digest before returning. The body is **content**, not bytes: the endpoint re-serialises the manifest, so a client must not require the canonical byte form (the app does not). |
| `GET /dataset-delivery/file/{generation}/{path…}` | `200` exact bytes, `Content-Type: application/json`, `Content-Length` | fresh approval on every request; generation must equal the active or a retained generation record and `status = committed`; path must be an exact member of that generation's committed manifest; object name is built server-side from validated values |

| Situation | Status | `{"status": …}` |
|---|---|---|
| Approved | 200 | `approved` |
| Authenticated, explicit revocation | 403 | `access_revoked` |
| Authenticated, no approval | 403 | `not_approved` |
| Missing/invalid/expired token | 401 | `unauthorized` |
| Auth/DB/Storage failure, duplicate or unknown state, configuration error | 503 | `unavailable` + `reason` (see below) |
| Unknown generation/path, non-member, uncommitted/retired generation, unsupported manifest | 404 | `not_found` |
| Wrong method | 405 | `method_not_allowed` |

A `503` body also carries a `reason` naming the stage that failed, and nothing else:
`config` (the function's own environment), `verification` (the caller's token could not be
verified), `approval` (the approval lookup failed, duplicated or returned an unknown state),
`pointer` (the active-generation row could not be read), `generation` (a generation row,
manifest object or manifest digest could not be validated) or `object` (a file object was
missing, oversized or did not match its digest). The stage is not sensitive — it says nothing
about the caller, the account, the bucket or an upstream status — and without it a
misconfigured deployment is indistinguishable from a transient outage. Only `reason` is added;
the other error bodies stay exactly `{"status": …}`.

A `verification` failure may additionally carry `upstream`, the status Auth returned when it
answered with an error (not when it rejected the token — that is a `401`). This exists because
"verification failed" could not be told apart from "Auth dislikes our key" and cost a debugging
round (run 48982109518). It is safe here for a specific reason: the verification step already
failed, so no route ran and no caller reached any data. It is still gated behind
`DATASET_DIAGNOSTICS=1`, which must be unset once the deployment is healthy.

The function verifies a caller's token with the project's **public** key (`SUPABASE_ANON_KEY`,
or `SUPABASE_PUBLISHABLE_KEY`), not the service key: `/auth/v1/user` is an Auth surface, not a
service-role one. The service key stays in `apikey` only for PostgREST and Storage.

No error status is ever translated into `access_revoked`; only a freshly authenticated explicit revocation is. `401`/`403`/`404`/validation failures are never retried by the client; only transport failures and `503` are, with bounded backoff.

<a id="archive-private-dataset-contract-61-manifest--file-authorization-is-server-side-only"></a>
##### 6.1 Manifest / file authorization is server-side only

The client may not choose a bucket, host, scheme, URL or another user's identity, and it never sees a Storage URL. The backend's `service_role` key stays in the function's environment, is used only in `apikey`/`Authorization` to Supabase, and is never echoed, logged or placed in a response or a redirect target.

<a id="archive-private-dataset-contract-62-streaming-and-bounds-file"></a>
##### 6.2 Streaming and bounds (`/file`)

The backend streams the Storage object (no `arrayBuffer`), enforces the manifest `size` before and during the read, aborts on a `Content-Length` that disagrees with the manifest, on short/long bodies, on timeouts, redirects, disconnects and cancellation, and hashes the stream. A digest mismatch aborts the response rather than returning bytes. Client-side, the app streams into an app-private file, hashes while writing, and re-verifies before commit.

<a id="archive-private-dataset-contract-63-raw-and-decoded-path-handling"></a>
##### 6.3 Raw and decoded path handling

The route takes the path from the URL **after** the fixed `/dataset-delivery/file/` prefix. It rejects if the raw substring contains `%`, `\`, `?`, `#`, control characters, an empty or `.`/`..` segment, or is longer than 512 characters; then it percent-decodes once and re-applies §3; a decoded value that differs from the raw value is accepted only if it still satisfies §3 and has no `%` left. Because §3 forbids `%` and `\` outright, any encoding trick is a 404 rather than a normalization question. The generation segment is validated against §1 before use. Edge runtime normalization is not relied on: the function reads the raw path and applies the rules itself.

<a id="archive-private-dataset-contract-64-method-and-payload"></a>
##### 6.4 Method and payload

Only `GET`. A body, a `Content-Type` other than none, or a query string on any route ⇒ 405/400. No route accepts a user id, email, bucket, storage path or generation override from the caller except the generation segment of `/file`, which must be a retained committed generation.

<a id="archive-private-dataset-contract-7-publisher-contract"></a>
#### 7. Publisher contract

`python3 -m scripts.publish_private_dataset --source <dir> --expected <manifest-path-list> --dry-run | --confirm-publish --expected-epoch <n>`

1. **Validate before staging:** the exact expected path set (no missing, extra, duplicate, symlink, non-regular or unsafe path), schema version (`os.environ["PRIVATE_DATASET_CONTRACT"]` or the flag must equal `1`), per-file/aggregate/count limits, and — when `--semantic-validator` is supplied — the repository's semantic validator over the same tree. A failure leaves the active pointer untouched and exits non-zero.
2. **Stage:** `POST` each file to `datasets/<generation>/files/<path>` with `x-upsert: false`, then read every object back and compare length and SHA-256. Upload the manifest last. Any failure leaves a partial prefix; the exact object names are printed (non-secret) for authorized cleanup, and **nothing is activated**.
3. **Activate:** `service_role`-only RPC `dataset_activate(candidate, actor, expected_epoch)`. The caller reads the current epoch first; a mismatch aborts and reports the observed epoch. The candidate must already be `committed` (step 4).
4. **Commit + verify:** a second `service_role` call marks the fully verified candidate `committed` only if its generation row matches the recomputed manifest digest, file count and total bytes. Activation is refused for a non-committed candidate, so this order cannot be inverted.
5. **Retention:** nothing is deleted automatically. Active + `previous1` + `previous2` are retained, plus any generation inside the documented in-flight grace period; garbage collection is disabled until §11 gates are met.
6. **Secrets:** read `SUPABASE_SECRET_KEY` from the environment only; never printed, logged, put in a URL or a request header other than `apikey`. CI invokes this with `workflow_dispatch`/`push` on `main` only, `permissions: contents: read`, explicit `concurrency`, and no `pull_request_target`; an untrusted PR cannot reach the secret.

<a id="archive-private-dataset-contract-8-android-contract"></a>
#### 8. Android contract

<a id="archive-private-dataset-contract-81-expected-set-and-install"></a>
##### 8.1 Expected set and install

- `DatasetStore.allPaths` (74 files today) remains the expected set. A generation is installable only if its manifest lists exactly that set: no missing, extra, duplicate or unsafe path, schema exactly 1, `g-…` generation pinned for the whole update, every `size`/`sha256` valid, every byte verified while streaming, then the existing semantic/cross-reference validation.
- Installation is staged in an app-private directory and switched with one atomic pointer move; any failure keeps the previous complete generation. There is no CDN fallback and no implicit bundled-asset fallback for protected data (§8.4 records the current bundle limitation).

<a id="archive-private-dataset-contract-82-access-state-machine"></a>
##### 8.2 Access state machine

One account-bound coordinator owns `signed_out`, `checking`, `approved`, `denied`, `unavailable`, plus a separately represented `revocation: access_revoked` event.

- Freshness is measured with `SystemClock.elapsedRealtime()`; a session has an identity (user id + a monotonically increasing epoch). Every check carries its session identity and epoch; a response from an older epoch or another account is discarded and can never unlock, refresh or install.
- Bounds: each `/access` request has a 8 s deadline; `approved` is considered fresh for 30 s and forcibly stale at 60 s. A background recheck runs every 30 s while a protected surface or the overlay is active, so the worst-case observed staleness is 60 s plus one in-flight request (see §11 for the test that pins this).
- Any timeout, transport error, `503`, malformed body or unknown state ⇒ `unavailable`, which locks. `401` ⇒ `signed_out` (locks, keeps data). `403 not_approved` ⇒ `denied` (locks, keeps data). **Only** `403 access_revoked` for the current session escalates to the revocation action.
- Persisting `approved` locally is never authorization; a restart starts `checking` → locked until a fresh server answer arrives.

<a id="archive-private-dataset-contract-83-where-the-gate-applies"></a>
##### 8.3 Where the gate applies

- Entry, foreground resume, account change, widget start, and every 60 s while active (bounded by the schedule in §8.2).
- Destination boundary (`AppNavHost`) **and** the shell (bottom bar/rail hides Heroes/Items/Patch while locked), plus data presentation: while locked, no dataset-derived field, image, count, search result or callback is composed. Home shows only non-dataset content, sign-in and access status; Settings shows only non-dataset content (permissions, access, about) and hides dataset diagnostics.
- Widget: `MainActivity` launch, `WidgetBootReceiver`, `WidgetOverlayService.onStartCommand` (including the null-intent `START_STICKY` restart) and notification actions all consult the same coordinator; the service rechecks on its own schedule and on timeout/denial/sign-out/staleness removes the overlay, clears visible content and stops. A stale async result cannot restart it.
- Revocation deletion: only after a fresh authenticated `access_revoked` for the current session, lock first, stop the overlay, cancel transfers, clear in-memory UI, then delete app-owned `filesDir/mlbb-datasets` and the staged/temp caches inside app-owned paths. Failures are logged without data. This is not secure erasure and cannot remove bundled APK assets or outside copies.

<a id="archive-private-dataset-contract-84-current-limitation-bundled-assets"></a>
##### 8.4 Current limitation: bundled assets

The 74 JSON datasets, portraits and icons remain inside `app/src/main/assets` until the owner approves their removal (handoff §3.3). While they remain, a UI gate does not make those bytes private. `AssetImage` is restricted to bundled-relative or app-private file models (§11) so a dataset string cannot reach an arbitrary scheme/host.

<a id="archive-private-dataset-contract-9-deployment-record-point-in-time--re-verify-before-trusting"></a>
#### 9. Deployment record (point in time — re-verify before trusting)

- Project `gtevquouqrbubcimpnmn`, bucket `default` (private). Two accounts: `ph.server@pm.me` (approved) and `heighxomium@gmail.com` (no approval row). Migration `20261212000000_dataset_test_phase_access.sql` created `dataset_access_test_phase` + the insert-only signup trigger; the schema-1 tables in §5 are added by `20261212000100_private_dataset_generation.sql` and supersede it (the test table is kept, read-only, for the transition and is not the release policy).
- Functions deployed before this work: `dataset-access` (v1), `dataset-test-download` (v1).
- `dataset-delivery` (v1) was created from `scripts/build_private_dataset_function.py`'s bundle of
  `supabase/functions/dataset-delivery/` + `_shared/`. **Reconciled conflict:** the deployment
  connector available to this session creates an *inline single-file* function, so the deployed
  body is the esbuild bundle, not the multi-file source tree. A later edit to any source file must
  be re-bundled and redeployed with `update_edge_function`, and the bundled body must be diffed
  against `esbuild`'s output of the same commit. This is a known tooling limitation, not a second
  implementation: `_shared/` remains the only edited source.
- Test-only direct Storage read policy was dropped; a cached direct response remained readable after removal, which is why no client-direct path exists in this contract.

<a id="archive-private-dataset-contract-10-operations"></a>
#### 10. Operations

<a id="archive-private-dataset-contract-101-publish-a-real-generation-after-the-gates"></a>
##### 10.1 Publish a real generation (after the gates)

1. Build/validate the complete set from trusted `main` (`scripts/validate_assets.py` green).
2. `--dry-run` (prints the generation, count, bytes, manifest digest; uploads nothing).
3. `--confirm-publish --expected-epoch <current>` (stage, verify, commit, activate).
4. Verify: manifest and file requests for an approved and an unapproved account, exact count/hashes, and that the app installs exactly that generation.
5. Record the generation, digest, count, epoch and run id.

`publish-private-dataset.yml` does 1, 3, and part of 4 for you: it validates the tree, refuses a
publish without an `--expected-epoch` matching the live pointer, then after activation runs the
refusal probe and a delivery sweep (`scripts/test_private_dataset_live.py`) that fetches
`/access`, `/manifest` and every `/file` and compares each byte with the checked-in file.
Step 4's last clause — the app installing exactly that generation on a device — is still manual.

<a id="archive-private-dataset-contract-102-restore-or-revoke-an-account-operator-service_role-only"></a>
##### 10.2 Restore or revoke an account (operator, service_role only)

```sql
-- approve / restore
insert into public.dataset_access_approvals(user_id, status) values ('<uuid>','approved')
  on conflict (user_id) do update set status='approved', updated_at=now();
-- revoke
insert into public.dataset_access_approvals(user_id, status) values ('<uuid>','revoked')
  on conflict (user_id) do update set status='revoked', updated_at=now();
-- verify
select user_id, status, updated_at from public.dataset_access_approvals where user_id='<uuid>';
```

After any revocation experiment, restore the approved test account and verify it separately (`select`), even if the experiment failed.

<a id="archive-private-dataset-contract-103-turn-off-the-diagnostics-field-after-a-healthy-publish"></a>
##### 10.3 Turn off the diagnostics field after a healthy publish

`DATASET_DIAGNOSTICS=1` makes a `verification` failure include the status Auth returned. It is
safe (the verification step already failed, so no route ran and no caller reached data) but it
is not meant to stay on. After a publish whose delivery sweep passes end to end, unset it:

```sql
-- an edge function secret, not an APK value: use the project's secret store or the dashboard
-- (this repository's only authenticated deployment path is the connector, which cannot run here)
```

Then confirm with a request that has no `x-diag-key`: a forced verification failure must come
back as exactly `{"status":"unavailable","reason":"verification"}` with no `upstream`.

<a id="archive-private-dataset-contract-104-roll-back-a-generation"></a>
##### 10.4 Roll back a generation

Read the pointer, then `select public.dataset_activate('<previous1>', 'operator:<name>', <observed_epoch>)`; verify byte availability of the target before and after; confirm the audit row with `action = 'rollback'`.

<a id="archive-private-dataset-contract-11-verification-matrix-each-line-maps-to-a-named-test"></a>
#### 11. Verification matrix (each line maps to a named test)

| Contract area | Automated test |
|---|---|
| §1/§3 generation and path grammar, limits, manifest canonical form | `scripts/tests/test_private_dataset_manifest.py` |
| §4 shared vectors across Python/TS/Kotlin | `scripts/tests/test_private_dataset_contract.py` (+ `supabase/functions/tests/contract.test.mjs`, `app/src/test/.../PrivateDatasetContractTest.kt` read the same fixtures) |
| §5 RLS, grants, insert-only trigger, revocation precedence, epoch CAS | `supabase/functions/tests/dataset-delivery.test.mjs`; live SQL assertions are run ad hoc against the project (there is no committed `test_private_dataset_backend.py`) |
| §6 access/manifest/file, errors, headers, no-store, bounds | `supabase/functions/tests/dataset-delivery.test.mjs`; live refusals via `scripts/test_delivery_endpoint.py` |
| §7 publisher validation, manifest-last, no activation on failure | `scripts/tests/test_publish_private_dataset.py` |
| §8 state machine, epoch/session, freshness, deletion rules | `app/src/test/.../DatasetAccessCoordinatorTest.kt` |
| §8.2/§8.3 gate coverage, locked Home/Settings, widget stop | `app/src/test/.../AccessGatingTest.kt`, `PrivateDatasetInstallerTest.kt`, `AppShellLockTest.kt` |
| Live delivery after a publish: `/access`, `/manifest`, every `/file` byte, plus inactive/unsigned/unapproved refusals | `.github/workflows/publish-private-dataset.yml` ("Fetch the published generation the way a device would") → `scripts/test_private_dataset_live.py`, with offline tests in `scripts/tests/test_private_dataset_live.py`. Skips, rather than passing, when no approved test password is configured; the device check below is then the remaining proof. |
| Revocation with the same token, and restore | The approval row is read per request (`approvalFor`), so revocation takes effect on the next request with no session change; exercised by `DatasetAccessCoordinatorTest.kt` offline. There is no committed live workflow for it. |

The device check is still required: no automated test here signs in as a person on a phone,
installs a generation over the network and renders it.


<a id="archive-release-publisher-pin-audit"></a>
## Consolidated record: `release-publisher-pin-audit.md`

> Preserved from `release-publisher-pin-audit.md` during the documentation consolidation on 2026-12-12.
> This is a reference record, not new verification or approval. Original status statements,
> line-number citations and proposed workflows describe their original point in time.

<a id="archive-release-publisher-pin-audit-source-release-publisher-and-embedded-pin-audit"></a>
### Source release-publisher and embedded-pin audit

<a id="archive-release-publisher-pin-audit-changes-and-scope"></a>
#### Changes and scope

The source `release.yml` legacy `build_release` input and entire `build-release` job are removed, including its version allocator, signing-secret access and `gh release create`. Local Gradle release builds remain possible. CI, dataset updates, opt-in private debug diagnostic artifacts and public JSON sync remain. Before script grouping, JSON sync was compared byte-for-byte against the Phase A state. The subsequent directory reorganization updates only its script paths/module commands; the JSON sync gates and publication scope are preserved.

All eight local workflow files were searched for Android release tasks and GitHub release publication. The corresponding eight remote workflow registrations were also enumerated read-only. The legacy job was the only identified Android release publisher in these source workflows. Other contents-write jobs support dataset commits or branch deletion; the private dataset publisher is not an APK publisher.

This is not proof that external processes cannot publish. PAT holders, GitHub Apps, authorized people, external CI and workflows in other repositories can potentially publish independently. Those must be inventoried by the owner. Old workflow revisions may also be dispatched on old refs by authorized users. Removal takes effect for the updated workflow revision after merge; it is not a repository-wide server-side publication lock and does not revoke credentials or cancel old runs. No such settings or credentials were changed.

<a id="archive-release-publisher-pin-audit-what-the-current-hardening-gate-actually-proves"></a>
#### What the current hardening gate actually proves

`scripts/security/hardening_lanes.py::_pinned_signer_cert` reads **only** `os.environ['EXPECTED_CERT_SHA256']`. It checks for a nonempty 64-character hex value. It does not read signer certificates, BuildConfig/DEX constants or native pin data from the APK. The output/help now states this explicitly. Existing ZIP entry checks prove only that both `libsentinel.so` entries exist, not their pin values or enforcement logic. R8 mapping and manifest-debuggable checks are independent checks, not signer authorization.

<a id="archive-release-publisher-pin-audit-finished-apk-reliable-checks-and-limitations"></a>
#### Finished APK: reliable checks and limitations

1. Run Android SDK `apksigner verify --verbose --print-certs` on the exact final APK and compare the parsed signer certificate SHA-256 against an independently approved certificate fingerprint. Fail on tool errors, unrecognized output, unexpected extra signers or an unapproved signer. Compare the certificate digest, not the public-key digest. Do not derive the approval solely from the keystore used by the build. This verifies the APK signature and signer identity, **not the embedded application pin**.
2. Extract the manifest application ID, version name and version code from that same APK, rather than trusting build environment variables. For sideloading the approved pin should match the actual APK signer; Play's installed signer is a separate distribution consideration.
3. The Kotlin pin starts as `BuildConfig.EXPECTED_CERT_SHA256`. R8 may inline, rename or eliminate the original field/class, so finding a matching DEX string is only corroboration. Absence of that field or a simple string-search result cannot prove enforcement.
4. Native `sentinel.cpp` defines a 64-byte `kObfPin`, XOR-encoded at compile time using `SENTINEL_SALT`; each ARM ABI has its own binary. Salt comes from versionName's Java hash and versionCode in Gradle, using wrapping unsigned 32-bit arithmetic. CMake builds with `-O2` and hidden visibility; the optimizer may change storage/code layout. There is no stable exported pin getter or verifiable record format. A raw byte search for a recomputed encoding is not reliable proof of the pin used by execution. Checking only one ABI is insufficient.
5. Stronger evidence requires reviewed per-ABI native disassembly/data-flow analysis of the extracted libraries, or a deliberately designed, independently validated artifact inspection interface plus behavioral tests. A future inspectable pin record alone would prove record contents, not that executable code uses them. Do not call the current gate embedded-pin verification.
6. Behavioral installation/launch tests can corroborate a specific device/ABI path, but are not a universal static proof. The native code deliberately treats the public test key as report-only and permits signer parse failures; it is not a fail-closed release-authenticity verifier. Host tests compile the source separately, not the final packaged ARM libraries. No APK was built, re-signed or installed for this investigation.

<a id="archive-release-publisher-pin-audit-pending-gates-and-historical-audit"></a>
#### Pending gates and historical audit

The highest distributed versionCode remains unknown. Ten historical release APK assets were inventoried, but downloads redirect to a host unavailable in this workspace; no manifests were inspected. Distribution outside GitHub is unconfirmed. No baseline or production allocation is established here.

The runner agent may prepare its reviewed preflight and release design, but allocation/signing/publication stay blocked pending the verified baseline, legacy/external publisher coordination, independent signer approval and explicit test-release approval. This document does not authorize release execution.
