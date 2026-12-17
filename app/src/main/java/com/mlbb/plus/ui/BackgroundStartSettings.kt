package com.mlbb.plus.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Deep-links to the device's background-autostart / battery-optimization settings.
 *
 * Why: OEM battery managers (MIUI/HyperOS, ColorOS, FuntouchOS, EMUI, One UI,
 * OxygenOS, ZenUI) kill foreground services - the floating guide - unless the
 * player separately enables "Autostart" / "Allow background activity" for this
 * app. There is no public API to read or change those switches, so the setup
 * card on Home deep-links the player to the right screen instead.
 *
 * Two deep-link chains, because on MIUI/HyperOS (and several other ROMs) the switches
 * are separate screens: [resolveAutostart] opens the vendor **Autostart / auto-launch**
 * page, [resolveBackgroundStart] opens the vendor **Background autostart / battery**
 * page. Both chains probe vendor components with [PackageManager.resolveActivity] first,
 * so a wrong or renamed component is skipped harmlessly:
 *
 *  1. OEM screens for this chain (see the probe lists below).
 *  2. Android's own battery-optimization list ([Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS])
 *     - background-start chain only.
 *  3. Terminal fallback that always exists: the app's own details page
 *     ([Settings.ACTION_APPLICATION_DETAILS_SETTINGS]), which surfaces the
 *     battery/permissions controls on every build.
 *
 * Play-policy note: the direct request dialog
 * [Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS] is deliberately NOT used.
 * That permission is restricted by Google Play (only core-function apps qualify);
 * redirecting the player to system settings achieves the same result without it.
 *
 * Android 11+ package visibility: resolving the vendor components needs the
 * `<queries>` entries in AndroidManifest.xml - without them resolveActivity
 * always returns null for the OEM packages and every device would fall through
 * to the generic battery page.
 */

/** One resolved settings screen, so the UI can tailor its instructions. */
data class BackgroundStartScreen(
    val intent: Intent,
    /** True when the probe matched a vendor autostart/app-launch screen. */
    val isOemAutostartScreen: Boolean
)

object BackgroundStartSettings {

    /**
     * Vendor **autostart / auto-launch** components (the classic "allow the app to
     * auto-launch at boot / at all" switch, e.g. MIUI Security -> Autostart), best-effort
     * per vendor. Names drift between vendor builds, which is fine: unresolvable probes
     * are skipped (see the class doc).
     */
    private val autostartComponentProbes: List<Pair<String, String>> = listOf(
        // Xiaomi MIUI / HyperOS: Security app -> Autostart.
        "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
        // Oppo / realme ColorOS: permission startup managers.
        "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
        "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
        "com.oppo.safe" to "com.oppo.safe.permission.startup.StartupAppListActivity",
        // Vivo FuntouchOS / OriginOS: i Manager -> autostart.
        "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
        "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
        // Huawei EMUI / HarmonyOS: Phone Manager -> App launch.
        "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        "com.huawei.systemmanager" to "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity",
        // OnePlus OxygenOS: chain launch.
        "com.oneplus.security" to "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity",
        // Asus ZenUI: Mobile Manager -> Autostart.
        "com.asus.mobilemanager" to "com.asus.mobilemanager.autostart.AutoStartActivity",
        "com.asus.mobilemanager" to "com.asus.mobilemanager.entryfunction.EntryFunctionActivity"
    )

    /**
     * Vendor **background activity / battery** components - the separate switch that gates
     * starting work from the background (on MIUI/HyperOS this is the "Background autostart"
     * app list, distinct from Autostart), best-effort per vendor. The MIUI powerkeeper
     * screen is the per-app battery list closest to the HyperOS "Background autostart"
     * page; where a build renamed it, the probe is skipped and the platform battery list
     * below takes over.
     */
    private val backgroundStartComponentProbes: List<Pair<String, String>> = listOf(
        // Xiaomi MIUI / HyperOS: per-app Battery saver screen ("No restrictions",
        // "Battery saver (recommended)", "Restrict background apps"), plus the container
        // list if a build hides the single-app entry point.
        "com.miui.powerkeeper" to "com.miui.powerkeeper.ui.HiddenAppsConfigActivity",
        "com.miui.powerkeeper" to "com.miui.powerkeeper.ui.HiddenAppsContainerManagementActivity",
        // Huawei EMUI: protected/background apps.
        "com.huawei.systemmanager" to "com.huawei.systemmanager.optimize.process.ProtectActivity",
        // Samsung One UI: Device Care per-app battery list.
        "com.samsung.android.sm" to "com.samsung.android.sm.ui.battery.AppBatteryListActivity",
        "com.samsung.android.sm_cn" to "com.samsung.android.sm.ui.battery.AppBatteryListActivity"
    )

