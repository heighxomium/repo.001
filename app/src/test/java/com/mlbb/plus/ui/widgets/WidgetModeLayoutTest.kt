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
        // Nothing here reads the wall clock. A 90s spell tapped at 0:40 has 75s left at 0:55,
        // and still says 75s however long the player sits in the shop: the seconds only move
        // when the game clock does, which is exactly why mini has to start that clock itself.
        assertEquals(75, laneCooldownRemaining(90, 40, 55))
        assertEquals(0.1667, laneCooldownProgress(90, 40, 55).toDouble(), 0.0001)
    }

    @Test
    fun rewindingTheClockLengthensTheCooldownButNeverPastTheCap() {
        // A 120s Flicker tapped at 1:40 is down to 110s by 1:50. Correct the clock back ten
        // seconds and the countdown restarts from the spell's own cooldown: the remaining
        // seconds grow, never past 120, and the bar clamps at empty instead of running
        // backwards — the game clock can be rewound, a cooldown cannot be overspent.
        assertEquals(110, laneCooldownRemaining(120, 100, 110))
        assertEquals(120, laneCooldownRemaining(120, 100, 90))
        assertEquals(120, laneCooldownRemaining(120, 100, 0))
        assertEquals(0.0833, laneCooldownProgress(120, 100, 110).toDouble(), 0.0001)
        assertEquals(0.0, laneCooldownProgress(120, 100, 90).toDouble(), 0.0)
        assertEquals(0.0, laneCooldownProgress(120, 100, 0).toDouble(), 0.0)
    }

    // ---------------------------------------------------------------
    // The spell picker's order, shared by the card's tracker and mini's cluster
    // ---------------------------------------------------------------

    @Test
    fun pickerSortsSpellsByNameNotByRosterOrder() {
        // What the guide file happens to list is not what a menu should show: five to thirteen rows
        // only get found by eye if they are alphabetical.
        val roster = listOf("Flicker", "Sprint", "Execute", "Recover", "Purify")
        assertEquals(
            listOf("Execute", "Flicker", "Purify", "Recover", "Sprint"),
            inPickerOrder(roster) { it }
        )
    }

    @Test
    fun pickerIgnoresCaseWhenSorting() {
        // Real rows mix cases across guide files. A case-sensitive compareTo floats every capitalised
        // name above every lowercase one, which would bury "arrow" under "Flicker"; A→Z means a→z.
        assertEquals(
            listOf("arrow", "Bolt", "Flicker"),
            inPickerOrder(listOf("Flicker", "Bolt", "arrow")) { it }
        )
    }

    @Test
    fun pickerKeepsTiesInTheOrderTheyArrived() {
        // Two lanes can be granted the same spell name with different cooldowns. Sorting must not
        // reshuffle those into an arbitrary order the seconds could contradict.
        val rows = listOf("Flicker/108", "Flicker/90", "Aegis/60")
        assertEquals(listOf("Aegis/60", "Flicker/108", "Flicker/90"), inPickerOrder(rows) { it.substringBefore('/') })
    }

    @Test
    fun anEmptyOrSingleRowRosterSurvivesTheSort() {
        assertEquals(emptyList<String>(), inPickerOrder(emptyList<String>()) { it })
        assertEquals(listOf("Flicker"), inPickerOrder(listOf("Flicker")) { it })
    }

    @Test
    fun aZeroLengthCooldownNeverDividesByZero() {
        // A guide file with a bad cooldown_seconds: 0 must not crash the cell or its bar.
        assertEquals(0, laneCooldownRemaining(0, 10, 20))
        assertEquals(0.0, laneCooldownProgress(0, 10, 20).toDouble(), 0.0)
    }
}
