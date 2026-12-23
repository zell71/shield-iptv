package io.github.zell71.shieldiptv.ui.media

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.LocalAppContainer
import io.github.zell71.shieldiptv.USER_AGENT
import io.github.zell71.shieldiptv.data.db.ProgressEntity
import io.github.zell71.shieldiptv.ui.common.VideoSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class VodOverlayState(
    val title: String,
    val subtitle: String?,
    val positionMs: Long,
    val durationMs: Long,
    val paused: Boolean,
    val error: String?,
    val nextLabel: String?,
    /** A catch-up replay, so Back goes back to live TV. */
    val replay: Boolean = false,
)

/** Plays a movie or episode full screen. OK pauses, Left goes back 10 seconds, Right skips 30, Back saves your place. */
@Composable
fun VodPlayerScreen(start: PlayRequest, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var current by remember { mutableStateOf(start) }
    var position by remember { mutableLongStateOf(start.startMs) }
    var duration by remember { mutableLongStateOf(0L) }
    var paused by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var overlayUntil by remember { mutableLongStateOf(System.currentTimeMillis() + 4000) }
    val focus = remember { FocusRequester() }

    val player = remember {
        container.playback.stop()
        val http = DefaultHttpDataSource.Factory().setUserAgent(USER_AGENT).setAllowCrossProtocolRedirects(true)
        ExoPlayer.Builder(context).setMediaSourceFactory(DefaultMediaSourceFactory(http)).build()
    }

    fun save() {
        val req = current
        if (req.isCatchup) return // a replayed show isn't kept in Continue watching
        val pos = player.currentPosition
        val dur = player.duration.takeIf { it > 0 } ?: 0L
        scope.launch {
            container.media.saveProgress(
                ProgressEntity(req.sourceId, req.kind, req.id, req.title, req.posterUrl, req.seriesId, req.season, req.episode,
                    req.extension, pos, dur, System.currentTimeMillis())
            )
        }
    }

    LaunchedEffect(current) {
        error = null
        val url = current.catchupUrl ?: container.media.playUrl(current.sourceId, current.kind, current.id, current.extension)
        if (url == null) {
            error = "The saved login couldn't be read, so this can't play."
            return@LaunchedEffect
        }
        player.setMediaItem(MediaItem.fromUri(url), current.startMs)
        player.prepare()
        player.playWhenReady = true
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(e: PlaybackException) {
                error = "This didn't play (${e.errorCodeName}). Press Back and try again."
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    save()
                    val next = current.next.firstOrNull()
                    if (next != null) current = next.copy(next = current.next.drop(1)) else onBack()
                }
            }
        }
        player.addListener(listener)
        onDispose {
            save()
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(player) {
        var ticks = 0
        while (true) {
            delay(500)
            position = player.currentPosition
            duration = player.duration.takeIf { it > 0 } ?: 0
            if (++ticks % 20 == 0 && player.isPlaying) save()
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    BackHandler { save(); onBack() }

    Box(
        Modifier.fillMaxSize().background(Color.Black).focusRequester(focus).focusable().onKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
            overlayUntil = System.currentTimeMillis() + 4000
            when (e.key) {
                Key.DirectionCenter, Key.Enter, Key.MediaPlayPause, Key.Spacebar -> {
                    if (player.isPlaying) { player.pause(); paused = true; save() } else { player.play(); paused = false }
                    true
                }
                Key.DirectionLeft, Key.MediaRewind -> { player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0)); true }
                Key.DirectionRight, Key.MediaFastForward -> { player.seekTo(player.currentPosition + 30_000); true }
                Key.DirectionUp, Key.DirectionDown -> true
                else -> false
            }
        },
    ) {
        VideoSurface(player, Modifier.fillMaxSize())
        val showOverlay = paused || error != null || System.currentTimeMillis() < overlayUntil
        if (showOverlay) {
            VodOverlay(
                VodOverlayState(
                    title = current.title,
                    subtitle = current.subtitle
                        ?: if (current.season != null && current.episode != null) "Season ${current.season}, episode ${current.episode}" else null,
                    positionMs = position,
                    durationMs = duration,
                    paused = paused,
                    error = error,
                    nextLabel = current.next.firstOrNull()?.let { "Up next: S${it.season} E${it.episode}" },
                    replay = current.isCatchup,
                )
            )
        }
    }
}

@Composable
fun BoxScope.VodOverlay(state: VodOverlayState) {
    Column(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE0000000))))
            .padding(horizontal = 56.dp, vertical = 36.dp),
    ) {
        Text(state.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Color.White)
        state.subtitle?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = Color(0xDDFFFFFF)) }
        Spacer(Modifier.height(16.dp))
        val fraction = if (state.durationMs > 0) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
        Box(Modifier.fillMaxWidth().height(6.dp).background(Color(0x55FFFFFF), RoundedCornerShape(3.dp))) {
            Box(Modifier.fillMaxWidth(fraction).height(6.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(3.dp)))
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                (if (state.paused) "Paused   " else "") + clockText(state.positionMs) +
                    (if (state.durationMs > 0) " / ${clockText(state.durationMs)}" else ""),
                style = MaterialTheme.typography.titleSmall, color = Color.White,
            )
            Text(
                listOfNotNull(state.nextLabel, "OK pause · ◀ 10s · 30s ▶", if (state.replay) "Back to live TV" else null).joinToString("     "),
                style = MaterialTheme.typography.titleSmall, color = Color(0xCCFFFFFF),
            )
        }
        state.error?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
        }
    }
}
