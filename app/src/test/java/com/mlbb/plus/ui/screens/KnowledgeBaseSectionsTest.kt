package com.mlbb.plus.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.mlbb.plus.ui.model.KnowledgeTable
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Knowledge Base reader sections: disclosure cards, and the reference table's two shapes —
 * stacked step cards below a 600dp pane, the columnar horizontal-scroll table at or above it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class KnowledgeBaseSectionsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val table = KnowledgeTable(
        headers = listOf("Timing", "Turtle", "Lord"),
        rows = listOf(
            listOf("First spawn", "2:00 mark", "8:00 mark"),
            listOf("Respawn", "2 minutes after slain", "4 minutes after slain")
        )
    )

    @Test
    fun below600dpTheTableStacksIntoStepCards() {
        composeRule.setContent {
            MLBBPlusTheme {
                Box(Modifier.requiredWidth(400.dp)) {
                    KbReferenceTable(table = table)
                }
            }
        }

        composeRule.onNodeWithTag("kb_table_stacked").assertExists()
        composeRule.onNodeWithTag("kb_table_wide").assertDoesNotExist()
        composeRule.onNodeWithTag("kb_table_row_0").assertExists()
        composeRule.onNodeWithTag("kb_table_row_1").assertExists()
        // First cell is the card title; the rest are header-labelled lines.
        composeRule.onNodeWithText("First spawn").assertExists()
        composeRule.onNodeWithText("Turtle").assertExists()
        composeRule.onNodeWithText("2:00 mark").assertExists()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w900dp-h1400dp")
    fun at600dpAndAboveTheTableStaysColumnar() {
        composeRule.setContent {
            MLBBPlusTheme {
                Box(Modifier.requiredWidth(800.dp)) {
                    KbReferenceTable(table = table)
                }
            }
        }

        composeRule.onNodeWithTag("kb_table_wide").assertExists()
        composeRule.onNodeWithTag("kb_table_stacked").assertDoesNotExist()
        composeRule.onNodeWithText("First spawn").assertExists()
        composeRule.onNodeWithText("2:00 mark").assertExists()
    }

    @Test
    fun sectionCardStartsCollapsedAndTogglesItsBody() {
        composeRule.setContent {
            MLBBPlusTheme {
                KbSectionCard(
                    title = "Quick reference",
                    cardTag = "kb_table_card",
                    toggleTag = "kb_table_toggle",
                    bodyTag = "kb_table_body",
                    stateKey = "article:table"
                ) {
                    KbReferenceTable(table = table)
                }
            }
        }

        composeRule.onNodeWithTag("kb_table_body").assertDoesNotExist()

        composeRule.onNodeWithTag("kb_table_toggle").performClick()
        composeRule.onNodeWithTag("kb_table_body").assertExists()

        composeRule.onNodeWithTag("kb_table_toggle").performClick()
        composeRule.onNodeWithTag("kb_table_body").assertDoesNotExist()
    }

    @Test
    fun sectionCardCanStartExpanded() {
        composeRule.setContent {
            MLBBPlusTheme {
                KbSectionCard(
                    title = "How it works",
                    cardTag = "kb_details_card",
                    toggleTag = "kb_details_toggle",
                    bodyTag = "kb_details_body",
                    stateKey = "article:details",
                    defaultExpanded = true
                ) {
                    KbReferenceTable(table = table)
                }
            }
        }

        composeRule.onNodeWithTag("kb_details_body").assertExists()
    }
}
