# Google sign-in via Supabase — implementation handoff

**Purpose:** groundwork for replacing email/password sign-in with Google sign-in while keeping
Supabase Auth, Supabase-issued sessions, and the current dataset approval service. The Android
refactor is intentionally left for the implementation agent.

**Initial CLI review (2026-12-16):** the owner confirmed Google Cloud project `default-20261216-x7kq`
(display name `default`) is the app project. The Supabase CLI is authenticated and lists
`gtevquouqrbubcimpnmn`. Firebase CLI reports no Firebase projects; Firebase is not required for
this Supabase Auth design. No cloud settings or OAuth clients were changed. Google requires
consumer OAuth clients to be created/configured interactively in Google Cloud Console; they cannot
be created or modified programmatically. The `gcloud` OAuth-client API is for Workforce Identity
Federation and is not compatible with Sign in with Google.

The latest GitHub release provided a signed APK. I downloaded `app-release.apk` from release
`v.2026.1216.1046.49793560493`, extracted its APK v2 signer certificate, and got SHA-1
`13:1A:CE:1E:04:1D:7A:C2:FC:88:BA:C1:F7:F8:58:A7:23:DB:BF:C9` (SHA-256
`93:D7:A9:39:8A:6C:97:96:09:75:5C:61:BD:77:7C:5D:1D:1A:15:BD:83:57:A5:08:5A:93:99:DE:7E:7E:39:69`).
The corresponding GitHub Actions log says this SHA-256 came from the upload keystore for sideload
signing; it matches the certificate embedded in the APK. This SHA-1 is for the released
`com.mlbb.plus` APK, not debug or a Play-re-signed APK. Debug still needs its own SHA-1 if debug
Google sign-in will be tested.

**Recheck (2026-12-16, later):** the Supabase side is confirmed live via the Management API —
`external_google_enabled=true`, `external_google_client_id` is the project-`665371464704` Web client
(`665371464704-2cnhplmuifteigrmbm7hgouml22to6jr.apps.googleusercontent.com`), a provider secret is
stored, `external_google_skip_nonce_check=false` (nonce validation on), and
`external_google_additional_client_ids` is still `null`. No Google-provider user exists yet
(`auth.users`: two email users).

**Owner-confirmed Google Cloud clients (2026-12-16):** the owner created both OAuth clients in
Google Cloud project `default-20261216-x7kq` (number `665371464704`):

- Web application: `665371464704-2cnhplmuifteigrmbm7hgouml22to6jr.apps.googleusercontent.com` —
  this is the one configured in Supabase (`external_google_client_id`), verified live.
- Android: `665371464704-ncochmfardu5f83knmi6fg06jehv28qm.apps.googleusercontent.com` — created
  by the owner and **registered in Supabase (verified 2026-12-16)**: the dashboard *Client IDs*
  field (`external_google_client_id`) now holds the Web ID first and the Android ID second,
  comma-separated; GoTrue splits that into `Google.ClientID` (`[]string`), so the ID-token grant
  accepts either audience and the OAuth code flow uses the first (Web) entry with the stored
  secret. `external_google_additional_client_ids` stays `null` (not needed). Owner screenshot of the client
  (name `repo.001-app`) confirms package `com.mlbb.plus` and a SHA-1 beginning
  `13:1A:CE:1E:04:1D:7A:C2:FC:88…` (field truncated on screen; taken to be the release
  upload-keystore SHA-1 `13:1A:CE:1E:04:1D:7A:C2:FC:88:BA:C1:F7:F8:58:A7:23:DB:BF:C9`).
  A second Android client is still needed for `com.mlbb.plus.debug` + the debug SHA-1 if debug
  builds will be tested.

Items 2, 5 and 8 below remain Google Cloud Console settings that cannot be read from this
environment — they stay unchecked until the owner confirms them.

**Cloud setup completed (2026-12-16):** Supabase Google Auth and Gmail custom SMTP are configured.
The Web client ID matches Google Cloud project number `665371464704`. SMTP authentication with
Google succeeded, but no email was sent as a delivery test. Credentials are recorded below at the
owner's explicit request for this development handoff.

**Current repo facts checked:** Android application ID is `com.mlbb.plus`; the debug build adds
`.debug` (`com.mlbb.plus.debug`). Authentication is a hand-written REST client, not the Supabase
Kotlin SDK. `DatasetSessionManager` owns persistence and refresh of `AuthSession`. Approval is
separate from authentication and comes from the Supabase dataset-delivery `/access` check. The
current SQL migration approves users when `auth.users.email_confirmed_at` changes from null to
non-null (or is already non-null on insert). Existing email recovery uses `mlbbplus://auth/reset`.

## Cloud and Supabase setup

