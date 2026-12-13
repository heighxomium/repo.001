# Exhaustive `app/` review — new findings vs `docs/temp/temp.rep.1212.md`

- **Date:** 2026-12-13 · **Branch:** `arena/eb5c6fd4-repo-001` (base `e26d65e`)
- **Method:** drafnir skill-driven review. Skills installed from `Heighxomium/repo.cdn` (47 indexed, pinned `0f653b5`, 24 cached via `drafnir get`) and applied as review criteria across Compose UI/UX, accessibility, Android/Kotlin, security/privacy, storage/networking, data validation and testing: stable list keys, single source of truth per state, bounded/cancellable I/O with injectable seams, no hardcoded user-visible strings, semantic theme tokens with contrast, atomic last-known-good installs, structured credential-free logs, narrow R8 keeps, honest verification status.
- **Scope:** every Kotlin file under `app/src/main` (85 files / 19,395 lines: all of `ui/`, `ui/screens`, `ui/widgets`, `ui/model`, `ui/model/access`, `ui/navigation`, `ui/viewmodel`, `ui/components`, `ui/theme`, `security/`), plus `AndroidManifest.xml`, `build.gradle.kts`, `proguard-rules.pro`, backup rules; test sources consulted for coverage gaps.
- **Dedup baseline:** every P1/P2, the second-pass addendum, design follow-ups and the consolidated private-dataset contract in `docs/temp/temp.rep.1212.md` (586 lines) were loaded first; each candidate below was checked against it (line refs to that report noted as `rep.1212:<line>`).
- **Verification limit:** no Java/JDK in this environment — Gradle build/tests cannot run (same limitation as the baseline report). All findings are from static reading; each cites file:line so it can be re-checked or regression-tested.

---

## New findings

### F1 (P2) — Cold start always discards the saved playstyle; state is never re-validated after the dataset loads

**Evidence**

- `MainActivity.kt:66` calls `appViewModel.loadPreferences(this)` inside `onCreate`, before the dataset is loaded (the approval collector that runs `gameDataRepository.load()` only fires on a later `AccessState.Approved` emission — cold start always begins `CHECKING`).
- `AppViewModel.kt:105-108` (`loadPreferences`): `validTypes = RoleTypes.typesFor(validRole, currentGuides())` is **empty** at that moment, so `validType = savedType.takeIf { it in validTypes } ?: validTypes.firstOrNull().orEmpty()` evaluates to `""` — the saved `last_role_type` is dropped from state on every cold start (the preference file itself is not overwritten).
- `AppViewModel.kt:152-155` (`refreshDataState()`) only applies `withDataSummary` — it never re-validates `selectedRoleType`. `AppRoot.kt:115-116` also calls `loadPreferences`, but it early-returns at `preferencesLoaded` (`AppViewModel.kt:100`), which `MainActivity` already set.
- Nothing else calls `selectRole`/`selectRoleType` (the only re-validating paths) until the user touches a dropdown/chip.

**Impact** — on every cold start until the user re-picks a playstyle:

1. Home's Playstyle dropdown renders the blank sentinel (`—`) instead of the remembered archetype.
2. The briefing content falls back to `guide.types.firstOrNull()`, so the user sees a *different* archetype's win conditions/picks than the one they chose — contradicting the documented behavior ("last position/playstyle remembered", `docs/main/history.md:16`; the Knowledge Base Quick-Start also tells users the choice persists).
3. Auto-start / Launch Widget passes `roleType=""`; `WidgetOverlayService.kt:113-117` resolves it to the **first** archetype, so the overlay can open a different playstyle than the one the user saved.

**Why tests don't catch it** — `AppStateAndNavigationTest.kt:92-113` constructs `AppViewModel` with a provider whose `currentGuides()` already returns the fixture guides *before* `loadPreferences` runs; the production ordering (empty → loaded, never re-validated) is never exercised. No test asserts `selectedRoleType` after a late guide load.

**Recommendation** — re-run validation when data becomes ready (e.g. in `refreshDataState()` or an `AppRoot` effect keyed on `isDataReady && preferencesLoaded`), or make `loadPreferences` take guides from a deferred source and invoke it after the first successful `load()`. Add a regression test with a provider that returns `emptyMap()` first and guides only after a later load.

