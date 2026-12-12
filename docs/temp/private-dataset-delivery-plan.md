# Private dataset delivery and online access: refactoring plan

**Status: implementation authorized, with phased test gates.** The user is currently the sole tester and is not releasing the app yet. Test the backend and publisher with non-sensitive data before real-data activation; no public release until the temporary approval policy is replaced and reviewed.

## 1. Objectives and decisions

### Confirmed choices

- Use **email and password** sign-in.
- Make **all future datasets private**, using the existing private Supabase bucket `default`; do not create a separate bucket by default.
- When offline, signed out, not approved or unable to verify access, permit only **Home and Settings**. Protect Heroes, Items, their detail screens and other dataset-dependent features. The floating widget must not run without a signed-in, approved user and online verification.
- For the **temporary test phase only**, allow email/password signup without a verification link and automatically approve new accounts. Anyone able to sign up can obtain access, and an unverified email does not prove identity; revoking one account cannot prevent a new signup. Replace and security-review this rule before public release.
- For each new protected download request, verify the user's current server-side approval. Fail closed if verification is unavailable.
- Stop public distribution of protected datasets and remove current public copies where possible. A repository being obscure is not an access control: public URLs, Git history, caches, clones and old APKs may expose copies even if discovery seems unlikely. Do not presume an actual leak occurred.
- Retain the current dataset generation plus **two previous generations** server-side, subject to the safe deletion and rollback rules below.
- Preserve and review the existing security hardening, including signer/package checks, native sentinel and release hardening; do not mistake client-side hardening for server authorization.

### Clarifications and unresolved decisions — implementation blockers

1. **Post-test approval rule:** open signup and automatic approval with no email verification are explicitly authorized only for testing. A rule based on a trusted source must replace this before public release; specify who changes it, verification, abuse protection, revocation precedence, reapproval and audit trail. In the temporary setup a revoked person can sign up with another account; do not claim otherwise.
2. **Verification freshness:** recheck every 60 seconds while protected screens or the widget are open. Lock promptly when verification fails or becomes stale; background scheduling and network delays can make observed timing longer. Define a bounded request timeout and monotonic freshness enforcement in the detailed design.
3. **Deletion of local data:** on explicit server-confirmed revocation, lock and best-effort delete the app-owned downloaded dataset and related caches. Never erase data merely because a network request times out. Existing copies and bundled APK assets cannot be recalled.
4. **Home and Settings content:** while locked show only non-dataset information, sign-in, access status and settings. Inventory all dataset-derived content and navigation callbacks on these screens; Home currently receives guides, hero and patch data. No protected data or links to protected details should leak through the allowed screens.
5. **Source/bundled data and public removal:** decide whether any bootstrap assets are safe and non-sensitive, which release and historical paths need cleanup, and whether repository/history rewriting is justified. Avoid rewriting public history, deleting releases, changing visibility, or removing unrelated APKs without a reviewed inventory and explicit approval. Existing data already copied cannot be recalled.
6. **Generation retention vs in-flight users:** define a minimum grace period and disk/egress budget so a newly pinned generation isn't removed while an allowed update is running. Two previous generations is the steady-state target; temporary extra generations may be retained to satisfy that grace period.
7. **Play Integrity:** decide later whether distribution and threat model justify server-verified Play Integrity; it is currently deferred. Specify enforcement vs reporting, eligible distribution, service credentials, recovery and false-positive handling before enabling it.

## 2. Threat model and boundaries

Protect against unauthenticated/unapproved requests and accidental public distribution; make basic app repackaging harder while respecting legitimate test devices. The backend—not an app UI flag, local root check, client-supplied user ID, URL obscurity, or user-editable profile metadata—is the authority for access to new downloads.

An approved or compromised device can copy data, patched clients can bypass UI checks, and a previously issued/cached response or already-started request may outlive revocation. `no-store`, app-private storage, R8, signer checks and Play Integrity are risk reductions, not digital-rights guarantees. Network failures must not be represented as proof of revocation.

