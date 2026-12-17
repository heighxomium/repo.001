# GitHub Actions Secrets

Configure under **Settings → Secrets and variables → Actions**. Never commit secret values.

> **Scope rule:** `release.yml` → `build` and `supabase.yml` → `publish`, `cleanup-test`, and `retention` all use **`environment: private-dataset-publish`** (reads environment secrets + repository fallback). Non-environment `supabase.yml` jobs read **Repository** secrets only.

## Android release signing

| Secret | Required | Scope | Workflow / job | Purpose |
| --- | --- | --- | --- | --- |
| `RELEASE_KEYSTORE_BASE64` | For publish | Repository | `release.yml` → `build` | Base64 upload keystore; if unset, publishing skips and builds debug |
| `STORE_PASSWORD` | With keystore | Repository | `release.yml` → `build` | Release keystore password |
| `KEY_ALIAS` | With keystore | Repository | `release.yml` → `build` | Signing key alias inside the keystore |
| `KEY_PASSWORD` | With keystore | Repository | `release.yml` → `build` | Password for `KEY_ALIAS` |
| `EXPECTED_CERT_SHA256` | Optional | Repository | `release.yml` → `build` | Installed cert SHA-256 pin (defaults to upload key; set for Play App Signing) |

## Supabase & test accounts

| Secret | Required | Scope | Workflow / job | Purpose |
| --- | --- | --- | --- | --- |
| `SUPABASE_URL` | For backend / publish | `private-dataset-publish` *(or Repository)* | `release.yml` → `build`; `supabase.yml` → `function-drift`, `publish`, `cleanup-test`, `retention` | Supabase project origin URL |
| `SUPABASE_SECRET_KEY` | For backend / publish | `private-dataset-publish` *(or Repository)* | `release.yml` → `build`; `supabase.yml` → `function-drift`, `publisher-probe`, `publish`, `cleanup-test`, `retention` | Elevated server-side key (never bundle in app) |
| `SUPABASE_PUBLISHABLE_KEY` | For live probes / publish | Repository *(or env for `publish`)* | `supabase.yml` → `publisher-probe`, `publish` | Client-facing publishable key |
| `TEST_PASSWORD` | For live probes / publish | Repository *(or env for `publish`)* | `supabase.yml` → `access-test`, `publish` | Shared password for approved and unapproved test accounts |
| `TEST_UNAPPROVED_EMAIL` | For `publish` | `private-dataset-publish` *(or Repository)* | `supabase.yml` → `publish` | Unapproved account email for strict delivery sweep |

## Not manual secrets

| Name | Type | Status | Purpose |
| --- | --- | --- | --- |
| `DATASET_APPROVED_EMAIL` | Actions variable | Optional | Overrides approved test email in `supabase.yml` → `publish` (defaults to `ph.server@pm.me`) |
| `github.token` | Built-in token | Automatic | Publishes the GitHub Release in `release.yml` → `build` |
| `CDN_SYNC_TOKEN` | Secret | Retired | Unused by current workflows |

Links: [setup.md §3](../../support/docs/main/setup.md#3-signing-and-the-signer-pin) · [pipeline.md](../../support/docs/main/pipeline.md)
