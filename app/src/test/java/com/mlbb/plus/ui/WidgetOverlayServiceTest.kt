package com.mlbb.plus.ui

import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.mlbb.plus.R
import com.mlbb.plus.ui.model.GameDataSnapshot
import com.mlbb.plus.ui.model.access.AccessEvent
import com.mlbb.plus.ui.model.access.DatasetAccessCoordinator
import com.mlbb.plus.ui.model.access.DatasetRuntime
import com.mlbb.plus.ui.state.DatasetAccessUiState
import com.mlbb.plus.ui.widgets.JetOverlay
import java.lang.reflect.Field
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * [WidgetOverlayService]: every entry point re-checks the access gate, the foreground notification
 * is replaced by a terminal "locked" one before the service dies, and the companion state is the
 * single source of truth for `isRunning`/the current role.
 *
 * The session/keystore wiring inside [DatasetRuntime] is deliberately out of scope: this file
 * installs the runtime's *state* directly (see `installLockedRuntime`/`installApprovedRuntime`)
 * so the decisions the service makes given an approval answer are what gets pinned — approval
 * itself is `DatasetAccessCoordinatorTest`'s subject.
 *
 * [JetOverlay.show] no-ops without the overlay permission (which Robolectric never grants), so
 * the approved path exercises the real start sequence without a window ever appearing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetOverlayServiceTest {
    private lateinit var context: Context
    private var service: WidgetOverlayService? = null

    private fun runtimeField(name: String): Field =
        DatasetRuntime::class.java.getDeclaredField(name).apply { isAccessible = true }

    /**
     * Leave the singleton in "wired enough to answer, initialized for nothing else": `started`
     * already true so [DatasetRuntime.get] skips the keystore/session construction, no coordinator
     * so `isApprovedNow()` fails closed.
     */
    private fun installLockedRuntime() {
        (runtimeField("started").get(DatasetRuntime) as AtomicBoolean).set(true)
        runtimeField("_coordinator").set(DatasetRuntime, null)
        runtimeField("_uiAccess").set(DatasetRuntime, null)
    }

    /** A coordinator driven to a fresh approval, installed in place of the runtime's own. */
    private fun installApprovedRuntime(): MutableStateFlow<DatasetAccessUiState> {
        val coordinator = DatasetAccessCoordinator(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        )
        coordinator.onSessionStarted("user-1")
        val ticket = coordinator.beginCheck()
        assertNotNull(ticket)
        assertTrue(
            coordinator.submit(ticket!!.copy(event = AccessEvent.Approved(ticket.session!!)))
        )
        assertTrue("the fixture must actually be approved", coordinator.approvalIsCurrent())

        (runtimeField("started").get(DatasetRuntime) as AtomicBoolean).set(true)
        runtimeField("_coordinator").set(DatasetRuntime, coordinator)

        val uiAccess = MutableStateFlow(
            DatasetAccessUiState(
                phase = DatasetAccessUiState.Phase.APPROVED,
                signedIn = true
            )
        )
        runtimeField("_uiAccess").set(DatasetRuntime, uiAccess)
        return uiAccess
    }

    private fun createService(): WidgetOverlayService {
        val created = Robolectric.buildService(WidgetOverlayService::class.java)
            .create()
            .get()
        service = created
        return created
    }

    private fun notificationManager(): NotificationManager =
        context.getSystemService(NotificationManager::class.java)

    private fun notificationOf(id: Int): Notification? =
        shadowOf(notificationManager()).getNotification(id)

    /** The service's bundled snapshot, seeded before the async load lands (same data either way). */
    private fun seedSnapshot(target: WidgetOverlayService) {
        val field = WidgetOverlayService::class.java
            .getDeclaredField("snapshot")
            .apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (field.get(target) as MutableStateFlow<GameDataSnapshot>).value =
            com.mlbb.plus.ui.model.loadBundledSnapshot(context)
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        installLockedRuntime()
        WidgetOverlayService.updateRole("Roam", "")
        WidgetOverlayService.markRunning(false)
    }

    @After
    fun tearDown() {
        // Cancels the service scope so an in-flight dataset load cannot land in a later test
        // and re-write the companion role through ensureRoleType().
        service?.onDestroy()
        service = null
        WidgetOverlayService.updateRole("Roam", "")
        WidgetOverlayService.markRunning(false)
    }

    @Test
    fun creatingTheServiceFailsClosedWhenTheSessionIsNotApproved() {
        val created = createService()
        val shadow = shadowOf(created)

        // Foreground immediately (required for a background start), then the gate says no.
        assertEquals(1, shadow.lastForegroundNotificationId)
        val foreground = shadow.lastForegroundNotification
        assertNotNull(foreground)
        assertEquals(
            context.getString(R.string.app_running_title),
            foreground!!.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        )

        val channels = shadowOf(notificationManager()).notificationChannels
        assertTrue(
            "the notification channel must exist before any notify()",
            channels.any { it.id == "mlbb_plus" }
        )

        // stopSelf(), not a silent no-render: the queued start is re-checked in onStartCommand.
        assertTrue(shadow.isStoppedBySelf)
        assertFalse(WidgetOverlayService.isRunning)
    }

    @Test
    fun actionStopStopsWithoutAskingForApproval() {
        val created = createService()
        val intent = Intent(context, WidgetOverlayService::class.java)
            .setAction(WidgetOverlayService.ACTION_STOP)

        val result = created.onStartCommand(intent, 0, 1)

        assertEquals(Service.START_NOT_STICKY, result)
        assertTrue(shadowOf(created).isStoppedBySelf)
        assertFalse(WidgetOverlayService.isRunning)
    }

    @Test
    fun anUnapprovedStartReplacesTheForegroundNoticeWithALockedOneAndStops() {
        val created = createService()

        val result = created.onStartCommand(
            Intent(context, WidgetOverlayService::class.java),
            0,
            1
        )

        assertEquals(Service.START_NOT_STICKY, result)
        assertTrue(shadowOf(created).isStoppedBySelf)
        assertTrue("the foreground notification must be removed first", shadowOf(created).isForegroundStopped)
        assertNull("the running notice must not survive a lock", notificationOf(1))

        val locked = notificationOf(2)
        assertNotNull("a terminal locked notice must replace the running one", locked)
        assertEquals(
            context.getString(R.string.notif_access_locked_title),
            locked!!.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        )

        // markRunning(true) sits behind the gate: a locked service never claims to be running.
        assertFalse(WidgetOverlayService.isRunning)
    }

    @Test
    fun updateRoleAndMarkRunningAreTheOnlyWaysTheCompanionStateChanges() {
        WidgetOverlayService.updateRole("Jungle", "Tank")
        assertEquals("Jungle", WidgetOverlayService.currentRole)
        assertEquals("Tank", WidgetOverlayService.currentRoleType)

        WidgetOverlayService.markRunning(true)
        assertTrue(WidgetOverlayService.isRunning)
        WidgetOverlayService.markRunning(false)
        assertFalse(WidgetOverlayService.isRunning)
    }

    @Test
    fun anApprovedStartValidatesTheRoleMarksRunningAndKeepsSticky() {
        installApprovedRuntime()
        val created = createService()
        seedSnapshot(created)

        val intent = Intent(context, WidgetOverlayService::class.java)
            .putExtra(WidgetOverlayService.EXTRA_ROLE, "Bogus")
        val result = created.onStartCommand(intent, 0, 1)

        // An unknown role falls back to the default rather than rendering no guide at all.
        assertEquals(Service.START_STICKY, result)
        assertEquals("Roam", WidgetOverlayService.currentRole)
        assertTrue(WidgetOverlayService.isRunning)
        assertNotNull("the start must (re)post the running notice", notificationOf(1))
    }

    @Test
    fun aLockedAccessStateWhileRunningHidesTheOverlayStopsTheServiceAndNotifies() {
        val uiAccess = installApprovedRuntime()
        val created = createService()
        seedSnapshot(created)
        created.onStartCommand(
            Intent(context, WidgetOverlayService::class.java)
                .putExtra(WidgetOverlayService.EXTRA_ROLE, "Jungle"),
            0,
            1
        )
        assertTrue(WidgetOverlayService.isRunning)

        // The recheck clock in DatasetRuntime ticks this same flow; the watcher only enforces it.
        uiAccess.value = DatasetAccessUiState(
            phase = DatasetAccessUiState.Phase.DENIED,
            signedIn = true
        )
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(shadowOf(created).isStoppedBySelf)
        assertFalse("a service that locked must not still claim to run", WidgetOverlayService.isRunning)
        assertNotNull("the locked notice must be posted for the shade", notificationOf(2))
        assertTrue(shadowOf(created).isForegroundStopped)
    }

    @Test
    fun onDestroyClearsTheRunningFlagAndRemovesTheForegroundNotice() {
        installApprovedRuntime()
        val created = createService()
        seedSnapshot(created)
        created.onStartCommand(
            Intent(context, WidgetOverlayService::class.java),
            0,
            1
        )
        assertTrue(WidgetOverlayService.isRunning)
        assertNotNull(notificationOf(1))

        created.onDestroy()

        assertFalse(WidgetOverlayService.isRunning)
        assertTrue(shadowOf(created).isForegroundStopped)
        assertNull(notificationOf(1))
        service = null // already destroyed; tearDown must not double-destroy
    }

    @Test
    fun aConfigurationChangeUpdatesTheOrientationFlagTheBubbleReads() {
        createService()
        JetOverlay.onConfigurationChanged(
            Configuration(context.resources.configuration).apply {
                orientation = Configuration.ORIENTATION_LANDSCAPE
            }
        )
        assertTrue(JetOverlay.isLandscape)

        JetOverlay.onConfigurationChanged(
            Configuration(context.resources.configuration).apply {
                orientation = Configuration.ORIENTATION_PORTRAIT
            }
        )
        assertFalse(JetOverlay.isLandscape)
    }
}
