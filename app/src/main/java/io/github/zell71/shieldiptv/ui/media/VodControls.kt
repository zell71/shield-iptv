package io.github.zell71.shieldiptv.ui.media

import androidx.compose.ui.input.key.Key
import androidx.media3.common.Player

/** What the remote and the TV do to a movie or a replay, kept apart from the screen so it can be tested. */
class VodControls(private val player: Player) {
    /** True after you left the app, until you come back. */
    var away = false
        private set

    /** Leaving the app closes the stream, so it stops making sound and lets go of the provider's connection. */
    fun leave() {
        if (away) return
        away = true
        player.playWhenReady = false
        // Keeps the title and the place in it.
        player.stop()
    }

    /** Back in the app: the same title at the same place, paused until you press OK. */
    fun comeBack() {
        if (!away) return
        away = false
        player.prepare()
    }

    fun togglePause() {
        // After an error the player has let go of the stream and has to open it again.
        if (player.playerError != null) {
            player.prepare()
            player.playWhenReady = true
        } else {
            player.playWhenReady = !player.playWhenReady
        }
    }

    fun skip(byMs: Long) {
        val from = player.currentPosition
        val length = player.duration
        var to = (from + byMs).coerceAtLeast(0)
        // Skipping stops just short of the end, so it can't jump into the next episode by itself.
        if (byMs > 0 && length > 0) to = to.coerceAtMost(maxOf(length - END_GAP_MS, from))
        player.seekTo(to)
    }

    /** Returns false for keys the player has no use for, so Back and the volume work as usual. */
    fun onKey(key: Key): Boolean {
        when (key) {
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.MediaPlayPause, Key.Spacebar -> togglePause()
            Key.MediaPlay -> if (!player.playWhenReady || player.playerError != null) togglePause()
            Key.MediaPause -> player.playWhenReady = false
            Key.DirectionLeft, Key.MediaRewind -> skip(-BACK_MS)
            Key.DirectionRight, Key.MediaFastForward -> skip(FORWARD_MS)
            Key.DirectionUp, Key.DirectionDown -> Unit
            else -> return false
        }
        return true
    }

    companion object {
        const val BACK_MS = 10_000L
        const val FORWARD_MS = 30_000L
        const val END_GAP_MS = 5_000L
    }
}
