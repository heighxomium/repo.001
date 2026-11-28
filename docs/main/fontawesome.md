# Font Awesome 6 in MLBB Plus

Every icon in the app UI — home screen, buttons, navigation bar/rail, search
fields, status badges, dropdowns, empty states and the floating guide widget —
is drawn with **Font Awesome 6 Free** glyphs bundled inside the APK. No icon
font is fetched at runtime and no Material icon set is used for UI glyphs
anymore.

## What is bundled

| Asset | Contents |
|---|---|
| `app/src/main/assets/fonts/fa-solid-900.ttf` | FA 6 Free **Solid** (~416 KB) |
| `app/src/main/assets/fonts/fa-regular-400.ttf` | FA 6 Free **Regular** (~66 KB, hollow variants such as the idle status dot) |
| `app/src/main/assets/fonts/FONTAWESOME-LICENSE.txt` | Font Awesome Free License (SIL OFL 1.1 for the fonts, CC BY 4.0 for icons) |

Source: the official `@fortawesome/fontawesome-free` **6.7.2** npm package
(`webfonts/`), so the code points match the FA 6 icon list one-to-one.

## How it works

- `ui/icons/FaIcons.kt` is the single entry point:
  - `FaStyle` maps a style (Solid/Regular) to its bundled TTF path.
  - `FaGlyph` pairs an official FA unicode code point with its style and
    exposes the `glyph` string.
  - `FaIcons` is the registry of every glyph the app uses, named after the
    official FA 6 icon names (`FaIcons.WandMagicSparkles` = fa-wand-magic-sparkles).
  - `rememberFaFontFamily(style)` loads the typeface once per style from
    assets (falling back to the platform default if an asset is unreadable,
    e.g. in stripped test environments).
  - `FaIcon(icon, contentDescription, modifier, tint, size)` renders a glyph.
    It mirrors Material's `Icon` semantics: a null `contentDescription` marks
    the icon decorative and hides it from accessibility services.
- All screens, components (`AppButton`, `AppTopBar`, `AppSearchBar`,
  `AppStatusBadge`, `EmptyState`, …) and the overlay widgets reference
  `FaIcons.*` glyphs only.

## Sizing convention

`FaIcon(size = X)` renders the glyph at `X` sp inside an `X`-dp box. FA glyphs
sit on a 512-unit em with internal padding, so this lines up visually with
Material icons drawn at `Modifier.size(X)`. Do **not** combine `size` with a
`Modifier.size(...)` on the same `FaIcon`; the parameter is the single source
of truth.

The overlay draws its tiny controls ("x", chevrons, menu check marks) as plain
text with the FA family passed through `GuideControl(fontFamily = …)` /
`AnnotatedString` spans, so the overlay layout and its Robolectric width tests
stay byte-for-byte identical.

## Adding a new icon

1. Look up the icon at <https://fontawesome.com/v6/search?o=r&m=free> and note
   its name and unicode code point (or read `metadata/icons.yml` in the
   `@fortawesome/fontawesome-free` package).
2. Add `val SomeIcon = FaGlyph(0xfXYZ, FaStyle.Solid)` to `FaIcons`.
3. Use `FaIcon(FaIcons.SomeIcon, …)` — the glyph ships with the TTF already
   bundled, so nothing else is needed. Verify the code point exists in the
   bundled style's TTF when in doubt (the FA 6 Free Regular style covers a
   subset of icons).

## License

Font Awesome Free is licensed under the
[Font Awesome Free License](https://fontawesome.com/license/free):
the **fonts** are SIL OFL 1.1, the **icons** are CC BY 4.0. The full license
text ships in the APK at `assets/fonts/FONTAWESOME-LICENSE.txt`. Font
Awesome Free 6.7.2 by @fontawesome — <https://fontawesome.com>.
