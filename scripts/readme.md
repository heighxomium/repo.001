# `scripts/` — producers, validator, tooling

Stdlib-only Python 3.10+. Run everything from the repo root as `python3 scripts/<name>.py`;
nothing here is imported by the Android app.

| File | Job |
|---|---|
| `rone_client.py` | Thin HTTPS transport: documented hosts only, throttle, retries, redirect allowlist |
| `rone_assets.py` | Shared helpers: `atomic_write_json`, rate rounding, `RoneError` |
| `fetch_api_testdata.py` | Captures live Rone responses into `test/api/` (the path is the route) |
| `build_hero_enrichment.py` | `heroes/*.json` sidecars: skills, combos, matchups, trends |
| `build_hero_rankings.py` | `heroes/ranking.json` from the all-ranks / 7-day slice |
| `build_academy_assets.py` | Academy reference, equipment, builds, item build-path graph |
| `build_image_assets.py` | Icon/portrait WebP datasets and `icons/manifest.json` |
| `validate_assets.py` | The gate: fails on any contract violation in `app/src/main/assets` |
| `sync_cdn_assets.py` | Mirrors the JSON datasets into the public CDN repo |
| `private_dataset_manifest.py` | Offline bounded, canonical manifest builder for an explicitly supplied private dataset path set; does not upload or activate |
| `test_supabase_publisher.py` | Test-only private Storage upload, public-access denial and exact-object cleanup probe |
| `private_dataset_staging.py` | Stage and verify immutable generation objects and manifest; never activate or delete |
| `test_supabase_staging.py` | Stage and remove two synthetic JSON files and a manifest; never uses real datasets |
| `mirror_release_assets.py` | Mirrors the newest release APK + `release-notes.md` into `releases/latest/repo.001/` in the public CDN repo (emptying it first); the AAB stays on the release page |
| `hardening_lanes.py` | Release-hardening lane registry and APK verification |
| `sync_attribution.py` | Rewrites the provider credit Rone's terms prescribe into already-generated assets; idempotent, and changes nothing else in a file. The app renders that sentence in one place only (Settings → Data status & troubleshooting); `validate_assets.py` fails any other string resource that names the provider |
| `ci_summary.py` | Renders the `ci` job's test, lint and APK diagnostics into the GitHub Actions job summary (storage-free; artifact quota is exhausted) |
| `_migrate_split.py` | One-off migration that decomposed the flat catalogues into the current concern-based sidecars; refuses to run when the targets already exist. Kept as the record of that split, not part of any refresh |
| `tests/` | The suite: 402 offline tests in 16 modules — one per producer/module above plus the fetch discipline, release-signing hygiene, release mirror, CI summary, attribution sync and sentinel-compile contracts |
| `testdata/` | Small fixtures (JNI stub header) used by the sentinel compile test |

**Do not put here:** app assets (they live in `app/src/main/assets`), captured API
responses (`test/api/`), or scratch notebooks.

**Tests:** `python3 -m unittest discover -s scripts/tests -p 'test_*.py'`
**Lint:** `ruff check scripts` (config in the repo-root `ruff.toml`)
**Formatting:** deliberately not enforced. CI runs `ruff check` only, so `ruff format` is not a
house style here — do not reformat a file as a side effect of another change; formatting changes
belong in their own commit if they happen at all.
**Release gate:** `python3 scripts/validate_assets.py` must exit 0.

### Manual Supabase access test

`scripts/test_supabase_storage_access.py` checks the private `default/test.txt` object using an approved and an unapproved test account plus a request without a user session. It runs through the manually dispatched **Supabase access test** workflow. The workflow contains the test project URL, publishable key and test account emails; The workflow reads the repository Actions secret `TEST_PASSWORD` for both test accounts; both must currently use that same disposable password. For stronger isolation, use separate passwords and secrets. Rotate any passwords previously entered as workflow dispatch inputs, since those inputs may remain visible in run metadata. Never put a Supabase secret/service-role key in the workflow. The workflow prints HTTP statuses and, in diagnostic mode, selected validated cache headers; it does not upload artifacts. GitHub's workflow-dispatch button appears after the workflow exists on the default branch; select the desired branch before running. A passing test does not establish app integrity, immediate revocation, cache behavior or confidentiality after download.

**Revocation test:** First run the workflow with `access_state=approved` and confirm the positive control passes. Then, as an administrator, temporarily remove the approved account's row from `public.dataset_test_approvals`, verify `default/test.txt` still exists, and run with `access_state=revoked`. Restore the row immediately afterward and rerun `approved`. Revoked mode has no positive file control, so a 404 alone may also mean the file disappeared; it is not conclusive without the baseline and file check. Each run signs in again, so this does not test a pre-existing session, cached copies, or previously issued signed URLs. Removing an approval affects that user's test-file access until restored; it does not modify other files.

