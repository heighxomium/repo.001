package com.mlbb.plus.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The extracted app shell: five tabs, a bottom bar under 600dp and a rail at or above it, the bar
 * hidden on a detail destination while the rail stays, and one click callback per tab.
 *
 * Widths are forced with `requiredWidth` because the default Robolectric window is narrower than
 * the rail breakpoint and would never exercise the wide case (same fixture as
 * `HomeRoleSelectorsTest`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppShellTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val narrowWidth: Dp = 360.dp
    private val railWidth: Dp = 720.dp

    @Test
    fun narrowWindowsShowEveryTabInTheBottomBarAndReportClicks() {
        var selected: AppTab? = null
        setShell(width = narrowWidth, isTopLevelDestination = true, onTabSelected = { selected = it })

        AppTab.entries.forEach { tab ->
            composeRule.onNodeWithTag(tab.testTag).assertExists()
        }
        composeRule.onNodeWithTag(AppTab.ITEMS.testTag).performClick()
        assertEquals(AppTab.ITEMS, selected)
    }

    @Test
    fun aDetailDestinationHidesTheBottomBar() {
        setShell(width = narrowWidth, isTopLevelDestination = false)

        AppTab.entries.forEach { tab ->
            composeRule.onNodeWithTag(tab.testTag).assertDoesNotExist()
        }
    }

    @Test
    fun wideWindowsKeepTheRailOnADetailDestination() {
        setShell(width = railWidth, isTopLevelDestination = false)

        // The rail is permanent chrome: a detail screen hides the bottom bar, never the rail.
        AppTab.entries.forEach { tab ->
            composeRule.onNodeWithTag(tab.testTag).assertExists()
        }
    }

    private fun setShell(
        width: Dp,
        isTopLevelDestination: Boolean,
        onTabSelected: (AppTab) -> Unit = {}
    ) {
        composeRule.setContent {
            MLBBPlusTheme {
                Box(Modifier.requiredWidth(width)) {
                    val snackbarHostState = remember { SnackbarHostState() }
                    AppShell(
                        isTopLevelDestination = isTopLevelDestination,
                        selectedTab = { it == AppTab.HEROES },
                        onTabSelected = onTabSelected,
                        snackbarHostState = snackbarHostState
                    ) {
                        // The content slot is the destination graph; the shell test renders none.
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }
}
