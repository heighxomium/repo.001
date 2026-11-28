package com.mlbb.plus.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mlbb.plus.R
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.theme.AppTheme
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons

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

/**
 * Shared title/subtitle header using Material 3 surfaceContainer & theme tokens.
 * The glyph tile and the hairline below it use the brand gold gradient so every
 * screen opens with the same visual signature.
 */
@Composable
fun AppHeader(title: String, subtitle: String, icon: ImageVector) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(AppTheme.colors.headerContainer)
                .padding(horizontal = AppDimens.Space16, vertical = AppDimens.Space12),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
        ) {
            IconTile(icon = icon, size = 42.dp)
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        GradientHairline()
    }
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

/** Small uppercase subsection heading for detail panels. */
@Composable
fun SubHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.semantics { heading() }
    )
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

/** Accessible back bar fallback when custom inline header is needed. */
@Composable
fun DetailBackBar(label: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(AppTheme.colors.headerContainer)
            .padding(horizontal = AppDimens.Space12, vertical = AppDimens.Space8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space10)
    ) {
        Row(
            modifier = Modifier
                .clip(AppShapes.Chip)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, AppShapes.Chip)
                .semantics { role = Role.Button }
                .clickable { onBack() }
                .heightIn(min = AppDimens.TouchTargetMin)
                .padding(horizontal = AppDimens.Space12, vertical = AppDimens.Space8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space6)
        ) {
            AppIcon(
                icon = AppIcons.ArrowLeft,
                contentDescription = stringResource(R.string.action_back),
                tint = MaterialTheme.colorScheme.primary,
                size = AppDimens.IconSizeSmall
            )
            Text(
                text = stringResource(R.string.action_back),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
