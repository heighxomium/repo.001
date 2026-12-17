package com.mlbb.plus.ui.model.access

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

/**
 * The nonce half of Google sign-in: the value this device sends to Google, and the value it keeps.
 *
 * Google binds an ID token to the request that asked for it by signing a nonce, and Supabase
 * refuses a token whose nonce does not match the one submitted alongside it. The two halves are
 * deliberately different: Google receives the SHA-256 (hex) because that is what the credential
 * API is handed, while Auth receives the raw value and hashes it itself. Someone who sees one of
 * them -- a token in transit, a request body in a proxy log -- still cannot build a working pair.
 *
 * [newGoogleNonce] is drawn from [SecureRandom] on every attempt. A repeating value would let a
 * captured token be replayed into a later attempt on the same account.
 */

/** Bytes of entropy per nonce: 32 bytes (256 bits), hex-encoded, is 64 characters. */
private const val NONCE_BYTES = 32

/** A fresh, unpredictable nonce, lower-case hex so no transport can normalise or re-encode it. */
internal fun newGoogleNonce(random: SecureRandom = SecureRandom()): String {
    val bytes = ByteArray(NONCE_BYTES)
    random.nextBytes(bytes)
    return bytes.toHex()
}

/** What Google signs: the lower-case SHA-256 hex digest of [nonce], taken over its UTF-8 bytes. */
internal fun googleNonceHash(nonce: String): String =
    MessageDigest.getInstance("SHA-256").digest(nonce.toByteArray(Charsets.UTF_8)).toHex()

private fun ByteArray.toHex(): String = joinToString("") { byte -> "%02x".format(Locale.ROOT, byte) }
