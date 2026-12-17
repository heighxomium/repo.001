package com.mlbb.plus.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.theme.AppColorTokens
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import java.util.Locale

/** Soft hairline used on cards, search bars, tab rails, and quiet dividers. */
@Composable
fun appHairlineColor(): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)

/** Slightly stronger hairline for floating docks and navigation chrome. */
@Composable
fun appDockHairlineColor(): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)

/** Whisper divider used inside cards and tables. */
@Composable
fun appDividerColor(): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)

@Composable
fun appHairlineBorder(): BorderStroke = BorderStroke(1.dp, appHairlineColor())

@Composable
fun appDockHairlineBorder(): BorderStroke = BorderStroke(1.dp, appDockHairlineColor())

/** Whisper top-to-transparent primary wash shared by spotlight header cards. */
@Composable
fun appAmbientWash(): Brush = Brush.verticalGradient(
    listOf(
        MaterialTheme.colorScheme.primary.copy(alpha = 0.07f),
        Color.Transparent
    )
)

/** Shared hairline styling for explorer filter chips (unselected surface + soft active container). */
@Composable
fun appFilterChipColors(): SelectableChipColors = FilterChipDefaults.filterChipColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainer,
    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
)

@Composable
fun appFilterChipBorder(selected: Boolean): BorderStroke =
    BorderStroke(1.dp, if (selected) Color.Transparent else appHairlineColor())

@Composable
fun appAssistChipBorder(active: Boolean): BorderStroke =
    BorderStroke(1.dp, if (active) Color.Transparent else appHairlineColor())

/**
 * Consistent small section heading (calm eyebrow) used throughout the screens.
 */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.semantics { heading() }
    )
}

/** Subtle 1dp horizontal hairline used under headers and between sections. */
@Composable
fun GradientHairline(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(appHairlineColor())
    )
}

/**
 * Concentric rounded tile that hosts a single icon — the shared "icon chip"
 * matching Home's explore cards, setup card, empty states, and settings rows.
 */
@Composable
fun IconTile(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    iconSize: Dp = AppDimens.IconSizeSmall,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(AppShapes.IconTile)
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        AppIcon(
            icon = icon,
            contentDescription = null,
            tint = tint,
            size = iconSize
        )
    }
}

/**
 * Quiet tabular-numeral pill used for patch labels, counts, and metadata across screens.
 */
@Composable
fun AppMetricPill(
    text: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
        border = appHairlineBorder(),
        modifier = if (description != null) {
            modifier.semantics { contentDescription = description }
        } else {
            modifier
        }
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = contentColor,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = AppDimens.Space10, vertical = AppDimens.Space4)
        )
    }
}

/**
 * Quiet pill pairing a semantic status dot with a short label (matching Home's spotlight status).
 */
@Composable
fun AppStatusDotPill(
    text: String,
    dotColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = appHairlineBorder(),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = AppDimens.Space10, vertical = AppDimens.Space4),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space6)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(dotColor, CircleShape)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

/**
 * Subtle brand wash behind screen content: a whisper of primary tint at the
 * top easing into the plain background, so screens share one calm canvas.
 */
@Composable
fun Modifier.screenBackground(): Modifier {
    val background = MaterialTheme.colorScheme.background
    val wash = MaterialTheme.colorScheme.primary.copy(alpha = 0.055f)
    return this.background(Brush.verticalGradient(listOf(wash, background, background)))
}

/** Role-tinted fallback portrait background. */
fun roleColor(role: String): Color = when (role.trim().lowercase(Locale.ROOT)) {
    "tank" -> AppColorTokens.RoleTank
    "fighter" -> AppColorTokens.RoleFighter
    "assassin" -> AppColorTokens.RoleAssassin
    "mage" -> AppColorTokens.RoleMage
    "marksman" -> AppColorTokens.RoleMarksman
    "support" -> AppColorTokens.RoleSupport
    else -> AppColorTokens.RoleFallback
}
