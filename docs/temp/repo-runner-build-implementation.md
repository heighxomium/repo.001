> **Script-layout update:** operational scripts now live in responsibility-based packages. Use `python3 -m scripts.security.hardening_lanes` for APK checks and `python3 -m scripts.validation.validate_assets` for asset validation. Old flat paths are removed; external runner workflows must update before adopting this source revision. See `scripts/readme.md`.

# Public `repo.runner` builder for private `repo.001` APK releases

**Superseding source-side update:** the legacy release input/job/allocator/publisher are now removed entirely on this branch. Earlier default-off and legacy-publication descriptions below are historical; see [the current audit](release-publisher-pin-audit.md). The YAML remains undeployed design material.

**Status:** source-repository preparation implemented on this branch; external release workflow remains an **unapproved blueprint, not ready to deploy**. No runner workflow, secrets, settings, tags or releases are changed by this work. The YAML below is historical design material, not a production-ready template: its version-code allocator can collide and it still needs actual APK signer/metadata verification, tag validation and verified action SHA pins before use.

**Intended path**

```text
heighxomium/repo.001 (private source, reviewed commit SHA)
        │ GH_ACC: Contents: read
        ▼
heighxomium/repo.runner (public GitHub Actions workflow)
        │ build and verify on an ephemeral GitHub-hosted runner
        │ GH_ORG: Contents: write, only for the final publish step
        ▼
app-release.apk attached to a release in private repo.001
```

The APK is uploaded directly to the private release. Do **not** upload it as a workflow artifact in the public runner repository or mirror it to `repo.cdn` if the APK must stay private.

## 1. Current repository facts and boundaries

Checked on 2026-12-12:

- `heighxomium/repo.runner` is public. Its manual `test.yml` smoke workflow passed run #5 (`49009446036`), including checkout, unit tests, lint execution and debug assembly, without uploaded artifacts. This does not test signing or release write permission.
- `heighxomium/repo.001` is private. The source build is an Android Gradle project with wrapper Gradle 9.3.1, JDK 17, compile SDK 37, build-tools 37.0.0, NDK 27.2.12479018, and CMake 3.22.1.
- The current app build embeds a Supabase **publishable** key in `BuildConfig`. It does not need the Supabase secret/service-role key. See [`app/build.gradle.kts`](../../app/build.gradle.kts).
- The app now reads validated paired `releaseVersionName` / `releaseVersionCode` Gradle properties, with paired `APP_VERSION` / `APP_VERSION_CODE` environment fallback and local defaults `1.0.0` / `1`. See §4.
- The source [`release.yml`](../../.github/workflows/release.yml) retains manual private APK/AAB publication, but defaults `build_release` to off. Its public APK mirror steps are removed. The independent public JSON dataset sync is unchanged. Do not run both release paths for the same version.
- The current release build falls back to a committed **test key** when no real upload key is supplied. The external release workflow must fail closed unless all required signing inputs are present and must run the release hardening verifier. See [`docs/main/hardening.md`](../main/hardening.md).

This design publishes only the APK. It does not publish an AAB, change dataset hosting, or move any Supabase backend publishing into `repo.runner`.

## 2. Token and secret mapping

Use the secrets already configured in `repo.runner`; names must match exactly. If a value is configured as an organization secret rather than a repository secret, the organization must explicitly allow `repo.runner` to use it. If it is an environment secret, the job must select that environment.

