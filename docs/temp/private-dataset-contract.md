# Private dataset delivery — normative contract (test phase, schema 1)

**Status: this file is the normative cross-component contract.** The publisher (`scripts/private_dataset_*`), the Supabase migrations/functions (`supabase/`), the fixtures (`scripts/testdata/`) and the Android client must all agree with it. Every constant below appears exactly once per language and is pinned by a shared test-vector suite; a change here is a **contract version bump**, not an implementation detail. Where this file and an implementation disagree, the implementation is a bug.

It supplements `private-dataset-delivery-plan.md` (product/security contract) and `private-dataset-implementation-spec.md` (design). It does not claim that any of this is deployed: see §9 for the point-in-time deployment record.

## 1. Generation identifier

- Grammar: `g-` followed by exactly 32 lowercase hexadecimal digits — `^g-[0-9a-f]{32}$` (36 characters total).
- The identifier is chosen **once** by the publisher as `"g-" + uuid4().hex`. It is immutable and is never derived from a branch, commit, date, counter or user input.
- A generation is created by the publisher with `status = 'staged'`. Only the server can move it to `committed`; only a committed generation may be served.
- Reserved/never used: uppercase hex, `g-` with a different length, UUID braces/dashes inside.

## 2. Object namespace (Supabase Storage, private bucket `default`)

| Purpose | Object name |
|---|---|
| Dataset file | `datasets/g-<32hex>/files/<relative-path>` |
| Committed manifest | `datasets/g-<32hex>/manifest.json` |

- Objects are written once with `x-upsert: false`. An existing name is never overwritten; a retry that collides with an existing object is an error, not an update.
- The private `dataset-staging/` namespace used by the earlier staging probe is a **test-only** prefix. It is not served, never referenced by the manifest, and the publisher does not use it for schema-1 generations (see §9.4).
- Clients never receive an object name, signed URL, bucket name or any other Storage address. Only `path` values appear in the manifest, and only as keys for `/file` requests against the fixed backend.

## 3. Dataset path grammar

A manifest `path` is a **relative POSIX path** with these rules:

1. 1–512 characters, UTF-8, no NUL and no ASCII control characters (`U+0000–U+001F`, `U+007F`).
2. Not absolute: no leading `/`, and no `\` anywhere (no backslashes, no UNC/Windows forms).
3. Exactly one `/` between segments: no empty segment (`a//b`), no leading or trailing `/`.
4. Each segment is `.`-free as a whole segment: `.` and `..` are rejected; a segment may contain a dot only as part of a normal name (`catalog/heroes.json`).
5. No percent sign: paths are already decoded, so `%2e`, `%2f`, `%5c`, `%25` and double encodings are all rejected at the grammar level **and** independently at the endpoint (raw-then-decode-then-revalidate, §6.3).
6. Extension: `.json` today. The manifest/publisher accepts any extension that satisfies 1–5 so that non-JSON dataset assets (e.g. portraits) can join a future schema version without changing the transport; the app's expected set (§8.1) is what decides which paths may be installed. File content is not interpreted by the transport.
7. Segments are compared byte-for-byte; the transport does no case folding and no Unicode normalization. Two distinct byte strings are two distinct paths.

## 4. Manifest (schema version 1)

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

### Limits (identical in publisher, backend and app)

| Constant | Value | Meaning |
|---|---|---|
| `MAX_FILE_BYTES` | 8 MiB (8 388 608) | per dataset file |
| `MAX_TOTAL_BYTES` | 128 MiB (134 217 728) | sum of all file sizes in one generation |
| `MAX_FILES` | 512 | entries in one manifest |
| `MAX_MANIFEST_BYTES` | 128 KiB (131 072) | encoded manifest |
| `MAX_PATH_CHARS` | 512 | a path |
| `GENERATION` | `^g-[0-9a-f]{32}$` | generation identifier |

`MAX_FILE_BYTES` matches the client's existing 8 MiB download bound, so an accepted generation is always installable.

## 5. Database model

### 5.1 Approval (authoritative server-side state)

`public.dataset_access_approvals(user_id uuid primary key → auth.users(id) on delete cascade, status text check in ('approved','revoked'), created_at, updated_at)`.

- **A row is the only positive authorization.** No row ⇒ not approved. A `revoked` row ⇒ explicit revocation. Duplicate rows are impossible (primary key), and any query returning more than one row is treated as a configuration error and fails closed.
- RLS is enabled and no policy grants `anon` or `authenticated` any access; all privileges are revoked from `PUBLIC`, `anon` and `authenticated`. Only `service_role` (the backend) reads or writes it.
- Ordinary users cannot insert, update or delete approval, generation or activation rows, directly, via RLS, via a function they can call, or via user metadata.
- Revocation is explicit: an operator (not the user, not the signup trigger) writes `status = 'revoked'`. Nothing automatically un-revokes; restoration is a documented operator action (§10.2).
- The temporary test-phase signup trigger inserts `approved` **only** on `auth.users` INSERT (`ON CONFLICT DO NOTHING`). It never fires on login, token refresh or metadata change, and it never overwrites an explicit revocation. It cannot stop a revoked person from registering a new identity — an accepted test-phase limitation, never to be described as email verification.

