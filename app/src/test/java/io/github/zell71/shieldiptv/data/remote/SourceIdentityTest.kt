package io.github.zell71.shieldiptv.data.remote

import io.github.zell71.shieldiptv.data.db.SourceEntity.Companion.TYPE_M3U
import io.github.zell71.shieldiptv.data.db.SourceEntity.Companion.TYPE_XTREAM
import io.github.zell71.shieldiptv.data.secure.SourceSecrets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SourceIdentityTest {
    private fun xtream(server: String, user: String = "u", password: String = "p") =
        sourceIdentity(TYPE_XTREAM, SourceSecrets(serverUrl = server, username = user, password = password))
    private fun m3u(url: String) = sourceIdentity(TYPE_M3U, SourceSecrets(playlistUrl = url))

    @Test fun theSameLoginTypedAnotherWayIsTheSamePlaylist() {
        listOf("http://example.invalid:8080", "EXAMPLE.invalid:8080/", " http://example.invalid:8080/player_api.php ")
            .forEach { assertEquals(it, xtream("example.invalid:8080"), xtream(it)) }
        assertEquals("a new password doesn't make it another playlist", xtream("example.invalid"), xtream("example.invalid", password = "new"))
        assertNotEquals(xtream("example.invalid"), xtream("example.invalid", user = "someone else"))
    }

    @Test fun playlistsAreToldApartByAddress() {
        assertEquals(m3u("https://example.invalid/a.m3u8"), m3u(" https://EXAMPLE.invalid/a.m3u8 "))
        assertNotEquals(m3u("https://example.invalid/a.m3u8"), m3u("https://example.invalid/b.m3u8"))
    }
}
