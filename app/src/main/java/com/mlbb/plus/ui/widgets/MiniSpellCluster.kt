package com.mlbb.plus.ui.widgets

/* Mini mode: five lane circles around the collapse control. See OverlayWidgets.kt for the file map. */

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mlbb.plus.ui.components.LaneIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.icons.AppIcon
import androidx.compose.ui.semantics.Role
import java.util.Locale

/**
 * Mini mode's whole widget: the five enemy lanes as 44 dp circles at the points of a pentagon, each
 * carrying its lane emblem, with one control in the dead centre that folds the widget back to the bubble.
 *
 * The geometry is the mock's, measured in design-canvas/mini-mode-03.html: a 43 dp circumradius, so
 * the cluster is a circle 134 dp across — the same *shape* as the bubble it collapses to, a little over
 * twice the size. The lane order is [LANE_RING_ORDER] (ROAM at 12 o'clock, then JG, EXP, GOLD, MID
 * clockwise), which is the order the bubble's ring paints: a gold sector at 2 o'clock and the JG circle
 * at 2 o'clock are the same lane, and that is what makes the ring readable without opening this.
 *
 * Same taps as the card's tracker — tap marks the lane's spell used, tap again cancels the cooldown,
 * long-press switches spell — over the same hoisted [trackedSpells], so switching display mode never
 * resets a running countdown. There is no timer, no role selector and no guide row here: in mini the
 * game clock starts on its own (see [widgetModeLayout]), which is what keeps the seconds on these
 * circles moving while the widget is open or collapsed.
 *
 * Dragging is deliberately NOT the centre control's job. The container around the whole overlay takes
 * the gesture past the touch slop, so you can already drag from anywhere and a tap still lands; making
 * the centre the only drag surface would be a regression. The centre does one thing — collapse — which
 * also keeps the trash target's rule intact: dismissal stays "collapse, then drag onto the trash".
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MiniSpellCluster(
    elapsedSeconds: Int,
    availableSpells: List<TrackedSpell>,
    trackedSpells: List<TrackedLaneSpell>,
    onTrackedSpellsChange: (List<TrackedLaneSpell>) -> Unit,
    fadeAlpha: Float,
    returnLabel: String,
    onSpellUsed: (spellName: String, cooldownSeconds: Int) -> Unit,
    onReturnToBubble: () -> Unit,
    modifier: Modifier = Modifier
) {
    var openPickerLane by remember { mutableStateOf<String?>(null) }
    val offsets = lanePentagonOffsets(MINI_PENTAGON_RADIUS_DP)
    Box(
        modifier = modifier
            .testTag("overlay_mini_cluster")
            .size(MINI_CLUSTER_SIZE)
            .clip(CircleShape)
            // The card's idle fade, in colour alphas rather than a layer alpha, for the same reason:
            // the lane circles are the readout and must stay at full opacity.
            .background(GuideBackground.copy(alpha = GuideBackground.alpha * fadeAlpha))
            .border(1.dp, GuideBorder.copy(alpha = GuideBorder.alpha * fadeAlpha), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        LANE_RING_ORDER.forEachIndexed { index, lane ->
            val laneSpell = trackedSpells.firstOrNull { it.lane == lane } ?: return@forEachIndexed
            val spell = availableSpells.firstOrNull { it.name == laneSpell.spell.name } ?: laneSpell.spell
            val remaining = laneCooldownRemaining(spell.cooldownSeconds, laneSpell.usedAtSeconds, elapsedSeconds)
            val isCoolingDown = remaining > 0
            val urgent = remaining in 1..LANE_RING_URGENT_SECONDS
            val charge = laneRingCharge(spell.cooldownSeconds, laneSpell.usedAtSeconds, elapsedSeconds)
            val (offsetXDp, offsetYDp) = offsets.getOrElse(index) { 0f to 0f }

            Box(
                modifier = Modifier
                    .size(MINI_LANE_SIZE)
                    .offset(offsetXDp.dp, offsetYDp.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clip(CircleShape)
                        .background(if (isCoolingDown) TrackerSurfaceCooling else TrackerSurface)
                        .border(
                            1.dp,
                            if (isCoolingDown) TrackerGold.copy(alpha = 0.72f) else TrackerBorder,
                            CircleShape
                        )
                        // The lane's own charge, on the inside of its border: the same fraction the
                        // bubble is painting, so one number is drawn twice rather than twice measured.
                        // Full gold is what "he still has it" looks like — laneRingCharge is 1f for a
                        // spell that was never used and for one that just came back, so no branch here
                        // is needed for the resting state, and none is allowed to disagree.
                        .drawBehind {
                            val inset = 2.5.dp.toPx()
                            drawArc(
                                color = if (urgent) GuideRed else TrackerGold,
                                startAngle = -90f,
                                sweepAngle = 360f * charge,
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = Size(size.width - inset * 2f, size.height - inset * 2f),
                                style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                        .combinedClickable(
                            onClick = {
                                if (!isCoolingDown) onSpellUsed(spell.name, spell.cooldownSeconds)
                                onTrackedSpellsChange(
                                    trackedSpells.map { current ->
                                        if (current.lane == lane) {
                                            current.copy(usedAtSeconds = if (isCoolingDown) null else elapsedSeconds)
                                        } else current
                                    }
                                )
                            },
                            onLongClick = { openPickerLane = lane },
                            onLongClickLabel = "Change $lane battle spell"
                        )
                        .semantics {
                            contentDescription = laneSpellDescription(lane, spell.name, remaining)
                        }
                        .testTag("overlay_mini_lane_${lane.lowercase(Locale.ROOT)}"),
                    contentAlignment = Alignment.Center
                ) {
                    // Two lines rather than one swap: the lane's name stays put while the slot above
                    // it holds the emblem, then the seconds left from the moment he uses it. The name
                    // is what makes a 20 dp tile unambiguous at a glance, and it keeps a number
                    // attached to a lane when the ring is on the other side of the screen.
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (isCoolingDown) {
                            OutlinedText(
                                text = shortCooldown(remaining),
                                color = if (urgent) GuideRed else TrackerGold.copy(alpha = 0.95f),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        } else {
                            // The same emblem the card's tracker renders, from the achedon12/mlbb lane
                            // set bundled at 200x200, at the card's own size. Mini was drawn with
                            // vector glyphs first; the real art won.
                            LaneIcon(
                                lane = lane,
                                fallbackLetter = laneLetter(lane),
                                fallbackColor = GuideText,
                                modifier = Modifier.size(MINI_LANE_ICON_SIZE)
                            )
                        }
                        OutlinedText(
                            text = laneShortLabel(lane),
                            color = GuideText,
                            fontSize = MINI_LANE_LABEL_SIZE,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.3.sp,
                            maxLines = 1,
                            // A large system font scale is the one way this stops fitting: the tile
                            // is dp, the label is sp, so at 200% the word outgrows the circle. Truncate
                            // rather than spill sideways over the neighbouring lane's cell.
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            // Decorative: the cell's own sentence already names the lane, the spell and
                            // the seconds, so reading the name twice to TalkBack is a worse UX.
                            modifier = Modifier.clearAndSetSemantics { }
                        )
                    }
                }

                LaneSpellPickerMenu(
                    expanded = openPickerLane == lane,
                    spells = availableSpells,
                    selectedName = laneSpell.spell.name,
                    onDismiss = { openPickerLane = null },
                    onPick = { picked ->
                        onTrackedSpellsChange(
                            trackedSpells.map { current ->
                                if (current.lane == lane) current.copy(spell = picked, usedAtSeconds = null)
                                else current
                            }
                        )
                    }
                )
            }
        }

        // The way out, in the dead centre where the mock puts it. One job: collapse to the bubble,
        // which keeps the clock and every cooldown alive — and the bubble is where the ring carries
        // on painting them, so nothing about a running countdown is lost by leaving this screen.
        Box(
            modifier = Modifier
                .size(MINI_CENTER_SIZE)
                .clip(CircleShape)
                .background(GuideSurface)
                .border(1.dp, GuideBorder, CircleShape)
                .clickable(role = Role.Button, onClick = onReturnToBubble)
                .semantics { contentDescription = returnLabel }
                .testTag("overlay_mini_return"),
            contentAlignment = Alignment.Center
        ) {
            AppIcon(
                icon = AppIcons.ChevronLeft,
                contentDescription = null,
                tint = GuideMuted,
                size = 13.dp
            )
        }
    }
}
