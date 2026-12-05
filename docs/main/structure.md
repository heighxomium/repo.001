# MLBB Plus — Project Structure and Runtime Map

> **Snapshot:** 4 December 2026 · bundled Original Server data patch 2.2.23. Counts and paths below are based on this checkout; they should be refreshed when code or assets change.

## 1. System overview

MLBB Plus is a single-module Android app. The main Compose activity reads bundled catalogues and guide files. A foreground service hosts the separate floating Compose overlay using Android's application-overlay window permission.

```mermaid
flowchart TD
    A[Android launcher] --> B[MainActivity]
    B --> C[GameData.load]
    C --> D[JsonLoader: heroes, items, patch notes]
    C --> E[GuideLoader: five guide assets]
    B --> U[Compose navigation]
    U --> H[Home and Knowledge Base]
    U --> R[Heroes and details]
    U --> I[Items and details]
    U --> P[Patch notes]
    U --> S[Settings]
    B -->|role/type intent| F[WidgetOverlayService]
    F --> O[JetOverlay / WindowManager]
    O --> W[FloatingGuide and overlay widgets]
    W --> G[Overlay-local guide parser and timer state]
```

`GuideLoader` supplies screen-side summaries and references; overlay code separately parses guide data for its live step/timer presentation. Keep both consumers in sync when changing guide schemas.

## 2. Repository map

```text
app/src/main/
├── AndroidManifest.xml
├── assets/
│   ├── catalog/               # heroes.json, items.json (identity + patch manifest)
│   ├── patches/               # latest.json (current patch notes)
│   ├── heroes/                # concern sidecars (ranking/lore/skills/synergies/stats/build)
│   │                          # + portraits/*.webp
│   ├── items/                 # concern sidecars (price/buildpath/stats/description/matchup)
│   │                          # + portraits/*.webp
│   ├── guides/                # <role>/meta.json + <role>/<type>/{profile,steps}.json
│   └── lanes/                 # five lane emblems
├── cpp/
│   ├── CMakeLists.txt          # libsentinel.so build (pinned NDK/CMake)
│   └── sentinel.cpp            # native integrity sentinel (hardening.md §5)
├── java/com/mlbb/plus/
│   ├── MLBBPlusApplication.kt  # first launch gate (sentinel + IntegrityGuard)
│   └── security/               # IntegrityGuard/Checks/Config/Policy/Signals,
│                               # RootDetector, Sentinel, PlayIntegrity (deferred)
├── java/com/mlbb/plus/ui/
│   ├── MainActivity.kt         # app entry, navigation, launch flow
│   ├── WidgetOverlayService.kt # foreground service and overlay lifecycle
│   ├── WidgetBootReceiver.kt   # opt-in reboot start
│   ├── BackgroundStartSettings.kt
│   ├── FloatingGuideSettings.kt
│   ├── model/                  # Models, Guides, KnowledgeBase
│   ├── navigation/             # typed app routes
│   ├── screens/                # catalogue, detail, settings, help screens
│   ├── viewmodel/              # root preferences/state
│   ├── widgets/                # overlay host, guide, timers, spell tracker
│   ├── components/             # shared Compose components
│   ├── icons/                  # Tabler registry and renderer
│   └── theme/                  # app and overlay theme tokens
└── res/                        # Android resources and strings

app/src/test/java/              # JVM / Robolectric / Compose unit tests
scripts/validate_assets.py      # bundled-data and cross-reference validator
docs/main/                      # maintained project documentation
docs/temp/                      # dated notes and historical change record
```

The app has 133 hero records, 99 item records, five lane guide assets (26 playstyle types and 286 steps in total), 133 hero portraits, 99 item portraits, and five lane emblems. Hero and item JSON is split by concern (catalogue identity plus ranking/lore/skills/synergies/stats/build and price/buildpath/stats/description/matchup sidecars), guide JSON is split into per-role `meta.json` plus per-type `profile.json`/`steps.json`, and the generated Rone rankings live under `heroes/ranking.json` alongside the tier snapshot. JSON/assets provide offline reference content. An explicit user action in Settings can fetch all eight JSON dataset groups from the public mirror repository `heighxomium/repo.cdn` (`main`, under `repo.001/datasets/`); there is no automatic/background refresh. Downloaded files are staged and validated as one generation before activation, including minimum catalogue sizes, record IDs, patch-version agreement, and hero/item/guide references.