---

### F2 (P2) — `AssetImage` passes dataset-supplied `http(s)`/`file`/`content` URLs straight to Coil; contradicts the contract claim quoted in rep.1212

**Evidence**

- `ui/screens/AssetImage.kt:29-38` — `assetModel()` **explicitly returns** any `http://`, `https://`, `file://`, `content://` string unchanged; only other strings become `file:///android_asset/…`. `HeroImage` (`:76`) and `ItemImage` (`:97`) feed it `hero.image` / `item.image` raw.
- The fields are parsed without any scheme/host validation: `JsonLoader.kt:421-422` (`image`/`portrait`) and `:559`.
- `DatasetStore.validate` checks versions, dates, id parity and cross-references — it never inspects `image`/`portrait` values (grep of `DatasetStore.kt` for `image|portrait|scheme|http`: no matches).
- No test pins scheme handling: grep of `app/src/test` finds no `assetModel`/scheme test (only URL constants in `EndpointWiringTest`).
- `rep.1212:458` states as contract: *"`AssetImage` is restricted to bundled-relative or app-private file models (§11) so a dataset string cannot reach an arbitrary scheme/host."* The code does the opposite for `http(s)` (arbitrary host) and `file`/`content` (not app-private assets).

**Impact** — a downloaded generation (or any future producer bug) that carries `"image": "https://tracker.example/x.png"` makes every render of that record issue a network request from the client — leaking usage/IP to a dataset-chosen host and bypassing the offline/no-beacon posture; `file://`/`content://` values read arbitrary local URIs into the UI. Today's bundled assets contain only relative paths and `scripts/datasets/build_image_assets.py` validates `https` hosts at build time, so this is a broken/absent *client-side* control, not an observed live defect.

**Recommendation** — enforce the contract in `assetModel()` (allow only bundled-relative paths; drop/ignore absolute schemes for dataset-supplied fields, or maintain an explicit host allowlist if remote images are intended), and add a unit test pinning rejected schemes. Alternatively amend contract §8.4/§11 and rep.1212:458 to describe the actual four-scheme pass-through.

---

### F3 (P3) — Auth `Working` state never exits after success: the gate shows "Contacting the server…" forever; `AuthUiState.AwaitingApproval` is dead

**Evidence**

- `DatasetSessionManager.kt:80`, `:99`, `:177` set `AuthUiState.Working` (signIn, signUp, and `adopt()` during `restore()`).
- The **only** other writers are failures (`Error`, lines 77/85-89/96/104-108) and sign-out (`SignedOut`, lines 60/118/186). On the success path nothing ever replaces `Working` — grep for `AuthUiState.` assignments confirms it.
- `DatasetRuntime.kt:73-81` maps `authState is Working` → `mergeAccessUiState(authWorking = …)`.
- `screens/AccessGateScreen.kt:104-112` renders the spinner card whenever `authWorking`; `:101` hides the sign-in form while working.
- `DatasetSessionManager.kt:18` — `data object AwaitingApproval : AuthUiState` is declared and never referenced anywhere in `app/src` (main or test): a state that was clearly meant to represent "signed in, waiting for the approval answer" is unreachable.
- No test drives `DatasetSessionManager` at all (grep of `app/src/test` for `SessionManager|SupabaseAuth|authState`: empty); `AccessGatingTest` passes `authWorking` as an explicit literal.

**Impact** — after any *successful* auth operation, `authWorking` stays `true` for the life of the process unless an error or sign-out occurs. Whenever the approval answer is `DENIED` or `UNAVAILABLE` (revoked account, offline), the locked screen shows a permanent "Contacting the server…" spinner next to the denial/unavailable card — and the sign-in form stays hidden (`requiresSignIn && !authWorking`). Misleading UI on exactly the failure screens users hit; Retry/Sign-out remain usable, hence P3.

**Recommendation** — on a completed check after success, set a terminal state (`AwaitingApproval` while the check is in flight, then clear to a non-working state on any terminal `AccessState`). Add a test asserting `authWorking == false` after a successful signIn+check for Denied/Unavailable/Approved outcomes.

