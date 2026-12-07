package com.mlbb.plus.ui.components

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.platform.testTag
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppSearchBarTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun typingAndClearingUpdatesTheControlledQuery() {
        val query = mutableStateOf("")
        composeRule.setContent {
            MLBBPlusTheme {
                AppSearchBar(
                    query = query.value,
                    onQueryChange = { query.value = it },
                    modifier = Modifier.testTag("search_input")
                )
            }
        }

        composeRule.onNodeWithTag("search_input").performTextInput("Blade")
        assertEquals("Blade", query.value)
        composeRule.onNodeWithContentDescription("Clear search", useUnmergedTree = true).performClick()
        assertEquals("", query.value)
    }
}
