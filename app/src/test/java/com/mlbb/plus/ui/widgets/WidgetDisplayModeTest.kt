package com.mlbb.plus.ui.widgets

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.mlbb.plus.ui.FloatingGuideSettings
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

/**
 * app/src/test/java/com/mlbb/plus/ui/widgets/WidgetDisplayModeTest.kt
 *
 * [RoamGuideWidget] as drawn in each [FloatingGuideSettings] mode, plus the two promises the
 * mode carries beyond pixels: a Settings change reaches an overlay that is already running, and
 * the enemy-spell cooldowns (and the game clock behind them) survive the switch.
 *
 * The layout numbers themselves — compact vs expanded card width, the folded height — are
 * GuideCardLayoutTest's job; nothing here repeats them per mode.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1200dp-h800dp-land")
class WidgetDisplayModeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private fun useMode(mode: String) = FloatingGuideSettings.setWidgetDisplayMode(app, mode)

    private fun setCard(onCollapseToBubble: () -> Unit = {}) {
        composeRule.setContent {
            MLBBPlusTheme {
                RoamGuideWidget(
                    role = "Roam",
                    roleType = "",
                    screenWidthDp = 800f,
                    onCollapseToBubble = onCollapseToBubble
                )
            }
        }
    }

    /**
     * The seconds left on a lane, read out of the cell's own accessibility sentence — the same
     * property `assertContentDescriptionContains` checks, but as a number two reads can be
     * compared with. Both the card's tracker cell and mini's lane circle set it.
     */
    private fun secondsLeft(tag: String): Int? {
        val descriptions = composeRule.onNodeWithTag(tag)
            .fetchSemanticsNode()
            .config[SemanticsProperties.ContentDescription]
        return Regex("""(\d+) seconds remaining""")
            .find(descriptions.joinToString(" "))
            ?.groupValues
            ?.get(1)
            ?.toIntOrNull()
    }

    // ---------------------------------------------------------------
    // What each mode draws
    // ---------------------------------------------------------------

    @Test
    fun fullDrawsTheWholeCard() {
        useMode(FloatingGuideSettings.MODE_FULL)
        setCard()
        composeRule.onNodeWithTag("overlay_card").assertIsDisplayed()
        composeRule.onNodeWithTag("overlay_guide_text").assertIsDisplayed()
        composeRule.onNodeWithTag("overlay_guide_toggle").assertIsDisplayed()
        composeRule.onNodeWithTag("overlay_clock_row").assertIsDisplayed()
        composeRule.onNodeWithTag("overlay_timer_button").assertIsDisplayed()
        // The tracker starts collapsed, in every mode.
        composeRule.onNodeWithTag("overlay_spell_toggle").assertIsDisplayed()
        composeRule.onNodeWithTag("overlay_mini_cluster").assertDoesNotExist()
    }

    @Test
    fun simplifiedIsTheHeaderCardAlone() {
        useMode(FloatingGuideSettings.MODE_SIMPLIFIED)
        setCard()
        composeRule.onNodeWithTag("overlay_card").assertIsDisplayed()
        composeRule.onNodeWithTag("overlay_timer_button").assertIsDisplayed()
        composeRule.onNodeWithTag("overlay_objective_button").assertIsDisplayed()
        // Row 2 and the −/+ that folds it are gone, and with them the clock corrections.
        composeRule.onNodeWithTag("overlay_guide_toggle").assertDoesNotExist()
        composeRule.onNodeWithTag("overlay_guide_text").assertDoesNotExist()
        composeRule.onNodeWithTag("overlay_clock_row").assertDoesNotExist()
        // The spell tracker is still there, still collapsed, and still widens the card.
        composeRule.onNodeWithTag("overlay_spell_toggle").performClick()
        composeRule.onNodeWithTag("overlay_card").assertWidthIsEqualTo(560.dp)
        composeRule.onNodeWithTag("overlay_spell_roam").assertIsDisplayed()
    }

    @Test
    fun miniIsFiveLaneButtonsAndAReturnControl() {
        useMode(FloatingGuideSettings.MODE_MINI)
        setCard()
        composeRule.onNodeWithTag("overlay_mini_cluster").assertIsDisplayed()
        listOf("exp", "jg", "mid", "gold", "roam").forEach {
            composeRule.onNodeWithTag("overlay_mini_lane_$it").assertIsDisplayed()
        }
        composeRule.onNodeWithTag("overlay_mini_return").assertIsDisplayed()
        // The card never gets composed at all — that is the point of the mode.
        composeRule.onNodeWithTag("overlay_card").assertDoesNotExist()
        composeRule.onNodeWithTag("overlay_timer_button").assertDoesNotExist()
        composeRule.onNodeWithTag("overlay_role_selector").assertDoesNotExist()
        // No voice row of its own: the global Voice Guide setting is the one that speaks here.
        composeRule.onNodeWithTag("overlay_voice_toggle").assertDoesNotExist()
    }

    @Test
    fun miniReturnControlFoldsBackToTheBubble() {
        useMode(FloatingGuideSettings.MODE_MINI)
        val collapses = AtomicInteger()
        setCard(onCollapseToBubble = { collapses.incrementAndGet() })
        composeRule.onNodeWithTag("overlay_mini_return").performClick()
        assertEquals(1, collapses.get())
    }

    // ---------------------------------------------------------------
    // Mini's background timer
    // ---------------------------------------------------------------

    @Test
    fun miniRunsTheGameClockWithoutAnyoneTappingATimer() {
        useMode(FloatingGuideSettings.MODE_MINI)
        setCard()
        // The tap that starts a cooldown, and the clock that has to count it down on its own.
        composeRule.onNodeWithTag("overlay_mini_lane_roam").performClick()
        val before = secondsLeft("overlay_mini_lane_roam") ?: -1
        assertTrue("the lane tap must show a running cooldown (read $before)", before > 0)
        composeRule.mainClock.advanceTimeBy(3_000)
        composeRule.waitForIdle()
        val after = secondsLeft("overlay_mini_lane_roam") ?: -1
        assertTrue(
            "mini must start the clock itself so cooldowns keep counting (before=$before after=$after)",
            before > 0 && after in 0 until before
        )
    }

    @Test
    fun otherModesLeaveTheClockToTheTimerTap() {
        useMode(FloatingGuideSettings.MODE_FULL)
        setCard()
        composeRule.onNodeWithTag("overlay_spell_toggle").performClick()
        composeRule.onNodeWithTag("overlay_spell_roam").performClick()
        val before = secondsLeft("overlay_spell_roam") ?: -1
        assertTrue("the tap must have started a cooldown (read $before)", before > 0)
        composeRule.mainClock.advanceTimeBy(3_000)
        composeRule.waitForIdle()
        assertEquals(
            "a paused game clock freezes the tracker in full and simplified",
            before,
            secondsLeft("overlay_spell_roam")
        )
    }

    // ---------------------------------------------------------------
    // Live switching
    // ---------------------------------------------------------------

    @Test
    fun aModeChangeReachesAnOverlayThatIsAlreadyOpen() {
        useMode(FloatingGuideSettings.MODE_FULL)
        setCard()
        composeRule.onNodeWithTag("overlay_guide_toggle").assertIsDisplayed()

        composeRule.runOnIdle { useMode(FloatingGuideSettings.MODE_SIMPLIFIED) }
        composeRule.onNodeWithTag("overlay_guide_toggle").assertDoesNotExist()
        composeRule.onNodeWithTag("overlay_card").assertIsDisplayed()

        composeRule.runOnIdle { useMode(FloatingGuideSettings.MODE_MINI) }
        composeRule.onNodeWithTag("overlay_card").assertDoesNotExist()
        composeRule.onNodeWithTag("overlay_mini_cluster").assertIsDisplayed()

        // Back to full, and the card is the card again — no relaunch in any of it.
        composeRule.runOnIdle { useMode(FloatingGuideSettings.MODE_FULL) }
        composeRule.onNodeWithTag("overlay_guide_toggle").assertIsDisplayed()
        composeRule.onNodeWithTag("overlay_mini_cluster").assertDoesNotExist()
    }

    @Test
    fun aRunningCooldownSurvivesTheSwitchToTheCard() {
        useMode(FloatingGuideSettings.MODE_MINI)
        setCard()
        composeRule.onNodeWithTag("overlay_mini_lane_roam").performClick()
        composeRule.onNodeWithTag("overlay_mini_lane_roam")
            .assertContentDescriptionContains("remaining", substring = true)

        composeRule.runOnIdle { useMode(FloatingGuideSettings.MODE_FULL) }
        // Same list, different shape: the card's collapsed tracker still holds the tap.
        composeRule.onNodeWithTag("overlay_spell_roam")
            .assertContentDescriptionContains("remaining", substring = true)
        // And the seconds keep coming off it, because mini started the clock and left it running.
        val before = secondsLeft("overlay_spell_roam") ?: -1
        composeRule.mainClock.advanceTimeBy(2_000)
        composeRule.waitForIdle()
        val after = secondsLeft("overlay_spell_roam") ?: -1
        assertTrue("cooldown must still count down after the switch (before=$before after=$after)", after < before)
    }
}
