package com.mlbb.plus.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableIntStateOf
import androidx.core.content.edit

/**
 * How much the floating guide shows, in one preference. Sits beside
 * [com.mlbb.plus.tts.VoiceGuideSettings] on the same plain [SharedPreferences]
 * mechanism the rest of the app uses (no DataStore, no DI), so the choice survives a
 * process death and a device restart and the overlay comes back in the same shape.
 *
 * The three modes (labels and copy live in res/values/strings.xml):
 *
 *  - [MODE_FULL]: the whole guide — header card, the −/+ that folds Row 2,
 *    the step description with the clock corrections, and the collapsed enemy spell tracker.
 *  - [MODE_SIMPLIFIED]: the header card alone. No −/+ button and no Row 2, so the card is
 *    one row tall; the spell tracker and the Voice Guide On / Off control stay.
 *  - [MODE_MINI] (default): no card at all — five circular lane buttons and a small return control.
 *    The game clock starts on its own, so enemy spell cooldowns keep counting down even
 *    while the widget is collapsed back to the bubble.
 *
 * Only [widgetDisplayMode] is read by the overlay; everything else about the widget is
 * unchanged by this setting.
 */
object FloatingGuideSettings {

    /** Header card + guide row + spell tracker + voice control. */
    const val MODE_FULL = "full"

    /** Header card only: −/+ and Row 2 are gone, the spell tracker stays collapsed. */
    const val MODE_SIMPLIFIED = "simplified"

    /** Five lane buttons + a return-to-bubble control; the timer runs in the background. */
    const val MODE_MINI = "mini"

    /**
     * What an untouched install shows: mini.
     *
     * Mini is the default because it is the only mode that is useful with no setup — the lane
     * cooldowns keep counting while the widget is folded back to the bubble, so a player who never
     * opens Settings still gets the readout instead of a card they have to widen. Full and
     * simplified remain one selection away, and a stored choice always wins over this default, so
     * nobody's existing setting is touched by the change.
     */
    const val DEFAULT_MODE = MODE_MINI

    /** The selectable modes, in the order Settings lists them. */
    val MODES: List<String> = listOf(MODE_FULL, MODE_SIMPLIFIED, MODE_MINI)

    private const val PREFS_NAME = "mlbb_plus_floating_guide"
    private const val KEY_DISPLAY_MODE = "widget_display_mode"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Bumped on every user-facing write. The Settings screen and the overlay widget both read
     * [revision] during composition, so flipping the mode reaches an already-running overlay
     * immediately instead of at the next launch — the same mechanism
     * [com.mlbb.plus.tts.VoiceGuideSettings.revision] uses for the voice preferences.
     */
    private val revisionState = mutableIntStateOf(0)

    /** Snapshot-observable counter of user-driven setting changes. */
    val revision: Int
        get() = revisionState.intValue

    private fun bump() {
        revisionState.intValue++
    }

    /** True for the three modes Settings offers; anything else is rejected. */
    fun isSupportedMode(mode: String): Boolean = mode in MODES

    /**
     * The current [MODE_FULL] / [MODE_SIMPLIFIED] / [MODE_MINI] choice. A value written by an
     * older or newer build that this one does not know falls back to [DEFAULT_MODE], so the
     * overlay always renders a real layout instead of nothing.
     */
    fun widgetDisplayMode(context: Context): String =
        prefs(context).getString(KEY_DISPLAY_MODE, DEFAULT_MODE)
            ?.takeIf { it in MODES }
            ?: DEFAULT_MODE

    /**
     * Stores the mode and wakes every observer of [revision]. An unsupported [mode] is ignored:
     * the stored value and the revision both stay as they were, so a bad call can never blank
     * the overlay.
     */
    fun setWidgetDisplayMode(context: Context, mode: String) {
        if (!isSupportedMode(mode)) return
        prefs(context).edit { putString(KEY_DISPLAY_MODE, mode) }
        bump()
    }
}
