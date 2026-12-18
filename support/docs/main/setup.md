# Setup, build and verify

## 1. Requirements

| Tool | Version | Why |
|---|---|---|
| JDK | 17 | AGP 9.5.3 / Kotlin 2.5.0 toolchain (CI uses Temurin 17) |
| Android SDK | Platform 37.1, Build-Tools 37.0.0, platform-tools | `compileSdk 37.1`, `targetSdk 36` |
| NDK | 27.2.12479018 | builds `libsentinel.so` (pinned in `app/build.gradle.kts` and in the shared CI setup action, `.github/actions/android-setup`; the `ci` job does not install it) |
| CMake | 3.22.1 | same |
| Gradle | 9.9.4 | via the committed wrapper (`./gradlew`) — do not use a system Gradle |
| Python | 3.12, standard library only | `support/scripts/` producers, validator, tooling tests (not needed to build the APK) |
| `apkanalyzer` (cmdline-tools) | latest | optional; `hardening_lanes.py` skips the `debuggable` check without it |

Android Studio (any release that supports AGP 9.1) or the command line both work. `local.properties` must point at the SDK (`sdk.dir=…`); it is git-ignored. `gradle.properties` sets `-Xmx4g`, parallel execution, configuration cache and 4 workers — lower them on a small machine.

Device: Android 10+ (`minSdk 29`). Release APKs ship **arm64-v8a + armeabi-v7a** — one universal APK that installs on both 64-bit and 32-bit ARM devices; debug APKs include every ABI so x86 emulators work.

## 2. Build

```bash
./gradlew :app:assembleDebug          # app/build/outputs/apk/debug/app-debug.apk  (application id com.mlbb.plus.debug)
./gradlew :app:assembleRelease        # app/build/outputs/apk/release/*.apk        (minified, shrunk, signed — see §3)
./gradlew :app:bundleRelease          # app/build/outputs/bundle/release/*.aab
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

| | debug | release |
|---|---|---|
| Application id | `com.mlbb.plus.debug` (`-debug` version suffix) | `com.mlbb.plus` |
| R8 / resource shrinking | off | on (`proguard-android-optimize.txt` + `app/proguard-rules.pro`) |
| ABIs | all | `arm64-v8a` + `armeabi-v7a` (universal) |
| Native sentinel | built, **not armed** | built and armed at `Application.onCreate` |
| Signing | AGP's auto-generated debug key | upload key from env, else the committed test key |
| Installable next to the other variant | yes (different id) | yes |

The first build downloads AGP, Compose BOM 2026.12.00, Navigation Compose 2.10.2, Coil 3.7.0, kotlinx-serialization, RootBeer 0.1.2, the Tabler icons KMP library and the three Google sign-in artifacts (`androidx.credentials`, `credentials-play-services-auth`, `googleid` 1.2.1); nothing else is needed, and no repository beyond `google()`/`mavenCentral()` is configured.

## 3. Signing and the signer pin

`app/build.gradle.kts` reads four optional environment variables:

| Variable | Meaning |
|---|---|
| `KEYSTORE_PATH` | path to the upload keystore; when unset the build signs with the **committed test key** `app/keystore/mlbb-test-release.jks` (password and alias `mlbb-test`, public on purpose) |
| `STORE_PASSWORD`, `KEY_PASSWORD` | keystore and key passwords |
| `KEY_ALIAS` | defaults to `upload` |
| `EXPECTED_CERT_SHA256` | the SHA-256 of the certificate the app expects to be *installed* with, baked into `BuildConfig.EXPECTED_CERT_SHA256` and into the native sentinel; `UNPINNED` when unset. `python3 -m support.scripts.security.pin_signer` derives it from `KEYSTORE_PATH`/`STORE_PASSWORD`/`KEY_ALIAS` when the variable is absent and writes it to `$GITHUB_ENV`, so CI never needs `keytool` invoked by hand; the variable itself always wins and is the only correct source for a Play-signed build (see [`hardening.md` §1](hardening.md#pinning-the-expected-signer)) |

Behaviour that follows from these: a local build signed with the test key reads **Test-signed build** in Settings (`INTERNAL_TEST_CERT_SHA256` is derived from the committed test keystore at configuration time); a pinned build whose installed certificate differs reads **Modified copy** and crashes at launch; an unpinned build only refuses a renamed package. The legacy `release.yml` release job is gone; its replacement is the final steps of the `build` job, which build for publish only with the upload keystore (`RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD`, `KEY_ALIAS`) — without it they downgrade to a debug build with a warning, and a failed upload warns without failing the run — pins the signer from that keystore when `EXPECTED_CERT_SHA256` is unset, and run the hardening gate on the exact bytes they upload, in the same job. It never signs a published build with the committed test key. Stages are dispatchable independently, and a publish additionally requires the `build` job's own build and hardening steps to have succeeded first (2026-12-15) — what it publishes is still proved inside it: the keystore-gated publish decision, its own build, its own verifier ([`pipeline.md` §2](pipeline.md#2-running-a-refresh)). Local builds can still use `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`, and `KEY_ALIAS`; absent overrides, local release builds use the public test key. Never distribute that key as a production identity. Existing remote secrets were not changed.

`CDN_SYNC_TOKEN` is no longer used: the public JSON dataset mirror it authenticated was retired on 2026-12-14 ([`pipeline.md` §4](pipeline.md#4-public-mirror--retired-on-2026-12-14)), so no workflow reads it and it can be deleted from repository secrets. That PAT can also be revoked on `heighxomium/repo.cdn`, which nothing writes to any more. No CI artifact is uploaded any more: the `ci` and `build` jobs' diagnostics (test totals and failures, lint findings, the debug APK's size) go into the job summary, because the repository's artifact storage quota is exhausted and every upload failed on a green run. That summary is diagnostics, not release publication; the only publication path is the `build` job's final steps.

### Release version inputs

Local builds without overrides retain `versionName = "1.0.0"` and `versionCode = 1` (debug adds `-debug`). To stamp a reviewed release version:

```sh
./gradlew :app:assembleRelease :app:bundleRelease \
  -PreleaseVersionName=v.2026.1212.123.49000000000 \
  -PreleaseVersionCode=261212123
