package com.mlbb.plus.ui.widgets

/*
 * The mini-mode lane ring: the floating bubble's cooldown readout.
 *
 * Mini has no card, so the thing you glance at is the bubble. This file gives that bubble five
 * sectors — one per enemy lane — that charge from empty to full while the enemy's battle spell is
 * cooling, and sit FULL while he still has it. The same numbers draw mini's lane cluster, so the
 * two shapes cannot disagree: the cluster says "86 seconds", the ring says "28 % of the way back".
 *
 * Design history (measurements, the four settled rules and the plain-words rationale) lives in
 * design-canvas/mini-mode-03.html. The parts that are load-bearing in code:
 *   - the ring is painted in mini only, and in landscape only — portrait stays a plain bubble for
 *     every mode, which is already how the app behaves;
 *   - a full sector means READY (rule 3), which is the reverse of "an empty socket is ready";
 *   - the arc is gold the whole time it exists: FULL gold while he still has the spell, and it
 *     drains to empty the moment it is spent, then loads back up to full as the cooldown runs out.
 *     Red is the last few seconds. (Canvas 03 §2 offered a steel resting state as variant A and gold
 *     as variant B; variant B is what shipped, on the user's ask — one colour, fullness carries the
 *     meaning, so there is nothing new to learn about what gold means.)
 *   - the lane circles themselves wear the bundled `assets/lanes/<lane>.webp` emblems (the
 *     achedon12/mlbb lane set), NOT drawn glyphs — `LaneIcon` renders them in both shapes, so the
 *     card's tracker row and this cluster can never disagree about what a lane looks like;
 *   - each lane is named in text as well as art — `laneShortLabel`, on the band and in the
 *     cluster — because position is the only other thing telling you which sector is which. On the
 *     band the name is bent along the arc, one glyph at a time, in the same draw pass as the
 *     sector it names, so text and arc share one set of angles; the two lower lanes (EXP, GOLD)
 *     are written the other way round so every name still reads left to right;
 *   - the cluster publishes into [LaneRing] rather than the lane list moving here, so there is
 *     still exactly one owner of the countdowns (RoamGuideWidget) and no second copy to drift.
 */

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.mlbb.plus.ui.theme.MLBBPlusColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The five lanes, clockwise from 12 o'clock, in BOTH shapes. The ring and the pentagon put the same
 * lane on the same clock position on purpose: that is what lets the ring be read without opening it.
 * (The shipped tracker row still orders lanes EXP, JG, MID, GOLD, ROAM — that ordering belongs to
 * the card's row, not to this one.)
 */
internal val LANE_RING_ORDER = listOf("ROAM", "JG", "EXP", "GOLD", "MID")

/** One sector spans 66° with a 6° gap, so five of them read as five lanes and not as a progress bar. */
internal const val LANE_RING_SECTOR_SPAN_DEG = 66f

/** 360 / 5. The step between sector centres, and between pentagon lane centres. */
internal const val LANE_RING_STEP_DEG = 72f

/** Under this many seconds left, the sector turns red — the same cue the card's tracker uses. */
internal const val LANE_RING_URGENT_SECONDS = 10

/** The bubble grows from 52 dp to this while the ring is painted, so a 9 dp band fits outside the shield. */
internal val LANE_RING_SIZE = 56.dp

/** Band thickness, measured off the mock as 0.18 x outer radius and rounded to whole dp. */
internal val LANE_RING_BAND = 9.dp

/** Width of the black outline around each band letter, as a fraction of the font size (the mock's is ~0.14 em). */
internal const val LANE_RING_LABEL_OUTLINE_EM = 0.14f

private val LaneRingGold = MLBBPlusColors.Gold
private val LaneRingUrgent = MLBBPlusColors.Red
private val LaneRingTrack = MLBBPlusColors.GithubBorder.copy(alpha = 0.32f)

/** One lane's slice of the ring. */
internal data class LaneRingSector(
    val lane: String,
    /** 0f the instant the spell is used, 1f when it is ready again. A ready lane is FULL. */
    val charge: Float,
    /**
     * The spell is available. Kept separate from [charge] because it is what the ring is *for* —
     * the announcement counts cooldowns, and a full sector is exactly what "ready" looks like.
     */
    val ready: Boolean,
    /** Almost back: red, like the card's urgent objective pill. */
    val urgent: Boolean
)

/** What mini's cluster publishes for the bubble to paint. Immutable, so the bubble never mutates it. */
internal data class LaneRingSnapshot(val sectors: List<LaneRingSector>) {
    /** Lanes currently counting down — the only ones worth telling a screen reader about. */
    val coolingCount: Int get() = sectors.count { !it.ready }
}

/**
 * The one-way publication from the widget that owns the countdowns to the bubble that draws them.
 *
 * Deliberately not a second source of truth: [LaneRingSnapshot] is rebuilt from the same
 * `trackedSpells` + game clock every time either changes, and the bubble only ever reads it. When
 * mini is not up — card modes, or the service torn down — the cluster stops publishing and the
 * bubble goes back to being a plain shield on its own.
 */
internal object LaneRing {
    var snapshot: LaneRingSnapshot? by mutableStateOf(null)
        private set

    fun publish(next: LaneRingSnapshot?) {
        if (snapshot != next) snapshot = next
    }
}

/**
 * Canvas 03 rules 1 and 8: the ring belongs to mini, to landscape, and to the moments when the
 * cluster is actually running. Everything else keeps today's plain shield bubble, which is what the
 * app already does upright — portrait refuses the guide in four separate places, and none of them
 * move for this.
 */
internal fun showsLaneRing(landscape: Boolean, mini: Boolean, snapshot: LaneRingSnapshot?): Boolean =
    landscape && mini && snapshot != null && snapshot.sectors.isNotEmpty()

/**
 * The lane's name as the HUD spells it, for the text printed on the ring band and under each
 * pentagon emblem. One letter is not enough once the emblem is 20 dp wide, and the full key would be
 * "Jungle" — so this is the label players actually read, which is where `JGL` comes from: the
 * internal key has been `JG` since the guide files, and the roster keeps using it.
 *
 * Four characters is the ceiling, because that is what fits a sector's arc at the band's radius (see
 * `LaneRingTest.aLabelIsNeverSoLongItLeaksOutOfTheBand`); an unknown key is clamped rather than
 * trusted to be short.
 */
internal fun laneShortLabel(lane: String): String = when (lane.uppercase()) {
    "JG", "JGL", "JUNGLE" -> "JGL"
    else -> lane.uppercase().take(4)
}

/** The fixed clock position for a lane, or null when the snapshot contains an unknown lane. */
internal fun laneRingPositionIndex(lane: String): Int? =
    LANE_RING_ORDER.indexOf(lane).takeIf { it >= 0 }

/** Centre angle of sector [index] in Compose degrees (0 = 3 o'clock, positive clockwise). */
internal fun laneRingSectorCenterDeg(index: Int): Float = LANE_RING_STEP_DEG * index - 90f

/** Start angle of sector [index], its first degree of sweep. */
internal fun laneRingSectorStartDeg(index: Int): Float =
    laneRingSectorCenterDeg(index) - LANE_RING_SECTOR_SPAN_DEG / 2f

/**
 * True for the lanes on the lower half of the ring (EXP and GOLD), whose name would read upside
 * down if it simply followed the band clockwise. Those are written counter-clockwise with the tops
 * of the letters toward the shield, which is how the mock has them; ROAM, JGL and MID read
 * clockwise with their tops outward. The test is the sign of the cosine of the lane's angle from
 * 12 o'clock, so a lane exactly level with the centre is not flipped.
 */
internal fun laneRingLabelFlipped(index: Int): Boolean =
    cos(LANE_RING_STEP_DEG * index * (PI.toFloat() / 180f)) < -0.001f

/**
 * The radius of the baseline a lane name sits on, so that the capitals are centred on the band's
 * centre radius rather than hanging off it. Upright names have their baseline on the inner side of
 * the capitals; flipped names (tops toward the shield) have it on the outer side.
 */
internal fun laneRingLabelBaselineRadius(bandCenterRadius: Float, capHeight: Float, flipped: Boolean): Float =
    if (flipped) bandCenterRadius + capHeight / 2f else bandCenterRadius - capHeight / 2f

/**
 * Where each glyph of a lane name goes: the angle of its middle, in degrees clockwise from
 * 12 o'clock, when the glyphs ([widths], then [tracking] between neighbours, all in the same unit
 * as [radius]) are laid along an arc of [radius] and centred on [centerDeg].
 *
 * Reading order runs clockwise for an upright name and counter-clockwise for a [flipped] one, so
 * the first letter is always the leftmost as the player sees it. Pure so the lettering is a
 * testable number rather than a screenshot.
 */
internal fun laneRingGlyphAnglesDeg(
    widths: List<Float>,
    tracking: Float,
    radius: Float,
    centerDeg: Float,
    flipped: Boolean
): List<Float> {
    if (widths.isEmpty() || radius <= 0f) return emptyList()
    val direction = if (flipped) -1f else 1f
    var cursor = -(widths.sum() + tracking * (widths.size - 1)) / 2f
    return widths.map { width ->
        val middle = cursor + width / 2f
        cursor += width + tracking
        centerDeg + direction * (middle / radius) * (180f / PI.toFloat())
    }
}

/**
 * How much of a lane's cooldown has been waited out, measured the way the card measures it.
 *
 * A lane that was never used is READY, and rule 3 says ready is FULL — that is the one inversion that
 * makes this its own function instead of a call to [laneCooldownProgress], whose 0f means "no bar".
 * Once used, the two are the same expression, which is the guarantee that the number in the cluster
 * and the arc on the bubble cannot drift apart.
 */
internal fun laneRingCharge(cooldownSeconds: Int, usedAtSeconds: Int?, elapsedSeconds: Int): Float {
    if (cooldownSeconds <= 0) return 1f
    if (usedAtSeconds == null) return 1f
    return ((elapsedSeconds - usedAtSeconds).toFloat() / cooldownSeconds).coerceIn(0f, 1f)
}

/** True once the sector is full: the enemy has his spell back. */
internal fun laneRingIsReady(remainingSeconds: Int): Boolean = remainingSeconds <= 0

/**
 * The pentagon's lane centres, dp from the cluster's centre, in [LANE_RING_ORDER] order — ROAM
 * straight up, then clockwise. x = sin, y = -cos, so index 0 lands at 12 o'clock and y grows down.
 * Pure so the layout is a testable number rather than a screenshot.
 */
internal fun lanePentagonOffsets(radiusDp: Float): List<Pair<Float, Float>> =
    LANE_RING_ORDER.indices.map { index ->
        val angle = LANE_RING_STEP_DEG * index * (PI.toFloat() / 180f)
        (sin(angle) * radiusDp) to (-cos(angle) * radiusDp)
    }

/** The TalkBack line for a bubble that is carrying information. */
internal fun laneRingAnnouncement(coolingCount: Int): String =
    if (coolingCount <= 0) "Open the roam guide. No enemy lane spells are on cooldown."
    else "Open the roam guide. $coolingCount enemy lane spell${if (coolingCount == 1) "" else "s"} on cooldown."

/**
 * Paints [snapshot] as five arcs around the bubble. Nothing is drawn while it is null, so the
 * modifier is safe to leave attached in the card modes.
 *
 * Stroked arcs rather than filled paths: an arc at (outer radius - band / 2) with strokeWidth = band
 * is exactly an annulus sector, and it needs no path maths to get the inner radius right.
 */
internal fun Modifier.laneRing(snapshot: LaneRingSnapshot?): Modifier =
    if (snapshot == null) this else drawBehind {
        val band = LANE_RING_BAND.toPx()
        val radius = ((size.minDimension - band) / 2f).coerceAtLeast(1f)
        val center = Offset(size.width / 2f, size.height / 2f)
        val box = Size(radius * 2f, radius * 2f)
        val origin = Offset(center.x - radius, center.y - radius)
        snapshot.sectors.forEach { sector ->
            val index = laneRingPositionIndex(sector.lane) ?: return@forEach
            val start = laneRingSectorStartDeg(index)
            // The socket first, so an empty sector is a dent in the ring and not a hole in the bubble.
            drawArc(
                color = LaneRingTrack,
                startAngle = start,
                sweepAngle = LANE_RING_SECTOR_SPAN_DEG,
                useCenter = false,
                topLeft = origin,
                size = box,
                style = Stroke(width = band)
            )
            drawArc(
                // One colour for both ends of the wait: a ready lane is a full gold sector, which
                // is the same ink the last frame of a refill is drawn in. Fullness is the signal.
                color = if (sector.urgent) LaneRingUrgent else LaneRingGold,
                startAngle = start,
                sweepAngle = LANE_RING_SECTOR_SPAN_DEG * sector.charge.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = origin,
                size = box,
                style = Stroke(width = band)
            )
        }
        // Names last, so no sector's socket or fill can ever paint over a neighbour's lettering.
        drawLaneRingLabels(snapshot, center, radius)
    }

/**
 * Prints each lane's name along the band, bent to the ring: every glyph is drawn upright in its own
 * rotated frame, at the angle [laneRingGlyphAnglesDeg] gives it. Per glyph rather than text-on-path
 * so the spacing is measured and testable, and so the flipped lanes need no reversed path.
 *
 * Black outline under a light fill, as in the mock — the outline is what separates the name from the
 * gold band and from the game behind it. Paints are built here, not at file level, so that merely
 * loading this file (the pure geometry above is unit-tested on the JVM) never touches
 * `android.graphics`; this runs about once a second, on the cooldown tick.
 */
private fun DrawScope.drawLaneRingLabels(snapshot: LaneRingSnapshot, center: Offset, bandCenterRadius: Float) {
    val textSize = RING_BAND_LABEL_SIZE.toPx()
    val tracking = RING_BAND_LABEL_TRACKING.toPx()
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = GuideText.toArgb()
        this.textSize = textSize
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    val outline = Paint(fill).apply {
        color = Color.Black.copy(alpha = 0.9f).toArgb()
        style = Paint.Style.STROKE
        strokeWidth = textSize * LANE_RING_LABEL_OUTLINE_EM
        strokeJoin = Paint.Join.ROUND
    }
    val capHeight = Rect().also { fill.getTextBounds("H", 0, 1, it) }.height().toFloat()
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        snapshot.sectors.forEach { sector ->
            val index = laneRingPositionIndex(sector.lane) ?: return@forEach
            val label = laneShortLabel(sector.lane)
            val flipped = laneRingLabelFlipped(index)
            val baseline = laneRingLabelBaselineRadius(bandCenterRadius, capHeight, flipped)
            val angles = laneRingGlyphAnglesDeg(
                widths = label.map { fill.measureText(it.toString()) },
                tracking = tracking,
                radius = baseline,
                // laneRingSectorCenterDeg counts from 3 o'clock; the glyph maths counts from 12.
                centerDeg = laneRingSectorCenterDeg(index) + 90f,
                flipped = flipped
            )
            // Geometry returns no angles for a non-positive radius, and it returns one angle per glyph
            // otherwise. Skip the sector rather than index past the end on a draw pass.
            if (angles.size != label.length) return@forEach
            label.forEachIndexed { i, glyph ->
                val text = glyph.toString()
                native.save()
                // An upright glyph is drawn at 12 o'clock and swung round to its angle. A flipped one
                // is drawn at 6 o'clock — where "up" already points at the shield — and swung round
                // from there, which is what the half-turn is for.
                native.rotate(if (flipped) angles[i] - 180f else angles[i], center.x, center.y)
                val y = if (flipped) center.y + baseline else center.y - baseline
                native.drawText(text, center.x, y, outline)
                native.drawText(text, center.x, y, fill)
                native.restore()
            }
        }
    }
}
