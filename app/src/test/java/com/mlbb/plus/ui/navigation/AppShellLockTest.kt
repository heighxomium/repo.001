package com.mlbb.plus.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The chrome while locked: Home and Settings only.
 *
 * Hiding a tab is a courtesy, not the control ([AppNavHost] refuses the destination as well), but
 * offering "Heroes" to a locked account is still a confusing dead end, so it is pinned here.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppShellLockTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun aLockedShellOffersOnlyHomeAndSettings() {
        composeRule.setContent {
            MLBBPlusTheme {
                Box(Modifier.requiredWidth(720.dp)) {
                    val host = remember { SnackbarHostState() }
                    AppShell(
                        isTopLevelDestination = true,
                        selectedTab = { it == AppTab.HOME },
                        onTabSelected = {},
                        snackbarHostState = host,
                        canShowProtectedTabs = false
                    ) { }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(AppTab.HOME.testTag).assertExists()
        composeRule.onNodeWithTag(AppTab.SETTINGS.testTag).assertExists()
        listOf(AppTab.HEROES, AppTab.ITEMS, AppTab.PATCH).forEach { tab ->
            composeRule.onNodeWithTag(tab.testTag).assertDoesNotExist()
        }
    }

    @Test
    fun anApprovedShellOffersEveryTab() {
        composeRule.setContent {
            MLBBPlusTheme {
                Box(Modifier.requiredWidth(720.dp)) {
                    val host = remember { SnackbarHostState() }
                    AppShell(
                        isTopLevelDestination = true,
                        selectedTab = { it == AppTab.HOME },
                        onTabSelected = {},
                        snackbarHostState = host,
                        canShowProtectedTabs = true
                    ) { }
                }
            }
        }
        composeRule.waitForIdle()

        AppTab.entries.forEach { tab ->
            composeRule.onNodeWithTag(tab.testTag).assertExists()
        }
    }
}
