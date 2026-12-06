package com.mlbb.plus.ui.screens

import android.content.Context
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.mlbb.plus.ui.model.GameData
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Before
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

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        GameData.load(context)
    }

    private fun setSettings() {
        composeRule.setContent {
            MLBBPlusTheme {
                SettingsScreen(overlayGranted = false, onOverlayGrantedChange = {})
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
                SettingsScreen(overlayGranted = false, onOverlayGrantedChange = {})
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
    fun securitySectionKeepsItsOwnToggleNextToTheNewCards() {
        setSettings()

        // Regression: SECURITY & INTEGRITY keeps its collapsed-by-default card and
        // the new section cards do not absorb or renumber it.
        composeRule.onNodeWithTag("settings_security_toggle").assertExists()
        composeRule.onNodeWithTag("settings_floating_guide_card").assertExists()
        composeRule.onNodeWithTag("settings_startup_permissions_card").assertExists()
    }
}
