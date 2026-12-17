package com.mlbb.plus.ui.screens

import com.mlbb.plus.ui.components.laneAssetName
import com.mlbb.plus.ui.components.normalizeLaneKey
import com.mlbb.plus.ui.model.Hero
import com.mlbb.plus.ui.model.HeroSkill
import com.mlbb.plus.ui.model.PatchData
import com.mlbb.plus.ui.model.PatchHeroChange
import com.mlbb.plus.ui.model.PatchNotesFile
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
}
