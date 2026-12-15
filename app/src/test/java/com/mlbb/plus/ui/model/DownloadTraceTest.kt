package com.mlbb.plus.ui.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The download log's line format.
 *
 * These are the numbers a player reads in a bug report, so they are pinned here rather than
 * eyeballed on a device: a log whose durations silently become `0.0 s` is worse than no log,
 * because it looks like an answer.
 */
class DownloadTraceTest {
    @Test
    fun elapsedIsMinutesSecondsAndTenths() {
        assertEquals("00:00.0", DownloadTrace.elapsed(0))
        assertEquals("00:00.0", DownloadTrace.elapsed(99))
        assertEquals("00:01.2", DownloadTrace.elapsed(1234))
        assertEquals("00:59.9", DownloadTrace.elapsed(59_999))
        assertEquals("01:00.0", DownloadTrace.elapsed(60_000))
        assertEquals("41:03.4", DownloadTrace.elapsed(41 * 60_000 + 3_400))
    }

    @Test
    fun elapsedGrowsAnHoursColumnInsteadOfLosingTheHours() {
        assertEquals("1:00:00.0", DownloadTrace.elapsed(3_600_000))
    }

    @Test
    fun aNegativeElapsedIsClampedRatherThanPrinted() {
        // Clock injection can go backwards; a log line must still be readable.
        assertEquals("00:00.0", DownloadTrace.elapsed(-5))
    }

    @Test
    fun bytesUseBinaryUnitsAndOneDecimalOnlyWhereItMeansSomething() {
        assertEquals("0 B", DownloadTrace.bytes(0))
        assertEquals("512 B", DownloadTrace.bytes(512))
        assertEquals("1.0 KB", DownloadTrace.bytes(1024))
        assertEquals("41 KB", DownloadTrace.bytes(41 * 1024))
        // 2411.3 KiB, the size of the live dataset, which the done line reports as 2.4 MB.
        assertEquals("2.4 MB", DownloadTrace.bytes(2_469_171))
    }

    @Test
    fun durationsReadAtAGlance() {
        assertEquals("812 ms", DownloadTrace.duration(812))
        assertEquals("41.3 s", DownloadTrace.duration(41_300))
        assertEquals("2 m 03 s", DownloadTrace.duration(123_000))
    }

    @Test
    fun aLineIsStampKindTextWithTheKindPaddedSoColumnsLineUp() {
        assertEquals(
            "00:01.2  file   6/75  heroes/obsidia.json  41 KB  812 ms",
            DownloadTrace.stamp(1234, DownloadTrace.FILE, "6/75  heroes/obsidia.json  41 KB  812 ms")
        )
        // The kind column is fixed width, whatever the word.
        val start = DownloadTrace.stamp(0, DownloadTrace.START, "x")
        val done = DownloadTrace.stamp(0, DownloadTrace.DONE, "x")
        assertEquals(start.indexOf("x"), done.indexOf("x"))
    }

    @Test
    fun aLineNeverContainsATabBecauseTheStoreUsesOneAsItsSeparator() {
        val line = DownloadTrace.stamp(1234, DownloadTrace.FILE, "1/2  a/b.json  1.0 KB  12 ms")
        assertFalse(line.contains('\t'))
        assertTrue(line.startsWith("00:01.2  "))
    }

    @Test
    fun theKindWordsAreTheFourTheLogIsGreppedBy() {
        assertEquals("start", DownloadTrace.START)
        assertEquals("file", DownloadTrace.FILE)
        assertEquals("done", DownloadTrace.DONE)
        assertEquals("stop", DownloadTrace.STOP)
    }
}
