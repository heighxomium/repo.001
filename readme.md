# MLBB Plus

MLBB Plus is an offline-first Android companion for Mobile Legends: Bang Bang. It combines hero/item/patch reference screens with a role-aware floating guide overlay for Roam, Jungle, Mid, Gold, and EXP, plus an optional on-device spoken coach (**Voice Guide**, off by default). This is an independent fan project and is not affiliated with Moonton.

## Build

Requirements: JDK 17, Android SDK Platform 37, Android Gradle Plugin / Gradle versions pinned in the repository.

```bash
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

Release builds are signed with the committed **test** key (`app/keystore/mlbb-test-release.jks`, public password), so they are for testing only. To sign with a real upload key, set `KEYSTORE_PATH`, `STORE_PASSWORD` and `KEY_PASSWORD` (and optionally `KEY_ALIAS`). The release build also runs R8 minification and resource shrinking, and it packages native code for `arm64-v8a` only. Debug builds keep all four ABIs.

The first build requires Gradle and Android dependencies to be available from their configured repositories.

The optional Voice Guide needs the sherpa-onnx AAR, which is **not** on Google Maven. A `downloadSherpaAar` task fetches `sherpa-onnx-1.13.8.aar` into `app/libs/`, verifies its sha256, and runs automatically as part of `assembleDebug` / `assembleRelease`, so the first build needs network access once (or place the file yourself and the task does nothing).

The voice packs are **not** bundled in the APK. When the player turns Voice Guide on, the app downloads the selected pack (about 21 to 103 MB) from the upstream sherpa-onnx release into `Android/data/<app>/files/tts/`, checks its sha256, and then speaks offline. See [`docs/main/tts_implementation.md`](docs/main/tts_implementation.md).

Before building, validate local data and portraits:

```bash
python3 scripts/validate_assets.py
```

Unit tests (JVM only, no device or emulator needed):

```bash
./gradlew :app:testDebugUnitTest
```

## Documentation

- [`docs/main/overview.md`](docs/main/overview.md) — product purpose, capabilities, data snapshot, and roadmap.
- [`docs/main/structure.md`](docs/main/structure.md) — project structure, runtime flows, architecture, and change-impact map.
- [`docs/main/links.md`](docs/main/links.md) — official Android/Kotlin/library docs, UX references, and game-data provenance.
- [`docs/temp/refactoring-report.md`](docs/temp/refactoring-report.md) — exhaustive Kotlin review, implemented changes, file-by-file recommendations, and validation notes.
- [`docs/temp/review-2026-11-27.md`](docs/temp/review-2026-11-27.md) — full repository review (2026-11-27): verified build and lint results, every finding with its status, open items and decisions needed.
- [`docs/main/ux-redesign.md`](docs/main/ux-redesign.md) — Material 3 UX audit, design system, screen-by-screen redesign, accessibility and QA checklists.
- [`docs/main/fontawesome.md`](docs/main/fontawesome.md) — bundled Font Awesome 6 Free icon system: assets, registry, sizing, how to add icons, license.
- [`docs/main/tts_implementation.md`](docs/main/tts_implementation.md) — Voice Guide: engine choice, model URLs and checksums, storage, text normalisation, state machine, how to test, known limitations.

## Icons

All UI icons are **Font Awesome 6 Free (6.7.2)** glyphs bundled in the APK
(`app/src/main/assets/fonts/` + the `FaIcons` registry in
`com.mlbb.plus.ui.icons`). Nothing is fetched at runtime. Font Awesome Free
by @fontawesome — <https://fontawesome.com>; license text ships in
`assets/fonts/FONTAWESOME-LICENSE.txt` (fonts: SIL OFL 1.1; icons: CC BY 4.0).
See [`docs/main/fontawesome.md`](docs/main/fontawesome.md).

## Bundled data

Current snapshot (verified 27 November 2026 with `python3 scripts/validate_assets.py`):

| Asset | Contents |
|---|---|
| `heroes.json` | 133 heroes · version `2.2.23-tier-2026-11-23` · data updated 2026-11-23 · patch live 2026-11-11 · matchups 2026-11-21 · tiers 2026-11-23 |
| `items.json` | 99 items, all active · version `2.2.23-buildtree-2026-11-23` · data updated 2026-11-26 · build tree 2026-11-23 |
| `patch_notes.json` | Patch 2.2.23 Original Server, 2026-11-11 · 10 hero + 2 item changes, highlights, battlefield/system notes |
| `*_guide.json` | 26 role/playstyle types, 286 timed steps · Jungle/Mid/Gold/EXP at 2.2.23 (2026-11-20) · **Roam still at 2.2.16a (2026-11-18)** |

### Item portraits

Every one of the 99 active item records ships a bundled WebP at `assets/items/{id}.webp`, and every one of the 133 heroes ships `assets/heroes/{slug}.webp`; the validator confirms all declared local paths resolve, so no download step is needed before building. Each item record also carries a remote `portrait` URL (Fandom) as provenance, and Coil renders an initials fallback if an asset is ever missing or unreadable.

> The catalogue grew from the original 41 items: 66 were added on 2026-11-21 (Tier 1/2 components plus missing Tier 3 items), then legacy and duplicate entries were removed on 2026-11-26 (Courage Mask 4003, shop Favor 4004, Athena's Shield 3004 → Valkyrie's Shield 3015, Twilight Armor 3007). Original item IDs, stats and build paths were preserved so `heroes.json` core-build references still resolve. An earlier readme revision described 107 items with `items/{id}.png` portraits fetched by `scripts/download_item_portraits.py`; that intermediate state and that script no longer exist.

### Known data issues

`roam_guide.json` is pinned to patch 2.2.16a while declaring `meta.latest = true`; `heroes.json.fixNotes` has one note split into single characters; `items.json.notes` has five entries that are orphaned keys; `items.json.patchChanges` is not surfaced on the Patch screen. Details and owners are in [`docs/main/overview.md`](docs/main/overview.md) §5 and §14.