```

These commands build locally; signing still uses the documented local test-key fallback unless real signing inputs are provided. They do not publish anything.

- Supply **both** Gradle properties. A partial property pair fails rather than borrowing a value from the environment.
- When neither property exists, Gradle accepts the legacy `APP_VERSION` / `APP_VERSION_CODE` environment pair. A partial environment pair also fails. A complete property pair takes precedence over environment values.
- Names must match `[A-Za-z0-9][A-Za-z0-9._-]{0,127}`. Empty values, whitespace, quoting characters and control characters fail; values are not silently trimmed.
- Codes must be decimal integers without signs or leading zeros, from **1 through 2,100,000,000** inclusive. Empty, fractional, negative and overflowing values fail during configuration.
- The resolved values feed `defaultConfig`, BuildConfig/manifest metadata and the existing native sentinel salt. The removed legacy workflow no longer passes or allocates versions; the external workflow must pass both properties explicitly.
- Input validation does **not** allocate unique codes or check prior releases. The external release workflow must enforce monotonic codes, inspect the actual APK metadata, and verify the tag target before production publication. The removed legacy date-based formula is not an allocator to reuse.

> **Test-signed means local testing only.** The public test key remains available for local `assembleRelease` builds, but no source release workflow remains. Any external release workflow must independently reject the test signer. See [`hardening.md` §6](hardening.md#6-release-checklist).
>
> **Signing-material hygiene.** The unused tracked `default.p12` and `secrets.txt` have been removed; only the documented public test keystore remains. `secrets.txt` contained encoded keystore material and password entries, so treat its associated key as compromised and do not reuse it. Rotate/revoke it if it was used for signing, and keep replacement signing material in CI secrets only. Removal from the current tree does not erase the blobs from Git history.

## 4. Verify

```bash
python3 -m unittest discover -s support/scripts/tests -t . -p "test_*.py"   # offline Python: client, probes, producers, validator, publisher, dataset-sync library, sentinel
python3 -m support.scripts.validation.validate_assets            # bundled JSON + portrait/emblem checks (exit 0 = pass; warnings listed)
./gradlew :app:testDebugUnitTest                         # 425 JVM test methods in 62 files (JUnit 4 + Robolectric)
./gradlew :app:lintDebug                                 # Android lint
python3 -c "from scripts.security.hardening_lanes import list_lanes; list_lanes()"   # lane table
python3 -m support.scripts.security.hardening_lanes              # verify the release APK (uses the mapping/report if present)
python3 -m support.scripts.security.asset_digests                # bundled assets still match integrity/bundled.sha256
ASSET_DIGESTS_WRITE=1 python3 -m support.scripts.security.asset_digests   # regenerate that manifest after a data change
```

The two Gradle gates need a JDK, and `ruff` needs installing (`python3 -m venv` + `pip install ruff==0.17.6`; PEP 668 only blocks system-wide installs). Both are cheap to run and both have caught real regressions, so neither should be skipped where the environment allows it — [`TD-010`](../temp/history.md#archive-technical-decisions) records how a check that cannot run is reported instead.

Where the Kotlin side is edited without a JDK, the insurance is to copy an existing test's call shape rather than recall an API. Three traps, all paid for in CI time. **Imports, in both directions:** `assertExists()` and `assertDoesNotExist()` are **members** of `SemanticsNodeInteraction` and take no import, while `assertIsDisplayed()`, `performScrollTo()` and `assertContentDescriptionContains()` are extensions in `androidx.compose.ui.test` and do. Importing a top-level function that is really a member is an unresolved reference, and *calling* an extension without importing it is the same error from the other side — the first took the whole `ci` job down on 2026-12-09, the second did it again on 2026-12-11, and neither runs a single test. **Clicks that never land:** `performClick()` injects a tap at the node's coordinates and does **not** scroll, so a node below the fold in Robolectric's small window is clicked in the empty and its callback never fires — the assertion that catches it is the one on the callback, not the one on the node (`HomeScreenInputsTest`, 2026-12-11). Scroll first whenever the node is not certainly visible: `onNodeWithTag(tag).performScrollTo().performClick()`.

`release.yml` runs the same commands in its three stages — `assets` → `ci` → `build`, with publishing as `build`'s final steps — each dispatchable on its own, and a dispatch runs a stage without requiring the others to have succeeded ([`pipeline.md` §2](pipeline.md#2-running-a-refresh)).

On the device: **Settings → HARDENING LANES** must read the expected verdict (§3); **Settings → Game datasets** lists the installed dataset versions; **Settings → Data status & troubleshooting** inspects every bundled dataset and guide version and ends with the consolidated DATA SOURCES & CREDIT block; tap any **"API source"** link (Heroes, Home's tier row, Hero Detail's cards, Item Detail's tabs) and confirm it lands on that section already expanded and scrolled to — the scroll is the one part of the arrival no unit test can assert, because Robolectric lays out no real scroll extent. Then **Home → Launch Widget** and confirm the guide bubble appears.

## 5. Device permissions and OEM settings

| Permission | Why | Where |
|---|---|---|
| `SYSTEM_ALERT_WINDOW` ("Display over other apps") | the floating guide is a `WindowManager` overlay | Home → **Enable Widget** or Settings → first card opens the system screen; `MainActivity.launchWidget`, `JetOverlay` and `WidgetBootReceiver` all refuse to show without it |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS` | the overlay runs as a `specialUse` foreground service with a notification on its own channel | declared but never requested at runtime, so on Android 13+ the service notification stays hidden until the user enables notifications for the app in system settings; the overlay itself is unaffected |
| `RECEIVE_BOOT_COMPLETED` | `WidgetBootReceiver` restarts the overlay after reboot when *Auto start from background* is on | Settings → Background start |
| `INTERNET` | every launch: session restore and sign-in (`DatasetAuthClient` → Supabase Auth), the approval check and its 30-second recheck (`DatasetApiClient` → `/access`), and the dataset download (`DatasetUpdater` → the project's Edge function); nothing else in the app makes a request | — |

Autostart and battery-optimisation screens differ per OEM; **Home** (hint card) and **Settings → Autostart / Background start** prioritize the detected OEM family (`Build.MANUFACTURER` / `Build.BRAND`), verify each target activity is enabled, exported, and unblocked by permissions, and cascade across MIUI/HyperOS, ColorOS/Realme UI/OxygenOS, FuntouchOS/OriginOS, EMUI/HarmonyOS/MagicOS, One UI (official *Never sleeping apps* deeplink), HiOS/XOS, ZenUI, Flyme, and legacy Nokia/LeEco screens (`BackgroundStartSettings.kt`) before falling back to Android's battery-optimization list and finally the app's own details page — with OEM-tailored manual instructions. `allowBackup="false"` plus `backup_rules.xml` / `data_extraction_rules.xml` exclude everything, so preferences and dataset generations never leave the device through backup or device transfer.

## 6. Dataset updates without a new release

The app ships a complete dataset in the APK, so no screen has to download anything — but a screen is only shown to an approved account, and that approval is re-checked every 30 seconds ([`overview.md` §5.4](overview.md#54-access-decides-whether-the-data-is-shown)).
A newer generation is downloaded only when the user is signed in **and** their account is approved:
Settings → Game datasets → update asks the project's Edge function for the manifest, pulls every file
from it, verifies each size and digest, validates the whole set against the bundled assets, and only
then switches the active generation. The previous generation stays on disk for rollback, and any
failure — a denial, a revocation, an outage, one bad byte — leaves the installed set untouched. The
Download log under the card is plain text for bug reports: one line per file with its size and
duration, plus the outcome, and **Copy log** puts it on the clipboard. The last 300 lines survive the
screen (rotation, retry, restart), because the report is written after the failure.

There is no public URL in this path: the request carries the account's own session token, the server
refuses unsigned and unapproved callers, and a guard in `support/scripts/tests/test_sync_cdn_assets.py` fails
the build if an unauthenticated dataset URL reappears in the app
([`pipeline.md` §5](pipeline.md#5-in-app-update-datasetupdater--privatedatasetinstaller--datasetstore)).

No public copy is published: the release workflow's mirror was retired on 2026-12-14, so the
private server is the only dataset path and an activation is live for every approved device. The
private-delivery rules are in [`pipeline.md` §5](pipeline.md#5-in-app-update-datasetupdater--privatedatasetinstaller--datasetstore)
and `support/docs/temp/private-dataset-contract.md`.

## 7. Accounts: recovery, confirmation and deletion

The app owns three account actions and no authorization decision. All three go through the project's
own Auth endpoints or the `account` function; none of them can widen what an account may see.

**Password recovery.** The sign-in card's *Forgot password?* asks `POST /auth/v1/recover` for the
typed address. The server answers the same way whether or not an account exists, and the app repeats
that in the copy: `Sent` means the request was accepted, never that mail was delivered and never that
an address is registered. The reset email links to `mlbbplus://auth/reset`, which the app receives
through the intent filter on `MainActivity` (a URI fragment, so the Activity reads the raw intent
data) and keeps in memory — not in the session store — until a new password is saved. Saving it calls
`PUT /auth/v1/user` with that token and then `POST /auth/v1/token?grant_type=refresh_token` to prove
the result, which is what signs the account in. A link that arrives without both tokens, or with
`#error=…`, changes nothing.

Three project settings must agree with the app or the link opens nothing (values are changed in the
dashboard, never committed):

| Setting | Value | Why |
|---|---|---|
| `site_url` | any real page of the project (not `localhost`) | it is where links that are *not* on the allow list land |
| `uri_allow_list` | `mlbbplus://auth/reset` | without it the redirect is refused and the email carries the fallback site URL |
| SMTP (`smtp_host`, sender) | `smtp.gmail.com:587`, sender `heighxomium@gmail.com` (Google App Password in the dashboard only) | without a mailer, `/auth/v1/recover` accepts the request and no mail leaves; the app cannot see the difference |

A custom URI scheme is readable by any app on the device that registers the same scheme. The tokens
are short-lived and single-use, and the only thing they can do is set a password for the account the
mail was sent to — but a device that may already be compromised is the case where a reset link should
be treated as a credential. Moving to an `https://` App Link (a served `assetlinks.json` plus a
verified host) is the upgrade path; nothing in the app assumes the scheme beyond the constant
`RECOVERY_REDIRECT` and the manifest filter.

**Where the backend lives.** The Edge functions and the SQL migrations are `support/supabase/functions/`
and `support/supabase/migrations/` — not a root `supabase/`. Nothing here calls the Supabase CLI
(deploying is `python3 -m support.scripts.delivery.deploy_private_dataset`, which bundles the function
and calls the Management API), but a laptop that does wants `supabase --workdir support …`, because
the CLI looks for `./supabase` in the current directory. `support/supabase/README.md` says the same
thing next to the code.

**Email confirmation.** The project runs with `mailer_autoconfirm` off: sign-up returns no session
and the account has no approval row until the address is confirmed through the emailed link
(`GET /auth/v1/verify?type=signup`, redirecting to `mlbbplus://auth/reset#…&type=signup`). The
database enforces this: the `dataset_on_email_confirmed_approval` function
(`support/supabase/migrations/20261216000000_dataset_email_confirmation_approval.sql`) inserts the
`approved` row only when GoTrue stamps `auth.users.email_confirmed_at` (insert of an already
confirmed user, or the update the confirmation link makes); a fresh sign-up therefore has no access
until the link is followed, and an explicit `revoked` row still wins over it. The confirmation link
and the reset link share the one allow-listed URI, and the app tells them apart by `type`: a
`type=signup` link proves the session with a refresh and signs in, a `type=recovery` link still
asks for a new password. A sign-in rejected with `email_not_confirmed`, or a sign-up answered
without a session, becomes `AuthFailure.EMAIL_UNCONFIRMED`, and the gate then offers *Resend
confirmation email* (`POST /auth/v1/resend`). Sign-up and resend both send `redirect_to` as a query
parameter so the mail carries the in-app URI.

**Mail delivery.** The project has custom SMTP on (`smtp.gmail.com:587`, sender
`heighxomium@gmail.com`, a Google App Password held only in the dashboard), with
`rate_limit_email_sent` at 20/hour — Gmail's personal ceiling is ~500/day, so treat it as
development/low-volume sending rather than dependable production mail. Supabase's built-in mailer
(`smtp_host` unset) delivers only to organization team-member addresses and is capped at 2
emails/hour project-wide; any other address fails at sign-up with `email_address_not_authorized`.
Never commit the App Password.

**Google sign-in.** `external_google_enabled` is on, with **two** client ids in the provider's
*Authorized Client IDs*: the Web client (the audience of the token the app requests) and the
Android client (which binds the Google Cloud project to package `com.mlbb.plus` and the release
signing certificate). The app requests the ID token through Android's Credential Manager and
exchanges it with `POST /auth/v1/token?grant_type=id_token`; the web client id ships as the
public `BuildConfig.GOOGLE_WEB_CLIENT_ID` (`-PgoogleWebClientId=…` overrides it for a separate
staging project — it is a public identifier, not a secret, and nothing reads a service-role key
here). The project's **nonce check is enabled** (`skip_nonce_check` off), so the app generates a
fresh nonce per attempt: Google signs its SHA-256 hex, and the raw value travels with the token
so the server can hash and compare it. A Google sign-in for an address that already has a
password account links the two (GoTrue does that for a provider-verified email) and signs in as
that account.

**What that means for approval — read this before inviting users.** The approval rule in
`20261216000000_dataset_email_confirmation_approval.sql` is "approved once `auth.users.email_confirmed_at`
is set", and for a provider sign-in GoTrue sets it itself: `external.go` calls `user.Confirm(tx)`
when the provider says the email is verified (`decision.CandidateEmail.Verified`). So a Google
sign-in is **approved at once**, by the same trigger that approves a followed confirmation link —
Google is the proof of the mailbox. The implication is deliberate but worth stating: anyone with a
Google account can sign in and read the datasets without the owner approving anything, which is a
**wider door than the password path only if Google verification is trusted as equal to the
confirmation mail**. Signing in is still not access by itself (`DatasetAccessCoordinator` re-checks
the approval server-side and the app stays locked until that answer), and an explicit `revoked` row
still wins — `ON CONFLICT DO NOTHING` means a revocation survives a later Google sign-in. To make
Google an owner-approved path instead, the rule has to change (for example, only approve a row for
an email/password confirmation, and let the owner insert Google users' rows by hand); that is a
migration plus an owner decision, not a client change. On 2026-12-16 the owner decided to **keep
automatic approval** for provider-verified Google sign-in.

A debug build has application id `com.mlbb.plus.debug`, so it needs its own Android
client (same package suffix and its debug SHA-1) before the chooser will hand it a token; the
release client does not cover it.

**Operational approval & revocation runbook (no owner policy assumed).** The authoritative table
is `public.dataset_access_approvals` (`user_id`, `status` in `'approved'`/`'revoked'`, `created_at`,
`updated_at`). An explicit `'revoked'` row always wins over the confirmation trigger
(`ON CONFLICT (user_id) DO NOTHING`). Operators inspect, approve, or revoke using `service_role` /
Supabase SQL Editor (never from the client):

```sql
-- Inspect one user's current status (substitute the UUID from Auth → Users)
SELECT user_id, status, created_at, updated_at
FROM public.dataset_access_approvals
WHERE user_id = '<user-uuid>';

-- Manually approve (or re-approve) an account
INSERT INTO public.dataset_access_approvals (user_id, status)
VALUES ('<user-uuid>', 'approved')
ON CONFLICT (user_id) DO UPDATE SET status = 'approved', updated_at = now();

-- Revoke immediately (takes effect on the client's next /access recheck, every 30s)
INSERT INTO public.dataset_access_approvals (user_id, status)
VALUES ('<user-uuid>', 'revoked')
ON CONFLICT (user_id) DO UPDATE SET status = 'revoked', updated_at = now();
```

To halt new registrations quickly without a client release, toggle `disable_signup` on in the
Supabase Auth dashboard.

**Owner policy decisions (recorded 2026-12-16):**

- **Signup gate & population:** signup stays open (`disable_signup = false`) for any player who
  confirms their email address.
- **Google sign-in approval:** keep automatic approval for provider-verified Google accounts via
  `dataset_on_email_confirmed_approval` (explicit `'revoked'` rows still win via
  `ON CONFLICT (user_id) DO NOTHING`).
- **Approval & revocation authority:** Supabase organization owners/admins may approve or revoke
  rows in `public.dataset_access_approvals` via the SQL Editor only with a recorded reason or
  ticket beforehand. Revocations take effect on the client's next 30-second `/access` recheck.
- **Mail provider:** keep `smtp.gmail.com:587` (`rate_limit_email_sent = 20`/hour, ~500/day Gmail
  ceiling) for closed/low-volume testing; migrate to a dedicated transactional mail provider before
  high-volume public launch.

**Deletion.** Settings → Account → *Delete account* asks twice, then calls the `account` function
(`support/supabase/functions/account/`) with the session token. The function asks Auth who that token belongs
to and deletes only that id through the admin API; the service-role key never leaves the server, and
there is no id in the request for a caller to substitute. Deleting the auth user cascades to
`dataset_access_approvals`, so no approval outlives the account. The
app erases the downloaded dataset **only after** the server answers; a failure says nothing was
removed and leaves the device as it was. A 404 from the admin API (account already gone) answers
`deleted`, so a retry after a dropped response is not a permanent failure.

**Support.** Settings → Account → *Share diagnostics* opens the share sheet with the app version and
the current access phase. It carries no email, token, device id or dataset content, and the
destination is the user's choice — the owner changes where reports go without a release.

## 8. Troubleshooting

| Symptom | Cause / fix |
|---|---|
| Build fails with `SDK location not found` | create `local.properties` with `sdk.dir` |
| `NDK not configured` / CMake errors | install NDK 27.2.12479018 and CMake 3.22.1 from the SDK Manager (exact versions) |
| Release APK crashes at launch on an honest phone | the sentinel aborted: the APK was re-signed or renamed after build, or `EXPECTED_CERT_SHA256` does not match the installed certificate (Play App Signing re-signs — pin the app-signing certificate) |
| Settings reads *Modified copy* | same as above; it is the diagnostic for a signer mismatch |
| Overlay does not appear | "Display over other apps" is off, or the OEM killed the foreground service — enable autostart / disable battery optimisation for the app |
| The hardening step warns that the `debuggable` check was skipped | `apkanalyzer` is not installed; CI installs `cmdline-tools;latest` before the gate |
| Gradle OOM | raise `-Xmx` in `gradle.properties` or disable parallel workers |
| A stage of the dataset refresh failed in CI | the step is a warning and its file is left untouched; re-run the dispatch, or run the step locally ([`pipeline.md`](pipeline.md)) |
