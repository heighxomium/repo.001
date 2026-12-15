package com.mlbb.plus

import android.content.Context
import com.mlbb.plus.ui.model.DatasetLogLine
import com.mlbb.plus.ui.model.DownloadLogStore
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * The last crash, written down where the player can still send it.
 *
 * A crash on a player's phone leaves logcat on the player's phone. Nothing in this app uploads
 * anything, so the only way a crash reaches a maintainer is if the app keeps it and offers it
 * beside the download log — which is what this does, in a file that survives the crash because it
 * is written by the failing process before it dies.
 *
 * Three decisions worth stating:
 *
 *  * **Delegate, always.** The handler writes a block and then calls the handler it replaced, so
 *    Android's own crash dialog, the process teardown and the tombstone are untouched. A handler
 *    that swallowed the exception would trade a visible crash for a silent hang.
 *  * **It cannot make things worse.** Every write is inside a `try`: an unwritable `filesDir` (full
 *    storage, a revoked grant) must not turn one crash into two. The block is also bounded — 40
 *    stack lines of 300 characters — because the file is read back into a clipboard blob.
 *  * **Only the newest crash is kept.** A crash loop produces the same block over and over, and a
 *    pile of copies would push the download log out of the diagnostics blob for nothing. The
 *    download log itself gets one marker line instead, so the run that died does not just stop.
 *
 * This is a *release-only* facility by installation: [MLBBPlusApplication] arms it when the build
 * is not debuggable, because a developer's crash is already on their own logcat and because that
 * Application deliberately stays side-effect-free under Robolectric.
 */
internal object CrashLog {
    /** Where the block lives. One file, one crash, no dependencies. */
    const val FILE_NAME = "crash-log.txt"

    private const val MAX_STACK_LINES = 40
    private const val MAX_LINE_CHARS = 300
    private const val MAX_BYTES = 16 * 1024

    private val lock = Any()

    @Volatile
    private var armed = false

    /**
     * Arm the handler for this process. Idempotent: arming twice would record the same crash twice,
     * because the second handler would wrap the first and chain to it.
     */
    fun install(context: Context) {
        if (armed) return
        armed = true
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler(handler(app, next = { thread, throwable ->
            previous?.uncaughtException(thread, throwable)
        }))
    }

    /**
     * The handler as a plain value, so a test can drive it without touching the process-wide one.
     *
     * [next] is whatever was installed before: the block is written first, then the previous handler
     * runs exactly once, whatever happened to the file.
     */
    fun handler(context: Context, next: (Thread, Throwable) -> Unit): Thread.UncaughtExceptionHandler {
        val app = context.applicationContext
        return Thread.UncaughtExceptionHandler { thread, throwable ->
            try {
                record(app, throwable, System.currentTimeMillis())
            } catch (_: Throwable) {
                // Never let the record of a crash become a second crash.
            }
            try {
                // One line in the download log too, so the run that died does not simply stop: the
                // ring is read next to the stack, and "the last line is a crash" is the cheapest
                // way to say where to look. The stack itself stays in its own file -- the ring
                // keeps 300 lines and would evict a forty-line trace with the next download.
                DownloadLogStore.append(
                    app,
                    DatasetLogLine(marker(throwable), DatasetLogLine.Level.ERROR)
                )
            } catch (_: Throwable) {
                // Same reason as above.
            } finally {
                next(thread, throwable)
            }
        }
    }

    /** One line, bounded like any other log line: class, message, nothing that needs a parser. */
    fun marker(throwable: Throwable): String =
        "!! crash  ${throwable.javaClass.name}: ${throwable.message ?: "(no message)"}".take(MAX_LINE_CHARS)

    /** Write one block over the previous one. */
    fun record(context: Context, throwable: Throwable, atMillis: Long) {
        synchronized(lock) {
            val file = File(context.filesDir, FILE_NAME)
            val text = block(throwable, atMillis)
            file.writeText(text.take(MAX_BYTES))
        }
    }

    /** The stored block, or an empty string when nothing has crashed. Never throws. */
    fun read(context: Context): String = synchronized(lock) {
        try {
            val file = File(context.filesDir, FILE_NAME)
            if (!file.exists()) return ""
            file.readText().take(MAX_BYTES)
        } catch (_: Exception) {
            ""
        }
    }

    fun clear(context: Context) {
        synchronized(lock) {
            try {
                File(context.filesDir, FILE_NAME).delete()
            } catch (_: Exception) {
                // Nothing to do and nobody to tell.
            }
        }
    }

    /** The block's text: a header a human can scan, then a bounded stack. */
    fun block(throwable: Throwable, atMillis: Long): String = buildString {
        append("!! crash  ")
        append(Instant.ofEpochMilli(atMillis).truncatedTo(ChronoUnit.SECONDS).toString())
        append('\n')
        stackLines(throwable).forEach { line ->
            append(line)
            append('\n')
        }
    }

    private fun stackLines(throwable: Throwable): List<String> {
        val writer = StringWriter()
        // printStackTrace rather than the logcat helper that renders a stack: Diag.kt is the only
        // file allowed to touch that API, and a crash handler is not a reason to open a second door.
        throwable.printStackTrace(PrintWriter(writer))
        val lines = writer.toString().lineSequence()
            .filter { it.isNotBlank() }
            .map { it.take(MAX_LINE_CHARS) }
            .take(MAX_STACK_LINES)
            .toList()
        return if (lines.isEmpty()) listOf("${throwable.javaClass.name}: (no stack)") else lines
    }
}
