# Technical decisions

Decision records below distinguish currently implemented choices from recommended target changes. They are specific to this repository and should be revised alongside code when implementation changes.

## TD-001 — Keep one Android Gradle module for now

- **Status:** Accepted.
- **Decision:** Keep `:app` as the only app module; create feature/data ownership with Kotlin packages and tests first.
- **Why:** One installable application owns the UI, overlay service, datasets, and platform policy. No feature has independent release ownership or reuse that merits module APIs/build overhead.
- **Alternatives:** Feature Gradle modules; separate data/domain modules.
- **Prevents:** Premature module graph, duplicated Gradle setup, and forced public interfaces before responsibilities stabilize.
- **Future:** Extract a Gradle module only after a package boundary is stable and an independent build/reuse need is demonstrated.

## TD-002 — Compose with unidirectional state flow

- **Status:** Existing and retained.
- **Decision:** Jetpack Compose/Material 3 render immutable state; ViewModels expose `StateFlow` and accept user actions. Lifecycle-aware collection is preferred.
- **Why:** It aligns with Android lifecycle, supports screen-level state tests, and is already used across the app.
- **Alternatives:** XML/View binding; a custom observable UI framework.
- **Prevents:** UI business logic and ad hoc state mutation spread across Activity and composables.
- **Future:** Move feature state out of large screen functions incrementally, retaining test tags and interaction coverage.

## TD-003 — Introduce a single explicit data repository before broader DI

- **Status:** Repository seam implemented; current production consumers have migrated, with the compatibility facade retained for existing callers/tests.
- **Decision:** `AssetGameDataRepository` builds records and derived indexes locally and atomically publishes one immutable snapshot through `GameDataRepository`. `AppViewModel` consumes an injected app-state provider for summary and guide metadata; `MainActivity` loads/passes the snapshot to Compose, and every production screen accepts snapshot inputs rather than reading the global facade. `WidgetOverlayService` loads the same repository, captures guide metadata, and enters foreground before asset loading. Keep `GameData` as a compatibility facade for older callers/tests until a separate contract-cleanup step. Do not add Hilt/Koin yet.
- **Why:** Data ownership and test seams are the central boundary problem; a DI framework would not by itself fix the singleton.
- **Alternatives:** Keep `GameData` indefinitely; introduce per-file repositories and a DI container immediately.
- **Prevents:** More screens acquiring direct dependencies on static mutable state, Android `Context`, or parsers.
- **Future:** Revisit DI only when creation/lifecycle of collaborators becomes sufficiently complex to justify it.

## TD-004 — Keep JSON assets as runtime source and Python as the data build pipeline

- **Status:** Existing and retained.
- **Decision:** Continue shipping structured JSON and WebP assets; keep source fetching and transformations in deterministic Python producer scripts. Do not fetch game data at ordinary app startup.
- **Why:** It meets offline-first requirements, supports validation and review in Git, and avoids a backend requirement.
- **Alternatives:** Runtime upstream API calls; database-only bundled content; manually hardcoded Kotlin constants.
- **Prevents:** Runtime availability dependency, divergent copies of game data, and unreviewable values.
- **Future:** Any new dataset requires provenance, schema/version policy, a producer, validation, app integration, and an update manifest entry.

## TD-005 — Preserve the validated generation installer; do not add Room now

- **Status:** Existing and retained.
- **Decision:** User-triggered updates download a complete declared generation, validate it in app-private staging, and atomically activate it. No Room/SQL store is introduced.
- **Why:** Data is read-mostly and updates are atomic whole-file snapshots. Current lookup indexes are built at load time.
- **Alternatives:** Replace files individually; use Room as a second source of truth.
- **Prevents:** Partial updates, stale mixed-generation references, and duplicated database/schema migrations.
- **Future:** Consider a database only if measurements show unacceptable load/query cost or the product gains incremental user-authored data.

## TD-006 — Preserve tolerant mapping only for documented optional data

- **Status:** Existing and retained with a migration caution.
- **Decision:** Existing `org.json` mapping remains until fixtures prove a typed parser replacement is behavior-compatible. Required references and generation validity remain strict.
- **Why:** Current assets contain legacy aliases, optional data, mixed scalar representations, and rows that should degrade gracefully.
- **Alternatives:** One-shot conversion to generated Kotlin serialization models; broad exception swallowing.
- **Prevents:** Silent loss of valid catalogue fields or rejection of compatible older CDN generations.
- **Future:** Add schema fixtures and equivalence checks before consolidating parser implementations.

## TD-007 — Keep Android integrity and overlay platform code separate from features

- **Status:** Existing and retained.
- **Decision:** Keep integrity probes/policy/native sentinel in `security`; keep overlay service/receiver at the Android platform boundary. Features depend on their public state/actions, not internal Android probes.
- **Why:** These are platform-specific concerns with lifecycle/security requirements unlike catalogue/business logic.
- **Alternatives:** Put checks in every screen; have overlay widgets own service/network lifecycle.
- **Prevents:** Security policy and service lifecycle being duplicated in UI.
- **Future:** Preserve current tests and least-privilege behavior when moving packages.

## TD-008 — Fail closed for automated release signing

- **Status:** Implemented in this change.
- **Decision:** The manual release workflow requires `RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, and `KEY_PASSWORD`; it exits before building or publishing when any is missing. Local developers may still build with the documented public test key, but the workflow cannot publish it.
- **Why:** Existing workflow could publish a test-key-signed artifact when secrets were absent, contradicting its own test-only warning.
- **Alternatives:** Continue with a test key and rely on a notice; fail only in a post-build verifier.
- **Prevents:** Accidental publication of a publicly reproducible test-signed artifact.
- **Future:** Keep release verification requiring a signer pin; default to the upload-key fingerprint, but configure optional `EXPECTED_CERT_SHA256` to the Play app-signing fingerprint when Play App Signing is enabled. Rotate upload credentials via GitHub secrets only.

## TD-009 — Remove unused tracked signing-looking files, retain explicitly public test key

- **Status:** Implemented in this change.
- **Decision:** Remove `app/keystore/default.p12` and `app/keystore/secrets.txt` from the current tree; retain only the documented public `mlbb-test-release.jks`, used by local test signing and integrity labeling. Keep ignore patterns for private key formats and secret files.
- **Why:** The removed files were not referenced by build or CI, and their presence contradicted the documented key policy. The test JKS is intentionally public and is not a production credential.
- **Alternatives:** Leave unused material tracked; delete every keystore including the explicit test signer.
- **Prevents:** Future accidental reuse of unused signing artifacts and confusion about the allowed tracked key.
- **Future:** Treat the key material in the removed `secrets.txt` as compromised and rotate/revoke it if it was used. Deleting a file in a new commit does not erase Git history.

## TD-010 — Verify cheaply and report unavailable checks honestly

- **Status:** Applied to this change.
- **Decision:** Run offline Python tests and asset validation locally; do not claim Gradle tests or APK builds passed without a JDK/Android SDK. Use CI for Android verification.
- **Why:** The current environment has no Java executable or `JAVA_HOME`.
- **Alternatives:** Infer build success from source or suppress the missing tool failure.
- **Prevents:** Fabricated verification claims and untested architectural moves.
- **Future:** Add/retain CI tasks for debug compilation, unit tests, release compilation, and hardening verification.
