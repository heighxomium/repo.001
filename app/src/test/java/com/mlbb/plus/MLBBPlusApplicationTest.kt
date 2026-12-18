package com.mlbb.plus

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [MLBBPlusApplication] as Robolectric sees it: the manifest wires this class as the Application,
 * so its `onCreate` is the first gate of the launch path — and it has to stay side-effect-free
 * for a debug build, because every JVM test in this suite instantiates it.
 *
 * The three layers it composes are each pinned where they live: [Sentinel]'s arm policy in
 * `SentinelTest`, the integrity verdict in `IntegrityPolicyTest`, and the crash record itself in
 * `CrashLogTest`. What only this file can pin is the Application contract: the right class, and a
 * re-run of the whole gate that changes nothing an honest debug build can observe.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MLBBPlusApplicationTest {

    @Test
    fun theManifestWiresTheLaunchGateAsTheApplication() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertTrue(
            "Robolectric must instantiate the real application class so onCreate runs for every test",
            app is MLBBPlusApplication
        )
    }

    @Test
    fun runningTheWholeGateAgainLeavesADebugBuildUntouched() {
        val app = ApplicationProvider.getApplicationContext<Application>() as MLBBPlusApplication
        val handlerBefore = Thread.getDefaultUncaughtExceptionHandler()

        // The full launch path once more: Sentinel.arm no-ops (buildKind is DEBUG here), the
        // integrity assertion refuses only build findings an honest debug build cannot produce,
        // and CrashLog.install is gated on !BuildConfig.DEBUG — so no default handler swap.
        app.onCreate()

        assertSame(
            "a debug build must never install the crash handler, not even on a second onCreate",
            handlerBefore,
            Thread.getDefaultUncaughtExceptionHandler()
        )
    }
}
