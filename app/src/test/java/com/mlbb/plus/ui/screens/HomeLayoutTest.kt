package com.mlbb.plus.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import com.mlbb.plus.ui.model.GuideFile
import com.mlbb.plus.ui.model.GuideNote
import com.mlbb.plus.ui.model.GuideTimelineStep
import com.mlbb.plus.ui.model.GuideType
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.HeroPick
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Home screen answers "set up? → plan? → launch?" in that order. These tests pin the parts the
 * overhaul introduced: the setup checklist only lists what is still missing, the launch bar names
 * the selection it will launch, a missing guide is an empty state rather than a one-line error, a
 * stale guide is an inline notice, and picks can be expanded from a peeking row.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HomeLayoutTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val heroes = (1..4).map { id -> Hero(id = id, name = "Pick $id") }
    private val heroesById = heroes.associateBy { it.id }

    private val type = GuideType(
        id = "initiator",
        label = "Initiator - Start fights",
        playstyle = "Start the fight, absorb the first rotation, then peel.",
        winCondition = "Win the first Turtle fight.",
        loseCondition = "Chase kills into the enemy jungle.",
        heroes = heroes.map { HeroPick(name = it.name, heroId = it.id) }
    )

    private val guide = GuideFile(
        role = "Roam",
        assetName = "roam_guide.json",
        patch = "9.9.9",
        mechanics = listOf(GuideNote(title = "Blessing unlock", text = "Buy at 2:00.")),
        globalRules = listOf("Convert after a won fight"),
        types = listOf(type)
    )

    private fun setContent(content: @Composable () -> Unit) {
        composeRule.setContent {
            MLBBPlusTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { content() }
            }
        }
        composeRule.waitForIdle()
    }

    private fun setPlanCard(guideFile: GuideFile?, livePatch: String = "9.9.9") {
        val selectedType = guideFile?.types?.firstOrNull()
        setContent {
            HomePlanCard(
                selectedRole = "Roam",
                selectedRoleType = "initiator",
                roles = listOf("Roam", "Jungle"),
                typeIds = guideFile?.types?.map { it.id }.orEmpty(),
                guide = guideFile,
                guideType = selectedType,
                livePatch = livePatch,
                heroesById = heroesById,
                onRoleChange = {},
                onRoleTypeChange = {},
                onHeroClick = {},
                onOpenDataStatus = {}
            )
        }
    }

    @Test
    fun setupCardListsOnlyTheUnmetItems() {
        setContent {
            HomeSetupCard(
                overlayGranted = false,
                batteryUnrestricted = false,
                onLaunchWidget = {},
                onBackgroundStartReturned = {}
            )
        }

        composeRule.onNodeWithTag("home_setup_overlay").assertExists()
        composeRule.onNodeWithTag("home_setup_battery").assertExists()
        composeRule.onNodeWithTag("home_setup_ready").assertDoesNotExist()
    }

    @Test
    fun setupCardKeepsTheUnmetRowAndDropsTheSatisfiedOne() {
        setContent {
            HomeSetupCard(
                overlayGranted = true,
                batteryUnrestricted = false,
                onLaunchWidget = {},
                onBackgroundStartReturned = {}
            )
        }

        composeRule.onNodeWithTag("home_setup_overlay").assertDoesNotExist()
        composeRule.onNodeWithTag("home_setup_battery").assertExists()
    }

    @Test
    fun setupCardDisappearsOnceNothingIsMissing() {
        setContent {
            HomeSetupCard(
                overlayGranted = true,
                batteryUnrestricted = true,
                onLaunchWidget = {},
                onBackgroundStartReturned = {}
            )
        }

        composeRule.onNodeWithTag("home_setup_ready").assertDoesNotExist()
        composeRule.onNodeWithTag("home_setup_overlay").assertDoesNotExist()
        composeRule.onNodeWithTag("home_setup_battery").assertDoesNotExist()
    }

    @Test
    fun setupCardExposesHeadingAndDistinctFixLabels() {
        setContent {
            HomeSetupCard(
                overlayGranted = false,
                batteryUnrestricted = false,
                onLaunchWidget = {},
                onBackgroundStartReturned = {}
            )
        }

        assertTrue(
            composeRule.onNodeWithText("Finish setup")
                .fetchSemanticsNode().config.contains(SemanticsProperties.Heading)
        )
        composeRule.onNodeWithContentDescription("Fix Allow guide over your game").assertExists()
        composeRule.onNodeWithContentDescription("Fix Allow running in background").assertExists()
    }

    @Test
    fun launchBarNamesWhatWillLaunch() {
        var launches = 0
        setContent {
            HomeLaunchBar(
                overlayGranted = true,
                overlayRunning = false,
                selectedRole = "Roam",
                typeLabel = "Initiator",
                onLaunchWidget = { launches += 1 }
            )
        }

        composeRule.onNodeWithText("Ready — Roam · Initiator").assertExists()
        composeRule.onNodeWithTag("home_launch_button").performClick()
        assertEquals(1, launches)
    }

    @Test
    fun launchBarWithoutTypeLabelNamesTheRoleAlone() {
        setContent {
            HomeLaunchBar(
                overlayGranted = true,
                overlayRunning = false,
                selectedRole = "Roam",
                typeLabel = "",
                onLaunchWidget = {}
            )
        }

        composeRule.onNodeWithText("Ready — Roam").assertExists()
    }

    @Test
    fun launchBarShowsTheRunningState() {
        setContent {
            HomeLaunchBar(
                overlayGranted = true,
                overlayRunning = true,
                selectedRole = "Roam",
                typeLabel = "Initiator",
                onLaunchWidget = {}
            )
        }

        composeRule.onNodeWithText("Running — Roam · Initiator").assertExists()
    }

    @Test
    fun launchBarAsksForSetupWhenThePermissionIsMissing() {
        setContent {
            HomeLaunchBar(
                overlayGranted = false,
                overlayRunning = false,
                selectedRole = "Roam",
                typeLabel = "Initiator",
                onLaunchWidget = {}
            )
        }

        composeRule.onNodeWithText("Finish setup to launch").assertExists()
        composeRule.onNodeWithText("Enable Widget").assertExists()
    }

    @Test
    fun missingGuideIsAnEmptyStateThatSaysWhatStillWorks() {
        setPlanCard(guideFile = null)

        composeRule.onNodeWithTag("home_empty_plan").assertExists()
        composeRule.onNodeWithText("No roam guide yet").assertExists()
        composeRule.onNodeWithText("• Enemy spell cooldowns").assertExists()
        // The plan card still titles itself: the reader knows which plan is missing.
        composeRule.onNodeWithText("Roam Guide").assertExists()
    }

    @Test
    fun staleGuideIsAnInlineNoticeWithTheDataStatusLink() {
        setPlanCard(guideFile = guide.copy(patch = "9.0.0"), livePatch = "9.9.9")

        composeRule.onNodeWithTag("home_guide_stale_notice").assertExists()
        composeRule.onNodeWithTag("home_stale_api_source").assertExists()
    }

    @Test
    fun aCurrentGuideShowsNoStaleNotice() {
        setPlanCard(guideFile = guide)

        composeRule.onNodeWithTag("home_guide_stale_notice").assertDoesNotExist()
    }

    @Test
    fun blankLivePatchDoesNotFlagTheGuideAsStale() {
        setPlanCard(guideFile = guide, livePatch = "")

        composeRule.onNodeWithTag("home_guide_stale_notice").assertDoesNotExist()
    }

    @Test
    fun planKeepsCompetitiveDetailsBehindAnExplicitDisclosure() {
        setPlanCard(guideFile = guide)

        assertTrue(
            composeRule.onNodeWithText("Roam Guide")
                .fetchSemanticsNode().config.contains(SemanticsProperties.Heading)
        )
        val toggle = composeRule.onNodeWithTag("home_plan_details_toggle")
        toggle.assertExists()
        assertEquals(
            Role.Button,
            toggle.fetchSemanticsNode().config[SemanticsProperties.Role]
        )
        assertEquals(
            "Collapsed",
            toggle.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        )
        composeRule.onNodeWithTag("home_plan_details_body").assertDoesNotExist()
        composeRule.onNodeWithText("RECOMMENDED PICKS").assertDoesNotExist()

        toggle.performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(
            "Expanded",
            composeRule.onNodeWithTag("home_plan_details_toggle")
                .fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        )
        composeRule.onNodeWithTag("home_plan_details_body").assertExists()
        composeRule.onNodeWithText("RECOMMENDED PICKS").assertExists()

        composeRule.onNodeWithTag("home_plan_details_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(
            "Collapsed",
            composeRule.onNodeWithTag("home_plan_details_toggle")
                .fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        )
        composeRule.onNodeWithTag("home_plan_details_body").assertDoesNotExist()
    }

    @Test
    fun strategyDisclosureRevealsAndCollapsesAndOmitsWhenEmpty() {
        val emptyGuide = guide.copy(
            mechanics = emptyList(),
            globalRules = emptyList(),
            types = listOf(type.copy(steps = emptyList()))
        )
        assertFalse(hasHomeStrategy(emptyGuide, emptyGuide.types.first()))
        assertTrue(hasHomeStrategy(guide, type))

        val steppedType = type.copy(
            steps = listOf(
                GuideTimelineStep(
                    startSeconds = 0,
                    timeLabel = "0:00-0:40",
                    phase = "Early",
                    description = "Cover the buff"
                )
            )
        )
        setContent {
            HomeStrategyDisclosure(
                guide = guide.copy(types = listOf(steppedType)),
                guideType = steppedType,
                role = "Roam",
                livePatch = "9.9.9"
            )
        }

        composeRule.onNodeWithTag("home_strategy_details_toggle").assertExists()
        composeRule.onNodeWithTag("home_strategy_details_body").assertDoesNotExist()

        composeRule.onNodeWithTag("home_strategy_details_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_strategy_details_body").assertExists()

        composeRule.onNodeWithTag("home_strategy_details_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_strategy_details_body").assertDoesNotExist()
    }

    @Test
    fun switchingRolesWithSharedPlaystyleIdDoesNotLeakExpandedState() {
        val sharedType = type.copy(id = "control", label = "Control - Zone objectives")
        val roamGuide = guide.copy(role = "Roam", types = listOf(sharedType))
        val midGuide = guide.copy(role = "Mid", types = listOf(sharedType))
        var current by mutableStateOf(roamGuide)

        setContent {
            HomePlanCard(
                selectedRole = current.role,
                selectedRoleType = sharedType.id,
                roles = listOf("Roam", "Mid"),
                typeIds = listOf(sharedType.id),
                guide = current,
                guideType = sharedType,
                livePatch = "9.9.9",
                heroesById = heroesById,
                onRoleChange = {},
                onRoleTypeChange = {},
                onHeroClick = {},
                onOpenDataStatus = {}
            )
        }

        composeRule.onNodeWithTag("home_plan_details_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_picks_see_all")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_pick_4").assertExists()

        // Mid also has a "control" playstyle; neither disclosure should carry Roam's open state.
        composeRule.runOnIdle { current = midGuide }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_plan_details_body").assertDoesNotExist()

        composeRule.onNodeWithTag("home_plan_details_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("See all 4").assertExists()
    }

    @Test
    fun picksStartInAPeekingRowAndExpandOnRequest() {
        setContent {
            GuideTypeBriefing(
                guideType = type,
                heroesById = heroesById,
                onHeroClick = {},
                onOpenDataStatus = {}
            )
        }

        composeRule.onNodeWithTag("home_picks_see_all").performScrollTo().assertExists()
        composeRule.onNodeWithTag("home_picks_see_all")
            .performSemanticsAction(SemanticsActions.OnClick)

        // The wrap shows every pick; the row only composed what fit the viewport.
        composeRule.onNodeWithTag("home_pick_4").assertExists()
        composeRule.onNodeWithText("Show fewer").assertExists()
    }

    @Test
    fun exploreSectionShowsLiveCountsRoutesAndHeadingSemantics() {
        var heroesClicks = 0
        var itemsClicks = 0
        var patchClicks = 0
        var kbClicks = 0

        setContent {
            HomeExploreSection(
                liveHeroCount = 133,
                itemCount = 92,
                patchVersion = "2.2.23",
                onOpenHeroes = { heroesClicks += 1 },
                onOpenItems = { itemsClicks += 1 },
                onOpenPatchNotes = { patchClicks += 1 },
                onOpenKnowledgeBase = { kbClicks += 1 }
            )
        }

        assertTrue(
            composeRule.onNodeWithText("Explore MLBB Plus")
                .fetchSemanticsNode().config.contains(SemanticsProperties.Heading)
        )
        composeRule.onNodeWithText("133").assertExists()
        composeRule.onNodeWithText("92").assertExists()
        composeRule.onNodeWithText("2.2.23").assertExists()
        composeRule.onNodeWithContentDescription(
            "133 live heroes with tiers, builds, and matchups",
            useUnmergedTree = true
        ).assertExists()
        composeRule.onNodeWithContentDescription(
            "92 active items with build trees and hero usage",
            useUnmergedTree = true
        ).assertExists()
        composeRule.onNodeWithContentDescription(
            "Latest changes for Patch 2.2.23",
            useUnmergedTree = true
        ).assertExists()
        composeRule.onNodeWithText("Knowledge Base").assertExists()

        assertEquals(
            Role.Button,
            composeRule.onNodeWithTag("home_explore_heroes").fetchSemanticsNode().config[SemanticsProperties.Role]
        )
        composeRule.onNodeWithTag("home_explore_heroes").performScrollTo().performClick()
        composeRule.onNodeWithTag("home_explore_items").performScrollTo().performClick()
        composeRule.onNodeWithTag("home_explore_patch").performScrollTo().performClick()
        composeRule.onNodeWithTag("home_explore_kb").performScrollTo().performClick()

        assertEquals(1, heroesClicks)
        assertEquals(1, itemsClicks)
        assertEquals(1, patchClicks)
        assertEquals(1, kbClicks)
    }

    @Test
    fun exploreSectionFallsBackWithoutCountsAndHidesWhenNoRoutesAreWired() {
        setContent {
            HomeExploreSection(
                liveHeroCount = 0,
                itemCount = 0,
                patchVersion = "",
                onOpenHeroes = {},
                onOpenItems = {},
                onOpenPatchNotes = {},
                onOpenKnowledgeBase = null
            )
        }

        composeRule.onNodeWithText("Tiers, builds, and matchups").assertExists()
        composeRule.onNodeWithText("Build trees, stats, and hero usage").assertExists()
        composeRule.onNodeWithText("Latest hero and item changes").assertExists()
        composeRule.onNodeWithTag("home_explore_kb").assertDoesNotExist()
    }

    @Test
    fun exploreSectionIsOmittedWhenAllRoutesAreNull() {
        setContent {
            HomeExploreSection(
                liveHeroCount = 10,
                itemCount = 10,
                patchVersion = "2.2.23",
                onOpenHeroes = null,
                onOpenItems = null,
                onOpenPatchNotes = null,
                onOpenKnowledgeBase = null
            )
        }

        composeRule.onNodeWithTag("home_explore_section").assertDoesNotExist()
    }

    @Test
    fun homeSlugNormalizesNamesConsistently() {
        assertEquals("mid_game_third_turtle", homeSlug("Mid Game / Third Turtle"))
        assertEquals("mid_game_third_turtle", guidePhaseSlug("Mid Game / Third Turtle"))
        assertEquals("exp", homeSlug("EXP"))
    }
}
