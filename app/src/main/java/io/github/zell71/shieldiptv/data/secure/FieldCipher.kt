package io.github.zell71.shieldiptv.data.secure

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypts single values kept in the app's database, such as M3U stream addresses, which often carry the
 * provider's username and password. The key is random, made once per install, and stored wrapped by the
 * Android Keystore, so the database file on its own reveals nothing.
 *
 * Software AES-GCM is used (not a Keystore cipher per value), because a playlist can have tens of
 * thousands of channels.
 */
class FieldCipher(private val key: () -> ByteArray) {
    private val random = SecureRandom()
    private var cached: SecretKeySpec? = null

    /** Throws KeyUnreadableException when the saved key exists but can't be opened. */
    @Synchronized
    private fun cachedKey(): SecretKeySpec = cached ?: SecretKeySpec(key(), "AES").also { cached = it }

    /** Drops the stored key and the one held in memory together, once nothing locked with it is left. */
    @Synchronized
    fun dropKey(removeStored: () -> Unit) {
        removeStored()
        cached = null
    }

    fun seal(value: String?): String? {
        if (value == null) return null
        if (value.startsWith(PREFIX)) return value
        val iv = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, cachedKey(), GCMParameterSpec(128, iv))
        return PREFIX + Base64.getEncoder().withoutPadding().encodeToString(iv + cipher.doFinal(value.toByteArray()))
    }

    /** Values saved before encryption was added come back as they are. A damaged value gives null. */
    fun open(value: String?): String? {
        if (value == null || !value.startsWith(PREFIX)) return value
        val secret = cachedKey()
        return runCatching {
            val bytes = Base64.getDecoder().decode(value.removePrefix(PREFIX))
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, bytes, 0, 12))
            String(cipher.doFinal(bytes, 12, bytes.size - 12))
        }.getOrNull()
    }

    private companion object {
        const val PREFIX = "enc1:"
    }
}
