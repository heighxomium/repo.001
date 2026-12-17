package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Home hosts unmet setup reminders, the quiet Explore overview, and the pinned launch bar whose
 * "Change guide" action routes to Floating guide settings where the role guide card now lives.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HomeScreenInputsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun screenShowsSelectionExploreOverviewAndChangeGuideRouteWithoutGuideCard() {
        var openedGuideSettings = 0
        var openedHeroes = 0

        composeRule.setContent {
            MLBBPlusTheme {
                HomeScreen(
                    selectedRole = "Roam",
                    selectedRoleTypeLabel = "Initiator",
                    patchVersion = "9.9.9",
                    overlayGranted = true,
                    overlayRunning = false,
                    onLaunchWidget = {},
                    onBackgroundStartReturned = {},
                    onOpenGuideSettings = { openedGuideSettings += 1 },
                    liveHeroCount = 133,
                    itemCount = 92,
                    onOpenHeroes = { openedHeroes += 1 }
                )
            }
        }

        // Guide card and selectors moved to Settings -> Preferences -> Floating guide.
        composeRule.onNodeWithText("Roam Guide").assertDoesNotExist()
        composeRule.onNodeWithTag("home_role_group").assertDoesNotExist()
        composeRule.onNodeWithTag("home_plan_details_toggle").assertDoesNotExist()

        composeRule.onNodeWithText("Ready — Roam · Initiator").assertExists()
        composeRule.onNodeWithTag("home_spotlight_card").assertExists()
        composeRule.onNodeWithText("Roam").assertExists()
        composeRule.onNodeWithText("Initiator").assertExists()
        composeRule.onNodeWithTag("home_explore_section").assertExists()
        composeRule.onNodeWithText("133").assertExists()
        composeRule.onNodeWithTag("home_explore_heroes").performScrollTo().performClick()
        assertEquals(1, openedHeroes)

        composeRule.onNodeWithTag("home_spotlight_card").performScrollTo().performClick()
        assertEquals(1, openedGuideSettings)

        composeRule.onNodeWithTag("home_launch_change_guide").performClick()
        assertEquals(2, openedGuideSettings)
    }

    @Test
    fun launchBarHidesChangeGuideWhenCallbackIsNull() {
        composeRule.setContent {
            MLBBPlusTheme {
                HomeScreen(
                    selectedRole = "Roam",
                    selectedRoleTypeLabel = "",
                    patchVersion = "9.9.9",
                    overlayGranted = false,
                    overlayRunning = false,
                    onLaunchWidget = {},
                    onBackgroundStartReturned = {}
                )
            }
        }

        composeRule.onNodeWithText("Finish setup to launch").assertExists()
        composeRule.onNodeWithTag("home_launch_change_guide").assertDoesNotExist()
    }
}
