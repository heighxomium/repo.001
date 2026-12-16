# Icons and emblem art

## 1. Where icons come from

Every glyph in the app is a **Tabler Icon** (v3.35.0, MIT) rendered in the Outlined style through `dev.seyfarth:tabler-icons-kmp` 1.0.0 (`gradle/libs.versions.toml`). No icon font, drawable or vector XML is bundled for UI glyphs; the only raster art in the app is the hero/item portraits and the five lane emblems (§5). The launcher icon is a separate adaptive XML (§6).

`ui/icons/AppIcons.kt` exposes every icon as an `ImageVector` under a stable app-side name, so screens never import Tabler directly:

```kotlin
object AppIcons {
    val House get() = TablerIcons.Outlined.Home
    // … 75 properties
}

@Composable
fun AppIcon(
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,     // defaults to LocalContentColor
    size: Dp = AppDimens.IconSize,        // 24 dp; IconSizeSmall = 18 dp inline
)
```

Call sites use `AppIcon(AppIcons.Gear, contentDescription = null)` (decorative) or a description for actionable icons. The bottom navigation uses `House`, `UserGroup`, `LayerGroup`, `ClockRotateLeft`, `Gear` for Home, Heroes, Items, Patch, Settings.

## 2. Registry (75 names)

| App name | Tabler Outlined | App name | Tabler Outlined | App name | Tabler Outlined |
|---|---|---|---|---|---|
| `House` | `Home` | `User` | `User` | `UserGroup` | `Users` |
| `LayerGroup` | `Stack2` | `ClockRotateLeft` | `History` | `Gear` | `Settings` |
| `ShieldHalved` | `ShieldHalf` | `Shield` | `Shield` | `Newspaper` | `News` |
| `BookOpen` | `Book2` | `Book` | `Book` | `CircleCheck` | `CircleCheck` |
| `TriangleExclamation` | `AlertTriangle` | `CircleInfo` | `InfoCircle` | `CircleQuestion` | `Help` |
| `CircleXmark` | `CircleX` | `CircleFill` | `Point` | `Circle` | `Circle` |
| `CircleCheckRegular` | `CircleCheck` | `Check` | `Check` | `Play` | `PlayerPlay` |
| `CirclePlay` | `PlayerPlay` | `Stop` | `PlayerStop` | `Xmark` | `X` |
| `ChevronRight` | `ChevronRight` | `ChevronDown` | `ChevronDown` | `ChevronLeft` | `ChevronLeft` |
| `ArrowLeft` | `ArrowLeft` | `ArrowRight` | `ArrowRight` | `ArrowUpRightFromSquare` | `ExternalLink` |
| `MagnifyingGlass` | `Search` | `ArrowDownWideShort` | `SortDescending` | `Sliders` | `Adjustments` |
| `TrashCan` | `Trash` | `Download` | `Download` | `RotateRight` | `RotateClockwise` |
| `Rocket` | `Rocket` | `Filter` | `Filter` | `ArrowTrendUp` | `TrendingUp` |
| `ArrowTrendDown` | `TrendingDown` | `WandMagicSparkles` | `Wand` | `Fire` | `Flame` |
| `Trophy` | `Trophy` | `Bullseye` | `Target` | `Stopwatch` | `Stopwatch` |
| `Clock` | `Clock` | `Bolt` | `Bolt` | `Star` | `Star` |
| `StarRegular` | `Star` | `Lightbulb` | `Bulb` | `ListCheck` | `ListCheck` |
| `Microphone` | `Microphone` | `VolumeHigh` | `Volume` | `VolumeXmark` | `VolumeOff` |
| `MobileScreenButton` | `DeviceMobile` | `Robot` | `Robot` | `Gamepad` | `DeviceGamepad` |
| `Hammer` | `Hammer` | `CartShopping` | `ShoppingCart` | `Crosshairs` | `Crosshair` |
| `Compass` | `Compass` | `GripLines` | `GripHorizontal` | `QuoteLeft` | `Quote` |
| `Medal` | `Medal` | `Crown` | `Crown` | `FlagCheckered` | `FlagCheck` |
| `HeartPulse` | `Heartbeat` | `HourglassHalf` | `Hourglass` | `Link` | `Link` |
| `Eye` | `Eye` | `EyeOff` | `EyeOff` | `Mail` | `Mail` |
| `Lock` | `Lock` | `Key` | `Key` | `BrandGoogle` | `BrandGoogle` |

### Mapping notes

