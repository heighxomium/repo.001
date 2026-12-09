package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.mlbb.plus.ui.model.AcademyData
import com.mlbb.plus.ui.model.BuildItem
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
class HeroDetailInputsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun matchupsResolveTheProvidedHeroIndexAndEmitTheSelectedHero() {
        val peer = Hero(id = 994, name = "Injected matchup")
        val hero = Hero(id = 993, name = "Injected subject", synergies = listOf(peer.id))
        var clickedHero: Hero? = null

        composeRule.setContent {
            MLBBPlusTheme {
                HeroDetailScreen(
                    hero = hero,
                    liveHeroes = listOf(hero, peer),
                    academy = AcademyData(),
                    items = emptyList(),
                    itemsById = emptyMap(),
                    heroesById = mapOf(hero.id to hero, peer.id to peer),
                    onHeroClick = { clickedHero = it }
                )
            }
        }

        composeRule.onNodeWithTag("hero_tab_matchups").performScrollTo().performClick()
        composeRule.onNodeWithTag("hero_matchups_good_with").assertExists()
        composeRule.onNodeWithText(peer.name).performClick()
        assertEquals(peer, clickedHero)
    }

    @Test
    fun coreBuildResolvesAndEmitsTheProvidedItem() {
        val item = Item(id = 995, name = "Injected core item")
        val hero = Hero(
            id = 996,
            name = "Injected builder",
            coreItems = listOf(BuildItem(itemId = item.id, name = item.name))
        )
        var clickedItem: Item? = null

        composeRule.setContent {
            MLBBPlusTheme {
                HeroDetailScreen(
                    hero = hero,
                    liveHeroes = listOf(hero),
                    academy = AcademyData(),
                    items = listOf(item),
                    itemsById = mapOf(item.id to item),
                    heroesById = mapOf(hero.id to hero),
                    onItemClick = { clickedItem = it }
                )
            }
        }

        composeRule.onNodeWithTag("hero_tab_builds").performScrollTo().performClick()
        composeRule.onNodeWithTag("hero_core_item_995").performScrollTo().performClick()
        assertEquals(item, clickedItem)
    }
}
