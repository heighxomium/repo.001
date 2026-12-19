package com.mlbb.plus.ui.screens

import com.mlbb.plus.ui.components.laneAssetName
import com.mlbb.plus.ui.components.normalizeLaneKey
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.HeroSkill
import com.mlbb.plus.ui.model.PatchData
import com.mlbb.plus.ui.model.PatchFocusKind
import com.mlbb.plus.ui.model.PatchFocusOverride
import com.mlbb.plus.ui.model.PatchHeroChange
import com.mlbb.plus.ui.model.PatchItemChange
import com.mlbb.plus.ui.model.PatchNotesFile
import com.mlbb.plus.ui.model.parsePatchFocusOverride
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM unit tests for [PatchNotesFormatting] and [normalizeLaneKey]. */
class PatchNotesFormattingTest {

    @Test
    fun classifyPatchTypeTokenizesCompoundAndUnknownTypes() {
        assertEquals(listOf(PatchToken.BUFF, PatchToken.NERF), classifyPatchType("BUFF+NERF"))
        assertEquals(listOf(PatchToken.ADJUST, PatchToken.FIX), classifyPatchType("adjust / fix"))
        assertEquals(listOf(PatchToken.VISUAL, PatchToken.NERF), classifyPatchType("visual, nerf, visual"))
        assertEquals(listOf(PatchToken.REVAMP), classifyPatchType("Rework"))
        assertEquals(listOf(PatchToken.CHANGE), classifyPatchType(""))
        assertEquals(listOf(PatchToken.CHANGE), classifyPatchType("mystery"))
    }

    @Test
    fun normalizeLaneKeyReconcilesOverlayAndCatalogSpellings() {
        assertEquals("EXP", normalizeLaneKey("EXP Lane"))
        assertEquals("EXP", normalizeLaneKey("EXP"))
        assertEquals("JG", normalizeLaneKey("Jungle"))
        assertEquals("JG", normalizeLaneKey("JGL"))
        assertEquals("MID", normalizeLaneKey("Mid Lane"))
        assertEquals("GOLD", normalizeLaneKey("Gold Lane"))
        assertEquals("ROAM", normalizeLaneKey("Roam"))
        assertNull(normalizeLaneKey(""))
        assertNull(normalizeLaneKey("Unknown"))
        assertEquals("jungle", laneAssetName("Jungle"))
    }

    @Test
    fun resolveAffectedSkillsHandlesNameMatchSlotFallbackExplicitIdsAndMissingIcons() {
        val popol = Hero(
            id = 94,
            name = "Popol and Kupa",
            skills = listOf(
                HeroSkill(name = "We Are Friends", type = "Passive", skillId = 9450),
                HeroSkill(name = "Popol's Surprise", type = "Skill 3", skillId = 9430),
                HeroSkill(name = "We Are Angry!", type = "Ultimate", skillId = 9440)
            )
        )
        // Label claims "Ultimate", real skill name matches Skill 3 (9430).
        val popolChange = PatchHeroChange(
            heroId = 94,
            heroName = "Popol and Kupa",
            skillsAffected = listOf("Ultimate: Popol's Surprise")
        )
        val popolResolved = resolveAffectedSkills(popolChange, popol)
        assertEquals("S3", popolResolved.single().slotLabel)
        assertEquals("icons/skills/9430.webp", popolResolved.single().iconPath)

        // Explicit additive skillIds take precedence over text labels.
        val explicit = resolveAffectedSkills(
            popolChange.copy(skillIds = listOf(9450)),
            popol
        )
        assertEquals("P", explicit.single().slotLabel)
        assertEquals("icons/skills/9450.webp", explicit.single().iconPath)

        // Unpublished skillId (0) keeps slot pill without guessing a broken icon path.
        val lunox = Hero(
            id = 68,
            name = "Lunox",
            skills = listOf(HeroSkill(name = "Starlight Pulse", type = "Skill 1", skillId = 0))
        )
        val lunoxResolved = resolveAffectedSkills(
            PatchHeroChange(heroId = 68, heroName = "Lunox", skillsAffected = listOf("Skill 1")),
            lunox
        )
        assertEquals("S1", lunoxResolved.single().slotLabel)
        assertNull(lunoxResolved.single().iconPath)

        // Ambiguous slot with no matching name omits icon instead of guessing.
        val ambiguous = Hero(
            id = 1,
            name = "Dual",
            skills = listOf(
                HeroSkill(name = "Form A", type = "Skill 1", skillId = 11),
                HeroSkill(name = "Form B", type = "Skill 1", skillId = 12)
            )
        )
        assertNull(
            resolveAffectedSkills(
                PatchHeroChange(heroId = 1, heroName = "Dual", skillsAffected = listOf("Skill 1")),
                ambiguous
            ).single().iconPath
        )
    }

