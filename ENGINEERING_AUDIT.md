# Engineering audit

**Audit status:** preliminary baseline, not a production-release sign-off. The full Kotlin architecture migration and Android artifact verification are still outstanding.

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
| Production screen/service reads of the `GameData` facade. | Resolved in the current worktree | `MainActivity` passes one snapshot; every production screen takes snapshot/explicit inputs; `WidgetOverlayService` loads from the shared repository and passes guide data to pure role helpers. A source scan found no production facade reads; focused tests were added but are **not run locally** because Java is absent. Historical PR CI run `48230154134` passed for earlier commit `1b59884`; it does not verify this current uncommitted work. The separate asset-source boundary remains under `ui.model`. |
| `MainActivity` and several feature screens remain large orchestration/rendering units. | Medium | Migration target documented; broad file splitting deferred until a successful Android test/build baseline is available. |
| Data freshness depends on curated, versioned snapshots and upstream update workflow. | Medium | Preserve provenance and validation; no unsupported live-patch data edits made. |
| Local Android checks cannot run: Java/JDK missing. | Blocking for local verification only | `./gradlew testDebugUnitTest` exited before Gradle startup with “JAVA_HOME is not set and no 'java' command could be found”. The PR CI debug/unit/lint job passed. |
| First PR CI run exposed a wide-selector layout test constrained by Robolectric's narrower default window. | Fixed and verified | The test fixture now uses `requiredWidth` so the 400dp case reaches the wide-layout branch; the subsequent CI job passed. |
| Ruff was initially unavailable in the base environment. | Resolved | Installed Ruff 0.17.6 into a temporary virtual environment; `ruff check scripts` passed. |

## Verification run

- `python3 -m unittest discover -s scripts/tests -p 'test_*.py' -q`: **327 tests passed**, including the new signing-hygiene tests.
- `python3 scripts/validate_assets.py`: **passed**, with nine existing warnings: two recommended talent labels are absent in the Academy table, seven legacy item portrait files are not in the icon manifest, and three optional equipment icons are unavailable.
- `ruff check scripts` using Ruff 0.17.6: **passed**.
- `./gradlew testDebugUnitTest`: **not run locally**; Java/JDK unavailable.
- GitHub Actions PR `ci` job on the latest code commit: **passed** (8m04s), including the new `GameDataSnapshotTest`, `:app:testDebugUnitTest`, `:app:lintDebug`, and `:app:assembleDebug`.
- The push workflow Python tests and asset validation also passed on that commit.
- Android release assemble/bundle and artifact signer verification: **not run**; the release workflow is manual-dispatch-only and these tasks require configured release secrets.

## Security notes

- Do not expose or reuse contents from removed signing-looking files. `secrets.txt` included encoded keystore material and password entries; treat the associated key as compromised and rotate/revoke it if used. Deletion in this branch only removes current-tree copies; it does not erase reachable Git history.
- The tracked `mlbb-test-release.jks` is a documented public test signer, not a production signing credential. The release workflow now refuses to publish unless a separate upload keystore and passwords are configured.
- No external factual game data was changed as part of this architecture/security slice.

## Remaining audit gates

1. Complete the data repository and feature-boundary migrations in separately verifiable changes, preserving current JSON and overlay behavior.
2. Run the manual release compile/bundle/hardening flow with configured signing secrets and inspect artifact signatures before calling the reconstruction complete.
