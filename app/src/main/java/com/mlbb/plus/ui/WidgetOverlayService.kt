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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.mlbb.plus.R
import com.mlbb.plus.ui.model.GameDataRepositories
import com.mlbb.plus.ui.model.GameDataSnapshot
import com.mlbb.plus.ui.model.RoleTypes
import com.mlbb.plus.ui.model.access.DatasetRuntime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

    /**
     * The guide snapshot this run renders, published as state because the load is asynchronous.
     *
     * It starts empty (the value a locked app already handles) and is replaced once the repository
     * finishes parsing on [Dispatchers.IO] (P2.04). The Compose content collects it, so an overlay
     * that opened before the load landed re-renders with the guides instead of keeping an empty
     * snapshot for the life of the service.
     */
    private val snapshot = MutableStateFlow(GameDataSnapshot())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * Access gate for the overlay (contract §8.3). The widget is a protected surface: it renders
     * hero guides from the dataset, so it may only run while the session holds a fresh approval.
     * The check runs on start and on every recheck tick; when it fails the overlay is hidden and
     * the service stops itself, instead of leaving the last-rendered guide on screen.
     */
    private lateinit var runtime: DatasetRuntime
    private var accessJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        // Same launch gate as MainActivity: the overlay is the app's whole point, so a
        // tampered copy must not get it either. Crashing the process is the refusal.
        com.mlbb.plus.security.IntegrityGuard.blockingReason(this)?.let { reason ->
            stopSelf()
            throw IllegalStateException(reason)
        }
        createChannel()
        runtime = DatasetRuntime.get(applicationContext)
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

        if (!runtime.isApprovedNow()) {
            // Starting without a fresh approval (e.g. a sticky restart after the approval aged
            // out while the device was asleep) must not render anything dataset-derived.
            // `stopSelf()` does not cancel a start request the framework has already queued, so
            // `onStartCommand` re-checks the gate itself (P3.03).
            stopSelf()
            return
        }
        // The load reads and parses every dataset file and rebuilds its indexes; doing that here
        // blocked the service's main thread through the first overlay frame (P2.04). It runs on IO
        // and publishes the snapshot back to the main dispatcher, where [snapshot] is collected.
        serviceScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val repository = GameDataRepositories.default
                repository.load(this@WidgetOverlayService)
                repository.snapshot
            }
            snapshot.value = loaded
            ensureRoleType()
        }
    }

    /** Keeps the remembered role type legal for the guides that actually loaded. */
    private fun ensureRoleType() {
        val guides = snapshot.value.guides
        if (currentRoleType in RoleTypes.typesFor(currentRole, guides)) return
        updateRole(currentRole, RoleTypes.defaultTypeFor(currentRole, guides))
        getSystemService(NotificationManager::class.java)
            ?.notify(NOTIFICATION_ID, buildNotification(currentRole, currentRoleType))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Redundant launch gate (deliberate): onCreate already checked, but every entry
        // point repeats the decision, so patching one call site is never enough.
        com.mlbb.plus.security.IntegrityGuard.assertUntampered(this)
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        // Every start, including a system restart with a null intent, re-checks the gate: a
        // START_STICKY restart after a reboot or a process death must not bypass it.
        if (!runtime.isApprovedNow()) {
            notifyLocked()
            stopSelf()
            return START_NOT_STICKY
        }
        startAccessWatch()

        // The intent is null when the system restarts a START_STICKY service: fall back to the last known role.
        val requestedRole = intent?.getStringExtra(EXTRA_ROLE) ?: currentRole
        val role = requestedRole.takeIf { it in RoleTypes.roles } ?: "Roam"
        val requestedType = intent?.getStringExtra(EXTRA_ROLE_TYPE) ?: currentRoleType
        val guides = snapshot.value.guides
        val validTypes = RoleTypes.typesFor(role, guides)
        val roleType = requestedType.takeIf { it in validTypes }
            ?: RoleTypes.defaultTypeFor(role, guides)
        updateRole(role, roleType)
        markRunning(true)

        getSystemService(NotificationManager::class.java)
            ?.notify(NOTIFICATION_ID, buildNotification(role, roleType))

        if (!overlayInitialized) {
            JetOverlay.initialize(application) {
                overlayContent {
                    // Collected, not captured: the load may still be in flight when the overlay
                    // first appears, and the guide must follow the snapshot when it lands.
                    val data by snapshot.collectAsState()
                    MLBBPlusTheme {
                        FloatingGuide(
                            role = currentRole,
                            roleType = currentRoleType,
                            onBack = { stopSelf() },
                            guideFiles = data.guides
                        )
                    }
                }
            }
            overlayInitialized = true
        }
        JetOverlay.show()
        return START_STICKY
    }

    /**
     * Follows the access state for as long as the overlay runs. The state is already refreshed by
     * the periodic recheck in `DatasetRuntime`; this observer only enforces the result, so there
     * is one policy and one clock.
     */
    private fun startAccessWatch() {
        if (accessJob != null) return
        accessJob = serviceScope.launch {
            runtime.uiAccess.collect { state ->
                if (!state.permitsProtectedContent) {
                    // Locked: hide first (never leave the guide visible), then stop the service.
                    JetOverlay.hide()
                    markRunning(false)
                    notifyLocked()
                    stopSelf()
                }
            }
        }
    }

    override fun onDestroy() {
        accessJob?.cancel()
        accessJob = null
        serviceScope.cancel()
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

    /**
     * Replaces the running notification with a terminal "locked" one before the service stops, so
     * the notification shade cannot keep advertising a widget that is no longer authorised.
     */
    private fun notifyLocked() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java)?.notify(
            LOCKED_NOTIFICATION_ID,
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(getString(R.string.notif_access_locked_title))
                .setContentText(getString(R.string.notif_access_locked_text))
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentIntent(
                    PendingIntent.getActivity(
                        this,
                        2,
                        Intent(this, MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                )
                .setAutoCancel(true)
                .build()
        )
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

        /** Separate id so the locked notice survives the foreground notification removal. */
        private const val LOCKED_NOTIFICATION_ID = 2
    }
}
