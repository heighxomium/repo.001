package com.mlbb.plus.ui.widgets

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mlbb.plus.tts.VoiceGuideManager
import com.mlbb.plus.ui.FloatingGuideSettings
import com.mlbb.plus.ui.theme.MLBBPlusColors
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons

/**
 * The floating roam guide in its two shapes:
 *
 * - **Bubble** (both orientations): a small round button. In mini it also carries the lane cooldowns
 *   as five charging sectors. Dragging it moves the window, as
 *   before, and dragging it down onto the trash target that appears at the bottom of the
 *   screen closes the overlay (chat-head style). The bubble shrinks away from the target
 *   while it is armed, and only an intentional drop closes - a cancelled gesture never does.
 * - **Guide** (landscape only): the card, opened by tapping the bubble and collapsed by the
 *   collapse control in its header — or, in mini mode, the small lane cluster with its own
 *   return control (see [FloatingGuideSettings.widgetDisplayMode]). Rotating to portrait closes
 *   it, and the bubble remains. Portrait never shows the guide, which leaves the screen to the
 *   game.
 *
 * The transition animates in both directions. The card grows out of the bubble's position.
 * The card stays composed while the bubble is shown, so its game clock, objective state and
 * voice coach keep their state across a collapse.
 */
@Composable
fun FloatingGuide(
    role: String,
    roleType: String,
    onBack: () -> Unit,
    voice: VoiceGuideManager?
) {
    val landscape = JetOverlay.isLandscape
    var expanded by rememberSaveable { mutableStateOf(false) }
    // The guide is landscape-only: rotating to portrait collapses it, so returning to landscape
    // shows the bubble, not the card.
    LaunchedEffect(landscape) {
        if (!landscape) expanded = false
    }
    val open = guideOpen(landscape = landscape, expanded = expanded)
    // Drag-to-dismiss is bubble-only: the expanded card is repositioned by dragging, never
    // dismissed, so the trash target stays away while the card is open.
    SideEffect { JetOverlay.dismissZoneEnabled.value = !open }
    // The trash target's drop closes through the same API as everything else: onBack.
    LaunchedEffect(onBack) { JetOverlay.onDismiss = onBack }
    val dismissArmed = JetOverlay.dismissArmed.value
    var spellsOpen by rememberSaveable { mutableStateOf(false) }
    // Mini replaces the card with its own small cluster, so the wide tracker window is never
    // needed there — and must not stay up, because an overlay window eats touches across its
    // whole width. Read through the same revision the widget uses, so a mode change in Settings
    // resizes a running window too.
    val context = LocalContext.current
    val settingsRevision = FloatingGuideSettings.revision
    val miniMode = remember(settingsRevision, context) {
        FloatingGuideSettings.widgetDisplayMode(context) == FloatingGuideSettings.MODE_MINI
    }
    // Mini's readout at rest is the bubble itself: five lane sectors charging empty -> full, painted
    // from the snapshot the cluster publishes (see LaneRing, and design-canvas/mini-mode-03.html for
    // why full means ready). Landscape only, mini only, and only while something is publishing — so
    // the other two modes and every portrait bubble keep the plain shield they ship with today.
    val miniRing = LaneRing.snapshot.let {
        if (showsLaneRing(landscape = landscape, mini = miniMode, snapshot = it)) it else null
    }
    // The Android window must be resized too: a wrap-content window can otherwise
    // constrain Compose to its old compact width when the tracker opens.
    LaunchedEffect(open, spellsOpen, miniMode, JetOverlay.screenWidthDp) {
        JetOverlay.setTrackerWindowExpanded(open && spellsOpen && !miniMode)
    }
    val progress by animateFloatAsState(
        targetValue = if (open) 1f else 0f,
        animationSpec = tween(durationMillis = TRANSITION_MS, easing = FastOutSlowInEasing),
        label = "floatingGuideOpen"
    )

    Box(contentAlignment = Alignment.TopCenter) {
        // The card. Grows from the top-centre, which is where the bubble sits.
        Box(
            modifier = Modifier
                .visibleSlot(progress > 0f)
                .graphicsLayer {
                    val scale = START_SCALE + (1f - START_SCALE) * progress
                    scaleX = scale
                    scaleY = scale
                    alpha = progress
                    transformOrigin = TransformOrigin(0.5f, 0f)
                }
        ) {
            RoamGuideWidget(
                role = role,
                roleType = roleType,
                voice = voice,
                spellsOpen = spellsOpen,
                onSpellsOpenChange = { spellsOpen = it },
                onCollapseToBubble = { expanded = false }
            )
        }

        // The bubble. It shrinks away as the card opens, and ducks away from the trash
        // target while an armed drag is about to dismiss it.
        Box(
            modifier = Modifier
                .visibleSlot(progress < 1f)
                .graphicsLayer {
                    alpha = 1f - progress
                    val scale = (1f - BUBBLE_SHRINK * progress) *
                        (if (dismissArmed) BUBBLE_DISMISS_SHRINK else 1f)
                    scaleX = scale
                    scaleY = scale
                }
        ) {
            Box(
                modifier = Modifier
                    // The ring needs a 9 dp band outside the shield, so the bubble grows 4 dp in mini
                    // and stays exactly today's 52 dp everywhere else.
                    .size(if (miniRing != null) LANE_RING_SIZE else BUBBLE_SIZE)
                    .clip(CircleShape)
                    .background(BubbleBackground)
                    .border(1.dp, BubbleBorder, CircleShape)
                    // drawBehind, so the sectors land on top of the glass and under the shield icon.
                    .laneRing(miniRing)
                    .clickable(enabled = landscape) { expanded = true }
                    .semantics {
                        contentDescription = when {
                            !landscape -> "Roam guide. Turn the phone sideways to open it."
                            miniRing != null -> laneRingAnnouncement(miniRing.coolingCount)
                            else -> "Open the roam guide"
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                AppIcon(
                    icon = AppIcons.ShieldHalved,
                    contentDescription = null,
                    tint = MLBBPlusColors.Gold,
                    size = 26.dp
                )
                // The five lane names on the band, and only while the band exists. They sit above the
                // sectors (drawBehind paints under children) and clear of the 26 dp shield, and they
                // take no touches: the bubble's own clickable still owns the tap that opens the widget.
                miniRing?.let { ring ->
                    LaneRingBandLabels(
                        sectors = ring.sectors,
                        modifier = Modifier
                            .matchParentSize()
                            .testTag("overlay_mini_ring_labels")
                    )
                }
            }
        }
    }
}

/** True only when the guide may be shown: it is landscape-only, and the player opened it. */
internal fun guideOpen(landscape: Boolean, expanded: Boolean): Boolean = landscape && expanded

/**
 * Keeps the content composed but gives it no size and no place while [visible] is false. A
 * hidden child therefore does not enlarge the overlay window, which would otherwise block touches
 * over the game. Hiding with alpha or scale alone would leave a window-sized transparent area.
 */
private fun Modifier.visibleSlot(visible: Boolean): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    if (visible) {
        layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
    } else {
        layout(0, 0) {}
    }
}

/**
 * The drag-to-dismiss target: a trash circle at the bottom centre of the screen, shown only
 * while the floating bubble is being dragged. It arms - grows and turns red - while the
 * bubble is over it; releasing the bubble there closes the overlay. It lives in its own
 * NOT_TOUCHABLE overlay window (see JetOverlay.showDismissTarget), so it can never eat
 * touches; it is a drop zone, not a button.
 */
@Composable
internal fun DismissTarget(active: Boolean) {
    val scale by animateFloatAsState(
        targetValue = if (active) 1.15f else 1f,
        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
        label = "dismissTargetScale"
    )
    Box(
        modifier = Modifier
            .size(DISMISS_TARGET_SIZE)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(if (active) DismissArmedBackground else DismissBackground)
            .border(2.dp, if (active) DismissArmedBorder else DismissBorder, CircleShape)
            .semantics {
                contentDescription = "Close the floating guide. Release the bubble here to dismiss it."
            },
        contentAlignment = Alignment.Center
    ) {
        AppIcon(
            icon = AppIcons.TrashCan,
            contentDescription = null,
            tint = if (active) DismissArmedBorder else DismissBorder,
            size = 26.dp
        )
    }
}

private const val TRANSITION_MS = 280
private const val START_SCALE = 0.4f
private const val BUBBLE_SHRINK = 0.5f
private const val BUBBLE_DISMISS_SHRINK = 0.72f
private val BUBBLE_SIZE = 52.dp
private val DISMISS_TARGET_SIZE = DISMISS_TARGET_SIZE_DP.dp

// Deep-navy glass bubble with a gold-tinted ring, so the floating widget reads
// as part of the brand while staying translucent over bright gameplay frames.
private val BubbleBackground = Brush.verticalGradient(
    listOf(
        MLBBPlusColors.GithubSurface.copy(alpha = 0.94f),
        MLBBPlusColors.GithubBg.copy(alpha = 0.92f)
    )
)
private val BubbleBorder = MLBBPlusColors.Gold.copy(alpha = 0.45f)

// Trash target: dark glass while idle, red while armed (a bubble is about to be dropped on it).
private val DismissBackground = MLBBPlusColors.GithubSurface.copy(alpha = 0.92f)
private val DismissBorder = MLBBPlusColors.GithubSecondary.copy(alpha = 0.8f)
private val DismissArmedBackground = MLBBPlusColors.Red.copy(alpha = 0.28f)
private val DismissArmedBorder = MLBBPlusColors.Red
