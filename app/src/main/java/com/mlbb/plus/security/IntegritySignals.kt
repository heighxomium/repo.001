package com.mlbb.plus.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Debug
import java.io.File
import java.security.MessageDigest

/**
 * Runtime (RASP) signals that do not need a third-party library: the signing
 * certificate the APK was installed with, and whether a debugger is attached.
 * Each probe returns plain data so the decision logic in [IntegrityPolicy] and
 * [IntegrityReport] stays testable on the JVM.
 */
object IntegritySignals {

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
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02X".format(it) }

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
