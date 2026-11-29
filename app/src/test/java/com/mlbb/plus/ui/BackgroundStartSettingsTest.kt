package com.mlbb.plus.ui

import android.app.Application
import android.content.Intent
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
 * The background-autostart deep-link chain: OEM autostart screens first
 * (PackageManager-guarded), then Android's battery-optimization list, then the
 * app's own details page as the terminal fallback. The resolve predicate is a
 * lambda, so the chain is tested here without emulating vendor packages.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BackgroundStartSettingsTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    @Test
    fun oemProbesAreExplicitComponentsAndDistinct() {
        val intents = BackgroundStartSettings.oemAutostartIntents()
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
    fun resolveReturnsTheFirstResolvableOemScreen() {
        val first = BackgroundStartSettings.oemAutostartIntents().first()
        val screen = BackgroundStartSettings.pick(app) { _, intent ->
            intent.component == first.component
        }
        assertEquals(first.component, screen.intent.component)
        assertTrue("an OEM match must be flagged as such", screen.isOemAutostartScreen)
    }

    @Test
    fun resolveFallsBackToTheBatteryListWhenNoOemScreenResolves() {
        val screen = BackgroundStartSettings.pick(app) { _, intent ->
            intent.action == Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS
        }
        assertEquals(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, screen.intent.action)
        assertFalse(screen.isOemAutostartScreen)
    }

    @Test
    fun resolveEndsAtTheAppDetailsPageWhenNothingResolves() {
        val screen = BackgroundStartSettings.pick(app) { _, _ -> false }
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, screen.intent.action)
        // Relative to the app under test: Robolectric reports a test-package name,
        // not the release applicationId, so the id must not be hard-coded here.
        assertEquals("package:" + app.packageName, screen.intent.data.toString())
        assertFalse(screen.isOemAutostartScreen)
    }

    @Test
    fun realResolveNeverThrowsAndAlwaysReturnsSomething() {
        // Vanilla Robolectric device: no vendor packages, no Settings components,
        // so this exercises the terminal fallback of the real (unmodified) chain.
        val screen = BackgroundStartSettings.resolve(app)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, screen.intent.action)
        assertEquals("package:" + app.packageName, screen.intent.data.toString())
    }

    @Test
    fun batteryListIntentIsASettingsRedirectWithoutTheRequestDialog() {
        // Play policy guard: the direct request dialog must never be probed or opened.
        val all = BackgroundStartSettings.oemAutostartIntents() +
            listOf(BackgroundStartSettings.batteryOptimizationListIntent())
        all.forEach { intent ->
            assertFalse(
                "ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS must not be used",
                intent.action == Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
            )
        }
    }
}