### 5.2 Generations and the active pointer

`public.dataset_generations(generation pk, status, file_count, total_bytes, manifest_sha256, manifest_path, created_by, created_at, committed_at)` with

- `status in ('staged','committed','retired','rejected')`,
- `check (generation ~ '^g-[0-9a-f]{32}$')`, `file_count between 1 and 512`, `total_bytes between 1 and 134217728`,
- transitions allowed: `staged→committed`, `staged→rejected`, `committed→retired` (and `committed→committed` is a no-op). Anything else raises. A committed row's identity columns are immutable (trigger).

`public.dataset_active_generation(slot boolean primary key default true check (slot), generation references dataset_generations, previous1, previous2, generation_epoch bigint, updated_at)` — a single row (`slot = true`) holding the active generation and the two retained predecessors.

`public.dataset_activation_events(id, generation, previous_generation, action check in ('activate','rollback'), actor, epoch, created_at)` — audit only; never contains secrets or file contents.

### 5.3 Activation is one transaction with a compare-and-swap

`public.dataset_activate(candidate text, actor text, expected_epoch bigint)` — callable only by `service_role`:

1. Locks the pointer row (`SELECT … FOR UPDATE`).
2. Fails closed if the pointer is missing, the epoch does not match `expected_epoch` (concurrent publisher or stale retry), or the candidate is not `committed`.
3. Verifies the candidate's file count and total bytes against `dataset_generations` (which the publisher filled only after byte verification).
4. Sets `active = candidate`, shifts `previous1`/`previous2`, increments `epoch`, writes the audit row.
5. Returns the new pointer. A lost response after commit is safe to retry with the epoch the caller now reads back: the same candidate is already active, which is a no-op success.

Retention is exactly the pointer plus `previous1` plus `previous2`; a rollback is `dataset_activate(previous1, …, epoch)`, producing an audit row with `action = 'rollback'`. Byte availability is verified by the caller before and after the switch. No public URL is ever produced by a rollback.

## 6. Endpoints (Edge Function `dataset-delivery`, gateway JWT verification **off**; the function verifies the token itself)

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

### 6.1 Manifest / file authorization is server-side only

The client may not choose a bucket, host, scheme, URL or another user's identity, and it never sees a Storage URL. The backend's `service_role` key stays in the function's environment, is used only in `apikey`/`Authorization` to Supabase, and is never echoed, logged or placed in a response or a redirect target.

### 6.2 Streaming and bounds (`/file`)

The backend streams the Storage object (no `arrayBuffer`), enforces the manifest `size` before and during the read, aborts on a `Content-Length` that disagrees with the manifest, on short/long bodies, on timeouts, redirects, disconnects and cancellation, and hashes the stream. A digest mismatch aborts the response rather than returning bytes. Client-side, the app streams into an app-private file, hashes while writing, and re-verifies before commit.

### 6.3 Raw and decoded path handling

The route takes the path from the URL **after** the fixed `/dataset-delivery/file/` prefix. It rejects if the raw substring contains `%`, `\`, `?`, `#`, control characters, an empty or `.`/`..` segment, or is longer than 512 characters; then it percent-decodes once and re-applies §3; a decoded value that differs from the raw value is accepted only if it still satisfies §3 and has no `%` left. Because §3 forbids `%` and `\` outright, any encoding trick is a 404 rather than a normalization question. The generation segment is validated against §1 before use. Edge runtime normalization is not relied on: the function reads the raw path and applies the rules itself.

### 6.4 Method and payload

Only `GET`. A body, a `Content-Type` other than none, or a query string on any route ⇒ 405/400. No route accepts a user id, email, bucket, storage path or generation override from the caller except the generation segment of `/file`, which must be a retained committed generation.

## 7. Publisher contract

`python3 -m scripts.publish_private_dataset --source <dir> --expected <manifest-path-list> --dry-run | --confirm-publish --expected-epoch <n>`

1. **Validate before staging:** the exact expected path set (no missing, extra, duplicate, symlink, non-regular or unsafe path), schema version (`os.environ["PRIVATE_DATASET_CONTRACT"]` or the flag must equal `1`), per-file/aggregate/count limits, and — when `--semantic-validator` is supplied — the repository's semantic validator over the same tree. A failure leaves the active pointer untouched and exits non-zero.
2. **Stage:** `POST` each file to `datasets/<generation>/files/<path>` with `x-upsert: false`, then read every object back and compare length and SHA-256. Upload the manifest last. Any failure leaves a partial prefix; the exact object names are printed (non-secret) for authorized cleanup, and **nothing is activated**.
3. **Activate:** `service_role`-only RPC `dataset_activate(candidate, actor, expected_epoch)`. The caller reads the current epoch first; a mismatch aborts and reports the observed epoch. The candidate must already be `committed` (step 4).
4. **Commit + verify:** a second `service_role` call marks the fully verified candidate `committed` only if its generation row matches the recomputed manifest digest, file count and total bytes. Activation is refused for a non-committed candidate, so this order cannot be inverted.
5. **Retention:** nothing is deleted automatically. Active + `previous1` + `previous2` are retained, plus any generation inside the documented in-flight grace period; garbage collection is disabled until §11 gates are met.
6. **Secrets:** read `SUPABASE_SECRET_KEY` from the environment only; never printed, logged, put in a URL or a request header other than `apikey`. CI invokes this with `workflow_dispatch`/`push` on `main` only, `permissions: contents: read`, explicit `concurrency`, and no `pull_request_target`; an untrusted PR cannot reach the secret.

