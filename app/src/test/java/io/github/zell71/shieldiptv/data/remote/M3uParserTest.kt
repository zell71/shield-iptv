package io.github.zell71.shieldiptv.data.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class M3uParserTest {
    private val sample = """
        #EXTM3U url-tvg="http://example.invalid/guide.xml"
        #EXTINF:-1 tvg-id="sample.one" tvg-name="UK: SAMPLE ONE" tvg-logo="http://example.invalid/1.png" group-title="UK| GENERAL",UK: SAMPLE ONE
        http://example.invalid/live/u/p/1.ts
        #EXTINF:-1 tvg-id="" group-title="UK| NEWS",UK: SAMPLE NEWS, LIVE
        http://example.invalid/live/u/p/2.ts
        #EXTINF:-1 group-title="Movies",Sample Movie (2024)
        http://example.invalid/movie/u/p/3.mp4
    """.trimIndent()

    @Test fun readsLiveChannelsAndSkipsMovies() {
        val playlist = M3uParser.parse(sample.lineSequence())
        assertEquals("http://example.invalid/guide.xml", playlist.epgUrl)
        assertEquals(2, playlist.entries.size)
        val first = playlist.entries[0]
        assertEquals("UK: SAMPLE ONE", first.name)
        assertEquals("sample.one", first.tvgId)
        assertEquals("UK| GENERAL", first.group)
    }

    @Test fun commaInsideTheNameIsKept() {
        val playlist = M3uParser.parse(sample.lineSequence())
        assertEquals("UK: SAMPLE NEWS, LIVE", playlist.entries[1].name)
        assertEquals(null, playlist.entries[1].tvgId)
    }
}
