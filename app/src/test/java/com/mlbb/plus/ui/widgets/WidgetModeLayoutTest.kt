package com.mlbb.plus.ui.widgets

import com.mlbb.plus.ui.FloatingGuideSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * app/src/test/java/com/mlbb/plus/ui/widgets/WidgetModeLayoutTest.kt
 *
 * The display-mode rules and the lane-cooldown maths, both of which [RoamGuideWidget] keeps as
 * pure functions so the contract can be checked without a Compose host: a mode decides the
 * layout, and only a running game clock moves a cooldown.
 */
class WidgetModeLayoutTest {

    private fun layoutFor(mode: String) = widgetModeLayout(mode)

    @Test
    fun fullShowsTheCardTheGuideRowAndItsFold() {
        val layout = layoutFor(FloatingGuideSettings.MODE_FULL)
        assertFalse("full is the card, not the cluster", layout.showsMiniCluster)
        assertTrue(layout.showsGuideRow)
        assertTrue(layout.showsGuideFold)
        assertTrue(layout.showsVoiceControl)
        assertFalse(layout.showsMiniCluster)
        assertFalse("full starts the clock on the timer tap, never on its own", layout.autoStartsTimer)
    }

    @Test
    fun simplifiedKeepsTheCardButHasNoGuideRowToFold() {
        val layout = layoutFor(FloatingGuideSettings.MODE_SIMPLIFIED)
        assertFalse("simplified keeps the card, only the cluster replaces it", layout.showsMiniCluster)
        assertFalse(layout.showsGuideRow)
        assertFalse("no Row 2 means no −/+ either", layout.showsGuideFold)
        assertTrue(layout.showsVoiceControl)
        assertFalse(layout.showsMiniCluster)
        assertFalse("simplified still starts the clock on the timer tap", layout.autoStartsTimer)
    }

    @Test
    fun miniTradesTheCardForTheClusterAndRunsTheClockItself() {
        val layout = layoutFor(FloatingGuideSettings.MODE_MINI)
        assertFalse(layout.showsGuideRow)
        assertFalse(layout.showsGuideFold)
        assertTrue(layout.showsMiniCluster)
        assertTrue("cooldowns must count down with no timer on screen", layout.autoStartsTimer)
    }

    @Test
    fun onlyMiniTradesTheCardForTheCluster() {
        // showsMiniCluster is what [RoamGuideWidget] branches its early return on, so the mode
        // that sets it is the only mode that must not also draw the card's row of controls.
        FloatingGuideSettings.MODES.forEach { mode ->
            val layout = layoutFor(mode)
            val mini = mode == FloatingGuideSettings.MODE_MINI
            assertEquals("$mode: the cluster replaces the card in mini only", mini, layout.showsMiniCluster)
            assertEquals("$mode: only mini drops the voice control", !mini, layout.showsVoiceControl)
            assertEquals("$mode: only mini auto-starts the clock", mini, layout.autoStartsTimer)
            assertEquals("$mode: a fold button needs a guide row", layout.showsGuideRow, layout.showsGuideFold)
        }
    }

    @Test
    fun anUnknownModeRendersLikeFull() {
        // FloatingGuideSettings sanitises before this is reached; the fallback keeps the widget
        // renderable even if it ever gets handed something else.
        assertEquals(layoutFor(FloatingGuideSettings.MODE_FULL), layoutFor("spell-cluster-v0"))
    }

    // ---------------------------------------------------------------
    // Lane cooldown maths, shared by the card's tracker and mini's cluster
    // ---------------------------------------------------------------

    @Test
    fun readyLaneHasNoCooldownAndNoProgress() {
        assertEquals(0, laneCooldownRemaining(120, null, 500))
        assertEquals(0.0, laneCooldownProgress(120, null, 500).toDouble(), 0.0)
    }

    @Test
    fun cooldownCountsDownFromTheMomentOfTheTap() {
        assertEquals(120, laneCooldownRemaining(120, 10, 10))
        assertEquals(117, laneCooldownRemaining(120, 10, 13))
        assertEquals(0, laneCooldownRemaining(120, 10, 130))
        assertEquals(0.25, laneCooldownProgress(120, 10, 40).toDouble(), 0.0001)
    }

    @Test
    fun cooldownIsPureGameTimeSoAPausedClockFreezesIt() {
        // Nothing here reads the wall clock: at game time 0:55 the lane sits at 15s and its bar
        // is a sixth full, and it still says so an hour later. That is exactly why mini has to
        // start the game clock itself for these numbers to move at all.
        assertEquals(15, laneCooldownRemaining(90, 40, 55))
        assertEquals(0.1667, laneCooldownProgress(90, 40, 55).toDouble(), 0.0001)
    }

    @Test
    fun rewindingTheClockLengthensTheCooldownBackToItsCap() {
        // The −10s correction moves the game clock backwards, so the enemy's spell is not back
        // yet: the remaining seconds grow, but never past the spell's own cooldown, and the bar
        // clamps at empty instead of running backwards.
        assertEquals(60, laneCooldownRemaining(50, 100, 90))
        assertEquals(50, laneCooldownRemaining(50, 100, 50))
        assertEquals(0.0, laneCooldownProgress(50, 100, 90).toDouble(), 0.0)
        assertEquals(0.0, laneCooldownProgress(50, 100, 50).toDouble(), 0.0)
    }

    @Test
    fun aZeroLengthCooldownNeverDividesByZero() {
        // A guide file with a bad cooldown_seconds: 0 must not crash the cell or its bar.
        assertEquals(0, laneCooldownRemaining(0, 10, 20))
        assertEquals(0.0, laneCooldownProgress(0, 10, 20).toDouble(), 0.0)
    }
}
