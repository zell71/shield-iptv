package io.github.zell71.shieldiptv.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView

/** Shows the shared player. Only one is on screen at a time: the guide's preview or full screen. */
@Composable
fun VideoSurface(player: Player, modifier: Modifier = Modifier) {
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                keepScreenOn = true
                this.player = player
            }
        },
        onRelease = { it.player = null },
        modifier = modifier,
    )
}
