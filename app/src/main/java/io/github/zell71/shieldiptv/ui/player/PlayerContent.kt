package io.github.zell71.shieldiptv.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.domain.ChannelVersion

data class PlayerOverlayState(
    val channelName: String,
    val categoryName: String?,
    val versionLabel: String?,
    val versionPosition: Int,
    val versionCount: Int,
    val channelPosition: Int,
    val channelCount: Int,
    val nowTitle: String?,
    val nowMinutesLeft: Int?,
    val nextTitle: String?,
    val error: String?,
)

/** Everything drawn over the video: the version badge, the info bar with now and next, and the version list. */
@Composable
fun BoxScope.PlayerOverlay(
    state: PlayerOverlayState,
    infoVisible: Boolean,
    pickerOpen: Boolean,
    versions: List<ChannelVersion>,
    currentStreamId: String?,
    onPick: (ChannelVersion) -> Unit,
) {
    if (state.versionLabel != null && state.versionCount > 1 && !pickerOpen) {
        Text(
            "${state.versionLabel} · ${state.versionPosition}/${state.versionCount}",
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
            Text(state.channelName, style = MaterialTheme.typography.headlineSmall, color = Color.White)
            state.categoryName?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFDDDDDD)) }
            state.nowTitle?.let { title ->
                val left = state.nowMinutesLeft?.let { " · $it min left" } ?: ""
                Text("Now: $title$left", style = MaterialTheme.typography.bodyLarge, color = Color.White)
            }
            state.nextTitle?.let { Text("Next: $it", style = MaterialTheme.typography.bodyMedium, color = Color(0xFFDDDDDD)) }
            val versionHint = if (state.versionCount > 1) " · OK for ${state.versionCount} versions" else ""
            Text(
                "${state.channelPosition} of ${state.channelCount} · Up and Down to change channel$versionHint",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFBBBBBB),
            )
            state.error?.let { Text(it, color = Color(0xFFFF8A80), style = MaterialTheme.typography.bodyMedium) }
        }
    }

    if (pickerOpen) {
        VersionPicker(
            channelName = state.channelName,
            versions = versions,
            currentStreamId = currentStreamId,
            onPick = onPick,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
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

/** A stand-in for video in screenshots. */
@Composable
fun FakeVideo(label: String) {
    Box(Modifier.fillMaxSize().background(Color(0xFF1B2A3A)), contentAlignment = Alignment.Center) {
        Text(label, color = Color(0x99FFFFFF), style = MaterialTheme.typography.headlineMedium)
    }
}
