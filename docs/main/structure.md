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
scripts/rone_client.py          # shared Rone HTTP client (hosts, retries, failover, throttle)
scripts/rone_assets.py          # shared sidecar contract (validators, overlays, atomic writes)
scripts/build_hero_rankings.py  # /api/heroes/rank -> heroes/ranking.json `rankings` block
scripts/build_hero_enrichment.py  # /api/heroes/{id}/... -> skills, combos, matchups, trends
scripts/build_academy_assets.py  # /api/academy/* -> academy/reference.json, academy/equipment.json, heroes/academy.json
docs/main/                      # maintained project documentation
docs/temp/                      # dated notes and historical change record
```

The app has 133 hero records, 99 item records, five lane guide assets (26 playstyle types and 286 steps in total), 133 hero portraits, 99 item portraits, and five lane emblems. Hero and item JSON is split by concern (catalogue identity plus ranking/lore/skills/synergies/stats/build and price/buildpath/stats/description/matchup sidecars), guide JSON is split into per-role `meta.json` plus per-type `profile.json`/`steps.json`, the generated Rone rankings live under `heroes/ranking.json` alongside the tier snapshot, and the Academy reference tables and equipment catalogue live under `academy/` (with per-hero measured builds in the `heroes/academy.json` sidecar). JSON/assets provide offline reference content. An explicit user action in Settings can fetch all nine JSON dataset groups from the public mirror repository `heighxomium/repo.cdn` (`main`, under `repo.001/datasets/`); there is no automatic/background refresh. Downloaded files are staged and validated as one generation before activation, including minimum catalogue sizes, record IDs, patch-version agreement, and hero/item/guide references.

## 3. Startup and data loading

### Main app

`MainActivity.onCreate()` calls `GameData.load(this)` before installing Compose content. The synchronized, idempotent loader reads the catalogue and re-joins the concern sidecars (`ranking/lore/skills/synergies/stats/build/academy` for heroes, `price/buildpath/stats/description/matchup` for items) by id, reads `patches/latest.json`, and rebuilds each guide from its `meta.json` and per-type `profile.json`/`steps.json`, reconciles build item names with the item catalogue, and builds lookup/reference indexes. Navigation and screens consume these in-memory models.

### Floating overlay

When the overlay service is created, `WidgetOverlayService.onCreate()` calls `GameData.load(this)` synchronously, validates its stored role/type, creates its notification channel, then calls `ServiceCompat.startForeground(...)`. `onStartCommand()` validates requested/restored role and type, updates the notification, initializes the overlay once, and shows it. On destruction it marks the overlay stopped, hides the window and removes the foreground notification. This ordering is implemented behavior; it has not been independently benchmarked for startup latency in this documentation update.

`WidgetBootReceiver` handles `BOOT_COMPLETED` only when the user opted into automatic background start and overlay permission is granted. The manifest declares the boot permission and receiver. OEM background-start/battery settings are navigated through best-effort settings intents; Android does not expose a universal API for reading those OEM switches.

## 4. Data and models

- `ui/model/Models.kt` defines hero/item/patch data models, JSON loading, and the `GameData` singleton and indexes.
- `ui/model/DatasetStore.kt` resolves installed override files over APK assets, reports per-file versions, validates downloaded generations, and switches generations with an active pointer.
- `ui/model/DatasetUpdater.kt` resolves `heighxomium/repo.cdn`'s `main` branch to one immutable Git commit via the GitHub API **branch-ref endpoint** (`/git/ref/heads/main`, a ~400-byte payload). The commit endpoint is deliberately not used: it attaches a patch per changed file (775 KB for a 71-file sync) and would break the updater's bounded response reader. It then fetches every JSON file in the manifest (74 files across nine dataset groups) over HTTPS via jsDelivr (`cdn.jsdelivr.net/gh/heighxomium/repo.cdn@<sha>/repo.001/datasets/<path>`), falling back to `raw.githubusercontent.com/heighxomium/repo.cdn/<sha>/repo.001/datasets/<path>` when jsDelivr fails. Progress is reported as `DatasetLogLine` events and rendered in the Settings card's mini download log. The `.webp` portraits and emblems stay bundled in the APK and are not mirrored.
- `scripts/sync_cdn_assets.py` (invoked by the `sync_cdn` job in `.github/workflows/release.yml`, after `ci` and before `build-release`) mirrors the validated JSON datasets from this private repository's `main` branch into `heighxomium/repo.cdn` under `repo.001/datasets/`.
- `ui/model/Guides.kt` loads role guides for the main-app UI and resolves referenced heroes.
- `ui/widgets/GuideModel.kt` and `OverlayWidgets.kt` contain overlay-side guide parsing/display behavior.
- `ui/model/KnowledgeBase.kt` contains in-app help content.
- `scripts/validate_assets.py` checks JSON syntax, catalogue totals and IDs, portrait references, hero relationships/build references, guide references and patch consistency, plus the optional Rone enrichment keys (measured `winRateDelta` maps, `combos`, `skillOrder`, skill ids/tags, and daily trend series whose `patchTrend` matches the series) when they are present, and the Academy datasets when present (envelope stamps, reference-table ids, strictly ascending duration buckets, equipment and build references, the sidecar's closed key set and roster parity). Run `python3 scripts/validate_assets.py` after asset edits.
- `scripts/rone_client.py` and `scripts/rone_assets.py` are the shared halves of every Rone producer: the client owns the transport rules (documented HTTPS hosts only, bounded bodies, `Retry-After`, 503 failover to the alternative endpoint the service names, allowlisted redirects, a 5 req/s throttle inside the published 50 requests / 10 seconds limit), and the asset module owns the sidecar contract (strict field validators, deterministic atomic writes, additive per-id overlays that refuse ids the sidecar does not contain, and the `updated` bump the app requires before it will install a regenerated generation).
- `app/src/test/` contains Kotlin tests for app state/navigation, overlay layout and behavior, settings helpers, model lane matching, and installed-dataset generation/version safety. Run `./gradlew :app:testDebugUnitTest` where the Android SDK/toolchain is available.

Asset content is versioned in the repository and ships in the APK as the offline baseline. The Settings dataset updater is the only runtime network client; there is no database or general-purpose remote API layer, and the app never calls Rone directly.

Two producers write Rone data into sidecars the app already loads, so neither changes the download manifest, the CDN mirror or `DatasetStore`:

- `scripts/build_hero_rankings.py` fetches `/api/heroes/rank` (all ranks, trailing 7 days), applies the `achedon12/mlbb` calculation and merges the result into `heroes/ranking.json` under `rankings`. `JsonLoader.loadRoneRankings` reads that block and overlays it by hero id in `loadHeroes`: tier, win/pick/ban rates, `metaScore`, `adjustedScore`, `compositeRank`, `winRateRank` and `lowSample`, with `isMeta` keeping the snapshot's documented rule (true exactly when the tier is S+). A hero present in the block is marked `hasTrackedData`, which `hasLiveStats` prefers over the old placeholder-value sniffing. When the block is absent — a generation downloaded before that producer ran — the tier snapshot stays authoritative and every screen behaves as before.
- `scripts/build_hero_enrichment.py` runs four independent stages and writes only additive keys: `detail` (`/api/heroes/{id}` + `/skill-combos` -> `heroes/skills.json`: per-skill `skillId`/`cdCost`/`tags`, `skillOrder`, `combos`), `matchups` (`/stats` + `/counters` -> `heroes/synergies.json`: measured `counters`/`counteredBy`/`synergies` and their duplicate spellings, a `winRateDelta` map, provenance, and a `legacyMatchup` copy of the replaced curated lists), `trends` (`/trends` -> `heroes/ranking.json` tier-snapshot rows: `trendDays` and a real `patchTrend`, which had shipped as a `0.0` placeholder), and `audit` (`/api/heroes` + `/positions`, report only: new or missing roster ids, name mismatches, lane disagreements). Measured direction was verified against the shipped snapshot rather than assumed: in `/counters` (`camp_type "0"`) a positive delta lists heroes this hero beats, a negative delta lists the heroes that beat it; in `/stats` (`camp_type "1"`) a positive delta marks good allies. `/compatibility` is excluded because it returns a byte-identical record to `/stats`.

A third producer adds files the manifest did not own before, so it is registered in all three places (`DatasetStore.heroSidecarPaths`/`academyPaths`, the `academy.json` dataset group, and the `update_assets` commit allow-list):

- `scripts/build_academy_assets.py` runs four independent stages over the `/api/academy/*` group. `reference` (`meta/version`, `roles`, `spells`, `emblems` -> `academy/reference.json`: battle spells with descriptions, emblem talents, role/emblem attribute lists, and the Academy game version; the `/academy/ranks` ladder is deliberately not fetched — it was removed from the app on request), `equipment` (`equipment` + `equipment/expanded` joined on `equipid` -> `academy/equipment.json`: name, type, stat/passive tip lines, `buildsFromId`), `heroes` (per hero `lane`, then per lane `builds` and `win-rate/timeline?days=7` -> `heroes/academy.json`: `academyLanes`, `builds[]` with item/emblem/talent/spell ids and pick/win rates sorted by pick rate, `durationWinRate[]` buckets with `durationTotalWinRate` and `durationLane`; one record per catalogue hero, bare rows seeded on the first run for install-time id parity), and `audit` (`heroes/catalog` + `meta/version` + per hero `lane`, report only). Academy `equipid`s are a different id space from `items.json`, so build ids are stored as published and resolved in Kotlin by name (`AcademyData.catalogItemFor`), never through the catalogue id checks. Consumed: 10 of the 17 endpoints; `ranks`, `ranks/{rank_id}`, `heroes`, `stats`, `counters`, `teammates` and `trends` are excluded because they duplicate rows the list endpoints or the Heroes enrichment stage already publish (`docs/temp/academy-api-maximization-plan.md` §2). `GameData.academy` exposes the result to the Heroes, Hero Detail, Items and Item Detail screens; every surface is absent-safe when the files are missing or a hero's record is bare.

Where the generated keys are rendered (`docs/temp/ui-dataset-maximization-plan.md` §1 keeps the full key → surface map): the Heroes list keeps one chip row (role chips led by a **Filters** chip that opens a bottom sheet with the tier bands and their sizes and the lanes), a **Meta rank** sort (`compositeRank`), tier-grouped sections in list layout, and a `#rank` / `LOW SAMPLE` label per row; Hero Detail has five tabs — **Overview** (skills with cooldown, tags and the published level-up priority, lore, specialty, combos), **Stats** (win/pick/ban meters, `compositeRank`, `winRateRank`, `metaScore`, `adjustedScore`, `lowSample`, the `trendDays` chart and per-day rows, tier provenance), **Builds** (measured Academy builds per lane — the most-picked one expanded, the others as one-line rows that expand on tap — win rate by match length, recommended spells, emblem and talents with tier labels, core build, Academy version/date footer), **Counters** and **Synergies** (measured deltas with the matchup source, rank, window and date). The Items list shows category sizes on its chips, an **In builds** toggle (items that at least one measured build contains), and category-grouped sections in list layout; Item Detail has four tabs — **Overview** (stats, passive/active text, Academy equipment data where the catalogue has gaps, related items), **Build Path**, **Usage** (build count, average win rate, lanes, and the heroes that build it banded by lane with each build's win rate) and **Hero Links** (catalogue relationships). Every surface is absent-safe: a card renders only when its keys are present, and an empty tab shows the shared empty state.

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
