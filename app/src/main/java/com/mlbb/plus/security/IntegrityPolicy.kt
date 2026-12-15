package com.mlbb.plus.security

import androidx.annotation.StringRes
import com.mlbb.plus.R

/**
 * Which key the running APK was signed with. The committed test key in
 * `app/keystore/` has a public password, so a test-signed release cannot vouch for
 * anything — anyone can rebuild an APK with the same key. Only a build signed with
 * the private upload key (KEYSTORE_PATH secrets in CI) can reach [IntegrityVerdict.VERIFIED].
 * See support/docs/main/hardening.md for the signing lanes.
 */
enum class SignerKind {
    /** Signed with the developer's private upload key. */
    UPLOAD_KEY,

    /**
     * Signed with a key other than the one pinned at build time ([IntegrityConfig.pinnedSignerSha256]).
     *
     * This is the re-signed copy case: somebody decompiled a release, changed it, and
     * signed it again. Only reachable when a fingerprint was actually pinned.
     */
    SIGNING_KEY_MISMATCH,

    /** Signed with the committed, publicly known test key. */
    TEST_KEY,

    /** The platform could not report the signer; no claim is made either way. */
    UNKNOWN,

    /** Debug or other non-release build type. */
    NON_RELEASE,
    ;

    companion object {
        /**
         * Pure mapping from build facts to a signer kind.
         *
         * The upload certificate has no embedded fingerprint: a real key does not
         * exist yet, and "not the public test key" is the meaningful comparison.
         * [IntegrityChecks] only spends time on root detection for builds that could
         * still be verified.
         */
        fun resolve(
            isRelease: Boolean,
            certificateSha256: String,
            testKeySha256: String,
            pinnedSignerSha256: String = ""
        ): SignerKind = when {
            !isRelease -> NON_RELEASE
            certificateSha256.isBlank() -> UNKNOWN
            testKeySha256.isNotBlank() &&
                certificateSha256.equals(testKeySha256, ignoreCase = true) -> TEST_KEY
            pinnedSignerSha256.isBlank() -> UPLOAD_KEY
            certificateSha256.equals(pinnedSignerSha256, ignoreCase = true) -> UPLOAD_KEY
            else -> SIGNING_KEY_MISMATCH
        }
    }
}

/**
 * What the app may do with what it knows.
 *
 * A rooted or debugger-visible *device* is reported, not punished — the app itself is
 * still the app that was published. A tampered *build* (renamed package, or a re-signed
 * copy of a build that pinned its signer) is refused: [IntegrityGuard] stops those
 * verdicts at launch. [verdict] orders the tamper findings first so neither can be
 * excused as "debug build" or "device only".
 */
data class IntegrityPolicy(
    val signer: SignerKind,
    val rootIndicated: Boolean,
    val debuggable: Boolean,
    val debuggerAttached: Boolean,
    val nativeDebuggerTracer: Boolean,
    /** False when the process's package name is not the one this code was built into. */
    val packagedAsBuilt: Boolean = true,
    /**
     * False when a bundled file no longer hashes to the digest the build recorded for it
     * ([BundledAssets]). Independent of [signer]: the digest check reads bytes, not keys.
     */
    val bundledDataIntact: Boolean = true
) {
    /** Rooted or debugger-visible devices are reported as unverified. */
    val deviceUntrusted: Boolean
        get() = rootIndicated || debuggable || debuggerAttached || nativeDebuggerTracer

    fun verdict(): IntegrityVerdict = when {
        // Build findings first, and a renamed package above all: an honest build — debug,
        // test-signed, whatever — always runs under the application id it was built with,
        // so a mismatch can only be tampering and must not be excused as "debug build"
        // or "device only". Same for a re-signed copy of a pinned release.
        !packagedAsBuilt -> IntegrityVerdict.REPACKAGED_BUILD
        signer == SignerKind.SIGNING_KEY_MISMATCH -> IntegrityVerdict.RESIGNED_BUILD
        // Edited files in a build that is otherwise the app: the data is not what shipped,
        // whatever the signature says. Refused at launch? No — see [IntegrityGuard], which
        // refuses only what no honest install can produce, and a data mismatch can also come
        // from a manifest that was regenerated stale. It is reported loudly instead.
        !bundledDataIntact -> IntegrityVerdict.DATA_TAMPERED
        signer == SignerKind.NON_RELEASE -> IntegrityVerdict.DEBUG_BUILD
        signer == SignerKind.TEST_KEY -> IntegrityVerdict.TEST_SIGNED
        signer == SignerKind.UNKNOWN -> IntegrityVerdict.UNKNOWN_SIGNER
        deviceUntrusted -> IntegrityVerdict.DEVICE_UNVERIFIED
        else -> IntegrityVerdict.VERIFIED
    }
}

