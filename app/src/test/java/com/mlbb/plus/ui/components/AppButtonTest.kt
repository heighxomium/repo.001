package com.mlbb.plus.ui.components

import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The destructive [AppButton] variant (UX canvas Phase 1, item 6): deleting an account must
 * not wear the gold primary, so the variant renders as an outlined error button. Colour is
 * not assertable without a screenshot harness; what Robolectric can pin is the semantics
 * contract — visible, clickable, fires exactly once, label intact.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppButtonTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun destructiveButtonIsDisplayedClickableAndFiresOnce() {
        var clicks = 0
        composeRule.setContent {
            MLBBPlusTheme {
                AppButton(
                    onClick = { clicks++ },
                    destructive = true,
                    modifier = Modifier.testTag("delete_button")
                ) {
                    Text("Delete account")
                }
            }
        }
        composeRule.onNodeWithText("Delete account").assertExists()
        composeRule.onNodeWithTag("delete_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, clicks)
    }
}
