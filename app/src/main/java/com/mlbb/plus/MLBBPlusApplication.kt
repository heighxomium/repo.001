package com.mlbb.plus

import android.app.Application

/** Installs local diagnostics before any Activity or Service starts. */
class MLBBPlusApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLogger.initialize(this)
    }
}
