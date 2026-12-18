package com.mlbb.plus.ui.widgets

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Mini mode's cluster: which lanes get a circle, what a tap and a long-press each do, and the
 * TalkBack sentence the cell carries.
 *
 * [MiniSpellCluster] is a controlled component — the tracked list is hoisted — so the harness
 * feeds the list back through [MiniSpellCluster]'s own `onTrackedSpellsChange`, exactly the way
 * the overlay does, and the assertions read that state back. The countdown arithmetic itself is
 * pinned by [LaneRingTest]; what this file owns is the wiring: one tap marks used (and only when
 * ready), one tap cancels, a long-press swaps the spell, and the centre control goes home.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MiniSpellClusterTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val flicker = TrackedSpell(name = "Flicker", cooldownSeconds = 120)
    private val purify = TrackedSpell(name = "Purify", cooldownSeconds = 90)
    private val available = listOf(flicker, purify)

    /** The hoisted list, held the way the overlay holds it: state, re-fed through the callback. */
    private val trackedState = mutableStateOf<List<TrackedLaneSpell>>(emptyList())
    private val spellUsed = mutableListOf<Pair<String, Int>>()
    private var returns = 0

    @Before
    fun setUp() {
        trackedState.value = emptyList()
        spellUsed.clear()
        returns = 0
    }

    private fun setCluster(
        tracked: List<TrackedLaneSpell>,
        elapsedSeconds: Int = 10,
        returnLabel: String = "Back to bubble"
    ) {
        trackedState.value = tracked
        composeRule.setContent {
            MLBBPlusTheme {
                MiniSpellCluster(
                    elapsedSeconds = elapsedSeconds,
                    availableSpells = available,
                    trackedSpells = trackedState.value,
                    onTrackedSpellsChange = { updated -> trackedState.value = updated },
                    fadeAlpha = 1f,
                    returnLabel = returnLabel,
                    onSpellUsed = { name, cooldown -> spellUsed += name to cooldown },
                    onReturnToBubble = { returns++ }
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun laneTag(lane: String) = "overlay_mini_lane_${lane.lowercase(java.util.Locale.ROOT)}"

    @Test
    fun onlyTheTrackedLanesGetACircle() {
        setCluster(
            listOf(
                TrackedLaneSpell("ROAM", flicker),
                TrackedLaneSpell("MID", purify)
            )
        )

        composeRule.onNodeWithTag("overlay_mini_cluster").assertExists()
        composeRule.onNodeWithTag(laneTag("ROAM")).assertExists()
        composeRule.onNodeWithTag(laneTag("MID")).assertExists()

        // A lane nobody tracks has no cell — the cluster is exactly the tracked set.
        composeRule.onNodeWithTag(laneTag("JG")).assertDoesNotExist()
        composeRule.onNodeWithTag(laneTag("EXP")).assertDoesNotExist()
        composeRule.onNodeWithTag(laneTag("GOLD")).assertDoesNotExist()
    }

    @Test
    fun tappingAReadyLaneMarksItUsedAndReportsTheSpell() {
        setCluster(listOf(TrackedLaneSpell("ROAM", flicker)), elapsedSeconds = 10)

        composeRule.onNodeWithTag(laneTag("ROAM")).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        // The tracker card listens for exactly this pair; the mini cluster must not invent its own.
        assertEquals(listOf("Flicker" to 120), spellUsed.toList())
        assertEquals(10, trackedState.value.single().usedAtSeconds)
    }

    @Test
    fun tappingACoolingLaneCancelsTheCountdownWithoutReportingAUse() {
        setCluster(
            listOf(TrackedLaneSpell("ROAM", flicker, usedAtSeconds = 5)),
            elapsedSeconds = 10
        )

        composeRule.onNodeWithTag(laneTag("ROAM")).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        // Still cooling: the second tap is the cancel. It must not claim a fresh use, or the
        // card's tracker and the overlay would disagree about what just happened.
        assertTrue("a cooling lane must not report a use", spellUsed.isEmpty())
        assertEquals(null, trackedState.value.single().usedAtSeconds)
    }

    @Test
    fun longPressOpensThePickerAndPickingReplacesTheSpellAndClearsTheRun() {
        setCluster(
            listOf(TrackedLaneSpell("ROAM", flicker, usedAtSeconds = 5)),
            elapsedSeconds = 10
        )

        composeRule.onNodeWithTag(laneTag("ROAM")).performSemanticsAction(SemanticsActions.OnLongClick)
        composeRule.waitForIdle()

        // The menu shows name and cooldown; only one menu can be open at a time.
        composeRule.onNodeWithText("Purify · 90s").performClick()
        composeRule.waitForIdle()

        val updated = trackedState.value.single()
        assertEquals(purify, updated.spell)
        assertEquals("picking a spell starts its own readiness, never inherits the old run",
            null, updated.usedAtSeconds)
        assertTrue("picking is not using: no cooldown report", spellUsed.isEmpty())
    }

    @Test
    fun theCentreControlCollapsesBackToTheBubble() {
        setCluster(listOf(TrackedLaneSpell("ROAM", flicker)))

        composeRule.onNodeWithTag("overlay_mini_return").performClick()
        composeRule.waitForIdle()

        assertEquals(1, returns)
    }

    @Test
    fun eachCircleCarriesItsOwnTalkBackSentenceAndTheReturnKeepsItsLabel() {
        setCluster(
            listOf(TrackedLaneSpell("ROAM", flicker, usedAtSeconds = 5)),
            elapsedSeconds = 10,
            returnLabel = "Back to bubble"
        )

        // The same wording the card's tracker row uses, computed by the same helper — the
        // assertion pins that the sentence is actually attached to the cell's semantics.
        val remaining = laneCooldownRemaining(flicker.cooldownSeconds, usedAtSeconds = 5, elapsedSeconds = 10)
        composeRule.onNodeWithContentDescription(laneSpellDescription("ROAM", "Flicker", remaining))
            .assertExists()
        composeRule.onNodeWithContentDescription("Back to bubble").assertExists()
    }
}
