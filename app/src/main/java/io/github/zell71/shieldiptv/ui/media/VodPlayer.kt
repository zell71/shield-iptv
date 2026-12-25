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
import androidx.annotation.OptIn
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.LocalAppContainer
import io.github.zell71.shieldiptv.USER_AGENT
import io.github.zell71.shieldiptv.data.db.ProgressEntity
import io.github.zell71.shieldiptv.ui.common.VideoSurface
import io.github.zell71.shieldiptv.ui.player.movieBuffers
import io.github.zell71.shieldiptv.ui.player.tvSound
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

/**
 * Where you are in what's playing, ready to save. Read on the screen's thread before the player goes, and
 * null for a replayed show, which isn't kept in Continue watching.
 */
fun progressOf(playing: PlayRequest, player: Player, now: Long): ProgressEntity? {
    if (playing.isCatchup) return null
    return ProgressEntity(playing.sourceId, playing.kind, playing.id, playing.title, playing.posterUrl, playing.seriesId, playing.season,
        playing.episode, playing.extension, player.currentPosition, player.duration.takeIf { it > 0 } ?: 0L, now)
}

/** Plays a movie or episode full screen. OK pauses, Left goes back 10 seconds, Right skips 30, Back saves your place. */
@OptIn(UnstableApi::class)
@Composable
fun VodPlayerScreen(start: PlayRequest, onBack: () -> Unit, bannerOpen: Boolean = false) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var current by remember { mutableStateOf(start) }
    // What the player has open, which for a moment between episodes isn't yet what was asked for.
    var loaded by remember { mutableStateOf<PlayRequest?>(null) }
    var position by remember { mutableLongStateOf(start.startMs) }
    var duration by remember { mutableLongStateOf(0L) }
    var paused by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var overlayUntil by remember { mutableLongStateOf(System.currentTimeMillis() + 4000) }
    val focus = remember { FocusRequester() }

    val player = remember {
        container.playback.stop()
        val http = DefaultHttpDataSource.Factory().setUserAgent(USER_AGENT).setAllowCrossProtocolRedirects(true)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            .setLoadControl(movieBuffers(context))
            .setAudioAttributes(tvSound, true)
            .build()
    }
    val controls = remember(player) { VodControls(player) }

    fun save() {
        val row = progressOf(loaded ?: return, player, System.currentTimeMillis()) ?: return
        // Not in the screen's own scope, which ends with the screen and could take the last save with it.
        container.appScope.launch { container.media.saveProgress(row) }
    }

    LaunchedEffect(current) {
        error = null
        val url = current.catchupUrl ?: container.media.playUrl(current.sourceId, current.kind, current.id, current.extension)
        if (url == null) {
            error = "The saved login couldn't be read, so this can't play."
            return@LaunchedEffect
        }
        val label = MediaMetadata.Builder().setTitle(current.title).setSubtitle(current.subtitle).build()
        player.setMediaItem(MediaItem.Builder().setUri(url).setMediaMetadata(label).build(), current.startMs)
        loaded = current
        if (controls.away) return@LaunchedEffect
        player.prepare()
        player.playWhenReady = true
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(e: PlaybackException) {
                error = "This didn't play (${e.errorCodeName}). Press OK to try again, or Back to leave."
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) error = null
                if (playbackState == Player.STATE_ENDED) {
                    save()
                    val next = current.next.firstOrNull()
                    if (next != null) current = next.copy(next = current.next.drop(1)) else onBack()
                }
            }
            // From the remote, by voice, or because another app took over the sound.
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                paused = !playWhenReady
                if (!playWhenReady) save()
            }
        }
        player.addListener(listener)
        container.sessions.use(player)
        onDispose {
            save()
            player.removeListener(listener)
            container.sessions.release(player)
            player.release()
        }
    }

    DisposableEffect(lifecycle, controls) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> controls.leave()
                Lifecycle.Event.ON_START -> controls.comeBack()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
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
    // A reminder's banner takes focus while it's up, so it's asked for again when the banner goes.
    LaunchedEffect(bannerOpen) { if (!bannerOpen) runCatching { focus.requestFocus() } }

    // The place is saved as the screen goes.
    BackHandler(onBack = onBack)

    Box(
        Modifier.fillMaxSize().background(Color.Black).focusRequester(focus).focusable().onKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
            overlayUntil = System.currentTimeMillis() + 4000
            if (e.key == Key.MediaStop) onBack() else return@onKeyEvent controls.onKey(e.key)
            true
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
                listOfNotNull(state.nextLabel, "OK pause · ◀ 10s · 30s ▶", if (state.replay) "Back: live TV" else null).joinToString("     "),
                style = MaterialTheme.typography.titleSmall, color = Color(0xCCFFFFFF),
            )
        }
        state.error?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
        }
    }
}
