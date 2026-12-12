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

**Evidence:** The private-dataset contract explicitly says the dataset JSON and artwork remain under `app/src/main/assets` and that a UI gate cannot make those bytes private (`docs/temp/private-dataset-contract.md:205-207`). `DatasetStore.open()` falls back to the APK asset when no usable downloaded override exists (`app/src/main/java/com/mlbb/plus/ui/model/DatasetStore.kt:98-102`). The current asset validator reports the Kotlin manifest's 74 protected paths matching disk.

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

**Evidence:** `PrivateDatasetInstaller` creates a staging directory but does not write file responses into it; instead, it collects each verified file into a `ByteArray`, retains the complete set in a `LinkedHashMap`, then passes it to `DatasetStore.installGeneration()` (`ui/model/access/PrivateDatasetInstaller.kt:67-94,104-124`). The store then holds parsed `JSONObject`s while writing another staging copy (`ui/model/DatasetStore.kt:143-167`). The contract permits up to 128 MiB aggregate (`PrivateDatasetContract.kt:21-27,141-155`). On the server, `_shared/backend.ts:getObject()` retains incoming chunks and assembles a second full `Uint8Array` before the response is wrapped as a `Blob` (`supabase/functions/_shared/backend.ts:312-372,455-463`). This is not end-to-end streaming as described in `docs/temp/private-dataset-contract.md:161`.

**Impact:** Current generation size is about 2.07 MB, so this is not an observed current-memory failure. But the accepted contract ceiling is 128 MiB, and client-side byte arrays, copies, parsed objects and staged files can multiply peak memory on low-RAM Android devices; the Edge Function also buffers each object up to its 8 MiB per-file limit.

**Recommendation:** Stream each file to a bounded app-private staging file while hashing, validate from staged files, and avoid duplicating the entire generation in memory. On the server, hash and size-check incrementally and stream only after verification, or tighten documented/accepted limits to measured safe bounds.

### P2 — Password field is saveable, then is discarded during an unsuccessful auth attempt

**Evidence:** `SignInCard` stores both email and password with `rememberSaveable` (`ui/screens/AccessGateScreen.kt:172-175`). When `authWorking` becomes true, `AccessGate` removes the card from composition (`:99-104`); on an error it is recreated. The password field is submitted directly from that saved state (`:194-215`).

**Impact:** A password can be placed in Android saved-instance state for configuration/process restoration, even though the encrypted session store intentionally documents that it never persists a password. Conversely, once a request starts, the form is unmounted and a failed sign-in/signup can return with empty fields, forcing re-entry. This is a privacy and UX inconsistency, not evidence of a password being placed in the app's regular backup.

**Recommendation:** Do not save the password with `rememberSaveable`; keep the form mounted but disabled while the request runs, preserve only the email if desired, and clear the password deliberately after success or on leaving the gate.

### P2 — Account lifecycle is incomplete for a general release

**Evidence:** The app exposes sign-up, sign-in, refresh and sign-out only (`ui/model/access/DatasetAuthClient.kt:30-35`; `AccessGateScreen.kt:172-216`). No password-recovery/reset or account-deletion flow was found. The private delivery plan itself calls out signup, email verification, reset, logout, refresh and account recovery as flows to define (`docs/temp/private-dataset-delivery-plan.md:76`).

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

**Evidence:** In `.github/workflows/publish-private-dataset.yml`, `mode=publish` activates the generation first (`:90-127`), then runs the authenticated live sweep (`:138-160`). `scripts/test_private_dataset_live.py:327-337` prints `SKIP account checks` and returns exit code 0 if approved-account credentials are absent, so the GitHub step remains successful on that path. Even with an approved account configured, `check_refusals` checks the unapproved account only when `config.unapproved` is true (`:301-313`), while `run()` prints that inactive, unsigned **and unapproved** callers were all denied unconditionally (`:316-324`). The workflow contains no device-check step after this sweep; its “verify a device” text is advisory, while `docs/temp/private-dataset-contract.md:282-286` says a device check is still required and that the live sweep may skip.

**Impact:** A green publish workflow does not necessarily prove that an approved client can fetch the just-activated generation, that an unapproved account is rejected, or that Android can install/render it. If the post-activation sweep fails, the workflow has no automatic rollback; the new generation remains active until an operator switches the pointer. The current presence of the test-account secrets and the outcome of any particular live-account branch were not inspected, so this is a conditional gate weakness, not a claim that a specific run skipped.

**Recommendation:** For `mode=publish`, require the approved and unapproved test-account configuration and fail (not succeed) when either check is skipped; emit separate outcomes so a `PASS` cannot imply an unexecuted denial test. Make the required Android device/install check an explicit protected approval or verifiable step before treating publication as complete, and define rollback if any post-activation verification fails.

### Second-pass verification and limits

- Read-only GitHub metadata confirmed the workflow is active and the public mirror's current-head deletion; the latest main workflow run (`48989966821`) did not republish data because its change-scope check found no dataset/tooling change. The republish behavior above is therefore a reachable path, not an observed new publication in that run.
- The expanded frontend review covered auth/access navigation, tracker/mini widgets, settings, Compose semantics/resources and related tests; no additional distinct UI defect was validated for this addendum.
- Supabase function/project metadata and source remained read-only; no backend data or product code was changed. Deployed function byte-for-byte parity with this checkout remains unverified.
- Focused offline Python tests passed: `scripts.tests.test_private_dataset_live` (31 tests) and `scripts.tests.test_sync_cdn_assets` (14 tests). The first pins the skip-and-exit-zero behavior; neither test executes the GitHub Actions workflow or verifies a real Android device. `git diff --check` also passed. The earlier full Python/Edge/Ruff/asset results and their limitations remain as recorded above; Android Gradle verification still cannot run here without Java. The latest PR run (`48997135404`) did not start `python-tests` because of failed payments/spending-limit restrictions; `ci` was skipped, so this is an infrastructure block, not a test failure.
