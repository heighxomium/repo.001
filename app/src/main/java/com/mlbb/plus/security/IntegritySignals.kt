package com.mlbb.plus.security

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Debug
import com.mlbb.plus.BuildConfig
import java.io.File
import java.security.MessageDigest
import java.util.Locale

/**
 * Runtime (RASP) signals that do not need a third-party library: the signing
 * certificate the APK was installed with, and whether a debugger is attached.
 * Each probe returns plain data so the decision logic in [IntegrityPolicy] and
 * [IntegrityReport] stays testable on the JVM.
 */
object IntegritySignals {

    /**
     * True when this process runs inside a package whose name is not the app's own.
     *
     * Catches the cheapest form of the copy attack: `apktool`-style edits rename the
     * package (to install side by side) without touching any Java code. An R8-renamed
     * build keeps its manifest package, so a normal release always reads `true` here —
     * only a repackaged clone fails.
     */
    fun packageNameMatches(context: Context): Boolean = runCatching {
        context.packageName == BuildConfig.APPLICATION_ID
    }.getOrDefault(true)

    /**
     * SHA-256 of the current signer's certificate, upper-case hex, or blank when the
     * platform cannot report it. [BuildConfig.INTERNAL_TEST_CERT_SHA256] can be compared with.
     *
     * Since API 28 `getPackageInfo(..., GET_SIGNING_CERTIFICATES)` returns the signer the
     * system validated at install time. The app never reads its own APK bytes for this, so
     * the check works with every packaging tool (including AndResGuard or Obfuscapk output).
     */
    fun signerCertificateSha256(context: Context): String = runCatching {
        val signatures = context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            .signingInfo
            ?.apkContentsSigners
            .orEmpty()
        if (signatures.isEmpty()) "" else sha256Hex(signatures[0].toByteArray())
    }.getOrDefault("")

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02X".format(Locale.ROOT, it) }

    /**
     * True when the *installed* manifest carries `android:debuggable="true"`.
     *
     * This reads the package manager's record, not [BuildConfig.DEBUG]: a rebuilt APK
     * that flips the flag to attach a debugger shows up here even though its own build
     * config claims otherwise. The release gate (`support/scripts/security/hardening_lanes.py`) checks
     * the same flag with apkanalyzer before an APK is published.
     */
    fun isDebuggable(context: Context): Boolean = runCatching {
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }.getOrDefault(false)

    /** True while a Java debugger is attached to this process (JDWP). */
    fun javaDebuggerAttached(): Boolean = runCatching { Debug.isDebuggerConnected() }.getOrDefault(false)

    /**
     * True while a tracing debugger (LLDB, gdb, some Frida setups) is attached.
     *
     * Deliberately session-local: a run that starts with a tracer attached is on the
     * device owner's desk, not in a patched copy of the APK. Nothing is persisted.
     */
    fun tracerAttached(): Boolean = tracerPid() != 0

    /** `TracerPid` in `/proc/self/status`; 0 when no tracer is attached or procfs is unreadable. */
    fun tracerPid(): Int = runCatching {
        File("/proc/self/status").readLines()
            .firstOrNull { it.startsWith("TracerPid:") }
            ?.substringAfter(':')
            ?.trim()
            ?.toIntOrNull()
            ?: 0
    }.getOrDefault(0)
}
