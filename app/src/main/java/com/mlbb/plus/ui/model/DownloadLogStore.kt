package com.mlbb.plus.ui.model

import android.content.Context
import java.io.File

/**
 * The download log's memory: a bounded, plain-text ring file in app-private storage.
 *
 * The live list on the Settings card is `remember`ed, so it dies with the screen. That is exactly
 * wrong for the one case the log exists for — a download that failed, and a user who wants to
 * report it — because the report is written after the failure. This file keeps the last
 * [MAX_LINES] lines on disk instead, so retrying a download does not erase the evidence of the one
 * that failed, and closing the app does not either.
 *
 * Deliberate choices:
 *
 *  * **Append, then trim.** One `append` per line is a small write; the file is only rewritten when
 *    it grows past [MAX_BYTES], when the oldest lines are dropped. A ring that rewrites on every
 *    line would double the I/O of a download to save nothing.
 *  * **One line per record, `LEVEL\ttext`.** Tab-separated because the text is the product of
 *    [DownloadTrace] and never contains a tab; a format that needs escaping is a format that will
 *    be broken by the first path with a space in it.
 *  * **A broken file is not a broken download.** Every operation swallows I/O failures: logging is
 *    never allowed to fail an install. A corrupt file is treated as empty and overwritten.
 */
internal object DownloadLogStore {
    /** Lines kept on disk; more than the card shows, because the card is a window on this. */
    const val MAX_LINES = 300

    /** Roughly 300 lines of a 120-character log, with room for a failure's sentences. */
    private const val MAX_BYTES = 64L * 1024

    private const val FILE_NAME = "download-log.txt"
    private const val SEPARATOR = '\t'

    private val lock = Any()

    /** Keep [line] at the end of the log. Failures are ignored on purpose. */
    fun append(context: Context, line: DatasetLogLine) {
        synchronized(lock) {
            try {
                val file = file(context)
                file.appendText("${line.level.name}$SEPARATOR${sanitize(line.text)}\n")
                if (file.length() > MAX_BYTES) trim(file)
            } catch (_: Exception) {
                // A log that cannot be written must not be able to fail a download.
            }
        }
    }

    /** The stored lines, oldest first. Never throws; an unreadable file reads as empty. */
    fun read(context: Context): List<DatasetLogLine> = synchronized(lock) {
        try {
            val file = file(context)
            if (!file.exists()) return emptyList()
            file.readLines()
                .filter { it.isNotEmpty() }
                .mapNotNull(::parse)
                .takeLast(MAX_LINES)
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Forget everything; used when the trace is deliberate trash (a confirmed revocation). */
    fun clear(context: Context) {
        synchronized(lock) {
            try {
                file(context).delete()
            } catch (_: Exception) {
                // Nothing to do and nobody to tell.
            }
        }
    }

    private fun sanitize(text: String): String =
        text.replace("\r\n", " ").replace('\r', ' ').replace('\n', ' ').replace('\t', ' ')

    private fun trim(file: File) {
        val kept = file.readLines().filter { it.isNotEmpty() }.takeLast(MAX_LINES)
        file.writeText(kept.joinToString(separator = "\n", postfix = if (kept.isEmpty()) "" else "\n"))
    }

    private fun parse(raw: String): DatasetLogLine? {
        val split = raw.indexOf(SEPARATOR)
        if (split <= 0 || split == raw.lastIndex) return null
        val level = DatasetLogLine.Level.entries.firstOrNull { it.name == raw.substring(0, split) }
            ?: return null
        return DatasetLogLine(raw.substring(split + 1), level)
    }

    private fun file(context: Context): File = File(context.filesDir, FILE_NAME)
}
