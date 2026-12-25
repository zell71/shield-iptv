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

    private fun entry(info: String, url: String = "http://example.invalid/1.ts", between: String = "") =
        M3uParser.parse("#EXTM3U\n$info\n$between\n$url".lineSequence()).entries.singleOrNull()

    @Test fun singleQuotesWork() {
        val e = entry("#EXTINF:-1 tvg-id='a.b' group-title='News, live',Sample")!!
        assertEquals("a.b", e.tvgId)
        assertEquals("News, live", e.group)
        assertEquals("Sample", e.name)
    }

    @Test fun quotesInsideTheNameAreKept() =
        assertEquals("The \"Best\" Channel, HD", entry("#EXTINF:-1 group-title=\"A\",The \"Best\" Channel, HD")!!.name)

    @Test fun groupsCanComeFromTheirOwnLine() {
        assertEquals("Sport", entry("#EXTINF:-1,Sample", between = "#EXTGRP:Sport")!!.group)
        assertEquals("From the name line", entry("#EXTINF:-1 group-title=\"From the name line\",Sample", between = "#EXTGRP:Sport")!!.group)
    }

    @Test fun aLiveStreamWithAMovieInItsQueryIsKept() {
        assertEquals("Sample", entry("#EXTINF:-1,Sample", "http://example.invalid/live.m3u8?next=/movie/a.mp4")?.name)
        assertEquals(null, entry("#EXTINF:-1,Sample", "http://example.invalid/a.mp4?token=1"))
    }

    @Test fun aMissingHeaderIsNoticed() {
        assertEquals(false, M3uParser.parse("<html><body>Sign in</body></html>".lineSequence()).hasHeader)
        assertEquals(true, M3uParser.parse("\uFEFF#EXTM3U".lineSequence()).hasHeader)
    }

    @Test fun serverAddressesAreTidied() {
        val expected = "http://example.invalid:8080/"
        listOf("example.invalid:8080", "http://example.invalid:8080/", "http://example.invalid:8080/player_api.php?username=u",
            "http://example.invalid:8080/get.php?username=u&type=m3u_plus", "HTTP://example.invalid:8080/xmltv.php")
            .forEach { assertEquals(it, expected, XtreamUrls.base(it).toString()) }
        assertEquals("https://example.invalid/panel", XtreamUrls.base("https://example.invalid/panel/").toString())
    }

    @Test fun plainHttpIsSpottedHoweverItsTyped() {
        listOf("example.invalid:8080", "http://example.invalid", " HTTP://example.invalid").forEach { assertEquals(it, true, XtreamUrls.sendsPlainHttp(it)) }
        listOf("https://example.invalid", " HTTPS://example.invalid", "", "  ").forEach { assertEquals(it, false, XtreamUrls.sendsPlainHttp(it)) }
    }
}