| Secret | Use in the runner workflow | Required scope / treatment |
|---|---|---|
| `GH_ACC` | Check out and verify a commit from private `repo.001` | Fine-grained token limited to `repo.001`, **Contents: read**. Pass it only to the checkout/validation steps; set `persist-credentials: false`. |
| `GH_ORG` | Create the release and upload its APK to `repo.001` | Must be authorized for the private target repository with **Contents: write**. Use it only in the final publish step. A read-only token cannot create a release. |
| `R1_RELEASE_KEYSTORE_BASE64` | Decode the Android upload keystore | Required for a production-signed release. Decode to `$RUNNER_TEMP` with restrictive file permissions; never print it or commit it. |
| `R1_STORE_PASSWORD`, `R1_KEY_PASSWORD`, `R1_KEY_ALIAS` | Sign the release APK | Map to the environment names read by `app/build.gradle.kts`: `STORE_PASSWORD`, `KEY_PASSWORD`, and `KEY_ALIAS`. Only the release Gradle invocation needs them. |
| `R1_EXPECTED_CERT_SHA256` (optional) | Pin the installed signing certificate when it differs from the upload-key certificate | Not listed in the current runner README. For sideloaded APKs, deriving the fingerprint from the upload key matches the current source workflow. If Play App Signing is used, add this optional secret/variable for the Play app-signing certificate and use it instead. |
| `R1_SUPABASE_PUBLISHABLE_KEY` | Optional override for the client publishable key | The app accepts this as Gradle property `datasetPublishableKey`. It is public by design and is embedded in the APK. The app already has a production default, so the override can be omitted if that default is intended. |
| `R1_SUPABASE_SECRET_KEY` | **Not used by this Android build** | Keep it out of the app-build job and APK. It is a server-side credential, not a client key. |

The `GH_ACC` / `GH_ORG` labels and “medium” / “low” tuning are not GitHub permission names. Confirm the actual selected repositories and permissions in GitHub. In particular, the release token needs write permission for the target repository; keep that permission restricted to `repo.001` if possible.

## 3. Configure `repo.runner` before enabling releases

1. Protect `repo.runner`'s `main` branch: require review for workflow changes and restrict who can push or merge them.
2. Create an Actions environment named `repo001-production-release` in `repo.runner`. Add required reviewer approval before a release job can access signing/release secrets. Put environment secrets there where practical; otherwise use the repository secrets already configured.
3. Add the workflow below at `.github/workflows/repo001-release.yml` on `repo.runner`'s `main` branch. Trigger it manually only. Do not add `pull_request`, `pull_request_target`, or automatic branch-push triggers.
4. Before enabling it, pin every third-party Action to its verified full commit SHA. The version tags shown below match the versions currently used by `repo.001`; tags are shown for readability and are **not** the final pinning recommendation.
5. Run a non-release checkout/build smoke test first, without signing or publish credentials. The previously observed GitHub block was an account payment/spending-limit restriction; moving the job to a public repository may not bypass that account-level block.

## 4. Required app version wiring

The version hook is implemented in [`app/build.gradle.kts`](../../app/build.gradle.kts). Supply both `-PreleaseVersionName="$RELEASE_VERSION"` and `-PreleaseVersionCode="$RELEASE_VERSION_CODE"`. Properties take precedence as a pair; if neither exists, the paired legacy environment variables are accepted. Without any overrides the defaults remain `1.0.0` / `1`.