**Existing session:** Choose `existing_session` with the test user approved. The job signs in once, verifies the file is accessible, then logs `READY` and waits up to ten minutes. Once `READY` appears, an authorized administrator removes that user's approval while the job is running; it retries using the same token until denied or timed out. Confirm the file still exists after denial (a missing file can also return 404), restore approval promptly, and rerun `approved`. The job never changes approvals, saves tokens or tests previously downloaded copies; it fails rather than attributing an expired or rejected session to revocation. The workflow obtains the disposable password from the `TEST_PASSWORD` repository secret.

**Cache diagnostics:** Select `cache_diagnostics` with the account approved. After both baseline requests pass and the job prints `READY`, remove the approval. Every 30 seconds the job compares the original session on the same URL, the original session with a fresh random query parameter, and a newly signed-in session with another fresh query parameter. It reports HTTP status and only validated `Cache-Control`, `Age`, and `CF-Cache-Status` response headers (or `not reported`), never tokens, URLs, or bodies. The existing `Cache-Control: no-cache` request header remains in use. The job stops when the fresh session is denied, encounters an inconclusive response, or times out after ten minutes. Verify `default/test.txt` still exists, **restore approval even if the job fails or is cancelled**, then rerun `approved`. A query parameter may be unsupported or ignored by a cache; differing results or headers are clues, not definitive proof of caching. These probes create repeated sign-ins and may encounter rate limiting. A 401 is inconclusive, not proof of revocation.

**Test-only Edge Function:** The deployed `dataset-test-download` function in `supabase/functions/dataset-test-download/index.ts` uses the caller's verified Auth identity, checks the approval table server-side on every request, then returns only `default/test.txt` with `Cache-Control: no-store`. Its service-role key is supplied by the Edge runtime, never the client. JWT gateway verification is disabled for this function so it can explicitly verify the token via Auth and return controlled responses; do not remove that verification. The direct test-file Storage SELECT policy has been removed. Existing cached responses may still bypass the function; do not assume the bypass is closed.

Select `function_approved` to test approved, unapproved, unsigned-in and direct Storage access. Select `function_existing_session` to run those checks and wait for `READY`; then temporarily remove the approved user's row. The same session is polled until the function returns exactly 403. Restore approval promptly even after failure or cancellation, and rerun `function_approved`. Direct 200 responses are warnings that the bypass remains open; a denial for a newly created token or query does not establish that previously cached URLs or tokens are inaccessible. The function and its authorization path are test-only, not a production security assessment. Rotate credentials previously entered as dispatch inputs, which may remain visible in run metadata.

`direct_denied` fails unless a newly signed-in approved user is denied direct Storage access with and without a random query parameter. It cannot establish denial for a previously cached session or URL.

**Temporary test-phase approval endpoint:** `dataset_access_test_phase` is a separate, RLS-protected table; new signups are automatically approved by a database trigger. Existing test accounts are not modified by the trigger. The `dataset-access` function verifies the user's session via Supabase Auth and checks that table, returning distinct `approved`, `not_approved`, and explicit `access_revoked` statuses. `access_approved` checks approved, unapproved, and unsigned-in requests; `access_existing_session` additionally waits for an administrator to set the approved test user's test-phase status to `revoked`, then polls the same token. Restore the status to `approved` even on failure or cancellation. This table is separate from `dataset_test_approvals`; the two test systems must not be confused.

**Security warning:** the deployed test-phase configuration allows new email/password signups without an email verification link and automatically approves each new account for the new test-phase access table. Anyone able to sign up can obtain test access; a revoked person can register another account. Do not use this as a production access policy. Replace and review it before public release. Test only with non-sensitive data.

**Publisher credential probe:** The manually dispatched **Supabase publisher probe** workflow uses `SUPABASE_SECRET_KEY` and `SUPABASE_PUBLISHABLE_KEY` repository secrets. It uploads one generated non-sensitive JSON object under `default/publisher-probe/`, reads it back with the secret key, verifies an unsigned request is denied, and deletes only that exact object using the Storage API. It does not publish real datasets or activate a generation. A failed or cancelled job can leave a test object; the log identifies its random test-only path for inspection. Supabase secret keys bypass RLS and provide broad project access; use only on trusted branches and never put the key in the app, source, URL or logs. GitHub workflow-dispatch may require this workflow to exist on the default branch first.

The publisher probe workflow also stages two generated synthetic JSON files and their verified manifest under a random `dataset-staging/` generation, then removes those exact three objects. No generation is activated. On partial failure, inspect the logged generation ID for leftover test objects. This staging primitive does not itself validate semantic dataset correctness or prove a complete production path set; its caller must do so.
