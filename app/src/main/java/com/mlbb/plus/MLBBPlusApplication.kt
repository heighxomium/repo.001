package com.mlbb.plus

import android.app.Application
import com.mlbb.plus.security.IntegrityGuard
import com.mlbb.plus.security.Sentinel

/**
 * First gate of the launch path.
 *
 * Layered like the apps that survive modding scenes: the native sentinel
 * aborts inside `System.loadLibrary` if the build was re-signed or renamed,
 * then the Kotlin gate repeats the decision. An attacker must patch both layers
 * (binary *and* smali), and both layers fail open on ambiguity so an honest
 * device is never locked out. See support/docs/main/hardening.md §5.
 *
 * Robolectric instantiates this class for every JVM test, so `onCreate` must
 * stay side-effect-free for debug builds: [Sentinel.arm] no-ops there and
 * [IntegrityGuard.assertUntampered] only refuses build findings, which an
 * honest debug build cannot produce.
 */
class MLBBPlusApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        Sentinel.arm()
        IntegrityGuard.assertUntampered(this)
        // A crash on a player's phone is otherwise only on that phone's logcat. Armed after the
        // gate (a refused build dies before it can record anything) and only for a build that is
        // not debuggable: a developer's crash is already on their own logcat, and this class has
        // to stay side-effect-free under Robolectric. The handler always delegates, so Android's
        // own crash handling is untouched either way.
        if (!BuildConfig.DEBUG) CrashLog.install(this)
    }
}
