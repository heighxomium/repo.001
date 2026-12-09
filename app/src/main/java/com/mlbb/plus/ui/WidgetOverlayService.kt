package com.mlbb.plus.ui

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.res.Configuration
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.mlbb.plus.R
import com.mlbb.plus.ui.model.GameDataRepositories
import com.mlbb.plus.ui.model.GameDataSnapshot
import com.mlbb.plus.ui.model.RoleTypes
import com.mlbb.plus.ui.theme.MLBBPlusTheme
import com.mlbb.plus.ui.widgets.JetOverlay
import com.mlbb.plus.ui.widgets.FloatingGuide

/**
 * Foreground service that hosts the floating guide overlay.
 *
 * Lifecycle: onCreate starts foreground immediately (required on API 31+ for a
 * service started from the background). onStartCommand (re)targets the role and
 * shows the overlay. onDestroy hides the overlay and removes the notification.
 */
class WidgetOverlayService : Service() {

    private var overlayInitialized = false
    private lateinit var dataSnapshot: GameDataSnapshot

    override fun onCreate() {
        super.onCreate()
        // Same launch gate as MainActivity: the overlay is the app's whole point, so a
        // tampered copy must not get it either. Crashing the process is the refusal.
        com.mlbb.plus.security.IntegrityGuard.blockingReason(this)?.let { reason ->
            stopSelf()
            throw IllegalStateException(reason)
        }
        createChannel()
        // Enter foreground before loading/indexing assets: service startup must not wait on data IO.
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

        // Service can start without MainActivity; load through the shared repository and
        // retain one consistent guide snapshot for role/type validation during this service run.
        val repository = GameDataRepositories.default
        repository.load(this)
        dataSnapshot = repository.snapshot
        if (currentRoleType !in RoleTypes.typesFor(currentRole, dataSnapshot.guides)) {
            updateRole(currentRole, RoleTypes.defaultTypeFor(currentRole, dataSnapshot.guides))
            getSystemService(NotificationManager::class.java)
                ?.notify(NOTIFICATION_ID, buildNotification(currentRole, currentRoleType))
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Redundant launch gate (deliberate): onCreate already checked, but every entry
        // point repeats the decision, so patching one call site is never enough.
        com.mlbb.plus.security.IntegrityGuard.assertUntampered(this)
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        // The intent is null when the system restarts a START_STICKY service: fall back to the last known role.
        val requestedRole = intent?.getStringExtra(EXTRA_ROLE) ?: currentRole
        val role = requestedRole.takeIf { it in RoleTypes.roles } ?: "Roam"
        val requestedType = intent?.getStringExtra(EXTRA_ROLE_TYPE) ?: currentRoleType
        val validTypes = RoleTypes.typesFor(role, dataSnapshot.guides)
        val roleType = requestedType.takeIf { it in validTypes }
            ?: RoleTypes.defaultTypeFor(role, dataSnapshot.guides)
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
                            onBack = { stopSelf() },
                            guideFiles = dataSnapshot.guides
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
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_running_title))
            .setContentText(getString(R.string.notif_text_idle, roleType, role))
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(contentIntent)
            .setOngoing(true)

        return builder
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
