package io.github.zell71.shieldiptv.data.secure

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Everything secret about a source. Never logged, never shown, never leaves the device. */
@Serializable
data class SourceSecrets(
    val serverUrl: String? = null,
    val username: String? = null,
    val password: String? = null,
    val playlistUrl: String? = null,
    val guideUrl: String? = null,
) {
    override fun toString() = "SourceSecrets(***)"
}

/** Encrypts source secrets with an AES key held in the Android Keystore. */
class SecretStore(context: Context) {
    private val prefs = context.getSharedPreferences("secure_sources", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun put(sourceId: Long, secrets: SourceSecrets) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(json.encodeToString(SourceSecrets.serializer(), secrets).toByteArray())
        val stored = encode(cipher.iv) + ":" + encode(encrypted)
        prefs.edit().putString(name(sourceId), stored).apply()
    }

    fun get(sourceId: Long): SourceSecrets? {
        val stored = prefs.getString(name(sourceId), null) ?: return null
        val parts = stored.split(':')
        if (parts.size != 2) return null
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, decode(parts[0])))
            val plain = String(cipher.doFinal(decode(parts[1])))
            json.decodeFromString(SourceSecrets.serializer(), plain)
        }.getOrNull()
    }

    /** A single secret value that isn't tied to a source, such as your TMDB key. */
    fun putText(key: String, value: String?) {
        if (value.isNullOrBlank()) {
            prefs.edit().remove("text_$key").apply()
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(value.trim().toByteArray())
        prefs.edit().putString("text_$key", encode(cipher.iv) + ":" + encode(encrypted)).apply()
    }

    fun getText(key: String): String? {
        val parts = prefs.getString("text_$key", null)?.split(':') ?: return null
        if (parts.size != 2) return null
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, decode(parts[0])))
            String(cipher.doFinal(decode(parts[1])))
        }.getOrNull()
    }

    /** The random key for database values (see FieldCipher), made on first use. */
    fun fieldKey(): ByteArray {
        getText(FIELD_KEY)?.let { return Base64.decode(it, Base64.NO_WRAP) }
        val key = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
        putText(FIELD_KEY, Base64.encodeToString(key, Base64.NO_WRAP))
        return key
    }

    fun remove(sourceId: Long) {
        prefs.edit().remove(name(sourceId)).apply()
    }

    private fun name(sourceId: Long) = "source_$sourceId"

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun decode(text: String) = Base64.decode(text, Base64.NO_WRAP)

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "shield_iptv_sources"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val FIELD_KEY = "db_field_key"
    }
}
