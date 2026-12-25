package io.github.zell71.shieldiptv.ui

import androidx.compose.ui.input.key.Key
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import io.github.zell71.shieldiptv.data.db.KIND_MOVIE
import io.github.zell71.shieldiptv.ui.common.keepsScreenOn
import io.github.zell71.shieldiptv.ui.media.PlayRequest
import io.github.zell71.shieldiptv.ui.media.VodControls
import io.github.zell71.shieldiptv.ui.media.progressOf
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Just enough of a player to press buttons on. Anything a test doesn't expect to be used fails it. */
private class FakePlayer(var position: Long = 0, var length: Long = 100_000) {
    var playing = true
    var error: PlaybackException? = null
    var playbackState = Player.STATE_READY
    val calls = mutableListOf<String>()

    val player: Player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, args ->
        when (method.name) {
            "getCurrentPosition" -> position
            "getDuration" -> length
            "getPlayWhenReady" -> playing
            "setPlayWhenReady" -> { playing = args[0] as Boolean; null }
            "isPlaying" -> playing && playbackState == Player.STATE_READY
            "getPlaybackState" -> playbackState
            "getPlayerError" -> error
            "seekTo" -> { position = args[0] as Long; null }
            "stop" -> { calls += "stop"; playbackState = Player.STATE_IDLE; null }
            "prepare" -> { calls += "prepare"; error = null; playbackState = Player.STATE_BUFFERING; null }
            else -> error("not expected: ${method.name}")
        }
    } as Player
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class VodControlsTest {
    private val fake = FakePlayer(position = 50_000)
    private val controls = VodControls(fake.player)

    @Test fun leavingTheAppStopsAndComingBackWaitsAtTheSamePlace() {
        controls.leave()
        assertEquals(listOf("stop"), fake.calls)
        assertFalse(fake.playing)
        controls.comeBack()
        assertEquals(listOf("stop", "prepare"), fake.calls)
        assertFalse("paused until you press OK", fake.playing)
        assertEquals(50_000, fake.position)
        controls.onKey(Key.DirectionCenter)
        assertTrue(fake.playing)
    }

    @Test fun startingUpDoesNotCountAsComingBack() {
        controls.comeBack()
        assertEquals(emptyList<String>(), fake.calls)
    }

    @Test fun okPausesEvenWhileItLoads() {
        fake.playbackState = Player.STATE_BUFFERING
        controls.onKey(Key.Enter)
        assertFalse(fake.playing)
        controls.onKey(Key.Enter)
        assertTrue(fake.playing)
    }

    @Test fun okAfterAnErrorTriesAgain() {
        fake.error = PlaybackException("made up", null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        controls.onKey(Key.DirectionCenter)
        assertEquals(listOf("prepare"), fake.calls)
        assertTrue(fake.playing)
    }

    @Test fun skippingStaysInsideTheFilm() {
        controls.onKey(Key.DirectionRight)
        assertEquals(80_000, fake.position)
        controls.onKey(Key.DirectionRight)
        assertEquals("stops short of the end", 95_000, fake.position)
        controls.onKey(Key.MediaFastForward)
        assertEquals("and never goes backwards", 95_000, fake.position)
        fake.position = 4_000
        controls.onKey(Key.DirectionLeft)
        assertEquals(0, fake.position)
        fake.length = -1
        controls.onKey(Key.DirectionRight)
        assertEquals("a length that isn't known yet doesn't matter", 30_000, fake.position)
    }

    @Test fun mediaKeysDoWhatTheySay() {
        controls.onKey(Key.MediaPlay)
        assertTrue("already playing", fake.playing)
        controls.onKey(Key.MediaPause)
        assertFalse(fake.playing)
        controls.onKey(Key.MediaPause)
        assertFalse(fake.playing)
        controls.onKey(Key.MediaPlay)
        assertTrue(fake.playing)
        controls.onKey(Key.MediaPlayPause)
        assertFalse(fake.playing)
        assertFalse("Back is left alone", controls.onKey(Key.Back))
    }

    @Test fun theScreensaverCanStartWhilePaused() {
        assertTrue(keepsScreenOn(fake.player))
        fake.playbackState = Player.STATE_BUFFERING
        assertTrue(keepsScreenOn(fake.player))
        fake.playing = false
        assertFalse(keepsScreenOn(fake.player))
        fake.playbackState = Player.STATE_READY
        assertFalse(keepsScreenOn(fake.player))
    }

    @Test fun thePlaceIsReadBeforeThePlayerGoes() {
        val film = PlayRequest(1, KIND_MOVIE, "9", "mkv", "Sample Film", null)
        fake.position = 754_000
        fake.length = 5_400_000
        val row = progressOf(film, fake.player, now = 5)!!
        fake.position = 0
        assertEquals(754_000, row.positionMs)
        assertEquals(5_400_000, row.durationMs)
        assertEquals("9", row.itemId)
        assertNull("a replayed show isn't kept", progressOf(film.copy(catchupUrl = "http://example.invalid"), fake.player, 5))
    }
}