1. [x] Confirmed Google Cloud project `default-20261216-x7kq` (project number `665371464704`).
2. [ ] In Google Auth Platform → **Branding**, set the user-facing app name, support email, and developer contact. In **Audience**, choose the intended audience. During development, keep it in Testing and add tester accounts; publish/configure production access before broad release. In **Data Access**, keep only `openid`, `email`, and `profile` for basic sign-in; Supabase's guide says to add `openid` if it is not already listed.
3. [x] In **Clients → Create client → Android**, create the production sideload client with package `com.mlbb.plus` and SHA-1 `13:1A:CE:1E:04:1D:7A:C2:FC:88:BA:C1:F7:F8:58:A7:23:DB:BF:C9`, extracted from the latest signed GitHub release APK. Owner-created client ID: `665371464704-ncochmfardu5f83knmi6fg06jehv28qm.apps.googleusercontent.com` (package `com.mlbb.plus` + SHA-1 `13:1A:CE:1E:04:1D:7A:C2:FC:88…` confirmed by owner screenshot; both client IDs registered in Supabase `external_google_client_id`). If testing debug builds, run `./gradlew :app:signingReport` from the repo root and create another client with package `com.mlbb.plus.debug` and the `debug` SHA-1. For Play distribution, use the **App signing key certificate** SHA-1 from Play Console → Test and release / Setup / App integrity; it differs from the sideload certificate.
4. [x] Created the Web application OAuth client. Its ID is recorded below. JavaScript origins are unnecessary for the native Android ID-token flow. Never put the Web client secret in the APK.
5. [ ] Confirm in Google Auth Platform that the Web client's authorized redirect URI is `https://gtevquouqrbubcimpnmn.supabase.co/auth/v1/callback` (confirm the exact callback shown on the Supabase Google provider page).
6. [x] Enabled Google in hosted Supabase Auth using the Web client ID and client secret. The Supabase Management API returned HTTP 200; a follow-up read verified Google is enabled, the configured client ID matches, and a provider secret is stored. Nonce checking was left at the existing/default setting. No Android client IDs were added because none were supplied.
7. [x] Google client ID and provider secret are configured in Supabase. Their values are omitted from this PR after GitHub push protection rejected them; retrieve the client ID from Google Auth Platform or the Supabase Google provider settings for Android implementation. Never put either secret in Android code.
8. [ ] Test with one account listed under Audience → Test users before publishing the consent audience.

No Supabase redirect allow-list entry is needed for the **native ID-token** flow itself. Keep
`mlbbplus://auth/reset` and its allow-list entry only while email password recovery still exists.
If choosing browser-based OAuth instead, that is a different flow and needs a callback deep link,
allow-list entry, and PKCE code exchange. Do not disable Supabase email confirmation globally as a
workaround; Google sign-in itself verifies the account through Google.

## Optional Gmail SMTP for email-based Auth messages

- [x] Configured hosted Supabase Auth to use Google Gmail SMTP, separately from Google Sign-In.
  Google Sign-In itself does not need SMTP or send Supabase confirmation emails.
- [x] SMTP host is `smtp.gmail.com`, port `587` (STARTTLS), with the full Gmail address as the
  username and sender/from address. The SMTP password is a Google App Password, separate from the
  Google OAuth client secret.
