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
 * Settings → SECURITY & INTEGRITY is one card: the verdict header is always visible and the
 * findings, hardening lanes and re-run button live behind the expand toggle.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SecuritySectionTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun setSection() {
        composeRule.setContent {
            MLBBPlusTheme {
                Column {
                    SecuritySection(report = null, running = false, onRunAgain = {})
                }
            }
        }
    }

    @Test
    fun detailsStartCollapsedAndExpandFromTheHeader() {
        setSection()

        composeRule.onNodeWithTag("settings_security_run_again").assertDoesNotExist()

        composeRule.onNodeWithTag("settings_security_toggle").performClick()
        composeRule.onNodeWithTag("settings_security_run_again").assertExists()

        composeRule.onNodeWithTag("settings_security_toggle").performClick()
        composeRule.onNodeWithTag("settings_security_run_again").assertDoesNotExist()
    }
}
