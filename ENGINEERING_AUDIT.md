# Engineering audit

**Audit status:** preliminary baseline, not a production-release sign-off. The repository/snapshot and production-consumer migrations are included in this branch; feature-presentation restructuring and Android artifact verification remain outstanding.

## Scope reviewed

- Top-level source tree, Android module and package layout.
- Runtime asset families, dataset documentation, producer/validator scripts, and current bundled generation.
- Gradle configuration/version catalog, Android manifest, security and native-sentinel layout.
- Existing Python and Kotlin test file coverage, and GitHub Actions workflow definitions.
- Signing-material paths and their release/build references; no secret values are reproduced in this audit.

## Findings and dispositions

| Finding | Severity | Disposition |
|---|---:|---|
| Release workflow could continue without upload-key secrets and produce a public-test-key-signed artifact despite test-only policy. | High | Fixed here: missing signing secrets now fail the manual release step before building/publishing. Regression test added. |
| Play App Signing fingerprint override was documented but not wired into the release workflow, which always derived the pin from the upload key. | High | Fixed here: optional `EXPECTED_CERT_SHA256` secret overrides the derived pin; the value is normalized and validated before build. Static regression assertions and `bash -n` check pass. |
| Unused tracked `app/keystore/default.p12` and `app/keystore/secrets.txt` did not match the documented policy; `secrets.txt` included encoded keystore material and password entries. | High | Removed from the current tree; a regression test permits only the documented public test JKS. Treat the associated key as compromised; rotate/revoke if it was used. Historical blobs are not rewritten by this change. |
| Production screen/service reads of the `GameData` facade. | Resolved in this branch | `MainActivity` passes one snapshot; production screens take snapshot/explicit inputs; `WidgetOverlayService` loads from the shared repository and passes guide data to the overlay. The `GameData` compatibility facade remains for older callers/tests. Current PR CI is the verification gate for the latest branch head. The separate asset-source boundary remains under `ui.model`. |
| `MainActivity` and several feature screens remain large orchestration/rendering units. | Medium | Migration target documented; broad file splitting deferred until a successful Android test/build baseline is available. |
| Data freshness depends on curated, versioned snapshots and upstream update workflow. | Medium | Preserve provenance and validation; no unsupported live-patch data edits made. |
| Local Android checks cannot run: Java/JDK missing. | Blocking for local verification only | `./gradlew testDebugUnitTest` exited before Gradle startup with “JAVA_HOME is not set and no 'java' command could be found”. An earlier PR head passed the Android debug/unit/lint job; validation of current head `7d5c277` is still pending. |
| First PR CI run exposed a wide-selector layout test constrained by Robolectric's narrower default window. | Fixed and verified | The test fixture now uses `requiredWidth` so the 400dp case reaches the wide-layout branch; the subsequent CI job passed. |
| Ruff was initially unavailable in the base environment. | Resolved | Installed Ruff 0.17.6 into a temporary virtual environment; `ruff check scripts` passed. |

## Verification run

- `python3 -m unittest discover -s scripts/tests`: **327 tests passed** against the code prepared for PR head `7d5c277`, including release-signing hygiene coverage.
- `git diff --check`: **passed** before commit.
- `python3 scripts/validate_assets.py`: passed with nine warnings in the earlier repository review; not rerun for PR head `7d5c277` (no asset changes were part of that update).
- Ruff 0.17.6 passed on a prior review; not rerun for PR head `7d5c277`.
- `./gradlew :app:testDebugUnitTest`: **not run locally**; Java/JDK unavailable.
- GitHub Actions for PR head `7d5c277`: `python-tests` passed; `ci` was **pending** at the time of this audit update. Check PR #71 for its final result.
- Android release assemble/bundle and artifact signer verification: **not run**; the release workflow is manual-dispatch-only and requires configured release secrets.

## Security notes

- Do not expose or reuse contents from removed signing-looking files. `secrets.txt` included encoded keystore material and password entries; treat the associated key as compromised and rotate/revoke it if used. Deletion in this branch only removes current-tree copies; it does not erase reachable Git history.
- The tracked `mlbb-test-release.jks` is a documented public test signer, not a production signing credential. The release workflow now refuses to publish unless a separate upload keystore and passwords are configured.
- No external factual game data was changed as part of this architecture/security slice.

## Remaining audit gates

1. Inspect the pending PR CI result for head `7d5c277`; address any Android test, lint, or debug-build failures.
2. Consider the separately scoped presentation-boundary work: extract navigation from `MainActivity` and split feature UI by stable responsibilities after the current behavior has a green Android build/test baseline.
3. Run the manual release compile/bundle/hardening flow with configured signing secrets and inspect artifact signatures before treating the repository as release-verified.
