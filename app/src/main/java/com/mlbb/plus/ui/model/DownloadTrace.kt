package com.mlbb.plus.ui.model

import java.util.Locale

/**
 * The download log's line format, and the only place that decides what a line looks like.
 *
 * A line is three columns of plain text, so a copied log needs no translation before it goes into
 * a bug report:
 *
 * ```
 * 00:00.0  start  Requesting the active dataset manifest…
 * 00:00.4  start  generation g-3f2a… · 75 files · 2.4 MB
 * 00:01.2  file   6/75  heroes/obsidia.json  41 KB  812 ms
 * 00:41.7  done   Installed generation g-3f2a… · 75 files · 2.4 MB · 41.3 s
 * ```
 *
 * The elapsed column is measured from the start of *this* run, not from boot: two runs pasted side
 * by side stay readable, and the numbers never depend on the phone's clock. The kind column is one
 * of four fixed words (`start`, `file`, `done`, `stop`) so the log can be grepped, and it is padded
 * rather than separated by tabs, because tabs are destroyed by every chat app a log gets pasted into.
 *
 * Nothing in here is allowed to know about the session token, an authorization header or a query
 * string: a path, a size, a duration and a reason code are what may be published. The guard in
 * `support/scripts/tests/test_download_trace.py` fails the build if that changes.
 */
internal object DownloadTrace {
    /** Fixed kind words; anything else is a typo that would break the column alignment. */
    const val START = "start"
    const val FILE = "file"
    const val DONE = "done"
    const val STOP = "stop"

    private const val KIND_WIDTH = 5

    /** One formatted line: `00:41.7  done   Installed generation …`. */
    fun stamp(elapsedMillis: Long, kind: String, text: String): String =
        "${elapsed(elapsedMillis)}  ${kind.padEnd(KIND_WIDTH)}  $text"

    /**
     * `mm:ss.t`, or `h:mm:ss.t` past an hour. Tenths, not milliseconds: the tenths are what a
     * player can use to see which file was slow, and the rest is noise in a 120-line box.
     */
    fun elapsed(millis: Long): String {
        val safe = millis.coerceAtLeast(0)
        val tenths = (safe % 1000) / 100
        val totalSeconds = safe / 1000
        val seconds = totalSeconds % 60
        val minutes = (totalSeconds / 60) % 60
        val hours = totalSeconds / 3600
        return if (hours > 0) {
            "%d:%02d:%02d.%d".format(Locale.ROOT, hours, minutes, seconds, tenths)
        } else {
            "%02d:%02d.%d".format(Locale.ROOT, minutes, seconds, tenths)
        }
    }

    /** `512 B`, `41 KB`, `2.4 MB` — binary units, one decimal only where it carries meaning. */
    fun bytes(count: Long): String {
        val safe = count.coerceAtLeast(0)
        return when {
            safe < 1024 -> "$safe B"
            safe < 1024 * 1024 -> "${round(safe, 1024)} KB"
            else -> "${round(safe, 1024 * 1024)} MB"
        }
    }

    /** `812 ms`, `41.3 s`, `2 m 03 s` — a duration a human reads at a glance. */
    fun duration(millis: Long): String {
        val safe = millis.coerceAtLeast(0)
        return when {
            safe < 1000 -> "$safe ms"
            safe < 60_000 -> "%.1f s".format(Locale.ROOT, safe / 1000.0)
            else -> "%d m %02d s".format(Locale.ROOT, safe / 60_000, (safe % 60_000) / 1000)
        }
    }

    private fun round(count: Long, unit: Long): String {
        val value = count.toDouble() / unit
        return if (value < 10) "%.1f".format(Locale.ROOT, value) else "%.0f".format(Locale.ROOT, value)
    }
}
