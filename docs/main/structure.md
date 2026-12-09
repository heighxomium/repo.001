# Project structure and runtime map

## 1. System overview

```
upstream data ──(producers, CI or laptop, network)──▶ bundled JSON (app/src/main/assets) ──commit──▶ CDN mirror (heighxomium/repo.cdn via jsDelivr)
                                                              │                                      │
                                                              ▼                                      ▼
                                                     APK: bundled generation            Settings ▸ update all ▸ DatasetUpdater
                                                              │                                      │
                                                              └──────────────▶ DatasetStore ◀──────────┘
                                                                      (active generation, else bundled)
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

- **Producers never run on the device, and the device never calls a third-party API.** The only runtime network client is `DatasetUpdater`, which talks to the project's own CDN mirror (GitHub branch-ref lookup → jsDelivr at a pinned commit; `raw.githubusercontent.com` as fallback host).
- **All data is immutable after load.** `AssetGameDataRepository` publishes one `GameDataSnapshot`; the activity passes that captured snapshot into screens and the service uses the shared repository for launch-time guide validation. `GameData` remains a compatibility facade, not a production screen/service data source.

## 2. Repository map

```
app/
  build.gradle.kts              single module; SDK 37/29/36, R8 + shrink, signing lanes, sentinel pin, NDK/CMake
  proguard-rules.pro            R8 keep rules
  keystore/                     committed TEST release key (public password) used when KEYSTORE_PATH is unset
  src/main/
    AndroidManifest.xml         application, MainActivity, WidgetOverlayService, WidgetBootReceiver, backup rules
    cpp/                        sentinel.cpp + CMakeLists.txt → libsentinel.so (signer/package re-check at load)
    assets/                     1,130 files: 75 JSON datasets + 1,055 WebP images (see data.md)
    java/com/mlbb/plus/
      MLBBPlusApplication.kt    first gate: Sentinel.arm() + IntegrityGuard.assertUntampered()
      security/                 IntegrityPolicy, IntegrityGuard, IntegrityChecks, IntegritySignals, Sentinel,
                                RootDetector, PlayIntegrity (deferred), IntegrityConfig
      ui/
        MainActivity.kt         NavHost, bottom navigation, repository snapshot setup, overlay permission handling
        BackgroundStartSettings.kt, FloatingGuideSettings.kt, WidgetBootReceiver.kt, WidgetOverlayService.kt
        navigation/AppRoute.kt  sealed routes + AppTab
        viewmodel/AppViewModel.kt
        model/                  Models.kt (data classes + RoleTypes), JsonLoader.kt (tolerant JSON reader),
                                GameData.kt (compatibility facade), GameDataRepository.kt (loading, immutable snapshot),
                                DatasetStore.kt (manifest, generations,
                                install validation), DatasetUpdater.kt, Guides.kt, KnowledgeBase.kt,
                                ItemBuildTree.kt, ItemUsageSummary.kt
        screens/                Home, Heroes, HeroDetail, Items, ItemDetail, PatchNotes, Settings,
                                DatasetUpdateCard, SecuritySection, KnowledgeBase, AssetImage, AcademyComponents
        widgets/                FloatingGuide, JetOverlay, OverlayWidgets, EnemySpellTracker, MiniSpellCluster,
                                LaneRing, GuideModel, GuideControls, ScreenProfiles, WidgetLayout
        components/             AppComponents.kt, UiKit.kt
        icons/AppIcons.kt       Tabler registry (icons.md)
        theme/                  MLBBPlusTheme, Color, Type, Dimens
    res/                        launcher icons, themes (day/night), strings, backup/data-extraction rules
  src/test/                     39 JVM test files, 248 test methods (JUnit 4 + Robolectric)
scripts/                        Python 3 stdlib: producers, shared client/asset modules, validator, CDN sync,
                                release-asset mirror, hardening gate; 14 test modules (327 tests) — see pipeline.md
.github/workflows/              release.yml (CI + data refresh + CDN + release), plus cleanup-artifacts,
                                delete-branches and delete-workflow-runs maintenance dispatch jobs
docs/                           main/ (current) + temp/ (dated) — see docs/readme.md
rs/                             repo-skill.md, the /rs trigger that fetches the skill picker and routes a
                                task to one skill in heighxomium/repo.cdn
