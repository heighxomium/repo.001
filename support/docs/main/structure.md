# Project structure and runtime map

## 1. System overview

```
upstream data ──(producers, CI or laptop, network)──▶ bundled JSON (app/src/main/assets) ──commit──▶ APK: bundled generation
                                                                                                        │
                     supabase.yml: publish ────▶ Edge function (/access /manifest /file)              ▼
                                        ▲                                    │              DatasetStore (active generation, else bundled)
                                        │                                    ▼                          ▲
                                        └──────── session token ── Settings ▸ update all ▸ DatasetUpdater ┘
                                                                    (approved account only)

                                                                                 │
                                                                                 ▼
                                                               AssetGameDataRepository
                                                                      (immutable snapshot)
                                                                                 │
                                             ┌───────────────────────────┼───────────────────────────┐
                                             ▼                           ▼                           ▼
                                        Compose screens            Floating overlay            Validator at install
```

Two hard boundaries:

- **Producers never run on the device, and the device never calls a third-party API.** The one third party the sign-in path touches is Google, and the app still makes no request to it: "Continue with Google" asks Android's Credential Manager for an ID token, and `DatasetAuthClient` exchanges that token with Supabase Auth (`grant_type=id_token`), which verifies it server-side. The runtime network clients are the account gate (`DatasetAuthClient` → Supabase Auth), the approval check (`DatasetApiClient` → the Edge function's `/access`, at launch and every 30 seconds) and `DatasetUpdater` → `PrivateDatasetInstaller`, which asks the same function for the active generation and fetches every file from it with the account's session token. There is no public dataset URL in the client: `support/scripts/tests/test_sync_cdn_assets.py` fails the build if one reappears. Because of the second of those the app has **no offline mode**: a launch that cannot reach the backend stays locked, however complete the bundled dataset is ([`overview.md` §5.4](overview.md#54-access-decides-whether-the-data-is-shown)).
- **All data is immutable after load.** `AssetGameDataRepository` publishes one `GameDataSnapshot`; the activity passes that captured snapshot into screens and the service uses the shared repository for launch-time guide validation. `GameData` remains a compatibility facade, not a production screen/service data source.

## 2. Repository map

