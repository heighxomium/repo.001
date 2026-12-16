package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.mlbb.plus.ui.model.GameDataSnapshot
import com.mlbb.plus.ui.model.access.DatasetAccessUiState
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * FLOATING GUIDE and STARTUP PERMISSIONS each collapse into one card, collapsed by
 * default with the SECURITY & INTEGRITY card's interaction. Every control the flat
 * cards used to show — permission action, widget display mode, autostart and
 * background start cards with their tags — is preserved behind the toggle, and the
 * expanded choice survives a saveable-state restore.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsCardsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun setSettings() {
        composeRule.setContent {
            MLBBPlusTheme {
                SettingsScreen(
                    dataSnapshot = GameDataSnapshot(),
                    overlayGranted = false,
                    onOverlayGrantedChange = {},
                    // These tests are about the dataset-facing cards, so they say they have the
                    // access those cards now require (P2.02 is fail-closed on a missing state).
                    access = DatasetAccessUiState(phase = DatasetAccessUiState.Phase.APPROVED, signedIn = true)
                )
            }
        }
    }

    @Test
    fun floatingGuideIsOneCollapsedCardHoldingItsOriginalControls() {
        setSettings()

        composeRule.onNodeWithTag("settings_floating_guide_card").assertExists()
        composeRule.onNodeWithTag("settings_overlay_permission_button").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_widget_display_mode_card").assertDoesNotExist()

        composeRule.onNodeWithTag("settings_floating_guide_toggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_overlay_permission_button").assertExists()
        composeRule.onNodeWithTag("settings_widget_display_mode_card").assertExists()

        composeRule.onNodeWithTag("settings_floating_guide_toggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_overlay_permission_button").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_widget_display_mode_card").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_floating_guide_card").assertExists()
    }

    @Test
    fun startupPermissionsIsOneCollapsedCardHoldingItsOriginalControls() {
        setSettings()

        composeRule.onNodeWithTag("settings_startup_permissions_card").assertExists()
        composeRule.onNodeWithTag("settings_autostart_card").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_background_start_card").assertDoesNotExist()

        composeRule.onNodeWithTag("settings_startup_permissions_toggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_autostart_card").assertExists()
        composeRule.onNodeWithTag("settings_background_start_card").assertExists()

        composeRule.onNodeWithTag("settings_startup_permissions_toggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_autostart_card").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_background_start_card").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_startup_permissions_card").assertExists()
    }

    @Test
    fun expandedSettingsCardsSurviveASaveableStateRestore() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            MLBBPlusTheme {
                SettingsScreen(
                    dataSnapshot = GameDataSnapshot(),
                    overlayGranted = false,
                    onOverlayGrantedChange = {},
                    // These tests are about the dataset-facing cards, so they say they have the
                    // access those cards now require (P2.02 is fail-closed on a missing state).
                    access = DatasetAccessUiState(phase = DatasetAccessUiState.Phase.APPROVED, signedIn = true)
                )
            }
        }

        composeRule.onNodeWithTag("settings_floating_guide_toggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_overlay_permission_button").assertExists()

        restoration.emulateSavedInstanceStateRestore()

        // Restored expanded: the controls are back without another tap.
        composeRule.onNodeWithTag("settings_overlay_permission_button").assertExists()

        // Close, restore again, and the choice holds.
        composeRule.onNodeWithTag("settings_floating_guide_toggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_overlay_permission_button").assertDoesNotExist()
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithTag("settings_overlay_permission_button").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_floating_guide_card").assertExists()
    }

    @Test
    fun securitySummaryHasNoToggleOfItsOwnAndAdvancedIsPresent() {
        setSettings()

        // Regression: SECURITY & INTEGRITY is the always-visible summary now — its detail
        // moved under Advanced, so the card itself carries no toggle — and the section
        // cards around it are unchanged.
        composeRule.onNodeWithTag("settings_security_card").assertExists()
        composeRule.onNodeWithTag("settings_security_toggle").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_floating_guide_card").assertExists()
        composeRule.onNodeWithTag("settings_startup_permissions_card").assertExists()
        composeRule.onNodeWithTag("settings_advanced_card").assertExists()
    }
}
