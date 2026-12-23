package io.github.zell71.shieldiptv.data.sync

import java.security.SecureRandom
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ProfileCryptoTest {
    // Small settings so the tests run fast; the TV uses 64 MiB and three passes.
    private val params = ProfileCrypto.newParams(SecureRandom(), memoryKiB = 64, iterations = 1)
    private val plain = """{"sources":[{"password":"hunter2"}]}""".toByteArray()

    private fun key(pass: String, p: KeyParams = params) = RawAeadKey(ProfileCrypto.derive(pass.toCharArray(), p))

    @Test fun roundTrip() {
        val sealed = ProfileCrypto.seal(key("correct horse"), params, "acct-1", plain)
        assertArrayEquals(plain, ProfileCrypto.open(key("correct horse"), sealed, "acct-1"))
        assertEquals(params, ProfileCrypto.params(sealed))
    }

    @Test fun nothingReadableInTheFile() {
        val sealed = ProfileCrypto.seal(key("correct horse"), params, "acct-1", plain)
        assertFalse(String(sealed, Charsets.ISO_8859_1).contains("hunter2"))
        assertFalse(String(sealed, Charsets.ISO_8859_1).contains("password"))
    }

    @Test(expected = WrongPassphraseException::class)
    fun wrongPassphraseFails() {
        val sealed = ProfileCrypto.seal(key("correct horse"), params, "acct-1", plain)
        ProfileCrypto.open(key("wrong horse"), sealed, "acct-1")
    }

    @Test(expected = WrongPassphraseException::class)
    fun fileFromAnotherAccountFails() {
        val sealed = ProfileCrypto.seal(key("correct horse"), params, "acct-1", plain)
        ProfileCrypto.open(key("correct horse"), sealed, "acct-2")
    }

    @Test(expected = WrongPassphraseException::class)
    fun changedByteFails() {
        val sealed = ProfileCrypto.seal(key("correct horse"), params, "acct-1", plain)
        sealed[sealed.size - 5] = (sealed[sealed.size - 5].toInt() xor 1).toByte()
        ProfileCrypto.open(key("correct horse"), sealed, "acct-1")
    }

    @Test(expected = BadProfileException::class)
    fun notAProfile() {
        ProfileCrypto.params("hello world, this is not a profile".toByteArray())
    }

    @Test(expected = BadProfileException::class)
    fun refusesHugeKeySettings() {
        val sealed = ProfileCrypto.seal(key("correct horse"), params, "acct-1", plain)
        // Memory field starts after "SIPT" and the version byte.
        sealed[5] = 0x7f
        ProfileCrypto.params(sealed)
    }

    @Test fun sameInputsGiveSameKeyAndNewSaltGivesNew() {
        assertArrayEquals(ProfileCrypto.derive("abc12345".toCharArray(), params), ProfileCrypto.derive("abc12345".toCharArray(), params))
        val other = ProfileCrypto.newParams(SecureRandom(), memoryKiB = 64, iterations = 1)
        assertNotEquals(
            ProfileCrypto.derive("abc12345".toCharArray(), params).toList(),
            ProfileCrypto.derive("abc12345".toCharArray(), other).toList(),
        )
    }

    @Test fun eachSaveUsesAFreshNonce() {
        val k = key("correct horse")
        val a = ProfileCrypto.seal(k, params, "acct-1", plain)
        val b = ProfileCrypto.seal(k, params, "acct-1", plain)
        assertNotEquals(a.toList(), b.toList())
    }

    @Test fun passphraseRules() {
        assertEquals(null, SyncManager.passphraseProblem("long enough".toCharArray(), "long enough"))
        assertFalse(SyncManager.passphraseProblem("short".toCharArray(), "short") == null)
        assertFalse(SyncManager.passphraseProblem("long enough".toCharArray(), "long enougH") == null)
    }
}
