package com.mlbb.plus.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExplorerControlsTest {
    @get:Rule val composeRule = createComposeRule()

    @Test fun searchKeepsItsLabelAndCanBeCleared() {
        var query by mutableStateOf("")
        composeRule.setContent {
            MLBBPlusTheme {
                AppSearchBar(query, { query = it }, placeholderRes = R.string.search_heroes_hint,
                    modifier = Modifier.testTag("search"))
            }
        }
        composeRule.onNodeWithTag("search").performTextInput("Miya")
        composeRule.onNodeWithText("Search heroes by name, title, or role").assertExists()
        composeRule.onNodeWithContentDescription("Clear search").performClick()
        composeRule.runOnIdle { assertTrue(query.isEmpty()) }
    }

    @Test fun narrowToolbarKeepsCountAndActionsReachable() {
        var clicked = false
        composeRule.setContent {
            MLBBPlusTheme {
                androidx.compose.foundation.layout.Box(Modifier.width(180.dp)) {
                    ExplorerToolbar("12 of 100 heroes") {
                        AppTextButton(onClick = {}) { Text("Clear") }
                        AppTextButton(onClick = {}) { Text("List") }
                        AppTextButton(onClick = { clicked = true }, modifier = Modifier.testTag("sort")) {
                            Text("Recommended")
                        }
                    }
                }
            }
        }
        composeRule.onNodeWithText("12 of 100 heroes").assertIsDisplayed()
        composeRule.onNodeWithTag("sort").performScrollTo().performClick()
        composeRule.runOnIdle { assertTrue(clicked) }
    }
}
