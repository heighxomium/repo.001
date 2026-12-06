package com.mlbb.plus.ui.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The media-icon path convention (docs/main/data.md "Media datasets"): the
 * datasets carry only ids, and each model derives its bundled icon path from
 * them. Unpublished ids (0) must stay null-safe so a generation built before
 * scripts/build_image_assets.py ran renders with the tinted-tile fallback.
 */
class MediaIconConventionTest {

    @Test
    fun publishedIdsMapToTheirFamilyDirectory() {
        assertEquals("icons/skills/12670.webp", HeroSkill(skillId = 12670).iconPath)
        assertEquals("icons/spells/20160.webp", AcademySpell(id = 20160).iconPath)
        assertEquals("icons/talents/63020.webp", AcademyTalent(id = 63020).iconPath)
        assertEquals("icons/emblems/20005.webp", AcademyRole(id = 20005).iconPath)
    }

    @Test
    fun unpublishedIdsHaveNoIcon() {
        assertNull(mediaIconPath("skills", 0))
        assertNull(HeroSkill().iconPath)
        assertNull(AcademySpell().iconPath)
        assertNull(AcademyTalent().iconPath)
        assertNull(AcademyRole().iconPath)
    }
}