The Supabase test has demonstrated a cached direct Storage response remaining accessible after revocation. A separate Edge Function proof of concept passed approved/unapproved/unsigned-in and same-session revocation workflow checks; exact timing and older cached URLs were not proven because detailed workflow logs were unavailable to the agent. Treat those results as evidence for the design, not a production security certification.

## 3. Current system and preservation requirements

- `DatasetStore.allPaths` owns the app's expected file set. `DatasetUpdater` resolves the public CDN branch to an immutable commit, downloads files using two public mirrors, enforces the 8 MiB/file limit, and hands the complete set to validation and installation. It currently follows redirects automatically.
- `DatasetStore` performs JSON/schema and cross-reference checks, compares dates where present, stages a generation, switches an active pointer and keeps the prior generation on failure. Preserve these guarantees and improve explicit version/rollback checks rather than assuming date comparison alone is a complete anti-rollback mechanism.
- The release workflow can sync JSON into the public `repo.cdn`; APK/release mirroring is a separate path. Distinguish dataset publishing from public APK distribution so changes do not accidentally remove or expose unrelated release artifacts.
- The current app is designed for offline data, and existing Home, navigation and overlay paths may load bundled or installed data without authorization. Inventory them all before design changes.
- `supabase/functions/dataset-test-download` serves only `default/test.txt`. It is a test, not a production generalized file endpoint. Direct test-file Storage policy was removed; existing cached direct responses are a separate risk.

## 4. Proposed architecture

### 4.1 Trust boundaries

1. **Android client:** untrusted by the server. Holds the user's session, verifies online status for UI behavior, and requests protected manifest/files using the user access token. Never embeds a service-role key, publishing credential, or database admin secret.
2. **Supabase Auth:** authenticates users and supports email/password and session renewal. Verify current behavior for revoked/disabled users rather than assuming JWT expiration instantly invalidates sessions.
3. **Authorization backend:** validates each caller's credential, verifies current approval against trusted server-controlled state and fails closed on errors. A general-purpose Edge Function or equivalent endpoint is acceptable after production review.
4. **Private Storage (`default`):** stores immutable, generation-scoped objects. Clients have no direct read policy for protected paths. Server-side access must use tightly scoped credentials where supported; any service-role credential stays in the backend and its bypass privileges are explicitly reviewed.
5. **Publishing CI:** validates and uploads a complete set, then atomically activates it with a separately controlled publishing identity. Authentication secrets live in the CI secret store, not repository files or logs.

### 4.2 Generation and manifest contract

- Store each set under a newly generated, immutable namespace such as `datasets/<generation-id>/...` inside `default`. Define a strict grammar and length for generation IDs and clean relative POSIX paths; reject traversal, encoded separators, duplicate paths, absolute paths and unsupported characters.
- A bounded, versioned manifest contains generation ID, format/schema version, creation metadata, and for each expected file its relative path, byte size and SHA-256. Define canonical serialization and digest semantics; hashes cover exact bytes. Do not embed privileged credentials, signed Storage URLs or arbitrary external URLs.
- The manifest endpoint verifies the caller's session and current approval and identifies exactly one committed generation. A download endpoint takes the pinned generation ID and a validated path, checks approval on **every request**, and serves only objects listed in that generation's committed manifest.
- The backend must be the authority for published generations; never let the caller choose arbitrary buckets, paths, URLs or user IDs. It must distinguish an approved generation from one still staging. Use a transactional database pointer to atomically switch to a fully verified generation.
- The app requires compatible schema versions, exactly the expected path set (or an explicitly versioned compatible contract), no duplicates, bounded count and manifest size, valid digest/size, and an immutable generation for the full update. Reject unknown/missing or unsafe entries rather than installing a partial set.
- Hashes protect against corruption or an object/manifest mismatch, not an attacker who can replace both. Decide if a signed manifest and independently protected key are necessary in the threat model; if chosen, specify signing, rotation, rollback and key recovery before implementation.

### 4.3 Request and cache security

