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
 * sideload. See docs/main/hardening.md.
 */
object IntegrityConfig {

    /** Build type of this process. */
    val buildKind: BuildKind = when {
        BuildConfig.DEBUG -> BuildKind.DEBUG
        else -> BuildKind.RELEASE
    }

    enum class BuildKind { DEBUG, RELEASE }
}