Names must match `[A-Za-z0-9][A-Za-z0-9._-]{0,127}`; codes must be canonical positive decimal integers from 1 through 2,100,000,000. Empty, partial and invalid input fails configuration. The resolved version also feeds the native sentinel salt. Full precedence and validation rules: [setup.md](../main/setup.md#release-version-inputs).

This validates inputs only. Phase B must allocate monotonically increasing unique codes across release workflows, validate the APK's actual version/signature, and ensure the release tag targets the selected source SHA. The capped date/run formula in the historical blueprint below is **not sufficient**.

## 5. Workflow blueprint for `repo.runner`

This single-job version keeps the APK on the ephemeral runner workspace and uploads it directly to the private target release; it creates no public Actions artifact. It uses the exact source commit selected at dispatch, rejects commits that are not in `repo.001/main`, and uses `GH_ORG` only for release publication.

The workflow intentionally suppresses full test/build logs because logs from a public repository should be treated as public and compiler/test output can reveal private source details. A failed run reports that the gate failed; investigate the full output through a private build path rather than printing source-bearing logs to the public run.

```yaml
name: Build repo.001 APK and publish private release

on:
  workflow_dispatch:
    inputs:
      source_sha:
        description: Full 40-character commit SHA from heighxomium/repo.001 main
        required: true
        type: string

permissions:
  contents: read

concurrency:
  group: repo001-release-${{ inputs.source_sha }}
  cancel-in-progress: false

jobs:
  build-and-publish:
    if: github.ref == 'refs/heads/main'
    runs-on: ubuntu-latest
    timeout-minutes: 60
    environment: repo001-production-release

    steps:
      - name: Validate dispatch and require source commit in repo.001 main
        env:
          SOURCE_SHA: ${{ inputs.source_sha }}
          GH_TOKEN: ${{ secrets.GH_ACC }}
        shell: bash
        run: |
          set -euo pipefail
          [[ "$GITHUB_REF" == "refs/heads/main" ]] || {
            echo "::error::Dispatch this workflow from repo.runner main."
            exit 1
          }
          [[ "$SOURCE_SHA" =~ ^[0-9a-f]{40}$ ]] || {
            echo "::error::source_sha must be a full 40-character lowercase commit SHA."
            exit 1
          }
          # Compare source_sha (base) to main (head). 'ahead' means main contains it;
          # 'identical' means it is the current main tip. Reject diverged/future refs.
          status="$(gh api "repos/heighxomium/repo.001/compare/${SOURCE_SHA}...main" --jq .status)"
          [[ "$status" == "ahead" || "$status" == "identical" ]] || {
            echo "::error::The requested source commit is not an ancestor of repo.001/main."
            exit 1
          }

      - name: Check out the private source at the requested SHA
        uses: actions/checkout@v7 # Replace with a reviewed full commit SHA before enabling.
        with:
          repository: heighxomium/repo.001
          ref: ${{ inputs.source_sha }}
          token: ${{ secrets.GH_ACC }}
          path: source
          persist-credentials: false
          fetch-depth: 1

      - name: Verify exact checkout
        working-directory: source
        env:
          SOURCE_SHA: ${{ inputs.source_sha }}
        run: |
          set -euo pipefail
          test "$(git rev-parse HEAD)" = "$SOURCE_SHA"
          echo "Checked out requested source commit."

      - name: Compute unique release version and Android versionCode
        id: version
        env:
          RUN_NUMBER: ${{ github.run_number }}
          RUN_ID: ${{ github.run_id }}
        shell: bash
        run: |
          set -euo pipefail
          VERSION="v.$(date -u +'%Y.%m%d').${RUN_NUMBER}.${RUN_ID}"
          VDATE="$(date -u +'%y%m%d')"
          RUN_PART="$RUN_NUMBER"
          if (( RUN_PART > 999 )); then RUN_PART=999; fi
          VERSION_CODE=$((10#$VDATE * 1000 + RUN_PART))
          if (( VERSION_CODE > 2100000000 )); then
            echo "::error::versionCode exceeds Android's supported maximum."
            exit 1
          fi
          git check-ref-format "refs/tags/$VERSION"
          {
            echo "version=$VERSION"
            echo "version_code=$VERSION_CODE"
          } >> "$GITHUB_OUTPUT"
          echo "Release version computed."

      - name: Set up Python
        uses: actions/setup-python@v7 # Replace with a reviewed full commit SHA before enabling.
        with:
          python-version: "3.12"

      - name: Lint and test Python tooling without publishing source-bearing logs
        working-directory: source
        shell: bash
        run: |
          set -euo pipefail
          if ! python3 -m pip install --disable-pip-version-check "ruff==0.17.6" \
              > "$RUNNER_TEMP/python-install.log" 2>&1; then
            echo "::error::Python lint dependency install failed; full logs are withheld from the public runner."
            exit 1
          fi
          if ! ruff check scripts > "$RUNNER_TEMP/ruff.log" 2>&1; then
            echo "::error::Python lint gate failed; full logs are withheld from the public runner."
            exit 1
          fi
          if ! python3 -m unittest discover -s scripts/tests -p 'test_*.py' -v \
              > "$RUNNER_TEMP/python-tests.log" 2>&1; then
            echo "::error::Python test gate failed; full logs are withheld from the public runner."
            exit 1
          fi
          echo "Python lint and unit tests passed."

      - name: Validate bundled assets without publishing source-bearing logs
        working-directory: source
        shell: bash
        run: |
          set -euo pipefail
          if ! python3 -m scripts.validation.validate_assets > "$RUNNER_TEMP/assets.log" 2>&1; then
            echo "::error::Asset validation failed; full logs are withheld from the public runner."
            exit 1
          fi
          echo "Bundled asset validation passed."

      - name: Set up JDK 17
        uses: actions/setup-java@v6 # Replace with a reviewed full commit SHA before enabling.
        with:
          distribution: temurin
          java-version: "17"

      - name: Set up Android SDK and native build tools
        uses: android-actions/setup-android@v4 # Replace with a reviewed full commit SHA before enabling.
        with:
          packages: "platform-tools platforms;android-37.0 build-tools;37.0.0 ndk;27.2.12479018 cmake;3.22.1"

      - name: Run Android unit tests and debug lint without signing secrets
        working-directory: source
        shell: bash
        run: |
          set -euo pipefail
          chmod +x gradlew
          if ! ./gradlew --no-daemon :app:testDebugUnitTest :app:lintDebug \
              > "$RUNNER_TEMP/gradle-checks.log" 2>&1; then
            echo "::error::Android test/lint gate failed; full logs are withheld from the public runner."
            exit 1
          fi
          echo "Android unit tests and debug lint passed."

      - name: Decode the release keystore in runner temp
        env:
          R1_RELEASE_KEYSTORE_BASE64: ${{ secrets.R1_RELEASE_KEYSTORE_BASE64 }}
        shell: bash
        run: |
          set -euo pipefail
          [[ -n "$R1_RELEASE_KEYSTORE_BASE64" ]] || {
            echo "::error::Missing R1_RELEASE_KEYSTORE_BASE64; refusing a test-key release."
            exit 1
          }
          umask 077
          printf '%s' "$R1_RELEASE_KEYSTORE_BASE64" \
            | base64 --decode > "$RUNNER_TEMP/repo001-upload-key.jks"
          test -s "$RUNNER_TEMP/repo001-upload-key.jks"

      - name: Derive the release signer fingerprint
        id: signer
        env:
          KEYSTORE_PATH: ${{ runner.temp }}/repo001-upload-key.jks
          STORE_PASSWORD: ${{ secrets.R1_STORE_PASSWORD }}
          KEY_ALIAS: ${{ secrets.R1_KEY_ALIAS }}
        shell: bash
        run: |
          set -euo pipefail
          [[ -n "$STORE_PASSWORD" && -n "$KEY_ALIAS" ]] || {
            echo "::error::Missing release keystore password or alias."
            exit 1
          }
          fingerprint="$(keytool -list -v -keystore "$KEYSTORE_PATH" \
            -alias "$KEY_ALIAS" -storepass "$STORE_PASSWORD" 2>/dev/null \
            | awk -F': ' '/SHA256:/{print $2; exit}' | tr -d ':[:space:]')"
          [[ "$fingerprint" =~ ^[[:xdigit:]]{64}$ ]] || {
            echo "::error::Could not derive a valid SHA-256 signer fingerprint."
            exit 1
          }
          echo "sha256=$fingerprint" >> "$GITHUB_OUTPUT"

      - name: Build the signed release APK
        working-directory: source
        env:
          KEYSTORE_PATH: ${{ runner.temp }}/repo001-upload-key.jks
          STORE_PASSWORD: ${{ secrets.R1_STORE_PASSWORD }}
          KEY_PASSWORD: ${{ secrets.R1_KEY_PASSWORD }}
          KEY_ALIAS: ${{ secrets.R1_KEY_ALIAS }}
          EXPECTED_CERT_SHA256: ${{ steps.signer.outputs.sha256 }}
          DATASET_PUBLISHABLE_KEY: ${{ secrets.R1_SUPABASE_PUBLISHABLE_KEY }}
          RELEASE_VERSION: ${{ steps.version.outputs.version }}
          RELEASE_VERSION_CODE: ${{ steps.version.outputs.version_code }}
        shell: bash
        run: |
          set -euo pipefail
          [[ -n "$KEY_PASSWORD" && -n "$KEY_ALIAS" ]] || {
            echo "::error::Missing signing credentials; refusing to build a release."
            exit 1
          }
          # The version Gradle properties require the app/build.gradle.kts change in §4.
          if ! ./gradlew --no-daemon :app:assembleRelease \
              -PreleaseVersionName="$RELEASE_VERSION" \
              -PreleaseVersionCode="$RELEASE_VERSION_CODE" \
              -PdatasetPublishableKey="$DATASET_PUBLISHABLE_KEY" \
              > "$RUNNER_TEMP/gradle-release.log" 2>&1; then
            echo "::error::Release build failed; full logs are withheld from the public runner."
            exit 1
          fi
          echo "Release APK build passed."

      - name: Require exactly one APK and verify its signer/hardening
        id: apk
        working-directory: source
        env:
          EXPECTED_CERT_SHA256: ${{ steps.signer.outputs.sha256 }}
        shell: bash
        run: |
          set -euo pipefail
          shopt -s nullglob
          apks=(app/build/outputs/apk/release/*.apk)
          [[ ${#apks[@]} -eq 1 ]] || {
            echo "::error::Expected exactly one universal release APK; found ${#apks[@]}."
            exit 1
          }
          apk_path="$PWD/${apks[0]}"
          mapping_path="$PWD/app/build/outputs/mapping/release/mapping.txt"
          test -s "$mapping_path"
          "$ANDROID_HOME/build-tools/37.0.0/apksigner" verify --verbose "$apk_path" \
            > "$RUNNER_TEMP/apksigner-verify.log" 2>&1 || {
              echo "::error::APK signature verification failed."
              exit 1
            }
          python3 -m scripts.security.hardening_lanes verify-apk "$apk_path" \
            --mapping "$mapping_path" \
            --apkanalyzer "$ANDROID_HOME/cmdline-tools/latest/bin/apkanalyzer" \
            --report "$PWD/build/hardening/report.json" \
            --require-signer-pin \
            > "$RUNNER_TEMP/hardening.log" 2>&1 || {
              echo "::error::Release hardening verification failed."
              exit 1
            }
          echo "path=$apk_path" >> "$GITHUB_OUTPUT"
          echo "APK signature and hardening checks passed."

      - name: Publish APK to the private repo.001 release
        env:
          GH_TOKEN: ${{ secrets.GH_ORG }}
          RELEASE_VERSION: ${{ steps.version.outputs.version }}
          SOURCE_SHA: ${{ inputs.source_sha }}
          APK_PATH: ${{ steps.apk.outputs.path }}
        shell: bash
        run: |
          set -euo pipefail
          [[ -n "$GH_TOKEN" ]] || {
            echo "::error::Missing GH_ORG release token."
            exit 1
          }
          if gh release view "$RELEASE_VERSION" --repo heighxomium/repo.001 >/dev/null 2>&1; then
            echo "::error::Release $RELEASE_VERSION already exists; refusing to overwrite it."
            exit 1
          fi
          gh release create "$RELEASE_VERSION" \
            --repo heighxomium/repo.001 \
            --target "$SOURCE_SHA" \
            --title "$RELEASE_VERSION" \
            --generate-notes \
            "$APK_PATH"
          echo "Published APK to the private repo.001 release."

      - name: Remove signing material
        if: always()
        shell: bash
        run: rm -f "$RUNNER_TEMP/repo001-upload-key.jks"
```

### Notes on the template

- Pin action references to immutable full commit SHAs before use; keep the versions current with the source build's toolchain.
- The `source_sha` input is a full commit, not an arbitrary branch name. The API comparison verifies that it is reachable from `repo.001/main` before checkout.
- The workflow uses the existing date/run-based release naming pattern and passes it as Gradle properties. Those properties only work after the §4 app build change.
- `:app:assembleRelease` produces the APK; this template intentionally does not build or publish an AAB.
- No `actions/upload-artifact` step is present. The APK remains on the ephemeral runner and is sent directly to `repo.001` with `GH_ORG`.
- Keep full Gradle/Python logs in `$RUNNER_TEMP` only. Do not print them, upload them, or enable step-debug logging in the public runner.
- The sample uses the signing secrets in the release Gradle invocation. Gradle build scripts and plugins execute as code and can read environment variables supplied to that process. Only run a reviewed commit after approval. Step-level environment mapping is useful least privilege, but it is not a hard isolation boundary against malicious source code that can tamper with a later step in the same job.

## 6. Security and privacy controls

1. **Trusted trigger only:** manual dispatch from protected `repo.runner/main`; required environment approval; no fork-PR event receives secrets.
2. **Separate token roles:** `GH_ACC` can only read the private source; `GH_ORG` is not provided to checkout, tests, lint, or Gradle. The final `gh release create` step gets `GH_ORG` as `GH_TOKEN`.
3. **No service-role key:** do not reference `R1_SUPABASE_SECRET_KEY` anywhere in the app build workflow. The app uses a publishable key and its own authenticated user token.
4. **No public binary transfer:** no runner release, artifact upload, or public CDN copy. The final release lives in the private `repo.001` repository and is visible only to people who can access that repository.
5. **Logs are public-facing:** do not echo secret values, key material, private source files, or full compiler/test output. GitHub masking is not a protection against transformed or encoded secret output.
6. **Actions supply chain:** pin Actions to full SHAs, minimize third-party actions, and review workflow changes before merging to `main`.
7. **Signing trust:** source Gradle code receives the keystore path and signing passwords for a production-signed build. If those secrets must never be visible to build code, use a separate signer job and encrypted artifact handoff (or a trusted private runner); the simple direct-publish workflow above is not sufficient for that stronger isolation requirement.
8. **Private release is not DRM:** anyone who can download/install the APK can extract its contents. The APK includes bundled data; a private GitHub release controls access to the initial download, not extraction after distribution.

## 7. Avoid duplicate or public release paths

The source `repo.001` manual release path no longer mirrors APKs publicly. For the external builder to become the private APK release path:

- Do not manually dispatch the old source-repository `build_release` workflow for the same version.
- Keep the public APK mirror removed. The historical mirror utility is not a release step; the JSON dataset sync remains separate. Removing the current path does not revoke historical public copies.
- Do not put the APK in a release or Actions artifact under public `repo.runner`.
- Treat the source `release.yml` path as a separate legacy/fallback route until it is intentionally retired; avoid two workflows trying to create the same tag.

Creating a release in `repo.001` does not make the release public; repository access controls apply. The `GH_ORG` token must have write permission to that private repository for release creation and asset upload.

## 8. Rollout and acceptance checklist

### Phase A — non-privileged smoke test

- Add a temporary/manual workflow that checks out a fixed `repo.001` SHA with `GH_ACC` only.
- Set up JDK/Android SDK and run unit tests, lint, and a debug assemble. Do not expose signing secrets or `GH_ORG` in this phase.
- Confirm GitHub Actions can start jobs in `repo.runner`; this does not assume the account-level billing restriction is resolved.

### Phase B — private release

- Apply the Gradle version-property change and run the regular source-repository checks.
- Protect `repo.runner/main` and configure the release environment reviewer.
- Run the manual workflow with a reviewed SHA reachable from `repo.001/main`.
- Confirm tests, lint, release assemble, APK signature verification, and `hardening_lanes.py verify-apk --require-signer-pin` all pass.
- Confirm the version embedded in the APK matches the release tag, the tag points at the selected source SHA, and exactly one APK is attached to the private `repo.001` release.
- Confirm no APK was uploaded to `repo.runner` artifacts/releases or mirrored to `repo.cdn`.
- Install the APK on a test device and verify launch/update behavior before treating the workflow as production-ready.

## 9. Implementation status

Source-repository preparation (Phase A of the current rollout) is implemented on this branch: validated version wiring, explicit legacy Gradle property arguments, private-only legacy release output, default-off release selection, regression contracts and documentation. JSON sync is unchanged. No remote settings, credentials, workflows, tags or releases were changed or executed.

External runner preparation, protected branch/reviewer setup, safe version allocation, actual signer/tag/APK verification and an explicitly approved test release remain Phase B/C work. The earlier “Phase A/B” smoke/release checklist above is retained as the original blueprint sequence; it is not evidence that release testing has occurred.

### Source-preparation validation

- `python3 -m unittest discover -s scripts/tests -p 'test_*.py'`: 540 tests passed, including structural version-input and private-release regression guards.
- Ruff 0.17.6: `ruff check scripts` passed.
- `python3 -m scripts.validation.validate_assets`: passed with the existing nine warnings.
- Workflow YAML parsed; every inline shell script passed `bash -n` without execution. The `sync_cdn` job was verified byte-for-byte unchanged from the base commit.
- No JDK/Android SDK is available in the local workspace, so Gradle configuration, Android compilation and embedded APK metadata were **not** validated here. Run reviewed non-publishing CI before enabling release publication; the regression guards are structural, not a substitute for compiling the Gradle script.