```
app/
  build.gradle.kts              single module; SDK 37.1/29/36, R8 + shrink, signing lanes, sentinel pin, NDK/CMake
  proguard-rules.pro            R8 keep rules
  keystore/                     committed TEST release key (public password) used when KEYSTORE_PATH is unset
  src/main/
    AndroidManifest.xml         application, MainActivity (launcher + the mlbbplus://auth/reset recovery
                                filter), WidgetOverlayService, WidgetBootReceiver, backup rules
    cpp/                        sentinel.cpp + CMakeLists.txt → libsentinel.so (signer/package re-check at load)
    assets/                     1,130 files: 75 JSON datasets + 1,055 WebP images (see data.md)
    java/com/mlbb/plus/
      MLBBPlusApplication.kt    first gate: Sentinel.arm() + IntegrityGuard.assertUntampered()
      security/                 IntegrityPolicy, IntegrityGuard, IntegrityChecks, IntegritySignals, Sentinel,
                                RootDetector, PlayIntegrity (deferred), IntegrityConfig
      ui/
        MainActivity.kt         Android entry point only: edge-to-edge, launch gate, repository load, overlay intent,
                                Google sign-in (Credential Manager — the one call that needs an Activity context)
        AppRoot.kt              MLBBPlusApp — the composition root: theme, effects, shell + destination graph
        BackgroundStartSettings.kt (+ BackgroundStartProbes.kt), FloatingGuideSettings.kt, WidgetBootReceiver.kt, WidgetOverlayService.kt
        navigation/             AppRoute.kt (sealed routes + AppTab), AppNavigationState.kt (pure route matching),
                                AppNavigator.kt (every navigation + the detail-id guard), AppShell.kt (bottom bar /
                                rail / insets / breakpoint), AppNavHost.kt (the destination graph)
        viewmodel/AppViewModel.kt
        model/                  Models.kt (hero data classes + RoleTypes + fallback patch constants), AcademyModels.kt, ItemAndPatchModels.kt, JsonLoader.kt (tolerant JSON reader) + JsonLoaderSidecars.kt + JsonParsingHelpers.kt,
                                HeroTier.kt + CatalogStatus.kt (typed tier/status/recipe vocabulary),
                                DatasetDiagnostics.kt (what a load could not use),
                                access/ DatasetRuntime.kt (the one access stack), DatasetSessionManager.kt + AuthUiState.kt
                                (session + account lifecycle), DatasetAuthClient.kt (Supabase Auth),
                                GoogleSignInNonce.kt (per-attempt nonce + the SHA-256 Google signs),
                                AccountLifecycle.kt (reset-link parsing),
                                DatasetAccessCoordinator.kt, DatasetAccessUiState.kt, SecureSessionStore.kt,
                                GameData.kt (compatibility facade), GameDataRepository.kt (loading, immutable snapshot),
                                DatasetStore.kt + DatasetValidator.kt (manifest, generations,
                                install validation), DatasetUpdater.kt, DownloadTrace.kt (the download
                                log's line format), DownloadLogStore.kt (its bounded ring file),
                                Guides.kt, KnowledgeBase.kt, ItemBuildTree.kt, ItemUsageSummary.kt
        Diag.kt                 the app's only route to logcat: one tag per area (GameData, Overlay,
                                Dataset), lambda messages, `BuildConfig.DEBUG` around v/d
        CrashLog.kt             the last crash, written to crash-log.txt before the process dies, then
                                handed to the handler it replaced
        Diagnostics.kt          the bounded clipboard blob a bug report is made of (version, device,
                                integrity verdict, download log, last crash)
        components/             AppComponents, AppFormControls, ExplorerControls, UiKit, LaneIcon (shared lane emblem + key normalization),
        state/                  AccessUiState (DatasetAccessUiState, AccountUiState, AccountFailure, AccountNotice, AccountActions),
                                CredentialValidation (shared email/password predicates)
        screens/                Home (+ HomeSections, HomePlanCard, HomeBriefingSection, HomeExploreSection, HomeTimelineSection), Heroes, HeroDetail (+ HeroDetailBuildsTab), Items, ItemDetail (+ ItemDetailTabs), PatchNotes (+ PatchNotesFormatting, PatchNotesSections, PatchNotesMetaSections), Settings (+ SettingsSections, SettingsSubScreens, SettingsSetupCards), AccessGate (+ AccessGateSections, AccessGateSignInCard),
                                DatasetUpdateCard, SecuritySection, KnowledgeBase (+ KnowledgeBaseCards), AssetImage, AcademyComponents (+ AcademyCharts),
                                HeroTierBadge; each large screen keeps sibling `<Feature>*.kt` files holding its
                                feature-private tabs, rows, tiles, cards and sheets
        widgets/                FloatingGuide, JetOverlay (+ OverlayGeometry), OverlayWidgets (+ OverlayWidgetParts), EnemySpellTracker, MiniSpellCluster,
                                LaneRing, GuideModel, GuideControls, ScreenProfiles, WidgetLayout
        icons/AppIcons.kt       Tabler registry (icons.md)
        theme/                  MLBBPlusTheme, Color, Type, Dimens
    res/                        launcher icons, themes (day/night), strings, backup/data-extraction rules
  src/test/                     78 JVM test files, 551 test methods (JUnit 4 + Robolectric)
support/                        everything that is not the app: the pipeline, the backend
                                sources and the captured API set (a package, so every step is a
                                module path: `python3 -m support.scripts.<group>.<module>`)
  scripts/                      Python 3 stdlib pipeline steps and their libraries; see
                                support/scripts/readme.md
    datasets/                   Rone client/helpers, capture, producers (+ family libs: ranking_*,
                                academy_*, enrichment_*, image_*), attribution
    delivery/                   Public JSON sync, private datasets (+ dataset_* publisher libs),
                                Edge Function bundle/deploy
    validation/                 Asset/attribution validation (validate_assets step + check_* family)
    security/                   Hardening lanes step + hardening_apk verification lane
    ci/                         Storage-free CI summary
    probes/                     Explicit live probes (+ probe_* family libs; not offline test discovery)
    legacy/                     Historical migration/public mirror (not automated)
    tests/                      Offline unit and contract tests
    testdata/                   Shared contract vectors, fixtures, JNI stub
  supabase/                     the backend as Supabase reads it: functions/ (Edge functions in
                                TypeScript + Deno), migrations/ (SQL), and the function tests run by
                                supabase.yml
  test/                         captured Rone API responses for study — see support/test/README.md
  docs/                         the documentation itself: main/ (current, describes this commit) and
                                temp/ (dated records) — see support/docs/readme.md; it lives here
                                because a docs page is a claim about this repository, and the
                                repository's non-app half is support/
.github/workflows/              release.yml (assets > ci > build > release: data refresh + app build;
                                publishes a release only with the upload key, and no dataset
                                mirror) and supabase.yml (edge-function tests on push/PR under
                                support/supabase/functions/**, plus the dispatch-only deployed-function
                                drift check, access test, publisher probe and dataset
                                publish/rollback)
```

