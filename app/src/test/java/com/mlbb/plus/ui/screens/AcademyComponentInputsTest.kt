package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.mlbb.plus.ui.model.AcademyCatalogue
import com.mlbb.plus.ui.model.AcademyData
import com.mlbb.plus.ui.model.AcademyEquipment
import com.mlbb.plus.ui.model.HeroAcademyBuild
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AcademyComponentInputsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun buildCardResolvesAcademyEquipmentFromItsProvidedData() {
        val item = Item(id = 7801, name = "Injected catalogue item")
        val academy = AcademyData(
            catalogue = AcademyCatalogue(
                equipment = listOf(
                    AcademyEquipment(id = 5801, name = "Renamed Academy item", catalogId = item.id)
                )
            ),
            items = listOf(item)
        )

        composeRule.setContent {
            MLBBPlusTheme {
                AcademyBuildCard(
                    build = HeroAcademyBuild(lane = "Gold Lane", itemIds = listOf(5801)),
                    academy = academy,
                    rank = 1
                )
            }
        }

        composeRule.onNodeWithTag("academy_build_1").assertExists()
        composeRule.onNodeWithTag("academy_build_item_7801").assertExists()
    }

    @Test
    fun buildCardKeepsUnmatchedEquipmentNamesFromItsProvidedData() {
        val academy = AcademyData(
            catalogue = AcademyCatalogue(
                equipment = listOf(AcademyEquipment(id = 5802, name = "Academy-only item"))
            )
        )

        composeRule.setContent {
            MLBBPlusTheme {
                AcademyBuildCard(
                    build = HeroAcademyBuild(lane = "Roam", itemIds = listOf(5802)),
                    academy = academy,
                    rank = 2
                )
            }
        }

        composeRule.onNodeWithText("Academy-only item").assertExists()
    }

    @Test
    fun buildCardLabelsEquipmentMissingFromTheSuppliedCatalogue() {
        composeRule.setContent {
            MLBBPlusTheme {
                AcademyBuildCard(
                    build = HeroAcademyBuild(lane = "Jungle", itemIds = listOf(5803)),
                    academy = AcademyData(),
                    rank = 3
                )
            }
        }

        composeRule.onNodeWithText("Unknown item (#5803)").assertExists()
    }
}
