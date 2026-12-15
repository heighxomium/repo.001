package com.mlbb.plus.security

import com.mlbb.plus.BuildConfig

/**
 * The build's own integrity configuration.
 *
 * Everything here is decided at compile time by `app/build.gradle.kts`; the app never
 * looks at the environment, because an attacker who can patch the app can patch any
 * runtime lookup too. [BuildConfig.INTERNAL_TEST_CERT_SHA256] is the SHA-256 of the
 * committed test key (`app/keystore/mlbb-test-release.jks`), so a release built with
 * the real upload key (`KEYSTORE_PATH` secrets) is distinguishable from a test-signed
 * sideload. See support/docs/main/hardening.md.
 */
object IntegrityConfig {

    /** Build type of this process. */
    val buildKind: BuildKind = when {
        BuildConfig.DEBUG -> BuildKind.DEBUG
        else -> BuildKind.RELEASE
    }

    /**
     * SHA-256 of the certificate this build expects to be installed under, or blank when
     * none was pinned at build time.
     *
     * Pinning is what turns "some key other than the public test key" into "the key I
     * expect": an APK rebuilt and signed by anyone else resolves to
     * [SignerKind.SIGNING_KEY_MISMATCH] instead of a clean build. The value is a public
     * certificate fingerprint, passed in as the `EXPECTED_CERT_SHA256` build environment
     * variable so CI can pin the real key without a commit.
     *
     * The pinned value is the certificate the app is *installed* with, which is the upload
     * key for a sideloaded release and the Play app-signing certificate once Play App
     * Signing is enabled — pinning the upload key in that case would mark every Play
     * install as modified.
     */
    val pinnedSignerSha256: String =
        BuildConfig.EXPECTED_CERT_SHA256.takeUnless { it.isBlank() || it == UNPINNED } ?: ""

    private const val UNPINNED = "UNPINNED"

    enum class BuildKind { DEBUG, RELEASE }
}
