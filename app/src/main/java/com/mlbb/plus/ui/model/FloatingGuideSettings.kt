package com.mlbb.plus.ui.model

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import androidx.core.content.edit

/** Display modes for the floating widget. */
enum class WidgetDisplayMode {
    FULL, SIMPLIFIED, MINI
}

/**
 * Persisted preference for what the floating widget shows when the player opens it.
 *
 * Follows the same pattern as [VoiceGuideSettings]: a single SharedPreferences file,
 * plus a [revision] snapshot counter so a running overlay picks up changes immediately
 * instead of waiting for the next launch.
 */
object FloatingGuideSettings {

    private const val PREFS_NAME = "mlbb_plus_widget"
    private const val KEY_MODE = "widget_display_mode"

    /** Default mode: everything shown. */
    fun defaultMode(): WidgetDisplayMode = WidgetDisplayMode.FULL

    fun mode(context: Context): WidgetDisplayMode {
        return prefs(context)
            .getString(KEY_MODE, null)
            ?.let { mode ->
                try {
                    WidgetDisplayMode.valueOf(mode)
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
            ?: defaultMode()
    }

    fun setMode(context: Context, mode: WidgetDisplayMode) {
        prefs(context).edit { putString(KEY_MODE, mode.name) }
        bump()
    }

    private val revisionState = mutableIntStateOf(0)

    /** Snapshot-observable counter of user-driven mode changes. */
    val revision: Int
        get() = revisionState.intValue

    private fun bump() {
        revisionState.intValue++
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
