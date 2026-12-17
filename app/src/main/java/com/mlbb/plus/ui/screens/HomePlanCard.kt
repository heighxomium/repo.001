package com.mlbb.plus.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.appHairlineBorder
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.GuideFile
import com.mlbb.plus.ui.model.GuideType
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.theme.AppTheme
import java.util.Locale

/**
 * The plan: what is selected, what it means this game, and what to build.
 *
 * One card and one boundary level — no gradient strip, no gold border, no gold title. Gold is
 * reserved for interaction (the selected segment, the fix/link actions, the primary button), so
 * the card reads as content and the two controls read as things you can press.
 */
@Composable
internal fun HomePlanCard(
    selectedRole: String,
    selectedRoleType: String,
    roles: List<String>,
    typeIds: List<String>,
    guide: GuideFile?,
    guideType: GuideType?,
    livePatch: String,
    heroesById: Map<Int, Hero>,
    onRoleChange: (String) -> Unit,
    onRoleTypeChange: (String) -> Unit,
    onHeroClick: (Int) -> Unit,
    onOpenDataStatus: () -> Unit,
    modifier: Modifier = Modifier
) {
    val guidePatch = guide?.patch?.substringBefore("-")?.ifBlank { livePatch } ?: livePatch
    val guideStale = guide != null && guide.patch.isNotBlank() && livePatch.isNotBlank() &&
        guide.patch.substringBefore("-") != livePatch

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = AppShapes.CardLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = appHairlineBorder()
    ) {
        Column(
            modifier = Modifier.padding(AppDimens.Space16),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space16)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space4)) {
                Text(
                    text = stringResource(R.string.home_role_guide, selectedRole),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    // Two lines, never one: a long role name at 200% text must wrap, not truncate.
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
                    Text(
                        text = stringResource(R.string.home_plan_patch, guidePatch),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val updated = guide?.updated?.trim().orEmpty()
                    if (updated.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.home_plan_updated, updated),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (guide != null && guideStale) {
                StaleGuideNotice(
                    guidePatch = guide.patch.ifBlank { livePatch },
                    livePatch = livePatch,
                    onOpenDataStatus = onOpenDataStatus
                )
            }

            // The position selector is never hidden: a role whose guide file is missing must still
            // be one tap away from a role that has one, or the missing-guide state would trap the
            // reader on the screen that just told them the guide is missing.
            HomeRoleSelectors(
                selectedRole = selectedRole,
                selectedRoleType = selectedRoleType,
                roles = roles,
                typeIds = typeIds,
                typeLabelFor = { typeId -> guide?.type(typeId)?.shortLabel ?: typeId },
                onRoleChange = onRoleChange,
                onRoleTypeChange = onRoleTypeChange
            )

            when {
                guide == null -> HomePlanEmpty(selectedRole = selectedRole)
                guideType != null -> {
                    // Keep the first view to one plain-language takeaway. Competitive detail is
                    // still here, but users choose when they want the longer briefing.
                    val quickSummary = guideType.blurb.ifBlank { guideType.playstyle }
                    if (quickSummary.isNotBlank()) {
                        Text(
                            text = quickSummary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.widthIn(max = HOME_PROSE_MAX_WIDTH)
                        )
                    }
                    HomeDisclosureCard(
                        title = stringResource(R.string.home_details_title),
                        subtitle = stringResource(R.string.home_details_subtitle),
                        cardTag = "home_plan_details",
                        toggleTag = "home_plan_details_toggle",
                        bodyTag = "home_plan_details_body",
                        stateKey = "details:${guide.role}:${guideType.id}",
                        headerMinHeight = 56.dp
                    ) {
                        if (guideType.playstyle.isNotBlank() && guideType.playstyle != quickSummary) {
                            Text(
                                text = guideType.playstyle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.widthIn(max = HOME_PROSE_MAX_WIDTH)
                            )
                        }
                        GuideTypeBriefing(
                            guideType = guideType,
                            heroesById = heroesById,
                            onHeroClick = onHeroClick,
                            onOpenDataStatus = onOpenDataStatus,
                            roleKey = guide.role
                        )
                    }
                }
            }
        }
    }
}

/**
 * Missing guide: what is missing *and* what still works. A one-sentence notice read as an error;
 * this is a state of the data, and the overlay the screen launches is unaffected by it.
 */
@Composable
private fun HomePlanEmpty(selectedRole: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_empty_plan"),
        verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIcon(
                icon = AppIcons.BookOpen,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                size = AppDimens.IconSize
            )
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                Text(
                    text = stringResource(R.string.home_empty_title, selectedRole.lowercase(Locale.ROOT)),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.home_empty_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        listOf(
            R.string.home_empty_bullet_timer,
            R.string.home_empty_bullet_spells,
            R.string.home_empty_bullet_guide
        ).forEach { bullet ->
            Text(
                text = stringResource(R.string.bullet_item, stringResource(bullet)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.widthIn(max = HOME_PROSE_MAX_WIDTH)
            )
        }
    }
}

/** Stale guide warning as an inline notice row, not a badge: text, icon and the data-status link. */
@Composable
private fun StaleGuideNotice(
    guidePatch: String,
    livePatch: String,
    onOpenDataStatus: () -> Unit
) {
    val ext = AppTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_guide_stale_notice"),
        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8),
        verticalAlignment = Alignment.Top
    ) {
        AppIcon(
            icon = AppIcons.TriangleExclamation,
            contentDescription = null,
            tint = ext.warning,
            size = AppDimens.IconSizeSmall
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)
        ) {
            Text(
                text = stringResource(R.string.home_plan_stale, guidePatch, livePatch),
                style = MaterialTheme.typography.bodySmall,
                color = ext.warning
            )
            ApiSourceLink(
                onOpenDataStatus = onOpenDataStatus,
                modifier = Modifier.testTag("home_stale_api_source")
            )
        }
    }
}
