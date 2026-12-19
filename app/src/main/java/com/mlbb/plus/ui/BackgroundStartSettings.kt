package com.mlbb.plus.ui

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.util.Locale

/**
 * Deep-links to the device's OEM **Autostart / auto-launch** settings.
 *
 * Why: OEM managers (MIUI/HyperOS, ColorOS/Realme UI/OxygenOS, FuntouchOS/OriginOS,
 * EMUI/HarmonyOS, MagicOS, HiOS/XOS, ZenUI, Flyme) own the auto-launch switch. There is no
 * public API to read or flip those vendor switches, so the setup card deep-links the player
 * to the best accessible screen instead.
 *
 * Robustness guarantees:
 *  1. **Device-first ordering:** [detectedOemFamily] inspects `Build.MANUFACTURER` and
 *     `Build.BRAND` so matching OEM screens are probed first.
 *  2. **Launchability check:** [isActivityInfoLaunchable] verifies the resolved activity is
 *     enabled, its host app is enabled, it is exported, and no unheld permission guards it
 *     (skipping ColorOS/MIUI components that throw `SecurityException` on newer builds).
 *  3. **Ordered launch cascade:** [launchAutostart] iterates launchable candidates; if an
 *     OEM screen throws synchronously (e.g. `SecurityException`), it automatically falls
 *     through to the next OEM screen and finally the app's own details page
 *     ([Settings.ACTION_APPLICATION_DETAILS_SETTINGS]).
 *
 * Android 11+ package visibility: resolving the vendor components and implicit actions
 * requires matching `<queries>` entries in AndroidManifest.xml — without them
 * `resolveActivity` returns null for OEM packages and every device falls through to the
 * generic app-info page.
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
    /** True when the probe matched a vendor autostart screen. */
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

    /** Terminal fallback: this app's own details page (permissions). */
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
        collectCandidates(context, autostartIntents(), ::isLaunchableByPackageManager)

    /**
     * Picks the best **autostart** screen for this device: the first vendor autostart
     * screen that actually resolves and is launchable, else the app's details page.
     * The returned intent is always safe to attempt.
     */
    fun resolveAutostart(context: Context): BackgroundStartScreen =
        autostartCandidates(context).first()

    /**
     * Launches the first **autostart** candidate that does not throw synchronously, falling
     * through every remaining OEM screen down to App info.
     */
    fun launchAutostart(
        context: Context,
        launch: (Intent) -> Unit = { context.startActivity(it) }
    ): BackgroundStartScreen = launchFirst(autostartCandidates(context), launch)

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
        isResolvable: (Context, Intent) -> Boolean
    ): BackgroundStartScreen =
        collectCandidates(context, probes, isResolvable).first()

    internal fun collectCandidates(
        context: Context,
        probes: List<Intent>,
        isResolvable: (Context, Intent) -> Boolean
    ): List<BackgroundStartScreen> = buildList {
        for (intent in probes) {
            if (isResolvable(context, intent)) {
                add(BackgroundStartScreen(intent, isOemAutostartScreen = true))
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
}
