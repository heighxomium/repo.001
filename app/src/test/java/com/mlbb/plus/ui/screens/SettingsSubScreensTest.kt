package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.mlbb.plus.R
import com.mlbb.plus.ui.model.GuideFile
import com.mlbb.plus.ui.model.GuideType
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.HeroPick
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Settings subscreens (Phase 3): each detail screen shows its controls behind its
 * pushed destination — permission status + display mode on the floating-guide
 * preferences, the guided walk in setup, verdict + detail on security, and status
 * rows + diagnostics on setup & diagnostics.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsSubScreensTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun floatingGuidePreferencesShowStatusModeAndGuidedSetupEntry() {
        var systemSettings = 0
        var guidedSetup = 0
        composeRule.setContent {
            MLBBPlusTheme {
                FloatingGuideSettingsScreen(
                    overlayGranted = false,
                    onOpenSystemSettings = { systemSettings++ },
                    onOpenGuidedSetup = { guidedSetup++ },
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithTag("settings_overlay_card").assertExists()
        composeRule.onNodeWithTag("settings_widget_display_mode_card").assertExists()

        composeRule.onNodeWithTag("settings_overlay_permission_button").performScrollTo().performClick()
        assertEquals(1, systemSettings)

        composeRule.onNodeWithTag("settings_row_guided_setup").performScrollTo().performClick()
        assertEquals(1, guidedSetup)
        // Fail-closed: guide card is withheld unless explicitly enabled for an approved session.
        composeRule.onNodeWithTag("home_role_group").assertDoesNotExist()
        composeRule.onNodeWithTag("home_plan_details_toggle").assertDoesNotExist()
    }

    @Test
    fun floatingGuidePreferencesRenderGuideCardAndConditionalCreditLinkWhenAllowed() {
        val hero = Hero(id = 993, name = "Injected Pick")
        val guide = GuideFile(
            role = "Roam",
            assetName = "roam_guide.json",
            patch = "9.9.9-build",
            types = listOf(
                GuideType(
                    id = "initiator",
                    label = "Initiator - Start fights",
                    heroes = listOf(HeroPick(name = hero.name, heroId = hero.id))
                )
            )
        )
        var dataStatusOpened = 0
        composeRule.setContent {
            MLBBPlusTheme {
                FloatingGuideSettingsScreen(
                    overlayGranted = true,
                    onOpenSystemSettings = {},
                    onOpenGuidedSetup = {},
                    onBack = {},
                    showGuideCard = true,
                    selectedRole = "Roam",
                    selectedRoleType = "initiator",
                    guide = guide,
                    patchVersion = "9.9.9",
                    heroesById = mapOf(hero.id to hero),
                    onOpenDataStatus = { dataStatusOpened += 1 }
                )
            }
        }

        composeRule.onNodeWithText("Roam Guide").performScrollTo().assertExists()
        composeRule.onNodeWithText("Patch 9.9.9").assertExists()
        composeRule.onNodeWithTag("home_role_group").assertExists()
        composeRule.onNodeWithTag("home_pick_993").assertDoesNotExist()

        composeRule.onNodeWithTag("home_plan_details_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_pick_993").performScrollTo().assertExists()
        composeRule.onNodeWithTag("home_tier_api_source").performScrollTo().assertExists()
        composeRule.onNodeWithText("Rone", substring = true).assertDoesNotExist()

        composeRule.onNodeWithTag("home_tier_api_source").performScrollTo().performClick()
        assertEquals(1, dataStatusOpened)
    }

    @Test
    fun floatingGuidePreferencesHideApiSourceLinkForAuthoredNotesAndUnmatchedPicks() {
        val hero = Hero(id = 993, name = "Injected Pick")
        val guide = GuideFile(
            role = "Roam",
            assetName = "roam_guide.json",
            patch = "9.9.9-build",
            types = listOf(
                GuideType(
                    id = "initiator",
                    label = "Initiator - Start fights",
                    heroes = listOf(
                        HeroPick(name = hero.name, heroId = hero.id, note = "Guide-authored note"),
                        HeroPick(name = "Unmatched pick")
                    )
                )
            )
        )
        composeRule.setContent {
            MLBBPlusTheme {
                FloatingGuideSettingsScreen(
                    overlayGranted = true,
                    onOpenSystemSettings = {},
                    onOpenGuidedSetup = {},
                    onBack = {},
                    showGuideCard = true,
                    selectedRole = "Roam",
                    selectedRoleType = "initiator",
                    guide = guide,
                    patchVersion = "9.9.9",
                    heroesById = mapOf(hero.id to hero)
                )
            }
        }

        composeRule.onNodeWithTag("home_plan_details_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_pick_993").performScrollTo().assertExists()
        composeRule.onNodeWithTag("home_tier_api_source").assertDoesNotExist()
    }

    @Test
    fun guidedSetupWalksBothPermissionsAndFinishes() {
        var back = 0
        composeRule.setContent {
            MLBBPlusTheme {
                FloatingGuideSetupScreen(
                    overlayGranted = false,
                    onOpenSystemSettings = {},
                    onBackgroundStartReturned = {},
                    onBack = { back++ }
                )
            }
        }

        // All three permission hand-offs on the one guided screen.
        composeRule.onNodeWithTag("settings_overlay_card").assertExists()
        composeRule.onNodeWithTag("settings_autostart_card").performScrollTo().assertExists()
        composeRule.onNodeWithTag("settings_background_start_card").performScrollTo().assertExists()

        composeRule.onNodeWithText("Done").performScrollTo().performClick()
        assertEquals(1, back)
    }

    @Test
    fun guidedSetupSaysReadyOnceTheOverlayIsAllowed() {
        composeRule.setContent {
            MLBBPlusTheme {
                FloatingGuideSetupScreen(
                    overlayGranted = true,
                    onOpenSystemSettings = {},
                    onBackgroundStartReturned = {},
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("Overlay permission is allowed", substring = true).assertExists()
    }

    @Test
    fun securityScreenShowsSummaryAndDetailTogether() {
        var reruns = 0
        composeRule.setContent {
            MLBBPlusTheme {
                SecuritySettingsScreen(
                    report = null,
                    running = false,
                    onRunAgain = { reruns++ },
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithTag("settings_security_card").assertExists()
        composeRule.onNodeWithTag("settings_security_run_again").performScrollTo().performClick()
        assertEquals(1, reruns)
        composeRule.onNodeWithTag("settings_hardening_lanes").assertExists()
    }

    @Test
    fun setupDiagnosticsStatusRowsOpenGuidedSetup() {
        var guidedSetup = 0
        composeRule.setContent {
            MLBBPlusTheme {
                SetupDiagnosticsScreen(
                    overlayGranted = false,
                    integrityReport = null,
                    accessLabelRes = R.string.access_state_approved,
                    onOpenGuidedSetup = { guidedSetup++ },
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithTag("settings_setup_row_floating").assertExists()
        composeRule.onNodeWithTag("settings_setup_row_startup").performScrollTo().assertExists()
        composeRule.onNodeWithTag("settings_diagnostics_card").performScrollTo().assertExists()
        composeRule.onNodeWithTag("settings_support").performScrollTo().assertExists()

        composeRule.onNodeWithTag("settings_setup_row_floating").performScrollTo().performClick()
        assertEquals(1, guidedSetup)
    }
}
