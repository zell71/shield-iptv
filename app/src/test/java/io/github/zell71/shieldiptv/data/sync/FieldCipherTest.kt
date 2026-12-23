package io.github.zell71.shieldiptv.data.sync

import io.github.zell71.shieldiptv.data.secure.FieldCipher
import io.github.zell71.shieldiptv.ui.sources.isPlainHttp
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

    @Test fun plainHttpIsSpotted() {
        assertTrue(isPlainHttp(" HTTP://example.invalid:8080"))
        assertFalse(isPlainHttp("https://example.invalid"))
    }
}