The app-side names are the ones the codebase has always used; each points at the nearest Tabler glyph. Nearest matches worth knowing: `House→Home`, `UserGroup→Users`, `LayerGroup→Stack2`, `ClockRotateLeft→History`, `ShieldHalved→ShieldHalf`, `Newspaper→News`, `BookOpen→Book2`, `TriangleExclamation→AlertTriangle`, `CircleInfo→InfoCircle`, `CircleQuestion→Help`, `CircleXmark→CircleX`, `CircleFill→Point`, `Xmark→X`, `ArrowUpRightFromSquare→ExternalLink`, `MagnifyingGlass→Search`, `ArrowDownWideShort→SortDescending`, `Sliders→Adjustments`, `TrashCan→Trash`, `RotateRight→RotateClockwise`, `Fire→Flame`, `Bullseye→Target`, `Lightbulb→Bulb`, `VolumeHigh→Volume`, `VolumeXmark→VolumeOff`, `MobileScreenButton→DeviceMobile`, `Gamepad→DeviceGamepad`, `Crosshairs→Crosshair`, `GripLines→GripHorizontal`, `QuoteLeft→Quote`, `FlagCheckered→FlagCheck`, `HeartPulse→Heartbeat`, `HourglassHalf→Hourglass`. Deliberate aliases (two names, one glyph): `Play`/`CirclePlay` → `PlayerPlay`, `Star`/`StarRegular` → `Star`, `CircleCheck`/`CircleCheckRegular` → `CircleCheck`.

`BrandGoogle` is the one third-party mark in the registry: Tabler's monochrome `BrandGoogle`, drawn at `IconSizeSmall` inside the "Continue with Google" button and tinted by the button's content colour like any other icon. It is deliberately not recoloured into Google's four brand colours — the button says which provider it uses in words, and a flat outline stays legible in both themes (`screens.md` §1). Its namesake row is the only icon in this table that is not the app's own choice of glyph.

## 3. Adding an icon

1. Find the glyph at <https://tabler.io/icons> (Outlined set) and note its KMP property name (`dev.seyfarth.tablericons.outlined.<Name>`).
2. Add one property to `AppIcons`: `val Gauge get() = TablerIcons.Outlined.Gauge` — the wildcard import already covers every Tabler icon.
3. Use it through `AppIcon(AppIcons.Gauge, …)`; do not import `TablerIcons` in a screen.
4. Add the row to the table above.

## 4. Sizes

`AppDimens.IconSize` = 24 dp (leading icons, buttons, navigation), `AppDimens.IconSizeSmall` = 18 dp (inline badges, chips). Every icon inside a clickable row still sits in a 48 dp touch target (`TouchTargetMin`).

## 5. Lane emblems (raster art)

`assets/lanes/{exp,jungle,mid,gold,roam}.webp` — 200 × 200 WebP with alpha, taken from **MLBBDex** (`achedon12/mlbb`, `public/visuels/lanes`, pinned commit `4c4b50b` of 2026-11-28; the five blobs are byte-identical at `02bb24d`, the `main`/`develop` head on 2026-12-05, so re-pinning would change nothing). Both overlay shapes that name a lane render these five files: the spell tracker's five cells in the card and mini's five lane circles in the pentagon (`LaneIcon` in `ui/widgets/EnemySpellTracker.kt`; `laneAssetName` next to it is the lane → file map shared by both). The tile is drawn at 20 dp (card) and 20 dp inside mini's 44 dp circle, so the bitmap is downsampled at draw time. While a cooldown runs the seconds replace the emblem; if an asset fails to decode, the renderer falls back to the one-letter label (`laneLetter`). Mini also spells the lane under the tile (`laneShortLabel` in `ui/widgets/LaneRing.kt`: `ROAM · JGL · EXP · GOLD · MID`).

Enhancement recipe (the originals are 50 × 50 and went blurry at cell density): the bundled copies were upscaled 4× to 200 × 200 with a Lanczos filter, given one unsharp-mask pass, and saved as WebP with alpha preserved. It was done once with an image editor and is deliberately not scripted in `support/scripts/`; a replacement emblem should follow the same three steps so the five tiles keep the same look.

`support/scripts/validation/validate_assets.py` fails when any of the five files is missing or unreadable and warns when the short side is under 100 px (`LANE_MIN_EDGE`), so a raw 50 px original dropped into the bundle does not pass silently. Hero and item portraits (`assets/heroes/portraits/<slug|id>.webp`, mostly 224 px; `assets/items/portraits/<id>.webp`, ~100 px) are referenced by the JSON and checked by the same validator; a missing portrait renders the letter fallback in `AssetImage`.

**Licence.** The emblems are Moonton artwork that MLBBDex redistributes from the community wiki; MLBBDex's MIT licence explicitly does **not** cover `public/visuels/`, where the files are included "for illustration and information" and removed at the rights holder's request. They are used here on the same terms — illustration only, not a claim of ownership — and must go if Moonton asks. Provenance row: [`links.md` §7](links.md#7-provenance-and-methodology).

## 6. Launcher icon

Adaptive icon only: `res/mipmap-anydpi-v26/ic_launcher.xml` references `drawable/ic_launcher_background.xml`, `drawable/ic_launcher_foreground.xml` and `drawable/ic_launcher_monochrome.xml` (vector XML, themed-icon ready). There are no legacy PNG densities; `minSdk 29` guarantees the adaptive path.

## 7. License

Tabler Icons are MIT-licensed (© Paweł Kuna); the KMP wrapper library is MIT too. The upstream dependency is declared in `gradle/libs.versions.toml`, so no icon asset or license text ships inside the APK, and no attribution screen is required or shown.
