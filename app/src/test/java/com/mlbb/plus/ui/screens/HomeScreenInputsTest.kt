package com.mlbb.plus.ui.screens

import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.mlbb.plus.ui.model.GuideFile
import com.mlbb.plus.ui.model.GuideType
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.HeroPick
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HomeScreenInputsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val hero = Hero(id = 993, name = "Injected Pick")

    private fun setHome(pick: HeroPick) {
        val guide = GuideFile(
            role = "Roam",
            assetName = "roam_guide.json",
            patch = "9.9.9-build",
            types = listOf(
                GuideType(
                    id = "initiator",
                    label = "Initiator - Start fights",
                    heroes = listOf(pick)
                )
            )
        )

        composeRule.setContent {
            MLBBPlusTheme {
                HomeScreen(
                    selectedRole = "Roam",
                    guide = guide,
                    patchVersion = "9.9.9",
                    heroesById = mapOf(hero.id to hero),
                    onRoleChange = {},
                    selectedRoleType = "initiator",
                    onRoleTypeChange = {},
                    overlayGranted = false,
                    overlayRunning = false,
                    onLaunchWidget = {},
                    onBackgroundStartReturned = {},
                    onHeroClick = {}
                )
            }
        }
    }

    @Test
    fun screenUsesProvidedGuidePatchAndHeroIndex() {
        setHome(HeroPick(name = hero.name, heroId = hero.id))

        composeRule.onNodeWithText("Roam guide • Patch 9.9.9").assertExists()
        composeRule.onNodeWithTag("home_pick_993").assertExists()
        composeRule.onNodeWithText("Initiator").assertExists()
    }

    /**
     * A pick chip with no guide note of its own falls back to the hero's tier, and the tier
     * list is Rone data — so the credit its hosted-API terms require has to be on screen
     * with it (docs/main/links.md §4).
     */
    @Test
    fun aPickThatFallsBackToItsTierCreditsTheProvider() {
        setHome(HeroPick(name = hero.name, heroId = hero.id))

        composeRule.onNodeWithTag("home_tier_provenance").assertExists()
        composeRule.onNodeWithText(
            "Hero tiers: data from Rone Arena API (arena.rone.dev). Game data \u00a9 Moonton."
        ).assertExists()
    }

    /**
     * The credit is conditional for a reason: a chip carrying guide-authored text shows no
     * Rone data, so claiming otherwise would be noise the reader learns to skip.
     */
    @Test
    fun aPickWithItsOwnGuideNoteShowsNoProviderCredit() {
        setHome(HeroPick(name = hero.name, heroId = hero.id, note = "Still top EXP after the 2.2.23 nerf"))

        composeRule.onNodeWithTag("home_pick_993").assertExists()
        composeRule.onNodeWithTag("home_tier_provenance").assertDoesNotExist()
    }

    /** A pick whose name is not in the catalogue renders no tier either, so no credit. */
    @Test
    fun anUnmatchedPickShowsNoProviderCredit() {
        setHome(HeroPick(name = "Unmatched pick"))

        composeRule.onNodeWithTag("home_tier_provenance").assertDoesNotExist()
    }
}
