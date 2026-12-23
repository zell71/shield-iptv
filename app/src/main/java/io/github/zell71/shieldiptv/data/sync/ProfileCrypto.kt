package io.github.zell71.shieldiptv.data.sync

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

/** How the passphrase is stretched into a key. Stored in the file's header; the salt is random per profile. */
data class KeyParams(val memoryKiB: Int, val iterations: Int, val parallelism: Int, val salt: ByteArray) {
    override fun equals(other: Any?) = other is KeyParams && memoryKiB == other.memoryKiB &&
        iterations == other.iterations && parallelism == other.parallelism && salt.contentEquals(other.salt)
    override fun hashCode() = salt.contentHashCode()
    override fun toString() = "KeyParams(m=$memoryKiB KiB, t=$iterations, p=$parallelism)"
}

/** AES-256-GCM with a key that never leaves where it's kept (the Android Keystore on the TV). */
interface AeadKey {
    fun encrypt(plain: ByteArray, aad: ByteArray): Pair<ByteArray, ByteArray>
    fun decrypt(iv: ByteArray, cipherText: ByteArray, aad: ByteArray): ByteArray
}

/** A key held in memory. Used to check a passphrase and in tests; the TV keeps its key in the Keystore. */
class RawAeadKey(private val key: ByteArray) : AeadKey {
    private val random = SecureRandom()

    override fun encrypt(plain: ByteArray, aad: ByteArray): Pair<ByteArray, ByteArray> {
        val iv = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)
        return iv to cipher.doFinal(plain)
    }

    override fun decrypt(iv: ByteArray, cipherText: ByteArray, aad: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(cipherText)
    }
}

class WrongPassphraseException : GeneralSecurityException("That passphrase doesn't open this profile")
class BadProfileException(message: String) : GeneralSecurityException(message)

/**
 * The encrypted profile file. Everything is encrypted on the TV before upload, so Google only ever
 * stores scrambled bytes:
 *
 *     "SIPT" | version | Argon2id memory, iterations, parallelism | salt | nonce | AES-GCM cipher text
 *
 * The header and the Google account id are bound in as associated data, so the file can't be moved to
 * another account or have its header changed without the decryption failing.
 */
object ProfileCrypto {
    private val MAGIC = byteArrayOf('S'.code.toByte(), 'I'.code.toByte(), 'P'.code.toByte(), 'T'.code.toByte())
    private const val VERSION: Byte = 1
    const val MIN_PASSPHRASE = 8

    /** About a second on a Shield: 64 MiB, three passes. */
    fun newParams(random: SecureRandom = SecureRandom(), memoryKiB: Int = 64 * 1024, iterations: Int = 3) =
        KeyParams(memoryKiB, iterations, 1, ByteArray(16).also(random::nextBytes))

    /** Argon2id. The result is the 256-bit AES key; the caller wipes it once it's in the Keystore. */
    fun derive(passphrase: CharArray, params: KeyParams): ByteArray {
        checkParams(params)
        val argon = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withMemoryAsKB(params.memoryKiB)
            .withIterations(params.iterations)
            .withParallelism(params.parallelism)
            .withSalt(params.salt)
            .build()
        val out = ByteArray(32)
        Argon2BytesGenerator().apply { init(argon) }.generateBytes(passphrase, out)
        return out
    }

    fun seal(key: AeadKey, params: KeyParams, accountId: String, plain: ByteArray): ByteArray {
        val header = header(params)
        val (iv, cipherText) = key.encrypt(gzip(plain), header + accountId.toByteArray())
        val out = ByteArrayOutputStream()
        DataOutputStream(out).apply {
            write(header)
            writeByte(iv.size)
            write(iv)
            write(cipherText)
        }
        return out.toByteArray()
    }

    /** Reads just the key settings, so a new TV can stretch the passphrase the same way. */
    fun params(envelope: ByteArray): KeyParams = parse(envelope).params

    fun open(key: AeadKey, envelope: ByteArray, accountId: String): ByteArray {
        val parsed = parse(envelope)
        val plain = try {
            key.decrypt(parsed.iv, parsed.cipherText, parsed.header + accountId.toByteArray())
        } catch (e: AEADBadTagException) {
            throw WrongPassphraseException()
        }
        return gunzip(plain)
    }

    private class Parsed(val params: KeyParams, val header: ByteArray, val iv: ByteArray, val cipherText: ByteArray)

    private fun parse(envelope: ByteArray): Parsed = try {
        val input = DataInputStream(ByteArrayInputStream(envelope))
        val magic = ByteArray(4).also(input::readFully)
        if (!magic.contentEquals(MAGIC)) throw BadProfileException("This isn't a Shield IPTV profile")
        val version = input.readByte()
        if (version != VERSION) throw BadProfileException("This profile was saved by a newer version of the app")
        val memory = input.readInt()
        val iterations = input.readInt()
        val parallelism = input.readUnsignedByte()
        val salt = ByteArray(input.readUnsignedByte()).also(input::readFully)
        val params = KeyParams(memory, iterations, parallelism, salt)
        checkParams(params)
        val headerLength = envelope.size - input.available()
        val iv = ByteArray(input.readUnsignedByte()).also(input::readFully)
        if (iv.size !in 12..16) throw BadProfileException("The profile file is damaged")
        val cipherText = ByteArray(input.available()).also(input::readFully)
        if (cipherText.size < 16) throw BadProfileException("The profile file is damaged")
        Parsed(params, envelope.copyOfRange(0, headerLength), iv, cipherText)
    } catch (e: java.io.EOFException) {
        throw BadProfileException("The profile file is damaged")
    }

    private fun header(params: KeyParams): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).apply {
            write(MAGIC)
            writeByte(VERSION.toInt())
            writeInt(params.memoryKiB)
            writeInt(params.iterations)
            writeByte(params.parallelism)
            writeByte(params.salt.size)
            write(params.salt)
        }
        return out.toByteArray()
    }

    /** Refuses settings a damaged or hostile file could use to tie the TV up. */
    private fun checkParams(p: KeyParams) {
        if (p.memoryKiB !in 8..256 * 1024 || p.iterations !in 1..10 || p.parallelism !in 1..4 || p.salt.size !in 16..32) {
            throw BadProfileException("The profile's key settings aren't ones this app uses")
        }
    }

    private fun gzip(bytes: ByteArray): ByteArray =
        ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(bytes) } }.toByteArray()

    private fun gunzip(bytes: ByteArray): ByteArray =
        GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }
}
