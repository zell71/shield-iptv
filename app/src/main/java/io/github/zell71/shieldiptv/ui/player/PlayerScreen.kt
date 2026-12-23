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

/**
 * Full-screen player. Up and Down change channel through the list you came from. Left and Right step
 * through the channel's versions. OK opens the version list. Back returns to the guide, still playing.
 */
@Composable
fun PlayerScreen(onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val playback = container.playback
    val playing by playback.state.collectAsState()
    val s = playing
    if (s == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    var infoVisible by remember { mutableStateOf(true) }
    var infoNonce by remember { mutableIntStateOf(0) }
    var pickerOpen by remember { mutableStateOf(false) }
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

    BackHandler(enabled = pickerOpen) { pickerOpen = false }
    BackHandler(enabled = !pickerOpen, onBack = onBack)

    val focus = remember { FocusRequester() }
    LaunchedEffect(pickerOpen) { if (!pickerOpen) focus.requestFocus() }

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
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .focusable()
            .onKeyEvent { event ->
                if (pickerOpen || event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionUp -> { playback.stepChannel(-1); true }
                    Key.DirectionDown -> { playback.stepChannel(1); true }
                    Key.DirectionLeft -> { playback.stepVersion(-1); infoVisible = true; infoNonce++; true }
                    Key.DirectionRight -> { playback.stepVersion(1); infoVisible = true; infoNonce++; true }
                    Key.DirectionCenter, Key.Enter -> { pickerOpen = true; true }
                    else -> false
                }
            },
    ) {
        VideoSurface(playback.player, Modifier.fillMaxSize())
        PlayerOverlay(
            state = overlay,
            infoVisible = infoVisible || s.error != null,
            pickerOpen = pickerOpen,
            versions = s.versions,
            currentStreamId = s.currentStreamId,
            onPick = { version ->
                playback.selectVersion(version.variant.streamId)
                pickerOpen = false
            },
        )
    }
}
