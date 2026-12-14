package com.mlbb.plus.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.mlbb.plus.ui.model.access.DatasetRuntime
import com.mlbb.plus.ui.model.access.awaitApprovalDecision
import com.mlbb.plus.ui.viewmodel.AppViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Auto-launch the floating guide from the background when the device boots.
 *
 * Only starts the overlay when the player enabled "Auto start from background" in Settings
 * and the "Display over other apps" permission is granted — otherwise Android would kill
 * MLBB Plus (and its overlay) shortly after a reboot, and silently restarting without the
 * permission would just crash.
 *
 * Access is a fourth condition (contract §8.3): the widget renders dataset-derived guides, so a
 * boot-start must not run while the session is signed out, denied or unverified. The identity and
 * token survive a reboot in Keystore-backed storage, but the *approval* does not: it is verified
 * against the server again, and the service repeats the check itself when it starts.
 *
 * That re-verification is asynchronous, which is why this receiver no longer asks once and gives
 * up (P2.01). A cold process always answers "not approved yet", so a single check meant the
 * setting silently did nothing after a reboot. When the answer is still pending it now holds the
 * broadcast open (`goAsync`) for a bounded [awaitApprovalDecision] and starts the overlay only if
 * that answer is a fresh approval.
 */
class WidgetBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return

        val prefs = context.getSharedPreferences(AppViewModel.PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(AppViewModel.KEY_AUTO_START_FROM_BACKGROUND, false)) return
        if (!Settings.canDrawOverlays(context)) return

        val runtime = DatasetRuntime.get(context.applicationContext)
        val role = prefs.getString(AppViewModel.KEY_LAST_ROLE, "Roam") ?: "Roam"
        val roleType = prefs.getString(AppViewModel.KEY_LAST_ROLE_TYPE, "") ?: ""
        if (runtime.isApprovedNow()) {
            startOverlay(context, role, roleType)
            return
        }

        // Still checking: a reboot's first state is CHECKING while the saved session's approval is
        // re-verified. Hold the broadcast open for the answer instead of guessing "no".
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                if (awaitApprovalDecision(runtime.uiAccess)) {
                    startOverlay(context, role, roleType)
                }
            } finally {
                // Always release the broadcast: an abandoned PendingResult is a leak the platform
                // reports as an ANR, and the launch decision is already made either way.
                pending.finish()
            }
        }
    }

    private fun startOverlay(context: Context, role: String, roleType: String) {
        context.startForegroundService(
            Intent(context, WidgetOverlayService::class.java).apply {
                putExtra(WidgetOverlayService.EXTRA_ROLE, role)
                putExtra(WidgetOverlayService.EXTRA_ROLE_TYPE, roleType)
            }
        )
    }
}
