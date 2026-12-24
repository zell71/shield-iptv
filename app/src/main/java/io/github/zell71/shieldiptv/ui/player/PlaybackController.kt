package io.github.zell71.shieldiptv.ui.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import io.github.zell71.shieldiptv.USER_AGENT
import io.github.zell71.shieldiptv.data.SourceRepository
import io.github.zell71.shieldiptv.data.prefs.UiPrefs
import io.github.zell71.shieldiptv.domain.ChannelMerging
import io.github.zell71.shieldiptv.domain.ChannelVersion
import io.github.zell71.shieldiptv.domain.MergedChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class NowPlaying(
    val sourceId: Long,
    val channels: List<MergedChannel>,
    val index: Int,
    val versions: List<ChannelVersion>,
    val currentStreamId: String?,
    val error: String? = null,
) {
    val channel: MergedChannel get() = channels[index]
    val currentVersion: ChannelVersion? get() = versions.firstOrNull { it.variant.streamId == currentStreamId }
}

/**
 * One player for the whole app, shared by the guide's preview window and the full-screen player,
 * so going full screen doesn't restart the stream. It also logs what you watch for the home rows.
 */
@OptIn(UnstableApi::class)
class PlaybackController(
    private val context: Context,
    private val repository: SourceRepository,
    private val uiPrefs: UiPrefs,
    private val ioScope: CoroutineScope,
) {
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow<NowPlaying?>(null)
    val state: StateFlow<NowPlaying?> = _state.asStateFlow()

    private var exo: ExoPlayer? = null
    private var loadJob: Job? = null
    private var watchStartedAt = 0L

    val player: ExoPlayer
        get() = exo ?: buildPlayer().also { exo = it }

    fun play(sourceId: Long, channels: List<MergedChannel>, index: Int) = play(sourceId, channels, index, startDelayMs = 0)

    private fun play(sourceId: Long, channels: List<MergedChannel>, index: Int, startDelayMs: Long) {
        if (channels.isEmpty()) return
        endWatch()
        val safeIndex = index.coerceIn(0, channels.lastIndex)
        val channel = channels[safeIndex]
        val quick = channel.variants.map { ChannelVersion(it, channel.name, null) }
        val preferred = channel.variants.getOrNull(ChannelMerging.pickVariant(channel, uiPrefs.state.value.preferredQualities))
        _state.value = NowPlaying(sourceId, channels, safeIndex, quick, preferred?.streamId)
        watchStartedAt = System.currentTimeMillis()
        loadJob?.cancel()
        loadJob = main.launch {
            if (startDelayMs > 0) {
                // While you flick through channels, only the one you stop on is opened. Many
                // providers allow one stream at a time, and each open costs a TV box time.
                exo?.stop()
                delay(startDelayMs)
            }
            startCurrent()
            val all = runCatching { repository.versionsOf(sourceId, channel, channel.countryCode) }.getOrNull()
            val now = _state.value ?: return@launch
            if (!all.isNullOrEmpty() && now.channel.key == channel.key) {
                val versions = if (all.any { it.variant.streamId == now.currentStreamId }) all else quick + all
                _state.value = now.copy(versions = versions)
            }
        }
    }

    fun stepChannel(delta: Int) {
        val s = _state.value ?: return
        play(s.sourceId, s.channels, (s.index + delta + s.channels.size) % s.channels.size, startDelayMs = ZAP_DELAY_MS)
    }

    fun stepVersion(delta: Int) {
        val s = _state.value ?: return
        if (s.versions.size < 2) return
        val at = s.versions.indexOfFirst { it.variant.streamId == s.currentStreamId }.coerceAtLeast(0)
        selectVersion(s.versions[(at + delta + s.versions.size) % s.versions.size].variant.streamId)
    }

    fun selectVersion(streamId: String) {
        val s = _state.value ?: return
        _state.value = s.copy(currentStreamId = streamId, error = null)
        main.launch { startCurrent() }
    }

    /** What was playing before the last stop, so a catch-up replay can hand back to live TV. */
    private var last: NowPlaying? = null

    /** Plays the channel that was on before the last stop, if any. */
    fun resumeLast() {
        val s = last ?: return
        play(s.sourceId, s.channels, s.index)
    }

    fun stop() {
        _state.value?.let { last = it }
        endWatch()
        loadJob?.cancel()
        exo?.stop()
        _state.value = null
    }

    private suspend fun startCurrent() {
        val s = _state.value ?: return
        val version = s.currentVersion ?: return
        val url = repository.streamUrl(s.sourceId, version.variant)
        if (url == null) {
            _state.value = s.copy(error = "This channel's address couldn't be built")
            return
        }
        player.setMediaItem(MediaItem.fromUri(url))
        player.prepare()
        player.playWhenReady = true
    }

    private fun endWatch() {
        val s = _state.value ?: return
        val started = watchStartedAt
        val ended = System.currentTimeMillis()
        ioScope.launch { repository.logWatch(s.sourceId, s.channel, started, ended) }
    }

    private fun buildPlayer(): ExoPlayer {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(8_000)
            .setReadTimeoutMs(15_000)
        // Live TV starts once a second of video is in, instead of the default two and a half, and
        // keeps at most 30 seconds ahead so a small TV box doesn't run short of memory.
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(10_000, 30_000, 1_000, 2_000)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        return ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            .setLoadControl(loadControl)
            .build()
            .also { p ->
                p.addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) {
                        _state.value = _state.value?.copy(
                            error = "This version didn't play (${error.errorCodeName}). Press OK, then Versions, to try another."
                        )
                    }
                })
            }
    }
}

/** How long a channel has to stay picked while flicking through before it's opened. */
private const val ZAP_DELAY_MS = 400L