---

### F4 (P3) — The 30 s recheck tick can clobber a concurrent merge emission (compounds F3)

**Evidence** — `DatasetRuntime.kt` runs two coroutines on `Dispatchers.Default` (concurrent threads):

1. `:73-81` — `combine(coordinator.state, session.authState)` collector writes the fully merged value.
2. `:86-92` — the freshness tick does `val current = uiAccess.value; uiAccess.value = current.copy(phase = phaseOfAccess(coordinator.snapshot()))` every `RECHECK_INTERVAL_MILLIS` = 30 000 (`DatasetAccessCoordinator.kt:48`).

If the tick reads `current` before a merge write and writes after it, the merged `authWorking`/`authMessage` are reverted to the pre-merge values (phase itself re-derives and self-heals within one tick, but `authWorking`/`authMessage` only heal on the *next* coordinator/auth emission — which, in the stuck-`Working` case of F3, never comes).

**Impact** — rare interleaving (microsecond read→write window) but real: can keep the sign-in card hidden / spinner shown incorrectly until an unrelated access emission. With F3 fixed the blast radius shrinks to one tick.

**Recommendation** — make the tick derive from the same merge function (re-run `mergeAccessUiState` with the current coordinator snapshot + current auth state) instead of `copy(phase=…)`, or serialize both writers on one dispatcher/actor.

---

### F5 (P3) — `WidgetOverlayService` lateinit race: `onCreate` can `stopSelf()` before `dataSnapshot` is assigned

**Evidence** — `WidgetOverlayService.kt`:

- `:42` `private lateinit var dataSnapshot: GameDataSnapshot`
- `:76-80` `onCreate`: if `!runtime.isApprovedNow()` → `stopSelf()` and **return before** `dataSnapshot = repository.snapshot` (`:86`).
- `:104-107` `onStartCommand` re-checks approval independently; if approval is now current it proceeds to `:115` / `:132` (`dataSnapshot.guides`).

`stopSelf()` during `onCreate` does not cancel the already-queued start request, so `onStartCommand` still runs. If the background recheck (Default dispatcher) flips approval to current between the two checks, `onStartCommand` dereferences the uninitialized `dataSnapshot` → `UninitializedPropertyAccessException` → service crash (overlay fails to start until next attempt).

**Impact** — narrow window (framework dispatch gap between `onCreate` and `onStartCommand` vs. a recheck completing), but the crash path is real and the fix is trivial. Adjacent to — but distinct from — the documented boot-receiver approval race (`rep.1212` P2), which concerns the receiver returning before an answer exists.

**Recommendation** — assign `dataSnapshot` unconditionally (it is just `repository.snapshot`, safe when locked) or guard `onStartCommand` with `::dataSnapshot.isInitialized` (stop + return otherwise).

---

### F6 (P3) — Guide load failures are silent: no log, no diagnostics record

**Evidence** — `model/Guides.kt:204-393`: `GuideLoader.load` wraps the whole parse in `runCatching { … }.getOrNull()` (`:393`) with **no** `onFailure`, no `Log`, and no `DatasetDiagnosticsCollector` record — unlike `JsonLoader`, which logs and records (`JsonLoader.kt:508`, `:731`).

**Impact** — a corrupt `guides/<role>/meta.json` (or a type file) silently drops the whole role guide. The Home missing-guide card appears, but the Settings diagnostics card ("records the tolerant readers skipped") never explains why, and logcat is empty — the exact invisibility the diagnostics feature was built to remove (`DatasetDiagnostics` KDoc: "a skip now names the file, the record and the contract that failed").

**Recommendation** — route `onFailure` into `Log.e` + `diagnostics.recordFileFailure("guides/<role>/…", …)` the way `JsonLoader` does (thread the collector through `GuideLoader.loadAll`).

---

### F7 (P3) — Bubble can be dragged to the bottom half but only ever restored to the top half

**Evidence**

