package com.mlbb.plus.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.mlbb.plus.ui.model.HeroTier
import com.mlbb.plus.ui.model.TierBand
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Renders [HeroTierBadge] for published bands and blank unpublished records. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HeroTierBadgeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun rendersPublishedTierLabelsAndEmDashForBlankUnpublished() {
        composeRule.setContent {
            MLBBPlusTheme {
                Column {
                    HeroTierBadge(HeroTier.parse("S+"))
                    HeroTierBadge(HeroTier.parse("c"))
                    HeroTierBadge(HeroTier(TierBand.UNPUBLISHED, ""))
                }
            }
        }

        composeRule.onNodeWithText("S+").assertIsDisplayed()
        composeRule.onNodeWithText("C").assertIsDisplayed()
        composeRule.onNodeWithText("—").assertIsDisplayed()
    }
}
