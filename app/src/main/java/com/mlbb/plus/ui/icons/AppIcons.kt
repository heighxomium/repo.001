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
import dev.seyfarth.tablericons.outlined.Adjustments
import dev.seyfarth.tablericons.outlined.AlertTriangle
import dev.seyfarth.tablericons.outlined.ArrowLeft
import dev.seyfarth.tablericons.outlined.ArrowRight
import dev.seyfarth.tablericons.outlined.Bolt
import dev.seyfarth.tablericons.outlined.Book
import dev.seyfarth.tablericons.outlined.Book2
import dev.seyfarth.tablericons.outlined.Bulb
import dev.seyfarth.tablericons.outlined.Check
import dev.seyfarth.tablericons.outlined.ChevronDown
import dev.seyfarth.tablericons.outlined.ChevronLeft
import dev.seyfarth.tablericons.outlined.ChevronRight
import dev.seyfarth.tablericons.outlined.Circle
import dev.seyfarth.tablericons.outlined.CircleCheck
import dev.seyfarth.tablericons.outlined.CircleX
import dev.seyfarth.tablericons.outlined.Clock
import dev.seyfarth.tablericons.outlined.Compass
import dev.seyfarth.tablericons.outlined.Crosshair
import dev.seyfarth.tablericons.outlined.Crown
import dev.seyfarth.tablericons.outlined.DeviceGamepad
import dev.seyfarth.tablericons.outlined.DeviceMobile
import dev.seyfarth.tablericons.outlined.Download
import dev.seyfarth.tablericons.outlined.ExternalLink
import dev.seyfarth.tablericons.outlined.Eye
import dev.seyfarth.tablericons.outlined.Filter
import dev.seyfarth.tablericons.outlined.FlagCheck
import dev.seyfarth.tablericons.outlined.Flame
import dev.seyfarth.tablericons.outlined.GripHorizontal
import dev.seyfarth.tablericons.outlined.Hammer
import dev.seyfarth.tablericons.outlined.Heartbeat
import dev.seyfarth.tablericons.outlined.Help
import dev.seyfarth.tablericons.outlined.History
import dev.seyfarth.tablericons.outlined.Home
import dev.seyfarth.tablericons.outlined.Hourglass
import dev.seyfarth.tablericons.outlined.InfoCircle
import dev.seyfarth.tablericons.outlined.Link
import dev.seyfarth.tablericons.outlined.ListCheck
import dev.seyfarth.tablericons.outlined.Medal
import dev.seyfarth.tablericons.outlined.Microphone
import dev.seyfarth.tablericons.outlined.News
import dev.seyfarth.tablericons.outlined.PlayerPlay
import dev.seyfarth.tablericons.outlined.PlayerStop
import dev.seyfarth.tablericons.outlined.Point
import dev.seyfarth.tablericons.outlined.Quote
import dev.seyfarth.tablericons.outlined.Robot
import dev.seyfarth.tablericons.outlined.Rocket
import dev.seyfarth.tablericons.outlined.RotateClockwise
import dev.seyfarth.tablericons.outlined.Search
import dev.seyfarth.tablericons.outlined.Settings
import dev.seyfarth.tablericons.outlined.Shield
import dev.seyfarth.tablericons.outlined.ShieldHalf
import dev.seyfarth.tablericons.outlined.ShoppingCart
import dev.seyfarth.tablericons.outlined.SortDescending
import dev.seyfarth.tablericons.outlined.Stack2
import dev.seyfarth.tablericons.outlined.Star
import dev.seyfarth.tablericons.outlined.Stopwatch
import dev.seyfarth.tablericons.outlined.Target
import dev.seyfarth.tablericons.outlined.Trash
import dev.seyfarth.tablericons.outlined.TrendingDown
import dev.seyfarth.tablericons.outlined.TrendingUp
import dev.seyfarth.tablericons.outlined.Trophy
import dev.seyfarth.tablericons.outlined.User
import dev.seyfarth.tablericons.outlined.Users
import dev.seyfarth.tablericons.outlined.Volume
import dev.seyfarth.tablericons.outlined.VolumeOff
import dev.seyfarth.tablericons.outlined.Wand
import dev.seyfarth.tablericons.outlined.X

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
// see docs/main/icons.md for the mapping notes). To add an icon:
// add a property pointing at TablerIcons.Outlined.<Name> and
// import its extension property (the explicit imports below
// cover every Tabler icon this registry uses).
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
