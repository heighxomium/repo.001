package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.mlbb.plus.ui.model.AcademyEquipment
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Item Detail sections, exercised directly against injected catalogue rows.
 *
 * The seam the split out of `ItemDetailScreen.kt` created: the boot-enchantment vocabulary and one
 * linked-item tile, without opening the screen's four tabs or loading the bundled Academy table.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ItemDetailSectionsTest {
    @get:Rule
    val composeRule = createComposeRule()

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
        val item = Item(id = 2008, name = "Injected linked item")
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
