package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.mlbb.plus.ui.model.access.DatasetAccessUiState
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Settings list (Phase 3): one row per group, each showing its live status and
 * pushing its subscreen on tap. The Datasets row exists only for an approved account —
 * the list-level half of the fail-closed gate (the subscreen itself also refuses).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsListTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val opened = mutableListOf<String>()

    private fun setList(
        overlayGranted: Boolean = false,
        access: DatasetAccessUiState? = DatasetAccessUiState(
            phase = DatasetAccessUiState.Phase.APPROVED,
            signedIn = true
        )
    ) {
        opened.clear()
        composeRule.setContent {
            MLBBPlusTheme {
                SettingsScreen(
                    overlayGranted = overlayGranted,
                    access = access,
                    onOpenFloatingGuide = { opened += "floating" },
                    onOpenDatasets = { opened += "datasets" },
                    onOpenSecurity = { opened += "security" },
                    onOpenSetup = { opened += "setup" },
                    onOpenAccount = { opened += "account" },
                    onOpenKnowledgeBase = { opened += "kb" }
                )
            }
        }
    }

    @Test
    fun everyRowIsPresentAndPushesItsOwnDestination() {
        setList()

        listOf(
            "settings_row_account",
            "settings_row_floating_guide",
            "settings_row_datasets",
            "settings_row_security",
            "settings_row_setup",
            "settings_knowledge_base_card"
        ).forEach { tag ->
            composeRule.onNodeWithTag(tag).performScrollTo().assertExists()
        }

        composeRule.onNodeWithTag("settings_row_floating_guide").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_row_datasets").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_row_security").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_row_setup").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_row_account").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_knowledge_base_card").performScrollTo().performClick()

        assertEquals(
            listOf("floating", "datasets", "security", "setup", "account", "kb"),
            opened
        )
    }

    @Test
    fun rowsSummarizeLiveStatusNotDescriptions() {
        setList(overlayGranted = false)

        // Floating guide row: display mode + the permission state, in warning terms.
        composeRule.onNodeWithText("Overlay permission needed", substring = true).assertExists()
        // Account row: the access phase itself.
        composeRule.onNodeWithText("Approved").assertExists()
        // Setup row names the missing permission.
        composeRule.onNodeWithText("Floating guide permission needed").assertExists()
    }

    @Test
    fun grantingTheOverlayFlipsTheStatusSummaries() {
        setList(overlayGranted = true)

        composeRule.onNodeWithText("Overlay allowed", substring = true).assertExists()
        composeRule.onNodeWithText("Overlay permission needed", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Floating guide permission needed").assertDoesNotExist()
    }

    @Test
    fun noCardsRemainOnTheList() {
        setList()

        // The pre-Phase-3 collapsible cards are gone: the list is rows only, and the
        // controls they used to hold now live on their subscreens.
        composeRule.onNodeWithTag("settings_floating_guide_card").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_startup_permissions_card").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_advanced_card").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_security_card").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_overlay_permission_button").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_widget_display_mode_card").assertDoesNotExist()
    }
}
