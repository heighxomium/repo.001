package com.mlbb.plus

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import com.mlbb.plus.ui.model.DownloadLogStore
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * One block of text that answers "what was this phone running, and what went wrong".
 *
 * This is the thing a player pastes into a bug report. It exists because the alternative — a
 * screenshot of a card, a guess at the version, no log at all — is what turns a two-minute fix into
 * a week of questions. It is deliberately **local**: nothing here uploads anything, and the button
 * that produces it only puts text on the clipboard. That is the same rule as the rest of the app
 * (the device calls no third-party API), applied to the one feature that would normally break it.
 *
 * What goes in, and what cannot:
 *
 * | Field | Why it is here |
 * |---|---|
 * | version, build type | a fix has to be reproducible against one artifact |
 * | device, Android version | most reports are one Android release misbehaving |
 * | integrity verdict | "Modified copy" explains a whole class of report before it is written |
 * | download log | the last few runs, one line per file, already secret-free |
 * | last crash | the reason the report exists |
 *
 * Not in it, and not reachable from here: the session token, the account's email or id, any
 * request header, any URL with a query. [text] is given a context and a verdict string; it has no
 * account object to leak.
 *
 * The whole blob is bounded ([MAX_CHARS]) so a clipboard entry stays a clipboard entry: the log
 * contributes its tail (the newest runs) and the crash its head (the message and the top frames).
 */
internal object Diagnostics {
    /** What a clipboard entry may hold. Long enough for 200 log lines and a stack, short enough to paste. */
    const val MAX_CHARS = 32 * 1024

    private const val LOG_BUDGET = 12 * 1024
    private const val CRASH_BUDGET = 8 * 1024

    fun text(
        context: Context,
        verdict: String? = null,
        atMillis: Long = System.currentTimeMillis()
    ): String {
        val header = buildString {
            appendLine("MLBB Plus diagnostics")
            appendLine("generated   ${Instant.ofEpochMilli(atMillis).truncatedTo(ChronoUnit.SECONDS)}")
            appendLine("app         ${version(context)}")
            appendLine("device      ${device()}")
            appendLine("integrity   ${verdict?.takeIf { it.isNotBlank() } ?: "not checked"}")
        }
        val log = DownloadLogStore.read(context)
        val body = buildString {
            appendLine("--- download log (newest last) ---")
            if (log.isEmpty()) {
                appendLine("(empty)")
            } else {
                appendLine(tail(log.joinToString("\n") { it.text }, LOG_BUDGET))
            }
            appendLine("--- last crash ---")
            val crash = CrashLog.read(context)
            appendLine(if (crash.isBlank()) "(none recorded)" else head(crash, CRASH_BUDGET).trimEnd())
        }
        return (header + body).take(MAX_CHARS)
    }

    private fun version(context: Context): String = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val debuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        "${info.versionName ?: "?"} (${info.longVersionCode}) · debuggable=$debuggable"
    } catch (_: Exception) {
        "unknown"
    }

    private fun device(): String =
        "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

    /** The end of the text, with a marker when it was cut: the newest lines are the interesting ones. */
    private fun tail(text: String, budget: Int): String =
        if (text.length <= budget) text else "…(${text.length - budget} characters dropped)\n" + text.takeLast(budget)

    /** The start of the text, with a marker when it was cut: a stack is read from the top. */
    private fun head(text: String, budget: Int): String =
        if (text.length <= budget) text else text.take(budget) + "\n…(${text.length - budget} characters dropped)"
}