## 3. Startup and data loading

### Main app

`MainActivity.onCreate()` calls `GameData.load(this)` before installing Compose content. The synchronized, idempotent loader reads the catalogue and re-joins the concern sidecars (`ranking/lore/skills/synergies/stats/build` for heroes, `price/buildpath/stats/description/matchup` for items) by id, reads `patches/latest.json`, and rebuilds each guide from its `meta.json` and per-type `profile.json`/`steps.json`, reconciles build item names with the item catalogue, and builds lookup/reference indexes. Navigation and screens consume these in-memory models.

### Floating overlay

When the overlay service is created, `WidgetOverlayService.onCreate()` calls `GameData.load(this)` synchronously, validates its stored role/type, creates its notification channel, then calls `ServiceCompat.startForeground(...)`. `onStartCommand()` validates requested/restored role and type, updates the notification, initializes the overlay once, and shows it. On destruction it marks the overlay stopped, hides the window and removes the foreground notification. This ordering is implemented behavior; it has not been independently benchmarked for startup latency in this documentation update.

`WidgetBootReceiver` handles `BOOT_COMPLETED` only when the user opted into automatic background start and overlay permission is granted. The manifest declares the boot permission and receiver. OEM background-start/battery settings are navigated through best-effort settings intents; Android does not expose a universal API for reading those OEM switches.

## 4. Data and models

- `ui/model/Models.kt` defines hero/item/patch data models, JSON loading, and the `GameData` singleton and indexes.
- `ui/model/DatasetStore.kt` resolves installed override files over APK assets, reports per-file versions, validates downloaded generations, and switches generations with an active pointer.
- `ui/model/DatasetUpdater.kt` resolves `heighxomium/repo.cdn`'s `main` branch to one immutable Git commit via the GitHub API **branch-ref endpoint** (`/git/ref/heads/main`, a ~400-byte payload). The commit endpoint is deliberately not used: it attaches a patch per changed file (775 KB for a 71-file sync) and would break the updater's bounded response reader. It then fetches every JSON file in the manifest (71 files across eight dataset groups) over HTTPS via jsDelivr (`cdn.jsdelivr.net/gh/heighxomium/repo.cdn@<sha>/repo.001/datasets/<path>`), falling back to `raw.githubusercontent.com/heighxomium/repo.cdn/<sha>/repo.001/datasets/<path>` when jsDelivr fails. Progress is reported as `DatasetLogLine` events and rendered in the Settings card's mini download log. The `.webp` portraits and emblems stay bundled in the APK and are not mirrored.
- `scripts/sync_cdn_assets.py` (invoked by the `sync_cdn` job in `.github/workflows/release.yml`, after `ci` and before `build-release`) mirrors the validated JSON datasets from this private repository's `main` branch into `heighxomium/repo.cdn` under `repo.001/datasets/`.
- `ui/model/Guides.kt` loads role guides for the main-app UI and resolves referenced heroes.
- `ui/widgets/GuideModel.kt` and `OverlayWidgets.kt` contain overlay-side guide parsing/display behavior.
- `ui/model/KnowledgeBase.kt` contains in-app help content.
- `scripts/validate_assets.py` checks JSON syntax, catalogue totals and IDs, portrait references, hero relationships/build references, guide references and patch consistency. Run `python3 scripts/validate_assets.py` after asset edits.
- `app/src/test/` contains Kotlin tests for app state/navigation, overlay layout and behavior, settings helpers, model lane matching, and installed-dataset generation/version safety. Run `./gradlew :app:testDebugUnitTest` where the Android SDK/toolchain is available.

Asset content is versioned in the repository and ships in the APK as the offline baseline. The Settings dataset updater is the only runtime network client; there is no database or general-purpose remote API layer. `heroes/ranking.json` (tier snapshot plus the generated Rone `rankings` block) is bundled and can be updated by `scripts/build_hero_rankings.py`, but the rankings block is not currently consumed by Kotlin code.

