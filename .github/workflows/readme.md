# GitHub Actions Secrets

Configure under **Settings → Secrets and variables → Actions**. Never commit secret values. Only the secrets the workflows require to run are listed here; optional, automatic, and retired entries are omitted.

> **Scope rule:** `release.yml` → `build` and `supabase.yml` → `publish`, `cleanup-test`, and `retention` all use **`environment: private-dataset-publish`** (reads environment secrets + repository fallback). Non-environment `supabase.yml` jobs read **Repository** secrets only.

## Android release signing

This repo signs a single `.p12` (PKCS#12) upload keystore via GitHub Actions. PKCS#12 uses one password for both the store and the key, so there is no separate store/key password secret.

| Secret | Required | Scope | Workflow / job | Purpose |
| --- | --- | --- | --- | --- |
| `P12` | For publish | Repository | `release.yml` → `build` | Base64-encoded `.p12` upload keystore; if unset, publishing skips and builds debug |
| `PASS` | With `.p12` | Repository | `release.yml` → `build` | Single password for the `.p12` (passed as both `STORE_PASSWORD` and `KEY_PASSWORD`) |
| `ALIAS` | With `.p12` | Repository | `release.yml` → `build` | Signing key alias inside the `.p12` |

Optional: `EXPECTED_CERT_SHA256` — installed-cert SHA-256 pin; defaults to the upload key, set it for Play App Signing.

## Signing key rules

- Never put secret **values** in this file, the workflow, or any committed file — document names only.
- The `.p12` itself must never exist in the repo, including git history.
- If the `.p12` was ever pushed to this repo: the key is compromised. Generate a new `.p12`, re-add it as `P12`, rotate everything that used the old one, and delete the old file (including from history with `git filter-repo` if you want the log clean).

## Supabase & test accounts

| Secret | Required | Scope | Workflow / job | Purpose |
| --- | --- | --- | --- | --- |
| `SUPABASE_URL` | For backend / publish | `private-dataset-publish` *(or Repository)* | `release.yml` → `build`; `supabase.yml` → `function-drift`, `publish`, `cleanup-test`, `retention` | Supabase project origin URL |
| `SUPABASE_SECRET_KEY` | For backend / publish | `private-dataset-publish` *(or Repository)* | `release.yml` → `build`; `supabase.yml` → `function-drift`, `publisher-probe`, `publish`, `cleanup-test`, `retention` | Elevated server-side key (never bundle in app) |
| `SUPABASE_PUBLISHABLE_KEY` | For live probes / publish | Repository *(or env for `publish`)* | `supabase.yml` → `publisher-probe`, `publish` | Client-facing publishable key |
| `TEST_PASSWORD` | For live probes / publish | Repository *(or env for `publish`)* | `supabase.yml` → `access-test`, `publish` | Shared password for approved and unapproved test accounts |
| `TEST_UNAPPROVED_EMAIL` | For `publish` | `private-dataset-publish` *(or Repository)* | `supabase.yml` → `publish` | Unapproved account email for strict delivery sweep |

Links: [setup.md §3](../../support/docs/main/setup.md#3-signing-and-the-signer-pin) · [pipeline.md](../../support/docs/main/pipeline.md)
