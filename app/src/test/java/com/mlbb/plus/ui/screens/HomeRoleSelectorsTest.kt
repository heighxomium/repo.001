package com.mlbb.plus.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HomeRoleSelectorsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun selectorsStackOnNarrowWindows() {
        setSelectors(width = 320.dp)

        val role = composeRule.onNodeWithTag("home_role_dropdown").fetchSemanticsNode().boundsInRoot
        val playstyle = composeRule.onNodeWithTag("home_playstyle_dropdown").fetchSemanticsNode().boundsInRoot
        assertTrue("playstyle selector should sit below position", playstyle.top >= role.bottom)
    }

    @Test
    fun selectorsStaySideBySideWhenThereIsRoom() {
        setSelectors(width = 400.dp)

        val role = composeRule.onNodeWithTag("home_role_dropdown").fetchSemanticsNode().boundsInRoot
        val playstyle = composeRule.onNodeWithTag("home_playstyle_dropdown").fetchSemanticsNode().boundsInRoot
        assertEquals(role.top, playstyle.top, 1f)
    }

    private fun setSelectors(width: Dp) {
        composeRule.setContent {
            MLBBPlusTheme {
                // The default Robolectric window is narrower than 400dp; width() is
                // clamped by its parent constraints and would never exercise the wide case.
                Box(Modifier.requiredWidth(width)) {
                    HomeRoleSelectors(
                        selectedRole = "Roam",
                        selectedRoleType = "initiator",
                        roles = listOf("Roam", "Jungle"),
                        typeIds = listOf("initiator", "tank"),
                        typeLabelFor = { it },
                        onRoleChange = {},
                        onRoleTypeChange = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }
}
