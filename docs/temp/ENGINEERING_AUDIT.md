# Engineering audit

**Audit status:** preliminary baseline, not a production-release sign-off. The repository/snapshot and production-consumer migrations are in `main`; the feature-presentation restructuring and the typed data contracts landed in PR #72 and are CI-verified. Android release-artifact verification and the on-device audit remain outstanding.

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
| Production screen/service reads of the `GameData` facade. | Resolved in this branch | `MainActivity` loads one snapshot and `MLBBPlusApp` passes it to every destination; production screens take snapshot/explicit inputs; `WidgetOverlayService` loads from the shared repository and passes guide data to the overlay. The `GameData` compatibility facade remains for older callers/tests. Current PR CI is the verification gate for the latest branch head. The separate asset-source boundary remains under `ui.model`. |
| `MainActivity` and several feature screens remain large orchestration/rendering units. | Resolved in PR #72 | `MainActivity` is 68 lines of platform wiring; composition, chrome, graph and navigation moved to `ui/AppRoot.kt` and `ui/navigation/`; the six largest screens split into `internal` `<Feature>Sections.kt` files with direct section tests. Verified by CI run `48304761716`. |
| Data freshness depends on curated, versioned snapshots and upstream update workflow. | Medium | Preserve provenance and validation; no unsupported live-patch data edits made. |
| Local Android checks cannot run: Java/JDK missing. | Blocking for local verification only | `./gradlew testDebugUnitTest` exits before Gradle startup with “JAVA_HOME is not set and no 'java' command could be found”. CI is therefore the Android gate: PR #72 head `6eb19d7` passed `ci` (unit tests, lint, debug build) in run `48304761716` after four compile/test fixes recorded in `docs/temp/history.md`. |
| First PR CI run exposed a wide-selector layout test constrained by Robolectric's narrower default window. | Fixed and verified | The test fixture now uses `requiredWidth` so the 400dp case reaches the wide-layout branch; the subsequent CI job passed. |
| Ruff was initially unavailable in the base environment. | Resolved | Installed Ruff 0.17.6 into a temporary virtual environment; `ruff check scripts` passed. |

## Verification run

- `python3 -m unittest discover -s scripts/tests`: **327 tests passed** on the PR #72 worktree, including release-signing hygiene coverage.
- `git diff --check`: **passed** before every commit.
- `python3 scripts/validate_assets.py`: **passed with the same nine warnings** on the PR #72 worktree; no asset byte changed.
- Ruff 0.17.6 passed on a prior review; not rerun for PR #72 (no Python change).
- `./gradlew :app:testDebugUnitTest`: **not run locally**; Java/JDK unavailable.
- GitHub Actions for PR #72 head `6eb19d7` (run `48304761716`): `python-tests` **passed**, `ci` **passed** (`:app:testDebugUnitTest :app:lintDebug :app:assembleDebug`); `update-datasets`, `sync_cdn` and `build-release` were skipped because they are dispatch-only. Kotlin JVM tests are now 292 methods in 46 files.
- Android release assemble/bundle and artifact signer verification: **not run**; the release workflow is manual-dispatch-only and requires configured release secrets.

## Security notes

- Do not expose or reuse contents from removed signing-looking files. `secrets.txt` included encoded keystore material and password entries; treat the associated key as compromised and rotate/revoke it if used. Deletion in this branch only removes current-tree copies; it does not erase reachable Git history.
- The tracked `mlbb-test-release.jks` is a documented public test signer, not a production signing credential. The release workflow now refuses to publish unless a separate upload keystore and passwords are configured.
- No external factual game data was changed as part of this architecture/security slice.

## Remaining audit gates

1. ~~Inspect the pending PR CI result~~ — done: PR #71 merged green, and PR #72 head `6eb19d7` is green.
2. ~~Extract navigation from `MainActivity` and split feature UI by stable responsibilities~~ — done in PR #72, with the package-level move (`feature.<name>` / `core.*`) still open as a separate rename.
3. Run the manual release compile/bundle/hardening flow with configured signing secrets and inspect artifact signatures before treating the repository as release-verified.
4. Complete the on-device audit: TalkBack, enlarged text, landscape, tablet/foldable, overlay permission and OEM autostart behaviour across Android versions. Nothing in PR #72 was verified on a device.
5. Rotate or revoke the key material that the removed `app/keystore/secrets.txt` still exposes in Git history.
