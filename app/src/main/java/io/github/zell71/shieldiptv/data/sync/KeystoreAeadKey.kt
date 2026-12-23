package io.github.zell71.shieldiptv.data.sync

import android.security.keystore.KeyProperties
import android.security.keystore.KeyProtection
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The sync key, imported into the Android Keystore once the passphrase is checked. From then on the
 * key can be used but not read back out, and the passphrase isn't kept anywhere.
 */
class KeystoreAeadKey(private val alias: String = ALIAS) : AeadKey {

    override fun encrypt(plain: ByteArray, aad: ByteArray): Pair<ByteArray, ByteArray> {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(aad)
        val out = cipher.doFinal(plain)
        return cipher.iv to out
    }

    override fun decrypt(iv: ByteArray, cipherText: ByteArray, aad: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(cipherText)
    }

    private fun key(): SecretKey = keyStore().getKey(alias, null) as? SecretKey
        ?: throw IllegalStateException("The sync key isn't on this TV")

    companion object {
        const val ALIAS = "shield_iptv_sync"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

        /** Stores the key, then wipes the copy that was in memory. */
        fun import(raw: ByteArray, alias: String = ALIAS) {
            try {
                keyStore().setEntry(
                    alias,
                    KeyStore.SecretKeyEntry(SecretKeySpec(raw, KeyProperties.KEY_ALGORITHM_AES)),
                    KeyProtection.Builder(KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .build(),
                )
            } finally {
                raw.fill(0)
            }
        }

        fun exists(alias: String = ALIAS): Boolean = runCatching { keyStore().containsAlias(alias) }.getOrDefault(false)

        fun delete(alias: String = ALIAS) {
            runCatching { keyStore().deleteEntry(alias) }
        }
    }
}
