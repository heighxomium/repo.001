package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.mlbb.plus.ui.model.AcademyData
import com.mlbb.plus.ui.model.AcademyEquipment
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
 * The Item Detail sections, exercised directly against injected catalogue and Academy data.
 *
 * The seam the split out of `ItemDetailScreen.kt` created: the measured-build line, the boot
 * enchantment labels and one linked-item tile, without opening the screen's four tabs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ItemDetailSectionsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val item = Item(id = 2008, name = "Injected item")

    private fun academyWith(vararg uses: HeroBuildUse): AcademyData =
        AcademyData().withBuildUsage(uses.groupBy { it.build.itemIds.first() })

    @Test
    fun theUsageLineReportsHowManyMeasuredBuildsContainTheItem() {
        val hero = Hero(id = 9, name = "Builder")
        val build = HeroAcademyBuild(lane = "Roam", itemIds = listOf(item.id), winRate = 0.6f)
        val academy = academyWith(HeroBuildUse(hero, build))

        assertEquals("Built in 1 build • 60.0% WR", buildUsageLine(item, academy))
    }

    @Test
    fun theUsageLinePluralisesAndOmitsARateNoneOfTheBuildsPublished() {
        val first = HeroBuildUse(Hero(id = 1, name = "A"), HeroAcademyBuild(lane = "Roam", itemIds = listOf(item.id)))
        val second = HeroBuildUse(Hero(id = 2, name = "B"), HeroAcademyBuild(lane = "Jungle", itemIds = listOf(item.id)))
        val academy = academyWith(first, second)

        assertEquals("Built in 2 builds", buildUsageLine(item, academy))
    }

    @Test
    fun anItemNoMeasuredBuildContainsHasNoUsageLine() {
        val other = HeroBuildUse(
            Hero(id = 3, name = "C"),
            HeroAcademyBuild(lane = "Mid", itemIds = listOf(9999), winRate = 0.7f)
        )
        assertNull(buildUsageLine(item, academyWith(other)))
        assertNull(buildUsageLine(item, AcademyData()))
    }

    @Test
    fun enchantmentLabelsDropTheBootNameUpstreamRepeatsOnEveryRow() {
        assertEquals(
            "Conceal",
            enchantmentLabel(AcademyEquipment(id = 1511, name = "Roaming Boots - Conceal"))
        )
        assertEquals(
            "Ice Hunter",
            enchantmentLabel(AcademyEquipment(id = 1411, name = "Ice Hunter's Speed Boots"))
        )
        // A row that matches neither habit keeps its published name.
        assertEquals(
            "Unknown Enchantment",
            enchantmentLabel(AcademyEquipment(id = 1599, name = "Unknown Enchantment"))
        )
    }

    @Test
    fun theRoamAndJungleEnchantmentIdsAreTheOnesTheAcademyPublishes() {
        assertEquals(listOf(1511, 1512, 1513, 1514), ROAM_ENCHANTMENT_IDS)
        assertEquals(listOf(1411, 1412, 1413), JUNGLE_ENCHANTMENT_IDS)
    }

    @Test
    fun aLinkedItemTileRendersTheInjectedItemAndEmitsItOnClick() {
        var clicked: Item? = null

        composeRule.setContent {
            MLBBPlusTheme {
                LinkedItemTile(item = item, onClick = { clicked = item })
            }
        }

        composeRule.onNodeWithText(item.name).performClick()
        assertEquals(item, clicked)
    }
}
