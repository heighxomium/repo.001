package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.mlbb.plus.ui.model.GameDataSnapshot
import com.mlbb.plus.ui.model.GuideFile
import com.mlbb.plus.ui.model.GuideType
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.HeroSkill
import com.mlbb.plus.ui.model.HeroPick
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.model.PatchData
import com.mlbb.plus.ui.model.PatchNotesFile
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsScreenInputsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun diagnosticsUseTheProvidedSnapshotForPatchHeroItemAndGuideHealth() {
        val snapshot = GameDataSnapshot(
            heroes = listOf(
                Hero(
                    id = 901,
                    name = "Profiled live hero",
                    status = "live",
                    skills = listOf(HeroSkill(), HeroSkill(), HeroSkill())
                ),
                Hero(id = 902, name = "Advanced hero", status = "advanced-server-only")
            ),
            items = listOf(Item(id = 903, name = "Snapshot item")),
            patchNotes = PatchNotesFile(
                latest = true,
                originalServer = PatchData(version = "9.8.7", title = "Snapshot patch")
            ),
            guides = mapOf(
                "Roam" to GuideFile(
                    role = "Roam",
                    assetName = "snapshot_roam_guide.json",
                    patch = "9.8.6-build",
                    types = listOf(
                        GuideType(
                            id = "initiator",
                            label = "Initiator",
                            heroes = listOf(HeroPick(name = "Unmatched pick")),
                            coreItems = listOf("Snapshot item", "Unknown core item")
                        )
                    )
                )
            ),
            heroesLatest = true,
            itemsLatest = false
        )

        composeRule.setContent {
            MLBBPlusTheme {
                SettingsScreen(
                    dataSnapshot = snapshot,
                    overlayGranted = false,
                    onOverlayGrantedChange = {}
                )
            }
        }

        composeRule.onNodeWithTag("settings_data_diagnostics_toggle").performScrollTo().performClick()
        composeRule.onNodeWithText("1 live • 1 advanced • 1 with full profile").assertExists()
        composeRule.onNodeWithText("1 items").assertExists()
        composeRule.onNodeWithText("Patch 9.8.7 • 0 hero / 0 item changes • no Advanced / Nov 01 data in file").assertExists()
        composeRule.onNodeWithText("snapshot_roam_guide.json").assertExists()
        composeRule.onNodeWithText("Guide picks not in heroes.json: Unmatched pick").assertExists()
        composeRule.onNodeWithText("Guide core items not in items.json: Unknown core item").assertExists()
    }
}
