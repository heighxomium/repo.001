# Drafnir-guided review — consolidated findings register

**Review rounds:** 2026-12-12 (rounds 1–2) and 2026-12-13 (round 3)
**Repository:** `heighxomium/repo.001`

| Round | Date | Baseline | Review branch | Coverage |
|---|---|---|---|---|
| 1 | 2026-12-12 | `559ad0febad421efd916343ebf1b8d59665cdb30` (`main`) | `arena/7e15527b-repo-001` | Whole repository: app, backend, datasets, CI/release, docs |
| 2 | 2026-12-12 | `559ad0f...` (`main`) | `arena/7e15527b-repo-001` | Second pass: access/navigation, session/auth, install path, workflows, live-mirror metadata |
| 3 | 2026-12-13 | `e26d65e` (`main`) | `arena/eb5c6fd4-repo-001` | `app/` only: 85 main Kotlin files (19,395 lines) plus manifest, Gradle, ProGuard and backup rules |

**What this revision changed:** editorial only. The three review rounds were merged into one register, deduplicated, renumbered and rewritten for consistent structure, and re-sorted so that the least severe findings come first and the release-blocking findings come last. No finding, citation, verification result or limitation was added, dropped or re-graded. All sourced line references still describe the revision each round reviewed.

**No product code, workflow or Supabase resource was changed during any round, and no Supabase write was made.** A read-only secrets inventory returned opaque hash-like placeholders only (including for the URL field); they were not used, persisted or inspected.

---

## 1. How to read this document

### 1.1 Ordering

Findings are grouped by severity and presented **from minor upward** — P4 first, P1 last — so that the register builds toward the items that block a release. The index in §2 lists every finding in the same order. Within a severity band, entries are ordered by breadth of user or security impact, not by round.

The two highest-severity confidentiality items are **conditional**: they are blockers only if the dataset is meant to be treated as confidential. Their condition is stated in the finding itself.

### 1.2 Severity key

| Level | Meaning |
|---|---|
| **P1** | Release or security blocker, or broad failure. |
| **P1 (conditional)** | A blocker only if the stated confidentiality or product requirement applies. |
| **P2** | Important user-facing, operational or security issue. |
| **P3** | Lower-impact follow-up; wrong or misleading behavior with a contained blast radius. |
| **P4** | Cosmetic or minor: maintainability, polish, documentation nits. |

### 1.3 Identifier and source conventions

- Every finding has a stable identifier of the form `<severity>.<nn>` (for example `P2.07`). Cross-references elsewhere in this document use those identifiers.
- **Round** records which review produced the finding: 1, 2 or 3 per the table above. Items marked *1 + 3* were identified independently in two rounds and merged here.
- **Evidence** cites `path:line` against the revision that round reviewed. **Impact** states what breaks or degrades. **Recommendation** states the fix; behavioral findings also carry a suggested regression test.
- Archive material in Appendix C is preserved verbatim and is not part of the register's ordering.

### 1.4 Status of the evidence

These rounds are point-in-time reviews, not proof of current deployment state, and a review-tool finding is not an owner decision. Contract requirements recorded in Appendix C describe intended cross-component agreement; they do not demonstrate that the implementation satisfies them. Byte-for-byte parity between the deployed bundle and this checkout was never verified, so all client/backend conclusions describe the reviewed source.

---

## 2. Findings index

**Status (updated 2026-12-15):** **28 of 30 findings are resolved** — P4 (7) in `d3886e2`, P3 (6) in
`31ec332` and `9475609`, P2 (12 of 12) in `4551eb3`, `b2441ff` and `195b8474`, and P1.01 (`6808133`),
P1.02 (`40f917c`) and P1.05 (`539c731`). Each resolved row below names the commit that carries it. Two
remain open: P1.03, and P1.04 (conditional on the confidentiality decision).

