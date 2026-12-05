package com.mlbb.plus.security

import android.content.Context
import com.scottyab.rootbeer.RootBeer

/**
 * Root detection through RootBeer (com.scottyab:rootbeer-lib).
 *
 * RootBeer answers one boolean. For the Settings diagnostics the app shows *which*
 * indicator fired (su binary, Magisk app, test-keys firmware...), so each check is
 * asked separately and the answer is kept as evidence. All of this does disk I/O and
 * package-manager lookups; call [detect] off the main thread (the ViewModel does).
 *
 * Advisory only: a fan guide for a mobile game has no secret worth protecting by
 * refusing to run, and killing the app would punish rooted players who use Magisk
 * modules for unrelated reasons. The verdict is reported, never enforced.
 *
 * Evidence strings are fixed labels written here, never RootBeer output: the report is
 * cached in SharedPreferences and shown in Settings, so it must not leak environment
 * details (absolute paths, installed package names) or exceed a one-line UI row.
 */
class RootDetector(context: Context) {

    private val rootBeer = RootBeer(context.applicationContext).apply { setLogging(false) }

    /** Runs every RootBeer indicator and returns the fixed label of each one that fired. */
    fun detect(): List<String> = buildList {
        runCheck("root management app (SuperSU / Magisk / ...)", rootBeer::detectRootManagementApps)
        runCheck("dangerous app (Xposed / Lucky Patcher / ...)", rootBeer::detectPotentiallyDangerousApps)
        runCheck("root cloaking app", rootBeer::detectRootCloakingApps)
        runCheck("su binary on disk", rootBeer::checkForSuBinary)
        runCheck("magisk binary on PATH", rootBeer::checkForMagiskBinary)
        runCheck("su found via 'which su'", rootBeer::checkSuExists)
        runCheck("test-keys firmware", rootBeer::detectTestKeys)
        runCheck("dangerous build props (ro.debuggable / ro.secure)", rootBeer::checkForDangerousProps)
        runCheck("read-write /system partition", rootBeer::checkForRWPaths)
        runCheck("native su check", rootBeer::checkForRootNative)
    }

    /**
     * RootBeer logs package names and su paths to logcat; logging is switched off in
     * the constructor so a release build does not narrate its own hardening. A native
     * library that failed to load makes the native check pass silently, so this is
     * exposed for anyone debugging that on a specific device/ABI.
     */
    fun isNativeLibraryLoaded(): Boolean = runCatching { rootBeer.canLoadNativeLibrary() }.getOrDefault(false)

    private fun MutableList<String>.runCheck(label: String, check: () -> Boolean) {
        val fired = runCatching { check() }.getOrDefault(false)
        if (fired) add(label)
    }
}
