# GitHub Actions secrets

Secrets referenced by the workflows in this directory are listed below. Add them in GitHub under **Settings → Secrets and variables → Actions**, at the repository or appropriate environment scope. This is an inventory of workflow references, not a list of secrets confirmed to be configured. Never commit secret values.

## Android release signing

- `RELEASE_KEYSTORE_BASE64` — Base64-encoded release/upload keystore. The release workflow decodes it on the runner; without it, publishing is skipped with a warning and the build downgrades to debug (a test-signed build is never published, but the run does not fail).
- `STORE_PASSWORD` — Password for the release keystore.
- `KEY_ALIAS` — Alias of the signing key inside the keystore.
- `KEY_PASSWORD` — Password for the signing key identified by `KEY_ALIAS`.
- `EXPECTED_CERT_SHA256` — Optional SHA-256 fingerprint of the certificate installed on devices, used for the app's signer pin. When unset, CI derives the pin from the upload keystore. For Play App Signing, use the Play app-signing certificate fingerprint instead of the upload certificate.

## Supabase and test accounts

- `SUPABASE_URL` — Supabase project origin, used by private dataset publishing, function drift checks, and live tests.
- `SUPABASE_SECRET_KEY` — Server-side Supabase secret key used for private dataset publishing, Storage probes, function drift checks, the manual test cleanup, and scheduled dataset retention. It has elevated access and must never be included in the app or shared publicly.
- `SUPABASE_PUBLISHABLE_KEY` — Supabase publishable key used by live endpoint and Storage probes. It is a client-facing key, not a substitute for the server-side secret key.
- `TEST_PASSWORD` — Shared password used by the approved and unapproved test accounts in the access probes and strict dataset delivery sweep. Both accounts must use this password for those checks to pass.
- `TEST_UNAPPROVED_EMAIL` — Email address of the unapproved test account used by the strict dataset delivery sweep. The separate access-test job currently specifies its own test account addresses in the workflow.

The Supabase publishing, test-cleanup, and retention jobs use the `private-dataset-publish` environment; make the secrets they require available at that scope or repository-wide. Other jobs that use the same secrets also need access at their own scope.

## Related variables and tokens

- `DATASET_APPROVED_EMAIL` — Optional **Actions variable**, not a secret, selecting the approved test account for the strict delivery sweep. The workflow has a default if it is unset.
- `github.token` — Automatically provided by GitHub Actions and used to publish the GitHub Release; it is not a manually configured secret in these workflows.
- `CDN_SYNC_TOKEN` — Retired; the current workflows do not use it. See [setup.md](../support/docs/main/setup.md#3-signing-and-the-signer-pin) before removing an old configuration.

See [setup.md](../support/docs/main/setup.md#3-signing-and-the-signer-pin) for signing details and [pipeline.md](../support/docs/main/pipeline.md) for workflow behavior.