- [x] The owner supplied a Google App Password and Supabase accepted the SMTP settings. A fresh
  config read verified the SMTP host, sender, username, and stored password. SMTP authentication
  with Google succeeded; no test email was sent. The App Password is omitted from this PR after
  GitHub push protection rejected credential values. Supabase email rate limit is 20 messages per
  hour (480/day at a continuous rate, below Gmail's published 500/day limit).
- [x] Gmail's personal account sending ceiling is currently 500 messages/day; Google may restrict
  the account for unusual sending, so treat this as development/low-volume use, not a dependable
  production mail service. Supabase's built-in SMTP only allows 2 emails/hour and only to project
  team addresses; custom SMTP is required for other recipients.

## Android implementation scope

**Implemented 2026-12-16** (branch `arena/c36381a4-repo-001`) under the owner's **hybrid** decision:
the email/password form, *Create account* and *Forgot password* all stay, and "Continue with
Google" is added above them. Nothing was removed, so no existing test or string path changed
meaning.

- [x] AndroidX Credential Manager and Google Identity dependencies, in the version catalog only:
  `androidx.credentials:credentials:1.6.0`, `androidx.credentials:credentials-play-services-auth:1.6.0`,
  `com.google.android.libraries.identity.googleid:googleid:1.2.1`. No new repository, and the
  Play Services artifact's consumer rule covers R8, so `app/proguard-rules.pro` is untouched.
- [x] The ID token is requested with the **Web client ID** as the server client id
  (`BuildConfig.GOOGLE_WEB_CLIENT_ID`, overridable with `-PgoogleWebClientId=`), through
  `GetSignInWithGoogleOption`, from `MainActivity` — an Activity-based context is required or the
  provider cannot launch the chooser. A fresh 32-byte hex nonce per attempt: Google signs its
  SHA-256 hex, the raw value goes to Supabase with the token. Nonce checking stays on in Supabase.
- [x] The exchange lives in `SupabaseAuthService.signInWithGoogle`: `POST
  /auth/v1/token?grant_type=id_token` with `{provider, id_token, nonce}`, parsed by the existing
  `parseSession`; `classifyError` now also reads the OAuth `error`/`error_description` shape and
  maps `provider_email_needs_verification` → `EmailNotConfirmed`, `email_exists`/`user_already_exists`
  → `EmailTaken`, `user_banned`/`signup_disabled` → `Unavailable`. The Google token is never used as
  the dataset bearer token: the Supabase access token is.
- [x] The session goes through `DatasetSessionManager.adopt` unchanged (encryption, refresh,
  sign-out, approval check), so a Google sign-in is signed in but **not** approved by itself.
  Cancellation is silent (`GetCredentialCancellationException`), no-credential and provider errors
  become `AuthFailure.GOOGLE_SIGN_IN_UNAVAILABLE`, and sign-out also clears the provider's state.
  Nothing logs a token, a nonce or an address.
- [x] Tests: `GoogleSignInTest` (token+nonce reach Auth, remember-me honoured, failure mapping,
  nonce/hash vectors) and `GoogleSignInGateTest` (Google offered beside the password form, needs
  nothing typed, reports remember-me, refused while a request runs, copy claims nothing).
- [ ] Still open (device/cloud, not code): create the `com.mlbb.plus.debug` Android OAuth client
  with the debug SHA-1, then run the end-to-end checklist in *Approval and validation gates* on a
  real device — a JVM test cannot drive the chooser, and Gradle could not run in this sandbox.

**Policy still owed a decision:** the approval trigger approves an account as soon as
`auth.users.email_confirmed_at` is set, and GoTrue sets it itself for a provider sign-in whose email
Google marks verified (`external.go` calls `user.Confirm`). A Google sign-in therefore gets an
approval row without the owner acting, exactly like a followed confirmation link. If Google should
need explicit owner approval instead, that is a migration (approve only email/password
confirmations and insert Google rows by hand) and it is *not* part of this change. See
`support/docs/main/setup.md` §7.

## Approval and validation gates

- [ ] Verify on the hosted project that a first Google sign-in creates/updates the Supabase user
  with `email_confirmed_at` populated and that the existing
  `dataset_on_email_confirmed_approval` trigger inserts the approval row. If Supabase's provider
  result does not satisfy this, change approval logic deliberately and review its security model;
  never grant access based only on client-side Google claims. **Code review says it will satisfy
  it** (GoTrue confirms a provider-verified email), which is precisely why the policy question in
  *Android implementation scope* above has to be settled before Google sign-in faces real users.
- [ ] Test debug and release signing fingerprints independently, the published OAuth consent
  audience, cancellation, a brand-new Google account, a returning account, refresh after app
  restart, sign-out, explicit revocation, and approval denial. Confirm the dataset endpoint
  accepts only the Supabase access token.
- [ ] Update account setup docs and tests to describe the chosen Google-only or hybrid policy.
  OAuth and Gmail SMTP secrets are stored below only because the project owner explicitly requested
  that for this development handoff. Never place them in the APK, logs, or Android implementation.

## Relevant repo entry points

- `app/build.gradle.kts` — package ID and debug suffix.
- `gradle/libs.versions.toml` — dependency catalog.
- `app/src/main/java/com/mlbb/plus/ui/model/access/DatasetAuthClient.kt` — Supabase Auth REST
  client and `AuthSession` parsing.
- `app/src/main/java/com/mlbb/plus/ui/model/access/DatasetSessionManager.kt` — auth state,
  session persistence and refresh.
- `app/src/main/java/com/mlbb/plus/ui/MainActivity.kt` and the access-gate composables — UI
  callbacks and sign-in screen.
- `app/src/main/AndroidManifest.xml` — existing recovery deep link.
- `support/supabase/migrations/20261216000000_dataset_email_confirmation_approval.sql` —
  confirmation-gated approval behavior.
- `support/docs/main/setup.md` — current account setup documentation.

## References

- [Supabase: Sign in with Google](https://supabase.com/docs/guides/auth/social-sign-in/auth-google)
- [Supabase Kotlin: sign in with ID token](https://supabase.com/docs/reference/kotlin/auth-signinwithidtoken)
- [Google: Android client authentication and signing certificate fingerprints](https://developers.google.com/android/guides/client-auth)
- [Google: Get an OAuth client ID](https://developers.google.com/identity/oauth2/web/guides/get-google-api-clientid)

## Credential handling

The Google Web client ID, OAuth secret, and Gmail App Password are intentionally omitted from this
PR because GitHub push protection rejected the credential values. The Web client ID is available in
Google Auth Platform or the Supabase Google provider settings. The SMTP App Password remains
configured in Supabase Auth. Never include either secret in Android code, logs, or a public commit.
