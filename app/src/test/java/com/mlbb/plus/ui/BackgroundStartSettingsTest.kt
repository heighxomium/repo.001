package com.mlbb.plus.ui

import android.app.Application
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * app/src/test/java/com/mlbb/plus/ui/BackgroundStartSettingsTest.kt
 *
 * Tests for the OEM autostart deep-link chain — device-first ordering, launchability
 * guards (exported / enabled / permission), and runtime launch cascade down to App info.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BackgroundStartSettingsTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private fun probeKey(intent: Intent): String = listOf(
        intent.component?.flattenToString().orEmpty(),
        intent.action.orEmpty(),
        intent.`package`.orEmpty(),
        intent.dataString.orEmpty()
    ).joinToString("|")

    @Test
    fun autostartProbesAreTargetedAndDistinct() {
        val intents = BackgroundStartSettings.autostartIntents()
        assertTrue("probe list must not be empty", intents.isNotEmpty())
        intents.forEach { intent ->
            assertTrue(
                "every probe must target an explicit component or action",
                intent.component != null || intent.action != null
            )
        }
        assertEquals(
            "probe targets must be distinct",
            intents.size,
            intents.map(::probeKey).distinct().size
        )
    }

    @Test
    fun detectedOemFamilyCoversMajorBrandsAndSubBrands() {
        assertEquals(OemFamily.XIAOMI, BackgroundStartSettings.detectedOemFamily("Xiaomi", "Redmi"))
        assertEquals(OemFamily.XIAOMI, BackgroundStartSettings.detectedOemFamily("Xiaomi", "POCO"))
        assertEquals(OemFamily.XIAOMI, BackgroundStartSettings.detectedOemFamily("blackshark", "blackshark"))
        assertEquals(OemFamily.OPLUS, BackgroundStartSettings.detectedOemFamily("OPPO", "realme"))
        assertEquals(OemFamily.OPLUS, BackgroundStartSettings.detectedOemFamily("OnePlus", "OnePlus"))
        assertEquals(OemFamily.VIVO, BackgroundStartSettings.detectedOemFamily("vivo", "iQOO"))
        assertEquals(OemFamily.HONOR, BackgroundStartSettings.detectedOemFamily("HONOR", "HONOR"))
        assertEquals(OemFamily.HUAWEI, BackgroundStartSettings.detectedOemFamily("HUAWEI", "HUAWEI"))
        assertEquals(OemFamily.SAMSUNG, BackgroundStartSettings.detectedOemFamily("samsung", "samsung"))
        assertEquals(OemFamily.TRANSSION, BackgroundStartSettings.detectedOemFamily("TECNO", "TECNO"))
        assertEquals(OemFamily.TRANSSION, BackgroundStartSettings.detectedOemFamily("Infinix", "Infinix"))
        assertEquals(OemFamily.TRANSSION, BackgroundStartSettings.detectedOemFamily("itel", "itel"))
        assertEquals(OemFamily.ASUS, BackgroundStartSettings.detectedOemFamily("asus", "asus"))
        assertEquals(OemFamily.MEIZU, BackgroundStartSettings.detectedOemFamily("Meizu", "Meizu"))
        assertEquals(OemFamily.NOKIA, BackgroundStartSettings.detectedOemFamily("HMD Global", "Nokia"))
        assertEquals(OemFamily.LETV, BackgroundStartSettings.detectedOemFamily("LeEco", "LeTV"))
        assertNull(BackgroundStartSettings.detectedOemFamily("Google", "google"))
        assertNull(BackgroundStartSettings.detectedOemFamily("motorola", "motorola"))
    }

    @Test
    fun oplusAutostartProbePrioritizesOplusAndColorOsScreens() {
        val first = BackgroundStartSettings.autostartIntents(
            manufacturer = "realme",
            brand = "realme"
        ).first()
        assertEquals("com.oplus.battery", first.component?.packageName)
        assertEquals("com.oplus.startupapp.view.StartupAppListActivity", first.component?.className)
    }

    @Test
    fun honorAutostartPrioritizesHuaweiSystemManagerFallback() {
        val first = BackgroundStartSettings.autostartIntents(
            manufacturer = "HONOR",
            brand = "HONOR"
        ).first()
        assertEquals("com.huawei.systemmanager", first.component?.packageName)
        assertEquals(
            "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            first.component?.className
        )
    }

    @Test
    fun isActivityInfoLaunchableEnforcesExportedEnabledAndPermissionGates() {
        val base = {
            ActivityInfo().apply {
                enabled = true
                exported = true
                permission = null
                applicationInfo = ApplicationInfo().apply { enabled = true }
            }
        }
        assertTrue(BackgroundStartSettings.isActivityInfoLaunchable(base()) { false })
        assertFalse(BackgroundStartSettings.isActivityInfoLaunchable(null) { true })
        assertFalse(
            BackgroundStartSettings.isActivityInfoLaunchable(base().apply { exported = false }) { true }
        )
        assertFalse(
            BackgroundStartSettings.isActivityInfoLaunchable(base().apply { enabled = false }) { true }
        )
        assertFalse(
            BackgroundStartSettings.isActivityInfoLaunchable(
                base().apply { applicationInfo = ApplicationInfo().apply { enabled = false } }
            ) { true }
        )
        assertFalse(
            BackgroundStartSettings.isActivityInfoLaunchable(
                base().apply { permission = "oplus.permission.OPLUS_COMPONENT_SAFE" }
            ) { false }
        )
        assertTrue(
            BackgroundStartSettings.isActivityInfoLaunchable(
                base().apply { permission = "com.example.GRANTED_PERMISSION" }
            ) { perm -> perm == "com.example.GRANTED_PERMISSION" }
        )
    }

    @Test
    fun launchFirstCascadesPastBlockedOemScreensToAppDetails() {
        val firstOem = BackgroundStartScreen(
            Intent().setClassName("com.oplus.battery", "com.oplus.startupapp.view.StartupAppListActivity"),
            isOemAutostartScreen = true
        )
        val secondOem = BackgroundStartScreen(
            Intent().setClassName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            isOemAutostartScreen = true
        )
        val appDetails = BackgroundStartScreen(
            BackgroundStartSettings.appDetailsIntent(app),
            isOemAutostartScreen = false
        )
        val attempted = mutableListOf<Intent>()
        val launched = BackgroundStartSettings.launchFirst(
            listOf(firstOem, secondOem, appDetails)
        ) { intent ->
            attempted += intent
            if (intent.component == firstOem.intent.component) {
                throw SecurityException("blocked by OEM permission")
            }
            if (intent.component == secondOem.intent.component) {
                throw IllegalStateException("activity unavailable")
            }
        }
        assertEquals(appDetails, launched)
        assertEquals(listOf(firstOem.intent, secondOem.intent, appDetails.intent), attempted)
    }

    @Test
    fun resolveAutostartReturnsTheFirstResolvableOemScreen() {
        val first = BackgroundStartSettings.autostartIntents().first()
        val screen = BackgroundStartSettings.pick(
            app,
            BackgroundStartSettings.autostartIntents(),
            isResolvable = { _, intent -> intent.component == first.component }
        )
        assertEquals(first.component, screen.intent.component)
        assertTrue("an OEM match must be flagged as such", screen.isOemAutostartScreen)
    }

    @Test
    fun resolveAutostartEndsAtTheAppDetailsPageWhenNothingResolves() {
        val screen = BackgroundStartSettings.pick(
            app,
            BackgroundStartSettings.autostartIntents(),
            isResolvable = { _, _ -> false }
        )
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
        val autostart = BackgroundStartSettings.resolveAutostart(app)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, autostart.intent.action)
        assertEquals("package:" + app.packageName, autostart.intent.data.toString())
    }
}