- Authenticate with a verified user identity, check current approval on each manifest/file request, return controlled `401` for invalid sessions, `403` for known denied approval, and non-success for dependency failures. Never return a cached 200 in place of an authorization failure. Avoid leaking account information in general errors.
- Response and error paths should use `Cache-Control: no-store` and other appropriate headers; test actual CDN, browser and client behavior. Do not assume a request's `no-cache` header, a cache-busting query, or removing a Storage policy invalidates old responses everywhere.
- Audit **all** Storage policies, bucket visibility, grants, signed URL issuance and alternate download routes. No client-direct access for protected paths and no public fallback. Use new paths for protected generations; previously cached/public URLs remain historical exposure.
- Fix the updater's redirect issue before sending session credentials: preferably disable redirects; otherwise validate scheme, exact host and path at every hop, bound hops and never forward authorization to another origin. Apply comparable restrictions to any credential-bearing network client.
- Add request/response timeouts, concurrency and rate limits, bounded retries, maximum manifest/file/aggregate sizes and bounded streaming. Enforce limits while reading, not after `arrayBuffer()`. Treat `401`/`403` and validation errors as non-retryable; back off on `429`/transient failures. Review cost and denial-of-service behavior.
- For the test Edge Function, gateway JWT verification is disabled and its own Auth verification is security-critical. Do not generalize or deploy it as production without review, automated negative tests and an explicit decision on gateway verification. Never assume verification succeeded from a locally decoded token.

## 5. Identity, access state and Android behavior

### 5.1 Email/password lifecycle

- Define signup, email verification, login, password reset, logout, refresh and account recovery flows, including rate limiting, brute-force protections and non-enumerating messages where applicable. Verify actual Supabase configuration and quotas before implementation.
- Store refresh/session credentials using an Android-supported approach appropriate to the project's min SDK, with keys protected by Android Keystore where applicable; no credentials in URLs, logs, analytics, backups or public files. Clear local credentials on logout; define server-side session invalidation separately.
- Protect administrative approvals from user mutation using grants, RLS and server-side policy. Check service-role bypass paths and audit changes. Temporary auto-approval is intentionally open to all signups and must be replaced before release.

### 5.2 Fail-closed access state

Design one centralized state machine shared by UI, data loading and widget/service: `signed_out`, `checking`, `approved`, `denied`, `verification_unavailable`, with session identity, last successful server verification, freshness bound and reasons. A local enum, cached approval or locally decoded JWT is not a server authorization decision. Model clock changes and process death safely; a restart or uncertain verification must start locked.

| Situation | Home / Settings | Protected screens, detail navigation and protected data | Widget |
|---|---|---|---|
| Signed in, freshly verified approved and online | Accessible, with approved content | Available | May run |
| Signed out / no session | Accessible, safe content only | Locked | Stop / do not start |
| Explicitly denied or revoked | Accessible, safe content and actionable message | Lock and navigate away or replace content | Stop, remove overlay and notification as appropriate |
| Offline, verification unavailable, stale or check in progress | Accessible, safe content and retry/sign-in actions | Locked; do not show cached protected content | Stop / do not start |

A successful verification must be checked on protected entry, resume, account change and widget start, with periodic rechecks while protected UI/widget is open. Use the chosen 60-second recheck and specify a bounded timeout, then test both. Do not rely only on connectivity indicators: a network can be present while the authorization endpoint is unreachable. A transient failure locks features but must not be labeled revocation or trigger destructive deletion.

### 5.3 Complete feature and widget coverage

