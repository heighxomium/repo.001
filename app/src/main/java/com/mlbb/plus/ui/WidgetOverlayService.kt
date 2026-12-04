package com.mlbb.plus.ui

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.mlbb.plus.AppLogger
import com.mlbb.plus.R
import com.mlbb.plus.ui.model.GameData
import com.mlbb.plus.ui.model.RoleTypes
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import com.mlbb.plus.ui.widgets.FloatingGuide
import com.mlbb.plus.ui.widgets.JetOverlay

/**
 * Foreground service that hosts the floating guide overlay.
 *
 * Lifecycle: onCreate starts foreground immediately (required on API 31+ for a
 * service started from the background). onStartCommand (re)targets the role and
 * shows the overlay. onDestroy hides the overlay and removes the notification.
 */
class WidgetOverlayService : Service() {

    private var overlayInitialized = false

    override fun onCreate() {
        super.onCreate()
        // Foreground first. A service started from the background has about five seconds to call
        // startForeground, and the notification needs no game data, so nothing slow runs before it.
        createChannel()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(currentRole, currentRoleType),
            // SPECIAL_USE only exists on API 34+; passing it on 29-33 is invalid.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
        )
        // The service can start without MainActivity, so it loads the catalogue too. This is a no-op
        // when MainActivity has already loaded it.
        GameData.load(this)
        if (currentRoleType !in RoleTypes.typesFor(currentRole)) {
            updateRole(currentRole, RoleTypes.defaultTypeFor(currentRole))
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        // Without the permission the overlay cannot be drawn. Staying up would leave a notification
        // that says the guide is running while nothing is on screen, so the service stops instead.
        if (!LaunchPolicy.shouldShowOverlay(Settings.canDrawOverlays(this))) {
            AppLogger.log("Overlay start refused: the \"Display over other apps\" permission is missing")
            stopSelf()
            return START_NOT_STICKY
        }

        // The intent is null when the system restarts a START_STICKY service: fall back to the last known role.
        val requestedRole = intent?.getStringExtra(EXTRA_ROLE) ?: currentRole
        val role = requestedRole.takeIf { it in RoleTypes.roles } ?: "Roam"
        val requestedType = intent?.getStringExtra(EXTRA_ROLE_TYPE) ?: currentRoleType
        val validTypes = RoleTypes.typesFor(role)
        val roleType = requestedType.takeIf { it in validTypes }
            ?: RoleTypes.defaultTypeFor(role)
        updateRole(role, roleType)
        markRunning(true)

        getSystemService(NotificationManager::class.java)
            ?.notify(NOTIFICATION_ID, buildNotification(role, roleType))

        if (!overlayInitialized) {
            JetOverlay.initialize(application) {
                overlayContent {
                    MLBBPlusTheme {
                        FloatingGuide(
                            role = currentRole,
                            roleType = currentRoleType,
                            onBack = { stopSelf() }
                        )
                    }
                }
            }
            overlayInitialized = true
        }
        JetOverlay.show()
        return START_STICKY
    }

    override fun onDestroy() {
        markRunning(false)
        JetOverlay.hide()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * Rotation: the bubble/guide switch reads [JetOverlay.isLandscape], and the bubble position
     * is re-clamped so it stays on screen. A service receives this callback without a manifest
     * configChanges entry, which is why the handler lives here.
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        JetOverlay.onConfigurationChanged(newConfig)
    }

    private fun buildNotification(role: String, roleType: String): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, WidgetOverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_running_title))
            .setContentText(getString(R.string.notif_text_idle, roleType, role))
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.notif_action_stop), stopIntent)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    companion object {
        const val EXTRA_ROLE = "ROLE"
        const val EXTRA_ROLE_TYPE = "ROLE_TYPE"
        const val ACTION_STOP = "com.mlbb.plus.STOP_OVERLAY"

        var isRunning by mutableStateOf(false)
            internal set

        var currentRole by mutableStateOf("Roam")
            internal set
        var currentRoleType by mutableStateOf("")
            internal set

        // Explicit mutation helpers: the public surface stays read-only.
        internal fun updateRole(role: String, roleType: String) {
            currentRole = role
            currentRoleType = roleType
        }
        internal fun markRunning(value: Boolean) {
            isRunning = value
        }

        private const val CHANNEL_ID = "mlbb_plus"

        /** Single foreground notification id, shared by every notify() call. */
        private const val NOTIFICATION_ID = 1
    }
}
