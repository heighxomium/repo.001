package com.mlbb.plus.ui.screens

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

    @Test
    fun screenUsesProvidedGuidePatchAndHeroIndex() {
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

        composeRule.onNodeWithText("Roam guide • Patch 9.9.9").assertExists()
        composeRule.onNodeWithTag("home_pick_993").assertExists()
        composeRule.onNodeWithText("Initiator").assertExists()
    }
}
