package com.mlbb.plus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppStatusBadge
import com.mlbb.plus.ui.components.LaneIcon
import com.mlbb.plus.ui.components.appHairlineBorder
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.theme.AppTheme
import java.util.Locale

@Composable
internal fun patchTokenColor(token: PatchToken): Color {
    val ext = AppTheme.colors
    return when (token) {
        PatchToken.BUFF, PatchToken.NEW -> ext.patchBuff
        PatchToken.NERF, PatchToken.REMOVED -> ext.patchNerf
        PatchToken.REVAMP -> ext.patchRevamp
        PatchToken.ADJUST, PatchToken.FIX -> ext.patchAdjust
        PatchToken.REVERSION -> ext.patchReversion
        PatchToken.VISUAL -> MaterialTheme.colorScheme.tertiary
        PatchToken.CHANGE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

internal fun patchTokenIcon(token: PatchToken): ImageVector = when (token) {
    PatchToken.BUFF -> AppIcons.ArrowTrendUp
    PatchToken.NERF -> AppIcons.ArrowTrendDown
    PatchToken.REVAMP -> AppIcons.WandMagicSparkles
    PatchToken.ADJUST, PatchToken.REVERSION, PatchToken.FIX -> AppIcons.Sliders
    PatchToken.VISUAL -> AppIcons.Eye
    PatchToken.NEW -> AppIcons.CircleCheck
    PatchToken.REMOVED -> AppIcons.CircleXmark
    PatchToken.CHANGE -> AppIcons.CircleInfo
}

@Composable
internal fun patchBadgeColor(type: String): Color = patchTokenColor(classifyPatchType(type).first())

@Composable
internal fun PatchTabRow(
    tabs: List<PatchTabDescriptor>,
    selectedTab: PatchTabDescriptor,
    onSelect: (PatchTabDescriptor) -> Unit
) {
    Surface(
        shape = AppShapes.CardLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = appHairlineBorder()
    ) {
        PrimaryTabRow(
            selectedTabIndex = tabs.indexOfFirst { it.id == selectedTab.id }.coerceAtLeast(0),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.primary,
            divider = {}
        ) {
            tabs.forEach { t ->
                val label = when (t.kind) {
                    PatchTabDescriptor.Kind.CURRENT -> stringResource(R.string.patch_tab_current)
                    PatchTabDescriptor.Kind.ADVANCED -> stringResource(R.string.patch_tab_advanced)
                    PatchTabDescriptor.Kind.EVENT -> stringResource(R.string.patch_tab_nov01)
                }
                Tab(
                    selected = selectedTab.id == t.id,
                    onClick = { onSelect(t) },
                    text = { Text(label, style = MaterialTheme.typography.labelLarge) },
                    modifier = Modifier.testTag("patch_tab_${t.id}")
                )
            }
        }
    }
}

/**
 * Expandable patch-notes card with optional 48 dp portrait, 3 dp left accent bar (split vertically
 * for compound tags such as `BUFF+NERF`), full-width title row beside chevron so narrow phones
 * never crush hero/item names, and wrapping [FlowRow] for status badge + inspect chip underneath.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PatchCard(
    title: String,
    body: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    badgeLabel: String? = null,
    badgeColor: Color? = null,
    secondaryAccentColor: Color? = null,
    badgeIcon: ImageVector? = null,
    portrait: (@Composable () -> Unit)? = null,
    linkHint: String? = null,
    inspectTag: String? = null,
    onClick: (() -> Unit)? = null,
    backdrop: (@Composable BoxScope.() -> Unit)? = null,
    expandedContent: (@Composable () -> Unit)? = null
) {
    val stateLabel = stringResource(
        if (expanded) R.string.patch_state_expanded else R.string.patch_state_collapsed
    )
    val hasBadge = !badgeLabel.isNullOrBlank() && badgeColor != null
    val hasInspect = !linkHint.isNullOrBlank() && onClick != null

    val cardBody: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (badgeColor != null) {
                        Modifier
                            .patchAccentBar(primary = badgeColor, secondary = secondaryAccentColor)
                            .padding(start = AppDimens.Space12)
                    } else {
                        Modifier
                    }
                ),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = AppDimens.TouchTargetMin)
                    .clip(AppShapes.Card)
                    .semantics {
                        role = Role.Button
                        stateDescription = stateLabel
                    }
                    .clickable(onClick = onToggle),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space10)
            ) {
                if (portrait != null) {
                    portrait()
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                AppIcon(
                    icon = AppIcons.ChevronDown,
                    contentDescription = stringResource(
                        if (expanded) R.string.action_collapse_named else R.string.action_expand_named,
                        title
                    ),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    size = AppDimens.IconSizeSmall,
                    modifier = Modifier.graphicsLayer { rotationZ = if (expanded) 180f else 0f }
                )
            }

            if (hasBadge || hasInspect) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)
                ) {
                    if (!badgeLabel.isNullOrBlank() && badgeColor != null) {
                        AppStatusBadge(
                            text = badgeLabel,
                            color = badgeColor,
                            leadingIcon = badgeIcon,
                            modifier = Modifier
                                .padding(end = AppDimens.Space8)
                                .align(Alignment.CenterVertically)
                        )
                    }
                    if (!linkHint.isNullOrBlank() && onClick != null) {
                        Row(
                            modifier = Modifier
                                .heightIn(min = AppDimens.TouchTargetMin)
                                .clip(AppShapes.Card)
                                .semantics { role = Role.Button }
                                .clickable(onClick = onClick)
                                .then(if (inspectTag != null) Modifier.testTag(inspectTag) else Modifier),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space4)
                        ) {
                            Text(
                                text = linkHint,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            AppIcon(
                                icon = AppIcons.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                size = AppDimens.IconSizeSmall
                            )
                        }
                    }
                }
            }

            if (expanded) {
                if (expandedContent != null) {
                    expandedContent()
                } else {
                    Text(
                        text = body,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    val padding = PaddingValues(horizontal = AppDimens.Space12, vertical = AppDimens.Space16)
    if (backdrop != null) {
        Card(
            modifier = modifier.fillMaxWidth(),
            shape = AppShapes.CardLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            border = appHairlineBorder(),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                backdrop()
                Box(modifier = Modifier.padding(padding)) {
                    cardBody()
                }
            }
        }
    } else {
        AppCard(modifier = modifier, contentPadding = padding) {
            cardBody()
        }
    }
}

/**
 * Draws the 3 dp left accent bar without `IntrinsicSize.Min` so nested `FlowRow` and weighted
 * title rows never trigger an intrinsic-height collapse inside `LazyColumn`.
 */
private fun Modifier.patchAccentBar(primary: Color, secondary: Color?): Modifier =
    drawBehind {
        val barWidth = 3.dp.toPx()
        val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
        if (secondary == null) {
            drawRoundRect(
                color = primary,
                topLeft = Offset.Zero,
                size = Size(barWidth, size.height),
                cornerRadius = radius
            )
        } else {
            val half = size.height / 2f
            drawRect(color = primary, topLeft = Offset.Zero, size = Size(barWidth, half))
            drawRect(color = secondary, topLeft = Offset(0f, half), size = Size(barWidth, half))
        }
    }

/** 48 dp hero portrait with an optional decorative 16 dp bottom-right [LaneIcon] badge. */
@Composable
internal fun PatchHeroPortrait(card: PatchHeroCardModel) {
    val hero = card.hero
    Box(modifier = Modifier.size(48.dp)) {
        if (hero != null) {
            HeroImage(
                hero = hero,
                modifier = Modifier
                    .size(48.dp)
                    .clip(AppShapes.IconTile),
                contentDescription = ""
            )
        } else {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(AppShapes.IconTile)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = card.change.heroName.firstOrNull()?.toString()?.uppercase(Locale.ROOT) ?: "?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        val laneKey = card.laneKey
        if (laneKey != null) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                LaneIcon(
                    lane = laneKey,
                    fallbackLetter = laneKey.take(1),
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OverlayCoverageCard(
    shortVersion: String,
    rows: List<OverlayCoverageRow>
) {
    AppCard {
        Text(
            text = stringResource(R.string.patch_overlay_coverage),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        rows.forEach { row ->
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(AppDimens.Space4),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.padding(end = AppDimens.Space8),
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (row.laneKey != null) {
                        LaneIcon(
                            lane = row.laneKey,
                            fallbackLetter = row.laneKey.take(1),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = stringResource(
                            R.string.patch_coverage_row,
                            row.role,
                            row.typeCount,
                            row.patch
                        ),
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AppStatusBadge(
                    text = if (row.isOlder) {
                        stringResource(R.string.patch_status_older_than, shortVersion)
                    } else {
                        stringResource(R.string.patch_status_current)
                    },
                    color = if (row.isOlder) AppTheme.colors.warning else AppTheme.colors.success,
                    leadingIcon = if (row.isOlder) AppIcons.TriangleExclamation else AppIcons.CircleCheck
                )
            }
        }
    }
}
