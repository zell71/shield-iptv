package io.github.zell71.shieldiptv.ui.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import io.github.zell71.shieldiptv.USER_AGENT
import io.github.zell71.shieldiptv.data.SourceRepository
import io.github.zell71.shieldiptv.data.prefs.UiPrefs
import io.github.zell71.shieldiptv.data.secure.KeyUnreadableException
import io.github.zell71.shieldiptv.domain.ChannelMerging
import io.github.zell71.shieldiptv.domain.ChannelVersion
import io.github.zell71.shieldiptv.domain.MergedChannel
import io.github.zell71.shieldiptv.domain.RetryPolicy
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
    val paused: Boolean = false,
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
    private val sessions: ActiveSession,
    private val ioScope: CoroutineScope,
) {
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow<NowPlaying?>(null)
    val state: StateFlow<NowPlaying?> = _state.asStateFlow()

    private var exo: ExoPlayer? = null
    /** Finding the channel's other versions. */
    private var loadJob: Job? = null
    /** Opening the stream, now or after a wait. Only ever one, so a late start can't play after you've left. */
    private var startJob: Job? = null
    private var steadyJob: Job? = null
    private var attempts = 0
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
        attempts = 0
        // While you flick through channels, only the one you stop on is opened. Many providers allow one
        // stream at a time, and each open costs a TV box time.
        if (startDelayMs > 0) exo?.stop()
        begin(startDelayMs)
        loadJob?.cancel()
        loadJob = main.launch {
            delay(startDelayMs)
            val all = runCatching { repository.versionsOf(sourceId, channel) }.getOrNull()
            val now = _state.value ?: return@launch
            if (!all.isNullOrEmpty() && now.channel.key == channel.key) {
                _state.value = now.copy(versions = ChannelMerging.combineVersions(quick, all, now.currentStreamId))
            }
        }
    }

    private fun begin(delayMs: Long = 0) {
        startJob?.cancel()
        startJob = main.launch {
            delay(delayMs)
            startCurrent()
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
        attempts = 0
        begin()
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
        startJob?.cancel()
        steadyJob?.cancel()
        exo?.let {
            it.stop()
            sessions.release(it)
        }
        _state.value = null
    }

    fun pause() {
        exo?.playWhenReady = false
    }

    /** Carries on after a pause, from what's on now rather than from where it was paused. */
    fun resume() {
        val p = exo ?: return
        p.seekToDefaultPosition()
        p.prepare()
        p.playWhenReady = true
    }

    private suspend fun startCurrent() {
        val s = _state.value ?: return
        val version = s.currentVersion ?: return
        val url = try {
            repository.streamUrl(s.sourceId, version.variant)
        } catch (e: KeyUnreadableException) {
            _state.value = _state.value?.copy(error = e.message)
            return
        }
        if (url == null) {
            _state.value = _state.value?.copy(error = "This channel's address couldn't be built")
            return
        }
        val label = MediaMetadata.Builder().setTitle(s.channel.name).build()
        player.setMediaItem(MediaItem.Builder().setUri(url).setMediaMetadata(label).build())
        player.prepare()
        player.playWhenReady = true
        sessions.use(player)
    }

    /**
     * The stream stopped by itself. [error] is null when the server simply closed it, which on live TV is a
     * dropped stream too, not the end of anything.
     */
    private fun dropped(error: PlaybackException?) {
        val s = _state.value ?: return
        val p = exo ?: return
        if (!p.playWhenReady) return // paused: Play opens it again
        if (error?.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            // Fell too far behind the broadcast. Nothing is wrong, so this isn't counted.
            p.seekToDefaultPosition()
            p.prepare()
            return
        }
        val status = generateSequence<Throwable>(error) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode
        val wait = RetryPolicy.waitMs(attempts, error?.errorCode, status)
        if (wait == null) {
            val why = error?.let { " (${it.errorCodeName})" }.orEmpty()
            _state.value = s.copy(error = "This version didn't play$why. Press OK, then Versions, to try another.")
            return
        }
        attempts++
        _state.value = s.copy(error = RECONNECTING)
        begin(wait)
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
        return ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            .setLoadControl(liveBuffers(context))
            .setAudioAttributes(tvSound, true)
            .build()
            .also { p ->
                p.addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) = dropped(error)

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED) dropped(null)
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        steadyJob?.cancel()
                        if (!isPlaying) return
                        _state.value = _state.value?.copy(error = null)
                        steadyJob = main.launch {
                            delay(RetryPolicy.STEADY_MS)
                            attempts = 0
                        }
                    }

                    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                        _state.value = _state.value?.copy(paused = !playWhenReady)
                    }
                })
            }
    }
}

const val RECONNECTING = "Reconnecting..."

/** How long a channel has to stay picked while flicking through before it's opened. */
private const val ZAP_DELAY_MS = 400L