    @Test
    fun buildPatchTabsAndFormattingStayDataDriven() {
        val single = PatchNotesFile(originalServer = PatchData(version = "2.2.23"))
        assertEquals(listOf("current"), buildPatchTabs(single).map { it.id })

        val multi = PatchNotesFile(
            originalServer = PatchData(version = "2.2.23"),
            advancedServer = PatchData(version = "2.2.32", summary = "Test"),
            nov01OriginalEvent = listOf("Event note")
        )
        assertEquals(listOf("current", "advanced", "nov01"), buildPatchTabs(multi).map { it.id })
        assertTrue(buildPatchTabs(multi).last().isEventOnly)
        assertEquals("Nov 11", formatShortPatchDate("2026-11-11"))
        assertEquals("fixture date", formatShortPatchDate("fixture date"))
        assertEquals("A → S", normalizeTierArrow("A -> S"))
        assertEquals(1, findDeltaRanges("Cooldown: 10s -> 8s").size)
    }

    @Test
    fun uiStateBuildsDynamicFilterBucketsAndQuickJumpGroups() {
        val heroA = Hero(id = 1, name = "Alpha", lane = "EXP Lane")
        val heroB = Hero(id = 2, name = "Beta", lane = "Mid Lane")
        val notes = PatchNotesFile(
            originalServer = PatchData(
                version = "2.2.23",
                heroChanges = listOf(
                    PatchHeroChange(heroId = 1, heroName = "Alpha", type = "BUFF+NERF"),
                    PatchHeroChange(heroId = 2, heroName = "Beta", type = "REVAMP")
                )
            )
        )
        val tab = buildPatchTabs(notes).first()
        val state = buildPatchNotesUiState(
            notes = notes,
            tab = tab,
            heroesById = mapOf(1 to heroA, 2 to heroB),
            itemsById = emptyMap(),
            liveHeroes = emptyList(),
            guides = emptyMap()
        )
        assertEquals(
            mapOf("ALL" to 2, "REVAMP" to 1, "BUFF" to 1, "NERF" to 1),
            state.filterBuckets.associate { it.id to it.count }
        )
        assertEquals(listOf("hero_REVAMP", "hero_BUFF"), state.quickJumpGroups.map { it.id })
        assertEquals("EXP", state.heroCards.first().laneKey)
    }

    private fun focusHeroCard(heroId: Int, vararg tokens: PatchToken, isMeta: Boolean = false): PatchHeroCardModel {
        val tokenList = tokens.toList().ifEmpty { listOf(PatchToken.CHANGE) }
        return PatchHeroCardModel(
            key = "hero:$heroId",
            change = PatchHeroChange(heroId = heroId, heroName = "Hero $heroId", isMeta = isMeta),
            hero = null,
            laneKey = null,
            tokens = tokenList,
            primaryToken = tokenList.first(),
            secondaryToken = tokenList.getOrNull(1),
            typeLabel = tokenList.first().label,
            metaLine = "",
            resolvedSkills = emptyList()
        )
    }

    private fun focusItemCard(itemId: Int, vararg tokens: PatchToken): PatchItemCardModel {
        val tokenList = tokens.toList().ifEmpty { listOf(PatchToken.CHANGE) }
        return PatchItemCardModel(
            key = "item:$itemId",
            change = PatchItemChange(itemId = itemId, itemName = "Item $itemId"),
            item = null,
            tokens = tokenList,
            primaryToken = tokenList.first(),
            secondaryToken = tokenList.getOrNull(1),
            typeLabel = tokenList.first().label
        )
    }