`support/` is a Python package (`support/__init__.py`), which is what makes every pipeline step a
module path — `python3 -m support.scripts.security.asset_digests` — and what lets a test import
`support.scripts.security.pin_signer` without a `sys.path` dance. Moving it one level down moved the
`parents[N]` chains with it; the offline suite (702 tests) and the Kotlin contract test both locate
their fixtures through it, so a stale path fails a test rather than a build.

The documentation is the last thing to move in (`support/docs/`, 2026-12-15). It belongs there for the
same reason the pipeline does: `app/` is the application and `support/` is everything about the
application — including what we claim about it. Every reference was rewritten to the full path
(`support/docs/main/hardening.md`, not `docs/main/…`) so a comment in `app/src/main` can be followed
from the repository root, and `test_docs_layout` now fails if a `docs/` directory reappears at the
root. Relative links between the pages needed no change; the four that reached out of the tree
(`app/build.gradle.kts`, `.github/workflows/*.yml`) gained one `../`, and one stale link in the
history record (`../../test/README.md`, left behind by the `support/` move) now resolves by
coincidence of depth and is kept deliberately.

## 3. Startup and data loading

1. `MLBBPlusApplication.onCreate` arms the native sentinel (`System.loadLibrary` → `JNI_OnLoad` re-checks signer and package and aborts on mismatch) and runs `IntegrityGuard.assertUntampered`, the Kotlin gate that repeats the decision (a renamed package, or a re-sign when `EXPECTED_CERT_SHA256` is pinned). Debug builds and Robolectric are exempt from the native part.
2. `MainActivity.onCreate` builds a `GameDataSnapshotGate` over the shared `GameDataRepository` and collects `DatasetRuntime.uiAccess`. The load is **deferred to the first approved emission** — a locked launch reads no dataset file at all — and it runs off the main thread (`loadOffMainThread`), so the frame that sees the approval is composed while the parse is still running. That is why both halves of the gate are observable state rather than plain fields: the lock (`GameDataSnapshotGate.unlocked`) and the published snapshot (`AssetGameDataRepository.current`, written only by its `publish`). `MLBBPlusApp` reads `snapshotForComposition()` during composition, so the dataset — and a newly applied generation — appears when it is published, not on the next launch. A snapshot memoised against the access state would capture the empty value from that in-flight frame and never look again.
3. `JsonLoader` reads every dataset through `DatasetStore.open(context, path)`, which serves the file from the **active downloaded generation** when one is installed and the path is usable, otherwise from the bundled `assets/`. Each file is parsed with `org.json` inside `runCatching`; a missing or malformed optional file yields the model's defaults instead of a crash, and every record a reader skips, every file it cannot read and every sidecar row that matches no catalogue id is collected into `DatasetDiagnostics` and published with the snapshot (Settings ▸ Data status shows the summary).
4. `loadHeroes` joins the catalogue with the hero sidecars by id (`ranking` tier snapshot + `rankings` block, `lore`, `skills`, `stats`, `build`, `synergies`, `academy`); `loadItems` joins the item catalogue with its five sidecars; `loadPatchNotes`, `GuideLoader` (per lane `meta.json`, per type `profile.json`/`steps.json`) and the Academy tables load the same way. `GameDataSnapshot.academy` indexes every measured build by catalogue item id (`indexBuildUsage`).
5. `AppViewModel` publishes `AppUiState` (data readiness, counts, patch, selected role/type, overlay and integrity flags).
6. `DatasetRuntime.get()` builds the access stack on first use and returns without touching the network: the stored session the launch found is restored on the runtime's own scope (the Keystore read and the refresh on `Dispatchers.IO`, the access check on the coordinator's scope), and the published UI state stays locked and `CHECKING` until the server answers. Nothing is unlocked by a session being restored — only a fresh `APPROVED` does that, so a device that cannot reach the backend never leaves the lock screen and the bundled dataset never acts as an offline mode.