- Drag: `widgets/JetOverlay.kt:304` (`moveWindow`) clamps `params.x` only for the expanded card; `params.y = initialY + delta` has **no y clamp** — the bubble can be dropped anywhere on screen.
- Save: `:288-292` persists that full position; `ScreenProfiles.kt:79` documents the y fraction as running `0 to 1` (full height).
- Restore: `clampedOffset` (`:85-86`) clamps `y.coerceIn(0, screenHeightPx / 2)` and is applied on every `show()` (`:492`) and rotation (`:495-496`).

**Impact** — a bubble the user drags to the bottom (thumb-reachable) jumps to the vertical middle after every overlay restart, service restart, or rotation into an orientation with a saved spot. Save semantics (0–1) and restore semantics (0–0.5) disagree; the clamp comment justifies only the off-screen case, which `0..height` would cover.

**Recommendation** — either clamp the drag to the same range the restore enforces, or restore with `0..height - bubbleHeight`. Pick one range, document it in `ScreenProfiles`, and add a round-trip test (`save → clampedOffset` identity for in-range positions).

---

### F8 (P3) — Large hardcoded-English surface contradicts the localized-string criterion (partially localized app)

**Evidence**

- 166 `R.string.` call sites coexist with ≥30 single-line `text = "` literals plus many multi-line/hardcoded labels, e.g.: `SecuritySection.kt` ("SECURITY & INTEGRITY", "Checking…", "Run checks again", `signalLabel`/`signerLine` verdict strings, lane details), `PatchNotesScreen.kt` (`PatchTab` labels "Current/Advanced/Nov 01", "Highlights", "HERO CHANGES (…)", "Testing Only", empty-state copy), `KnowledgeBaseScreen.kt` ("Knowledge Base", "Tap Back for all topics", "…reference guides for MLBB mechanics", "Topic X of Y"), `ItemsScreen.kt` (`ItemSort` labels), `AccessGateScreen.kt:204+` (submit enabled-state copy is resource-based but error strings live in `DatasetSessionManager` as literals, `:77/:85-89`), `Guides.kt:386` (`buffsLabel` "Blessings"/"Retribution"), `DatasetUpdateCard`/`SettingsSections`/`HomeSections`/`HeroesScreen` chips, sorts, filters and a11y `contentDescription`s ("Collapse security details" etc.).
- Only `res/values/strings.xml` exists (no other locale; `values-night` holds themes only), so nothing is currently *untranslated* — but any future locale cannot cover this surface, and the mixed approach means two copy systems to maintain.
- `rep.1212` contains no localization finding (grep `localiz|hardcoded|stringResource`: empty), and its addendum explicitly notes "no additional distinct UI defect was validated" for the frontend pass.

**Recommendation** — decide one strategy (English-only app → document it; otherwise migrate user-visible literals to `strings.xml`, starting with Settings/Home/AccessGate/Heroes chrome and all `contentDescription`s). At minimum, move error strings out of `DatasetSessionManager` so auth copy is resource-driven like the rest of the gate.

---

### F9 (P4) — `DatasetStore.versionStatuses()` fully re-parses ~25 JSON files to read one date field

**Evidence** — `DatasetStore.kt:104-126`: for each of the 9 file groups it `readText()`s the primary root, then for **every sidecar path** `readText()`s and constructs a `JSONObject` just to read `updated`. Triggered from `DatasetUpdateCard.kt:76` on every expand of the update card (on `Dispatchers.IO`, so not a jank issue).

**Impact** — wasteful I/O + parse (≈ the whole 2 MB generation) per card expand; grows with the generation. Not in `rep.1212`.

**Recommendation** — read only the date key (stream scan or cache parsed `updated` per path with a file-mtime guard).

---

### F10 (P4) — Sign-in form submits blank input without client-side validation or a disabled submit

**Evidence** — `AccessGateScreen.kt:171-215`: `SignInCard` passes raw `email`/`password` to `onSignIn`/`onSignUp`; `AppButton` is never disabled for empty fields. Server-side/pre-check messages exist (`DatasetSessionManager.kt:77/:96`), so the result is an error card for an obviously empty form rather than a defect in handling. (Distinct from the documented `rememberSaveable` password P2, which is about *saving*, not validation.)

