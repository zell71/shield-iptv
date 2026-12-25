package io.github.zell71.shieldiptv.domain

import io.github.zell71.shieldiptv.ui.player.bufferBytes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PoliciesTest {
    // Media3's numbers for these errors.
    private val networkFailed = 2001
    private val badStatus = 2004
    private val decoderFailed = 4001

    @Test fun shortDropsAreTriedAgainForLongerAndLonger() {
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 8_000L, null), (0..5).map { RetryPolicy.waitMs(it, networkFailed, null) })
        assertEquals("a stream that just ended", 1_000L, RetryPolicy.waitMs(0, null, null))
        assertEquals("a busy server", 1_000L, RetryPolicy.waitMs(0, badStatus, 503))
    }

    @Test fun aRefusalOrAFormatThisTvCannotPlayIsFinal() {
        listOf(401, 403, 404).forEach { assertNull(RetryPolicy.waitMs(0, badStatus, it)) }
        assertNull(RetryPolicy.waitMs(0, decoderFailed, null))
    }

    @Test fun buffersFitTheDevice() {
        val mb = 1024 * 1024
        assertEquals(listOf(32 * mb, 48 * mb, 64 * mb, 96 * mb), listOf(128, 192, 256, 512).map { bufferBytes(it) })
        assertEquals(24 * mb, bufferBytes(48))
    }

    @Test fun defaultsFollowTheTvsCountry() {
        assertEquals("AU", Regions.tmdb("AU"))
        assertEquals("GB", Regions.tmdb("gb"))
        listOf("", "419", "nonsense").forEach { assertEquals("US", Regions.tmdb(it)) }
        assertEquals("UK", Regions.pinned("GB"))
        assertEquals("AU", Regions.pinned("AU"))
        assertEquals("US", Regions.pinned(""))
    }
}
