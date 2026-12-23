package io.github.zell71.shieldiptv.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatchupTest {
    // 2026-12-20 19:30 UTC to 20:30 UTC
    private val start = 1_797_795_000_000L
    private val stop = start + 60 * 60_000L
    private val now = stop + 2 * 60 * 60_000L

    @Test fun onlyFinishedShowsInsideTheArchive() {
        assertTrue(Catchup.available(3, start, stop, now))
        assertFalse(Catchup.available(0, start, stop, now))
        assertFalse(Catchup.available(3, start, now + 1, now))
        assertFalse(Catchup.available(1, start, stop, start + 3 * 24 * 60 * 60_000L))
    }

    @Test fun xtreamStartIsInTheProvidersZone() {
        assertEquals(60 to "2026-12-20:19-30", Catchup.xtreamParts(start, stop, "UTC"))
        assertEquals(60 to "2026-12-21:06-30", Catchup.xtreamParts(start, stop, "Australia/Sydney"))
        assertEquals(60 to "2026-12-20:19-30", Catchup.xtreamParts(start, stop, null))
    }

    @Test fun m3uTemplates() {
        val s = start / 1000
        assertEquals("http://h/c.ts?utc=$s&dur=3600", Catchup.m3uUrl("http://h/live.ts", "default", "http://h/c.ts?utc={utc}&dur={duration}", start, stop, now))
        assertEquals("http://h/live.ts?start=$s&end=${stop / 1000}", Catchup.m3uUrl("http://h/live.ts", "append", "?start=\${start}&end=\${end}", start, stop, now))
        assertEquals("http://h/live.ts?utc=$s&lutc=${now / 1000}", Catchup.m3uUrl("http://h/live.ts", "shift", null, start, stop, now))
        assertEquals("http://h/ch/index-$s-3600.m3u8", Catchup.m3uUrl("http://h/ch/index.m3u8", "flussonic", null, start, stop, now))
        assertEquals("http://h/a/20261220/1930", Catchup.fill("http://h/a/{Y}{m}{d}/{H}{M}", start, stop, now))
        assertNull(Catchup.m3uUrl("http://h/live.ts", "default", null, start, stop, now))
    }
}