## 8. Android contract

### 8.1 Expected set and install

- `DatasetStore.allPaths` (74 files today) remains the expected set. A generation is installable only if its manifest lists exactly that set: no missing, extra, duplicate or unsafe path, schema exactly 1, `g-…` generation pinned for the whole update, every `size`/`sha256` valid, every byte verified while streaming, then the existing semantic/cross-reference validation.
- Installation is staged in an app-private directory and switched with one atomic pointer move; any failure keeps the previous complete generation. There is no CDN fallback and no implicit bundled-asset fallback for protected data (§8.4 records the current bundle limitation).

### 8.2 Access state machine

One account-bound coordinator owns `signed_out`, `checking`, `approved`, `denied`, `unavailable`, plus a separately represented `revocation: access_revoked` event.

- Freshness is measured with `SystemClock.elapsedRealtime()`; a session has an identity (user id + a monotonically increasing epoch). Every check carries its session identity and epoch; a response from an older epoch or another account is discarded and can never unlock, refresh or install.
- Bounds: each `/access` request has a 8 s deadline; `approved` is considered fresh for 30 s and forcibly stale at 60 s. A background recheck runs every 30 s while a protected surface or the overlay is active, so the worst-case observed staleness is 60 s plus one in-flight request (see §11 for the test that pins this).
- Any timeout, transport error, `503`, malformed body or unknown state ⇒ `unavailable`, which locks. `401` ⇒ `signed_out` (locks, keeps data). `403 not_approved` ⇒ `denied` (locks, keeps data). **Only** `403 access_revoked` for the current session escalates to the revocation action.
- Persisting `approved` locally is never authorization; a restart starts `checking` → locked until a fresh server answer arrives.

### 8.3 Where the gate applies

- Entry, foreground resume, account change, widget start, and every 60 s while active (bounded by the schedule in §8.2).
- Destination boundary (`AppNavHost`) **and** the shell (bottom bar/rail hides Heroes/Items/Patch while locked), plus data presentation: while locked, no dataset-derived field, image, count, search result or callback is composed. Home shows only non-dataset content, sign-in and access status; Settings shows only non-dataset content (permissions, access, about) and hides dataset diagnostics.
- Widget: `MainActivity` launch, `WidgetBootReceiver`, `WidgetOverlayService.onStartCommand` (including the null-intent `START_STICKY` restart) and notification actions all consult the same coordinator; the service rechecks on its own schedule and on timeout/denial/sign-out/staleness removes the overlay, clears visible content and stops. A stale async result cannot restart it.
- Revocation deletion: only after a fresh authenticated `access_revoked` for the current session, lock first, stop the overlay, cancel transfers, clear in-memory UI, then delete app-owned `filesDir/mlbb-datasets` and the staged/temp caches inside app-owned paths. Failures are logged without data. This is not secure erasure and cannot remove bundled APK assets or outside copies.

### 8.4 Current limitation: bundled assets

The 74 JSON datasets, portraits and icons remain inside `app/src/main/assets` until the owner approves their removal (handoff §3.3). While they remain, a UI gate does not make those bytes private. `AssetImage` is restricted to bundled-relative or app-private file models (§11) so a dataset string cannot reach an arbitrary scheme/host.

## 9. Deployment record (point in time — re-verify before trusting)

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

## 10. Operations

### 10.1 Publish a real generation (after the gates)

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

### 10.2 Restore or revoke an account (operator, service_role only)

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

### 10.3 Turn off the diagnostics field after a healthy publish

`DATASET_DIAGNOSTICS=1` makes a `verification` failure include the status Auth returned. It is
safe (the verification step already failed, so no route ran and no caller reached data) but it
is not meant to stay on. After a publish whose delivery sweep passes end to end, unset it:

```sql
-- an edge function secret, not an APK value: use the project's secret store or the dashboard
-- (this repository's only authenticated deployment path is the connector, which cannot run here)
```

Then confirm with a request that has no `x-diag-key`: a forced verification failure must come
back as exactly `{"status":"unavailable","reason":"verification"}` with no `upstream`.

### 10.4 Roll back a generation

Read the pointer, then `select public.dataset_activate('<previous1>', 'operator:<name>', <observed_epoch>)`; verify byte availability of the target before and after; confirm the audit row with `action = 'rollback'`.

## 11. Verification matrix (each line maps to a named test)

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
