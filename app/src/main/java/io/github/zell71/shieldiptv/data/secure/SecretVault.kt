package io.github.zell71.shieldiptv.data.secure

import java.security.SecureRandom
import java.util.Base64

/** Where logins and keys are kept. The app uses [SecretStore]; tests use one in memory. */
interface SecretVault {
    fun put(sourceId: Long, secrets: SourceSecrets)
    fun get(sourceId: Long): SourceSecrets?
    fun remove(sourceId: Long)

    /** A single secret value that isn't tied to a source, such as your TMDB key. */
    fun putText(key: String, value: String?)
    fun getText(key: String): String?

    /** The random key for database values (see FieldCipher), made on first use. */
    fun fieldKey(): ByteArray

    /** Drops that key, so the next one is made fresh. Only for when nothing encrypted with it is left. */
    fun removeFieldKey()
}

/** The saved key for addresses exists but can't be opened right now, so a new one must not replace it. */
class KeyUnreadableException : Exception(
    "This TV couldn't unlock its saved addresses. Restart it, or remove the playlist and add it again."
)

/**
 * Reads the key for database values, or makes one if there has never been one. A key that's stored but
 * can't be read is tried again and then reported: making a new one would lose every saved address.
 */
internal fun loadOrMakeFieldKey(isStored: () -> Boolean, read: () -> String?, save: (String) -> Unit): ByteArray {
    if (isStored()) {
        repeat(3) { read()?.let { return Base64.getDecoder().decode(it) } }
        throw KeyUnreadableException()
    }
    val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
    save(Base64.getEncoder().encodeToString(key))
    return key
}