**Recommendation** — disable submit until `email.isNotBlank() && password.length >= 6` (and mirror the regex), or validate inline before dispatch.

---

### F11 (P4) — Dataset update is installed but never applied in-process; UI tells the user to force-stop

**Evidence** — `DatasetUpdateCard` reports an installed generation and instructs "force-stop … to apply"; `GameDataRepository.load()` early-returns when already loaded, and nothing else reloads the repository after `PrivateDatasetInstaller.update()` succeeds in-session.

**Impact** — disclosed in the UI, so not hidden — but the app downloads/validates/commits a new generation and then keeps rendering the old one until process death. Worth a deliberate decision (reload on next approval emission / expose an explicit "Restart to apply").

---

### F12 (P4) — Broad R8 keep of the whole widgets package

**Evidence** — `proguard-rules.pro:8`: `-keep class com.mlbb.plus.ui.widgets.** { *; }` (all classes, all members). `JetOverlay`/`OverlayLifecycleOwner` are instantiated statically from `WidgetOverlayService`, which is itself kept (`:5`), so R8 would trace them; the manifest-entry argument in the comment (`:7`) does not require a package-wide wildcard. Navigation `@Serializable` keeps are appropriately targeted.

**Impact** — forfeits renaming and member shrinking across the overlay package (size + reverse-engineering surface); conflicts with the narrow-keeps criterion. Not in `rep.1212`.

**Recommendation** — verify with an R8 run (not possible here — no Java) and narrow to the classes actually created reflectively, if any; keep the comment honest about why each keep exists.

---

### F13 (P4) — Stale `AndroidManifest.xml` comment: "Core app use stays offline"

**Evidence** — `AndroidManifest.xml:11-12`: `<!-- Optional user-triggered refresh for the bundled JSON datasets. Core app use stays offline. -->` above `INTERNET`. Since private delivery, **every launch** requires network (session restore, access check, approval recheck, updater) and locked screens are network-dependent.

