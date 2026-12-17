package com.mlbb.plus.ui

import android.app.Application
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * app/src/test/java/com/mlbb/plus/ui/BackgroundStartSettingsTest.kt
 *
 * The two background-permission deep-link chains — autostart (vendor auto-launch
 * screens) and background start (vendor background-activity/battery screens, then
 * Android's battery-optimization list) — both ending at the app's details page as the
 * terminal fallback. Every probe is an explicit component checked with
 * PackageManager.resolveActivity; the resolve predicate is a lambda here, so the chains
 * are tested without emulating vendor packages.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BackgroundStartSettingsTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    @Test
    fun autostartProbesAreExplicitComponentsAndDistinct() {
        val intents = BackgroundStartSettings.autostartIntents()
        assertTrue("probe list must not be empty", intents.isNotEmpty())
        intents.forEach { intent ->
            assertTrue("every probe must target an explicit component", intent.component != null)
        }
        assertEquals(
            "probe components must be distinct",
            intents.size,
            intents.map { it.component?.flattenToString() }.distinct().size
        )
    }

    @Test
    fun backgroundStartProbesAreExplicitComponentsAndDistinct() {
        val intents = BackgroundStartSettings.backgroundStartIntents()
        assertTrue("probe list must not be empty", intents.isNotEmpty())
        intents.forEach { intent ->
            assertTrue("every probe must target an explicit component", intent.component != null)
        }
        assertEquals(
            "probe components must be distinct",
            intents.size,
            intents.map { it.component?.flattenToString() }.distinct().size
        )
    }

    @Test
    fun resolveAutostartReturnsTheFirstResolvableOemScreen() {
        val first = BackgroundStartSettings.autostartIntents().first()
        val screen = BackgroundStartSettings.pick(
            app,
            BackgroundStartSettings.autostartIntents(),
            isResolvable = { _, intent -> intent.component == first.component },
            withBatteryFallback = false
        )
        assertEquals(first.component, screen.intent.component)
        assertTrue("an OEM match must be flagged as such", screen.isOemAutostartScreen)
    }

    @Test
    fun resolveAutostartEndsAtTheAppDetailsPageWhenNothingResolves() {
        // No battery-list fallback for autostart: the OEM switch has no platform page.
        val screen = BackgroundStartSettings.pick(
            app,
            BackgroundStartSettings.autostartIntents(),
            isResolvable = { _, _ -> false },
            withBatteryFallback = false
        )
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, screen.intent.action)
        // Relative to the app under test: Robolectric reports a test-package name,
        // not the release applicationId, so the id must not be hard-coded here.
        assertEquals("package:" + app.packageName, screen.intent.data.toString())
        assertFalse(screen.isOemAutostartScreen)
    }

    @Test
    fun resolveBackgroundStartFallsBackToTheBatteryListWhenNoOemScreenResolves() {
        val screen = BackgroundStartSettings.pick(
            app,
            BackgroundStartSettings.backgroundStartIntents(),
            isResolvable = { _, intent ->
                intent.action == Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS
            },
            withBatteryFallback = true
        )
        assertEquals(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, screen.intent.action)
        assertFalse(screen.isOemAutostartScreen)
    }

    @Test
    fun resolveBackgroundStartEndsAtTheAppDetailsPageWhenNothingResolves() {
        val screen = BackgroundStartSettings.pick(
            app,
            BackgroundStartSettings.backgroundStartIntents(),
            isResolvable = { _, _ -> false },
            withBatteryFallback = true
        )
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, screen.intent.action)
        assertEquals("package:" + app.packageName, screen.intent.data.toString())
        assertFalse(screen.isOemAutostartScreen)
    }

    @Test
    fun realResolveNeverThrowsAndAlwaysReturnsSomething() {
        // Vanilla Robolectric device: no vendor packages, no Settings components,
        // so this exercises the terminal fallback of the real (unmodified) chains.
        val autostart = BackgroundStartSettings.resolveAutostart(app)
        val background = BackgroundStartSettings.resolveBackgroundStart(app)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, autostart.intent.action)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, background.intent.action)
        assertEquals("package:" + app.packageName, autostart.intent.data.toString())
        assertEquals("package:" + app.packageName, background.intent.data.toString())
    }

    @Test
    fun miuiBatteryProbeTargetsHiddenAppsConfigWithPackageExtras() {
        val intent = BackgroundStartSettings.backgroundStartIntents(app).first()
        assertEquals("com.miui.powerkeeper", intent.component?.packageName)
        assertEquals(
            "com.miui.powerkeeper.ui.HiddenAppsConfigActivity",
            intent.component?.className
        )
        assertEquals(app.packageName, intent.getStringExtra("package_name"))
        assertEquals(
            app.applicationInfo.loadLabel(app.packageManager).toString(),
            intent.getStringExtra("package_label")
        )
    }

    @Test
    fun batteryListIntentIsASettingsRedirectWithoutTheRequestDialog() {
        // Play policy guard: the direct request dialog must never be probed or opened.
        val all = BackgroundStartSettings.autostartIntents() +
            BackgroundStartSettings.backgroundStartIntents() +
            listOf(BackgroundStartSettings.batteryOptimizationListIntent())
        all.forEach { intent ->
            assertFalse(
                "ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS must not be used",
                intent.action == Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
            )
        }
    }
}
