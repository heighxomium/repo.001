package com.mlbb.plus.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily

// ============================================================
// Shared overlay theme: deep-navy surfaces, gold accent, and
// monospace numerals + sans-serif prose for in-match HUD.
// ============================================================

object MLBBPlusColors {
    val GithubBg = Color(0xFF0B0C10)
    val GithubCard = Color(0xFF1A1B2E)
    val GithubSurface = Color(0xFF25263F)
    val GithubBorder = Color(0xFF2E3049)
    val GithubText = Color(0xFFEDEDF7)
    val GithubSecondary = Color(0xFF8B8EAA)
    val GithubDisabled = Color(0xFF8B8EAA)

    val Header = Color(0xFF181A2D)

    val Gold = Color(0xFFFFD700)
    val GoldDark = Color(0xFFD4A900)
    val GoldBg = Color(0xFFFFD700).copy(alpha = 0.15f)

    val Green = Color(0xFF3DDC97)
    val Red = Color(0xFFE5334B)
    val Orange = Color(0xFFF59E0B)
    val Blue = Color(0xFF4C9AFF)
    val Teal = Color(0xFF2DD4BF)
    val BlueOld = Blue

    val TierS = Gold
    val TierA = Blue
    val TierB = Color(0xFF8B8EAA)
    val TrackerCooling = Color(0x663A2E0D)

    val PatchBuff = Green
    val PatchNerf = Red
    val PatchRevamp = Gold
    val PatchAdjust = GithubSecondary
    val PatchReversion = Orange

    val Advanced = Orange
    val AdvancedBg = Color(0xFFF59E0B).copy(alpha = 0.15f)

    val OP = Gold
    val Meta = Green
}

private val Mono = FontFamily.Monospace
private val BaseType = Typography()
private val MLBBPlusTypography = Typography(
    displayLarge = BaseType.displayLarge.copy(fontFamily = Mono),
    displayMedium = BaseType.displayMedium.copy(fontFamily = Mono),
    displaySmall = BaseType.displaySmall.copy(fontFamily = Mono),
    headlineLarge = BaseType.headlineLarge.copy(fontFamily = Mono),
    headlineMedium = BaseType.headlineMedium.copy(fontFamily = Mono),
    headlineSmall = BaseType.headlineSmall.copy(fontFamily = Mono),
    titleLarge = BaseType.titleLarge.copy(fontFamily = FontFamily.SansSerif),
    titleMedium = BaseType.titleMedium.copy(fontFamily = FontFamily.SansSerif),
    titleSmall = BaseType.titleSmall.copy(fontFamily = FontFamily.SansSerif),
    bodyLarge = BaseType.bodyLarge.copy(fontFamily = FontFamily.SansSerif),
    bodyMedium = BaseType.bodyMedium.copy(fontFamily = FontFamily.SansSerif),
    bodySmall = BaseType.bodySmall.copy(fontFamily = FontFamily.SansSerif),
    labelLarge = BaseType.labelLarge.copy(fontFamily = FontFamily.SansSerif),
    labelMedium = BaseType.labelMedium.copy(fontFamily = FontFamily.SansSerif),
    labelSmall = BaseType.labelSmall.copy(fontFamily = FontFamily.SansSerif)
)

@Composable
fun MLBBPlusTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = MLBBPlusColors.Gold,
            onPrimary = Color.Black,
            background = MLBBPlusColors.GithubBg,
            onBackground = MLBBPlusColors.GithubText,
            surface = MLBBPlusColors.GithubCard,
            onSurface = MLBBPlusColors.GithubText,
            surfaceVariant = MLBBPlusColors.GithubSurface,
            onSurfaceVariant = MLBBPlusColors.GithubSecondary,
            outline = MLBBPlusColors.GithubBorder,
            secondary = MLBBPlusColors.Gold,
            onSecondary = Color.Black,
            error = MLBBPlusColors.Red,
            onError = Color.White
        ),
        typography = MLBBPlusTypography,
        content = content
    )
}

object AppTheme {
    val colors: AppExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalAppExtendedColors.current
}

@Composable
fun AppUiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val dynamic = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            if (darkTheme) {
                dynamic.copy(primary = AppColorTokens.Gold, onPrimary = AppColorTokens.InkOnGold)
            } else {
                dynamic.copy(primary = AppColorTokens.GoldDeep, onPrimary = Color.White)
            }
        }
        darkTheme -> AppDarkColorScheme
        else -> AppLightColorScheme
    }
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors
    CompositionLocalProvider(LocalAppExtendedColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            content = content
        )
    }
}
