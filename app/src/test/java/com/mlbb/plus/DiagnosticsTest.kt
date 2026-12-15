package com.mlbb.plus

import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.mlbb.plus.ui.model.DatasetLogLine
import com.mlbb.plus.ui.model.DownloadLogStore
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The blob a player pastes into a report. Three things matter: it says enough to identify the
 * build, it carries the two logs, and it stays a clipboard entry rather than a file dump.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DiagnosticsTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        DownloadLogStore.clear(context)
        CrashLog.clear(context)
    }

    @Test
    fun theHeaderIdentifiesTheBuildAndTheDevice() {
        val text = Diagnostics.text(context, verdict = null, atMillis = 0)
        assertTrue(text.startsWith("MLBB Plus diagnostics\ngenerated   1970-01-01T00:00:00Z"))
        assertTrue(text.contains("app         "))
        assertTrue(text.contains("debuggable="))
        assertTrue(text.contains("device      ${Build.MANUFACTURER} ${Build.MODEL}"))
        assertTrue(text.contains("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"))
    }

    @Test
    fun anUncheckedBuildSaysSoInsteadOfImplyingItIsVerified() {
        assertTrue(Diagnostics.text(context, verdict = null, atMillis = 0).contains("integrity   not checked"))
        assertTrue(
            Diagnostics.text(context, verdict = "VERIFIED/UPLOAD_KEY", atMillis = 0)
                .contains("integrity   VERIFIED/UPLOAD_KEY")
        )
        // A report from a modified copy should say so before anyone spends a day on the wrong theory.
        assertTrue(
            Diagnostics.text(context, verdict = "RESIGNED_BUILD/SIGNING_KEY_MISMATCH", atMillis = 0)
                .contains("RESIGNED_BUILD")
        )
    }

    @Test
    fun bothLogsAreIncludedAndSayWhenTheyHaveNothing() {
        val empty = Diagnostics.text(context, atMillis = 0)
        assertTrue(empty.contains("--- download log (newest last) ---\n(empty)"))
        assertTrue(empty.contains("--- last crash ---\n(none recorded)"))

        DownloadLogStore.append(
            context,
            DatasetLogLine(text = "00:01.2  file   1/75  heroes/obsidia.json  41 KB  812 ms", level = DatasetLogLine.Level.INFO)
        )
        CrashLog.record(context, IllegalStateException("kaboom"), atMillis = 0)

        val text = Diagnostics.text(context, atMillis = 0)
        assertTrue(text.contains("heroes/obsidia.json"))
        assertTrue(text.contains("IllegalStateException: kaboom"))
        assertFalse(text.contains("(empty)"))
        assertFalse(text.contains("(none recorded)"))
    }

    @Test
    fun aLongLogIsCutFromTheFrontSoTheNewestRunSurvives() {
        repeat(60) { index ->
            DownloadLogStore.append(
                context,
                DatasetLogLine(text = "line $index " + "x".repeat(400), level = DatasetLogLine.Level.INFO)
            )
        }
        val text = Diagnostics.text(context, atMillis = 0)
        assertTrue("expected a truncation marker", text.contains("characters dropped"))
        assertTrue("the newest line must survive", text.contains("line 59"))
        assertFalse("the oldest lines are the ones to drop", text.contains("line 0 "))
    }

    @Test
    fun theBlobStaysAClipboardEntry() {
        repeat(300) { index ->
            DownloadLogStore.append(
                context,
                DatasetLogLine(text = "$index " + "y".repeat(200), level = DatasetLogLine.Level.INFO)
            )
        }
        CrashLog.record(context, IllegalStateException("z".repeat(5_000)), atMillis = 0)
        val text = Diagnostics.text(context, atMillis = 0)
        assertTrue("${text.length} characters", text.length <= Diagnostics.MAX_CHARS)
    }

    @Test
    fun noAccountIdentityCanReachTheBlob() {
        val text = Diagnostics.text(context, verdict = "VERIFIED/UPLOAD_KEY", atMillis = 0)
        // The signature takes a context and a verdict string; there is no account to leak, and this
        // test is the reminder not to add one.
        assertFalse(text.contains("@"))
        assertFalse(text.lowercase().contains("bearer"))
        assertFalse(text.lowercase().contains("token"))
        assertFalse(text.contains("supabase"))
    }
}
