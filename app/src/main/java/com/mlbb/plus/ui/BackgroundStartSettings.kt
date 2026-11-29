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
 * Resolution order ([resolve]):
 *  1. OEM "Autostart / App launch / Background power" screens. Each probe targets
 *     a known component of the vendor's security/battery app; every probe is
 *     checked with [PackageManager.resolveActivity] first, so on devices without
 *     that vendor app (or where the vendor renamed the screen) the probe is
 *     skipped harmlessly - a wrong guess can never crash or open a wrong app.
 *  2. Android's own battery-optimization list ([Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS]),
 *     where the app can be set to unrestricted.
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
     * Vendor security/battery components with a per-app autostart or battery
     * screen, best-effort per vendor. Names drift between vendor builds, which
     * is fine: unresolvable probes are skipped (see the class doc).
     */
    private val oemComponentProbes: List<Pair<String, String>> = listOf(
        // Xiaomi MIUI / HyperOS: Security app -> Autostart.
        "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
        // Oppo / realme ColorOS: Battery -> App quick freeze, and the older SafeCenter.
        "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
        "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
        "com.oppo.safe" to "com.oppo.safe.permission.startup.StartupAppListActivity",
        // Vivo FuntouchOS / OriginOS: i Manager -> Background power management.
        "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
        "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
        "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
        // Huawei EMUI / HarmonyOS: Phone Manager -> App launch.
        "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        "com.huawei.systemmanager" to "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity",
        "com.huawei.systemmanager" to "com.huawei.systemmanager.optimize.process.ProtectActivity",
        // Samsung One UI: Device Care / Smart Manager app battery list.
        "com.samsung.android.sm" to "com.samsung.android.sm.ui.battery.AppBatteryListActivity",
        "com.samsung.android.sm_cn" to "com.samsung.android.sm.ui.battery.AppBatteryListActivity",
        // OnePlus OxygenOS: Battery -> App battery usage (older builds: Chain launch).
        "com.oneplus.security" to "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity",
        // Asus ZenUI: Mobile Manager -> Autostart / allowed apps.
        "com.asus.mobilemanager" to "com.asus.mobilemanager.autostart.AutoStartActivity",
        "com.asus.mobilemanager" to "com.asus.mobilemanager.entryfunction.EntryFunctionActivity"
    )

    /** The OEM probe intents in preference order (visible for tests). */
    internal fun oemAutostartIntents(): List<Intent> =
        oemComponentProbes.map { (pkg, cls) -> Intent().setClassName(pkg, cls) }

    /** Android's battery-optimization list (settings redirect, Play-safe). */
    internal fun batteryOptimizationListIntent(): Intent =
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

    /** Terminal fallback: this app's own details page (battery + permissions). */
    internal fun appDetailsIntent(context: Context): Intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    )

    /**
     * Picks the best screen for this device: the first OEM autostart screen that
     * actually resolves, else the battery-optimization list, else the app's
     * details page. The returned intent is always safe to start.
     */
    fun resolve(context: Context): BackgroundStartScreen =
        pick(context, ::isResolvableByPackageManager)

    internal fun pick(
        context: Context,
        isResolvable: (Context, Intent) -> Boolean
    ): BackgroundStartScreen {
        for (intent in oemAutostartIntents()) {
            if (isResolvable(context, intent)) {
                return BackgroundStartScreen(intent, isOemAutostartScreen = true)
            }
        }
        val battery = batteryOptimizationListIntent()
        if (isResolvable(context, battery)) {
            return BackgroundStartScreen(battery, isOemAutostartScreen = false)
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
