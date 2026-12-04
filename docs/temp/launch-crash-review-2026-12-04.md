# Launch-crash review — MLBB Plus

**Date:** 2026-12-04
**Branch:** `arena/e5a855a3-repo-001` (base `0922d52`)
**Scope:** Static review of the code paths that run before the first screen appears, plus the
overlay service that starts at boot or from the app. Asset and resource integrity. Build and
R8 configuration.
**Method:** Read the source, grep sweeps for crash-prone calls, validation of every bundled JSON
file, resource-reference resolution, and manual tracing of each launch path. No device or
emulator was available, so nothing below was reproduced at runtime.

## Summary

- **No defect was found that would crash the app on every launch.** Every file on the launch path
  was read in full, and the bundled data is internally valid.
- **The stated symptom ("always crashing, not opening") is not explained by the code.** The likeliest
  causes are outside the static code, so they need device evidence. See
  [What to collect next](#what-to-collect-next).
- Two findings are worth fixing even though neither crashes today: a latent out-of-bounds
  access in the lane ring, and a foreground-service start-up budget that depends on synchronous
  JSON parsing on the main thread.

## Findings, ranked

| # | Severity | Status | Where | Finding |
|---|---|---|---|---|
| 1 | Medium | Latent | `ui/widgets/LaneRing.kt` ~L313–324 | Unguarded `angles[i]`. Can throw `IndexOutOfBoundsException` during draw. |
| 2 | Medium | Risk | `ui/model/Models.kt` `loadInto` (L687–726); `MainActivity.kt` L101; `WidgetOverlayService.kt` L61, L69 | Synchronous JSON load on the main thread, and in the service before `startForeground`. |
| 3 | Medium | Data | `app/src/main/assets/heroes.json`, `items.json` | Item IDs 4004 and 3004 are referenced by heroes but missing from `items.json`. |
| 4 | Low–Med | Unverified | `ui/WidgetBootReceiver.kt` L28 | `startForegroundService` has no try/catch. |
| 5 | Low | Unverified | `ui/viewmodel/AppViewModel.kt` L127, L146, L163 | Coroutines on `viewModelScope` with no exception handler. |
| 6 | Info | Ruled out | `ui/widgets/EnemySpellTracker.kt` L69–71; `tts/TtsTextNormalizer.kt` L68, L167 | Casts and `first()` calls checked. They are safe. |

### 1. Lane ring label: unguarded index (latent)

`drawLaneRingLabels` computes each glyph's angle with `laneRingGlyphAnglesDeg(...)` and then
reads `angles[i]` for every glyph. `laneRingGlyphAnglesDeg` returns `emptyList()` when
`radius <= 0f`. The radius is `laneRingLabelBaselineRadius(bandCenterRadius, capHeight, flipped)`,
which for upright lanes is `bandCenterRadius - capHeight / 2`. If that value is zero or negative,
the next line throws.

Why it is latent: the only caller is the mini bubble, which is a fixed `LANE_RING_SIZE = 56.dp`
(`FloatingGuide.kt` L150). At that size the radius is about 23.5 dp, so the baseline is about
21 dp and the guard never trips. The `drawBehind` block runs on every cooldown tick, so a future
change to the size, a smaller bubble, or a font-scale change could make it reachable.

**Fix:** `val angle = angles.getOrNull(i) ?: return@forEachIndexed`, or an early return when
`angles` is empty.

### 2. Synchronous JSON load on the main thread and in the service start path

- `MainActivity.onCreate` (L101) calls `GameData.load(this)` on the main thread before the first
  frame. `GameData.load` is `@Synchronized` and idempotent, and `loadInto` parses heroes, items,
  patch notes, and all guide files in one pass.
- `WidgetOverlayService.onCreate` (L61) calls `GameData.load(this)` first, then creates the voice
  manager, and only then calls `startForeground` (L69). On Android 12 and later, a service started
  in the background must reach `startForeground` within about 5 seconds, or the system throws
  `ForegroundServiceDidNotStartInTimeException` and the process is killed. The boot path
  (`WidgetBootReceiver`) is the one most likely to hit this, since it starts the service with no
  activity loaded.
- `loadInto` reads `heroes.json` and `items.json` twice: once through `loadHeroes`/`loadItems`
  and again through `readText` to read the `latest` flag (`Models.kt` L717–722).

With the bundled assets this is probably fast enough, so it is not the cause of a consistent crash.
It becomes a real risk on a slow or low-memory device, or once a large downloaded copy is present.

**Fixes:**
- Call `startForeground` before `GameData.load` in the service, because the notification does not
  need the data.
- Read the `latest` flag from the same parsed `JSONObject` instead of reading the file again.
- Consider moving `GameData.load` off the main thread with a loading state in `MainActivity`.

### 3. Dangling item IDs in heroes.json

Hero `coreBuild` and `coreItems` entries reference item IDs 4004 (Rafaela, Estes, Angela,
Mathilda, Floryn, Kalea, Marcel) and 3004 (Khufra). Neither ID exists in `items.json`.

- `Models.kt` L712 resolves the names with `itemsMap[...]?.name ?: b.name`, so it falls back and
  does not crash.
- The UI lookups in `HeroDetailScreen.kt` L274 use `GameData.itemsById[build.itemId]`. I did not
  confirm that the null case there is handled, so treat that call site as unverified.

This is a data-integrity problem, not a launch crash on its own. Fix the IDs in `heroes.json` or add
the missing items to `items.json`. `scripts/validate_assets.py` should catch this once it checks
hero-to-item references.

### 4. Boot receiver: unguarded foreground-service start

`WidgetBootReceiver.onReceive` calls `context.startForegroundService(...)` with no try/catch (L28).
If the platform denies the background start, the exception goes uncaught in the receiver and
can crash the process. The receiver already checks `canDrawOverlays`, so this is probably rare, but
a `try`/`catch` with a log line would make it safe.

### 5. viewModelScope coroutines without an exception handler

`AppViewModel` launches `refreshDataState`, `refreshGameDataStatus`, and `checkGameDataUpdates` on
`viewModelScope` with no `CoroutineExceptionHandler`. An exception that escapes `withContext(Dispatchers.IO)`
(for example in `statusSnapshot` or `GameDataUpdater.update()`) would crash the app. I did not
find an escaping path, but I did not read all of `GameDataUpdater.update()`. Confirm that it returns a
result instead of throwing, or wrap the bodies in `runCatching`.

### 6. Checked and safe

- **`EnemySpellTracker` restore casts (L69–71).** `trackedSpellsSaver` saves only `String` and `Int`
  values, which survive a Bundle round trip, so the `as String` and `as Int` casts hold.
- **`TtsTextNormalizer` `first()` at L68.** `spoken` returns early when `cleaned` is empty.
- **`TtsTextNormalizer` `first()` at L167.** `sentences()` keeps only non-blank pieces. The caller
  reaches this line only when `countWords(cleaned) > maxWords`, so at least one sentence exists.
- **`VoiceModelInstaller.loadModels`.** The manifest load is wrapped in a `Throwable` catch and
  degrades to an empty list. `forVoice`, `isInstalled`, and `byId` are null-safe.
- **Manifest.** The `<queries>` block for `BackgroundStartSettings` is present. The
  `WidgetOverlayService` specialUse subtype property is present, as Android 14 and later require.
- **ProGuard / R8.** `proguard-rules.pro` keeps the navigation serializers, the sherpa-onnx JNI
  surface, the `tts` and `ui.widgets` packages, and the two entry points. The app uses no
  reflection-based serialization library. `org.json` is used for the data files.
- **Resources.** All 39 `R.string` references resolve, and every referenced drawable and mipmap exists.
- **Bundled JSON.** All nine JSON files under `assets/` parse. `heroes.json` (133) and `items.json`
  (99) have unique integer IDs, and no list field has duplicate values.
- **Lazy lists.** Every `items(...)` call is keyed on `id`, and the saved-state keys are reasonable.
- **Other launch-path screens.** `HomeScreen`, `SettingsScreen`, `JetOverlay`, `AssetImage`,
  `BackgroundStartSettings`, `FloatingGuideSettings`, `GameDataUpdateSection`, and `AppTheme` were
  read in full and show no unguarded launch-time call.

## Environmental causes to rule out first

These do not show up in the code, but they match "won't open" and "always crashes" reports on Android:

1. **Install failure, which looks like "won't open".** The release build signs with the committed
   test keystore `app/keystore/mlbb-test-release.jks` unless `KEYSTORE_PATH` is set. A device that
   already has a build signed with a different key cannot update to this one. The user must uninstall
   first, which clears local data.
2. **Device and OS.** `minSdk` is 29, `targetSdk` is 36, and `compileSdk` is 37. Behaviour changes
   in newer Android versions around foreground services, overlays, and background starts are the most
   likely source of a crash that appears only on some devices.
3. **Overlay permission and OEM battery settings.** The service needs `SYSTEM_ALERT_WINDOW`, and some
   OEMs kill foreground services aggressively.

## What to collect next

1. The app writes its own logs. `MLBBPlusApplication` installs an uncaught-exception handler that
   writes a crash record, and `AppLogger` keeps its log files under the app's private `filesDir`. Ask
   the user to export the latest log, or read it with `adb` on a debuggable build.
2. `adb logcat -b crash` or `adb logcat *:E` from the moment of launch. Look for `FATAL EXCEPTION` and
   for `ForegroundServiceDidNotStartInTime`.
3. The device model, Android version, and whether the app was installed over an earlier build.

With the stack trace, each finding above can be confirmed or ruled out in a few minutes.

## Other notes

- The lint comment in `app/build.gradle.kts` cites `docs/temp/review-2026-11-27.md`, which does
  not exist. The reference should be corrected or the file restored.
- `docs/temp/review-2026-12-03.md` and `docs/temp/canvas-12022026.md` are design documents and were
  not changed by this review.

## Not covered

- Runtime behaviour on a device, including timing of the 5-second foreground deadline and the
  native sherpa-onnx library load.
- The full body of `GameDataUpdater.update()` and `GameDataOverlay.bundledEntry`, beyond what
  finding 5 requires.
- The Knowledge Base screen beyond its first 140 lines.
