package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.mlbb.plus.ui.model.GuideFile
import com.mlbb.plus.ui.model.GuideType
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.HeroPick
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HomeScreenInputsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val hero = Hero(id = 993, name = "Injected Pick")

    private var opened = 0

    private fun setHome(pick: HeroPick) {
        val guide = GuideFile(
            role = "Roam",
            assetName = "roam_guide.json",
            patch = "9.9.9-build",
            types = listOf(
                GuideType(
                    id = "initiator",
                    label = "Initiator - Start fights",
                    heroes = listOf(pick)
                )
            )
        )

        composeRule.setContent {
            MLBBPlusTheme {
                HomeScreen(
                    selectedRole = "Roam",
                    guide = guide,
                    patchVersion = "9.9.9",
                    heroesById = mapOf(hero.id to hero),
                    onRoleChange = {},
                    selectedRoleType = "initiator",
                    onRoleTypeChange = {},
                    overlayGranted = false,
                    overlayRunning = false,
                    onLaunchWidget = {},
                    onBackgroundStartReturned = {},
                    onHeroClick = {},
                    onOpenDataStatus = { opened += 1 }
                )
            }
        }
    }

    @Test
    fun screenUsesProvidedGuidePatchAndHeroIndex() {
        setHome(HeroPick(name = hero.name, heroId = hero.id))

        // The role and patch are stated once, in the plan card: the top-bar subtitle that used to
        // repeat them is gone (Home overhaul, A3).
        composeRule.onNodeWithText("Roam Guide").assertExists()
        composeRule.onNodeWithText("Patch 9.9.9").assertExists()
        composeRule.onNodeWithText("Initiator").assertExists()
        composeRule.onNodeWithTag("home_pick_993").assertDoesNotExist()

        composeRule.onNodeWithTag("home_plan_details_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_pick_993").assertExists()
    }

    /**
     * A pick chip with no guide note of its own falls back to the hero's tier, which is provider
     * data — so the pointer to the credit has to be on screen with it. The credit itself lives in
     * Settings → Data status & troubleshooting, which the link opens (support/docs/main/links.md §4).
     */
    @Test
    fun aPickThatFallsBackToItsTierLinksToTheConsolidatedCredit() {
        setHome(HeroPick(name = hero.name, heroId = hero.id))
        composeRule.onNodeWithTag("home_plan_details_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()

        // performClick injects a tap at the node's coordinates and does not scroll, so a link
        // this far down Home's column has to be scrolled to first or the tap lands outside the
        // window and the callback never fires (this test failed that way on CI, 2026-12-11).
        composeRule.onNodeWithTag("home_tier_api_source").performScrollTo().assertExists()
        composeRule.onNodeWithText("Rone", substring = true).assertDoesNotExist()

        composeRule.onNodeWithTag("home_tier_api_source").performScrollTo().performClick()
        assertEquals(1, opened)
    }

    /**
     * The link is conditional for the same reason the credit was: a chip carrying guide-authored
     * text shows no provider data, so a pointer to a credit would be noise the reader learns to
     * skip.
     */
    @Test
    fun aPickWithItsOwnGuideNoteShowsNoApiSourceLink() {
        setHome(HeroPick(name = hero.name, heroId = hero.id, note = "Still top EXP after the 2.2.23 nerf"))
        composeRule.onNodeWithTag("home_plan_details_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("home_pick_993").assertExists()
        composeRule.onNodeWithTag("home_tier_api_source").assertDoesNotExist()
    }

    /** A pick whose name is not in the catalogue renders no tier either, so no link. */
    @Test
    fun anUnmatchedPickShowsNoApiSourceLink() {
        setHome(HeroPick(name = "Unmatched pick"))
        composeRule.onNodeWithTag("home_plan_details_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("home_tier_api_source").assertDoesNotExist()
    }
}
