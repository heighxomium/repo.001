package com.mlbb.plus.ui.screens

import com.mlbb.plus.ui.model.PatchData
import com.mlbb.plus.ui.model.PatchHeroChange
import com.mlbb.plus.ui.model.PatchItemChange
import com.mlbb.plus.ui.model.PatchNotesFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for the patch-highlight hierarchy (`PatchHighlight.kt`):
 * ranking order, keyword detectors, jump keys, stats and fallbacks.
 */
class PatchHighlightTest {

    private fun project(
        heroChanges: List<PatchHeroChange> = emptyList(),
        itemChanges: List<PatchItemChange> = emptyList(),
        battlefield: List<String> = emptyList(),
        system: List<String> = emptyList(),
        highlights: List<String> = emptyList()
    ): PatchHighlightModel? {
        val notes = PatchNotesFile(
            originalServer = PatchData(
                version = "2.2.23",
                heroChanges = heroChanges,
                itemChanges = itemChanges,
                battlefieldChanges = battlefield,
                systemChanges = system,
                highlights = highlights
            )
        )
        val tab = buildPatchTabs(notes).first()
        return buildPatchNotesUiState(
            notes = notes,
            tab = tab,
            heroesById = emptyMap(),
            itemsById = emptyMap(),
            liveHeroes = emptyList(),
            guides = emptyMap()
        ).highlight
    }

    @Test
    fun hierarchyRanksFollowTheProductRule() {
        assertEquals(
            listOf(
                PatchHighlightKind.NEW_HERO,
                PatchHighlightKind.NEW_ITEM,
                PatchHighlightKind.REVAMP_HERO,
                PatchHighlightKind.REVAMP_ITEM,
                PatchHighlightKind.MECHANICS_UPDATE,
                PatchHighlightKind.UI_UPDATE,
                PatchHighlightKind.HEADLINE
            ),
            PatchHighlightKind.entries.sortedBy { it.rank }
        )
        assertEquals(1, PatchHighlightKind.NEW_HERO.rank)
        assertEquals(7, PatchHighlightKind.HEADLINE.rank)
    }

    @Test
    fun newHeroOutranksEveryOtherStory() {
        val highlight = project(
            heroChanges = listOf(
                PatchHeroChange(heroId = 7, heroName = "Reworked", type = "revamp"),
                PatchHeroChange(heroId = 8, heroName = "Fresh", type = "new", changes = listOf("Release kit"))
            ),
            itemChanges = listOf(PatchItemChange(itemId = 1, itemName = "Shiny", type = "new")),
            battlefield = listOf("Jungle rework: camps respawn faster"),
            highlights = listOf("Headline bullet")
        )
        assertNotNull(highlight)
        assertEquals(PatchHighlightKind.NEW_HERO, highlight?.kind)
        assertEquals("Fresh", highlight?.headline)
        assertEquals("CURRENT:hero:8", highlight?.jumpKey)
        assertEquals(listOf("Release kit"), highlight?.bullets)
    }

    @Test
    fun newItemOutranksRevampsAndSystemStories() {
        val highlight = project(
            heroChanges = listOf(PatchHeroChange(heroId = 7, heroName = "Reworked", type = "revamp")),
            itemChanges = listOf(PatchItemChange(itemId = 3, itemName = "Brand New", type = "new")),
            system = listOf("The jungle rework ships now"),
            highlights = listOf("Headline bullet")
        )
        assertEquals(PatchHighlightKind.NEW_ITEM, highlight?.kind)
        assertEquals("Brand New", highlight?.headline)
        assertEquals("CURRENT:item:3", highlight?.jumpKey)
    }

    @Test
    fun revampHeroOutranksRevampItemAndMechanics() {
        val highlight = project(
            heroChanges = listOf(PatchHeroChange(heroId = 94, heroName = "Popol and Kupa", type = "revamp")),
            itemChanges = listOf(PatchItemChange(itemId = 4, itemName = "Rebuilt", type = "revamp")),
            battlefield = listOf("The jungle rework ships now")
        )
        assertEquals(PatchHighlightKind.REVAMP_HERO, highlight?.kind)
        assertEquals("CURRENT:hero:94", highlight?.jumpKey)
    }

    @Test
    fun revampItemOutranksMechanicsAndUi() {
        val highlight = project(
            itemChanges = listOf(PatchItemChange(itemId = 5, itemName = "Rebuilt Blade", type = "rework")),
            system = listOf("New shop UI layout")
        )
        assertEquals(PatchHighlightKind.REVAMP_ITEM, highlight?.kind)
        assertEquals("CURRENT:item:5", highlight?.jumpKey)
    }

    @Test
    fun mechanicsOutranksUiWhenALineMatchesBoth() {
        val highlight = project(
            battlefield = listOf("UI polish lands after the jungle rework"),
            system = listOf("Menus feel snappier")
        )
        assertEquals(PatchHighlightKind.MECHANICS_UPDATE, highlight?.kind)
        assertEquals("CURRENT:battlefield", highlight?.jumpKey)
        assertEquals(listOf("UI polish lands after the jungle rework"), highlight?.bullets)
    }

