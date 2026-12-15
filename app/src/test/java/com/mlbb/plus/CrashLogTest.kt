package com.mlbb.plus

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mlbb.plus.ui.model.DownloadLogStore
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The crash record: what it writes, and that it always hands the crash on.
 *
 * The second half is the important one. A handler that recorded the crash and then forgot to
 * delegate would turn a visible crash into a silent restart loop, which is strictly worse than
 * having no record at all. So the delegation is tested twice: on the happy path, and with a log
 * file that cannot be written.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CrashLogTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        CrashLog.clear(context)
        DownloadLogStore.clear(context)
    }

    @Test
    fun theBlockNamesTheExceptionItsMessageAndTheTime() {
        val block = CrashLog.block(IllegalStateException("boom"), atMillis = 0)
        assertTrue("expected a timestamp header, got: $block", block.startsWith("!! crash  1970-01-01T00:00:00Z"))
        assertTrue(block.contains("java.lang.IllegalStateException: boom"))
        assertTrue("expected a frame, got: $block", block.contains("at com.mlbb.plus.CrashLogTest"))
    }

    @Test
    fun aStackIsBoundedToFortyLinesOfThreeHundredCharacters() {
        val deep = buildList {
            var error: Throwable = IllegalStateException("deep")
            repeat(200) { index ->
                error = IllegalStateException("level $index", error)
            }
            add(error)
        }.single()
        val block = CrashLog.block(deep, atMillis = 0)
        val lines = block.lines().filter { it.isNotBlank() }
        assertTrue("expected at most 41 lines, got ${lines.size}", lines.size <= 41)
        assertTrue(lines.all { it.length <= 300 }, "a stack line must stay one readable line")
    }

    @Test
    fun aStoredCrashIsReadBackAndCleared() {
        CrashLog.record(context, IllegalArgumentException("once"), atMillis = 0)
        assertTrue(CrashLog.read(context).contains("IllegalArgumentException: once"))

        CrashLog.record(context, IllegalArgumentException("twice"), atMillis = 0)
        val read = CrashLog.read(context)
        assertTrue(read.contains("twice"))
        // The newest crash replaces the oldest: a crash loop repeats itself, and three copies would
        // push the download log out of the diagnostics blob for nothing.
        assertFalse("only the newest crash is kept", read.contains("once"))

        CrashLog.clear(context)
        assertEquals("", CrashLog.read(context))
    }

    @Test
    fun nothingCrashedYetReadsAsEmpty() {
        assertEquals("", CrashLog.read(context))
    }

    @Test
    fun theHandlerRecordsAndThenDelegatesExactlyOnce() {
        val delegated = mutableListOf<Throwable>()
        val handler = CrashLog.handler(context) { _, throwable -> delegated += throwable }
        val crash = RuntimeException("handled")

        handler.uncaughtException(Thread.currentThread(), crash)

        assertEquals(listOf(crash), delegated)
        assertTrue(CrashLog.read(context).contains("RuntimeException: handled"))
    }

    @Test
    fun theCrashAlsoLeavesOneMarkerLineInTheDownloadLog() {
        val handler = CrashLog.handler(context) { _, _ -> }
        handler.uncaughtException(Thread.currentThread(), IllegalStateException("mid-download"))

        val lines = DownloadLogStore.read(context)
        assertEquals(1, lines.size)
        assertTrue(lines.single().text.startsWith("!! crash  java.lang.IllegalStateException: mid-download"))
        // The stack belongs in its own file: the ring keeps 300 lines and would evict a trace.
        assertFalse(
            "the stack must not be squeezed into the download ring",
            DownloadLogStore.read(context).any { it.text.contains("at com.mlbb.plus") }
        )
    }

    @Test
    fun aHandlerThatCannotWriteStillDelegates() {
        // A directory where the file should be: every write throws. The crash must still reach
        // Android's handler, or the app would appear to hang instead of crashing.
        File(context.filesDir, CrashLog.FILE_NAME).mkdirs()
        val delegated = mutableListOf<Throwable>()
        val handler = CrashLog.handler(context) { _, throwable -> delegated += throwable }
        val crash = RuntimeException("unwritable")

        handler.uncaughtException(Thread.currentThread(), crash)

        assertEquals(1, delegated.size)
        File(context.filesDir, CrashLog.FILE_NAME).deleteRecursively()
    }
}
