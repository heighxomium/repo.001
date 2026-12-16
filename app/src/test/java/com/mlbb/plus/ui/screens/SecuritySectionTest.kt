package com.mlbb.plus.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Settings -> SECURITY & INTEGRITY is the always-visible summary: the verdict header with no
 * toggle of its own. The detail it used to expand to (findings, hardening lanes, re-run) is
 * sheltered under Settings -> Advanced, behind that card's toggle.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SecuritySectionTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun setSummary() {
        composeRule.setContent {
            MLBBPlusTheme {
                Column {
                    SecuritySection(report = null, running = false, onRunAgain = {})
                }
            }
        }
    }

    private fun setAdvanced() {
        composeRule.setContent {
            MLBBPlusTheme {
                Column {
                    SettingsAdvancedSection(report = null, running = false, onRunAgain = {})
                }
            }
        }
    }

    @Test
    fun summaryCardHasNoDetailToggleOfItsOwn() {
        setSummary()

        composeRule.onNodeWithTag("settings_security_card").assertExists()
        composeRule.onNodeWithTag("settings_security_toggle").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_security_run_again").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_hardening_lanes").assertDoesNotExist()
    }

    @Test
    fun advancedSheltersTheIntegrityDetailBehindItsToggle() {
        setAdvanced()

        composeRule.onNodeWithTag("settings_advanced_card").assertExists()
        composeRule.onNodeWithTag("settings_security_run_again").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_hardening_lanes").assertDoesNotExist()

        composeRule.onNodeWithTag("settings_advanced_toggle").performClick()
        composeRule.onNodeWithTag("settings_security_run_again").assertExists()
        composeRule.onNodeWithTag("settings_hardening_lanes").assertExists()

        composeRule.onNodeWithTag("settings_advanced_toggle").performClick()
        composeRule.onNodeWithTag("settings_security_run_again").assertDoesNotExist()
    }
}
