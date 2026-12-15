package com.mlbb.plus.ui.model.access

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** A stored session. [refreshToken] is the only durable credential; no password is ever kept. */
internal data class StoredSession(
    val userId: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochMillis: Long
)

/**
 * The session storage [DatasetSessionManager] talks to.
 *
 * [SecureSessionStore] is the only production implementation. The interface exists so a test can
 * hand the manager a stored session (and record which thread read or wrote it) without standing up
 * the Android Keystore -- see `SessionRestoreThreadingTest`, which pins P1.01: restoring a session
 * must never do its work on the launching thread. Every method here blocks (Keystore crypto, a
 * `SharedPreferences` commit), so callers on the launch path must hold it on `Dispatchers.IO`.
 */
internal interface SessionStore {
    fun save(session: StoredSession): Boolean
    fun load(): StoredSession?
    fun clear()
}

/**
 * Encrypted-at-rest session storage (contract §8.2 "tokens safely using Android Keystore").
 *
 * The refresh token is the durable credential: it is written as AES/GCM ciphertext whose key is
 * hardware-backed by the Android Keystore and never leaves it. The plaintext access token is
 * short-lived, so it is kept only in memory and re-derived on every launch from the refresh
 * token; this also means a token in a backup, a log or a copied file is not usable on its own.
 *
 * Failures are reported, never hidden: a Keystore that cannot be opened (locked device, wiped
 * key) yields [result] = false and the caller must treat the session as signed out. Backup is
 * disabled application-wide (`AndroidManifest.xml` `allowBackup="false"` plus the extraction
 * rules), so this file never leaves the device through a backup path.
 */
internal class SecureSessionStore(context: Context) : SessionStore {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    /** Persist the session. Returns false when the value could not be encrypted or written. */
    override fun save(session: StoredSession): Boolean {
        return runCatching {
            val payload = listOf(session.userId, session.refreshToken, session.expiresAtEpochMillis.toString())
                .joinToString("\u0000")
            val encrypted = encrypt(payload.toByteArray(Charsets.UTF_8))
            preferences.edit()
                .putString(KEY_USER, session.userId)
                .putString(KEY_PAYLOAD, encrypted)
                .commit()
        }.getOrDefault(false)
    }

    /** Read and decrypt the stored session, or null when absent, unreadable or undecryptable. */
    override fun load(): StoredSession? {
        val userId = preferences.getString(KEY_USER, null) ?: return null
        val encoded = preferences.getString(KEY_PAYLOAD, null) ?: return null
        val plaintext = runCatching { decrypt(encoded) }.getOrNull() ?: return null
        val parts = plaintext.split("\u0000")
        if (parts.size != 3 || parts[0] != userId) return null
        val expires = parts[2].toLongOrNull() ?: return null
        return StoredSession(userId, accessToken = "", refreshToken = parts[1], expiresAtEpochMillis = expires)
    }

    override fun clear() {
        runCatching { preferences.edit().clear().commit() }
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                // No user-authentication requirement: the overlay must also read a session while
                // the game is in the foreground, without a prompt.
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(plaintext: ByteArray): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)
        return Base64.encodeToString(iv + ciphertext, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        if (bytes.size <= GCM_TAG_BITS / 8) throw IllegalArgumentException("Truncated session blob.")
        val iv = bytes.copyOfRange(0, 12)
        val ciphertext = bytes.copyOfRange(12, bytes.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    private companion object {
        const val PREFERENCES_NAME = "mlbb_plus_session"
        const val KEY_USER = "user_id"
        const val KEY_PAYLOAD = "refresh_payload"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "mlbb_plus_session_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
    }
}
