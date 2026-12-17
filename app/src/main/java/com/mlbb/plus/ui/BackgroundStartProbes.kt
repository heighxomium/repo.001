package com.mlbb.plus.ui

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri

private const val MIUI_POWERKEEPER_PACKAGE = "com.miui.powerkeeper"
private const val MIUI_HIDDEN_APPS_CONFIG = "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"
private const val SAMSUNG_CHECKABLE_LIST_ACTION =
    "com.samsung.android.sm.ACTION_OPEN_CHECKABLE_LISTACTIVITY"
private const val SAMSUNG_ACTIVITY_TYPE_NEVER_SLEEPING = 2

internal data class OemProbe(
    val family: OemFamily,
    val pkg: String? = null,
    val cls: String? = null,
    val action: String? = null,
    val dataUri: String? = null,
    val addDefaultCategory: Boolean = false,
    val configureExtras: (Intent.(Context?) -> Unit)? = null
) {
    fun toIntent(context: Context?): Intent {
        val targetAction = action
        val targetPkg = pkg
        val targetCls = cls
        val targetDataUri = dataUri
        return Intent().apply {
            if (targetAction != null) {
                setAction(targetAction)
                if (addDefaultCategory) addCategory(Intent.CATEGORY_DEFAULT)
                if (targetPkg != null) setPackage(targetPkg)
            } else if (targetPkg != null && targetCls != null) {
                setClassName(targetPkg, targetCls)
            }
            if (targetDataUri != null) data = targetDataUri.toUri()
            configureExtras?.invoke(this, context)
        }
    }
}

/**
 * Vendor **autostart / auto-launch** probes, best-effort per OEM. Names and export
 * rules drift between OS versions, so unresolvable or permission-gated entries are
 * skipped automatically.
 */
internal val autostartProbes: List<OemProbe> = listOf(
    // Xiaomi / Redmi / POCO / Black Shark (MIUI / HyperOS): Security app -> Autostart.
    OemProbe(
        family = OemFamily.XIAOMI,
        pkg = "com.miui.securitycenter",
        cls = "com.miui.permcenter.autostart.AutoStartManagementActivity"
    ),
    OemProbe(
        family = OemFamily.XIAOMI,
        action = "miui.intent.action.OP_AUTO_START",
        addDefaultCategory = true
    ),
    // OPPO / realme / OnePlus (ColorOS / Realme UI / OxygenOS).
    // ColorOS 12+ often guards these with OPLUS_COMPONENT_SAFE / OPPO_COMPONENT_SAFE;
    // isActivityInfoLaunchable skips them cleanly when blocked.
    OemProbe(
        family = OemFamily.OPLUS,
        pkg = "com.oplus.battery",
        cls = "com.oplus.startupapp.view.StartupAppListActivity"
    ),
    OemProbe(
        family = OemFamily.OPLUS,
        pkg = "com.coloros.safecenter",
        cls = "com.coloros.safecenter.permission.startup.StartupAppListActivity"
    ),
    OemProbe(
        family = OemFamily.OPLUS,
        pkg = "com.coloros.safecenter",
        cls = "com.coloros.safecenter.startupapp.StartupAppListActivity"
    ),
    OemProbe(
        family = OemFamily.OPLUS,
        pkg = "com.oppo.safe",
        cls = "com.oppo.safe.permission.startup.StartupAppListActivity"
    ),
    OemProbe(
        family = OemFamily.OPLUS,
        pkg = "com.oneplus.security",
        cls = "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"
    ),
    // Vivo / iQOO (FuntouchOS / OriginOS): i Manager -> Autostart.
    OemProbe(
        family = OemFamily.VIVO,
        pkg = "com.vivo.permissionmanager",
        cls = "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"
    ),
    OemProbe(
        family = OemFamily.VIVO,
        pkg = "com.iqoo.secure",
        cls = "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"
    ),
    OemProbe(
        family = OemFamily.VIVO,
        pkg = "com.iqoo.secure",
        cls = "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"
    ),
    // Huawei (EMUI / HarmonyOS) and pre-split Honor: Phone Manager -> App launch.
    OemProbe(
        family = OemFamily.HUAWEI,
        pkg = "com.huawei.systemmanager",
        cls = "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
    ),
    OemProbe(
        family = OemFamily.HUAWEI,
        pkg = "com.huawei.systemmanager",
        cls = "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity"
    ),
    OemProbe(
        family = OemFamily.HUAWEI,
        pkg = "com.huawei.systemmanager",
        cls = "com.huawei.systemmanager.optimize.process.ProtectActivity"
    ),
    // Asus (ZenUI / ROG): Mobile Manager -> Auto-start Manager.
    OemProbe(
        family = OemFamily.ASUS,
        pkg = "com.asus.mobilemanager",
        cls = "com.asus.mobilemanager.entry.FunctionActivity",
        dataUri = "mobilemanager://function/entry/AutoStart"
    ),
    OemProbe(
        family = OemFamily.ASUS,
        pkg = "com.asus.mobilemanager",
        cls = "com.asus.mobilemanager.autostart.AutoStartActivity"
    ),
    OemProbe(
        family = OemFamily.ASUS,
        pkg = "com.asus.mobilemanager",
        cls = "com.asus.mobilemanager.entryfunction.EntryFunctionActivity"
    ),
    // Transsion (Tecno HiOS / Infinix XOS / itel). Newer builds often omit any public
    // activity and fall through cleanly to App info + OEM manual steps.
    OemProbe(
        family = OemFamily.TRANSSION,
        pkg = "com.transsion.phonemanager",
        cls = "com.itel.autobootmanager.activity.AutoBootMgrActivity"
    ),
    // Meizu (Flyme).
    OemProbe(
        family = OemFamily.MEIZU,
        pkg = "com.meizu.safe",
        cls = "com.meizu.safe.permission.SmartBGActivity"
    ),
    OemProbe(
        family = OemFamily.MEIZU,
        pkg = "com.meizu.safe",
        cls = "com.meizu.safe.permission.PermissionMainActivity"
    ),
    // LeEco / Letv.
    OemProbe(
        family = OemFamily.LETV,
        pkg = "com.letv.android.letvsafe",
        cls = "com.letv.android.letvsafe.AutobootManageActivity"
    )
)

