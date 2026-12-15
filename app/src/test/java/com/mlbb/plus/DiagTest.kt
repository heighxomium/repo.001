package com.mlbb.plus

import android.util.Log
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/**
 * The logging facade: one tag per area, a level that means something, and a message that is only
 * built when it is going to be written.
 *
 * The release half of this — that `Log.v`/`Log.d` are gone from a release APK — is a proguard rule
 * and can only be proved by a release build; `support/scripts/tests/test_diag_logging.py` pins the rule's
 * shape, and `support/docs/main/hardening.md` says where the proof lives.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DiagTest {
    @Before
    fun setUp() {
        ShadowLog.clear()
    }

    @Test
    fun eachAreaCarriesItsOwnTagAndNothingInventsAThird() {
        Diag.data.i { "data" }
        Diag.overlay.i { "overlay" }
        Diag.dataset.i { "dataset" }

        assertEquals(listOf("GameData"), ShadowLog.getLogsForTag("GameData").map { it.tag })
        assertEquals(listOf("Overlay"), ShadowLog.getLogsForTag("Overlay").map { it.tag })
        assertEquals(listOf("Dataset"), ShadowLog.getLogsForTag("Dataset").map { it.tag })
    }

    @Test
    fun theLevelsMapToTheLogcatLevelsTheyClaim() {
        Diag.data.i { "info" }
        Diag.data.w { "warn" }
        Diag.data.e { "error" }

        assertEquals(Log.INFO, ShadowLog.getLogsForTag("GameData")[0].type)
        assertEquals(Log.WARN, ShadowLog.getLogsForTag("GameData")[1].type)
        assertEquals(Log.ERROR, ShadowLog.getLogsForTag("GameData")[2].type)
    }

    @Test
    fun anErrorKeepsItsThrowable() {
        val failure = IllegalStateException("boom")
        Diag.data.e(failure) { "parse failed" }

        val line = ShadowLog.getLogsForTag("GameData").single()
        assertEquals("parse failed", line.msg)
        assertNotNull("an error without its stack trace is half a report", line.throwable)
        assertEquals("boom", line.throwable.message)
    }

    @Test
    fun aWarningWithoutAThrowableDoesNotInventOne() {
        Diag.overlay.w { "skipped" }
        assertNull(ShadowLog.getLogsForTag("Overlay").single().throwable)
    }

    @Test
    fun theMessageIsOnlyBuiltWhenTheLineIsWritten() {
        var built = 0
        Diag.data.i {
            built++
            "counted"
        }
        assertEquals(1, built)
        assertEquals("counted", ShadowLog.getLogsForTag("GameData").single().msg)
    }

    @Test
    fun debugLinesStillReachLogcatInADebugBuild() {
        // The guard is `BuildConfig.DEBUG`, which is true for the build these tests run against:
        // that is the point. In a release build the branch folds away and R8 deletes the call.
        assertTrue("these tests must run against a debuggable build", BuildConfig.DEBUG)
        Diag.dataset.d { "trace" }
        assertEquals(Log.DEBUG, ShadowLog.getLogsForTag("Dataset").single().type)
    }
}
