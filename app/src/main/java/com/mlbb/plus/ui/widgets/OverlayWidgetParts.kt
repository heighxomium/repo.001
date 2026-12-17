package com.mlbb.plus.ui.widgets

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mlbb.plus.R
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.GuideFile
import com.mlbb.plus.ui.model.RoleTypes
import com.mlbb.plus.ui.theme.MLBBPlusColors
import java.util.Locale

internal val GuideBackground = MLBBPlusColors.GithubBg.copy(alpha = 0.42f)
internal val GuideSurface = MLBBPlusColors.GithubCard.copy(alpha = 0.46f)
internal val GuideBorder = MLBBPlusColors.GithubBorder.copy(alpha = 0.48f)
internal val GuideAccent = MLBBPlusColors.Blue
internal val GuideText = MLBBPlusColors.GithubText
internal val GuideMuted = MLBBPlusColors.GithubSecondary
internal val GuideGold = MLBBPlusColors.Gold
internal val GuideRed = MLBBPlusColors.Red

/** Game clock pill with subtle progress fill showing position in the current guide step. */
@Composable
internal fun OverlayTimerPill(
    elapsedSeconds: Int,
    isRunning: Boolean,
    stepProgress: Float,
    contentDescription: String,
    onClick: () -> Unit
) {
    val timerProgressWidth by animateFloatAsState(
        targetValue = stepProgress,
        animationSpec = tween(durationMillis = 250),
        label = "timerProgress"
    )
    Box(
        modifier = Modifier
            .width(58.dp)
            .height(26.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(GuideSurface)
            .border(
                1.dp,
                if (isRunning) GuideAccent.copy(alpha = 0.65f) else GuideBorder,
                RoundedCornerShape(9.dp)
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .testTag("overlay_timer_button"),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(timerProgressWidth)
                .height(26.dp)
                .background(GuideAccent.copy(alpha = 0.28f))
                .align(Alignment.CenterStart)
        )
        OutlinedText(
            text = formatGameTime(elapsedSeconds),
            color = if (isRunning) GuideText else GuideMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1
        )
    }
}

/** Turtle/Lord countdown pill with animated state tint. */
@Composable
internal fun OverlayObjectiveButton(
    objectiveText: String,
    objectiveColor: Color,
    isAlive: Boolean,
    urgent: Boolean,
    contentDescription: String,
    onClick: () -> Unit
) {
    val animatedObjColor by animateColorAsState(
        targetValue = objectiveColor,
        animationSpec = tween(durationMillis = 220),
        label = "objectiveColor"
    )
    GuideControl(
        objectiveText,
        animatedObjColor,
        modifier = Modifier
            .width(56.dp)
            .testTag("overlay_objective_button"),
        background = animatedObjColor.copy(alpha = if (isAlive) 0.24f else if (urgent) 0.16f else 0.08f),
        borderColor = animatedObjColor.copy(alpha = if (urgent) 0.72f else 0.35f),
        fontWeight = FontWeight.Bold,
        fontSize = 10.sp,
        compact = true,
        onClick = onClick,
        contentDescription = contentDescription
    )
}

/** Role-and-plan two-stage dropdown menu inside the overlay header. */
@Composable
internal fun OverlayPlanDropdown(
    expanded: Boolean,
    menuStage: Int,
    activeRole: String,
    pendingRole: String,
    selectedPlanId: String?,
    guideAssets: Set<String>,
    guideFor: (String) -> GuideFile?,
    onDismiss: () -> Unit,
    onStageChange: (Int) -> Unit,
    onPendingRoleChange: (String) -> Unit,
    onSelectPlan: (role: String, planId: String) -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        if (menuStage == 1) {
            RoleTypes.roles.forEach { r ->
                val hasFile = r.lowercase(Locale.ROOT) in guideAssets
                DropdownMenuItem(
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (r == activeRole) {
                                AppIcon(AppIcons.Check, contentDescription = null, tint = GuideAccent, size = 12.dp)
                            }
                            Text(
                                text = r + (if (hasFile) "" else " · no guide"),
                                color = if (hasFile) GuideText else GuideMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    onClick = {
                        if (guideFor(r)?.types.isNullOrEmpty()) {
                            onSelectPlan(r, "")
                        } else {
                            onPendingRoleChange(r)
                            onStageChange(2)
                        }
                    }
                )
            }
        } else if (menuStage == 2) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = stringResource(R.string.overlay_pick_plan, pendingRole),
                        color = GuideMuted,
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                },
                onClick = { onStageChange(1) }
            )
            guideFor(pendingRole)?.types.orEmpty().forEach { plan ->
                val isCurrent = pendingRole == activeRole && plan.id == selectedPlanId
                DropdownMenuItem(
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (isCurrent) {
                                AppIcon(AppIcons.Check, contentDescription = null, tint = GuideAccent, size = 12.dp)
                            }
                            Text(
                                text = plan.label,
                                color = GuideText,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    onClick = { onSelectPlan(pendingRole, plan.id) }
                )
            }
        }
    }
}

/** Expandable Row 2 of the overlay card: current objective tip and clock adjustments. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OverlayGuideBody(
    objectiveDescription: String,
    fadeAlpha: Float,
    canUndoSlain: Boolean,
    onAdjustClock: (Int) -> Unit,
    onReset: () -> Unit,
    onUndoSlain: () -> Unit
) {
    if (objectiveDescription.isNotBlank()) {
        OutlinedText(
            text = objectiveDescription,
            color = GuideText,
            fontSize = 10.sp,
            lineHeight = 13.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("overlay_guide_text")
                .graphicsLayer { alpha = fadeAlpha }
        )
    }
    FlowRow(
        modifier = Modifier
            .graphicsLayer { alpha = fadeAlpha }
            .testTag("overlay_clock_row"),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        GuideControl("−10s", GuideMuted, compact = true) { onAdjustClock(-10) }
        GuideControl("+10s", GuideMuted, compact = true) { onAdjustClock(10) }
        GuideControl("Reset", GuideMuted, compact = true, onClick = onReset)
        if (canUndoSlain) {
            GuideControl("Undo slain", GuideGold, compact = true, onClick = onUndoSlain)
        }
    }
}

/** Role letter used in the selector: R, J, M, G or E. */
internal fun roleLetter(role: String): String = when (role) {
    "Roam" -> "R"
    "Jungle" -> "J"
    "Mid" -> "M"
    "Gold" -> "G"
    "EXP" -> "E"
    else -> role.take(1).uppercase(Locale.ROOT)
}
