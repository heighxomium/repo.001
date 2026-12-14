package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNode
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.mlbb.plus.ui.model.GameDataSnapshot
import com.mlbb.plus.ui.model.access.DatasetAccessUiState
import com.mlbb.plus.ui.model.GuideFile
import com.mlbb.plus.ui.model.GuideType
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.HeroSkill
import com.mlbb.plus.ui.model.HeroPick
import com.mlbb.plus.ui.model.Item
import com.mlbb.plus.ui.model.PatchData
import com.mlbb.plus.ui.model.PatchNotesFile
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Settings takes its data as a snapshot, and the DATA STATUS & TROUBLESHOOTING section reports on
 * that snapshot rather than on global state.
 *
 * The section is also the app's one statement of where its data comes from: every other screen
 * links here ("API source") instead of printing a credit inline, so the tests below cover the
 * credit block, the hand-opened path to it, and the arrival path an "API source" link triggers
 * (owner decision 2026-12-11, docs/main/links.md §4).
 */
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
                    onOverlayGrantedChange = {},
                    access = DatasetAccessUiState(phase = DatasetAccessUiState.Phase.APPROVED, signedIn = true)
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

    private fun setSettings(openDataStatusRequest: Int = 0, onConsumed: () -> Unit = {}) {
        composeRule.setContent {
            MLBBPlusTheme {
                SettingsScreen(
                    dataSnapshot = GameDataSnapshot(),
                    overlayGranted = false,
                    onOverlayGrantedChange = {},
                    // These tests are about the dataset-facing cards, so they say they have the
                    // access those cards now require (P2.02 is fail-closed on a missing state).
                    access = DatasetAccessUiState(phase = DatasetAccessUiState.Phase.APPROVED, signedIn = true),
                    openDataStatusRequest = openDataStatusRequest,
                    onOpenDataStatusConsumed = onConsumed
                )
            }
        }
    }

    private fun openDataStatusByHand() {
        composeRule.onNodeWithTag("settings_data_diagnostics_toggle").performScrollTo().performClick()
    }

    private fun assertTheWholeCreditIsOnScreen() {
        composeRule.onNodeWithTag("settings_data_sources_credit").performScrollTo().assertExists()
        composeRule.onNodeWithText("Data sources & credit").assertExists()
        // The sentence the provider's terms prescribe, verbatim.
        composeRule.onNodeWithText(
            "Data from Rone Arena API (arena.rone.dev). Game data \u00a9 Moonton."
        ).assertExists()
        // What each source supplies, so following the link tells the reader more than the
        // inline lines it replaced did.
        composeRule.onNodeWithText("trailing 7 days", substring = true).assertExists()
        composeRule.onNodeWithText("MLBBDex", substring = true).assertExists()
        composeRule.onNodeWithText("CC BY-SA", substring = true).assertExists()
    }

    @Test
    fun theCreditStaysHiddenWhileDataStatusIsCollapsed() {
        setSettings()

        composeRule.onNodeWithTag("settings_data_diagnostics_toggle").performScrollTo().assertExists()
        composeRule.onNodeWithTag("settings_data_sources_credit").assertDoesNotExist()
        composeRule.onNodeWithText("Rone", substring = true).assertDoesNotExist()
    }

    @Test
    fun openingDataStatusByHandShowsTheWholeConsolidatedCredit() {
        setSettings()
        openDataStatusByHand()

        assertTheWholeCreditIsOnScreen()
    }

    @Test
    fun theConsolidatedCreditIsItsOwnCardAndAppearsExactlyOnce() {
        setSettings()
        openDataStatusByHand()

        val sentence = "Data from Rone Arena API (arena.rone.dev). Game data \u00a9 Moonton."
        // A card like the rest of this screen, with the prescribed sentence inside it rather than
        // a stray paragraph beside it (P2.12: the owner kept the consolidated placement and asked
        // for the block to read as a section, not as a footnote of the file list).
        composeRule.onNode(
            hasTestTag("settings_data_sources_credit") and hasAnyDescendant(hasText(sentence))
        ).performScrollTo().assertExists()
        // Still one placement: a second copy is exactly what the consolidation removed.
        composeRule.onAllNodesWithText(sentence).assertCountEquals(1)
    }

    /**
     * The arrival path: an "API source" tap anywhere in the app navigates here with an incremented
     * request tick, which expands the section without a tap on its header and is then consumed, so
     * a later recomposition cannot replay the arrival.
     */
    @Test
    fun arrivingFromAnApiSourceLinkExpandsDataStatusAndConsumesTheRequest() {
        var consumed = 0
        setSettings(openDataStatusRequest = 1, onConsumed = { consumed += 1 })

        assertTheWholeCreditIsOnScreen()
        assertEquals(1, consumed)
    }
}