- Audit `AppNavHost`, `AppShell`, `AppNavigator`, Home cards/callbacks, restored back stacks, deep links, Heroes/Items and their detail/related routes, Academy/Knowledge/Patch pages and data loaders. Deny access at the destination and data presentation boundaries, including alternate navigation and process restoration—not merely by hiding navigation buttons. Explicitly classify every screen other than Home and Settings as protected or safe before coding.
- Audit the overlay's manual launch in `MainActivity`, `WidgetOverlayService.onStartCommand`, null-intent `START_STICKY` restart, `WidgetBootReceiver`, notification actions and any other launch paths. The service must independently verify the shared access state and stop/hide the overlay on invalidation; a prior UI approval must not let it resurrect while offline.
- Ensure a locked Home does not display dataset-backed hero/guide information or expose detail callbacks. Avoid retaining rendered protected content during state transitions, screen restoration, recent-app snapshots or overlay teardown; evaluate screenshots/recent-task policy as a separate product/security choice.
- On explicit server-confirmed revocation, delete only app-owned downloaded datasets and related caches after the server-confirmed denial, safely handle partial deletion, and do not claim to erase copies or immutable APK assets. Keep network failures distinct from confirmed revocation.

## 6. Publishing, migration and rollback

1. Inventory all sensitive paths: source assets, APK/AAB contents, `scripts/sync_cdn_assets.py`, release sync and public mirror paths, releases and Git history. Identify dependencies of public APK and release notes mirrors. Assess licensing and operational impact.
2. Build and validate a complete generation from trusted CI source. Enforce expected file set, schema/cross-references, version, file and aggregate size limits. Never upload local test secrets or credentials.
3. Upload to a new private, immutable staging namespace with a limited publisher identity. Verify every object's length and hash against the generated manifest and confirm app compatibility.
4. Publish the manifest and atomically activate the generation only after all checks pass. Serialize concurrent publishers; make retries idempotent and report partial failures without activating them. Preserve the previous active pointer.
5. Keep current and two prior committed generations, plus any extra generations needed for in-flight grace/rollback. Garbage collect only after safe retention and reference checks; never delete the currently active generation. Record who published/activated and when without secrets or file contents.
6. In a separate reviewed step, stop public dataset mirroring and remove currently reachable public copies where possible, preserving unrelated APK/release workflow behavior. Account for old public Git commits, release attachments, clones, CDNs and bundled historical APKs; no promise of erasure.
7. Deploy behind an explicit test/rollout flag. Roll back by switching the backend generation pointer and/or restoring a compatible app build without re-enabling public delivery. Define compatibility between old and new app versions, and never silently fall back to a public source for protected data.

## 7. Preserve and improve existing hardening

- Keep release minification/resource shrinking, non-debuggable release, correct installed-signer fingerprint and native/Kotlin signer/package checks. Maintain the explicit difference between public test-signing key and a real release signing key; validate the actual resulting APK, including both supported ABIs, rather than inferring it from build configuration.
- Root/debugger checks and local anti-tamper remain bypassable and may false-positive; do not equate them with approval. The current guard deliberately fails open on ambiguous probe errors. Review the trade-off without changing behavior implicitly.
- Keep Play Integrity explicitly **deferred** until its distribution and backend prerequisites exist. If added, validate verdict server-side, bind it to the request and define nonce/replay handling, quotas, availability and recovery. Integrity remains a signal, not absolute confidentiality.
- Review `AssetImage.kt`: restrict dataset-provided image references to validated bundled-relative paths or an explicitly approved scheme/host/path allowlist, reject arbitrary `file:`, `content:` and external URLs unless a reviewed use case requires them. Test parser/loader and redirect behavior and assess existing datasets for compatibility.
- Keep non-exported service and receiver, immutable pending intents, app-private files and backup exclusions. Re-audit merged manifests, permissions, dependency and supply-chain security, CI action versions, least privilege and logging once implementation exists.

## 8. Test plan and acceptance gates

### Unit and local integration

