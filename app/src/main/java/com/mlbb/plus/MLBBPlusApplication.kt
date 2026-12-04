package com.mlbb.plus

import android.app.Application
import android.util.Log

/** Installs local diagnostics before any Activity or Service starts. */
class MLBBPlusApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Diagnostics must never stop the app from opening. If they cannot be set up, the app runs
        // without its own run log, and the platform's normal crash handling still applies.
        try {
            AppLogger.initialize(this)
        } catch (e: Exception) {
            Log.e(TAG, "Diagnostics could not start; running without the app log", e)
        }
    }

    private companion object {
        const val TAG = "MLBBPlus"
    }
}
