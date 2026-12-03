package com.mlbb.plus.ui

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * app/src/test/java/com/mlbb/plus/ui/FloatingGuideSettingsTest.kt
 *
 * The one preference the feature owns: its default (mini), its round-trip, what an unknown value
 * does, and the revision counter that lets an already-running overlay follow the setting. Robolectric
 * supplies real [Context.getSharedPreferences], so the persistence path under test is the
 * production one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FloatingGuideSettingsTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    @Test
    fun untouchedInstallGetsMini() {
        // Mini is the default because it is the one mode that reads without being opened: the lane
        // cooldowns keep counting while the widget is folded back to the bubble. A stored choice
        // still wins (see everyModeRoundTripsThroughPreferences), so this only ever changes what a
        // fresh install sees.
        assertEquals(FloatingGuideSettings.DEFAULT_MODE, FloatingGuideSettings.MODE_MINI)
        assertEquals(FloatingGuideSettings.MODE_MINI, FloatingGuideSettings.widgetDisplayMode(app))
    }

    @Test
    fun everyModeRoundTripsThroughPreferences() {
        FloatingGuideSettings.MODES.forEach { mode ->
            FloatingGuideSettings.setWidgetDisplayMode(app, mode)
            assertEquals(mode, FloatingGuideSettings.widgetDisplayMode(app))
        }
    }

    @Test
    fun modesAreThreeDistinctLowercaseKeys() {
        val modes = FloatingGuideSettings.MODES
        assertEquals(3, modes.size)
        assertEquals(modes.distinct(), modes)
        assertTrue(modes.all { it.isNotBlank() && it == it.lowercase() })
        modes.forEach { assertTrue(FloatingGuideSettings.isSupportedMode(it)) }
    }

    @Test
    fun switchingIsTheLastWriteWins() {
        // The three-mode row writes on every tap, with no confirm step: the newest write is
        // what the overlay must render, whatever came before it.
        FloatingGuideSettings.setWidgetDisplayMode(app, FloatingGuideSettings.MODE_FULL)
        FloatingGuideSettings.setWidgetDisplayMode(app, FloatingGuideSettings.MODE_MINI)
        FloatingGuideSettings.setWidgetDisplayMode(app, FloatingGuideSettings.MODE_SIMPLIFIED)
        assertEquals(FloatingGuideSettings.MODE_SIMPLIFIED, FloatingGuideSettings.widgetDisplayMode(app))
    }

    @Test
    fun unknownModeIsNeverStored() {
        FloatingGuideSettings.setWidgetDisplayMode(app, FloatingGuideSettings.MODE_MINI)
        // A value from another build (or a typo): rejected outright, so the widget can never be
        // told to render a layout it does not have.
        FloatingGuideSettings.setWidgetDisplayMode(app, "compact")
        assertEquals(FloatingGuideSettings.MODE_MINI, FloatingGuideSettings.widgetDisplayMode(app))
        assertFalse(FloatingGuideSettings.isSupportedMode("compact"))
        assertFalse(FloatingGuideSettings.isSupportedMode(""))
    }

    @Test
    fun aStoredValueThisBuildDoesNotKnowFallsBackToTheDefault() {
        // Written straight to the file, the way a newer app version could leave it behind.
        app.getSharedPreferences("mlbb_plus_floating_guide", Context.MODE_PRIVATE)
            .edit()
            .putString("widget_display_mode", "spell-cluster-v0")
            .apply()
        // Asserted against DEFAULT_MODE, not against a mode name: this is the same fallback an
        // untouched install uses, and hardcoding "full" here is what made the 2026-12-02 flip to
        // mini read as a broken widget rather than a moved default.
        assertEquals(FloatingGuideSettings.DEFAULT_MODE, FloatingGuideSettings.widgetDisplayMode(app))
        assertEquals(FloatingGuideSettings.MODE_MINI, FloatingGuideSettings.widgetDisplayMode(app))
    }

    @Test
    fun revisionWakesObserversOnUserWritesOnly() {
        val before = FloatingGuideSettings.revision
        FloatingGuideSettings.setWidgetDisplayMode(app, FloatingGuideSettings.MODE_SIMPLIFIED)
        val afterMode = FloatingGuideSettings.revision
        assertTrue("a mode change must wake the running overlay", afterMode > before)

        // A rejected write changes nothing, so it must not recompose the overlay either.
        FloatingGuideSettings.setWidgetDisplayMode(app, "no-such-mode")
        assertEquals(afterMode, FloatingGuideSettings.revision)
        assertEquals(FloatingGuideSettings.MODE_SIMPLIFIED, FloatingGuideSettings.widgetDisplayMode(app))
    }
}
