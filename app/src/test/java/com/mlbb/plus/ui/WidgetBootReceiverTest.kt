package com.mlbb.plus.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.mlbb.plus.ui.viewmodel.AppViewModel
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

/**
 * Verifies every fail-closed guard in [WidgetBootReceiver] before it can touch [DatasetRuntime]
 * or start [WidgetOverlayService] after a reboot.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetBootReceiverTest {

    private lateinit var app: Application
    private val receiver = WidgetBootReceiver()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences(AppViewModel.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        ShadowSettings.setCanDrawOverlays(false)
    }

    @Test
    fun ignoresNonBootIntentsEvenWhenEnabledAndPermitted() {
        app.getSharedPreferences(AppViewModel.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(AppViewModel.KEY_AUTO_START_FROM_BACKGROUND, true)
            .commit()
        ShadowSettings.setCanDrawOverlays(true)

        receiver.onReceive(app, Intent(Intent.ACTION_USER_PRESENT))
        receiver.onReceive(app, null)

        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun ignoresBootWhenAutoStartPreferenceIsDisabled() {
        ShadowSettings.setCanDrawOverlays(true)

        receiver.onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))

        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun ignoresBootWhenOverlayPermissionIsMissing() {
        app.getSharedPreferences(AppViewModel.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(AppViewModel.KEY_AUTO_START_FROM_BACKGROUND, true)
            .commit()
        ShadowSettings.setCanDrawOverlays(false)

        receiver.onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))

        assertNull(shadowOf(app).nextStartedService)
    }
}
