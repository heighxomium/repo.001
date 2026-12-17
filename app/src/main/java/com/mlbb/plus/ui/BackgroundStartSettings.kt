package com.mlbb.plus.ui

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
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
import java.util.Locale

/**
 * Deep-links to the device's background-autostart / battery-optimization settings.
 *
 * Why: OEM battery managers (MIUI/HyperOS, ColorOS/Realme UI/OxygenOS, FuntouchOS/OriginOS,
 * EMUI/HarmonyOS, MagicOS, One UI, HiOS/XOS, ZenUI, Flyme) kill foreground services — the
 * floating guide — unless the player separately enables "Autostart" / "Allow background
 * activity" / "Never sleeping apps" for this app. There is no public API to read or flip
 * those vendor switches, so the setup cards deep-link the player to the best accessible
 * screen instead.
 *
 * Two deep-link chains, because on MIUI/HyperOS (and several other ROMs) the switches live
 * on separate screens: [resolveAutostart] / [launchAutostart] open the vendor **Autostart /
 * auto-launch** page, [resolveBackgroundStart] / [launchBackgroundStart] open the vendor
 * **Background autostart / battery** page.
 *
 * Robustness guarantees:
 *  1. **Device-first ordering:** [detectedOemFamily] inspects `Build.MANUFACTURER` and
 *     `Build.BRAND` (covering sub-brands like Redmi/POCO/BlackShark, realme/OnePlus, iQOO,
 *     Tecno/Infinix/itel) and moves that OEM's probes ahead of the rest without dropping
 *     fallbacks (helpful on rebrands or custom ROMs).
 *  2. **Pre-flight launchability check:** [isActivityInfoLaunchable] verifies the resolved
 *     activity is enabled, its application is enabled, `exported == true`, and any required
 *     permission is either absent or held — skipping signature-protected ColorOS/EMUI pages
 *     before attempting to start them.
 *  3. **Ordered launch cascade:** [launchAutostart] / [launchBackgroundStart] iterate
 *     through every launchable candidate, falling through from a runtime-blocked OEM screen
 *     to the next OEM screen, then Android's battery-optimization list (background chain
 *     only), and finally the app's own details page ([Settings.ACTION_APPLICATION_DETAILS_SETTINGS]).
 *
 * Play-policy note: the direct request dialog
 * [Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS] is deliberately NOT used.
 * That permission is restricted by Google Play (only core-function apps qualify);
 * redirecting the player to system settings achieves the same result without it.
 *
 * Android 11+ package visibility: resolving the vendor components and implicit actions
 * requires matching `<queries>` entries in AndroidManifest.xml — without them
 * `resolveActivity` returns null for OEM packages and every device falls through to the
 * generic battery/app-info page.
 */

/** OEM family used to prioritize deep-link probes and tailor manual fallback copy. */
enum class OemFamily {
    XIAOMI,
    OPLUS,
    VIVO,
    HUAWEI,
    HONOR,
    SAMSUNG,
    ASUS,
    TRANSSION,
    MEIZU,
    NOKIA,
    LETV
}

/** One resolved settings screen, so the UI can tailor its instructions. */
data class BackgroundStartScreen(
    val intent: Intent,
    /** True when the probe matched a vendor autostart/battery screen. */
    val isOemAutostartScreen: Boolean
)

object BackgroundStartSettings {

    /**
     * Identifies the device's OEM family from `manufacturer` and `brand` (case-insensitive).
     * Returns `null` for stock/unlisted vendors (e.g. Pixel, Motorola, Nothing).
     */
    fun detectedOemFamily(
        manufacturer: String = Build.MANUFACTURER,
        brand: String = Build.BRAND
    ): OemFamily? {
        val tokens = listOf(brand, manufacturer).map { it.trim().lowercase(Locale.ROOT) }
        for (token in tokens) {
            when (token) {
                "xiaomi", "redmi", "poco", "blackshark" -> return OemFamily.XIAOMI
                "oppo", "realme", "oneplus" -> return OemFamily.OPLUS
                "vivo", "iqoo" -> return OemFamily.VIVO
                "honor" -> return OemFamily.HONOR
                "huawei" -> return OemFamily.HUAWEI
                "samsung" -> return OemFamily.SAMSUNG
                "asus" -> return OemFamily.ASUS
                "tecno", "infinix", "itel" -> return OemFamily.TRANSSION
                "meizu" -> return OemFamily.MEIZU
                "nokia", "hmd", "hmd global" -> return OemFamily.NOKIA
                "letv", "leeco" -> return OemFamily.LETV
            }
        }
        return null
    }

    /** Moves the current device's matching probes first, keeping all others as fallbacks. */
    private fun orderProbesForDevice(
        probes: List<OemProbe>,
        manufacturer: String,
        brand: String
    ): List<OemProbe> {
        val detected = detectedOemFamily(manufacturer, brand) ?: return probes
        val preferredFamilies = when (detected) {
            // Pre-split Honor ROMs shipped Huawei's System Manager package.
            OemFamily.HONOR -> setOf(OemFamily.HONOR, OemFamily.HUAWEI)
            else -> setOf(detected)
        }
        val (preferred, rest) = probes.partition { it.family in preferredFamilies }
        return preferred + rest
    }

    /** The autostart probe intents in preference order (visible for tests). */
    internal fun autostartIntents(
        manufacturer: String = Build.MANUFACTURER,
        brand: String = Build.BRAND
    ): List<Intent> =
        orderProbesForDevice(autostartProbes, manufacturer, brand).map { it.toIntent(context = null) }

    /** The background-activity/battery probe intents in preference order (visible for tests). */
    internal fun backgroundStartIntents(
        context: Context? = null,
        manufacturer: String = Build.MANUFACTURER,
        brand: String = Build.BRAND
    ): List<Intent> =
        orderProbesForDevice(backgroundStartProbes, manufacturer, brand).map { it.toIntent(context) }

