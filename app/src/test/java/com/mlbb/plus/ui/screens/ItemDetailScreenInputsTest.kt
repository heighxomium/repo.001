package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.mlbb.plus.ui.model.AcademyData
import com.mlbb.plus.ui.model.BuildComponent
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ItemDetailScreenInputsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private data class Fixture(
        val recipe: Item,
        val component: Item,
        val linkedItem: Item,
        val linkedHero: Hero,
        val items: List<Item>,
        val itemsById: Map<Int, Item>,
        val heroesById: Map<Int, Hero>
    )

    private fun fixture(): Fixture {
        val component = Item(id = 908_211, name = "Injected-only component")
        val recipe = Item(
            id = 908_212,
            name = "Injected-only recipe",
            buildComponents = listOf(
                BuildComponent(id = component.id, quantity = 1, quantityVerified = true)
            )
        )
        val linkedHero = Hero(id = 908_213, name = "Injected-only hero")
        val linkedItem = Item(
            id = 908_214,
            name = "Linked item",
            goodWithHeroes = listOf(linkedHero.id)
        )
        val items = listOf(recipe, component, linkedItem)
        return Fixture(
            recipe = recipe,
            component = component,
            linkedItem = linkedItem,
            linkedHero = linkedHero,
            items = items,
            itemsById = items.associateBy { it.id },
            heroesById = mapOf(linkedHero.id to linkedHero)
        )
    }

    @Test
    fun buildPathResolvesAndOpensAnItemFromTheProvidedCatalogue() {
        val fixture = fixture()
        var openedItem: Item? = null

        composeRule.setContent {
            MLBBPlusTheme {
                ItemDetailScreen(
                    item = fixture.recipe,
                    items = fixture.items,
                    itemsById = fixture.itemsById,
                    heroesById = fixture.heroesById,
                    academy = AcademyData(),
                    onItemClick = { openedItem = it }
                )
            }
        }

        composeRule.onNodeWithTag("item_tab_build_path").performClick()
        composeRule.onNodeWithTag("item_build_path_card").performScrollTo()
        composeRule.onNodeWithText(fixture.component.name, substring = true).performClick()
        assertEquals(fixture.component, openedItem)
    }

    @Test
    fun heroLinksResolveAndOpenAHeroFromTheProvidedIndex() {
        val fixture = fixture()
        var openedHero: Hero? = null

        composeRule.setContent {
            MLBBPlusTheme {
                ItemDetailScreen(
                    item = fixture.linkedItem,
                    items = fixture.items,
                    itemsById = fixture.itemsById,
                    heroesById = fixture.heroesById,
                    academy = AcademyData(),
                    onHeroClick = { openedHero = it }
                )
            }
        }

        composeRule.onNodeWithTag("item_tab_hero_links").performClick()
        composeRule.onNodeWithText(fixture.linkedHero.name).performClick()
        assertEquals(fixture.linkedHero, openedHero)
    }

    @Test
    fun itemTabsUseShortLabelsThatFitTheFourTabRow() {
        val fixture = fixture()
        composeRule.setContent {
            MLBBPlusTheme {
                ItemDetailScreen(
                    item = fixture.recipe,
                    items = fixture.items,
                    itemsById = fixture.itemsById,
                    heroesById = fixture.heroesById,
                    academy = AcademyData()
                )
            }
        }
        // Short forms: "Build Path" / "Hero Links" truncated mid-word in the fixed
        // four-tab row at phone widths.
        composeRule.onNodeWithText("Build").assertExists()
        composeRule.onNodeWithText("Synergy").assertExists()
        composeRule.onNodeWithText("Build Path").assertDoesNotExist()
        composeRule.onNodeWithText("Hero Links").assertDoesNotExist()
    }

}
