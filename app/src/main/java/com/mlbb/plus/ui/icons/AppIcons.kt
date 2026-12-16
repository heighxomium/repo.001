package com.mlbb.plus.ui.icons

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import com.mlbb.plus.ui.theme.AppDimens
import dev.seyfarth.tablericons.TablerIcons
import dev.seyfarth.tablericons.outlined.*

// ============================================================
// MLBB Plus — Tabler Icons through the Tabler Icons KMP library.
//
// Icons come from the `dev.seyfarth:tabler-icons-kmp` dependency
// (Tabler Icons v3.35.0, MIT — https://tabler.io/icons); nothing
// icon-related is bundled in the APK any more. Every icon renders
// in Tabler's Outlined style so the whole UI (home screen, buttons,
// navigation, floating widget, ...) shares one stroke weight.
//
// `AppIcons` keeps the registry names the app has always used, so
// call sites did not have to change when the icon set was swapped;
// each property points at the Tabler equivalent (nearest match —
// see support/docs/main/icons.md for the mapping notes). To add an icon:
// add a property pointing at TablerIcons.Outlined.<Name> and
// import the extension property (the wildcard import below
// already covers every Tabler icon).
// ============================================================

/**
 * The app's icon registry: Tabler Icons exposed as [ImageVector]s
 * under stable app-side names.
 */
object AppIcons {
    val House get() = TablerIcons.Outlined.Home
    val User get() = TablerIcons.Outlined.User
    val UserGroup get() = TablerIcons.Outlined.Users
    val LayerGroup get() = TablerIcons.Outlined.Stack2
    val ClockRotateLeft get() = TablerIcons.Outlined.History
    val Gear get() = TablerIcons.Outlined.Settings
    val ShieldHalved get() = TablerIcons.Outlined.ShieldHalf
    val Shield get() = TablerIcons.Outlined.Shield
    val Lock get() = TablerIcons.Outlined.Lock
    val Key get() = TablerIcons.Outlined.Key
    val Newspaper get() = TablerIcons.Outlined.News
    val BookOpen get() = TablerIcons.Outlined.Book2
    val Book get() = TablerIcons.Outlined.Book
    val CircleCheck get() = TablerIcons.Outlined.CircleCheck
    val TriangleExclamation get() = TablerIcons.Outlined.AlertTriangle
    val CircleInfo get() = TablerIcons.Outlined.InfoCircle
    val CircleQuestion get() = TablerIcons.Outlined.Help
    val CircleXmark get() = TablerIcons.Outlined.CircleX
    val CircleFill get() = TablerIcons.Outlined.Point
    val Circle get() = TablerIcons.Outlined.Circle
    val CircleCheckRegular get() = TablerIcons.Outlined.CircleCheck
    val Check get() = TablerIcons.Outlined.Check
    val Play get() = TablerIcons.Outlined.PlayerPlay
    val CirclePlay get() = TablerIcons.Outlined.PlayerPlay
    val Stop get() = TablerIcons.Outlined.PlayerStop
    val Xmark get() = TablerIcons.Outlined.X
    val ChevronRight get() = TablerIcons.Outlined.ChevronRight
    val ChevronDown get() = TablerIcons.Outlined.ChevronDown
    val ChevronLeft get() = TablerIcons.Outlined.ChevronLeft
    val ArrowLeft get() = TablerIcons.Outlined.ArrowLeft
    val ArrowRight get() = TablerIcons.Outlined.ArrowRight
    val ArrowUpRightFromSquare get() = TablerIcons.Outlined.ExternalLink
    val MagnifyingGlass get() = TablerIcons.Outlined.Search
    val ArrowDownWideShort get() = TablerIcons.Outlined.SortDescending
    val Sliders get() = TablerIcons.Outlined.Adjustments
    val TrashCan get() = TablerIcons.Outlined.Trash
    val Download get() = TablerIcons.Outlined.Download
    val RotateRight get() = TablerIcons.Outlined.RotateClockwise
    val Rocket get() = TablerIcons.Outlined.Rocket
    val Filter get() = TablerIcons.Outlined.Filter
    val ArrowTrendUp get() = TablerIcons.Outlined.TrendingUp
    val ArrowTrendDown get() = TablerIcons.Outlined.TrendingDown
    val WandMagicSparkles get() = TablerIcons.Outlined.Wand
    val Fire get() = TablerIcons.Outlined.Flame
    val Trophy get() = TablerIcons.Outlined.Trophy
    val Bullseye get() = TablerIcons.Outlined.Target
    val Stopwatch get() = TablerIcons.Outlined.Stopwatch
    val Clock get() = TablerIcons.Outlined.Clock
    val Bolt get() = TablerIcons.Outlined.Bolt
    val Star get() = TablerIcons.Outlined.Star
    val StarRegular get() = TablerIcons.Outlined.Star
    val Lightbulb get() = TablerIcons.Outlined.Bulb
    val ListCheck get() = TablerIcons.Outlined.ListCheck
    val Microphone get() = TablerIcons.Outlined.Microphone
    val VolumeHigh get() = TablerIcons.Outlined.Volume
    val VolumeXmark get() = TablerIcons.Outlined.VolumeOff
    val MobileScreenButton get() = TablerIcons.Outlined.DeviceMobile
    val Robot get() = TablerIcons.Outlined.Robot
    val Gamepad get() = TablerIcons.Outlined.DeviceGamepad
    val Hammer get() = TablerIcons.Outlined.Hammer
    val CartShopping get() = TablerIcons.Outlined.ShoppingCart
    val Crosshairs get() = TablerIcons.Outlined.Crosshair
    val Compass get() = TablerIcons.Outlined.Compass
    val GripLines get() = TablerIcons.Outlined.GripHorizontal
    val QuoteLeft get() = TablerIcons.Outlined.Quote
    val Medal get() = TablerIcons.Outlined.Medal
    val Crown get() = TablerIcons.Outlined.Crown
    val FlagCheckered get() = TablerIcons.Outlined.FlagCheck
    val HeartPulse get() = TablerIcons.Outlined.Heartbeat
    val HourglassHalf get() = TablerIcons.Outlined.Hourglass
    val Link get() = TablerIcons.Outlined.Link
    val Eye get() = TablerIcons.Outlined.Eye
    val EyeOff get() = TablerIcons.Outlined.EyeOff
    val Mail get() = TablerIcons.Outlined.Mail

    /**
     * Google's mark for the sign-in button. Tabler ships a monochrome outline, so it is drawn in
     * the button's own content colour like every other icon: the app never recolours a third-party
     * logo into brand colours of its own, and a flat outline reads correctly in both themes.
     */
    val BrandGoogle get() = TablerIcons.Outlined.BrandGoogle
}

/**
 * Renders a Tabler [icon] at [size], tinted with [tint]. Drop-in
 * replacement for Material's `Icon` across the app: decorative icons
 * pass `contentDescription = null` and are hidden from accessibility
 * services, exactly like `Icon`.
 */
@Composable
fun AppIcon(
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
    size: Dp = AppDimens.IconSize
) {
    val color = if (tint == Color.Unspecified) LocalContentColor.current else tint
    Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        modifier = modifier.size(size),
        tint = color
    )
}
