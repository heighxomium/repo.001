package com.mlbb.plus.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.theme.AppTheme
import com.mlbb.plus.ui.icons.AppIcon

/**
 * Consistent small section heading used throughout the screens.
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

/** Thin brand-gradient divider used under headers and between sections. */
@Composable
fun GradientHairline(modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(2.dp)
            .background(
                Brush.horizontalGradient(
                    listOf(
                        primary.copy(alpha = 0.55f),
                        primary.copy(alpha = 0.16f),
                        Color.Transparent
                    )
                )
            )
    )
}

/**
 * Rounded gradient tile that hosts a single brand icon — the shared
 * "icon chip" used by headers, empty states and settings rows.
 */
@Composable
fun IconTile(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = AppDimens.IconSize
) {
    val primary = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .size(size)
            .clip(AppShapes.Card)
            .background(
                Brush.linearGradient(
                    listOf(primary.copy(alpha = 0.22f), primary.copy(alpha = 0.10f))
                )
            )
            .border(1.dp, primary.copy(alpha = 0.35f), AppShapes.Card),
        contentAlignment = Alignment.Center
    ) {
        AppIcon(
            icon = icon,
            contentDescription = null,
            tint = primary,
            size = iconSize
        )
    }
}

/**
 * Subtle brand wash behind screen content: a whisper of gold at the
 * top easing into the plain background, so screens feel connected to
 * the header instead of starting on a flat wall of colour.
 */
@Composable
fun Modifier.screenBackground(): Modifier {
    val background = MaterialTheme.colorScheme.background
    val wash = MaterialTheme.colorScheme.primary.copy(alpha = 0.055f)
    return this.background(Brush.verticalGradient(listOf(wash, background, background)))
}

/** Consistent tier chip for hero cards, including the S+ meta tier. */
@Composable
fun TierBadge(tier: String, modifier: Modifier = Modifier) {
    val normalized = tier.trim().uppercase().ifBlank { "—" }
    val tint = tierSemanticColor(normalized)
    Box(
        modifier
            .clip(RoundedCornerShape(7.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f))
            .border(1.dp, tint.copy(alpha = 0.72f), RoundedCornerShape(7.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = normalized,
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.2.sp),
            color = tint,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1
        )
    }
}

@Composable
fun tierSemanticColor(tier: String): Color {
    val normalized = tier.trim().uppercase()
    val ext = AppTheme.colors
    return when {
        normalized.startsWith("S") -> ext.tierS
        normalized.startsWith("A") -> ext.tierA
        normalized.startsWith("B") -> ext.tierB
        // "C" is a real tier in the ranking data (22 of 133 heroes) and is offered as a
        // filter chip, so it needs its own tint rather than the "unknown tier" colour.
        normalized.startsWith("C") -> ext.tierC
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

/** Role-tinted fallback portrait background. */
fun roleColor(role: String): Color = when (role.trim().lowercase()) {
    "tank" -> Color(0xFF5B9BD5)
    "fighter" -> Color(0xFFE07A5F)
    "assassin" -> Color(0xFFB07AE5)
    "mage" -> Color(0xFF8B7CF6)
    "marksman" -> Color(0xFFE6A23C)
    "support" -> Color(0xFF42BFA5)
    else -> Color(0xFFC99A25)
}
