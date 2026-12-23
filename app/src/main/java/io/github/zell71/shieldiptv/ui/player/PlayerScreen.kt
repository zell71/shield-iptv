package io.github.zell71.shieldiptv.ui.player

import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.LocalAppContainer
import io.github.zell71.shieldiptv.USER_AGENT
import io.github.zell71.shieldiptv.domain.ChannelMerging
import io.github.zell71.shieldiptv.domain.MergedChannel
import kotlinx.coroutines.delay

/**
 * Full-screen live player. Up and Down change channel through the list you came from,
 * Left and Right switch quality when a channel has more than one, OK shows the info bar.
 * One player is reused, so the old stream stops before the next starts.
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    sourceId: Long,
    channels: List<MergedChannel>,
    startIndex: Int,
    onBack: () -> Unit,
) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val ui by container.uiPrefs.state.collectAsState()

    val player = remember {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            .build()
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }

    var index by remember { mutableIntStateOf(startIndex.coerceIn(0, channels.lastIndex)) }
    val channel = channels[index]
    var variantIndex by remember(index) {
        mutableIntStateOf(ChannelMerging.pickVariant(channels[index], ui.preferredQualities))
    }
    var error by remember { mutableStateOf<String?>(null) }
    var infoVisible by remember { mutableStateOf(true) }
    var infoNonce by remember { mutableIntStateOf(0) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(e: PlaybackException) {
                error = "This channel didn't play (${e.errorCodeName})"
                infoVisible = true
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(index, variantIndex) {
        val variant = channels[index].variants.getOrNull(variantIndex) ?: return@LaunchedEffect
        val url = container.repository.streamUrl(sourceId, variant)
        if (url == null) {
            error = "This channel's address couldn't be built"
            return@LaunchedEffect
        }
        error = null
        player.setMediaItem(MediaItem.fromUri(url))
        player.prepare()
        player.playWhenReady = true
        infoVisible = true
        infoNonce++
    }

    LaunchedEffect(infoNonce) {
        delay(4_000)
        if (error == null) infoVisible = false
    }

    BackHandler(onBack = onBack)

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .focusable()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val variants = channels[index].variants.size
                when (event.key) {
                    Key.DirectionUp -> { index = (index - 1 + channels.size) % channels.size; true }
                    Key.DirectionDown -> { index = (index + 1) % channels.size; true }
                    Key.DirectionLeft -> {
                        if (variants > 1) variantIndex = (variantIndex - 1 + variants) % variants
                        infoVisible = true; infoNonce++; true
                    }
                    Key.DirectionRight -> {
                        if (variants > 1) variantIndex = (variantIndex + 1) % variants
                        infoVisible = true; infoNonce++; true
                    }
                    Key.DirectionCenter, Key.Enter -> { infoVisible = !infoVisible; infoNonce++; true }
                    else -> false
                }
            },
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    keepScreenOn = true
                    this.player = player
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (infoVisible) {
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(40.dp)
                    .background(Color(0xCC000000), RoundedCornerShape(12.dp))
                    .padding(20.dp),
            ) {
                Text(channel.name, style = MaterialTheme.typography.headlineSmall, color = Color.White)
                val variant = channel.variants.getOrNull(variantIndex)
                if (channel.variants.size > 1 && variant != null) {
                    Text(
                        "Quality: ${variant.label}  (Left and Right to switch)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                    )
                }
                Text(
                    "${index + 1} of ${channels.size} · Up and Down to change channel",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFBBBBBB),
                )
                error?.let { Text(it, color = Color(0xFFFF8A80), style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}
