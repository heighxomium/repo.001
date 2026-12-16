package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.mlbb.plus.ui.model.GuideFile
import com.mlbb.plus.ui.model.GuideTimelineStep
import com.mlbb.plus.ui.model.GuideType
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Home's role-guide timeline: the selected type's steps as phase accordions under a derived
 * three-bullet TLDR. The TLDR and the grouping are selections over fields the guide assets
 * already carry, so these tests pin the selection itself.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GuideTimelineTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val steps = listOf(
        GuideTimelineStep(
            startSeconds = 0,
            timeLabel = "0:00-0:40",
            phase = "Setup",
            description = "Freeze near tower",
            checklist = listOf("Last-hit only"),
            vision = "EXP bush + river",
            decision = "Leave if enemy collapses 3+.",
            dont = "Don't force Lv1 fight."
        ),
        GuideTimelineStep(
            startSeconds = 40,
            timeLabel = "0:40-1:20",
            phase = "Early",
            description = "Take the crab",
            checklist = listOf("Crab at 1:20"),
            vision = "River",
            decision = "Fight if numbers are even.",
            dont = "Don't invade without info."
        ),
        GuideTimelineStep(
            startSeconds = 80,
            timeLabel = "1:20-2:00",
            phase = "Setup",
            description = "Rotate early",
            checklist = listOf("Ping the timer"),
            vision = "Turtle pit",
            decision = "Contest only with Retribution.",
            dont = "Don't force Lv1 fight."
        )
    )

    private val guideType = GuideType(id = "bruiser_exp", label = "Bruiser", steps = steps)
    private val guide = GuideFile(
        role = "EXP",
        assetName = "exp_guide.json",
        globalRules = listOf("Convert after a won fight"),
        types = listOf(guideType)
    )

    private fun setTimeline(type: GuideType = guideType, file: GuideFile? = guide) {
        composeRule.setContent {
            MLBBPlusTheme {
                GuideTimelineSection(guide = file, guideType = type)
            }
        }
    }

    @Test
    fun tldrSelectsDecisionVisionAndFirstRule() {
        setTimeline()

        composeRule.onNodeWithTag("home_guide_tldr").assertExists()
        composeRule.onNodeWithText("Leave if enemy collapses 3+.").assertExists()
        composeRule.onNodeWithText("EXP bush + river").assertExists()
        composeRule.onNodeWithText("Convert after a won fight").assertExists()
    }

    @Test
    fun phasesStartCollapsedAndExpandToTheirSteps() {
        setTimeline()

        composeRule.onNodeWithTag("home_guide_phase_setup_toggle").assertExists()
        composeRule.onNodeWithTag("home_guide_phase_setup_body").assertDoesNotExist()

        composeRule.onNodeWithTag("home_guide_phase_setup_toggle").performClick()

        composeRule.onNodeWithTag("home_guide_phase_setup_body").assertExists()
        composeRule.onNodeWithText("Freeze near tower").assertExists()
        composeRule.onNodeWithText("Rotate early").assertExists()
        // Both Setup steps carry their labelled lines.
        composeRule.onAllNodesWithText("VISION").assertCountEquals(2)
        composeRule.onAllNodesWithText("AVOID").assertCountEquals(2)
        // The other phase stays collapsed.
        composeRule.onNodeWithTag("home_guide_phase_early_body").assertDoesNotExist()
    }

    @Test
    fun commonMistakesGatherEveryStepsDontOnce() {
        setTimeline()

        // The mistakes toggle sits below the test window's fold: use its own click
        // action rather than a tap at its coordinates.
        composeRule.onNodeWithTag("home_guide_mistakes_toggle")
            .performSemanticsAction(SemanticsActions.OnClick)

        composeRule.onNodeWithTag("home_guide_mistakes_body").assertExists()
        composeRule.onNodeWithText("• Don't invade without info.").assertExists()
        // Two steps share this dont; the gathered list says it once.
        composeRule.onAllNodesWithText("• Don't force Lv1 fight.").assertCountEquals(1)
    }

    @Test
    fun aTypeWithoutStepsRendersNoTimeline() {
        setTimeline(type = GuideType(id = "empty", label = "Empty"))

        composeRule.onNodeWithTag("home_guide_tldr").assertDoesNotExist()
        composeRule.onNodeWithTag("home_guide_mistakes").assertDoesNotExist()
    }

    @Test
    fun tldrFallsBackToTheFirstChecklistItemAndCapsAtThree() {
        val rich = guideType.copy(
            steps = listOf(
                GuideTimelineStep(decision = "Decide A", vision = "See A", phase = "Setup"),
                GuideTimelineStep(decision = "Decide B", vision = "See B", phase = "Early"),
                GuideTimelineStep(checklist = listOf("Checklist C"), phase = "Late")
            )
        )
        // No rules of thumb: the first checklist item fills the third slot.
        assertEquals(
            listOf("Decide A", "See A", "Checklist C"),
            guideTldrBullets(guide = null, guideType = rich)
        )
        // With a rule present it takes the slot and the checklist item drops off the cap.
        assertEquals(
            listOf("Decide A", "See A", "Convert after a won fight"),
            guideTldrBullets(guide = guide, guideType = rich)
        )
        // And with only two sources, two bullets — never padded.
        assertEquals(
            listOf("Decide A", "See A"),
            guideTldrBullets(guide = null, guideType = rich.copy(steps = rich.steps.take(1)))
        )
    }

    @Test
    fun stepsGroupByPhaseInFirstAppearanceOrder() {
        val grouped = guideType.stepsByPhase()

        assertEquals(listOf("Setup", "Early"), grouped.map { (phase, _) -> phase })
        assertEquals(2, grouped.first().second.size)
        assertEquals("mid_game_third_turtle", guidePhaseSlug("Mid Game / Third Turtle"))
        assertEquals("late_evolved_lord", guidePhaseSlug("Late / Evolved Lord"))
    }

    @Test
    fun phaseSubtitleCountsStepsAndSpansTheClockRange() {
        assertEquals("1 step • 0:00-0:40", guidePhaseSubtitle(steps.take(1)))
        assertEquals("2 steps • 0:00-0:40 – 1:20-2:00", guidePhaseSubtitle(listOf(steps[0], steps[2])))
        assertEquals("", guidePhaseSubtitle(emptyList()))
    }
}
