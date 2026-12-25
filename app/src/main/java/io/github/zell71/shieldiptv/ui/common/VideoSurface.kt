package io.github.zell71.shieldiptv.ui.common

import android.content.Context
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView

/** Whether the TV should stay awake: while something plays or loads, but not while it's paused. */
fun keepsScreenOn(player: Player): Boolean =
    player.isPlaying || (player.playWhenReady && player.playbackState == Player.STATE_BUFFERING)

/** Shows the shared player. Only one is on screen at a time: the guide's preview or full screen. */
@Composable
fun VideoSurface(player: Player, modifier: Modifier = Modifier) {
    AndroidView(
        factory = { ctx -> PlayerFrame(ctx, player) },
        onRelease = { it.release() },
        modifier = modifier,
    )
}

/** The player's view, which lets the screensaver start once playback has stopped or been paused. */
private class PlayerFrame(context: Context, private val player: Player) : FrameLayout(context), Player.Listener {
    private val view = PlayerView(context).also {
        it.useController = false
        it.player = player
    }

    init {
        addView(view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        player.addListener(this)
        keepScreenOn = keepsScreenOn(player)
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) = update()
    override fun onPlaybackStateChanged(playbackState: Int) = update()
    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = update()

    private fun update() {
        keepScreenOn = keepsScreenOn(player)
    }

    fun release() {
        player.removeListener(this)
        view.player = null
    }
}
