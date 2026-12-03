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

## Lane emblems in the spell tracker (quality-enhanced)

**Both** in-game shapes that name a lane render the **MLBB lane emblems**
(assets/`lanes/{exp,jungle,mid,gold,roam}.webp`) from the community
repository `achedon12/mlbb` (`public/visuels/lanes`, pinned commit
`4c4b50b`): the spell tracker's five cells in the card, and mini's five lane
circles in the pentagon. They are the same renderer (`LaneIcon`) and the same
five files, so the two shapes can never disagree about what a lane looks like.
The originals are 50×50 and went blurry at cell density, so the bundled copies
are **quality-enhanced to 200×200** (4× Lanczos upscale plus an unsharp-mask
pass, alpha preserved; a maintenance note: the enhancement recipe is documented
here rather than scripted in `scripts/`). Both shapes render the tile at
**20 dp** — the card inside its 22 dp cell, mini inside a 44 dp circle — so the bitmap is downsampled
at draw time, sharp, not blurry. Upstream has not moved: the five blobs are identical
at `4c4b50b` and at the later `a2d6ba11`, so re-pinning would change nothing.
These are game-derived fan assets (see the provenance caveat below); in the
card, while a cooldown runs the seconds replace the emblem, and if an asset
fails to decode the renderer falls back to the one-letter label (`laneLetter`,
inside `LaneIcon` in `OverlayWidgets.kt`).

Mini also **names every lane in text** — `laneShortLabel`, 7 sp under the tile
inside the circle and 6 sp on the bubble's ring band, spelling `ROAM · JGL · EXP
· GOLD · MID`. Clock position was the only other thing saying which sector was which.
The tile paid for it: mini's emblem was 28 dp and is 20 dp now, which is also what
matched the card's size, so one tile size and one fallback letter serve both shapes
(the per-shape fallback size `LaneIcon` briefly grew was deleted with the difference).
Four characters is the label's budget — a 66° sector at the band's centre radius is
~27 dp of arc, and `GOLD` at 6 sp is ~15 dp wide. A vector-redraw variant was tried and reverted on
2026-11-29 in favour of the authentic emblems — mini was drawn as vector
glyphs for the same reason and reverted the same way on 2026-12-01.

`scripts/validate_assets.py` checks all five files exist, parse as WebP and
are at least 100 px on the short side, so dropping a raw 50 px original into
the bundle warns instead of passing silently.
