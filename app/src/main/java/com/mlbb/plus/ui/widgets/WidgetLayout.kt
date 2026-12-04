package com.mlbb.plus.ui.widgets

/* Widget width rules, mini-mode sizes and the display-mode layout table. See OverlayWidgets.kt for the file map. */

import android.content.Context
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mlbb.plus.ui.FloatingGuideSettings

// --- Widget width (landscape only; portrait shows just the bubble) ---
// The expanded header holds the timer, controls and five spell cells.
private const val WIDGET_WIDTH_FRACTION_LANDSCAPE = 0.70f
private const val WIDGET_MIN_WIDTH_DP = 300f

// Card width while the spell tracker is hidden: fits the header row, which has no spell cells.
internal const val HEADER_COMPACT_WIDTH_DP = 360f

// --- Mini mode sizes (FloatingGuideSettings.MODE_MINI) ---
// The mock's pentagon: five lane circles on a 43 dp circumradius, centre control in the middle.
// 44 dp is the tap floor the app already holds itself to, and the cluster box is a 67 dp-radius
// circle — 65 needed (43 + 22) and 67 given — so the cluster is the SAME SHAPE as the bubble it
// folds back to, a little over twice the size. The emblem inside a cell is 28 dp; the card's
// tracker cells are 22 dp with a 20 dp emblem, but those sit in a row with other things in them.
internal val MINI_LANE_SIZE = 44.dp
internal val MINI_CENTER_SIZE = 36.dp
internal val MINI_CLUSTER_SIZE = 134.dp
internal const val MINI_PENTAGON_RADIUS_DP = 43f

// The emblem inside a lane circle: the card's own 20 dp, so one tile size serves both shapes. It
// used to be 28 dp, which was the room the lane name now occupies — a 44 dp circle is a 31 dp
// inscribed square, and 20 dp of art plus a 7 sp line is 28 dp of that.
internal val MINI_LANE_ICON_SIZE = 20.dp

// The lane's name under the emblem or the seconds, so which lane a number belongs to is never a
// matter of remembering the pentagon's clock positions.
internal val MINI_LANE_LABEL_SIZE = 7.sp

// The same names on the bubble's ring band. 6 sp is the pick, not the limit: at the band's centre
// radius a 66° sector offers ~27 dp of arc and 9 dp of thickness, and "ROAM" at 6 sp needs ~15 x 4.
// 7 sp still fits and 5 sp fits easily; 6 is where four capitals stop looking like a smudge.
internal val RING_BAND_LABEL_SIZE = 6.sp

// The gap between neighbouring letters of a band name, along the arc. The names are bent glyph by
// glyph (see `drawLaneRingLabels`), so this is added between measured glyph widths.
internal val RING_BAND_LABEL_TRACKING = 0.2.sp

/** Card width in dp for a landscape screen of [screenWidthDp]. */
internal fun landscapeWidgetWidthDp(screenWidthDp: Float): Float =
    (screenWidthDp * WIDGET_WIDTH_FRACTION_LANDSCAPE)
        .coerceAtLeast(WIDGET_MIN_WIDTH_DP)
        .coerceAtMost(screenWidthDp - 8)

/**
 * The one place the three [FloatingGuideSettings] display modes are turned into layout
 * decisions. Pure (no Compose, no Context) so [RoamGuideWidget] stays a thin renderer and the
 * rules are testable on their own — see WidgetModeLayoutTest.
 */
internal data class WidgetModeLayout(
    /** Row 2: the step description, the clock corrections, and the −/+ that folds them. */
    val showsGuideRow: Boolean,
    /** The −/+ button itself. Off in simplified, where there is no Row 2 to fold. */
    val showsGuideFold: Boolean,
    /** The On / Off control in the header. Mini has none, but the global Voice Guide
     *  setting still announces spell cooldown taps there — it only loses the toggle. */
    val showsVoiceControl: Boolean,
    /** Mini's five lane circles + the return control, in place of the whole card. */
    val showsMiniCluster: Boolean,
    /** Mini starts the game clock as soon as the widget opens, so cooldowns keep counting. */
    val autoStartsTimer: Boolean
)

/** Full shows everything; simplified drops Row 2 and its fold button; mini drops the card. */
internal fun widgetModeLayout(mode: String): WidgetModeLayout = when (mode) {
    FloatingGuideSettings.MODE_SIMPLIFIED -> WidgetModeLayout(
        showsGuideRow = false,
        showsGuideFold = false,
        showsVoiceControl = true,
        showsMiniCluster = false,
        autoStartsTimer = false
    )

    FloatingGuideSettings.MODE_MINI -> WidgetModeLayout(
        showsGuideRow = false,
        showsGuideFold = false,
        showsVoiceControl = false,
        showsMiniCluster = true,
        autoStartsTimer = true
    )

    // An unrecognised mode never reaches here (FloatingGuideSettings sanitises it to full),
    // and the `else` keeps that true by construction rather than by trust.
    else -> WidgetModeLayout(
        showsGuideRow = true,
        showsGuideFold = true,
        showsVoiceControl = true,
        showsMiniCluster = false,
        autoStartsTimer = false
    )
}