    private const val MIUI_POWERKEEPER_PACKAGE = "com.miui.powerkeeper"
    private const val MIUI_HIDDEN_APPS_CONFIG = "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"

    /** The autostart probe intents in preference order (visible for tests). */
    internal fun autostartIntents(): List<Intent> =
        autostartComponentProbes.map { (pkg, cls) -> Intent().setClassName(pkg, cls) }

    /** The background-activity/battery probe intents in preference order (visible for tests). */
    internal fun backgroundStartIntents(context: Context? = null): List<Intent> =
        backgroundStartComponentProbes.map { (pkg, cls) ->
            Intent().setClassName(pkg, cls).apply {
                // HiddenAppsConfigActivity needs the target package and label to open this app's
                // Battery saver page directly rather than failing or showing an empty screen.
                if (context != null && pkg == MIUI_POWERKEEPER_PACKAGE && cls == MIUI_HIDDEN_APPS_CONFIG) {
                    putExtra("package_name", context.packageName)
                    putExtra(
                        "package_label",
                        context.applicationInfo.loadLabel(context.packageManager).toString()
                    )
                }
            }
        }

    /** Android's battery-optimization list (settings redirect, Play-safe). */
    internal fun batteryOptimizationListIntent(): Intent =
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

    /** Terminal fallback: this app's own details page (battery + permissions). */
    internal fun appDetailsIntent(context: Context): Intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    )

    /**
     * Picks the best **autostart** screen for this device: the first vendor autostart
     * screen that actually resolves, else the app's details page (no platform action
     * exists for the OEM autostart switch). The returned intent is always safe to start.
     */
    fun resolveAutostart(context: Context): BackgroundStartScreen =
        pick(context, autostartIntents(), ::isResolvableByPackageManager, withBatteryFallback = false)

    /**
     * Picks the best **background activity / battery** screen: the first vendor screen
     * that resolves, else Android's battery-optimization list, else the app's details
     * page. The returned intent is always safe to start.
     */
    fun resolveBackgroundStart(context: Context): BackgroundStartScreen =
        pick(
            context,
            backgroundStartIntents(context),
            ::isResolvableByPackageManager,
            withBatteryFallback = true
        )

    internal fun pick(
        context: Context,
        probes: List<Intent>,
        isResolvable: (Context, Intent) -> Boolean,
        withBatteryFallback: Boolean
    ): BackgroundStartScreen {
        for (intent in probes) {
            if (isResolvable(context, intent)) {
                return BackgroundStartScreen(intent, isOemAutostartScreen = true)
            }
        }
        if (withBatteryFallback) {
            val battery = batteryOptimizationListIntent()
            if (isResolvable(context, battery)) {
                return BackgroundStartScreen(battery, isOemAutostartScreen = false)
            }
        }
        // Terminal fallback: system settings handles this action on every build,
        // so it is returned without a guard.
        return BackgroundStartScreen(appDetailsIntent(context), isOemAutostartScreen = false)
    }

    /** [PackageManager.resolveActivity] guard used by [resolve]. */
    private fun isResolvableByPackageManager(context: Context, intent: Intent): Boolean =
        context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null

    /**
     * Whether the app is exempt from standard battery optimizations. Note this
     * reads the platform whitelist only - vendor autostart switches are invisible
     * to public APIs - so the UI treats it as a hint, not a guarantee.
     */
    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return power?.isIgnoringBatteryOptimizations(context.packageName) ?: false
    }
}

/**
 * Reactive Compose state wrapper around
 * [BackgroundStartSettings.isIgnoringBatteryOptimizations].
 *
 * The plain function is a snapshot: a composable that calls it during composition
 * would keep a stale value after the player returns from the autostart / battery
 * screen (nothing else marks the UI dirty). This recomputes on every `ON_RESUME` —
 * which is exactly when the player lands back in the app after toggling the
 * switch. The activity result is delivered before `ON_RESUME`, so the resumed
 * read already sees the change. The injected [read] exists for tests.
 */
@Composable
fun rememberIgnoringBatteryOptimizations(
    read: (Context) -> Boolean = BackgroundStartSettings::isIgnoringBatteryOptimizations
): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick += 1
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return remember(resumeTick, context) { read(context) }
}
