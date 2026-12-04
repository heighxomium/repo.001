package com.mlbb.plus

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.MediaStore
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/** Which run's log the Diagnostics screen reads or shares. */
enum class LogSource { THIS_RUN, PREVIOUS_RUN }

/**
 * Minimal local diagnostics for startup and uncaught app crashes.
 *
 * The active log is kept in private storage while the app runs. On the next process
 * start it is copied to Downloads/MLBB Plus, then the active file is cleared. Keeping
 * the private copy until the copy to Downloads succeeds means a failed export can be
 * retried on a later launch.
 */
object AppLogger {
    private const val LOG_DIRECTORY = "diagnostics"
    private const val ACTIVE_LOG_NAME = "active.log"
    private const val PREVIOUS_LOG_NAME = "previous.log"
    private const val DOWNLOADS_DIRECTORY = "Download/MLBB Plus"
    private const val MIME_TYPE = "text/plain"
    private const val MAX_LOG_BYTES = 512 * 1024L
    private const val SHARE_DIRECTORY = "logs"

    private val lock = Any()
    private var activeFile: File? = null
    private var previousFile: File? = null
    private var previousHandler: Thread.UncaughtExceptionHandler? = null
    private var initialized = false

    /** Install once from Application.onCreate(), before activities are created. */
    fun initialize(context: Context) {
        synchronized(lock) {
            if (initialized) return
            initialized = true
            val appContext = context.applicationContext
            val directory = File(appContext.filesDir, LOG_DIRECTORY)
            if (!directory.exists()) directory.mkdirs()
            activeFile = File(directory, ACTIVE_LOG_NAME)
            previousFile = File(directory, PREVIOUS_LOG_NAME)

            // Install before doing any export work so failures during initialization are captured.
            previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                logCrash(thread, throwable)
                // Preserve Android's normal crash handling and system crash dialog.
                val handler = previousHandler
                if (handler != null) {
                    handler.uncaughtException(thread, throwable)
                } else {
                    Process.killProcess(Process.myPid())
                    kotlin.system.exitProcess(10)
                }
            }

            // Keep the previous run for the Diagnostics screen and export it, before this run's
            // entries are added.
            keepPreviousRun(appContext)
            writeLocked(
                "APP_START sdk=${Build.VERSION.SDK_INT} version=${appVersion(appContext)} " +
                    "device=${Build.MANUFACTURER} ${Build.MODEL}"
            )
        }
    }

    /** Record a concise, non-sensitive app event such as a startup milestone. */
    fun log(message: String) {
        synchronized(lock) {
            if (!initialized) return
            writeLocked(message.replace('\n', ' ').replace('\r', ' '))
        }
    }

    /**
     * The full text of one run's log, for the Diagnostics screen. Read under the lock so a
     * write in progress is never seen half-done. Empty when there is no such log yet.
     */
    fun readLog(source: LogSource): String = synchronized(lock) {
        val file = fileFor(source)
        if (file == null || !file.isFile) {
            ""
        } else {
            runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
        }
    }

    /**
     * Copies one run's full log into the app's cache so it can be shared through the
     * FileProvider. The copy is taken under the lock, so the shared file is a complete
     * snapshot. Returns null when there is no such log. Earlier share copies are removed
     * first, so the cache holds only the latest one.
     */
    fun prepareShareCopy(context: Context, source: LogSource): File? = synchronized(lock) {
        val file = fileFor(source)?.takeIf { it.isFile }
        if (file == null) {
            null
        } else {
            val directory = File(context.cacheDir, SHARE_DIRECTORY).apply { mkdirs() }
            directory.listFiles()?.forEach { it.delete() }
            val target = File(directory, shareFileName(source))
            file.copyTo(target, overwrite = true)
            target
        }
    }

    private fun fileFor(source: LogSource): File? = when (source) {
        LogSource.THIS_RUN -> activeFile
        LogSource.PREVIOUS_RUN -> previousFile
    }

    private fun shareFileName(source: LogSource): String = when (source) {
        LogSource.THIS_RUN -> "mlbb-plus-this-run.txt"
        LogSource.PREVIOUS_RUN -> "mlbb-plus-previous-run.txt"
    }

    /**
     * Makes the previous run viewable and exported. The copy is taken first, so the run stays
     * viewable even if the Downloads export fails.
     */
    private fun keepPreviousRun(context: Context) {
        val file = activeFile ?: return
        val previous = previousFile ?: return
        if (!file.isFile || file.length() == 0L) return
        runCatching { file.copyTo(previous, overwrite = true) }
        exportPreviousRun(context)
    }

    private fun logCrash(thread: Thread, throwable: Throwable) {
        synchronized(lock) {
            runCatching {
                val stackTrace = StringWriter().also { writer ->
                    throwable.printStackTrace(PrintWriter(writer))
                }.toString()
                writeLocked("UNCAUGHT_EXCEPTION thread=${thread.name} type=${throwable.javaClass.name}")
                // Stack trace is written as-is on separate lines for readability.
                activeFile?.appendText("$stackTrace\n", Charsets.UTF_8)
            }
        }
    }

    private fun exportPreviousRun(context: Context) {
        val file = activeFile ?: return
        if (!file.isFile || file.length() == 0L) return

        val resolver = context.contentResolver
        val filename = "mlbb-plus-logs-${timestampForFilename()}-${UUID.randomUUID().toString().take(8)}.txt"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
            put(MediaStore.MediaColumns.MIME_TYPE, MIME_TYPE)
            put(MediaStore.MediaColumns.RELATIVE_PATH, DOWNLOADS_DIRECTORY)
        }

        var destination: Uri? = null
        try {
            destination = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return
            resolver.openOutputStream(destination, "w")?.use { output ->
                file.inputStream().use { input -> input.copyTo(output) }
            } ?: error("Could not open the Downloads log file")
            // Clear only after a complete successful export. The next session keeps logging.
            file.writeText("", Charsets.UTF_8)
        } catch (_: Exception) {
            // Keep the private copy to retry next time; remove any incomplete Downloads file.
            destination?.let { runCatching { resolver.delete(it, null, null) } }
        }
    }

    private fun writeLocked(message: String) {
        runCatching {
            val file = activeFile ?: return
            if (file.length() > MAX_LOG_BYTES) {
                // Keep the newest diagnostics and cap disk usage.
                val contents = file.readText(Charsets.UTF_8)
                val tail = contents.takeLast((MAX_LOG_BYTES / 2).toInt())
                file.writeText("[earlier log entries omitted: size limit]\n$tail", Charsets.UTF_8)
            }
            file.appendText("${timestamp()} $message\n", Charsets.UTF_8)
        }
    }

    private fun appVersion(context: Context): String = runCatching {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown"
    }.getOrDefault("unknown")

    private fun timestamp(): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }
        .format(Date())

    private fun timestampForFilename(): String = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
        .format(Date())
}
