# Plan: Private dataset delivery with Supabase

**Status: proposal only.** No Android refactoring or dataset migration is part of this plan until the decisions below are approved.

## 1. Goal and scope

Approved users should be able to update datasets from the existing private Supabase bucket, `default`. Unapproved users should not be able to start new downloads. Removing approval should block subsequent requests as promptly as the tested backend design permits.

This protects **future distribution**, not data already downloaded or published. The current datasets are bundled in the APK and mirrored to the public `repo.cdn`; moving future updates to private Storage will not make those existing copies private.

## 2. Current architecture to preserve

Today the updater:

1. Resolves a public CDN branch to one immutable Git commit.
2. Downloads the paths listed in `DatasetStore.allPaths`.
3. Checks sizes, dates, JSON structure and cross-references.
4. Installs the complete set as one generation, leaving the previous generation intact on failure.

The new design should preserve those consistency and recovery properties. The existing **8 MiB per-file limit** is the starting point; changing it should be a separate decision.

## 3. URL-list options

A “URL list” could mean several different things:

| Approach | How it works | Revocation consequence |
|---|---|---|
| **Direct Storage URLs with user session** | App downloads each private object using its Supabase session. | Our test showed an existing URL could still return a cached response after approval was removed. |
| **Signed URL list** | Backend gives the app temporary bearer links to objects. | Anyone holding a link may use it until it expires; caching can complicate the effective lifetime. |
| **Backend URL list** | The list identifies files, but each download goes through an authorization-checking endpoint. | The backend can check approval for each new request. This is the approach our proof of concept tested. |

**Recommendation:** use a backend-delivered manifest and authenticated backend downloads, not direct or signed Storage URLs, if prompt revocation is a requirement.

## 4. Proposed delivery flow

### Publishing a generation

1. The existing producer pipeline builds and validates the complete dataset.
2. A publishing job uploads files under a **new immutable generation ID** in the private `default` bucket. It never overwrites an already published generation.
3. The job records a manifest containing the generation ID, schema version, file paths, byte sizes and SHA-256 hashes.
4. Only after every upload and validation succeeds does it atomically mark that generation as current.
5. Keep the previous generation available for rollback according to a defined retention policy.

Publishing credentials remain in the CI/backend environment, never in the Android app. The upload identity should have only the permissions it needs.

### Updating the app

1. The user signs in; the app obtains a Supabase session.
2. The app requests the current manifest from the backend. The backend verifies the session and current approval.
3. The app validates the manifest and pins its generation ID for the entire update.
4. For each expected file, the app requests that generation and path from the backend. **The backend checks current approval on every request**, verifies that the path belongs to the published generation, and fetches the object server-side.
5. The app enforces the size limit and verifies the manifest hash for each file.
6. Only after the whole set passes the existing validation and anti-rollback checks does the app install it as one generation.

If approval is removed midway, a subsequent request should fail and the app should retain the previous installed generation. A request already in progress may still finish.

### Manifest and URL safety

The manifest should identify **relative dataset paths**, not arbitrary URLs for the app or server to fetch. The backend must reject traversal, unexpected paths and unpublished generation IDs. The app should require the expected path set and reject duplicates, missing entries, unexpected hosts or redirects and oversized responses.

Hashes detect corruption or a mismatch with the manifest. They do **not** independently prove authenticity if an attacker can replace both files and manifest; whether a signed manifest is needed is a separate threat-model decision.

## 5. Authentication and approval

- Use Supabase Auth for sign-in; choose the sign-in method before Android implementation.
- Keep approval in a server-controlled table keyed by user ID—not user-editable profile metadata.
- Provide a simple administrative process to approve and revoke users.
- Define behavior for expired sessions, disabled accounts and database/Auth outages. Authorization checks should **fail closed** when their result is unavailable.
- The app must not contain service-role or other privileged keys.

The current Edge Function is a **single-file test**, not the production implementation. It needs review, bounded streaming, operational limits and broader tests before adaptation.

## 6. Cache and bypass controls

- Return protected manifest and file responses with `Cache-Control: no-store`; verify deployed behavior rather than assuming headers alone are sufficient.
- Do not grant clients direct Storage reads for protected objects. Audit **all** applicable Storage policies, not just the test policy.
- Use fresh private object paths for future generations. Previously issued direct URLs or cached copies may remain usable; do not treat a new policy as retroactive erasure.
- Test the backend, direct Storage paths, cached URLs and any alternate delivery route separately.

## 7. Android behavior and rollout

- On `401`, ask the user to sign in again; on `403`, explain that access is not approved or has been revoked.
- Retry transient network and server failures with bounds; do not retry authorization failures indefinitely.
- Never log tokens, passwords, signed URLs or private file contents.
- Preserve the currently installed generation if an update fails or is cancelled.
- Decide explicitly whether revoked users may continue using already installed offline data. The backend cannot reliably erase copies they have made.

Roll out first with a **small, non-sensitive test generation**, then test on a real device before migrating future datasets. Do not silently fall back to the public CDN for protected datasets: that would bypass the access model.

## 8. Acceptance tests

Before production use, verify:

- Approved, unapproved and unsigned-in manifest and file requests.
- Revocation during an existing session, including during a multi-file update.
- Restored access and expired-session handling.
- Direct Storage denial and behavior of previously cached URLs.
- Missing, oversized, altered, duplicated and malformed files; wrong hashes and mixed generations.
- Interrupted downloads, cancellation, network failures and atomic rollback.
- Publishing failure before activation, generation rollback and recovery.
- Real-device behavior, rate limits, latency and cost with the full dataset.

## Decisions needed before implementation

1. Which sign-in method should users use?
2. Should revoked users still be able to use datasets already installed offline?
3. Are **all future datasets** private, or only selected files?
4. Should public CDN publishing stop for those protected datasets? What should happen to data already public or bundled?
5. Who approves users, and how quickly must revocation take effect for new requests?
6. How many previous generations should be retained, and for how long?

Once those are decided, the next deliverable should be a detailed endpoint, manifest and publishing specification—still before refactoring the updater.