| ID | Sev | Round | Area | Finding | Status |
|---|---|---|---|---|---|
| [P4.01](#p401--datasetstoreversionstatuses-re-parses-the-whole-generation-on-every-update-card-expand) | P4 | 3 | Performance | Dataset version statuses re-parse the whole generation on every card expand | **Done** · `d3886e2` |
| [P4.02](#p402--sign-in-form-submits-blank-input-with-no-client-side-validation) | P4 | 3 | UX | Sign-in form submits blank input without client-side validation | **Done** · `d3886e2` |
| [P4.03](#p403--installed-dataset-updates-are-never-applied-in-process) | P4 | 3 | UX | Installed dataset updates are never applied in-process | **Done** · `d3886e2` |
| [P4.04](#p404--broad-r8-keep-of-the-entire-widgets-package) | P4 | 3 | Build | R8 keeps the entire widgets package with all members | **Done** · `d3886e2` |
| [P4.05](#p405--stale-internet-permission-comment) | P4 | 3 | Docs | `INTERNET` permission comment still describes an offline app | **Done** · `d3886e2` |
| [P4.06](#p406--appbutton-loading-spinner-uses-the-enabled-content-color-on-the-disabled-pill) | P4 | 3 | UI polish | Loading spinner uses enabled content color on the disabled pill | **Done** · `d3886e2` |
| [P4.07](#p407--buildgradlekts-comment-documents-the-wrong-override-property-name) | P4 | 3 | Docs | Gradle comment documents the wrong override property name | **Done** · `d3886e2` |
| [P3.01](#p301--auth-working-state-never-exits-after-success-authuistateawaitingapproval-is-unreachable) | P3 | 3 | Auth/UI | `Working` auth state never exits; `AwaitingApproval` is dead | **Done** · `31ec332` |
| [P3.02](#p302--the-30-second-recheck-tick-can-overwrite-a-concurrent-merge-emission) | P3 | 3 | Concurrency | Recheck tick can overwrite a concurrent merge emission | **Done** · `31ec332` |
| [P3.03](#p303--widgetoverlayservice-can-process-start-commands-before-datasnapshot-is-initialized) | P3 | 3 | Android | Overlay service can use `dataSnapshot` before initialization | **Done** · `31ec332` |
| [P3.04](#p304--guide-load-failures-are-silent-no-log-no-diagnostics-record) | P3 | 3 | Diagnostics | Guide load failures are invisible in logs and diagnostics | **Done** · `31ec332` |
| [P3.05](#p305--the-floating-bubble-can-be-dragged-to-the-bottom-half-but-is-only-restored-to-the-top-half) | P3 | 3 | Widget UX | Bubble drag range and restore range disagree | **Done** · `31ec332` |
| [P3.06](#p306--large-hardcoded-english-surface-contradicts-the-localized-string-criterion) | P3 | 3 | Localization | Large hardcoded-English surface blocks any future locale | **Done** · `9475609` |
| [P2.01](#p201--boot-auto-start-checks-approval-before-the-asynchronous-check-can-complete) | P2 | 1 | Android | Boot auto-start races the asynchronous approval check | **Done** · `4551eb3` |
| [P2.02](#p202--locked-settings-tab-is-visible-but-its-destination-is-not-composed) | P2 | 1 | Navigation | Locked Settings tab is visible but never renders Settings | **Done** · `4551eb3` |
| [P2.03](#p203--cold-start-always-discards-the-saved-playstyle) | P2 | 3 | State | Cold start discards the saved playstyle; never re-validated | **Done** · `4551eb3` |
| [P2.04](#p204--dataset-parsing-and-index-construction-run-on-the-main-thread) | P2 | 1 | Performance | Dataset parsing and index construction run on the main thread | **Done** · `4551eb3` |
| [P2.05](#p205--password-field-is-saveable-then-discarded-during-an-unsuccessful-auth-attempt) | P2 | 1 | Privacy/UX | Password is saved in instance state, then lost on a failed attempt | **Done** · `4551eb3` |
| [P2.06](#p206--assetimage-passes-dataset-supplied-absolute-urls-to-coil) | P2 | 3 | Privacy | Dataset-supplied absolute image URLs reach Coil and the network | **Done** · `4551eb3` |
| [P2.07](#p207--dataset-downloads-are-buffered-as-whole-files-and-sets-despite-streaming-claims) | P2 | 1 | Memory | Downloads buffer whole files and sets despite streaming claims | **Done** · `4551eb3` |
| [P2.08](#p208--account-lifecycle-is-incomplete-for-a-general-release) | P2 | 1 | Product | No password recovery or account deletion flow | **Done** · `195b8474` |
| [P2.09](#p209--a-private-dataset-publish-can-succeed-without-authenticated-delivery-or-device-verification) | P2 | 2 | Release gate | A green publish does not prove delivery or device install | **Done** · `4551eb3` |
| [P2.10](#p210--current-app-update-documentation-misstates-private-delivery) | P2 | 1 | Docs | Canonical docs still describe public, account-free delivery | **Done** · `4551eb3` |
| [P2.11](#p211--third-party-action-is-mutable-in-a-destructive-workflow-cleanup-scopes-are-broad) | P2 | 1 | Supply chain | Mutable third-party action in destructive workflows | **Done** · `4551eb3` |
| [P2.12](#p212--rone-attribution-is-intentionally-one-tap-away-from-data-not-beside-it) | P2 | 1 | Licensing | Data credit sits one tap away from the data | **Done** · `b2441ff` |
| [P1.01](#p101--session-restoration-performs-network-io-synchronously-on-the-main-thread) | P1 | 1 | Android | Session restore performs network I/O on the main thread | **Done** · `6808133` |
| [P1.02](#p102--expected_epoch-permits-shell-injection-in-the-secret-bearing-publish-workflow) | P1 | 1 | CI security | `expected_epoch` allows shell injection in a secret-bearing job | **Done** · `40f917c` |
| [P1.03](#p103--test-phase-signup-policy-grants-approval-to-every-new-account) | P1 | 1 | Access control | Test-phase signup auto-approves every new account | **Open** |
| [P1.04](#p104--apk-bundled-datasets-remain-extractable-without-account-approval) | P1 (cond.) | 1 + 3 | Confidentiality | Bundled dataset bytes remain extractable from the APK | **Open** |
| [P1.05](#p105--the-active-workflow-can-republish-the-cleared-dataset-mirror) | P1 (cond.) | 2 | Confidentiality | The active workflow can republish the cleared public mirror | **Done** · `539c731` |

**Counts:** 5 P1 (2 conditional) · 12 P2 · 6 P3 · 7 P4 — 30 findings total; **28 resolved** (all of P2, P3 and P4, plus P1.01, P1.02 and P1.05), **2 open** (P1.03, P1.04).

---

## 3. Review scope and method

Drafnir was installed and used to guide all three rounds. Round 1 applied its guidance across Compose UI/UX, accessibility, Android/Kotlin, security and privacy, storage/networking, data validation, backend authorization, testing, CI/release, documentation, provenance and licensing. Round 2 used the `security-hardening`, `jetpack-compose-ui`, `performance-and-accessibility`, `testing`, `networking-and-offline-data`, `ci-secrets-and-tokens`, `secrets-and-private-data-access` and `private-repo-access` skills. Round 3 ran skill-driven over `app/` alone, with 47 skills indexed and 24 applied as criteria across Compose UI/UX, accessibility, Android/Kotlin, security/privacy, storage/networking, data validation and testing; every candidate was checked against everything already recorded in rounds 1–2 before being listed as new.

**Areas reviewed**

- Compose screens, shell and navigation, access gate, settings and dataset-update UI; data presentation and accessibility labels.
- Android session persistence, access coordinator, runtime initialization, dataset installer/store, repository loading, foreground service and boot receiver.
- Supabase Auth configuration, Edge Function handlers, SQL migrations, RLS and direct grants, Storage bucket/policies, active-generation metadata and object counts.
- Dataset publisher and validator, bundled assets and warnings, workflows and actions, signing/build configuration, and the setup/pipeline/product documentation.
- Round 3 additionally consulted the 56 unit-test files under `app/src/test` for coverage gaps, and re-checked the tracker and mini widgets, Compose semantics and resources.

**Read-only posture.** Supabase checks were read-only and no credential was used in a request or copied into this report or workspace. Account passwords were not retrieved; account observations are aggregate counts only. No live sign-in or dataset download was attempted in rounds 1 and 2, and round 2/3 GitHub inspection was limited to read-only metadata. Live account login, live denial probes and deployment-bundle parity checks remain unperformed.

**Limits shared by every round.** No Java/JDK exists in this environment (`JAVA_HOME` unset, no `java` executable), so the Android Gradle build and unit tests could not run. Round 3's findings are therefore static only. Behavioral findings each name the focused test that would demonstrate them; the playstyle-restore and stuck-`Working` defects are currently masked by their own tests.

---

## 4. Verification performed

### 4.1 Passed

| Check | Result |
|---|---|
| Python dataset/tooling suite | **533 tests passed** |
| Edge Function suite (Node) | **52 tests passed** |
| Ruff | all checks passed |
| Asset validation (`scripts/validate_assets.py`) | passed with **9 warnings** (see O.4) |
| Focused offline Python tests, round 2 | `test_private_dataset_live` (31), `test_sync_cdn_assets` (14) |
| `git diff --check` | passed |
| Round 1/2 GitHub metadata | workflow active; mirror current-head deletion confirmed; latest `main` run `48989966821` did not republish data |

### 4.2 Not completed

- **Android Gradle tests, lint and debug APK build** (`:app:testDebugUnitTest :app:lintDebug :app:assembleDebug`) never started — no Java/JDK. Compose integration behavior, Android thread-policy behavior and APK contents are therefore **not** build-verified here.
- No live Supabase sign-in, live file transfer, boot/reboot test, low-memory install test, accessibility-service audit or Play/release validation was run.
- Deployed function byte-for-byte parity with this checkout remains unverified, in all rounds.
- Round 2's PR run `48997135404` did not start `python-tests` because of failed payments/spending-limit restrictions, and `ci` was skipped: an infrastructure block, not a test failure.

---

## 5. Findings

### 5.1 P4 — Minor and cosmetic

> **All seven are resolved** in `d3886e2`. Each finding carries a **Status.** line stating what
> changed, what evidence it rests on, and what could not be verified here; the original
> evidence is preserved, with corrections noted inline.

#### P4.01 — `DatasetStore.versionStatuses()` re-parses the whole generation on every update-card expand

**Severity:** P4 · **Round:** 3 · **Area:** performance

**Evidence.** `ui/model/DatasetStore.kt:104-126` reads each of the nine primary dataset files in full and then reads and parses every sidecar just to extract `updated`. It is triggered from `components/DatasetUpdateCard.kt:76` on every expansion of the update card.

**Impact.** Roughly the entire ~2 MB generation is re-read and re-parsed per expand, and the cost grows with the generation. This runs on `Dispatchers.IO`, so it is waste rather than jank.

**Recommendation.** Read only the date key (streaming scan), or cache the parsed `updated` value per path behind a file-mtime guard.

**Status.** Resolved in `d3886e2`. Each row is cached per primary path behind a source stamp — the installed override's mtime/length, or a constant for the immutable APK asset — so a replaced generation misses and a bundled file is parsed once per process. **Evidence corrected while fixing:** only the nine primary files are read here; the sidecars are never opened by this function, so "reads and parses every sidecar" and "roughly the entire ~2 MB generation" overstated it. The waste was real (a catalogue-sized parse per group per expand); the size was not.

#### P4.02 — Sign-in form submits blank input with no client-side validation

**Severity:** P4 · **Round:** 3 · **Area:** UX

**Evidence.** `ui/screens/AccessGateScreen.kt:171-215` passes raw `email` and `password` to `onSignIn`/`onSignUp`, and the submit button is never disabled for empty fields. Pre-check messages exist (`ui/model/access/DatasetSessionManager.kt:77`, `:96`), so an empty form produces an error card rather than bad request handling. Distinct from P2.05, which concerns saving the password rather than validating it.

**Impact.** A blank submit reaches the network layer and returns an error card, so the user spends a round trip learning what the form could have rejected locally.

**Recommendation.** Disable submit until `email.isNotBlank() && password.length >= 6` (mirroring the existing regex), or validate inline before dispatch.

**Status.** Resolved in `d3886e2`. `validCredentials()` became a top-level `internal` function shared by `DatasetSessionManager` (its pre-check) and `SignInCard` (a new `enabled` state), so the greyed-out button and the manager cannot disagree about what is submittable; sign-up is disabled on the same predicate. `AccessGateTest.aBlankFormCannotBeSubmitted` pins blank → disabled, address only → disabled, pair → enabled. Not compiled in the reviewing environment: the `ci` job's `testDebugUnitTest` is the proof.

#### P4.03 — Installed dataset updates are never applied in-process

**Severity:** P4 · **Round:** 3 · **Area:** UX

**Evidence.** `DatasetUpdateCard` reports an installed generation and instructs the user to force-stop to apply it. `GameDataRepository.load()` early-returns once loaded, and nothing reloads the repository after `PrivateDatasetInstaller.update()` succeeds during a session.

**Impact.** Disclosed in the UI rather than hidden, but the app downloads, validates and commits a new generation and then keeps rendering the old one until process death.

**Recommendation.** Make the choice deliberate: reload on the next approval emission, or expose an explicit "restart to apply" action instead of a force-stop instruction.

**Status.** Resolved in `d3886e2`, taking the second option with the first's mechanism. `GameDataRepository.invalidate()` exists because `load()` publishes once and then early-returns; the card now offers **Apply now**, which invalidates the snapshot and recreates the hosting Activity, and the success copy no longer instructs a force-stop. A running `WidgetOverlayService` keeps its own snapshot until it restarts — the copy says that instead of implying the overlay follows immediately.

#### P4.04 — Broad R8 keep of the entire widgets package

**Severity:** P4 · **Round:** 3 · **Area:** build and hardening

**Evidence.** `app/proguard-rules.pro:8` contains `-keep class com.mlbb.plus.ui.widgets.** { *; }` — all classes, all members. `JetOverlay` and `OverlayLifecycleOwner` are instantiated statically from `WidgetOverlayService`, which is itself kept (`:5`), so R8 would trace them; the navigation `@Serializable` keeps are appropriately targeted.

**Impact.** Renaming and member shrinking are forfeited across the overlay package (artifact size and reverse-engineering surface), against the narrow-keeps criterion.

**Recommendation.** Verify with an R8 run (not possible in this environment), narrow the rule to classes actually created reflectively if any exist, and keep the comment honest about why each keep is present.

**Status.** Resolved in `d3886e2` by removing the rule rather than narrowing it, because there is nothing reflective to narrow it to: `ui/widgets` contains no `Class.forName`, no `Parcelable` and no `@Serializable`, and both entry points are invoked statically from the kept `WidgetOverlayService`, so R8 traces them from that root. The comment now records that argument and names the release build as its proof. **Unverified here:** no Android SDK, so no R8 run — a release build is the first evidence available, and a crash when the overlay starts would be the symptom if the tracing argument is wrong.

#### P4.05 — Stale `INTERNET` permission comment

**Severity:** P4 · **Round:** 3 · **Area:** documentation in code

**Evidence.** `AndroidManifest.xml:11-12` reads "Optional user-triggered refresh for the bundled JSON datasets. Core app use stays offline." Since private delivery, every launch requires network access: session restore, access check, approval recheck and updater.

**Impact.** No runtime effect, but the comment tells maintainers the app works offline when every launch now depends on the network.

**Recommendation.** State that networking is required on every launch, consistent with P2.10 and the other stale-documentation items.

**Status.** Resolved in `d3886e2`. The comment now states the truth since private delivery: session restore, the approval check and its periodic recheck all authenticate over HTTPS on every launch, and the bundled datasets are a fallback rather than an offline mode.

#### P4.06 — `AppButton` loading spinner uses the enabled content color on the disabled pill

**Severity:** P4 · **Round:** 3 · **Area:** UI polish

**Evidence.** `components/AppComponents.kt:98-113` applies the gold gradient only when `enabled && !loading`; otherwise Material 3's default disabled container paints. The loading spinner, however, is hardcoded `color = MaterialTheme.colorScheme.onPrimary` — the enabled content color — instead of the disabled content color.

**Impact.** Spinner and text contrast on the grey disabled pill is off-token, worst in light theme. Cosmetic.

**Status.** Resolved in `d3886e2`. The spinner reads `LocalContentColor.current`, which Material 3 already sets per button state, instead of hardcoding `onPrimary` — so it matches the label whenever the pill is grey, including while loading.

#### P4.07 — `build.gradle.kts` comment documents the wrong override property name

**Severity:** P4 · **Round:** 3 · **Area:** documentation in code

**Evidence.** `app/build.gradle.kts:175` suggests overriding with `-PdatsetApiBase=...` (missing an "a"); the property actually read at `:176` is `datasetApiBase`.

**Impact.** Anyone who copies the comment sets a property nothing reads, so the intended endpoint override silently does nothing.

**Recommendation.** Fix the comment typo.

**Status.** Resolved in `d3886e2`.


### 5.2 P3 — Lower-impact follow-ups

> **All six are addressed** in `31ec332` (P3.01–P3.05) and `9475609` (P3.06). Each finding carries a
> **Status.** line saying what changed, what proves it, and — for P3.06 — what is deliberately left
> and how it is kept from growing.

#### P3.01 — Auth `Working` state never exits after success; `AuthUiState.AwaitingApproval` is unreachable

**Severity:** P3 · **Round:** 3 · **Area:** auth UI state machine

**Evidence.** `ui/model/access/DatasetSessionManager.kt:80`, `:99` and `:177` set `AuthUiState.Working` (sign-in, sign-up, and `adopt()` during `restore()`). The only other writers are failures (`Error` at `:77`, `:85-89`, `:96`, `:104-108`) and sign-out (`SignedOut` at `:60`, `:118`, `:186`); on the success path nothing ever replaces `Working`. `ui/model/access/DatasetRuntime.kt:73-81` maps it to `authWorking`, and `ui/screens/AccessGateScreen.kt:104-112` renders the "Contacting the server…" spinner card whenever `authWorking` is true (`:101` also hides the sign-in form). `DatasetSessionManager.kt:18` declares `data object AwaitingApproval : AuthUiState`, which is referenced nowhere in `app/src` — the state evidently meant for "signed in, waiting for the approval answer" is dead. No test drives `DatasetSessionManager` (grep of `app/src/test` is empty); `AccessGatingTest` passes `authWorking` as an explicit literal.

**Impact.** After any successful auth operation, `authWorking` stays true for the life of the process unless an error or sign-out occurs. Whenever the approval answer is `DENIED` or `UNAVAILABLE` (revoked account, offline), the locked screen shows a permanent spinner beside the denial or unavailable card and keeps the sign-in form hidden. Retry and Sign out remain usable, so this misleads rather than blocks.

**Recommendation.** Set a terminal non-working state when the post-success check completes (`AwaitingApproval` while it is in flight), and add a test asserting `authWorking == false` after a successful sign-in and check for the Approved, Denied and Unavailable outcomes.

**Status.** Resolved in `31ec332`. `adopt()` now parks the session in the `AuthUiState.AwaitingApproval` state that already existed for exactly this, and the merge decides what "waiting" means: a request in flight, or an unanswered check. `AuthUiState.Working` is only ever set while a sign-in or sign-up call is running, so an `Approved`, `Denied` or `Unavailable` answer ends the spinner. `mergeAccessUiState` takes the `AuthUiState` whole rather than a pre-digested boolean and message, because answering "is the app waiting on the server?" at each call site is how the two answers drifted. `AccessGatingTest.theSpinnerEndsWhenTheApprovalAnswerLands` pins all three answers ending the wait, and pins that an in-flight request and an unanswered check still count as waiting.

#### P3.02 — The 30-second recheck tick can overwrite a concurrent merge emission

**Severity:** P3 · **Round:** 3 · **Area:** concurrency

**Evidence.** `DatasetRuntime.kt` runs two coroutines concurrently on `Dispatchers.Default`: the `combine(coordinator.state, session.authState)` collector (`:73-81`), which writes the fully merged value, and the freshness tick (`:86-92`, every `RECHECK_INTERVAL_MILLIS = 30_000`, `DatasetAccessCoordinator.kt:48`), which executes `val current = uiAccess.value; uiAccess.value = current.copy(phase = phaseOfAccess(coordinator.snapshot()))`. If the tick reads `current` before a merge write and writes after it, the merged `authWorking` and `authMessage` revert to pre-merge values. The phase re-derives on the next tick, but `authWorking` and `authMessage` only heal on the next coordinator or auth emission — which, in the stuck-`Working` case above, never comes.

**Impact.** A rare interleaving (a microsecond read→write window) that can keep the sign-in card hidden, or the spinner wrongly shown, until an unrelated access emission. Fixing P3.01 shrinks the blast radius to a single tick.

**Recommendation.** Derive the tick from the same merge function (re-run `mergeAccessUiState` with the current coordinator snapshot and auth state) instead of `copy(phase = …)`, or serialize both writers on one dispatcher.

**Status.** Resolved in `31ec332` by the first recommendation, with the second's effect: there is now one writer. The freshness cadence feeds a third source into the same `combine` and the collector recomputes `mergeAccessUiState(coordinator.snapshot(), session.userId != null, session.authState.value)` on every emission, so a tick can no longer write a value derived from a stale read — it re-derives the whole state from the sources instead of patching one field of whatever it last saw.

#### P3.03 — `WidgetOverlayService` can process start commands before `dataSnapshot` is initialized

**Severity:** P3 · **Round:** 3 · **Area:** Android service lifecycle

**Evidence.** `ui/WidgetOverlayService.kt:42` declares `private lateinit var dataSnapshot`. `onCreate` returns early with `stopSelf()` when `!runtime.isApprovedNow()` (`:76-80`), before the assignment at `:86`. `onStartCommand` re-checks approval independently (`:104-107`), and `stopSelf()` during `onCreate` does not cancel the already-queued start request; if the background recheck flips approval to current between the two checks, `onStartCommand` proceeds to `dataSnapshot.guides` (`:115`, `:132`) and throws `UninitializedPropertyAccessException`.

**Impact.** A narrow window (framework dispatch gap versus a recheck completing on another thread), but the crash path is real and the overlay fails to start until a later attempt. Distinct from the boot-receiver race in P2.01, which concerns the receiver returning before any answer exists.

**Recommendation.** Assign `dataSnapshot` unconditionally (it is just `repository.snapshot`, safe when locked), or guard `onStartCommand` with `::dataSnapshot.isInitialized` and stop-and-return otherwise. Add a test that drives onCreate-not-approved → onStartCommand-approved.

**Status.** Resolved in `31ec332` by assigning unconditionally rather than guarding. `bindSnapshot()` binds the shared repository's snapshot before the approval gate in `onCreate` and is the only assignment, so `onStartCommand` can never read the field uninitialized even when the framework dispatches a start after `onCreate` called `stopSelf()`. Loading while locked is safe: the repository holds asset data, which is not protected data.

#### P3.04 — Guide load failures are silent: no log, no diagnostics record

**Severity:** P3 · **Round:** 3 · **Area:** diagnostics

**Evidence.** `ui/model/Guides.kt:204-393` — `GuideLoader.load` wraps the whole parse in `runCatching { … }.getOrNull()` (`:393`) with no `onFailure`, no `Log` call and no `DatasetDiagnosticsCollector` record, unlike `JsonLoader`, which logs and records (`JsonLoader.kt:508`, `:731`).

**Impact.** A corrupt `guides/<role>/meta.json` silently drops the whole role guide. The Home missing-guide card appears, but the Settings diagnostics card never explains why and logcat stays empty — exactly the invisibility the diagnostics feature was built to remove.

**Recommendation.** Route failures into `Log.e` and `diagnostics.recordFileFailure("guides/<role>/…", …)` the way `JsonLoader` does, threading the collector through `GuideLoader.loadAll`.

**Status.** Resolved in `31ec332`. `GuideLoader.load` ends in `.onFailure { … }` that logs `Log.e("GameData", "guides/<role> parse failed")` and records `diagnostics.recordFileFailure("guides/<role>", …)`, and `loadAll` takes the load's collector (defaulting to `DISCARD`) and threads it through, matching how `JsonLoader` reports. `loadAll` became `internal` because the collector type is — that was the one compile error the first CI run caught.

#### P3.05 — The floating bubble can be dragged to the bottom half but is only restored to the top half

**Severity:** P3 · **Round:** 3 · **Area:** widget UX

**Evidence.** The drag (`ui/widgets/JetOverlay.kt:304`, `moveWindow`) clamps `params.x` only for the expanded card; `params.y` has no clamp, so the bubble can be dropped anywhere, and `:288-292` persists that full position (`ScreenProfiles.kt:79` documents the y fraction as running from 0 to 1). Restore clamps instead: `clampedOffset` (`:85-86`) applies `y.coerceIn(0, screenHeightPx / 2)` on every `show()` (`:492`) and on rotation (`:495-496`).

**Impact.** A bubble dragged to the bottom jumps to the vertical middle after every overlay restart, service restart, or rotation into an orientation with a saved spot — contradicting both the save semantics and the overview's promise that the bubble "drags anywhere, docks to remembered positions per orientation" (`support/docs/main/overview.md:57`).

**Recommendation.** Either clamp the drag to the range the restore enforces, or restore with `0..height - bubbleHeight`. Document the chosen range in `ScreenProfiles` and add a save→restore round-trip test.

**Status.** Resolved in `31ec332` by making the drag the authority. `dragYRange(screenHeightPx, viewHeightPx)` is the band a drag may leave the window in (anywhere it still fits), the drag clamps `params.y` to it, and `clampedOffset` restores across the whole screen instead of the top half — so a position that could be saved is a position that comes back. `ScreenProfiles.bubbleFractionY`'s `0..1` documentation now matches the code. `FloatingGuideTest.aBubbleSavedInTheBottomHalfRestoresWhereItWasLeft` and `.aDragStopsWhereTheWindowStillFits` pin the round trip.

#### P3.06 — Large hardcoded-English surface contradicts the localized-string criterion

**Severity:** P3 · **Round:** 3 · **Area:** localization

**Evidence.** 166 `R.string.` call sites coexist with at least 30 single-line `text = "` literals plus many hardcoded labels and content descriptions — for example `SecuritySection.kt` ("SECURITY & INTEGRITY", "Checking…", "Run checks again", the `signalLabel`/`signerLine` verdict strings), `PatchNotesScreen.kt` (`PatchTab` labels, "Highlights", "HERO CHANGES (…)", "Testing Only"), `KnowledgeBaseScreen.kt` ("Knowledge Base", "Tap Back for all topics", "Topic X of Y"), `ItemsScreen.kt` (`ItemSort` labels), `Guides.kt:386` (`buffsLabel` "Blessings"/"Retribution"), the `DatasetUpdateCard`/`SettingsSections`/`HomeSections`/`HeroesScreen` chips, sorts and filters, and auth error strings held as literals in `DatasetSessionManager.kt:77-108`. Only `res/values/strings.xml` exists (no other locale; `values-night` holds themes only), so nothing is currently untranslated — but any future locale cannot cover this surface, and two copy systems must be maintained.

**Impact.** The app is only partially localized against the review criterion "no hardcoded user-visible strings". A future locale would silently miss Settings/Home/AccessGate/Heroes chrome, patch and knowledge-base copy, and accessibility descriptions.

**Recommendation.** Decide one strategy: document English-only, or migrate user-visible literals to `strings.xml`, starting with the Settings/Home/AccessGate/Heroes chrome and all `contentDescription`s, and move auth copy out of `DatasetSessionManager`.

**Status.** Resolved in `9475609` by choosing the migration strategy, in the order the finding ranked it. Auth copy left the model entirely: `DatasetSessionManager` reports an `AuthFailure` whose variants carry resource ids, and the merged state carries the id the screen resolves. The integrity verdicts, signals and signer lines became resources (`signalLabel`/`signerLine` are now `signalLabelRes`/`signerLineRes`). The sort, layout and tab enums carry `@StringRes` ids like the `AppTab` precedent. Every `contentDescription` is a resource, and so is the chrome that carries a value — top-bar subtitles, Home's role/patch badges, guide TYPES/STEPS, the knowledge-base topic counter, "Apply now", and the hero/item/build counts, which are now `<plurals>` instead of a suffix glued onto a noun. **What is deliberately left:** section headings in Hero/Item detail, Patch notes and Settings, the knowledge-base articles (content seeded in Kotlin, not chrome), and the rank/delta/separator strings in the Academy and explorer rows. `scripts/tests/test_ui_strings.py` holds that line: the hardcoded-literal count may fall but not rise (**83** today), every `R.string`/`R.plurals` a Kotlin file names must exist in `strings.xml`, and no resource name may be declared twice. **Not proven here:** no Android SDK in this environment, so the `ci` job's `testDebugUnitTest` and `lintDebug` are the evidence for the Kotlin side.

### 5.3 P2 — Important

#### P2.01 — Boot auto-start checks approval before the asynchronous check can complete

**Severity:** P2 · **Round:** 1 · **Area:** Android boot path

**Evidence.** On boot, `ui/WidgetBootReceiver.kt:25-40` calls `DatasetRuntime.get(...).isApprovedNow()` and returns immediately if false. A newly initialized coordinator starts locked; restoring a saved session starts an asynchronous access check in the runtime's background scope (`DatasetRuntime.kt:68-89`, `107-108`; `DatasetSessionManager.kt:163-180`). The receiver neither waits for nor observes that answer before returning.

**Impact.** After a reboot or process death the receiver normally sees `Checking` rather than a fresh approval and exits, so the configured "Auto start from background" behavior is unreliable. At best this is a race against network completion: the service never gets the chance to perform its own recheck, because the receiver exits first.

**Recommendation.** Rework boot startup so a bounded asynchronous restore and check can complete before the launch decision (a platform-appropriate worker or service handoff), then start the overlay only after a fresh approval. Otherwise remove the setting or stop promising a reboot guarantee. Add a cold-process boot test.

**Status.** Resolved in `4551eb3`. The receiver no longer asks once and gives up: `awaitApprovalDecision` suspends on the access flow for at most `BOOT_APPROVAL_TIMEOUT_MILLIS` (8 s) and the broadcast is held with `goAsync()`, so the overlay starts only on an `APPROVED` phase that arrived inside the window. A timeout, a denial, an outage and a missing answer are all the locked decision. `BootApprovalWaitTest` pins those five outcomes on `runTest`'s virtual clock, which is how the timeout is asserted without spending eight real seconds. **Not verified here:** no device reboot; the receiver path itself is only exercised by unit tests, and a broadcast window that Android shortens would show up as a skip rather than a failure.

#### P2.02 — Locked Settings tab is visible but its destination is not composed

**Severity:** P2 · **Round:** 1 · **Area:** navigation and access gate

**Evidence.** The shell intentionally offers Home and Settings while locked (`ui/navigation/AppShell.kt:53-58`; `ui/navigation/AccessGate.kt:18-28`), and `ui/screens/SettingsScreen.kt:67-73` documents a reduced locked view. However, `AppRoot` replaces the entire `AppNavHost` with `AccessGate` whenever access is not approved (`ui/AppRoot.kt:221-257`), so selecting Settings cannot display `SettingsScreen`.

There is also a latent fail-open default inside the Settings component: `DatasetUpdateCard()` renders unconditionally (`SettingsScreen.kt:370-372`), and `access == null || access.permitsProtectedContent` exposes data files when `access` is null (`:409-413`), despite the KDoc saying null means the reduced view. The current root lock branch prevents this component from being reached while locked, so this is **not a currently reachable dataset leak** — but it must be corrected if the promised reduced Settings route is restored.

**Impact.** The user sees a Settings tab that does not open Settings while signed out, denied or unavailable. Non-dataset controls, support and troubleshooting that are meant to remain available are inaccessible in that state.

**Recommendation.** Keep the safe Home/Settings routes composed while locked and gate dataset sections, diagnostics and the updater behind an explicit approved state (fail closed on null). Add an integration Compose test that taps Settings while signed out, denied and unavailable.

> **Note — dead per-destination safety layer (same root cause, not a separate finding).** Confirmed consequences of the root gate (`AppRoot.kt:226-239`): `AppNavHost.kt:80-88` computes `canShowDataset` and builds a `LockedDestinationSlot`, and every protected destination wraps content in `Protected(canShowDataset, locked)` — but `AppNavHost` only composes when `canShowDataset` is already true, so the value is a constant `true` inside and the `Protected`/`LockedDestination` machinery (including its KDoc "restored back stacks and deep links land here too", `AccessGateScreen.kt:221-224`) can never fire in production. `HomeScreen.kt:62` declares `hasDatasetAccess: Boolean = true` and never reads it (single occurrence in main; no test references it either). There is no security hole — the shell gate is strictly stronger — but comments claim a per-destination enforcement (the contract §8.3 wording at `AppNavHost.kt:77-79`) that cannot occur, and the dead layer will confuse the fix above: once Home/Settings stay composed while locked, this layer must either become real or be deleted deliberately.

**Status.** Resolved in `4551eb3` by composing the graph unconditionally rather than by hiding the tab. `AppRoot` no longer swaps `AppNavHost` for the gate; Home renders `AccessGate` → loading → `HomeScreen`, and every protected destination renders the lock screen, so the shell's `canShowProtectedTabs` promise is enforced for real. Settings gates its dataset-facing cards on an *explicit* approval — `datasetVisible = access != null && access.permitsProtectedContent` — which also fixes the old `access == null` → approved default: a missing state now fails closed and the updater, the per-file versions and the diagnostics toggle stay hidden. The unused `HomeScreen(hasDatasetAccess)` parameter is deleted rather than left claiming a lock it never rendered. `SettingsLockedAccessTest` covers signed out, checking, denied, unavailable and null, and asserts the support cards survive.

#### P2.03 — Cold start always discards the saved playstyle

**Severity:** P2 · **Round:** 3 · **Area:** state restoration

**Evidence.** `MainActivity.kt:66` calls `appViewModel.loadPreferences(this)` inside `onCreate`, before the dataset is loaded — the approval collector that runs `gameDataRepository.load()` only fires on a later `Approved` emission, and a cold start always begins in `Checking`. `AppViewModel.kt:105-108` then computes `validTypes = RoleTypes.typesFor(validRole, currentGuides())` against an empty guide map, so `validType = savedType.takeIf { it in validTypes } ?: validTypes.firstOrNull().orEmpty()` evaluates to `""`: the saved `last_role_type` is dropped from state on every cold start (the preference file itself is not overwritten). `refreshDataState()` (`AppViewModel.kt:152-155`) applies only the data summary and never re-validates `selectedRoleType`; `AppRoot.kt:115-116` also calls `loadPreferences`, but it early-returns on `preferencesLoaded` (`AppViewModel.kt:100`), which `MainActivity` already set. Nothing else calls the re-validating `selectRole`/`selectRoleType` until the user touches a dropdown or chip.

Tests mask the ordering: `AppStateAndNavigationTest.kt:92-113` constructs the view model with a provider whose `currentGuides()` already returns fixture guides before `loadPreferences` runs, and no test asserts `selectedRoleType` after a late guide load.

**Impact.** Until the user re-picks a playstyle, every cold start shows the blank sentinel (`—`) in Home's Playstyle dropdown instead of the remembered archetype. The briefing falls back to `guide.types.firstOrNull()`, so the user sees a different archetype's win conditions and picks than the one they chose; auto-start and the Launch Widget pass `roleType=""`, which `WidgetOverlayService.kt:113-117` resolves to the first archetype — the overlay can open a different playstyle than the saved one. This contradicts the documented behavior "last position/playstyle remembered" (`support/docs/temp/history.md:16`).

**Recommendation.** Re-run validation when data becomes ready (for example in `refreshDataState()`, or an `AppRoot` effect keyed on `isDataReady && preferencesLoaded`), or invoke `loadPreferences` after the first successful load. Add a regression test using a provider that returns `emptyMap()` first and guides only after a later load.

**Status.** Resolved in `4551eb3`. `loadPreferences` keeps a saved archetype it cannot validate yet (`unvalidatedSavedRoleType`) instead of overwriting it with `""`, and `refreshDataState()` — which the activity calls on the first approved emission, right after the load — re-validates the selection: valid current value, then the remembered one, then the role's first archetype. Two tests in `AppStateAndNavigationTest` cover the cold start that keeps the saved value and the generation that no longer carries it. **Not verified here:** the ordering against a real first emission from `DatasetRuntime`; the tests drive the ViewModel directly.

#### P2.04 — Dataset parsing and index construction run on the main thread

**Severity:** P2 · **Round:** 1 · **Area:** performance

**Evidence.** `MainActivity`'s default `lifecycleScope.launch` collector calls `gameDataRepository.load()` directly after approval (`ui/MainActivity.kt:55-63`). The repository synchronously reads and parses datasets and builds several indexes (`ui/model/GameDataRepository.kt:52-99`). The foreground service also calls `repository.load(this)` from `onCreate` (`ui/WidgetOverlayService.kt:82-86`).

**Impact.** The first approved frame and a cold overlay start can synchronously read and parse the whole JSON set on the UI or service main thread. The current data set is small, but the work grows with records and files and can cause launch or frame jank.

**Recommendation.** Move repository loading and indexing to an injected IO dispatcher, then publish the immutable snapshot back to the main state owner. Measure cold-start and overlay-start time on a low-end device.

**Status.** Resolved in `4551eb3`. `GameDataRepository.loadOffMainThread` runs the parse on `Dispatchers.IO` and the activity's collector uses it; the widget service, which loaded inline in `onCreate`, now loads in a coroutine and publishes the snapshot through a `MutableStateFlow` that the Compose content collects — so an overlay that opens before the load lands re-renders with the guides instead of keeping an empty snapshot, and the role-type fix-up runs when the snapshot arrives. **Evidence:** the parse is no longer reachable from either main-thread path; there is no frame-time measurement in this environment, so the claim is structural, and `ci` is the compile/test gate.

#### P2.05 — Password field is saveable, then discarded during an unsuccessful auth attempt

**Severity:** P2 · **Round:** 1 · **Area:** privacy and UX

**Evidence.** `SignInCard` stores both email and password with `rememberSaveable` (`ui/screens/AccessGateScreen.kt:172-175`). When `authWorking` becomes true, `AccessGate` removes the card from composition (`:99-104`); on error it is recreated. The password field is submitted directly from that saved state (`:194-215`).

**Impact.** A password can be placed in Android saved-instance state for configuration or process restoration, even though the encrypted session store deliberately documents that it never persists a password. Conversely, once a request starts the form is unmounted, so a failed sign-in or sign-up can return with empty fields and force re-entry. This is a privacy and UX inconsistency, not evidence that the password reaches the app's regular backup.

**Recommendation.** Do not save the password with `rememberSaveable`. Keep the form mounted but disabled while the request runs, preserve only the email if desired, and clear the password deliberately after success or on leaving the gate.

**Status.** Resolved in `4551eb3`. The password is plain `remember` again — saved instance state is exactly what the store promises never to hold — and `SignInCard` stays mounted while `authWorking`, with `canSubmit` requiring `!working` and the fields and buttons disabled in place, so a failed attempt no longer returns to two empty fields. `AccessGateTest.theSignInFormStaysMountedAndDisabledWhileARequestRuns` asserts the card, the submit button and both fields remain present and disabled during a request.

#### P2.06 — `AssetImage` passes dataset-supplied absolute URLs to Coil

**Severity:** P2 · **Round:** 3 · **Area:** privacy and network egress

**Evidence.** `ui/screens/AssetImage.kt:29-38` — `assetModel()` explicitly returns any `http://`, `https://`, `file://` or `content://` string unchanged; only other strings become `file:///android_asset/…`. `HeroImage` (`:76`) and `ItemImage` (`:97`) feed it `hero.image` and `item.image` raw, and those fields are parsed without any scheme or host validation (`JsonLoader.kt:421-422`, `:559`). `DatasetStore.validate` checks versions, dates, id parity and cross-references but never inspects `image` or `portrait` values, and no test pins scheme handling. This contradicts the consolidated contract §8.4, which states the opposite: *"`AssetImage` is restricted to bundled-relative or app-private file models (§11) so a dataset string cannot reach an arbitrary scheme/host."*

**Impact.** A downloaded generation (or a future producer bug) carrying `"image": "https://tracker.example/x.png"` makes every render of that record issue a network request from the client — leaking usage and IP to a dataset-chosen host and breaking the offline, no-beacon posture — while `file://` or `content://` values read arbitrary local URIs into the UI. Today's bundled assets contain only relative paths and `scripts/datasets/build_image_assets.py` validates `https` hosts at build time, so this is an absent client-side control rather than an observed live defect.

**Recommendation.** Enforce the contract in `assetModel()` — allow only bundled-relative paths for dataset-supplied fields, or an explicit host allowlist if remote images are intended — and add a unit test pinning rejected schemes. Alternatively, amend §8.4/§11 and the contract record to describe the actual pass-through.

**Status.** Resolved in `4551eb3`. `assetModel()` accepts only bundled-relative paths: a value containing `://`, a protocol-relative `//`, a `data:` prefix or a `..` hop falls back to the record's own bundled default, so a downloaded generation cannot point a portrait at a host of its choosing. `AssetImageModelTest` covers `https`, `http`, `file`, `content`, `data`, protocol-relative and traversal values, plus the relative value that must still resolve. The fallback shows the bundled image rather than nothing, which is deliberate: a broken record should degrade, not blank the row.

#### P2.07 — Dataset downloads are buffered as whole files and sets despite streaming claims

**Severity:** P2 · **Round:** 1 · **Area:** memory and streaming

**Evidence.** `PrivateDatasetInstaller` creates a staging directory but never writes file responses into it. Instead it collects each verified file into a `ByteArray`, retains the complete set in a `LinkedHashMap`, then passes it to `DatasetStore.installGeneration()` (`ui/model/access/PrivateDatasetInstaller.kt:67-94`, `104-124`). The store then holds parsed `JSONObject`s while writing another staging copy (`ui/model/DatasetStore.kt:143-167`). The contract permits up to 128 MiB aggregate (`PrivateDatasetContract.kt:21-27`, `141-155`). On the server, `_shared/backend.ts:getObject()` retains incoming chunks and assembles a second full `Uint8Array` before the response is wrapped as a `Blob` (`supabase/functions/_shared/backend.ts:312-372`, `455-463`). This is not the end-to-end streaming the contract's §6.2 describes (`archive private-dataset-contract`, §6.2).

**Impact.** Current generation size is about 2.07 MB, so this is not an observed current-memory failure. But the accepted contract ceiling is 128 MiB, and client-side byte arrays, copies, parsed objects and staged files can multiply peak memory on low-RAM Android devices; the Edge Function also buffers each object up to its 8 MiB per-file limit.

**Recommendation.** Stream each file to a bounded app-private staging file while hashing, validate from staged files, and avoid duplicating the whole generation in memory. On the server, hash and size-check incrementally and stream only after verification, or tighten the documented and accepted limits to measured safe bounds.

**Status.** Resolved in `4551eb3` for the app, partially for the edge function. The installer writes each response straight into a staging file while hashing it (one 64 KiB block of heap per transfer), the staged directory is validated in place and *renamed* into its generation slot, and the old byte-map entry point stages once and delegates, so there is one install path instead of three copies of the payload. On the serving side `getObject` fills one buffer that grows in place instead of keeping every chunk and copying into a second array. **What is still true:** the edge function must materialize a file's bytes, because it re-hashes them against the manifest row before sending; that peak is what the contract's 8 MiB per-file and 128 MiB aggregate limits bound, and removing it would mean either streaming without that re-hash or lowering the aggregate ceiling — an edge-runtime decision, not a client change. **Verified:** `node --experimental-strip-types --check` on both files, a standalone script reproducing the buffer growth (multi-step, exact limit, over limit, empty), and CI for the Kotlin.

#### P2.08 — Account lifecycle is incomplete for a general release

**Severity:** P2 · **Round:** 1 · **Area:** product and support

**Evidence.** The app exposes sign-up, sign-in, refresh and sign-out only (`ui/model/access/DatasetAuthClient.kt:30-35`; `AccessGateScreen.kt:172-216`). No password-recovery/reset or account-deletion flow was found. The private delivery plan itself lists signup, email verification, reset, logout, refresh and account recovery as flows to define (`support/docs/temp/todo.md#archive-private-dataset-delivery-plan`, line 76 of the original plan).

**Impact.** A user who loses a password has no in-app recovery route, and there is no account deletion path. That is acceptable only as an explicitly limited test phase, not as a complete consumer account system. The test Auth configuration's localhost site URL and empty redirect allow-list also need production values before email-link recovery can exist.

**Recommendation.** Before opening account creation broadly, specify and implement password recovery, email verification, account deletion and support/reporting flows, and test their redirect, token and revocation behavior end to end.

**Status.** Resolved in `195b8474`, with email delivery left for the owner to observe. The decision was made rather than deferred: recovery, confirmation, deletion and support exist, and each is bounded by what the app can actually prove.

*Deletion* is the half that needs a server, because only the Auth admin API can remove a user. `supabase/functions/account/index.ts` verifies the caller's own token (`GET /auth/v1/user` with the caller's header) and then calls `DELETE /auth/v1/admin/users/{id}` for that id only; the service key never leaves the function, no id appears in the request for a caller to substitute, and a `404` (already gone) answers `200 deleted` so a retry after a dropped response is not a dead end. Deleting the auth user cascades to `dataset_access_approvals` and `dataset_access_test_phase`, so no approval outlives the account. On the device the order is server → erase → sign-out: `DatasetSessionManager.deleteAccount` runs `PrivateDatasetEraser` only after the confirmed deletion, and the Settings card's failure copy says plainly that nothing was removed. The function is deployed (`account`, `verify_jwt`
`true`, ACTIVE) and covered by nine Deno handler tests over the workspace.

*Recovery* is implemented end to end and its copy is deliberately weaker than "sent": `POST /auth/v1/recover` is answered identically for known and unknown addresses, the gate reports that the request was accepted, and no screen claims an email arrived or that an account exists. `mlbbplus://auth/reset` is in the manifest (`singleTop`, `onNewIntent`) and in the project's `site_url`/`uri_allow_list`; the link's tokens arrive in a URI fragment, which platform routing never sees, so `MainActivity` reads the raw intent data, `RecoveryLinks.parse` decides what it is (ten JVM tests: scheme/host/path, missing tokens, `#error=…`, fragment-over-query, `+` preserved), the tokens are held in memory only, and the new password is proved with a refresh before that session is adopted.

*Confirmation* is understood but not enforced: `mailer_autoconfirm` stays on because the project has no SMTP host, so turning it off now would lock out every new signup; an `email_not_confirmed` answer already maps to its own failure and a resend action, so enabling confirmation later needs no app change.

*Support* is the share sheet with app version and access phase — no email, token, device id or dataset content — so the destination is the user's choice and changes without a release.

**What was verified, and what was not.** Verified locally: the Deno suite (61 tests, 9 new), `python3 -m unittest discover -s scripts/tests` (555), `ruff`, and CI on `195b8474` — `assets`, `ci` (unit tests + lint) and `build` (debug APK assembled) all green. Not verified: that a reset email is delivered, that a real reset link opens the app, and a live deletion against a real account — the owner tests email arrival, and a live deletion would remove one of the two project accounts. The change also normalised a few unrelated Auth settings that were sent back in the same payload (`rate_limit_email_sent` now unset, i.e. the default rather than 2; `security_captcha_provider` and `sms_provider` unset while both are disabled); no behaviour depends on them. **What would reopen it:** mail delivery failing with no SMTP configured, or the custom-scheme interception this relies on being judged unacceptable — the fixed-address upgrade is an `https://` App Link with a served `assetlinks.json`.

#### P2.09 — A private-dataset publish can succeed without authenticated delivery or device verification

**Severity:** P2 · **Round:** 2 · **Area:** release gate

**Evidence.** In `.github/workflows/publish-private-dataset.yml`, `mode=publish` activates the generation first (`:90-127`) and then runs the authenticated live sweep (`:138-160`). `scripts/test_private_dataset_live.py:327-337` prints `SKIP account checks` and returns exit code 0 when approved-account credentials are absent, so the GitHub step stays green on that path. Even with an approved account configured, `check_refusals` tests the unapproved account only when `config.unapproved` is true (`:301-313`), while `run()` prints that inactive, unsigned **and unapproved** callers were all denied unconditionally (`:316-324`). The workflow contains no device-check step after the sweep — its "verify a device" text is advisory — although the contract's verification matrix (§11) says a device check is still required and that the live sweep may skip.

**Impact.** A green publish workflow does not necessarily prove that an approved client can fetch the just-activated generation, that an unapproved account is rejected, or that Android can install and render it. If the post-activation sweep fails, the workflow has no automatic rollback; the new generation stays active until an operator switches the pointer. The presence of the test-account secrets and the outcome of any particular live-account run were not inspected, so this is a conditional gate weakness, not a claim that a specific run skipped checks.

**Recommendation.** For `mode=publish`, require the approved *and* unapproved test-account configuration and fail (not succeed) when either check is skipped; emit separate outcomes so a `PASS` cannot imply an unexecuted denial test. Make the Android device/install check an explicit protected approval or verifiable step before publication is treated as complete, and define rollback for any failed post-activation verification.

**Status.** Resolved in `4551eb3`, with one part deliberately left to a human. In publish mode the sweep now runs with `LIVE_SWEEP_STRICT=1`, so a missing approved **or** unapproved test account fails the job instead of printing `SKIP account checks` and exiting 0; the single PASS line became one line per check that ran plus an explicit `SKIP refusals:` line for the one that did not. The publisher gained `PUBLISH_MODE=rollback`, which re-activates the retained predecessor through the same CAS-guarded `dataset_activate` call (the RPC records it as `rollback`), and an unknown `PUBLISH_MODE` is now refused before any request instead of falling through to a publish; a failed publish writes the recovery steps into the run summary, and the job is attached to the `private-dataset-publish` environment so a required reviewer can be configured. **Not verified here:** no publish run was executed (it needs the secrets and would activate a generation), so the workflow changes are reviewed, not exercised; the device install check cannot be automated and is now stated as a required manual step rather than implied by a green job.

#### P2.10 — Current app-update documentation misstates private delivery

**Severity:** P2 · **Round:** 1 · **Area:** documentation

**Evidence.** `support/docs/main/overview.md:23` says "no backend"; `support/docs/main/setup.md:102-104` says app updates come from a public CDN with no account or key; `support/docs/main/pipeline.md:7-12`, `105-115` conflates the public build-time mirror with the runtime client and says the app never contacts a backend; `strings.xml:81` says the update card fetches public JSON. Current code uses the authenticated private installer (`ui/model/DatasetUpdater.kt:21-32`, `49-79`) with Supabase Auth and Edge delivery. The `sync_cdn` publisher job is a distinct path and remains active — see P1.05.

**Impact.** Maintainers and users following the canonical docs receive incorrect security, setup, recovery and operational guidance. The stale copy also undermines the current account gate by implying that app updates are public and account-free, while the still-active CI mirror is not clearly separated from that client flow.

**Recommendation.** Update the canonical overview, setup and pipeline documents plus the in-app explainer to distinguish private runtime delivery from any explicitly authorized build-time mirror. Document account approval, the offline bundled-data limitation, test-phase policy and failure behavior, and mark obsolete client CDN instructions as superseded without misrepresenting the separate publisher job.

**Status.** Resolved in `4551eb3`. `overview.md` no longer says "no backend"; `setup.md` describes sign-in plus the authenticated download and names the `INTERNET` permission's real users; `pipeline.md` redraws the diagram with the private path, labels the CDN mirror as publisher-side, and rewrites §5 around `PrivateDatasetInstaller`; `structure.md`'s two claims were the same defect and are fixed with it; and `dataset_card_explainer` no longer tells users the app fetches "public MLBB Plus JSON files". The section anchor that moved was updated where it is linked. `scripts/tests/test_docs_layout.py` passes.

#### P2.11 — Third-party action is mutable in a destructive workflow; cleanup scopes are broad

**Severity:** P2 · **Round:** 1 · **Area:** supply chain and CI guardrails

**Evidence.** `.github/workflows/delete-workflow-runs.yml:9-15` runs `Mattraks/delete-workflow-runs@main` with `github.token`, `retain_days: 0`, and no explicit least-privilege `permissions` block. `.github/workflows/delete-branches.yml:6-7`, `18-34` grants `contents: write` and deletes every branch except `main` on manual dispatch.

**Impact.** The action's code can change without a repository diff, while the workflow performs destructive cleanup. A mistaken branch-cleanup dispatch can remove every non-main branch, including active work branches. Both are manual-only tools, so this is a guardrail and supply-chain risk rather than an automatic deletion path.

**Recommendation.** Pin the third-party action to a reviewed full commit SHA, declare only the required token permissions, and add an explicit target/confirmation or allowlist to branch cleanup. Keep the destructive scope visible in the dispatch UI and run summary.

**Status.** Resolved in `4551eb3`. `Mattraks/delete-workflow-runs` is pinned to v2.1.1 (`93cc6b310f2e1f16ade2cf51be59f08a95475721`) with `permissions: actions: write` and a `confirm` input that must read `delete`. `delete-branches.yml` requires `DELETE-ALL-NON-MAIN`, honours a keep list defaulting to `arena/*` (exact names or a single trailing wildcard, never anything broader), skips `main` explicitly, and writes the exact deletion list to the run summary *before* deleting. **Superseded in part:** both destructive workflows were retired on `main` afterwards — `cleanup-artifacts.yml` in `286759ac` and `delete-branches.yml` in `8e9b52ff` — so only `delete-workflow-runs.yml` remains, still pinned and still `workflow_dispatch`-only; the confirm/keep-list guards described above no longer exist because nothing is left to guard. **Not verified here:** the workflow was never dispatched, so its guard logic is reviewed and unit-checked in a shell harness rather than run in Actions.

#### P2.12 — Rone attribution is intentionally one tap away from data, not beside it

**Severity:** P2 · **Round:** 1 · **Area:** licensing and attribution

**Evidence.** `support/docs/main/links.md:50-53` records that the hosted terms call for visible credit wherever data appears, while the app now consolidates the full credit in Settings and uses a small "API source" link at data surfaces. The same document records this as an explicit owner decision and names the terms' short form ("Data: Rone Arena API") as the fallback if the provider reads the clause strictly.

**Impact.** This is a known policy decision, not an unnoticed implementation regression. However, the current one-tap-away placement may not satisfy the quoted "wherever shown" clause; this report cannot establish provider consent and does not provide legal advice.

**Recommendation.** Obtain written confirmation that the consolidated placement is acceptable, or restore the permitted short source credit beside each relevant surface. Re-review if the app adds ads, sales, sponsorship or paid access, which the repository says require written permission.

**Status.** Resolved in `b2441ff` as a decision, not a rewrite. Presented with the three options — request written consent, restore the short form on 14 surfaces, or keep the consolidated placement — the owner kept it, seconding the 2026-12-11 decision, and asked for the block to read as a section of Settings rather than as a footnote of the file list: it is now an `AppCard` with a `SectionHeader`, tagged `settings_data_sources_credit`, while the prescribed sentence, the source lines and the single-source guard in `validate_assets.py` are untouched (no string resources were added, so the "only this block names the provider" rule still holds). `SettingsScreenInputsTest.theConsolidatedCreditIsItsOwnCardAndAppearsExactlyOnce` pins both halves: the sentence is a descendant of the card, and it appears exactly once on the screen. `support/docs/main/links.md` §4 now records the reaffirmation and names what stays outside this repository: written confirmation from Rone that the consolidated placement is acceptable, or a strict reading that puts the short form back. **What would reopen it:** that answer, or the app ever adding ads, sales, sponsorship or paid access, which the terms require written permission for.

### 5.4 P1 — Critical and release-blocking

**Status (2026-12-15):** 3 of 5 closed — P1.01 (`6808133`), P1.02 (`40f917c`) and P1.05 (`539c731`,
PR #127). Open: P1.03 (test-phase auto-approval) and P1.04 (bundled bytes, pending the
confidentiality decision).

#### P1.01 — Session restoration performs network I/O synchronously on the main thread

**Severity:** P1 · **Round:** 1 · **Area:** Android startup · **Status:** **Done** · `6808133`

**Fixed 2026-12-15.** `restore()` returns immediately: the Keystore read, the refresh and the
encrypted write of the adopted session run on the runtime's scope, with the blocking parts on
`Dispatchers.IO`. `ensureFreshToken()` is a `suspend` function and refreshes on IO; `recheckNow()` —
the retry button's entry point — hands the freshening and the check to that scope instead of running
them on the caller. The window the async move opened is rendered as the CHECKING lock screen
(`AuthUiState.Restoring` merged with `signedIn = true`), so a user who already holds a session is
never shown the sign-in form while an offline refresh fails, and nothing unlocks before a server
answer. Guarded by `SessionRestoreThreadingTest` (5 methods): no store read, refresh or encrypted
write on the caller's thread, no token while the answer is pending, a device with no stored session
ending `SignedOut` without asking Auth, and an expiry refresh off the caller; `AccessGatingTest` pins
the merge.

**Evidence.** `MainActivity.onCreate` calls `DatasetRuntime.get()` (`app/src/main/java/com/mlbb/plus/ui/MainActivity.kt:50`). First initialization calls `session.restore()` synchronously (`ui/model/access/DatasetRuntime.kt:107`), and `restore()` directly calls `auth.refresh()` (`DatasetSessionManager.kt:56-65`). The Auth client performs blocking `HttpURLConnection` writes and reads with 10-second connect and 20-second read timeouts (`DatasetAuthClient.kt:49-53`, `87-120`). The call is not wrapped in `Dispatchers.IO`, and the error handler catches `IOException` rather than a main-thread network exception. The app targets Android SDK 36 (`app/build.gradle.kts:30-31`).

**Impact.** On a cold launch with a saved refresh token, the UI thread can block for the network timeout, or Android can throw `NetworkOnMainThreadException` and take down the launch. This can also affect whichever main-thread component initializes the runtime first — the Activity, the boot receiver or the service. `retry()` can also reach a synchronous refresh when the token is near expiry (`DatasetRuntime.kt:137-139`, `DatasetSessionManager.kt:127-148`).

**Recommendation.** Make runtime initialization non-blocking: perform restore and refresh on IO, keep the app locked while it runs, and publish the result asynchronously. Add a regression test asserting that restoration and expiry refresh never execute network calls on the main dispatcher.

#### P1.02 — `expected_epoch` permits shell injection in the secret-bearing publish workflow

**Severity:** P1 · **Round:** 1 · **Area:** CI security · **Status:** **Done** · `40f917c`

**Fixed 2026-12-14.** The dispatch value reaches the job as `EXPECTED_EPOCH:` in the step
environment, never as shell text: `--expected-epoch "${{ inputs.expected_epoch }}"` is gone, and the
publisher validates the value (`int()`, refusing with `FAIL: EXPECTED_EPOCH must be a whole number.`)
before the compare-and-swap. The same rule held when the four backend workflows merged into
`supabase.yml` (`e8dbbd9`): `task`, `access_state` and `expected_epoch` are environment inputs, and
the publish job's `if:` expressions only compare them.

**Evidence.** `expected_epoch` is declared as an arbitrary string input (`.github/workflows/publish-private-dataset.yml:19-30`) and interpolated directly into a shell script at line 102 — `--expected-epoch "${{ inputs.expected_epoch }}"`. The same step exposes `SUPABASE_SECRET_KEY` to the process environment (`:90-103`). The workflow checks only that the input is non-empty, never that it is decimal digits (`:81-88`).

**Impact.** A user allowed to dispatch the workflow can supply shell metacharacters or a newline that becomes executable shell text in a job holding the Supabase service key. This is avoidable command injection in a privileged publishing path, even though the workflow is manual-only.

**Recommendation.** Pass the input through a step environment variable rather than embedding it in `run:` text, then validate it against an anchored decimal-only expression before invoking the publisher. Keep the existing compare-and-swap epoch check.

#### P1.03 — Test-phase signup policy grants approval to every new account

**Severity:** P1 · **Round:** 1 · **Area:** access control (release gate)

**Evidence.** The live Auth configuration has signup and email/password auth enabled with `mailer_autoconfirm=true`; the signup approval trigger inserts `approved` for every new `auth.users` row (`supabase/migrations/20261212000200_dataset_signup_approval_trigger.sql:1-28`). The client itself labels this a test phase and states that email is not confirmed as an identity (`AccessGateScreen.kt:178-184`, `strings.xml:181`).

**Impact.** While this configuration is active, anyone who can create an account is automatically authorized to the private delivery API. With mailer auto-confirmation on, an Auth row with `email_confirmed_at` set is not evidence of an independently verified address. The current state matches the documented test phase rather than unexplained configuration drift, but it must never be treated as a production approval policy.

**Recommendation.** Before any general release, disable automatic approval and auto-confirmation, define the trusted approval and revocation process, configure production redirect URLs, and verify the deployed trigger and Auth settings. Keep the test-phase warning in the UI until those gates are complete.

#### P1.04 — APK-bundled datasets remain extractable without account approval

**Severity:** P1 (conditional) · **Round:** 1 + 3 · **Area:** confidentiality

**Evidence.** The private-dataset contract explicitly says the dataset JSON and artwork remain under `app/src/main/assets` and that a UI gate cannot make those bytes private (archive contract §8.4). `DatasetStore.open()` falls back to the APK asset when no usable downloaded override exists (`app/src/main/java/com/mlbb/plus/ui/model/DatasetStore.kt:98-102`). The current asset validator reports the Kotlin manifest's 74 protected paths matching disk.

**Impact.** Anyone who obtains the APK can extract the bundled JSON without using the access gate, a Supabase account or the Edge Function. The account system protects in-app presentation and download routes, not the confidentiality of packaged bytes. This is an acknowledged limitation, but it conflicts with any requirement that the dataset itself be private.

**Recommendation.** Decide whether the data is meant to be confidential. If yes: do not ship those records in the APK, remove the bundled fallback for protected content, and verify produced APK contents as a release gate. If offline access is deliberately retained, document that the gate is product access control rather than data secrecy.

#### P1.05 — The active workflow can republish the cleared dataset mirror

**Severity:** P1 (conditional) · **Round:** 2 · **Area:** confidentiality · **Status:** **Done** · `539c731`

**Fixed 2026-12-14 (PR #127).** The mirror steps, the push scope diff and the `CDN_SYNC_TOKEN` gate
are removed from `release.yml`; the `assets` stage now ends at the commit to `main`, a push publishes
nothing, and the `release` stage's authenticated private upload is the only dataset publication path.
The regression guard the recommendation asked for exists: `scripts/tests/test_sync_cdn_assets.py` and
`scripts/tests/test_mirror_release_assets.py` fail if any workflow checks out the CDN repository,
invokes the sync module or holds the token, and `test_script_layout.py` records the sync module as a
manual step with no workflow call site. The caveat below still stands and is outside this repository:
`repo.cdn`'s historical commits are already public, and deleting the current tree never recalled them.

**Evidence.** The public `heighxomium/repo.cdn` repository's current `main` commit `0f653b57c9dac4942abcc5112bcad29b6dcf966c` ("Delete repo.001/datasets directory", 2026-12-12 15:49 UTC) removes 75 files from the current tree, but the parent commit remains reachable, so the deletion does not erase historical copies. The `Worker (Main)` workflow is still active. Its `sync_cdn` job (`.github/workflows/release.yml:346-371`) runs after successful Python tests on pushes to `main`; the scope step selects it whenever any `app/src/main/assets/**/*.json` or `scripts/sync_cdn_assets.py` path changes (`:395-417`). The manual `ci_and_sync_cdn` option can also run it (`:361-371`). The job then calls `scripts/sync_cdn_assets.py` on the bundled asset directory with the public `repo.001/datasets` prefix and commits and pushes the result (`:435-480`). The sync utility copies every non-hidden `*.json` under that source, and 75 such files remain in the checked-out app assets. Its validation checks JSON and data correctness, not whether a file is authorized for public distribution.

**Impact.** A qualifying future dataset or tooling push, or an explicit CI+sync dispatch, can recreate the public dataset tree after its current-head deletion, with no separate privacy classification or confirmation. This is a distinct exposure path from the APK-bundled copy in P1.04. If protected data is meant to be confidential, the current mirror deletion is not a durable control — and the historical blobs are already public. Conditional on the private-data requirement applying; the test-phase contract still documents the bundled-data limitation.

**Recommendation.** If public dataset mirroring is no longer authorized, disable the JSON sync trigger, job and manual release option *before* considering the mirror retired; preserve the separate APK/release-notes mirror if that is still intended. Add a workflow-level regression guard against reintroducing dataset publishing. Treat the historical public commits as already disclosed and do not imply that deleting the current tree recalls them. If the JSON mirror is intentionally retained during testing, state plainly that its contents are public and non-confidential.

---

## 6. Open decisions and operational follow-ups

These are not defects to fix but decisions to record and operational work to schedule. They are listed in the order a release should resolve them.

### O.1 — Version rollback semantics need one source of truth

`DatasetStore.requireNotOlderThanInstalled()` still rejects older dataset dates and has tests, but the current private path (`DatasetUpdater.updateAll()` → `PrivateDatasetInstaller.update()` → `installGeneration()`) never calls it. `support/docs/main/pipeline.md` still promises this guard, while the private-generation backend explicitly supports pointer rollback. Decide whether a server rollback may downgrade an installed client; then either restore the guard and document its interaction with rollback, or remove the obsolete promise and test the intended behavior.

### O.2 — Storage retention is accumulating

The live private bucket contained 749 objects under `datasets/%` across 14 generation prefixes: nine complete prefixes of 75 objects each (74 data files plus manifest), one 62-object prefix, and four 3-object partial prefixes. The active pointer names the active generation plus two predecessors, so 11 prefixes fall outside those three pointer IDs. The contract intentionally disables garbage collection pending retention gates, and no objects were deleted. Reconcile these prefixes and the in-flight grace period before enabling a reviewed cleanup job.

### O.3 — Bucket-level upload cap is unset

The private `default` bucket's `file_size_limit` is null. Publisher, backend and client checks each enforce the 8 MiB per-file and 128 MiB aggregate contract, so this is defense-in-depth rather than an observed public-write path. Consider setting the Storage limit to the contract's per-file bound.

### O.4 — Data warnings are non-fatal but user-visible in edge cases

`scripts/validate_assets.py` passed with nine warnings: recommended talents `Inspiration` and `Weapon Master` are absent from Academy's talent list; seven legacy item portraits (`4106`–`4112`) are not claimed by the icon manifest; and equipment icons `2010`, `2210`, `3011` are unfetched and use the documented tile fallback. The Kotlin 74-path dataset manifest matches disk, hero and item image paths resolve, and the relation and cross-reference checks passed. Confirm whether the two recommendations are stale names and whether the seven legacy files should be kept or removed.

### O.5 — Test-only server surfaces remain deployed

At review time `dataset-access` v1 and `dataset-test-download` v1 were active alongside `dataset-delivery` v3, all with gateway JWT verification disabled. The reviewed local delivery handler independently verifies bearer tokens through Supabase Auth and checks approval; the old test-download handler serves only the fixed `default/test.txt` object. Deployed-bundle parity was not checked. Retire legacy test endpoints and tables before release if they are no longer needed, and retain the custom-auth check if gateway verification remains off.

---

## 7. Point-in-time backend and account snapshot (2026-12-12)

Checked against the connected Supabase project on 2026-12-12. These are point-in-time observations, not a substitute for a production access review.

| Area | Observation |
|---|---|
| Health | Auth, database, REST and Storage health checks all reported healthy. |
| Auth configuration | Email/password sign-in and signup enabled; `mailer_autoconfirm` true; `site_url` localhost; redirect allow-list empty (test-phase configuration). |
| Accounts | Two Auth users present, both with `email_confirmed_at`; the authoritative approval table held one `approved` row and zero `revoked` rows. Auto-confirm means the confirmation timestamp must not be read as proof of identity. |
| Database privileges | RLS enabled on the six reviewed `dataset_*` tables. The direct privilege query found privileges only for `service_role` — no `PUBLIC`, `anon` or `authenticated` table grants. The activation function's `EXECUTE` privilege was also service-role-only. |
| Storage | The `default` bucket was private with no `storage.objects` policies in the queried schema, and its `file_size_limit` was unset. No direct client Storage read was identified in the live bucket policy state. |
| Active generation | `g-16f5516f8b88448f923431be7fdc5c49`, epoch 9, committed, 74 files / 2,073,661 data bytes. The active pointer retained two previous generations. |
| Retention | 749 `datasets/%` objects — see O.2. |
| Credential handling | No credential was used in a request or copied into this report or workspace. The read-only secrets-inventory response contained only opaque hash-like placeholders; no underlying credential was inspected or used. |

**Not performed:** live account login, live download and denial probes, and deployment-bundle byte-for-byte parity checks.

---

## 8. Controls that held up

The reviewed backend source has several strong controls that the review did not find a way around:

- table privileges granted only to `service_role`, with RLS enabled and no client-role policies on the six `dataset_*` tables;
- a private Storage bucket with no object policies for client roles;
- explicit caller verification inside the delivery function, plus a per-request approval check — deployed `verify_jwt=false` is not, by itself, evidence of an auth bypass;
- immutable generation manifests, with path and size bounds enforced server-side;
- hash verification of transferred bytes, and denial-by-default access-state handling in the client.

What those controls do **not** establish is parity: the active deployed bundle has never been compared byte-for-byte with this checkout. **Is the deployed bundle identical to this source?** Until that is answered, every backend conclusion here describes source, not the running deployment.

---

## 9. Overall assessment

The highest risks sit at the integration and release edges rather than in the data plane: a synchronous network refresh on the launch path (P1.01), a privileged workflow that interpolates an untrusted dispatch string into shell (P1.02), a deliberately open test-phase approval policy (P1.03), and protected bytes that still ship inside the APK (P1.04) with an active CI mirror that can republish them publicly (P1.05). Two of those five are conditional on the dataset being intended as confidential — that classification decision is the single gating question for the rest.

Below that line, the P2 band is dominated by product and operational readiness rather than exploitability: the boot auto-start race, the locked Settings destination, the discarded playstyle, main-thread parsing, whole-generation memory buffering, an incomplete account lifecycle, a green publish that does not prove delivery, stale canonical documentation, mutable destructive CI, and an attribution placement that may not satisfy the quoted terms. The P3 and P4 bands are contained defects and polish: misleading auth UI state, a concurrency window, one service crash path, silent guide failures, a widget position round-trip, missing string extraction, and small build and documentation nits.

**Recommended sequence:** (1) classify the dataset as confidential or not, which decides P1.04 and P1.05; (2) fix the launch-path network call and the workflow interpolation, which are unconditional and cheap; (3) close the test-phase approval and account-lifecycle gaps before any broad onboarding; (4) correct the canonical documentation and the publish gate so that operator belief matches system behavior; (5) work the P2 UI and performance band, then P3 and P4. Steps 3 and 4 — approval policy, account lifecycle, documentation and the publish gate — are what must land before broad external onboarding.

---

## Appendix A — Candidates reviewed and excluded as already documented

| Candidate | Why excluded |
|---|---|
| `PrivateDatasetInstaller` dead staging directory and all-files-in-memory buffering | Recorded verbatim in P2.07 |
| `rememberSaveable` password; sign-in card unmounted during auth | Recorded in P2.05 |
| Main-thread session restore; dataset parsing in Activity and service | Recorded in P1.01 and P2.04 |
| Boot-receiver approval race | Recorded in P2.01 |
| Locked Settings tab not composed; `access == null` fail-open in Settings | Recorded in P2.02 (the dead per-destination layer is noted separately there) |
| Updater log lines as a logging concern | Documented rationale in the updater |
| POST_NOTIFICATIONS never requested | Documented in setup and history |
| `WidgetBootReceiver` roleType default | Service fallback at `WidgetOverlayService.kt:113-117` |
| Atomic install, whole-file buffering, APK-bundle fallback, stale docs versus private delivery, mutable third-party action pin, Rone attribution | Listed as P2 items and round-2 items above |
| `retry()` reaching a synchronous refresh on the main thread | Recorded in the P1.01 evidence |

## Appendix B — Candidates investigated and retracted

- `HeroDetailScreen.academyMeta` "dead variable" — it gates the API source link (`HeroDetailScreen.kt:665-669`); it is used.
- `AppButton` "transparent container when disabled" — the Material 3 `disabledContainerColor` still paints; only the gradient is skipped (the residual contrast nit is P4.06).
- Bottom-bar taps while locked crashing navigation — the bottom bar is part of `AppShell`, which is not composed while locked; no such path exists.
- `KnowledgeBaseScreen.entries.first()` crash — `KnowledgeBaseData.entries` is a compile-time non-empty list.

---

## Appendix C — Consolidated reference records

Preserved from `private-dataset-contract.md` and `release-publisher-pin-audit.md` during the documentation consolidation on 2026-12-12. They retain the complete test-phase cross-component contract and the source publisher/pin audit. Distinguish contract requirements from deployment observations: these are point-in-time evidence, not guarantees that every issue is resolved, and the pin-audit observations precede later review-tool fixes.

- [private-dataset-contract.md](#archive-private-dataset-contract)
- [release-publisher-pin-audit.md](#archive-release-publisher-pin-audit)

<a id="archive-private-dataset-contract"></a>
## Consolidated record: `private-dataset-contract.md`

> Preserved from `private-dataset-contract.md` during the documentation consolidation on 2026-12-12.
> This is a reference record, not new verification or approval. Original status statements,
> line-number citations and proposed workflows describe their original point in time.

<a id="archive-private-dataset-contract-private-dataset-delivery--normative-contract-test-phase-schema-1"></a>
### Private dataset delivery — normative contract (test phase, schema 1)

**Status: this file is the normative cross-component contract.** The publisher (`scripts/private_dataset_*`), the Supabase migrations/functions (`supabase/`), the fixtures (`scripts/testdata/`) and the Android client must all agree with it. Every constant below appears exactly once per language and is pinned by a shared test-vector suite; a change here is a **contract version bump**, not an implementation detail. Where this file and an implementation disagree, the implementation is a bug.

It supplements `todo.md#archive-private-dataset-delivery-plan` (product/security contract) and `todo.md#archive-private-dataset-implementation-spec` (design). It does not claim that any of this is deployed: see §9 for the point-in-time deployment record.

<a id="archive-private-dataset-contract-1-generation-identifier"></a>
#### 1. Generation identifier

- Grammar: `g-` followed by exactly 32 lowercase hexadecimal digits — `^g-[0-9a-f]{32}$` (36 characters total).
- The identifier is chosen **once** by the publisher as `"g-" + uuid4().hex`. It is immutable and is never derived from a branch, commit, date, counter or user input.
- A generation is created by the publisher with `status = 'staged'`. Only the server can move it to `committed`; only a committed generation may be served.
- Reserved/never used: uppercase hex, `g-` with a different length, UUID braces/dashes inside.

<a id="archive-private-dataset-contract-2-object-namespace-supabase-storage-private-bucket-default"></a>
#### 2. Object namespace (Supabase Storage, private bucket `default`)

| Purpose | Object name |
|---|---|
| Dataset file | `datasets/g-<32hex>/files/<relative-path>` |
| Committed manifest | `datasets/g-<32hex>/manifest.json` |

- Objects are written once with `x-upsert: false`. An existing name is never overwritten; a retry that collides with an existing object is an error, not an update.
- The private `dataset-staging/` namespace used by the earlier staging probe is a **test-only** prefix. It is not served, never referenced by the manifest, and the publisher does not use it for schema-1 generations (see §9.4).
- Clients never receive an object name, signed URL, bucket name or any other Storage address. Only `path` values appear in the manifest, and only as keys for `/file` requests against the fixed backend.

<a id="archive-private-dataset-contract-3-dataset-path-grammar"></a>
#### 3. Dataset path grammar

A manifest `path` is a **relative POSIX path** with these rules:

1. 1–512 characters, UTF-8, no NUL and no ASCII control characters (`U+0000–U+001F`, `U+007F`).
2. Not absolute: no leading `/`, and no `\` anywhere (no backslashes, no UNC/Windows forms).
3. Exactly one `/` between segments: no empty segment (`a//b`), no leading or trailing `/`.
4. Each segment is `.`-free as a whole segment: `.` and `..` are rejected; a segment may contain a dot only as part of a normal name (`catalog/heroes.json`).
5. No percent sign: paths are already decoded, so `%2e`, `%2f`, `%5c`, `%25` and double encodings are all rejected at the grammar level **and** independently at the endpoint (raw-then-decode-then-revalidate, §6.3).
6. Extension: `.json` today. The manifest/publisher accepts any extension that satisfies 1–5 so that non-JSON dataset assets (e.g. portraits) can join a future schema version without changing the transport; the app's expected set (§8.1) is what decides which paths may be installed. File content is not interpreted by the transport.
7. Segments are compared byte-for-byte; the transport does no case folding and no Unicode normalization. Two distinct byte strings are two distinct paths.

<a id="archive-private-dataset-contract-4-manifest-schema-version-1"></a>
#### 4. Manifest (schema version 1)

Canonical serialization is UTF-8 JSON produced with sorted keys, `,`/`:` separators and `ensure_ascii=true`; its SHA-256 is the manifest digest.

```json
{
  "schema_version": 1,
  "generation": "g-0123456789abcdef0123456789abcdef",
  "files": [ { "path": "academy/equipment.json", "size": 1234, "sha256": "<64 lowercase hex>" } ]
}
```

- `files` is ordered by `path` ascending (byte order) and contains no duplicates.
- `size` is the exact byte length, `1 ≤ size ≤ MAX_FILE_BYTES`, and `sha256` is the lowercase hex SHA-256 of the exact bytes.
- Extra top-level keys are rejected by the consumer; a publisher that needs metadata adds a schema version.
- The manifest is uploaded **last**, after every file it lists has been independently read back and verified.

<a id="archive-private-dataset-contract-limits-identical-in-publisher-backend-and-app"></a>
##### Limits (identical in publisher, backend and app)

| Constant | Value | Meaning |
|---|---|---|
| `MAX_FILE_BYTES` | 8 MiB (8 388 608) | per dataset file |
| `MAX_TOTAL_BYTES` | 128 MiB (134 217 728) | sum of all file sizes in one generation |
| `MAX_FILES` | 512 | entries in one manifest |
| `MAX_MANIFEST_BYTES` | 128 KiB (131 072) | encoded manifest |
| `MAX_PATH_CHARS` | 512 | a path |
| `GENERATION` | `^g-[0-9a-f]{32}$` | generation identifier |

`MAX_FILE_BYTES` matches the client's existing 8 MiB download bound, so an accepted generation is always installable.

<a id="archive-private-dataset-contract-5-database-model"></a>
#### 5. Database model

<a id="archive-private-dataset-contract-51-approval-authoritative-server-side-state"></a>
##### 5.1 Approval (authoritative server-side state)

`public.dataset_access_approvals(user_id uuid primary key → auth.users(id) on delete cascade, status text check in ('approved','revoked'), created_at, updated_at)`.

- **A row is the only positive authorization.** No row ⇒ not approved. A `revoked` row ⇒ explicit revocation. Duplicate rows are impossible (primary key), and any query returning more than one row is treated as a configuration error and fails closed.
- RLS is enabled and no policy grants `anon` or `authenticated` any access; all privileges are revoked from `PUBLIC`, `anon` and `authenticated`. Only `service_role` (the backend) reads or writes it.
- Ordinary users cannot insert, update or delete approval, generation or activation rows, directly, via RLS, via a function they can call, or via user metadata.
- Revocation is explicit: an operator (not the user, not the signup trigger) writes `status = 'revoked'`. Nothing automatically un-revokes; restoration is a documented operator action (§10.2).
- The temporary test-phase signup trigger inserts `approved` **only** on `auth.users` INSERT (`ON CONFLICT DO NOTHING`). It never fires on login, token refresh or metadata change, and it never overwrites an explicit revocation. It cannot stop a revoked person from registering a new identity — an accepted test-phase limitation, never to be described as email verification.

<a id="archive-private-dataset-contract-52-generations-and-the-active-pointer"></a>
##### 5.2 Generations and the active pointer

`public.dataset_generations(generation pk, status, file_count, total_bytes, manifest_sha256, manifest_path, created_by, created_at, committed_at)` with

- `status in ('staged','committed','retired','rejected')`,
- `check (generation ~ '^g-[0-9a-f]{32}$')`, `file_count between 1 and 512`, `total_bytes between 1 and 134217728`,
- transitions allowed: `staged→committed`, `staged→rejected`, `committed→retired` (and `committed→committed` is a no-op). Anything else raises. A committed row's identity columns are immutable (trigger).

`public.dataset_active_generation(slot boolean primary key default true check (slot), generation references dataset_generations, previous1, previous2, generation_epoch bigint, updated_at)` — a single row (`slot = true`) holding the active generation and the two retained predecessors.

`public.dataset_activation_events(id, generation, previous_generation, action check in ('activate','rollback'), actor, epoch, created_at)` — audit only; never contains secrets or file contents.

<a id="archive-private-dataset-contract-53-activation-is-one-transaction-with-a-compare-and-swap"></a>
##### 5.3 Activation is one transaction with a compare-and-swap

`public.dataset_activate(candidate text, actor text, expected_epoch bigint)` — callable only by `service_role`:

1. Locks the pointer row (`SELECT … FOR UPDATE`).
2. Fails closed if the pointer is missing, the epoch does not match `expected_epoch` (concurrent publisher or stale retry), or the candidate is not `committed`.
3. Verifies the candidate's file count and total bytes against `dataset_generations` (which the publisher filled only after byte verification).
4. Sets `active = candidate`, shifts `previous1`/`previous2`, increments `epoch`, writes the audit row.
5. Returns the new pointer. A lost response after commit is safe to retry with the epoch the caller now reads back: the same candidate is already active, which is a no-op success.

Retention is exactly the pointer plus `previous1` plus `previous2`; a rollback is `dataset_activate(previous1, …, epoch)`, producing an audit row with `action = 'rollback'`. Byte availability is verified by the caller before and after the switch. No public URL is ever produced by a rollback.

<a id="archive-private-dataset-contract-6-endpoints-edge-function-dataset-delivery-gateway-jwt-verification-off-the-function-verifies-the-token-itself"></a>
#### 6. Endpoints (Edge Function `dataset-delivery`, gateway JWT verification **off**; the function verifies the token itself)

All responses carry `Cache-Control: no-store, private`, `Pragma: no-cache`, `X-Content-Type-Options: nosniff` and `Content-Type: application/json; charset=utf-8` **including every error path**. Bodies are small JSON objects; errors never name the caller, the account, a bucket, an object or an upstream status.

Request parsing: exactly one `Authorization: Bearer <token>` header (`^Bearer [A-Za-z0-9._-]+$`), no `?token=`, no cookie. Any other method than `GET` ⇒ 405.

Every request, in order:
1. Parse and verify the bearer token with `GET {SUPABASE_URL}/auth/v1/user` (service key in `apikey` only, caller's token in `Authorization`, `redirect: "error"`, 8 s deadline, `cache: "no-store"`).
2. `401` if the verifier rejects the token (401/403 from Auth) or returns no valid UUID subject.
3. `503` for any other verifier failure or malformed body.
4. Fresh authoritative approval query by the **verified** subject. `403 access_revoked` only for an explicit `revoked` row; `403 not_approved` for absence; `503` for errors, duplicates or unknown status.
5. Then, and only then, the route's own work.

| Route | Success | Notes |
|---|---|---|
| `GET /dataset-delivery/access` | `200 {"schema_version":1,"status":"approved"}` | step 4 only |
| `GET /dataset-delivery/manifest` | `200 {"schema_version":1,"generation":"g-…","files":[{path,size,sha256},…]}` | active **committed** generation only; entries ordered by path; re-validated against §3/§4 limits and its stored digest before returning. The body is **content**, not bytes: the endpoint re-serialises the manifest, so a client must not require the canonical byte form (the app does not). |
| `GET /dataset-delivery/file/{generation}/{path…}` | `200` exact bytes, `Content-Type: application/json`, `Content-Length` | fresh approval on every request; generation must equal the active or a retained generation record and `status = committed`; path must be an exact member of that generation's committed manifest; object name is built server-side from validated values |

| Situation | Status | `{"status": …}` |
|---|---|---|
| Approved | 200 | `approved` |
| Authenticated, explicit revocation | 403 | `access_revoked` |
| Authenticated, no approval | 403 | `not_approved` |
| Missing/invalid/expired token | 401 | `unauthorized` |
| Auth/DB/Storage failure, duplicate or unknown state, configuration error | 503 | `unavailable` + `reason` (see below) |
| Unknown generation/path, non-member, uncommitted/retired generation, unsupported manifest | 404 | `not_found` |
| Wrong method | 405 | `method_not_allowed` |

A `503` body also carries a `reason` naming the stage that failed, and nothing else:
`config` (the function's own environment), `verification` (the caller's token could not be
verified), `approval` (the approval lookup failed, duplicated or returned an unknown state),
`pointer` (the active-generation row could not be read), `generation` (a generation row,
manifest object or manifest digest could not be validated) or `object` (a file object was
missing, oversized or did not match its digest). The stage is not sensitive — it says nothing
about the caller, the account, the bucket or an upstream status — and without it a
misconfigured deployment is indistinguishable from a transient outage. Only `reason` is added;
the other error bodies stay exactly `{"status": …}`.

A `verification` failure may additionally carry `upstream`, the status Auth returned when it
answered with an error (not when it rejected the token — that is a `401`). This exists because
"verification failed" could not be told apart from "Auth dislikes our key" and cost a debugging
round (run 48982109518). It is safe here for a specific reason: the verification step already
failed, so no route ran and no caller reached any data. It is still gated behind
`DATASET_DIAGNOSTICS=1`, which must be unset once the deployment is healthy.

The function verifies a caller's token with the project's **public** key (`SUPABASE_ANON_KEY`,
or `SUPABASE_PUBLISHABLE_KEY`), not the service key: `/auth/v1/user` is an Auth surface, not a
service-role one. The service key stays in `apikey` only for PostgREST and Storage.

No error status is ever translated into `access_revoked`; only a freshly authenticated explicit revocation is. `401`/`403`/`404`/validation failures are never retried by the client; only transport failures and `503` are, with bounded backoff.

<a id="archive-private-dataset-contract-61-manifest--file-authorization-is-server-side-only"></a>
##### 6.1 Manifest / file authorization is server-side only

The client may not choose a bucket, host, scheme, URL or another user's identity, and it never sees a Storage URL. The backend's `service_role` key stays in the function's environment, is used only in `apikey`/`Authorization` to Supabase, and is never echoed, logged or placed in a response or a redirect target.

<a id="archive-private-dataset-contract-62-streaming-and-bounds-file"></a>
##### 6.2 Streaming and bounds (`/file`)

The backend streams the Storage object (no `arrayBuffer`), enforces the manifest `size` before and during the read, aborts on a `Content-Length` that disagrees with the manifest, on short/long bodies, on timeouts, redirects, disconnects and cancellation, and hashes the stream. A digest mismatch aborts the response rather than returning bytes. Client-side, the app streams into an app-private file, hashes while writing, and re-verifies before commit.

<a id="archive-private-dataset-contract-63-raw-and-decoded-path-handling"></a>
##### 6.3 Raw and decoded path handling

The route takes the path from the URL **after** the fixed `/dataset-delivery/file/` prefix. It rejects if the raw substring contains `%`, `\`, `?`, `#`, control characters, an empty or `.`/`..` segment, or is longer than 512 characters; then it percent-decodes once and re-applies §3; a decoded value that differs from the raw value is accepted only if it still satisfies §3 and has no `%` left. Because §3 forbids `%` and `\` outright, any encoding trick is a 404 rather than a normalization question. The generation segment is validated against §1 before use. Edge runtime normalization is not relied on: the function reads the raw path and applies the rules itself.

<a id="archive-private-dataset-contract-64-method-and-payload"></a>
##### 6.4 Method and payload

Only `GET`. A body, a `Content-Type` other than none, or a query string on any route ⇒ 405/400. No route accepts a user id, email, bucket, storage path or generation override from the caller except the generation segment of `/file`, which must be a retained committed generation.

<a id="archive-private-dataset-contract-7-publisher-contract"></a>
#### 7. Publisher contract

`python3 -m scripts.publish_private_dataset --source <dir> --expected <manifest-path-list> --dry-run | --confirm-publish --expected-epoch <n>`

1. **Validate before staging:** the exact expected path set (no missing, extra, duplicate, symlink, non-regular or unsafe path), schema version (`os.environ["PRIVATE_DATASET_CONTRACT"]` or the flag must equal `1`), per-file/aggregate/count limits, and — when `--semantic-validator` is supplied — the repository's semantic validator over the same tree. A failure leaves the active pointer untouched and exits non-zero.
2. **Stage:** `POST` each file to `datasets/<generation>/files/<path>` with `x-upsert: false`, then read every object back and compare length and SHA-256. Upload the manifest last. Any failure leaves a partial prefix; the exact object names are printed (non-secret) for authorized cleanup, and **nothing is activated**.
3. **Activate:** `service_role`-only RPC `dataset_activate(candidate, actor, expected_epoch)`. The caller reads the current epoch first; a mismatch aborts and reports the observed epoch. The candidate must already be `committed` (step 4).
4. **Commit + verify:** a second `service_role` call marks the fully verified candidate `committed` only if its generation row matches the recomputed manifest digest, file count and total bytes. Activation is refused for a non-committed candidate, so this order cannot be inverted.
5. **Retention:** nothing is deleted automatically. Active + `previous1` + `previous2` are retained, plus any generation inside the documented in-flight grace period; garbage collection is disabled until §11 gates are met.
6. **Secrets:** read `SUPABASE_SECRET_KEY` from the environment only; never printed, logged, put in a URL or a request header other than `apikey`. CI invokes this with `workflow_dispatch`/`push` on `main` only, `permissions: contents: read`, explicit `concurrency`, and no `pull_request_target`; an untrusted PR cannot reach the secret.

<a id="archive-private-dataset-contract-8-android-contract"></a>
#### 8. Android contract

<a id="archive-private-dataset-contract-81-expected-set-and-install"></a>
##### 8.1 Expected set and install

- `DatasetStore.allPaths` (74 files today) remains the expected set. A generation is installable only if its manifest lists exactly that set: no missing, extra, duplicate or unsafe path, schema exactly 1, `g-…` generation pinned for the whole update, every `size`/`sha256` valid, every byte verified while streaming, then the existing semantic/cross-reference validation.
- Installation is staged in an app-private directory and switched with one atomic pointer move; any failure keeps the previous complete generation. There is no CDN fallback and no implicit bundled-asset fallback for protected data (§8.4 records the current bundle limitation).

<a id="archive-private-dataset-contract-82-access-state-machine"></a>
##### 8.2 Access state machine

One account-bound coordinator owns `signed_out`, `checking`, `approved`, `denied`, `unavailable`, plus a separately represented `revocation: access_revoked` event.

- Freshness is measured with `SystemClock.elapsedRealtime()`; a session has an identity (user id + a monotonically increasing epoch). Every check carries its session identity and epoch; a response from an older epoch or another account is discarded and can never unlock, refresh or install.
- Bounds: each `/access` request has a 8 s deadline; `approved` is considered fresh for 30 s and forcibly stale at 60 s. A background recheck runs every 30 s while a protected surface or the overlay is active, so the worst-case observed staleness is 60 s plus one in-flight request (see §11 for the test that pins this).
- Any timeout, transport error, `503`, malformed body or unknown state ⇒ `unavailable`, which locks. `401` ⇒ `signed_out` (locks, keeps data). `403 not_approved` ⇒ `denied` (locks, keeps data). **Only** `403 access_revoked` for the current session escalates to the revocation action.
- Persisting `approved` locally is never authorization; a restart starts `checking` → locked until a fresh server answer arrives.

<a id="archive-private-dataset-contract-83-where-the-gate-applies"></a>
##### 8.3 Where the gate applies

- Entry, foreground resume, account change, widget start, and every 60 s while active (bounded by the schedule in §8.2).
- Destination boundary (`AppNavHost`) **and** the shell (bottom bar/rail hides Heroes/Items/Patch while locked), plus data presentation: while locked, no dataset-derived field, image, count, search result or callback is composed. Home shows only non-dataset content, sign-in and access status; Settings shows only non-dataset content (permissions, access, about) and hides dataset diagnostics.
- Widget: `MainActivity` launch, `WidgetBootReceiver`, `WidgetOverlayService.onStartCommand` (including the null-intent `START_STICKY` restart) and notification actions all consult the same coordinator; the service rechecks on its own schedule and on timeout/denial/sign-out/staleness removes the overlay, clears visible content and stops. A stale async result cannot restart it.
- Revocation deletion: only after a fresh authenticated `access_revoked` for the current session, lock first, stop the overlay, cancel transfers, clear in-memory UI, then delete app-owned `filesDir/mlbb-datasets` and the staged/temp caches inside app-owned paths. Failures are logged without data. This is not secure erasure and cannot remove bundled APK assets or outside copies.

<a id="archive-private-dataset-contract-84-current-limitation-bundled-assets"></a>
##### 8.4 Current limitation: bundled assets

The 74 JSON datasets, portraits and icons remain inside `app/src/main/assets` until the owner approves their removal (handoff §3.3). While they remain, a UI gate does not make those bytes private. `AssetImage` is restricted to bundled-relative or app-private file models (§11) so a dataset string cannot reach an arbitrary scheme/host.

<a id="archive-private-dataset-contract-9-deployment-record-point-in-time--re-verify-before-trusting"></a>
#### 9. Deployment record (point in time — re-verify before trusting)

- Project `gtevquouqrbubcimpnmn`, bucket `default` (private). Two accounts: `ph.server@pm.me` (approved) and `heighxomium@gmail.com` (no approval row). Migration `20261212000000_dataset_test_phase_access.sql` created `dataset_access_test_phase` + the insert-only signup trigger; the schema-1 tables in §5 are added by `20261212000100_private_dataset_generation.sql` and supersede it (the test table is kept, read-only, for the transition and is not the release policy).
- Functions deployed before this work: `dataset-access` (v1), `dataset-test-download` (v1).
- `dataset-delivery` (v1) was created from `scripts/build_private_dataset_function.py`'s bundle of
  `supabase/functions/dataset-delivery/` + `_shared/`. **Reconciled conflict:** the deployment
  connector available to this session creates an *inline single-file* function, so the deployed
  body is the esbuild bundle, not the multi-file source tree. A later edit to any source file must
  be re-bundled and redeployed with `update_edge_function`, and the bundled body must be diffed
  against `esbuild`'s output of the same commit. This is a known tooling limitation, not a second
  implementation: `_shared/` remains the only edited source.
- Test-only direct Storage read policy was dropped; a cached direct response remained readable after removal, which is why no client-direct path exists in this contract.

<a id="archive-private-dataset-contract-10-operations"></a>
#### 10. Operations

<a id="archive-private-dataset-contract-101-publish-a-real-generation-after-the-gates"></a>
##### 10.1 Publish a real generation (after the gates)

1. Build/validate the complete set from trusted `main` (`scripts/validate_assets.py` green).
2. `--dry-run` (prints the generation, count, bytes, manifest digest; uploads nothing).
3. `--confirm-publish --expected-epoch <current>` (stage, verify, commit, activate).
4. Verify: manifest and file requests for an approved and an unapproved account, exact count/hashes, and that the app installs exactly that generation.
5. Record the generation, digest, count, epoch and run id.

`publish-private-dataset.yml` does 1, 3, and part of 4 for you: it validates the tree, refuses a
publish without an `--expected-epoch` matching the live pointer, then after activation runs the
refusal probe and a delivery sweep (`scripts/test_private_dataset_live.py`) that fetches
`/access`, `/manifest` and every `/file` and compares each byte with the checked-in file.
Step 4's last clause — the app installing exactly that generation on a device — is still manual.

<a id="archive-private-dataset-contract-102-restore-or-revoke-an-account-operator-service_role-only"></a>
##### 10.2 Restore or revoke an account (operator, service_role only)

```sql
-- approve / restore
insert into public.dataset_access_approvals(user_id, status) values ('<uuid>','approved')
  on conflict (user_id) do update set status='approved', updated_at=now();
-- revoke
insert into public.dataset_access_approvals(user_id, status) values ('<uuid>','revoked')
  on conflict (user_id) do update set status='revoked', updated_at=now();
-- verify
select user_id, status, updated_at from public.dataset_access_approvals where user_id='<uuid>';
```

After any revocation experiment, restore the approved test account and verify it separately (`select`), even if the experiment failed.

<a id="archive-private-dataset-contract-103-turn-off-the-diagnostics-field-after-a-healthy-publish"></a>
##### 10.3 Turn off the diagnostics field after a healthy publish

`DATASET_DIAGNOSTICS=1` makes a `verification` failure include the status Auth returned. It is
safe (the verification step already failed, so no route ran and no caller reached data) but it
is not meant to stay on. After a publish whose delivery sweep passes end to end, unset it:

```sql
-- an edge function secret, not an APK value: use the project's secret store or the dashboard
-- (this repository's only authenticated deployment path is the connector, which cannot run here)
```

Then confirm with a request that has no `x-diag-key`: a forced verification failure must come
back as exactly `{"status":"unavailable","reason":"verification"}` with no `upstream`.

<a id="archive-private-dataset-contract-104-roll-back-a-generation"></a>
##### 10.4 Roll back a generation

Read the pointer, then `select public.dataset_activate('<previous1>', 'operator:<name>', <observed_epoch>)`; verify byte availability of the target before and after; confirm the audit row with `action = 'rollback'`.

<a id="archive-private-dataset-contract-11-verification-matrix-each-line-maps-to-a-named-test"></a>
#### 11. Verification matrix (each line maps to a named test)

| Contract area | Automated test |
|---|---|
| §1/§3 generation and path grammar, limits, manifest canonical form | `scripts/tests/test_private_dataset_manifest.py` |
| §4 shared vectors across Python/TS/Kotlin | `scripts/tests/test_private_dataset_contract.py` (+ `supabase/functions/tests/contract.test.mjs`, `app/src/test/.../PrivateDatasetContractTest.kt` read the same fixtures) |
| §5 RLS, grants, insert-only trigger, revocation precedence, epoch CAS | `supabase/functions/tests/dataset-delivery.test.mjs`; live SQL assertions are run ad hoc against the project (there is no committed `test_private_dataset_backend.py`) |
| §6 access/manifest/file, errors, headers, no-store, bounds | `supabase/functions/tests/dataset-delivery.test.mjs`; live refusals via `scripts/test_delivery_endpoint.py` |
| §7 publisher validation, manifest-last, no activation on failure | `scripts/tests/test_publish_private_dataset.py` |
| §8 state machine, epoch/session, freshness, deletion rules | `app/src/test/.../DatasetAccessCoordinatorTest.kt` |
| §8.2/§8.3 gate coverage, locked Home/Settings, widget stop | `app/src/test/.../AccessGatingTest.kt`, `PrivateDatasetInstallerTest.kt`, `AppShellLockTest.kt` |
| Live delivery after a publish: `/access`, `/manifest`, every `/file` byte, plus inactive/unsigned/unapproved refusals | `.github/workflows/publish-private-dataset.yml` ("Fetch the published generation the way a device would") → `scripts/test_private_dataset_live.py`, with offline tests in `scripts/tests/test_private_dataset_live.py`. Skips, rather than passing, when no approved test password is configured; the device check below is then the remaining proof. |
| Revocation with the same token, and restore | The approval row is read per request (`approvalFor`), so revocation takes effect on the next request with no session change; exercised by `DatasetAccessCoordinatorTest.kt` offline. There is no committed live workflow for it. |

The device check is still required: no automated test here signs in as a person on a phone,
installs a generation over the network and renders it.


<a id="archive-release-publisher-pin-audit"></a>
## Consolidated record: `release-publisher-pin-audit.md`

> Preserved from `release-publisher-pin-audit.md` during the documentation consolidation on 2026-12-12.
> This is a reference record, not new verification or approval. Original status statements,
> line-number citations and proposed workflows describe their original point in time.

<a id="archive-release-publisher-pin-audit-source-release-publisher-and-embedded-pin-audit"></a>
### Source release-publisher and embedded-pin audit

<a id="archive-release-publisher-pin-audit-changes-and-scope"></a>
#### Changes and scope

The source `release.yml` legacy `build_release` input and entire `build-release` job are removed, including its version allocator, signing-secret access and `gh release create`. Local Gradle release builds remain possible. CI, dataset updates, opt-in private debug diagnostic artifacts and public JSON sync remain. Before script grouping, JSON sync was compared byte-for-byte against the Phase A state. The subsequent directory reorganization updates only its script paths/module commands; the JSON sync gates and publication scope are preserved.

All eight local workflow files were searched for Android release tasks and GitHub release publication. The corresponding eight remote workflow registrations were also enumerated read-only. The legacy job was the only identified Android release publisher in these source workflows. Other contents-write jobs support dataset commits or branch deletion; the private dataset publisher is not an APK publisher.

This is not proof that external processes cannot publish. PAT holders, GitHub Apps, authorized people, external CI and workflows in other repositories can potentially publish independently. Those must be inventoried by the owner. Old workflow revisions may also be dispatched on old refs by authorized users. Removal takes effect for the updated workflow revision after merge; it is not a repository-wide server-side publication lock and does not revoke credentials or cancel old runs. No such settings or credentials were changed.

<a id="archive-release-publisher-pin-audit-what-the-current-hardening-gate-actually-proves"></a>
#### What the current hardening gate actually proves

`scripts/security/hardening_lanes.py::_pinned_signer_cert` reads **only** `os.environ['EXPECTED_CERT_SHA256']`. It checks for a nonempty 64-character hex value. It does not read signer certificates, BuildConfig/DEX constants or native pin data from the APK. The output/help now states this explicitly. Existing ZIP entry checks prove only that both `libsentinel.so` entries exist, not their pin values or enforcement logic. R8 mapping and manifest-debuggable checks are independent checks, not signer authorization.

<a id="archive-release-publisher-pin-audit-finished-apk-reliable-checks-and-limitations"></a>
#### Finished APK: reliable checks and limitations

1. Run Android SDK `apksigner verify --verbose --print-certs` on the exact final APK and compare the parsed signer certificate SHA-256 against an independently approved certificate fingerprint. Fail on tool errors, unrecognized output, unexpected extra signers or an unapproved signer. Compare the certificate digest, not the public-key digest. Do not derive the approval solely from the keystore used by the build. This verifies the APK signature and signer identity, **not the embedded application pin**.
2. Extract the manifest application ID, version name and version code from that same APK, rather than trusting build environment variables. For sideloading the approved pin should match the actual APK signer; Play's installed signer is a separate distribution consideration.
3. The Kotlin pin starts as `BuildConfig.EXPECTED_CERT_SHA256`. R8 may inline, rename or eliminate the original field/class, so finding a matching DEX string is only corroboration. Absence of that field or a simple string-search result cannot prove enforcement.
4. Native `sentinel.cpp` defines a 64-byte `kObfPin`, XOR-encoded at compile time using `SENTINEL_SALT`; each ARM ABI has its own binary. Salt comes from versionName's Java hash and versionCode in Gradle, using wrapping unsigned 32-bit arithmetic. CMake builds with `-O2` and hidden visibility; the optimizer may change storage/code layout. There is no stable exported pin getter or verifiable record format. A raw byte search for a recomputed encoding is not reliable proof of the pin used by execution. Checking only one ABI is insufficient.
5. Stronger evidence requires reviewed per-ABI native disassembly/data-flow analysis of the extracted libraries, or a deliberately designed, independently validated artifact inspection interface plus behavioral tests. A future inspectable pin record alone would prove record contents, not that executable code uses them. Do not call the current gate embedded-pin verification.
6. Behavioral installation/launch tests can corroborate a specific device/ABI path, but are not a universal static proof. The native code deliberately treats the public test key as report-only and permits signer parse failures; it is not a fail-closed release-authenticity verifier. Host tests compile the source separately, not the final packaged ARM libraries. No APK was built, re-signed or installed for this investigation.

<a id="archive-release-publisher-pin-audit-pending-gates-and-historical-audit"></a>
#### Pending gates and historical audit

The highest distributed versionCode remains unknown. Ten historical release APK assets were inventoried, but downloads redirect to a host unavailable in this workspace; no manifests were inspected. Distribution outside GitHub is unconfirmed. No baseline or production allocation is established here.

The runner agent may prepare its reviewed preflight and release design, but allocation/signing/publication stay blocked pending the verified baseline, legacy/external publisher coordination, independent signer approval and explicit test-release approval. This document does not authorize release execution.
