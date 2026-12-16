package com.mlbb.plus.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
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

/**
 * The two selectors are single-tap single-select groups: one selected segment per group, radio
 * semantics on every segment, and the group wraps instead of switching layouts at a breakpoint
 * (the old `BoxWithConstraints` stack hack is gone — see the Home overhaul plan, B3).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HomeRoleSelectorsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val roleChanges = mutableListOf<String>()
    private val typeChanges = mutableListOf<String>()

    @Test
    fun selectionGroupsExposeRadioSemanticsAndOneSelectedSegment() {
        setSelectors(width = 320.dp)

        composeRule.onNodeWithTag("home_role_group").assertExists()
        composeRule.onNodeWithTag("home_playstyle_group").assertExists()

        // One selected segment per group — the two groups the screen renders. Every segment
        // carries the Selected key (true or false), so the count is over `Selected == true`.
        composeRule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
            .assertCountEquals(2)
        composeRule.onNodeWithTag("home_role_roam").assertIsSelected()
        composeRule.onNodeWithTag("home_playstyle_initiator").assertIsSelected()
        assertEquals(
            Role.RadioButton,
            composeRule.onNodeWithTag("home_role_roam")
                .fetchSemanticsNode().config[SemanticsProperties.Role]
        )
    }

    @Test
    fun oneTapOnASegmentSelectsIt() {
        setSelectors(width = 400.dp)

        composeRule.onNodeWithTag("home_role_jungle").performClick()
        assertEquals(listOf("Jungle"), roleChanges)

        composeRule.onNodeWithTag("home_playstyle_tank").performClick()
        assertEquals(listOf("tank"), typeChanges)
    }

    @Test
    fun tappingTheSelectedSegmentDoesNotEmitAChange() {
        setSelectors(width = 400.dp)

        composeRule.onNodeWithTag("home_role_roam")
            .performSemanticsAction(SemanticsActions.OnClick)

        assertTrue("re-selecting the current value is a no-op", roleChanges.isEmpty())
    }

    /**
     * Playstyle labels are the long ones ("Initiator", "Marksman"), so the group wraps: on a 320dp
     * window a later segment sits below the first instead of clipping.
     */
    @Test
    fun playstyleSegmentsWrapOnNarrowWindows() {
        // Eight segments on a 200dp window cannot fit on one row even if every label measured
        // zero width: their horizontal padding plus the gaps already exceed the width.
        setSelectors(
            width = 200.dp,
            typeIds = listOf(
                "initiator", "tank", "marksman", "support",
                "healer", "roamer", "pusher", "split"
            )
        )

        val first = composeRule.onNodeWithTag("home_playstyle_initiator")
            .fetchSemanticsNode().boundsInRoot
        val last = composeRule.onNodeWithTag("home_playstyle_split")
            .fetchSemanticsNode().boundsInRoot
        assertTrue("later segments should wrap below the first", last.top > first.top)
    }

    private fun setSelectors(width: Dp, typeIds: List<String> = listOf("initiator", "tank")) {
        roleChanges.clear()
        typeChanges.clear()
        composeRule.setContent {
            MLBBPlusTheme {
                // The default Robolectric window is narrower than 400dp; width() is
                // clamped by its parent constraints and would never exercise the wide case.
                Box(Modifier.requiredWidth(width)) {
                    HomeRoleSelectors(
                        selectedRole = "Roam",
                        selectedRoleType = "initiator",
                        roles = listOf("Roam", "Jungle"),
                        typeIds = typeIds,
                        typeLabelFor = { it },
                        onRoleChange = { roleChanges += it },
                        onRoleTypeChange = { typeChanges += it }
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }
}
