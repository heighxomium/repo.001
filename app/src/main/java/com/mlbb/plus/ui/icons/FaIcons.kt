package com.mlbb.plus.ui.icons

import android.graphics.Typeface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.mlbb.plus.ui.theme.AppDimens

// ============================================================
// MLBB Plus — bundled Font Awesome 6 Free icon system.
//
// The FA 6.7.2 TTFs ship inside the APK (app/src/main/assets/
// fonts/) — no network fetch, no icon font CDN. Every glyph
// used by the app is registered below with its official FA
// code point and style, so the whole UI (home screen, buttons,
// navigation, floating widget, ...) shares one consistent
// icon language. See docs/main/fontawesome.md and the SIL OFL /
// Font Awesome Free license in assets/fonts/.
// ============================================================

/** Font Awesome 6 Free styles that are bundled with the app. */
enum class FaStyle(val assetPath: String) {
    Solid("fonts/fa-solid-900.ttf"),
    Regular("fonts/fa-regular-400.ttf")
}

/**
 * One Font Awesome glyph: its official unicode code point plus
 * the bundled font style that draws it. Immutable and cheap to
 * pass around; [glyph] renders as a single-character string.
 */
@Immutable
data class FaGlyph(val codePoint: Int, val style: FaStyle) {
    val glyph: String = String(Character.toChars(codePoint))
}

/**
 * The bundled icon registry. Names follow the official
 * Font Awesome 6 icon names, so `FaIcons.WandMagicSparkles`
 * maps to fa-wand-magic-sparkles in the FA docs.
 */
object FaIcons {
    val House = FaGlyph(0xf015, FaStyle.Solid)
    val User = FaGlyph(0xf007, FaStyle.Solid)
    val UserGroup = FaGlyph(0xf500, FaStyle.Solid)
    val LayerGroup = FaGlyph(0xf5fd, FaStyle.Solid)
    val ClockRotateLeft = FaGlyph(0xf1da, FaStyle.Solid)
    val Gear = FaGlyph(0xf013, FaStyle.Solid)
    val ShieldHalved = FaGlyph(0xf3ed, FaStyle.Solid)
    val Shield = FaGlyph(0xf132, FaStyle.Solid)
    val Newspaper = FaGlyph(0xf1ea, FaStyle.Solid)
    val BookOpen = FaGlyph(0xf518, FaStyle.Solid)
    val Book = FaGlyph(0xf02d, FaStyle.Solid)
    val CircleCheck = FaGlyph(0xf058, FaStyle.Solid)
    val TriangleExclamation = FaGlyph(0xf071, FaStyle.Solid)
    val CircleInfo = FaGlyph(0xf05a, FaStyle.Solid)
    val CircleQuestion = FaGlyph(0xf059, FaStyle.Solid)
    val CircleXmark = FaGlyph(0xf057, FaStyle.Solid)
    val CircleFill = FaGlyph(0xf111, FaStyle.Solid)
    val Circle = FaGlyph(0xf111, FaStyle.Regular)
    val CircleCheckRegular = FaGlyph(0xf058, FaStyle.Regular)
    val Check = FaGlyph(0xf00c, FaStyle.Solid)
    val Play = FaGlyph(0xf04b, FaStyle.Solid)
    val CirclePlay = FaGlyph(0xf144, FaStyle.Solid)
    val Stop = FaGlyph(0xf04d, FaStyle.Solid)
    val Xmark = FaGlyph(0xf00d, FaStyle.Solid)
    val ChevronRight = FaGlyph(0xf054, FaStyle.Solid)
    val ChevronDown = FaGlyph(0xf078, FaStyle.Solid)
    val ChevronLeft = FaGlyph(0xf053, FaStyle.Solid)
    val ArrowLeft = FaGlyph(0xf060, FaStyle.Solid)
    val ArrowRight = FaGlyph(0xf061, FaStyle.Solid)
    val ArrowUpRightFromSquare = FaGlyph(0xf08e, FaStyle.Solid)
    val MagnifyingGlass = FaGlyph(0xf002, FaStyle.Solid)
    val ArrowDownWideShort = FaGlyph(0xf160, FaStyle.Solid)
    val Sliders = FaGlyph(0xf1de, FaStyle.Solid)
    val TrashCan = FaGlyph(0xf2ed, FaStyle.Solid)
    val Download = FaGlyph(0xf019, FaStyle.Solid)
    val RotateRight = FaGlyph(0xf2f9, FaStyle.Solid)
    val Filter = FaGlyph(0xf0b0, FaStyle.Solid)
    val ArrowTrendUp = FaGlyph(0xe098, FaStyle.Solid)
    val ArrowTrendDown = FaGlyph(0xe097, FaStyle.Solid)
    val WandMagicSparkles = FaGlyph(0xe2ca, FaStyle.Solid)
    val Fire = FaGlyph(0xf06d, FaStyle.Solid)
    val Trophy = FaGlyph(0xf091, FaStyle.Solid)
    val Bullseye = FaGlyph(0xf140, FaStyle.Solid)
    val Stopwatch = FaGlyph(0xf2f2, FaStyle.Solid)
    val Clock = FaGlyph(0xf017, FaStyle.Solid)
    val Bolt = FaGlyph(0xf0e7, FaStyle.Solid)
    val Star = FaGlyph(0xf005, FaStyle.Solid)
    val StarRegular = FaGlyph(0xf005, FaStyle.Regular)
    val Lightbulb = FaGlyph(0xf0eb, FaStyle.Solid)
    val ListCheck = FaGlyph(0xf0ae, FaStyle.Solid)
    val Microphone = FaGlyph(0xf130, FaStyle.Solid)
    val VolumeHigh = FaGlyph(0xf028, FaStyle.Solid)
    val VolumeXmark = FaGlyph(0xf6a9, FaStyle.Solid)
    val MobileScreenButton = FaGlyph(0xf3cd, FaStyle.Solid)
    val Robot = FaGlyph(0xf544, FaStyle.Solid)
    val Gamepad = FaGlyph(0xf11b, FaStyle.Solid)
    val Hammer = FaGlyph(0xf6e3, FaStyle.Solid)
    val CartShopping = FaGlyph(0xf07a, FaStyle.Solid)
    val Crosshairs = FaGlyph(0xf05b, FaStyle.Solid)
    val Compass = FaGlyph(0xf14e, FaStyle.Solid)
    val GripLines = FaGlyph(0xf7a4, FaStyle.Solid)
    val QuoteLeft = FaGlyph(0xf10d, FaStyle.Solid)
    val Medal = FaGlyph(0xf5a2, FaStyle.Solid)
    val Crown = FaGlyph(0xf521, FaStyle.Solid)
    val FlagCheckered = FaGlyph(0xf11e, FaStyle.Solid)
    val HeartPulse = FaGlyph(0xf21e, FaStyle.Solid)
    val HourglassHalf = FaGlyph(0xf252, FaStyle.Solid)
    val Link = FaGlyph(0xf0c1, FaStyle.Solid)
    val Eye = FaGlyph(0xf06e, FaStyle.Solid)
}