```

## 3. Startup and data loading

1. `MLBBPlusApplication.onCreate` arms the native sentinel (`System.loadLibrary` → `JNI_OnLoad` re-checks signer and package and aborts on mismatch) and runs `IntegrityGuard.assertUntampered`, the Kotlin gate that repeats the decision (a renamed package, or a re-sign when `EXPECTED_CERT_SHA256` is pinned). Debug builds and Robolectric are exempt from the native part.
2. `MainActivity.onCreate` loads the shared `GameDataRepository` **before** `setContent`, then passes one `GameDataSnapshot` through the Compose navigation tree so the first frame and detail lookups use one consistent dataset.
3. `JsonLoader` reads every dataset through `DatasetStore.open(context, path)`, which serves the file from the **active downloaded generation** when one is installed and the path is usable, otherwise from the bundled `assets/`. Each file is parsed with `org.json` inside `runCatching`; a missing or malformed optional file yields the model's defaults instead of a crash.
4. `loadHeroes` joins the catalogue with the hero sidecars by id (`ranking` tier snapshot + `rankings` block, `lore`, `skills`, `stats`, `build`, `synergies`, `academy`); `loadItems` joins the item catalogue with its five sidecars; `loadPatchNotes`, `GuideLoader` (per lane `meta.json`, per type `profile.json`/`steps.json`) and the Academy tables load the same way. `GameDataSnapshot.academy` indexes every measured build by catalogue item id (`indexBuildUsage`).
5. `AppViewModel` publishes `AppUiState` (data readiness, counts, patch, selected role/type, overlay and integrity flags).

## 4. Dataset generations

`DatasetStore` owns the manifest (`files`: groups of paths — `heroes.json` = catalogue + 7 hero sidecars, `items.json` = catalogue + 5 item sidecars, `academy.json`, `patch_notes.json`, one group per lane guide), the generation directory under `filesDir`, and the install rules:

- `versionStatuses` → installed version per group (for Settings).
- `requireNotOlderThanInstalled` → a download may not move a group backwards.
- `installGeneration` → validates every group (`validateDataset`: schema version, required arrays, unique ids, cross-references, Academy id parity with the catalogue), writes a new generation directory atomically, then makes it active; the previous generation stays on disk for rollback.
- `open` → active generation first, bundled second; `pathUsableAgainstBundled` guards against a generation that lacks a file the bundled set has.

## 5. Runtime boundaries

| Concern | Where it lives | Rule |
|---|---|---|
| Network | `DatasetUpdater` only | GitHub API branch-ref → jsDelivr (pinned commit) → fallback host; retries, byte caps, plain-text log lines |
| Persistence | `DatasetStore` generations; `SharedPreferences` for guide mode and background-start | no database, no DataStore |
| Background work | `WidgetOverlayService` (foreground), `WidgetBootReceiver` | only the overlay |
| Native code | `security/Sentinel` ↔ `libsentinel.so` | tamper check only; no business logic |
| Images | bundled WebP via Coil | no remote image loads |
| Overlay ↔ app | shared `GameDataRepository` + `FloatingGuideSettings` | service loads/validates against the shared snapshot; screens receive captured data inputs |

## 6. Tests

| Suite | Command | Covers |
|---|---|---|
| Python | `python3 -m unittest discover -s scripts/tests -p "test_*.py"` | client transport rules (retries, failover, redirects, throttle), validators, atomic writes, every producer stage against captured fixtures, validator rules, CDN sync, hardening gate |
| Kotlin JVM | `./gradlew :app:testDebugUnitTest` | 39 files, 248 test methods (JUnit 4 + Robolectric): data snapshot/repository publication, injected ViewModel state, screen and component input isolation, dataset validation, security/integrity, navigation, and overlay/widget behavior. The local Gradle suite was not run in this environment because Java/JDK is unavailable. |

There is no `androidTest` source set; UI is verified through the test tags listed in [`screens.md`](screens.md) when instrumentation is added.

## 7. Change-impact guide

| To change… | Touch | Also |
|---|---|---|
| A dataset's shape | producer stage in `scripts/build_*.py`, the seed under `app/src/main/assets/`, `Models.kt` model + `JsonLoader` reader, `DatasetStore` validation if the key is required, `scripts/validate_assets.py`, tests on both sides | additive keys with defaults only; bump `version`/`updated`; update [`data.md`](data.md) |
| A new dataset file | producer stage, manifest group in `DatasetStore.files`, `release.yml` commit allow-list, `validate_assets.py`, the CDN allow-list in `scripts/sync_cdn_assets.py` if it should mirror, `JsonLoader` | never make it required for the first release |
| A screen's layout | the screen file, shared components in `components/` or `screens/AcademyComponents.kt` | keep test tags; keep absent-safe rendering |
| An icon | `ui/icons/AppIcons.kt` | update [`icons.md`](icons.md) |
| The overlay | `ui/widgets/*`, `WidgetOverlayService`, `FloatingGuideSettings` | `FloatingGuideTest`, `GuideCardLayoutTest`, `WidgetModeLayoutTest` |
| Hardening | `security/*`, `app/build.gradle.kts`, `scripts/hardening_lanes.py` | [`hardening.md`](hardening.md) lane table |
| CI / release | `.github/workflows/release.yml` | [`pipeline.md`](pipeline.md), [`setup.md`](setup.md) |

## 8. Known implementation boundaries

- Datasets are parsed with `org.json` throughout `JsonLoader`; `kotlinx.serialization` is used only for the typed navigation routes (`@Serializable` in `AppRoute.kt`) and the GitHub ref lookup in `DatasetStore`. A new dataset file follows the `org.json` + defaults + `runCatching` pattern.
- `GameDataRepositories.default` owns the shared asset-backed repository and its immutable snapshot; `GameData` is a read-only compatibility facade, and production consumers use injected provider/snapshot inputs. There is no DI container. `AppViewModel` holds app-wide state (`AppUiState`); screen-local state (query, filters, sort, layout, tab) is `rememberSaveable` inside the composable.
- The bundled generation exercises every *Academy* surface for all 133 heroes and the rankings block for every tracked hero; the captured seed (what the tests model) covers one hero (122) and its three items, and the Rone enrichment keys (`combos`, `skillOrder`) are still absent from `skills.json` after the `detail` stage failed in run #302 ([`data.md` §8](data.md#8-seed-vs-bundled-generation-coverage)).
- Charts use a fixed 40–60 % window; outliers clamp at the edge.
- `GuideLoader` in `Guides.kt` parses each guide once into the repository snapshot. Screens and the overlay share the same typed role/type, timeline, objective-template, timer and battle-spell models; `GuideModel.kt` contains only overlay-specific objective calculation and display helpers.
