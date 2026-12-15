package com.mlbb.plus.security

/**
 * Play Integrity API — **deferred**.
 *
 * Why it is not wired yet: the API's standard request flow needs a Play-distributed
 * install and a backend that calls Google's `decodeIntegrityToken` endpoint with a
 * service account. MLBB Plus is not on Play, and the Supabase backend it does have
 * keeps no service-account credential, so any client-only implementation would produce
 * a verdict the app itself could have faked — exactly what this lane is supposed to
 * prevent. See support/docs/main/hardening.md.
 *
 * Nothing in the app imports `com.google.android.play:integrity`; enabling the lane
 * is a build-time decision (see the doc), not a runtime flag, so no dead code ships.
 */
object PlayIntegrity {

    /** The lane table in support/docs/main/hardening.md is driven by this value. */
    const val STATUS: String = "deferred"

    /** What must exist before the lane can become `applied`. */
    val prerequisites: List<String> = listOf(
        "A Play Console account with this application ID (com.mlbb.plus) enrolled for Play Integrity",
        "A first Play upload (internal testing track is enough) so the API can issue tokens",
        "A backend endpoint that calls Google's decodeIntegrityToken with a service account",
        "The classic request hash / nonce-check design reviewed in support/docs/main/hardening.md"
    )

    /**
     * True only when the lane has been implemented and switched on. Nothing reads this
     * today; it exists so a future implementation has one place to flip, and so the
     * status cannot drift from [STATUS] unnoticed.
     */
    const val IS_AVAILABLE: Boolean = false
}