/**
 * Vendor **background activity / battery** probes — the separate switch that gates
 * background execution on top of Android Doze.
 */
internal val backgroundStartProbes: List<OemProbe> = listOf(
    // Xiaomi / Redmi / POCO / Black Shark (MIUI / HyperOS): per-app Battery saver screen
    // ("No restrictions", "Battery saver (recommended)", "Restrict background apps"),
    // plus list-level fallbacks if a build hides the single-app entry point.
    OemProbe(
        family = OemFamily.XIAOMI,
        pkg = MIUI_POWERKEEPER_PACKAGE,
        cls = MIUI_HIDDEN_APPS_CONFIG,
        configureExtras = { ctx ->
            // HiddenAppsConfigActivity needs the target package and label to open this app's
            // Battery saver page directly rather than failing or showing an empty screen.
            if (ctx != null) {
                putExtra("package_name", ctx.packageName)
                val label = runCatching {
                    ctx.applicationInfo.loadLabel(ctx.packageManager).toString()
                }.getOrDefault(ctx.packageName)
                putExtra("package_label", label)
            }
        }
    ),
    OemProbe(
        family = OemFamily.XIAOMI,
        pkg = MIUI_POWERKEEPER_PACKAGE,
        cls = "com.miui.powerkeeper.ui.HiddenAppsContainerManagementActivity"
    ),
    OemProbe(
        family = OemFamily.XIAOMI,
        action = "miui.intent.action.POWER_HIDE_MODE_APP_LIST",
        addDefaultCategory = true
    ),
    OemProbe(
        family = OemFamily.XIAOMI,
        pkg = "com.miui.securitycenter",
        cls = "com.miui.powercenter.PowerSettings"
    ),
    // Samsung One UI: official Device Care deeplink straight to "Never sleeping apps"
    // (developer.samsung.com/mobile/app-management.html), followed by legacy Device Care
    // activity fallbacks.
    OemProbe(
        family = OemFamily.SAMSUNG,
        pkg = "com.samsung.android.lool",
        action = SAMSUNG_CHECKABLE_LIST_ACTION,
        configureExtras = { _ -> putExtra("activity_type", SAMSUNG_ACTIVITY_TYPE_NEVER_SLEEPING) }
    ),
    OemProbe(
        family = OemFamily.SAMSUNG,
        pkg = "com.samsung.android.sm",
        action = SAMSUNG_CHECKABLE_LIST_ACTION,
        configureExtras = { _ -> putExtra("activity_type", SAMSUNG_ACTIVITY_TYPE_NEVER_SLEEPING) }
    ),
    OemProbe(
        family = OemFamily.SAMSUNG,
        pkg = "com.samsung.android.sm_cn",
        action = SAMSUNG_CHECKABLE_LIST_ACTION,
        configureExtras = { _ -> putExtra("activity_type", SAMSUNG_ACTIVITY_TYPE_NEVER_SLEEPING) }
    ),
    OemProbe(
        family = OemFamily.SAMSUNG,
        pkg = "com.samsung.android.lool",
        cls = "com.samsung.android.sm.battery.ui.BatteryActivity"
    ),
    OemProbe(
        family = OemFamily.SAMSUNG,
        pkg = "com.samsung.android.lool",
        cls = "com.samsung.android.sm.ui.battery.BatteryActivity"
    ),
    OemProbe(
        family = OemFamily.SAMSUNG,
        pkg = "com.samsung.android.sm",
        cls = "com.samsung.android.sm.ui.battery.AppBatteryListActivity"
    ),
    OemProbe(
        family = OemFamily.SAMSUNG,
        pkg = "com.samsung.android.sm_cn",
        cls = "com.samsung.android.sm.ui.battery.AppBatteryListActivity"
    ),
    OemProbe(
        family = OemFamily.SAMSUNG,
        pkg = "com.samsung.android.sm",
        cls = "com.samsung.android.sm.ui.battery.BatteryActivity"
    ),
    // OPPO / realme / OnePlus (ColorOS / Realme UI / OxygenOS): battery management.
    OemProbe(
        family = OemFamily.OPLUS,
        pkg = "com.oplus.battery",
        cls = "com.oplus.powermanager.fuelgaue.PowerConsumptionActivity"
    ),
    OemProbe(
        family = OemFamily.OPLUS,
        pkg = "com.oplus.battery",
        cls = "com.oplus.battery.settings.AppBatteryManagerActivity"
    ),
    OemProbe(
        family = OemFamily.OPLUS,
        pkg = "com.coloros.oppoguardelf",
        cls = "com.coloros.powermanager.fuelgaue.PowerUsageModelActivity"
    ),
    OemProbe(
        family = OemFamily.OPLUS,
        pkg = "com.coloros.oppoguardelf",
        cls = "com.coloros.powermanager.fuelgaue.PowerConsumptionActivity"
    ),
    // Vivo / iQOO (FuntouchOS / OriginOS): high background power consumption.
    OemProbe(
        family = OemFamily.VIVO,
        pkg = "com.vivo.abe",
        cls = "com.vivo.applicationbehaviorengine.ui.ExcessivePowerManagerActivity"
    ),
    // Huawei EMUI: protected/background apps.
    OemProbe(
        family = OemFamily.HUAWEI,
        pkg = "com.huawei.systemmanager",
        cls = "com.huawei.systemmanager.optimize.process.ProtectActivity"
    ),
    // Asus (ZenUI / ROG): Power Saver settings.
    OemProbe(
        family = OemFamily.ASUS,
        pkg = "com.asus.mobilemanager",
        cls = "com.asus.mobilemanager.powersaver.PowerSaverSettings"
    ),
    // Nokia (legacy Evenwell Power Saver on Android 7–8.1 builds).
    OemProbe(
        family = OemFamily.NOKIA,
        pkg = "com.evenwell.powersaving.g3",
        cls = "com.evenwell.powersaving.g3.exception.PowerSaverExceptionActivity"
    ),
    // Meizu (Flyme): background power management.
    OemProbe(
        family = OemFamily.MEIZU,
        pkg = "com.meizu.safe",
        cls = "com.meizu.safe.permission.SmartBGActivity"
    )
)
