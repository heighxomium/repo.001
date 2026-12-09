package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.mlbb.plus.ui.model.AcademyData
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.HeroAcademyBuild
import com.mlbb.plus.ui.model.HeroBuildUse
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Item Explorer's list sections, exercised against injected catalogue and Academy data.
 *
 * The seam the split out of `ItemsScreen.kt` created: the category banding, the measured-usage
 * line and one row/tile/header each, without driving the screen's search, filter and sort state.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ItemsListSectionsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun bandingKeepsFirstEncounterOrderAndCountsEveryItemOnce() {
        val entries = groupedItemEntries(
            listOf(
                Item(id = 1, name = "Blade", category = "Attack"),
                Item(id = 2, name = "Wand", category = "Magic"),
                Item(id = 3, name = "Second blade", category = "Attack"),
                Item(id = 4, name = "Uncategorised", category = "  ")
            )
        )

        val sections = entries.filterIsInstance<ItemListEntry.Section>()
        assertEquals(listOf("Attack", "Magic", "Other"), sections.map { it.category })
        assertEquals(listOf(2, 1, 1), sections.map { it.count })
        // Rows follow their band, which is what the grouped list renders.
        assertEquals(listOf(1, 3, 2, 4), entries.filterIsInstance<ItemListEntry.Row>().map { it.item.id })
        assertEquals(4 + sections.size, entries.size)
    }

    @Test
    fun anItemWithoutACategoryIsBandedAsOther() {
        assertEquals("Other", itemSectionKey(Item(id = 5, name = "Loose")))
        assertEquals("Attack", itemSectionKey(Item(id = 6, name = "Blade", category = " Attack ")))
        assertEquals(emptyList<ItemListEntry>(), groupedItemEntries(emptyList()))
    }

    @Test
    fun theUsageLineReportsHowManyMeasuredBuildsContainTheItem() {
        val item = Item(id = 2008, name = "Injected item")
        val academy = academyWith(
            HeroBuildUse(Hero(id = 9, name = "Builder"), HeroAcademyBuild(lane = "Roam", itemIds = listOf(item.id), winRate = 0.6f))
        )

        assertEquals("Built in 1 build • 60.0% WR", buildUsageLine(item, academy))
    }

    @Test
    fun theUsageLinePluralisesAndOmitsARateNoneOfTheBuildsPublished() {
        val item = Item(id = 2008, name = "Injected item")
        val academy = academyWith(
            HeroBuildUse(Hero(id = 1, name = "A"), HeroAcademyBuild(lane = "Roam", itemIds = listOf(item.id))),
            HeroBuildUse(Hero(id = 2, name = "B"), HeroAcademyBuild(lane = "Jungle", itemIds = listOf(item.id)))
        )

        assertEquals("Built in 2 builds", buildUsageLine(item, academy))
    }

    @Test
    fun anItemNoMeasuredBuildContainsHasNoUsageLine() {
        val item = Item(id = 2008, name = "Injected item")
        val academy = academyWith(
            HeroBuildUse(Hero(id = 3, name = "C"), HeroAcademyBuild(lane = "Mid", itemIds = listOf(9999), winRate = 0.7f))
        )

        assertNull(buildUsageLine(item, academy))
        assertNull(buildUsageLine(item, AcademyData()))
    }

    @Test
    fun aCategoryHeaderShowsTheBandAndItsSize() {
        composeRule.setContent {
            MLBBPlusTheme {
                ItemSectionHeader(ItemListEntry.Section("Attack", 12))
            }
        }

        composeRule.onNodeWithTag("items_section_attack").assertExists()
        composeRule.onNodeWithText("12 items").assertExists()
    }

    @Test
    fun aGridTileKeepsTheCardTagTheScreenNavigatesFrom() {
        val item = Item(id = 7, name = "Injected tile item", category = "Attack")
        var clicked: Item? = null

        composeRule.setContent {
            MLBBPlusTheme {
                ItemGridTile(item = item, academy = AcademyData(), onClick = { clicked = item })
            }
        }

        composeRule.onNodeWithTag("item_card_7").assertExists()
        composeRule.onNodeWithTag("item_card_7").performClick()
        assertEquals(item, clicked)
    }

    private fun academyWith(vararg uses: HeroBuildUse): AcademyData =
        AcademyData().withBuildUsage(uses.groupBy { it.build.itemIds.first() })
}
