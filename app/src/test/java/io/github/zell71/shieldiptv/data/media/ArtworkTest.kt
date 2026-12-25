package io.github.zell71.shieldiptv.data.media

import io.github.zell71.shieldiptv.data.RepositoryTestBase
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ArtworkTest : RepositoryTestBase() {
    private val found = """{"results":[{"id":1,"poster_path":"/p.jpg","overview":"About it"}]}"""
    private fun look() = runBlocking { media.artwork(isTv = false, title = "Sample Film", year = 2020, tmdbId = null) }
    private fun lookups() = asked["movie"] ?: 0

    @Test fun aLookupThatFailedIsTriedAgain() = runBlocking {
        answer("movie", found)
        media.setTmdbKey("made-up-key")
        listOf(
            { MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST) },
            { MockResponse().setResponseCode(429) },
            { MockResponse().setResponseCode(503) },
        ).forEach { trouble ->
            answer("movie", trouble)
            assertNull(look())
        }
        answer("movie", found)
        assertEquals("https://image.tmdb.org/t/p/w500/p.jpg", look()?.posterUrl)
        val sofar = lookups()
        assertNotNull(look())
        assertEquals("a found picture is remembered", sofar, lookups())
    }

    @Test fun aRealMissIsRememberedUntilThereIsANewKey() = runBlocking {
        media.setTmdbKey("made-up-key")
        answer("movie", """{"results":[]}""")
        assertNull(look())
        answer("movie", found)
        assertNull(look())
        assertEquals(1, lookups())
        media.setTmdbKey("another-key")
        assertNotNull(look())
    }

    @Test fun theKeyCheckTellsARefusalFromNoConnection() = runBlocking {
        answer("configuration", "{}")
        assertEquals(KeyCheck.Works, media.checkTmdbKey("made-up-key"))
        answer("configuration") { MockResponse().setResponseCode(401) }
        assertEquals(KeyCheck.Refused, media.checkTmdbKey("made-up-key"))
        answer("configuration") { MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST) }
        assertEquals(KeyCheck.Unreachable, media.checkTmdbKey("made-up-key"))
    }
}
