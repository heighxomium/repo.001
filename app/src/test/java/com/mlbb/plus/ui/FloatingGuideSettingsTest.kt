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
 * The one preference the feature owns: its default, its round-trip, what an unknown value does,
 * and the revision counter that lets an already-running overlay follow the setting. Robolectric
 * supplies real [Context.getSharedPreferences], so the persistence path under test is the
 * production one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FloatingGuideSettingsTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    @Test
    fun untouchedInstallGetsTheFullWidget() {
        assertEquals(FloatingGuideSettings.DEFAULT_MODE, FloatingGuideSettings.MODE_FULL)
        assertEquals(FloatingGuideSettings.MODE_FULL, FloatingGuideSettings.widgetDisplayMode(app))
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
        assertEquals(FloatingGuideSettings.MODE_FULL, FloatingGuideSettings.widgetDisplayMode(app))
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