    /** Android's battery-optimization list (settings redirect, Play-safe). */
    internal fun batteryOptimizationListIntent(): Intent =
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

    /** Terminal fallback: this app's own details page (battery + permissions). */
    internal fun appDetailsIntent(context: Context): Intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    )

    /**
     * Ordered **autostart** candidates for this device: every launchable vendor autostart
     * screen, ending with the app's details page (no platform action exists for the OEM
     * autostart switch). Always non-empty.
     */
    fun autostartCandidates(context: Context): List<BackgroundStartScreen> =
        collectCandidates(context, autostartIntents(), ::isLaunchableByPackageManager, withBatteryFallback = false)

    /**
     * Ordered **background activity / battery** candidates for this device: every launchable
     * vendor screen, then Android's battery-optimization list if launchable, ending with the
     * app's details page. Always non-empty.
     */
    fun backgroundStartCandidates(context: Context): List<BackgroundStartScreen> =
        collectCandidates(
            context,
            backgroundStartIntents(context),
            ::isLaunchableByPackageManager,
            withBatteryFallback = true
        )

    /**
     * Picks the best **autostart** screen for this device: the first vendor autostart
     * screen that actually resolves and is launchable, else the app's details page.
     * The returned intent is always safe to attempt.
     */
    fun resolveAutostart(context: Context): BackgroundStartScreen =
        autostartCandidates(context).first()

    /**
     * Picks the best **background activity / battery** screen: the first vendor screen
     * that resolves and is launchable, else Android's battery-optimization list, else the
     * app's details page. The returned intent is always safe to attempt.
     */
    fun resolveBackgroundStart(context: Context): BackgroundStartScreen =
        backgroundStartCandidates(context).first()

    /**
     * Launches the first **autostart** candidate that does not throw synchronously, falling
     * through every remaining OEM screen down to App info.
     */
    fun launchAutostart(
        context: Context,
        launch: (Intent) -> Unit = { context.startActivity(it) }
    ): BackgroundStartScreen = launchFirst(autostartCandidates(context), launch)

    /**
     * Launches the first **background activity / battery** candidate that does not throw
     * synchronously, falling through remaining OEM screens, Android's battery list, and
     * App info.
     */
    fun launchBackgroundStart(
        context: Context,
        launch: (Intent) -> Unit = { context.startActivity(it) }
    ): BackgroundStartScreen = launchFirst(backgroundStartCandidates(context), launch)

    internal fun launchFirst(
        candidates: List<BackgroundStartScreen>,
        launch: (Intent) -> Unit
    ): BackgroundStartScreen {
        for (candidate in candidates) {
            try {
                launch(candidate.intent)
                return candidate
            } catch (_: RuntimeException) {
                // Continue down the fallback chain (e.g. SecurityException or ActivityNotFoundException).
            }
        }
        return candidates.last()
    }

    internal fun pick(
        context: Context,
        probes: List<Intent>,
        isResolvable: (Context, Intent) -> Boolean,
        withBatteryFallback: Boolean
    ): BackgroundStartScreen =
        collectCandidates(context, probes, isResolvable, withBatteryFallback).first()

    internal fun collectCandidates(
        context: Context,
        probes: List<Intent>,
        isResolvable: (Context, Intent) -> Boolean,
        withBatteryFallback: Boolean
    ): List<BackgroundStartScreen> = buildList {
        for (intent in probes) {
            if (isResolvable(context, intent)) {
                add(BackgroundStartScreen(intent, isOemAutostartScreen = true))
            }
        }
        if (withBatteryFallback) {
            val battery = batteryOptimizationListIntent()
            if (isResolvable(context, battery)) {
                add(BackgroundStartScreen(battery, isOemAutostartScreen = false))
            }
        }
        // Terminal fallback: system settings handles this action on every build,
        // so it is appended without a guard.
        add(BackgroundStartScreen(appDetailsIntent(context), isOemAutostartScreen = false))
    }

    /**
     * Checks whether a resolved [ActivityInfo] can actually be launched by a third-party app:
     * enabled component, enabled host app, exported, and no unheld permission gate.
     */
    internal fun isActivityInfoLaunchable(
        activityInfo: ActivityInfo?,
        hasPermission: (String) -> Boolean
    ): Boolean {
        if (activityInfo == null) return false
        if (!activityInfo.enabled) return false
        if (activityInfo.applicationInfo?.enabled == false) return false
        if (!activityInfo.exported) return false
        val requiredPermission = activityInfo.permission
        return requiredPermission.isNullOrEmpty() || hasPermission(requiredPermission)
    }

    /** [PackageManager.resolveActivity] + export/permission guard used by candidate collection. */
    private fun isLaunchableByPackageManager(context: Context, intent: Intent): Boolean {
        val info = resolveActivityCompat(context.packageManager, intent) ?: return false
        return isActivityInfoLaunchable(info.activityInfo) { permission ->
            runCatching {
                context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
        }
    }

    private fun resolveActivityCompat(pm: PackageManager, intent: Intent): ResolveInfo? {
        // Implicit intents need MATCH_DEFAULT_ONLY to mirror startActivity(); explicit components
        // omit it so exported vendor activities lacking CATEGORY_DEFAULT still resolve.
        val flags = if (intent.component != null) 0 else PackageManager.MATCH_DEFAULT_ONLY
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.resolveActivity(intent, flags)
            }
        }.getOrNull()
    }

    /**
     * Whether the app is exempt from standard battery optimizations. Note this
     * reads the platform whitelist only — vendor autostart switches are invisible
     * to public APIs — so the UI treats it as a hint, not a guarantee.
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
