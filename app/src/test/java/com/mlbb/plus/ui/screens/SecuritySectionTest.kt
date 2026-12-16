package com.mlbb.plus.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The security summary card has no toggle and no detail of its own: the verdict header is
 * the whole card wherever it renders. The detail (findings, hardening lanes, re-run) is
 * [SecurityDetails], shown with it on the Security subscreen (Phase 3).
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

    private var reruns = 0

    private fun setDetail() {
        reruns = 0
        composeRule.setContent {
            MLBBPlusTheme {
                Column {
                    SecurityDetails(report = null, running = false, onRunAgain = { reruns++ })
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
    fun theDetailShowsRunAgainAndHardeningLanesDirectly() {
        setDetail()

        // No toggle anywhere: on its subscreen the detail is simply there.
        composeRule.onNodeWithTag("settings_security_run_again").assertExists()
        composeRule.onNodeWithTag("settings_hardening_lanes").assertExists()

        composeRule.onNodeWithTag("settings_security_run_again").performClick()
        assertEquals(1, reruns)
    }
}