## 4. Dataset generations

`DatasetStore` owns the manifest (`files`: groups of paths — `heroes.json` = catalogue + 7 hero sidecars, `items.json` = catalogue + 5 item sidecars, `academy.json`, `patch_notes.json`, one group per lane guide), the generation directory under `filesDir`, and the install rules:

- `versionStatuses` → installed version per group (for Settings).
- A validated server-selected download may replace a newer installed one; reads fall back by whole group when any installed file is older than its bundled twin (see [`pipeline.md` §5](pipeline.md#5-in-app-update-datasetupdater--privatedatasetinstaller--datasetstore)).
- `installGeneration` → validates every group (`validateDataset`: schema version, required arrays, unique ids, cross-references, Academy id parity with the catalogue), writes a new generation directory atomically, then makes it active; the previous generation stays on disk for rollback.
- `open` → active generation first, bundled second; `pathUsableAgainstBundled` guards against a generation that lacks a file the bundled set has.

The transfer itself is `PrivateDatasetInstaller` + `DatasetApiClient`: the manifest is fetched first and every file request carries that one generation, files are fetched in bounded windows of five (so an update is 15 overlapping round trips, not 75 serial ones), each file streams into a staging directory under a byte budget and a running SHA-256, and only a complete, digest-clean set is promoted. File bodies are gzipped **only when the client asks** (`Accept-Encoding: gzip`, honoured by the Edge function, `q=0` respected): the transport is `HttpURLConnection`, which decompresses nothing by itself, so an unconditional encoding would break every installed copy that predates the change. A compressed response carries `Vary: Accept-Encoding` and no `Content-Length` — the header would be the compressed size while the manifest's `size` is the file's — and the installer's digest plus its `entry.size` budget are what actually bound and prove the bytes, decompressed.


## 5. Runtime boundaries

| Concern | Where it lives | Rule |
|---|---|---|
| Network | `DatasetAuthClient` (sign-in, refresh, recover, resend, set password) and `DatasetUpdater` → `PrivateDatasetInstaller` (generation download) | the project's own Supabase project only; session token, approval required, per-file and aggregate byte caps, plain-text log lines |
| Accounts | `AccountLifecycle` + the `account` Edge function | recovery and confirmation are requests the server answers identically for known and unknown addresses; deletion is decided by the function from the caller's token, and local erasure happens only after the server confirms it |
| Persistence | `DatasetStore` generations; `SharedPreferences` for guide mode and background-start | no database, no DataStore |
| Background work | `WidgetOverlayService` (foreground), `WidgetBootReceiver` | only the overlay |
| Native code | `security/Sentinel` ↔ `libsentinel.so` | tamper check only; no business logic |
| Images | bundled WebP via Coil | no remote image loads |
| Overlay ↔ app | shared `GameDataRepository` + `FloatingGuideSettings` | service loads/validates against the shared snapshot; screens receive captured data inputs |
| Navigation | `ui/navigation/*` | `AppNavigator` is the only holder of the `NavHostController`; destinations receive data and emit ids, and `DetailRouteResolver` drops an id the loaded snapshot does not contain |

## 6. Tests

| Suite | Command | Covers |
|---|---|---|
| Python | `python3 -m unittest discover -s support/scripts/tests -t . -p "test_*.py"` | client transport rules (retries, failover, redirects, throttle), validators, atomic writes, every producer stage against captured fixtures, validator rules, the dataset-sync library, hardening gate |
| Kotlin JVM | `./gradlew :app:testDebugUnitTest` | 78 files, 551 test methods (JUnit 4 + Robolectric): data snapshot/repository publication, injected ViewModel state, screen and component input isolation, dataset validation, security/integrity, navigation (route matching, shell chrome, the detail-id guard), the typed tier/status/recipe contracts, the loader diagnostics report, the Google sign-in exchange and its nonce (`GoogleSignInTest`), the gate's Google button beside the password form (`GoogleSignInGateTest`), and overlay/widget behavior. The local Gradle suite was not run in this environment because Java/JDK is unavailable; CI job `ci` is the gate. |

There is no `androidTest` source set; UI is verified through the test tags listed in [`screens.md`](screens.md) when instrumentation is added.

## 7. Change-impact guide

| To change… | Touch | Also |
|---|---|---|
| A dataset's shape | producer step in `support/scripts/datasets/build_*.py` (steps are thin; contract-family logic lives in the sibling `academy_*`/`enrichment_*`/`image_*`/`ranking_*` libraries), the seed under `app/src/main/assets/`, `Models.kt` model + `JsonLoader` reader, `DatasetStore` validation if the key is required, `support/scripts/validation/validate_assets.py`, tests on both sides | additive keys with defaults only; bump `version`/`updated`; update [`data.md`](data.md) |
| A new dataset file | producer stage, manifest group in `DatasetStore.files`, `release.yml` commit allow-list, `validate_assets.py`, `JsonLoader` | never make it required for the first release; the public mirror is retired, so nothing else republishes it |
| A screen's layout | the screen file and its `<Feature>Sections.kt` sibling, shared components in `components/` or `screens/AcademyComponents.kt` | keep test tags; keep absent-safe rendering |
| A tier / status / recipe rule | `ui/model/HeroTier.kt` or `CatalogStatus.kt`, the readers in `JsonLoader.kt`, the call sites that read `tierValue` / `statusValue` / `recipeTierValue` | `TypedDataContractTest` parity assertions; never invent a band or an availability the producer did not publish |
| A destination or a tab | `ui/navigation/AppRoute.kt`, `AppNavHost.kt`, `AppNavigator.kt`, `AppNavigationState.kt`, `AppShell.kt` | `AppStateAndNavigationTest`, `AppNavigationStateTest`, `AppShellTest`; keep the `nav_tab_*` tags |
| An icon | `ui/icons/AppIcons.kt` | update [`icons.md`](icons.md) |
| The overlay | `ui/widgets/*`, `WidgetOverlayService`, `FloatingGuideSettings` | `FloatingGuideTest`, `GuideCardLayoutTest`, `WidgetModeLayoutTest` |
| Hardening | `security/*`, `app/build.gradle.kts`, `support/scripts/security/hardening_lanes.py` | [`hardening.md`](hardening.md) lane table |
| CI / release | `.github/workflows/release.yml` | [`pipeline.md`](pipeline.md), [`setup.md`](setup.md) |

## 8. Known implementation boundaries

- Datasets are parsed with `org.json` throughout `JsonLoader`; `kotlinx.serialization` is used only for the typed navigation routes (`@Serializable` in `AppRoute.kt`) and the GitHub ref lookup in `DatasetStore`. A new dataset file follows the `org.json` + defaults + `runCatching` pattern.
- Tier, publication status and the shop-recipe ladder are typed at the domain boundary (`model/HeroTier.kt`, `model/CatalogStatus.kt`) while the raw source strings stay on the records: screens read `hero.tierValue.band`, `hero.isLive`, `item.isActive` and `item.recipeTierValue` instead of re-parsing strings. A label the producer never published keeps its verbatim text, sorts last and is reported — it is never coerced into a band.
- A reader that skips a record reports it: `DatasetDiagnosticsCollector` gathers skips, unreadable files and unmatched sidecar rows during one load, and the repository publishes the immutable `DatasetDiagnostics` with the snapshot. Toleration itself is unchanged, and the validated bundled generation reports zero issues.
- `GameDataRepositories.default` owns the shared asset-backed repository and its immutable snapshot; `GameData` is a read-only compatibility facade, and production consumers use injected provider/snapshot inputs. There is no DI container. `AppViewModel` holds app-wide state (`AppUiState`); screen-local state (query, filters, sort, layout, tab) is `rememberSaveable` inside the composable.
- The bundled generation exercises every *Academy* surface for all 133 heroes and the rankings block for every tracked hero; the captured seed (what the tests model) covers one hero (122) and its three items, and the Rone enrichment keys (`combos`, `skillOrder`) are still absent from `skills.json` after the `detail` stage failed in run #302 ([`data.md` §8](data.md#8-seed-vs-bundled-generation-coverage)).
- Charts use a fixed 40–60 % window; outliers clamp at the edge.
- `GuideLoader` in `Guides.kt` parses each guide once into the repository snapshot. Screens and the overlay share the same typed role/type, timeline, objective-template, timer and battle-spell models; `GuideModel.kt` contains only overlay-specific objective calculation and display helpers.
