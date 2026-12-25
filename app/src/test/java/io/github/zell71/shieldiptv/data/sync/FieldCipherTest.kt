package io.github.zell71.shieldiptv.data.sync

import io.github.zell71.shieldiptv.data.secure.FieldCipher
import io.github.zell71.shieldiptv.data.secure.KeyUnreadableException
import io.github.zell71.shieldiptv.data.secure.loadOrMakeFieldKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldCipherTest {
    private val cipher = FieldCipher { ByteArray(32) { it.toByte() } }
    private val url = "http://example.invalid:8080/live/someone/hunter2/101.ts"

    @Test fun roundTripHidesTheLogin() {
        val sealed = cipher.seal(url)!!
        assertFalse(sealed.contains("hunter2"))
        assertFalse(sealed.contains("example.invalid"))
        assertEquals(url, cipher.open(sealed))
    }

    @Test fun eachSealIsDifferent() {
        assertNotEquals(cipher.seal(url), cipher.seal(url))
    }

    @Test fun nullAndOldPlainValues() {
        assertNull(cipher.seal(null))
        assertNull(cipher.open(null))
        assertEquals("plain value saved earlier", cipher.open("plain value saved earlier"))
        val once = cipher.seal(url)
        assertEquals("sealing twice changes nothing", once, cipher.seal(once))
    }

    @Test fun wrongKeyOrDamageGivesNull() {
        val sealed = cipher.seal(url)!!
        assertNull(FieldCipher { ByteArray(32) { 7 } }.open(sealed))
        assertNull(cipher.open(sealed.dropLast(3) + "AAA"))
    }

    @Test fun aKeyThatFailsOnceIsReadAgain() {
        val saved = java.util.Base64.getEncoder().encodeToString(ByteArray(32) { 9 })
        var reads = 0
        val key = loadOrMakeFieldKey(isStored = { true }, read = { if (++reads == 1) null else saved }, save = { error("must not replace it") })
        assertEquals(9, key[0].toInt())
    }

    @Test fun aKeyThatCannotBeReadIsNeverReplaced() {
        var replaced = false
        val failed = runCatching { loadOrMakeFieldKey(isStored = { true }, read = { null }, save = { replaced = true }) }
        assertTrue(failed.exceptionOrNull() is KeyUnreadableException)
        assertFalse(replaced)
    }

    @Test fun theFirstKeyIsMadeAndSaved() {
        var saved: String? = null
        val key = loadOrMakeFieldKey(isStored = { false }, read = { null }, save = { saved = it })
        assertEquals(32, key.size)
        assertEquals(saved, java.util.Base64.getEncoder().encodeToString(key))
    }
}