/**
 * Loads the bundled FA typeface for [style] once per style. If the
 * asset cannot be read (e.g. stripped test environments) it falls
 * back to the platform default so layout never crashes.
 */
@Composable
fun rememberFaFontFamily(style: FaStyle): FontFamily {
    val context = LocalContext.current
    return remember(style, context) {
        try {
            FontFamily(Typeface.createFromAsset(context.assets, style.assetPath))
        } catch (ignored: Throwable) {
            // Assets survive every build variant, but never let a font hiccup crash layout.
            FontFamily.Default
        }
    }
}

/**
 * Renders a bundled Font Awesome [icon] at [size], tinted with
 * [tint]. Drop-in replacement for Material's `Icon` across the
 * app: decorative icons pass `contentDescription = null` and are
 * hidden from accessibility services, exactly like `Icon`.
 */
@Composable
fun FaIcon(
    icon: FaGlyph,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
    size: Dp = AppDimens.IconSize
) {
    val color = if (tint == Color.Unspecified) LocalContentColor.current else tint
    val fontFamily = rememberFaFontFamily(icon.style)
    // Note the explicit `this.` qualifiers: inside the semantics lambda the bare
    // name contentDescription resolves to the function parameter (a val), not the
    // SemanticsPropertyReceiver property.
    val desc = contentDescription
    val semanticsModifier = if (desc != null) {
        Modifier.semantics {
            this.contentDescription = desc
            this.role = Role.Image
        }
    } else {
        Modifier.clearAndSetSemantics {}
    }
    Box(
        modifier = modifier
            .size(size)
            .then(semanticsModifier),
        contentAlignment = Alignment.Center
    ) {
        // FA glyphs sit centred in their em box (ascent + descent == em), so a plain
        // Text at lineHeight == size renders optically centred in the box.
        Text(
            text = icon.glyph,
            color = color,
            fontFamily = fontFamily,
            fontSize = size.value.sp,
            lineHeight = size.value.sp,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}
