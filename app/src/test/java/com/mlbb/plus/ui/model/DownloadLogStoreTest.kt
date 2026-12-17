package com.mlbb.plus.ui.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The download log's memory on disk.
 *
 * The point of the file is that the log outlives the screen: a download fails, the player leaves
 * Settings (or the Activity is recreated to apply a generation), and the evidence is what they come
 * back for. So these tests are about surviving, not about the format.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DownloadLogStoreTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        DownloadLogStore.clear(context)
    }

    @Test
    fun aLineComesBackAfterTheScreenThatWroteItIsGone() {
        DownloadLogStore.append(context, DatasetLogLine("00:00.0  start  hello", DatasetLogLine.Level.INFO))
        DownloadLogStore.append(context, DatasetLogLine("00:01.2  done   finished", DatasetLogLine.Level.SUCCESS))

        // A fresh read is what the card does on expand: nothing in memory, everything from disk.
        val read = DownloadLogStore.read(context)
        assertEquals(listOf("00:00.0  start  hello", "00:01.2  done   finished"), read.map { it.text })
        assertEquals(listOf(DatasetLogLine.Level.INFO, DatasetLogLine.Level.SUCCESS), read.map { it.level })
    }

    @Test
    fun everyLevelRoundTripsIncludingTheFileLevel() {
        DatasetLogLine.Level.entries.forEach { level ->
            DownloadLogStore.append(context, DatasetLogLine("line ${level.name}", level))
        }
        assertEquals(
            DatasetLogLine.Level.entries.toList(),
            DownloadLogStore.read(context).map { it.level }
        )
    }

    @Test
    fun readingKeepsOnlyTheNewestLinesOnceTheFileIsFull() {
        repeat(DownloadLogStore.MAX_LINES + 25) { index ->
            DownloadLogStore.append(context, DatasetLogLine("line $index"))
        }
        val read = DownloadLogStore.read(context)
        assertEquals(DownloadLogStore.MAX_LINES, read.size)
        assertEquals("line 25", read.first().text)
        assertEquals("line ${DownloadLogStore.MAX_LINES + 24}", read.last().text)
    }

    @Test
    fun theFileIsTrimmedInsteadOfGrowingWithoutLimit() {
        val filler = "x".repeat(120)
        repeat(900) { index -> DownloadLogStore.append(context, DatasetLogLine("line $index $filler")) }
        val file = File(context.filesDir, "download-log.txt")
        assertTrue("log file grew to ${file.length()} bytes", file.length() <= 80L * 1024)
        assertTrue(DownloadLogStore.read(context).size <= DownloadLogStore.MAX_LINES)
    }

    @Test
    fun aCorruptFileReadsAsEmptyAndIsNotAllowedToCrashADownload() {
        File(context.filesDir, "download-log.txt").writeText("\u0000nonsense\tnot a level\n42\tbroken\n")
        assertEquals(emptyList<DatasetLogLine>(), DownloadLogStore.read(context))
    }

    @Test
    fun aLineWithoutALevelIsSkippedRatherThanGuessed() {
        DownloadLogStore.append(context, DatasetLogLine("00:00.0  start  kept"))
        File(context.filesDir, "download-log.txt").appendText("garbage with no separator\n")
        assertEquals(listOf("00:00.0  start  kept"), DownloadLogStore.read(context).map { it.text })
    }

    @Test
    fun multilineAndTabContainingTextRoundTripsAsOneLine() {
        DownloadLogStore.append(
            context,
            DatasetLogLine("first line\nsecond line\r\nthird\tcolumn", DatasetLogLine.Level.ERROR)
        )
        val read = DownloadLogStore.read(context)
        assertEquals(1, read.size)
        assertEquals(DatasetLogLine.Level.ERROR, read.single().level)
        assertEquals("first line second line third column", read.single().text)
    }

    @Test
    fun clearingRemovesTheFileAndIsIdempotent() {
        DownloadLogStore.append(context, DatasetLogLine("anything"))
        DownloadLogStore.clear(context)
        DownloadLogStore.clear(context)
        assertEquals(emptyList<DatasetLogLine>(), DownloadLogStore.read(context))
    }
}