    @Test
    fun selectPatchFocusFollowsNewsPriorityAcrossHeroesAndItems() {
        val revamp = focusHeroCard(94, PatchToken.REVAMP)
        val newItem = focusItemCard(7001, PatchToken.NEW)
        val removed = focusHeroCard(5, PatchToken.REMOVED)
        val metaBuff = focusHeroCard(68, PatchToken.BUFF, isMeta = true)
        val plainAdjust = focusHeroCard(9, PatchToken.ADJUST)

        // A new item release outranks a hero revamp: selection is generic across entity kinds.
        assertEquals("item:7001", selectPatchFocus(listOf(revamp), listOf(newItem))?.key)
        // Revamp outranks removal, and removal outranks a meta buff.
        assertEquals("hero:94", selectPatchFocus(listOf(revamp, removed), emptyList())?.key)
        assertEquals("hero:5", selectPatchFocus(listOf(removed, metaBuff), emptyList())?.key)
        // Meta buff outranks a plain adjustment; a non-meta buff does not.
        assertEquals("hero:68", selectPatchFocus(listOf(metaBuff, plainAdjust), emptyList())?.key)
        assertEquals("hero:9", selectPatchFocus(listOf(plainAdjust, focusHeroCard(68, PatchToken.BUFF)), emptyList())?.key)
        // Ties keep catalogue order, and empty input has no focus.
        assertEquals("hero:94", selectPatchFocus(listOf(revamp, focusHeroCard(95, PatchToken.REVAMP)), emptyList())?.key)
        assertNull(selectPatchFocus(emptyList(), emptyList()))
    }

    @Test
    fun resolvePatchFocusHonorsValidOverrideAndFallsBackWhenUnknown() {
        val revamp = focusHeroCard(94, PatchToken.REVAMP)
        val newHero = focusHeroCard(200, PatchToken.NEW)
        val heroes = listOf(revamp, newHero)
        val items = listOf(focusItemCard(7001, PatchToken.ADJUST))

        // A valid pin wins even over a higher-priority automatic candidate.
        assertEquals("hero:94", resolvePatchFocus(PatchFocusOverride(PatchFocusKind.HERO, 94), heroes, items)?.key)
        assertEquals("item:7001", resolvePatchFocus(PatchFocusOverride(PatchFocusKind.ITEM, 7001), heroes, items)?.key)
        // Unknown ids and a null override fall back to the automatic pick.
        assertEquals("hero:200", resolvePatchFocus(PatchFocusOverride(PatchFocusKind.HERO, 999), heroes, items)?.key)
        assertEquals("hero:200", resolvePatchFocus(null, heroes, items)?.key)
    }

    @Test
    fun parsePatchFocusOverrideDegradesInvalidInputToAutomatic() {
        assertEquals(PatchFocusOverride(PatchFocusKind.HERO, 94), parsePatchFocusOverride("hero", 94))
        assertEquals(PatchFocusOverride(PatchFocusKind.ITEM, 7001), parsePatchFocusOverride(" Item ", 7001))
        assertNull(parsePatchFocusOverride("skin", 94))
        assertNull(parsePatchFocusOverride("", 94))
        assertNull(parsePatchFocusOverride("hero", 0))
        assertNull(parsePatchFocusOverride("hero", -1))
    }

    @Test
    fun patchChangeCountsCountsEachCardOncePerDistinctToken() {
        val heroes = listOf(
            focusHeroCard(1, PatchToken.BUFF, PatchToken.NERF),
            focusHeroCard(2, PatchToken.BUFF, PatchToken.BUFF),
            focusHeroCard(3)
        )
        val items = listOf(focusItemCard(7001, PatchToken.NEW), focusItemCard(7002, PatchToken.ADJUST))
        assertEquals(
            mapOf(
                PatchToken.BUFF to 2,
                PatchToken.NERF to 1,
                PatchToken.CHANGE to 1,
                PatchToken.NEW to 1,
                PatchToken.ADJUST to 1
            ),
            patchChangeCounts(heroes, items)
        )
        assertEquals(emptyMap<PatchToken, Int>(), patchChangeCounts(emptyList(), emptyList()))
    }
}
