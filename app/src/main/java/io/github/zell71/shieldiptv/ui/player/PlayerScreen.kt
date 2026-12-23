package io.github.zell71.shieldiptv.ui.player

import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.LocalAppContainer
import io.github.zell71.shieldiptv.USER_AGENT
import io.github.zell71.shieldiptv.domain.ChannelMerging
import io.github.zell71.shieldiptv.domain.ChannelVersion
import io.github.zell71.shieldiptv.domain.MergedChannel
import kotlinx.coroutines.delay

/**
 * Full-screen live player.
 * Up and Down change channel through the list you came from. Left and Right step through the
 * channel's versions. OK opens the version list: every version of this channel in the source,
 * from any category, with the one playing ticked, so a buffering stream can be swapped in one go.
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
    var versions by remember { mutableStateOf<List<ChannelVersion>>(emptyList()) }
    var currentStreamId by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var infoVisible by remember { mutableStateOf(true) }
    var infoNonce by remember { mutableIntStateOf(0) }
    var pickerOpen by remember { mutableStateOf(false) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(e: PlaybackException) {
                error = "This version didn't play (${e.errorCodeName}). Press OK to try another."
                infoVisible = true
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    // New channel: start on the preferred quality, then widen the list to every version in the source.
    LaunchedEffect(index) {
        val merged = channels[index]
        val quick = merged.variants.map { ChannelVersion(it, merged.name, null) }
        versions = quick
        currentStreamId = merged.variants.getOrNull(ChannelMerging.pickVariant(merged, ui.preferredQualities))?.streamId
        val all = runCatching { container.repository.versionsOf(sourceId, merged, merged.countryCode) }.getOrNull()
        if (!all.isNullOrEmpty()) {
            versions = if (all.any { it.variant.streamId == currentStreamId }) all else quick + all
        }
    }

    LaunchedEffect(currentStreamId) {
        val version = versions.firstOrNull { it.variant.streamId == currentStreamId } ?: return@LaunchedEffect
        val url = container.repository.streamUrl(sourceId, version.variant)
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

    BackHandler(enabled = pickerOpen) { pickerOpen = false }
    BackHandler(enabled = !pickerOpen, onBack = onBack)

    val focus = remember { FocusRequester() }
    LaunchedEffect(pickerOpen) { if (!pickerOpen) focus.requestFocus() }

    fun step(delta: Int) {
        if (versions.size < 2) return
        val at = versions.indexOfFirst { it.variant.streamId == currentStreamId }.coerceAtLeast(0)
        currentStreamId = versions[(at + delta + versions.size) % versions.size].variant.streamId
    }

    val currentPosition = versions.indexOfFirst { it.variant.streamId == currentStreamId }
    val current = versions.getOrNull(currentPosition)

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .focusable()
            .onKeyEvent { event ->
                if (pickerOpen || event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionUp -> { index = (index - 1 + channels.size) % channels.size; true }
                    Key.DirectionDown -> { index = (index + 1) % channels.size; true }
                    Key.DirectionLeft -> { step(-1); infoVisible = true; infoNonce++; true }
                    Key.DirectionRight -> { step(1); infoVisible = true; infoNonce++; true }
                    Key.DirectionCenter, Key.Enter -> { pickerOpen = true; true }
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

        if (current != null && versions.size > 1 && !pickerOpen) {
            Text(
                "${current.variant.label} · ${currentPosition + 1}/${versions.size}",
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(32.dp)
                    .background(Color(0x99000000), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }

        if (infoVisible && !pickerOpen) {
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(40.dp)
                    .background(Color(0xCC000000), RoundedCornerShape(12.dp))
                    .padding(20.dp),
            ) {
                Text(channel.name, style = MaterialTheme.typography.headlineSmall, color = Color.White)
                current?.categoryName?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFDDDDDD))
                }
                val versionHint = if (versions.size > 1) " · OK for ${versions.size} versions" else ""
                Text(
                    "${index + 1} of ${channels.size} · Up and Down to change channel$versionHint",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFBBBBBB),
                )
                error?.let { Text(it, color = Color(0xFFFF8A80), style = MaterialTheme.typography.bodyMedium) }
            }
        }

        if (pickerOpen) {
            VersionPicker(
                channelName = channel.name,
                versions = versions,
                currentStreamId = currentStreamId,
                onPick = { picked ->
                    currentStreamId = picked.variant.streamId
                    pickerOpen = false
                },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

@Composable
private fun VersionPicker(
    channelName: String,
    versions: List<ChannelVersion>,
    currentStreamId: String?,
    onPick: (ChannelVersion) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentRow = remember { FocusRequester() }
    Column(
        modifier
            .width(460.dp)
            .fillMaxHeight()
            .background(Color(0xE6101114))
            .padding(24.dp),
    ) {
        Text("Versions of $channelName", style = MaterialTheme.typography.titleLarge, color = Color.White)
        Spacer(Modifier.height(12.dp))
        LazyColumn {
            itemsIndexed(versions, key = { _, v -> v.variant.streamId }) { _, version ->
                val playing = version.variant.streamId == currentStreamId
                ListItem(
                    selected = playing,
                    onClick = { onPick(version) },
                    headlineContent = { Text(version.channelName) },
                    supportingContent = {
                        Text(listOfNotNull(version.categoryName, version.variant.label).joinToString(" · "))
                    },
                    trailingContent = if (playing) {
                        { Text("✓") }
                    } else {
                        null
                    },
                    modifier = if (playing) Modifier.focusRequester(currentRow) else Modifier,
                )
            }
        }
    }
    LaunchedEffect(Unit) {
        runCatching { currentRow.requestFocus() }
    }
}