## 5. UI, navigation, and state

`MainActivity` owns the Compose navigation host and top-level routes for Home, Heroes, Items, Patch and Settings, plus detail/help destinations. `AppViewModel` stores preference-backed role, guide type, overlay state, and boot-start preference. `SharedPreferences` is used for app preferences; `FloatingGuideSettings.kt` owns the overlay display-mode preference and revision signaling.

The app uses typed routes in `navigation/AppRoute.kt`. Heroes and items have list/detail flows and cross-references; Home selects a role/playstyle and launches the overlay; Settings handles permissions, startup guidance, display mode, and help access.

## 6. Platform and build facts

- One Android application module (`:app`); application ID `com.mlbb.plus`.
- Kotlin 2.4.21, Android Gradle Plugin 9.1.1, Gradle wrapper 9.3.1.
- Compile SDK 37, target SDK 36, minimum SDK 29; Java compatibility 17.
- Compose / Material 3; Navigation Compose; AndroidX Lifecycle and Activity; Kotlin serialization JSON library is included; asset models currently parse with `org.json`.
- Coil Compose handles image loading and fallbacks; Tabler Icons KMP supplies the icon vectors.
- Release builds enable R8 and resource shrinking and filter native ABIs to `arm64-v8a`; debug builds keep the normal debug configuration.
- Runtime hardening: RootBeer root indication plus in-app RASP signals (signing certificate, `FLAG_DEBUGGABLE`, JDWP, TracerPid) live in `app/src/main/java/com/mlbb/plus/security/` and surface in Settings. A renamed or re-signed copy is refused at launch by `IntegrityGuard` (redundant call sites) and by the native sentinel `app/src/main/cpp/sentinel.cpp`, which aborts at library load. Play Integrity is deferred. See [hardening.md](hardening.md).
- Release builds use the committed test signing key unless upload-key environment variables are provided. The test-signed artifact is for testing/sideloading, not publication.

See [setup.md](setup.md) for build commands and [overview.md](overview.md) for product/data details.

## 7. Change-impact guide

| Change | Also inspect |
|---|---|
| Hero or item schema | `Models.kt`, `JsonLoader`, detail/list screens, validators, existing tests |
| Hero lane arrays or eligibility | `Hero.hasLane`, lane filters, guide candidates, `HeroLaneTest` |
| Guide JSON schema/content | `Guides.kt`, `GuideModel.kt`, overlay parser/display, Home summaries, asset validator |
| Objective/spell timing | Guide metadata, overlay timer and enemy spell tracker, behavior on a device |
| Patch notes | `patch_notes.json`, hero/item patch data, `JsonLoader`, Patch screen, ID/link validator |
| Overlay lifecycle or permissions | Manifest, `MainActivity`, `WidgetBootReceiver`, `WidgetOverlayService`, `JetOverlay`, Android API behavior |
| Display mode or preferences | `FloatingGuideSettings.kt`, `SettingsScreen`, overlay presentation, associated tests |
| Dependencies/build settings | Version catalog, module/root Gradle files, wrapper, setup documentation, CI workflow |
| Security / hardening lanes | `security/` package, `proguard-rules.pro` JNI rules, `BuildConfig.INTERNAL_TEST_CERT_SHA256`, `scripts/hardening_lanes.py`, `hardening.md`, release workflow gate |

## 8. Known implementation boundaries

1. `GameData` is a process-wide singleton reading bundled files; no repository/database/remote-update layer is present.
2. Guide data is consumed by both the screen-side loader and a separate overlay parser; both must be considered during schema changes.
3. The foreground service synchronously loads data before `startForeground`; device-level startup latency/ANR behavior is not assessed here.
4. The app uses platform-specific overlay and OEM settings behavior; automated unit tests do not replace device/OEM verification.
5. The validator verifies structure and references, not the gameplay correctness of recommendations or patch facts.

## 9. Documentation links

- [Product overview and current data snapshot](overview.md)
- [Build and setup](setup.md)
- [Source and provenance index](links.md)
- [Icon registry and provenance](icons.md)
- [Temporary notes and change history](../temp/readme.md)