- State-machine transitions for sign-in, expired/invalid session, account switch, confirmed revocation, checking, no network, timeout, restored network, reapproval, clock changes, process death and stale responses. Confirm errors never silently become approval or deletion.
- Every protected route and alternate navigation path: direct destination, back stack restoration, Home actions, detail-to-detail navigation, rotation, background/foreground and process recreation. Home/Settings remain functional without exposing protected fields.
- Widget manual launch, boot receiver, service restart/null intent, notification actions, background/foreground behavior, revocation while visible and connectivity loss. Overlay is removed and cannot restart until successful verification.
- Manifest/path validation: traversal and encoded variants, duplicates, unexpected or missing entries, unknown schema, mixed generations, altered bytes/hash, size/count limits, invalid JSON and cross-reference failures. Preserve active generation on all failures, cancellation and crashes.
- URL redirect chains including cross-origin credential stripping/refusal, downgrade, loops and excessive hops; malicious image URLs and `file:`/`content:` payloads. Test that error/log output contains no sensitive URLs, credentials or payloads.
- Function tests for missing, forged, expired and unrelated tokens, no approval, approval DB failure, Storage failure, malformed upstream data, size streaming limits, timeouts, method restriction, path allowlist and no-store headers. Test service credentials cannot be returned to callers.

### Controlled live Supabase tests

- Disposable approved and unapproved accounts plus unsigned requests: manifest, each file endpoint and all direct/bypass paths. Test approved → revoke with the **same token** → restore, checking approval is always restored even on failure/cancellation. Verify test object existence when interpreting 404-like responses.
- Test the old cached direct URL where feasible and new-generation paths separately; explicitly report what was and was not proved. Test cache headers and observed behavior with an existing token and fresh sign-in; do not use cache-busting as the security control.
- Exercise best-effort deletion on confirmed revocation, login expiry/refresh, a mid-update revocation, intermittent networks, publisher failure, concurrent publishers, retention and rollback using non-sensitive test generations.
- Never use unmasked workflow-dispatch password fields. The current test workflow uses a repository secret; use separate disposable credentials/secrets where feasible. Rotate passwords previously entered through dispatch inputs.

### Real device and release gates

- Build and inspect the merged release manifest and the actual signed/minified artifact; run unit, instrumented and UI tests on supported Android versions/ABIs and at least one real device. Validate the signer pin for the actual installed certificate and test both foreground and background widget behavior.
- Run dependency and secret scans, review SQL/RLS/grants and CI permissions, measure runtime/egress costs and run a security review. Verify logs and diagnostics never contain credentials or file contents. Passing tests do not demonstrate protection against a patched client or data copying.
- Release only after the test-only open approval rule is replaced and reviewed, bundled-data migration decisions are approved; all critical security tests pass; known exceptions are recorded; rollback and recovery are exercised.

## 9. Execution phases and gates

1. **Requirements and threat model:** resolve section 1 blockers, define automatic approval and screen inventory; approve this plan. No code refactor yet.
2. **Detailed specification:** finalize schema, endpoint contract, object namespace, authorization/error semantics, UI/widget state machine, threat model, data retention and publisher permissions; review before deployment.
3. **Isolated backend test:** implement a bounded production-like backend for non-sensitive test objects, audit policies and exercise negative/revocation/cache tests. Retain the current approved test user state and explicitly restore it after each revocation experiment.
4. **Publisher prototype:** publish immutable test generations, atomically activate, test concurrency, failures and retention. Do not delete public data yet.
5. **Android implementation:** build centralized access state and complete UI/widget enforcement; integrate authenticated manifest and generation downloads while preserving atomic install and hardening. No direct/public fallback.
6. **End-to-end validation:** execute offline, live and real-device gates, inspect release artifacts and resolve security findings. Test failure and restoration paths.
7. **Reviewed migration:** stop public protected-data publishing, remove reachable copies per approved inventory, deploy protected future generations and keep rollback procedures. Do not perform destructive history or release cleanup without explicit authorization.
8. **Operational review:** monitor non-sensitive access/denial/failure metrics, signing and credential rotation, rate limits, retention and incident response. Review false positives and update compatibility before any release.

## 10. Immediate next step

Proceed with the detailed endpoint/manifest and Android state-machine specification and test-only implementation. Inventory bundled files and ask before removing them; preserve historical public releases and Git history pending separate approval. Do not activate real datasets until private delivery and agreed security gates pass. Replace the temporary open approval rule before any public release.
