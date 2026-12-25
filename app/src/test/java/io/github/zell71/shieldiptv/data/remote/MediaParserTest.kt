package io.github.zell71.shieldiptv.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaParserTest {
    private fun fixture(name: String) = javaClass.getResource("/fixtures/$name")!!.readText()

    @Test fun movies() {
        val movies = MediaParser.parseMovies(fixture("vod_streams.json"))
        assertEquals(2, movies.size)
        val first = movies[0]
        assertEquals("101", first.streamId)
        assertEquals("mkv", first.extension)
        assertEquals(7.4, first.rating!!, 0.01)
        assertEquals(1734900000000L, first.addedAt)
        assertEquals("55501", first.tmdbId)
        val second = movies[1]
        assertEquals("mp4", second.extension)
        assertNull(second.posterUrl)
        assertNull(second.rating)
        assertNull(second.tmdbId)
    }

    @Test fun moviesCanBeMappedAsTheyreRead() {
        val seen = mutableListOf<String>()
        val names = MediaParser.parseMovies(XtreamParser.objects(fixture("vod_streams.json").byteInputStream())) { seen += it.streamId; it.name }
        assertEquals(2, names.size)
        assertEquals("101", seen.first())
    }

    @Test fun series() {
        val s = MediaParser.parseSeries(fixture("series.json")).single()
        assertEquals("7", s.seriesId)
        assertEquals("https://img.example.invalid/s7b.jpg", s.backdropUrl)
        assertEquals(1734000000000L, s.updatedAt)
    }

    @Test fun seriesInfoGoesByEpisodes() {
        val d = MediaParser.parseSeriesInfo(fixture("series_info.json"))
        assertEquals(listOf(1, 2), d.seasons.map { it.number })
        assertEquals("Season 2", d.seasons[1].name)
        assertEquals(listOf("9000", "9001", "9002"), d.episodes.map { it.id })
        assertEquals(2600, d.episodes[1].durationSecs)
        assertEquals("mp4", d.episodes[0].extension)
    }

    @Test fun seriesInfoAsArrays() {
        val body = """{"info":{},"episodes":[[{"id":"1","episode_num":1,"season":1,"title":"A"}],[{"id":"2","episode_num":1,"season":2,"title":"B"}]]}"""
        val d = MediaParser.parseSeriesInfo(body)
        assertEquals(listOf(1, 2), d.seasons.map { it.number })
    }

    @Test fun movieInfo() {
        val d = MediaParser.parseMovieInfo(fixture("vod_info.json"))
        assertEquals(6420, d.durationSecs)
        assertEquals("D. Director", d.director)
        assertEquals("https://img.example.invalid/101b.jpg", d.backdropUrl)
    }
}
