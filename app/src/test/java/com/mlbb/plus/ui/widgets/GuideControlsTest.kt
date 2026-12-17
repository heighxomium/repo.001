package com.mlbb.plus.ui.widgets

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.mlbb.plus.ui.icons.AppIcons
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Compose tests for [GuideControl] and [OutlinedText]. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GuideControlsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun textControlDisplaysLabelAndInvokesClick() {
        var clicks = 0
        composeRule.setContent {
            GuideControl(
                label = "NEXT",
                color = Color.White,
                contentDescription = "Advance guide step",
                onClick = { clicks += 1 }
            )
        }

        composeRule.onNodeWithText("NEXT").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Advance guide step").performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun iconControlDrawsIconInsteadOfTextLabel() {
        var clicks = 0
        composeRule.setContent {
            GuideControl(
                label = "HIDDEN_LABEL",
                color = Color.White,
                contentDescription = "Collapse guide",
                icon = AppIcons.ChevronDown,
                compact = true,
                onClick = { clicks += 1 }
            )
        }

        composeRule.onNodeWithText("HIDDEN_LABEL").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Collapse guide").performClick()
        assertEquals(1, clicks)
    }
}
