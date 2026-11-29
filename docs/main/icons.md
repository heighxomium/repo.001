# Icons in MLBB Plus — Tabler Icons (KMP)

Every icon in the app (main screens, navigation, buttons, and the floating
overlay widget) is a **Tabler Icon** rendered as a Compose `ImageVector`. The
icons come from the **`dev.seyfarth:tabler-icons-kmp` 1.0.0** dependency
(Tabler Icons **v3.35.0**, ~6,000 icons) — nothing icon-related is bundled in
the APK any more, and no icon font is loaded at runtime. The version is pinned
in `gradle/libs.versions.toml`.

## How icons are used

- `ui/icons/AppIcons.kt` is the single entry point:
  - `AppIcons` is the registry of every icon the app uses, mapped to its
    Tabler equivalent (`AppIcons.Gear` → `TablerIcons.Outlined.Settings`).
    Registry names are app-stable — they predate the Tabler switch and did
    not change when the icon set was swapped, so call sites were untouched
    by the migration.
  - `AppIcon` is the shared renderer: a thin wrapper over Material 3 `Icon`
    with the app's default size (`AppDimens.IconSize`, 24dp). Decorative
    icons pass `contentDescription = null` and are hidden from accessibility
    services, exactly like Material's `Icon`.
- All icons render in Tabler's **Outlined** style (24dp grid, 2dp rounded
  strokes) so the whole UI shares one stroke weight. The library also ships
  a `Filled` category (`TablerIcons.Filled.*`) if a filled accent is ever
  needed.

## Mapping notes (previous Font Awesome names → Tabler)

The registry keeps the old FA-era property names as the stable API. Where
Tabler has no exact equivalent, the nearest Tabler icon was chosen:

| Registry name | Tabler icon | Note |
|---|---|---|
| `LayerGroup` | `Stack2` | layered items |
| `ClockRotateLeft` | `History` | |
| `ShieldHalved` | `ShieldHalf` | |
| `BookOpen` | `Book2` | open book |
| `TriangleExclamation` | `AlertTriangle` | |
| `Newspaper` | `News` | no `newspaper` icon in Tabler v3.35 |
| `CircleInfo` / `CircleQuestion` | `InfoCircle` / `Help` | |
| `CircleXmark` | `CircleX` | |
| `CircleFill` / `Circle` | `Point` / `Circle` | status dot: filled vs hollow |
| `Play` / `CirclePlay` | `PlayerPlay` | Tabler's play-in-circle |
| `Stop` | `PlayerStop` | |
| `Xmark` | `X` | |
| `ArrowUpRightFromSquare` | `ExternalLink` | |
| `MagnifyingGlass` | `Search` | |
| `ArrowDownWideShort` | `SortDescending` | |
| `Sliders` | `Adjustments` | |
| `TrashCan` | `Trash` | |
| `RotateRight` | `RotateClockwise` | |
| `ArrowTrendUp/Down` | `TrendingUp` / `TrendingDown` | |
| `WandMagicSparkles` | `Wand` | |
| `Fire` | `Flame` | |
| `Bullseye` | `Target` | |
| `Lightbulb` | `Bulb` | |
| `VolumeHigh` / `VolumeXmark` | `Volume` / `VolumeOff` | |
| `MobileScreenButton` | `DeviceMobile` | |
| `Gamepad` | `DeviceGamepad` | |
| `CartShopping` | `ShoppingCart` | |
| `Crosshairs` | `Crosshair` | |
| `GripLines` | `GripHorizontal` | |
| `QuoteLeft` | `Quote` | |
| `FlagCheckered` | `FlagCheck` | no checkered flag in Tabler v3.35 |
| `HeartPulse` | `Heartbeat` | |

## How to add an icon

1. Find the icon and its name at <https://tabler.io/icons> (outline set).
2. Add a property to `AppIcons`:
   `val SomeIcon get() = TablerIcons.Outlined.SomeIcon`.
3. Use `AppIcon(AppIcons.SomeIcon, contentDescription = …)`.

The `dev.seyfarth.tablericons.outlined.*` wildcard import in `AppIcons.kt`
already exposes every Tabler icon, so no new import is needed per icon.

## License

Tabler Icons are MIT-licensed (© Paweł Kuna); the KMP wrapper library is MIT
too. The upstream dependency is declared in `gradle/libs.versions.toml`, so no
icon asset or license text ships inside the APK.

## Non-Tabler exception: spell-tracker lane emblems

The spell tracker's five lane cells render **MLBB lane emblems** (assets/
`lanes/{exp,jungle,mid,gold,roam}.webp`, 50×50 WebP with alpha) instead of
Tabler glyphs. Source: the community repository `achedon12/mlbb`
(`public/visuels/lanes`, pinned commit `4c4b50b`). These are game-derived
fan assets — unlike the original illustrative hero/item portraits — bundled
as small decorative identifiers; the enclosing cell still carries the lane's
full accessibility semantics. While a cooldown runs, the seconds replace the
emblem (the gold border + progress bar signal the state); if an asset fails
to decode, the renderer falls back to the previous one-letter label
(`LaneIcon` in `OverlayWidgets.kt`). If the project ever needs strict
original-art policy compliance, swapping back to letters/Tabler icons is a
one-composable change.