/**
 * What the tamper check concluded, with its copy in `res/values/strings.xml` (P3.06): this layer
 * decides the verdict, the Settings card decides how to say it.
 */
enum class IntegrityVerdict(@StringRes val labelRes: Int, @StringRes val detailRes: Int) {
    VERIFIED(
        R.string.security_verdict_verified_label,
        R.string.security_verdict_verified_detail
    ),
    DEVICE_UNVERIFIED(
        R.string.security_verdict_device_unverified_label,
        R.string.security_verdict_device_unverified_detail
    ),
    TEST_SIGNED(
        R.string.security_verdict_test_signed_label,
        R.string.security_verdict_test_signed_detail
    ),
    DEBUG_BUILD(
        R.string.security_verdict_debug_build_label,
        R.string.security_verdict_debug_build_detail
    ),
    UNKNOWN_SIGNER(
        R.string.security_verdict_unknown_signer_label,
        R.string.security_verdict_unknown_signer_detail
    ),
    RESIGNED_BUILD(
        R.string.security_verdict_resigned_build_label,
        R.string.security_verdict_resigned_build_detail
    ),
    REPACKAGED_BUILD(
        R.string.security_verdict_repackaged_build_label,
        R.string.security_verdict_repackaged_build_detail
    ),
    DATA_TAMPERED(
        R.string.security_verdict_data_tampered_label,
        R.string.security_verdict_data_tampered_detail
    ),
    PENDING(R.string.security_verdict_pending_label, R.string.security_verdict_pending_detail)
    ;

    /** True only when every check that can pass on a real store build passed. */
    val isFullyVerified: Boolean
        get() = this == VERIFIED

    /**
     * True for findings about the build itself rather than about the phone. The Settings card
     * says so in the strongest colour and prints the release-page address (`SecuritySection`).
     * A rooted or debugger-visible device is not one of these: the app is still the app.
     */
    val isBuildFinding: Boolean
        get() = this == RESIGNED_BUILD || this == REPACKAGED_BUILD || this == DATA_TAMPERED
}

/** Which check contributed to the verdict, for the Settings diagnostics list. */
enum class IntegritySignal { SIGNER, BUNDLED_DATA, ROOT, DEBUG_ENABLED, DEBUGGER, NATIVE_TRACER }

/**
 * The verdict plus the individual observations that produced it, so Settings can
 * explain *why* instead of showing a bare boolean.
 */
data class IntegrityReport(
    val verdict: IntegrityVerdict,
    val signer: SignerKind,
    val findings: List<Finding>
) {
    data class Finding(val signal: IntegritySignal, val evidence: String)

    val isFullyVerified: Boolean get() = verdict.isFullyVerified

    companion object {
        /**
         * [bundledEvidence] names the file that disagreed, when there was one. Kept out of
         * [IntegrityPolicy] so the decision stays a few booleans a JVM test can build.
         */
        fun from(
            policy: IntegrityPolicy,
            rootEvidence: List<String>,
            bundledEvidence: String? = null
        ): IntegrityReport {
            val findings = buildList {
                when (policy.signer) {
                    SignerKind.TEST_KEY -> add(
                        Finding(IntegritySignal.SIGNER, "public test key (app/keystore)")
                    )
                    SignerKind.UNKNOWN -> add(
                        Finding(IntegritySignal.SIGNER, "platform did not report a signing certificate")
                    )
                    SignerKind.SIGNING_KEY_MISMATCH -> add(
                        Finding(IntegritySignal.SIGNER, "signing certificate does not match the pinned expected signer")
                    )
                    SignerKind.UPLOAD_KEY, SignerKind.NON_RELEASE -> Unit
                }
                if (!policy.bundledDataIntact) {
                    add(
                        Finding(
                            IntegritySignal.BUNDLED_DATA,
                            bundledEvidence ?: "bundled data does not match the build manifest"
                        )
                    )
                }
                if (!policy.packagedAsBuilt) {
                    add(Finding(IntegritySignal.SIGNER, "package name does not match the built application id"))
                }
                if (policy.rootIndicated) {
                    if (rootEvidence.isEmpty()) {
                        add(Finding(IntegritySignal.ROOT, "root indicator"))
                    } else {
                        rootEvidence.forEach { add(Finding(IntegritySignal.ROOT, it)) }
                    }
                }
                if (policy.debuggable) {
                    add(Finding(IntegritySignal.DEBUG_ENABLED, "android:debuggable=true"))
                }
                if (policy.debuggerAttached) {
                    add(Finding(IntegritySignal.DEBUGGER, "a Java debugger is attached"))
                }
                if (policy.nativeDebuggerTracer) {
                    add(Finding(IntegritySignal.NATIVE_TRACER, "a tracing debugger is attached"))
                }
            }
            return IntegrityReport(policy.verdict(), policy.signer, findings)
        }
    }
}