    @Test
    fun uiWinsWhenNoMechanicsStoryExists() {
        val highlight = project(system = listOf("New shop UI layout"))
        assertEquals(PatchHighlightKind.UI_UPDATE, highlight?.kind)
        assertEquals("CURRENT:system", highlight?.jumpKey)
        assertEquals(listOf("New shop UI layout"), highlight?.bullets)
        assertEquals("", highlight?.headline)
    }

    @Test
    fun wallOfSystemNotesCountsAsHugeMechanicsUpdate() {
        val highlight = project(
            system = listOf("Season rollover", "Ranked reset timing", "Shop tax tweak", "Bot fill rules")
        )
        assertEquals(PatchHighlightKind.MECHANICS_UPDATE, highlight?.kind)
        assertEquals("CURRENT:system", highlight?.jumpKey)
        assertEquals(4, highlight?.stats?.systemLines)
    }

    @Test
    fun uiOnlyVolumeNeverBecomesAMechanicsStory() {
        val highlight = project(
            system = listOf(
                "Shop UI layout pass",
                "Menu navigation polish",
                "HUD scale option",
                "Loading screen art refresh"
            )
        )
        assertEquals(PatchHighlightKind.UI_UPDATE, highlight?.kind)
        assertEquals(4, highlight?.stats?.systemLines)
    }

    @Test
    fun headlineFallbackUsesFirstBulletAndPreviewsTheRest() {
        val highlight = project(highlights = listOf("First story", "Second story", "Third story"))
        assertEquals(PatchHighlightKind.HEADLINE, highlight?.kind)
        assertEquals("First story", highlight?.headline)
        assertEquals(listOf("Second story", "Third story"), highlight?.bullets)
        assertNull(highlight?.jumpKey)
    }

    @Test
    fun noStoryMeansNoFirstCard() {
        assertNull(
            project(
                heroChanges = listOf(PatchHeroChange(heroId = 1, heroName = "Alpha", type = "buff"))
            )
        )
        assertNull(project())
    }

    @Test
    fun statsCountEveryCategoryForTheKpiRow() {
        val highlight = project(
            heroChanges = listOf(
                PatchHeroChange(heroId = 1, heroName = "Alpha", type = "new"),
                PatchHeroChange(heroId = 2, heroName = "Beta", type = "revamp")
            ),
            itemChanges = listOf(
                PatchItemChange(itemId = 10, itemName = "New Item", type = "new"),
                PatchItemChange(itemId = 11, itemName = "Old Item", type = "revamp")
            ),
            battlefield = listOf("Line one", "Line two")
        )
        val stats = highlight?.stats
        assertNotNull(stats)
        assertEquals(1, stats?.newHeroes)
        assertEquals(1, stats?.newItems)
        assertEquals(1, stats?.revampedHeroes)
        assertEquals(1, stats?.revampedItems)
        assertEquals(2, stats?.revampedTotal)
        assertEquals(2, stats?.systemLines)
        assertEquals(4, stats?.entityChanges)
    }

    @Test
    fun keywordDetectorsSeparateMechanicsUiAndBalanceLines() {
        assertTrue(isMechanicsHighlightLine("The jungle rework ships now"))
        assertTrue(isMechanicsHighlightLine("New objective: Void Grub"))
        assertTrue(isMechanicsHighlightLine("Emblem system overhaul"))
        assertFalse(isMechanicsHighlightLine("Roam gold: +5 per assist retained"))

        assertTrue(isUiHighlightLine("Shop UI layout pass"))
        assertTrue(isUiHighlightLine("Quality of life: faster menus"))
        assertTrue(isUiHighlightLine("New HUD scale option"))
        assertFalse(isUiHighlightLine("Damage: 100 -> 120"))
        // "Build" contains the letters "ui" but never a standalone word.
        assertFalse(isUiHighlightLine("Build path shown in shop"))
    }

    @Test
    fun entityHeadlineKeepsCustomChangeTitleAndMetaLine() {
        val notes = PatchNotesFile(
            originalServer = PatchData(
                version = "2.2.23",
                heroChanges = listOf(
                    PatchHeroChange(
                        heroId = 94,
                        heroName = "Popol and Kupa",
                        type = "revamp",
                        title = "Revamp — Ride Kupa",
                        changes = listOf("Ride Kupa", "Kupa scales"),
                        tierChange = "A -> S",
                        isMeta = true
                    )
                )
            )
        )
        val tab = buildPatchTabs(notes).first()
        val highlight = buildPatchNotesUiState(
            notes = notes,
            tab = tab,
            heroesById = emptyMap(),
            itemsById = emptyMap(),
            liveHeroes = emptyList(),
            guides = emptyMap()
        ).highlight
        assertEquals(PatchHighlightKind.REVAMP_HERO, highlight?.kind)
        assertEquals("Revamp — Ride Kupa", highlight?.detailTitle)
        assertEquals(listOf("Ride Kupa", "Kupa scales"), highlight?.bullets)
        assertTrue(highlight?.subline.orEmpty().contains("A → S"))
        assertTrue(highlight?.subline.orEmpty().contains("META"))
    }
}