**Recommendation** — update the comment to reflect required-per-launch networking (docs accuracy; the report's own "stale docs vs private delivery" theme).

---

### F14 (P4) — `AppButton` loading/disabled styling uses default disabled container with an `onPrimary`-colored spinner

**Evidence** — `components/AppComponents.kt:98-113`: the gold gradient background is applied only when `enabled && !loading`; otherwise Material 3's default disabled container paints, while the loading spinner is hardcoded `color = MaterialTheme.colorScheme.onPrimary` (the *enabled* content color) instead of the disabled content color.

**Impact** — spinner/text contrast on the grey disabled pill is off-token (worst in light theme where `onPrimary` is dark-on-light-grey vs. the design intent). Cosmetic.

---

### F15 (P4) — `build.gradle.kts` comment documents the wrong override property name

**Evidence** — `app/build.gradle.kts:175`: comment says override with `-PdatsetApiBase=...` (missing "a"); the actual property read at `:176` is `datasetApiBase`. Anyone copying the comment gets a silent no-op (the default base is used).

---

## Addendum to a known finding (same root cause — NOT counted as new)

**A1 — The destination-level lock layer is unreachable; `HomeScreen.hasDatasetAccess` is a never-read parameter.**
`rep.1212` P2 "locked Settings not composed" documents that `AppRoot` replaces the entire `AppNavHost` with `AccessGate` while locked (`AppRoot.kt:226-239`). Consequences the report does not spell out, all confirmed:

- `AppNavHost.kt:80-88` computes `canShowDataset` and builds a `LockedDestinationSlot`, and every protected destination wraps content in `Protected(canShowDataset, locked)` — but `AppNavHost` only composes when `canShowDataset` is already true, so `canShowDataset` is a constant `true` inside it and the `Protected`/`LockedDestination` machinery (incl. its KDoc "restored back stacks and deep links land here too", `AccessGateScreen.kt:221-224`) can never fire in production.
- `HomeScreen.kt:62` declares `hasDatasetAccess: Boolean = true` and **never reads it** (grep: single occurrence; no test references it either) — the "locked Home" branch the parameter implies does not exist.
- Net: no security hole (the shell gate is strictly stronger), but comments claim a per-destination enforcement (contract §8.3 wording in `AppNavHost.kt:77-79`) that cannot occur, and the dead layer will confuse the fix for the known P2 (when Home/Settings are kept composed while locked, this layer must become real — or be deleted deliberately).

---

## Candidates reviewed and excluded as already documented (dedup vs `rep.1212`)

| Candidate | Why excluded |
|---|---|
| `PrivateDatasetInstaller` dead `generationDir` + all-files-in-memory buffering | Documented verbatim as P2 (`rep.1212:101-107`: "creates a staging directory but does not write file responses into it") |
| `rememberSaveable` password, sign-in card unmount | P2 (`rep.1212:111-115`) |
| Main-thread session restore / dataset parsing in service & Activity | P1 / P2 (`rep.1212:45-49, 95-99`) |
| Boot-receiver approval race | P2 (`rep.1212:77-79`) |
| Locked Settings tab not composed; `access == null` fail-open in Settings | P2 (`rep.1212:85-91`) — see addendum A1 for the new detail |
| Updater log lines as a logging concern | Documented rationale in report/code |
| POST_NOTIFICATIONS never requested | Documented (`setup.md:102`, `history.md:577`) |
| `WidgetBootReceiver` roleType default / service fallback | Documented (service fallback at `WidgetOverlayService.kt:113-117`) |
| Atomic-install, whole-file buffering, APK-bundle fallback, stale docs vs private delivery, mutable third-party action pin, Rone attribution | All listed P2s / addendum items |
| DatasetRuntime `retry()` reaching sync refresh on main thread | `rep.1212:47` |

## Candidates investigated and retracted (my own earlier suspicions, disproven)

- `HeroDetailScreen.academyMeta` "dead variable" — it gates the ApiSourceLink (`HeroDetailScreen.kt:665-669`); used.
- `AppButton` "transparent container when disabled" — M3 `disabledContainerColor` still paints; only the gradient is skipped (residual nit recorded as F14).
- Bottom-bar taps while locked crashing navigation — the bottom bar is part of `AppShell`, which is not composed while locked; no path exists.
- `KnowledgeBaseScreen.entries.first()` crash — `KnowledgeBaseData.entries` is a compile-time non-empty list.

## Areas reviewed with no new findings (beyond the above)

MainActivity, MLBBPlusApplication, GameDataRepository, GameDataSnapshotGate, AppRoot/AppShell/AppNavHost/AppNavigator/AppNavigationState/AppRoute, AccessGate(+Screen), DatasetRuntime/Coordinator/SessionManager/AuthClient/ApiClient/SecureSessionStore/AccessState/AccessUiState, DatasetStore (atomic install + validation), DatasetUpdater, PrivateDatasetInstaller/Contract/Eraser (post-dedup), GameDataRepository, JetOverlay (drag/teardown/dismiss — F5/F7 aside), ScreenProfiles, FloatingGuide (`visibleSlot` correct), GuideModel (objective state machine), GuideControls, OverlayWidgets, EnemySpellTracker (restore decodes defensively), WidgetLayout, LaneRing, MiniSpellCluster, UiKit, all `security/*.kt`, AndroidManifest/backup rules, build.gradle.kts, proguard-rules, theme (`AppColorTokens` documents WCAG contrast), navigation, JsonLoader (tolerant readers + diagnostics), Models/Guides/KnowledgeBase/CatalogStatus/HeroTier/ItemBuildTree (cycle + depth guards)/ItemUsageSummary/GameData/DatasetDiagnostics, and the screens layer (Heroes/HeroesList/HeroDetail/Items/ItemDetail/PatchNotes/KnowledgeBase/Academy/Security/Settings/DatasetUpdateCard/Home/BackgroundStart/FloatingGuideSettings), plus test sources for coverage gaps (56 test files; noted masking in F1, F3).

**Verification status:** static review only — Gradle build/tests not run (no Java in environment), same limitation recorded in `rep.1212`. Findings F1, F3, F5, F7 are each reproducible with a focused unit/Compose test as described in their recommendations.
