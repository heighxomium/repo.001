package com.mlbb.plus.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableIntStateOf
import androidx.core.content.edit

/**
 * The player's choice about automatic game-data updates.
 *
 * The same plain [SharedPreferences] mechanism the voice and floating-guide settings
 * use: no DataStore, no dependency injection, and the choice survives a process death
 * and a device restart.
 */
object GameDataUpdateSettings {

    private const val PREFS_NAME = "mlbb_plus_game_data"
    private const val KEY_AUTO_UPDATE = "auto_update"

    /**
     * Automatic updates are on for a fresh install.
     *
     * A check only reads the published file list, and only the files that actually
     * changed are downloaded, so the cost is one small request every few hours. The
     * bundled catalogue stays the fallback either way, so a failed check changes
     * nothing.
     */
    const val DEFAULT_AUTO_UPDATE = true

    /**
     * Bumped on every write. The Settings screen reads [revision] during composition,
     * so the switch and the status card follow the stored value immediately.
     */
    private val revisionState = mutableIntStateOf(0)

    /** Snapshot-observable counter of the setting changes. */
    val revision: Int
        get() = revisionState.intValue

    private fun bump() {
        revisionState.intValue++
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** True when the app checks for game-data updates on its own. */
    fun autoUpdateEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_UPDATE, DEFAULT_AUTO_UPDATE)

    /** Stores the choice and wakes every observer of [revision]. */
    fun setAutoUpdateEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit { putBoolean(KEY_AUTO_UPDATE, enabled) }
        bump()
    }
}
