package com.mlbb.plus.security

import android.content.Context

/**
 * The startup gate: the one integrity finding that stops the app from launching.
 *
 * For a release built with no pinned signer (`EXPECTED_CERT_SHA256` unset) a re-sign is
 * indistinguishable from the original, so only a renamed package is refused; an unpinned
 * build that refused on a guess would be a self-inflicted outage. Enforcement of the
 * signer is armed by pinning (see [IntegrityConfig.pinnedSignerSha256] and
 * support/docs/main/hardening.md §1).
 *
 * A rooted phone, a debugger, a debuggable build or an unreadable certificate never
 * reaches [reason] — those are reported in Settings, not punished. Only findings about
 * the build itself are refused, because no honest install can produce them.
 *
 * [IntegrityVerdict.DATA_TAMPERED] is a build finding that is deliberately *not* refused
 * ([BundledAssets]): a manifest regenerated stale after an asset change would look exactly the
 * same as an edited copy, and bricking every honest install to catch that is the worse failure.
 * It is reported in the strongest colour instead.
 *
 * This is deliberately the *weakest* form that satisfies "it must not run": a startup
 * check in code that ships inside the APK. An attacker who patches the check out is back
 * to the informational behaviour; nothing here can be stronger than that, and pretending
 * otherwise would be security theatre. What it does stop is the lazy path — decompile,
 * swap the name and icon, recompile, re-sign, distribute — which never touches Java code.
 */
object IntegrityGuard {

    /**
     * A stop reason for a tampered/copied build, or null when the app may run.
     *
     * [report] is the same [IntegrityReport] the Settings card shows, so the reason and
     * the card can never disagree.
     */
    fun reason(report: IntegrityReport): String? = when (report.verdict) {
        IntegrityVerdict.RESIGNED_BUILD ->
            "This copy of MLBB Plus was modified and re-signed with a different key " +
                "than the official release, so it is not running. Install the official build."
        IntegrityVerdict.REPACKAGED_BUILD ->
            "This app was renamed and rebuilt from MLBB Plus, so it is not running. " +
                "Install the official build."
        else -> null
    }

    /**
     * Enforcement entry point: throws [IllegalStateException] with [reason]'s text when
     * the build is a renamed or re-signed copy, returns silently otherwise.
     *
     * Called from several places on purpose (Application, both activities/services,
     * and a few feature paths). An attacker who patches one call site still meets the
     * next one, and finding every copy of a check is the expensive part of modding.
     */
    fun assertUntampered(context: Context) {
        blockingReason(context)?.let { throw IllegalStateException(it) }
    }

    /**
     * The launch-time decision, or null when the app may run.
     *
     * Runs only the probes that can produce a refusal — the installed signing certificate
     * and the package name — so it costs one PackageManager call and no file I/O, unlike
     * [IntegrityChecks.run], which also spends time on root detection for the Settings
     * card. Root and debugger flags cannot change the answer (a refusal outranks
     * "device unverified"), so skipping them here is safe.
     *
     * Never throws: an unreadable probe fails open, because a false "modified copy" on an
     * honest device would lock the owner out of their own app.
     */
    fun blockingReason(context: Context): String? = runCatching {
        val signer = SignerKind.resolve(
            isRelease = IntegrityConfig.buildKind == IntegrityConfig.BuildKind.RELEASE,
            certificateSha256 = IntegritySignals.signerCertificateSha256(context),
            testKeySha256 = com.mlbb.plus.BuildConfig.INTERNAL_TEST_CERT_SHA256,
            pinnedSignerSha256 = IntegrityConfig.pinnedSignerSha256
        )
        val report = IntegrityReport.from(
            IntegrityPolicy(
                signer = signer,
                rootIndicated = false,
                debuggable = false,
                debuggerAttached = false,
                nativeDebuggerTracer = false,
                packagedAsBuilt = IntegritySignals.packageNameMatches(context)
            ),
            emptyList()
        )
        reason(report)
    }.getOrNull()
}
