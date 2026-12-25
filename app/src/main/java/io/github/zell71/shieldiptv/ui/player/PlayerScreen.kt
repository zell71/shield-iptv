package io.github.zell71.shieldiptv.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import io.github.zell71.shieldiptv.LocalAppContainer
import io.github.zell71.shieldiptv.data.guide.GuideLayout
import io.github.zell71.shieldiptv.ui.common.VideoSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import androidx.compose.ui.input.key.onPreviewKeyEvent
import io.github.zell71.shieldiptv.ui.common.LocalClock
import io.github.zell71.shieldiptv.ui.common.isOk

/**
 * Full-screen player. Up and Down change channel through the list you came from. Left and Right step
 * through the channel's versions. A press of OK, once you let go, opens the options menu, where
 * Versions lists the channel's versions. Back closes what's open, then returns to the guide. The remote's
 * channel, play, pause and stop keys work too.
 */
@Composable
fun PlayerScreen(onBack: () -> Unit, bannerOpen: Boolean = false) {
    val container = LocalAppContainer.current
    val playback = container.playback
    val clock = LocalClock.current
    val playing by playback.state.collectAsState()
    val s = playing
    if (s == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    var infoVisible by remember { mutableStateOf(true) }
    var infoNonce by remember { mutableIntStateOf(0) }
    var panel by remember { mutableStateOf(PlayerPanel.None) }
    // OK opens the menu when you let go, and only for a press that started here, so the release
    // can't land on the menu and a press held from the guide doesn't open it.
    var okPressed by remember { mutableStateOf(false) }
    LaunchedEffect(s.channel.key, s.currentStreamId) { infoVisible = true; infoNonce++ }
    LaunchedEffect(infoNonce) {
        delay(4_000)
        if (playback.state.value?.error == null) infoVisible = false
    }

    val now = System.currentTimeMillis()
    val guideId = s.channel.guideId
    val programmes by remember(s.sourceId, guideId) {
        if (guideId == null) flowOf(emptyList())
        else container.repository.programmes(s.sourceId, listOf(guideId), now - 6 * 3_600_000L, now + 12 * 3_600_000L)
    }.collectAsState(initial = emptyList())
    val (current, next) = GuideLayout.nowAndNext(programmes, now)

    BackHandler(enabled = panel == PlayerPanel.Versions) { panel = PlayerPanel.Menu }
    BackHandler(enabled = panel == PlayerPanel.Menu) { panel = PlayerPanel.None }
    BackHandler(enabled = panel == PlayerPanel.None, onBack = onBack)

    // The menu closes itself after a while with no buttons pressed, like a TV's own.
    var menuNonce by remember { mutableIntStateOf(0) }
    LaunchedEffect(panel, menuNonce) {
        if (panel == PlayerPanel.Menu) {
            delay(10_000)
            panel = PlayerPanel.None
        }
    }

    val favourites by remember(s.sourceId) { container.repository.favourites(s.sourceId) }.collectAsState(initial = emptyList())
    val isFavourite = favourites.any { it.channelKey == s.channel.key }

    val focus = remember { FocusRequester() }
    // A reminder's banner takes focus while it's up, so it's asked for again when the banner goes.
    LaunchedEffect(panel, bannerOpen) { if (panel == PlayerPanel.None && !bannerOpen) focus.requestFocus() }

    val position = s.versions.indexOfFirst { it.variant.streamId == s.currentStreamId }
    val overlay = PlayerOverlayState(
        channelName = s.channel.name,
        categoryName = s.currentVersion?.categoryName,
        versionLabel = s.currentVersion?.variant?.label,
        versionPosition = position + 1,
        versionCount = s.versions.size,
        channelPosition = s.index + 1,
        channelCount = s.channels.size,
        nowTitle = current?.title,
        nowMinutesLeft = current?.let { ((it.stop - now + 59_999) / 60_000).toInt() },
        nextTitle = next?.title,
        error = s.error,
        nowProgress = current?.let { ((now - it.start).toFloat() / (it.stop - it.start).coerceAtLeast(1)).coerceIn(0f, 1f) },
        nowTimes = current?.let { "${clock.time(it.start)} – ${clock.time(it.stop)}" },
        favourite = isFavourite,
        paused = s.paused,
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (panel == PlayerPanel.Menu) menuNonce++
                false
            }
            .onKeyEvent { event ->
                if (panel != PlayerPanel.None) return@onKeyEvent false
                if (event.isOk) {
                    when (event.type) {
                        KeyEventType.KeyDown -> if (event.nativeKeyEvent.repeatCount == 0) okPressed = true
                        KeyEventType.KeyUp -> if (okPressed) {
                            okPressed = false
                            if (s.paused) playback.resume() else panel = PlayerPanel.Menu
                        }
                    }
                    return@onKeyEvent true
                }
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionUp, Key.ChannelDown -> { playback.stepChannel(-1); true }
                    Key.DirectionDown, Key.ChannelUp -> { playback.stepChannel(1); true }
                    Key.MediaPlay -> { playback.resume(); true }
                    Key.MediaPause -> { playback.pause(); true }
                    Key.MediaPlayPause -> { if (s.paused) playback.resume() else playback.pause(); true }
                    Key.MediaStop -> { playback.stop(); true }
                    Key.DirectionLeft -> { playback.stepVersion(-1); infoVisible = true; infoNonce++; true }
                    Key.DirectionRight -> { playback.stepVersion(1); infoVisible = true; infoNonce++; true }
                    else -> false
                }
            },
    ) {
        VideoSurface(playback.player, Modifier.fillMaxSize())
        PlayerOverlay(
            state = overlay,
            infoVisible = infoVisible || s.error != null || s.paused,
            panel = panel,
            versions = s.versions,
            currentStreamId = s.currentStreamId,
            onPick = { version ->
                playback.selectVersion(version.variant.streamId)
                panel = PlayerPanel.None
            },
            menu = PlayerMenuActions(
                openVersions = { panel = PlayerPanel.Versions },
                toggleFavourite = {
                    val channel = s.channel
                    container.appScope.launch { container.repository.toggleFavourite(s.sourceId, channel, isFavourite) }
                },
                backToGuide = onBack,
                close = { panel = PlayerPanel.None },
            ),
        )
    }
}
