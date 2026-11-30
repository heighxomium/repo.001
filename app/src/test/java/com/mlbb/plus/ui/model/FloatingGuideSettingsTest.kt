package com.mlbb.plus.ui.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Persists the widget display mode and exposes a live revision counter. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FloatingGuideSettingsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun default_mode_is_full() {
        assertEquals(WidgetDisplayMode.FULL, FloatingGuideSettings.mode(context))
    }

    @Test
    fun set_and_get_mode_cycles_all_three() {
        FloatingGuideSettings.setMode(context, WidgetDisplayMode.MINI)
        assertEquals(WidgetDisplayMode.MINI, FloatingGuideSettings.mode(context))

        FloatingGuideSettings.setMode(context, WidgetDisplayMode.SIMPLIFIED)
        assertEquals(WidgetDisplayMode.SIMPLIFIED, FloatingGuideSettings.mode(context))

        FloatingGuideSettings.setMode(context, WidgetDisplayMode.FULL)
        assertEquals(WidgetDisplayMode.FULL, FloatingGuideSettings.mode(context))
    }

    @Test
    fun revision_bumps_on_mode_change() {
        val before = FloatingGuideSettings.revision
        FloatingGuideSettings.setMode(context, WidgetDisplayMode.MINI)
        assertEquals(before + 1, FloatingGuideSettings.revision)
    }
}
