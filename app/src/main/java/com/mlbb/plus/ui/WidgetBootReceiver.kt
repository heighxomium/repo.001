package com.mlbb.plus.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.mlbb.plus.AppLogger
import com.mlbb.plus.ui.viewmodel.AppViewModel

/**
 * Auto-launch the floating guide from the background when the device boots.
 *
 * Only starts the overlay when the player enabled "Auto start from background" in Settings
 * and the "Display over other apps" permission is granted — otherwise Android would kill
 * MLBB Plus (and its overlay) shortly after a reboot, and silently restarting without the
 * permission would just crash.
 */
class WidgetBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return

        val prefs = context.getSharedPreferences(AppViewModel.PREFS_NAME, Context.MODE_PRIVATE)
        val optedIn = prefs.getBoolean(AppViewModel.KEY_AUTO_START_FROM_BACKGROUND, false)
        if (!LaunchPolicy.shouldStartOnBoot(optedIn, Settings.canDrawOverlays(context))) return

        val role = prefs.getString(AppViewModel.KEY_LAST_ROLE, "Roam") ?: "Roam"
        val roleType = prefs.getString(AppViewModel.KEY_LAST_ROLE_TYPE, "") ?: ""
        // Android can refuse a background foreground-service start even after the checks above
        // (ForegroundServiceStartNotAllowedException). A refused boot start must not crash the process;
        // the player simply opens the app to start the guide again.
        try {
            context.startForegroundService(
                Intent(context, WidgetOverlayService::class.java).apply {
                    putExtra(WidgetOverlayService.EXTRA_ROLE, role)
                    putExtra(WidgetOverlayService.EXTRA_ROLE_TYPE, roleType)
                }
            )
        } catch (e: RuntimeException) {
            AppLogger.log("Boot auto-start was refused: ${e.javaClass.simpleName}: ${e.message}")
        }
    }
}
