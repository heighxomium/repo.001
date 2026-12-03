package com.mlbb.plus.ui.widgets

import android.app.Application
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import com.mlbb.plus.ui.FloatingGuideSettings
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Measures the two-row guide card.
 *
 * - Hidden spell tracker: the card is the compact header width.
 * - Spell tracker open (">"): the card widens to 70% of the landscape screen; it does not grow taller.
 * - The spell cells share the header row with the timer.
 * - "+" / "-" folds the guide row, which shortens the card.
 *
 * Heights are estimates from the layout constants; run this test to confirm them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1200dp-h800dp-land")
class GuideCardLayoutTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private fun setCard(screenWidthDp: Float) {
        // Pinned, not inherited: this file measures the CARD, and since 2026-12-02 an untouched
        // install opens in mini, which draws no card at all. A layout test that read the default
        // would silently start testing nothing the moment the default moved.
        FloatingGuideSettings.setWidgetDisplayMode(app, FloatingGuideSettings.MODE_FULL)
        composeRule.setContent {
            MLBBPlusTheme {
                RoamGuideWidget(
                    role = "Roam",
                    roleType = "",
                    screenWidthDp = screenWidthDp
                )
            }
        }
    }

    @Test
    fun headerIsCompactWhileSpellTrackerIsHidden() {
        setCard(screenWidthDp = 800f)
        composeRule.onNodeWithTag("overlay_card").assertWidthIsEqualTo(360.dp)
    }

    @Test
    fun openingSpellTrackerWidensToSeventyPercent() {
        setCard(screenWidthDp = 800f)
        composeRule.onNodeWithTag("overlay_spell_toggle").performClick()
        composeRule.onNodeWithTag("overlay_card").assertWidthIsEqualTo(560.dp)
    }

    @Test
    fun expandedWidthFollowsTheScreen() {
        setCard(screenWidthDp = 1000f)
        composeRule.onNodeWithTag("overlay_spell_toggle").performClick()
        composeRule.onNodeWithTag("overlay_card").assertWidthIsEqualTo(700.dp)
    }

    @Test
    fun spellCellsShareTheHeaderRowWithTheTimer() {
        setCard(screenWidthDp = 800f)
        composeRule.onNodeWithTag("overlay_spell_toggle").performClick()
        val card = composeRule.onNodeWithTag("overlay_card").getBoundsInRoot()
        val header = composeRule.onNodeWithTag("overlay_header").getBoundsInRoot()
        val timer = composeRule.onNodeWithTag("overlay_timer_button").getBoundsInRoot()
        val spell = composeRule.onNodeWithTag("overlay_spell_exp").getBoundsInRoot()
        assertTrue("header must be inside the card", header.top >= card.top && header.bottom <= card.bottom)
        assertTrue("timer must be inside the header", timer.top >= header.top && timer.bottom <= header.bottom)
        // Same row: the spell cell's vertical centre lies within the timer's band.
        val spellCentre = (spell.top + spell.bottom) / 2
        assertTrue("spell cell must sit on the timer's row", spellCentre >= timer.top && spellCentre <= timer.bottom)
    }

    @Test
    fun spellTrackerIsHiddenByDefault() {
        setCard(screenWidthDp = 800f)
        val spell = composeRule.onNodeWithTag("overlay_spell_exp").getBoundsInRoot()
        // Zero-width slot while closed: the cell has no visible width.
        assertTrue("spell cell must be collapsed while hidden", spell.width <= 0.dp)
    }

    @Test
    fun allHeaderControlsFitInsideTheCompactCard() {
        // Regression: the compact header row used to overflow the 360dp card, which
        // clipped the spell-tracker expand toggle at the right edge and made it
        // nearly invisible and untappable. Every control must sit inside the card.
        setCard(screenWidthDp = 800f)
        val card = composeRule.onNodeWithTag("overlay_card").getBoundsInRoot()
        listOf(
            "overlay_timer_button",
            "overlay_objective_button",
            "overlay_guide_toggle",
            "overlay_collapse_button",
            "overlay_spell_toggle"
        ).forEach { tag ->
            val control = composeRule.onNodeWithTag(tag).getBoundsInRoot()
            assertTrue(
                "$tag must sit inside the card",
                control.left >= card.left && control.right <= card.right &&
                    control.top >= card.top && control.bottom <= card.bottom
            )
        }
    }

    @Test
    fun collapseButtonSitsBesideTheGameTimer() {
        // Header order: | < | 00:01 | R2 | ... — the collapse-to-bubble chevron is parked
        // immediately left of the game clock, ahead of the role selector.
        setCard(screenWidthDp = 800f)
        val collapse = composeRule.onNodeWithTag("overlay_collapse_button").getBoundsInRoot()
        val timer = composeRule.onNodeWithTag("overlay_timer_button").getBoundsInRoot()
        val role = composeRule.onNodeWithTag("overlay_role_selector").getBoundsInRoot()
        assertTrue("collapse chevron must sit left of the timer", collapse.right <= timer.left)
        assertTrue("timer must sit left of the role selector", timer.right <= role.left)
    }

    @Test
    fun guideFoldShortensTheCard() {
        setCard(screenWidthDp = 800f)
        val open = composeRule.onNodeWithTag("overlay_card").getBoundsInRoot()
        composeRule.onNodeWithTag("overlay_guide_toggle").performClick()
        composeRule.mainClock.advanceTimeBy(250)
        composeRule.waitForIdle()
        val folded = composeRule.onNodeWithTag("overlay_card").getBoundsInRoot()
        assertTrue("folding the guide must make the card shorter", folded.height < open.height)
        assertTrue(
            "header-only card should be about one header row high (was ${folded.height})",
            folded.height <= 48.dp
        )
    }

    @Test
    fun voiceToggleIsAbsentWithoutAVoiceManager() {
        setCard(screenWidthDp = 800f)
        composeRule.onNodeWithTag("overlay_voice_toggle").assertDoesNotExist()
    }

    @Test
    fun trackerCellsAreVisibleAndCooldownSurvivesClosing() {
        setCard(screenWidthDp = 800f)
        composeRule.onNodeWithTag("overlay_spell_toggle").performClick()
        listOf("exp", "jg", "mid", "gold", "roam").forEach {
            composeRule.onNodeWithTag("overlay_spell_$it").assertIsDisplayed()
        }
        composeRule.onNodeWithTag("overlay_spell_exp").performClick()
        // substring = true: the description is a sentence, and the default is an exact match.
        composeRule.onNodeWithTag("overlay_spell_exp")
            .assertContentDescriptionContains("remaining", substring = true)
        composeRule.onNodeWithTag("overlay_spell_toggle").performClick()
        composeRule.onNodeWithTag("overlay_card").assertWidthIsEqualTo(360.dp)
        composeRule.onNodeWithTag("overlay_spell_toggle").performClick()
        composeRule.onNodeWithTag("overlay_spell_exp")
            .assertContentDescriptionContains("remaining", substring = true)
    }
}
