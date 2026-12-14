package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.mlbb.plus.ui.model.AcademyData
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ItemsScreenInputsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun screenRendersProvidedItemsPatchAndAcademyDataWithoutGlobalGameData() {
        val item = Item(id = 992, name = "Injected Item", category = "Magic")

        composeRule.setContent {
            MLBBPlusTheme {
                ItemsScreen(
                    items = listOf(item),
                    academy = AcademyData(),
                    patchVersion = "fixture-patch"
                )
            }
        }

        composeRule.onNodeWithTag("item_card_992").assertExists()
        // The subtitle is a plural resource, so one item reads as a singular (P3.06).
        composeRule.onNodeWithText("Patch fixture-patch • 1 item").assertExists()
    }
}
