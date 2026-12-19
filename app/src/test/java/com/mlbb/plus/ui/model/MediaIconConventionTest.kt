package com.mlbb.plus.ui.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The media-icon path convention (support/docs/main/data.md "Media datasets"): the
 * datasets carry only ids, and each model derives its bundled icon path from
 * them. Unpublished ids (0) must stay null-safe so a generation built before
 * support/scripts/datasets/build_image_assets.py ran renders with the tinted-tile fallback.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MediaIconConventionTest {

    private lateinit var dataSnapshot: GameDataSnapshot

    @Before
    fun loadBundle() {
        dataSnapshot = loadBundledSnapshot(ApplicationProvider.getApplicationContext<Context>())
    }

    @Test
    fun publishedIdsMapToTheirFamilyDirectory() {
        assertEquals("icons/skills/12670.webp", HeroSkill(skillId = 12670).iconPath)
        assertEquals("icons/spells/20160.webp", AcademySpell(id = 20160).iconPath)
        assertEquals("icons/talents/63020.webp", AcademyTalent(id = 63020).iconPath)
        assertEquals("icons/emblems/20005.webp", AcademyRole(id = 20005).iconPath)
        assertEquals("heroes/wallpapers/30.webp", Hero(id = 30, name = "Yi Sun-shin").wallpaperPath)
    }

    @Test
    fun unpublishedIdsHaveNoIcon() {
        assertNull(mediaIconPath("skills", 0))
        assertNull(heroWallpaperPath(0))
        assertNull(heroWallpaperPath(-1))
        assertNull(Hero(id = 0, name = "Unknown").wallpaperPath)
        assertNull(HeroSkill().iconPath)
        assertNull(AcademySpell().iconPath)
        assertNull(AcademyTalent().iconPath)
        assertNull(AcademyRole().iconPath)
        assertNull(AcademyEquipment().iconPath)
    }

    @Test
    fun equipmentIconsUseTheirOwnFamilyDirectoryKeyedByAcademyId() {
        // Equipment rows are keyed by the Academy id space, never the catalogue's:
        // academy 2008 is Corrosion Scythe, catalogue 2008 is Ice Queen Wand. The Academy
        // family directory keeps them apart from items/portraits/{catalogueId}.webp.
        assertEquals("icons/equipment/2008.webp", AcademyEquipment(id = 2008, name = "Corrosion Scythe").iconPath)
        assertEquals("icons/equipment/1511.webp", AcademyEquipment(id = 1511).iconPath)
    }

    @Test
    fun theShippedSkillDatasetWiresMostSkillsToABundledIconPath() {
        // Root cause of "hero skill icons missing": the image producer read `data.id` from
        // /api/heroes (it publishes `hero_id`), so `build_image_assets.py` crashed before
        // downloading anything and no icons/ directory shipped. The dataset itself was
        // already wired — this guards that the wiring stays in place.
        val skills = dataSnapshot.heroes.flatMap { it.skills }
        assertTrue("expected the bundled roster to carry skills", skills.isNotEmpty())

        val wired = skills.filter { it.skillId > 0 }
        assertTrue("expected most skills to carry a skillId", wired.size * 10 >= skills.size * 8)
        assertTrue(
            "every published skillId must derive an icons/skills/ path",
            wired.all { it.iconPath == "icons/skills/${it.skillId}.webp" }
        )
        // Skills without a published id degrade to the tinted tile instead of a broken image.
        assertTrue(skills.filter { it.skillId == 0 }.all { it.iconPath == null })
    }
}
