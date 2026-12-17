package com.mlbb.plus.ui

import androidx.compose.ui.graphics.Color
import com.mlbb.plus.ui.components.roleColor
import com.mlbb.plus.ui.model.GuideLoader
import com.mlbb.plus.ui.model.HeroTier
import com.mlbb.plus.ui.model.TierBand
import com.mlbb.plus.ui.widgets.guideAssetFor
import com.mlbb.plus.ui.widgets.laneShortLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.util.Locale

/**
 * Guards locale-independent identifier, asset-path, and lookup normalization under a Turkish
 * default locale (where bare `lowercase()`/`uppercase()` maps `I` -> `ı` and `i` -> `İ`).
 */
class LocaleSafetyTest {

    private fun withTurkishLocale(block: () -> Unit) {
        val previous = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))
        try {
            block()
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun roleAndGuideKeysIgnoreTurkishDefaultLocale() = withTurkishLocale {
        assertEquals("mid_guide.json", GuideLoader.assetNameFor("MID"))
        assertEquals("initiator_guide.json", GuideLoader.assetNameFor("INITIATOR"))
        assertEquals("initiator_guide.json", guideAssetFor("INITIATOR"))
        assertEquals("MID", laneShortLabel("mid"))
        assertEquals("INIT", laneShortLabel("initiator"))
        assertEquals(roleColor("fighter"), roleColor("FIGHTER"))
        assertEquals(roleColor("assassin"), roleColor("ASSASSIN"))
        assertNotEquals(Color.Unspecified, roleColor("FIGHTER"))
    }

    @Test
    fun tierNormalizationIgnoresTurkishDefaultLocale() = withTurkishLocale {
        assertEquals("I", HeroTier.parse("i").sourceLabel)
        assertEquals(TierBand.S_PLUS, HeroTier.parse("s+").band)
        assertEquals("S+", HeroTier.parse("s+").sourceLabel)
    }
}
