# `scripts/` — producers, validator, tooling

Stdlib-only Python 3.10+ tooling; nothing here is imported by the Android app.
Run CLI modules from the repository root with `python3 -m scripts.<group>.<module>`.
The former flat `scripts/<name>.py` paths and `scripts.<name>` imports have moved;
there are no compatibility wrappers. External callers must update their commands.

## Layout

| Directory | Responsibility | Modules |
|---|---|---|
| `datasets/` | Rone transport, shared producer helpers, capture, generation and attribution | `rone_client`, `rone_assets`, `fetch_api_testdata`, `build_hero_rankings`, `build_hero_enrichment`, `build_academy_assets`, `build_image_assets`, `sync_attribution` |
| `delivery/` | Public JSON sync, private dataset contracts/manifests/staging/publication and Edge Function bundle/deploy tooling | `sync_cdn_assets`, `private_dataset_contract`, `private_dataset_manifest`, `private_dataset_staging`, `private_dataset_publish`, `publish_private_dataset`, `build_private_dataset_function`, `deploy_private_dataset` |
| `validation/` | Bundled asset and attribution validation | `validate_assets` |
| `security/` | Hardening lane registry and APK checks | `hardening_lanes` |
| `ci/` | Storage-free CI summaries and local pre-PR review orchestration | `ci_summary`, `review` (root entry point: `review.py`) |
| `probes/` | Explicitly invoked live delivery/Storage tests; may sign in or mutate test objects | `test_delivery_endpoint`, `test_private_dataset_live`, `test_supabase_publisher`, `test_supabase_staging`, `test_supabase_storage_access` |
| `legacy/` | Historical, non-automated migration and public APK mirror; **do not run for private releases** | `_migrate_split`, `mirror_release_assets` |
| `tests/` | Offline unit and contract tests, kept separate from live probes | `test_*.py` |
| `testdata/` | Shared private-dataset contract/fixtures and JNI stub | No generated or live data |

## Commands

```sh
# Offline checks; no credentials or GitHub runner minutes required.
python3 -m unittest discover -s scripts/tests -p 'test_*.py'
ruff check scripts
python3 -m scripts.validation.validate_assets
python3 -m scripts.security.hardening_lanes list
python3 -m scripts.ci.ci_summary

# Help only; --fetch performs explicit network access and writes datasets.
python3 -m scripts.datasets.build_hero_rankings --help
python3 -m scripts.datasets.build_image_assets --help
python3 -m scripts.delivery.publish_private_dataset --help
```

Modules with no CLI entry point are libraries, not commands. **Do not use generic
recursive test discovery over `scripts/`**: the `probes/` group contains operational
live-test programs, not the offline test suite. Use the exact `scripts/tests` command
above. Never run probes, fetches, deploys or publishers as an import smoke test.

Do not put app assets, captured API responses or generated scan reports here.
Keep assets in `app/src/main/assets`, captures in `test/api`, and scratch/generated
outputs outside tracked sources. Local scanner orchestration is available through `python3 review.py --base <revision>`;
see `tooling/review/README.md` for scanner setup and optional pinned Drafnir skill fetching.

Formatting is deliberately not enforced: CI uses `ruff check`, not `ruff format`.
Current commands live here and in `docs/main`; historical documents in `docs/temp`
may retain superseded paths. The external public runner must adopt the new module
paths when checking out a source SHA containing this reorganization, especially
`python3 -m scripts.security.hardening_lanes`.

### Manual Supabase access test

`scripts/probes/test_supabase_storage_access.py` checks the private `default/test.txt` object using an approved and an unapproved test account plus a request without a user session. It runs through the manually dispatched **Supabase access test** workflow. The workflow contains the test project URL, publishable key and test account emails; The workflow reads the repository Actions secret `TEST_PASSWORD` for both test accounts; both must currently use that same disposable password. For stronger isolation, use separate passwords and secrets. Rotate any passwords previously entered as workflow dispatch inputs, since those inputs may remain visible in run metadata. Never put a Supabase secret/service-role key in the workflow. The workflow prints HTTP statuses and, in diagnostic mode, selected validated cache headers; it does not upload artifacts. GitHub's workflow-dispatch button appears after the workflow exists on the default branch; select the desired branch before running. A passing test does not establish app integrity, immediate revocation, cache behavior or confidentiality after download.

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
