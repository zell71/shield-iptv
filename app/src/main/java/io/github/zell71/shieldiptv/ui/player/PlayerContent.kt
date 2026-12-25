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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import io.github.zell71.shieldiptv.ui.common.ignoreHeldOk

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
    /** How far into the show it is, from 0 to 1, and its times, such as "8:00 PM – 9:00 PM". */
    val nowProgress: Float? = null,
    val nowTimes: String? = null,
    val favourite: Boolean = false,
    val paused: Boolean = false,
)

/** What's open over the video: nothing, the options menu that OK opens, or the list of versions. */
enum class PlayerPanel { None, Menu, Versions }

class PlayerMenuActions(
    val openVersions: () -> Unit = {},
    val toggleFavourite: () -> Unit = {},
    val backToGuide: () -> Unit = {},
    val close: () -> Unit = {},
)

/**
 * Everything drawn over the video. A short info bar shows when the channel changes. OK opens the
 * options menu along the bottom, and Versions in it opens the list of versions. Nothing changes
 * until you pick something.
 */
@Composable
fun BoxScope.PlayerOverlay(
    state: PlayerOverlayState,
    infoVisible: Boolean,
    panel: PlayerPanel,
    versions: List<ChannelVersion>,
    currentStreamId: String?,
    onPick: (ChannelVersion) -> Unit,
    menu: PlayerMenuActions = PlayerMenuActions(),
    /** Screenshots only: draw this menu button as if it had focus. */
    previewFocusedButton: Int? = null,
) {
    if (state.versionLabel != null && state.versionCount > 1 && panel != PlayerPanel.Versions) {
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

    when (panel) {
        PlayerPanel.Menu -> PlayerMenu(state, menu, previewFocusedButton, Modifier.align(Alignment.BottomCenter))
        PlayerPanel.Versions -> VersionPicker(
            channelName = state.channelName,
            versions = versions,
            currentStreamId = currentStreamId,
            onPick = onPick,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
        PlayerPanel.None -> if (infoVisible) InfoBar(state, Modifier.align(Alignment.BottomCenter))
    }
}

private val bottomShade = Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000), Color(0xF2000000)))

@Composable
private fun LiveBadge() {
    Text(
        "LIVE",
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = Color.Black,
        modifier = Modifier.background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** The channel and its show, as the info bar and the menu both show them. */
@Composable
private fun NowBlock(state: PlayerOverlayState) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LiveBadge()
        Text(state.channelName, style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1)
        val extra = listOfNotNull(state.categoryName, state.versionLabel.takeIf { state.versionCount > 1 }).joinToString(" · ")
        if (extra.isNotEmpty()) Text(extra, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFB9BBC0), maxLines = 1)
    }
    Spacer(Modifier.height(10.dp))
    Text(state.nowTitle ?: "No guide information", style = MaterialTheme.typography.headlineMedium, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
    Spacer(Modifier.height(10.dp))
    state.nowProgress?.let { progress ->
        Box(Modifier.fillMaxWidth().height(4.dp).background(Color(0x40FFFFFF), RoundedCornerShape(2.dp))) {
            Box(Modifier.fillMaxWidth(progress).height(4.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)))
        }
        Spacer(Modifier.height(8.dp))
    }
    Row {
        val left = state.nowMinutesLeft?.let { "$it min left" }
        Text(listOfNotNull(state.nowTimes, left).joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = Color(0xFFDDDDDD))
        Spacer(Modifier.weight(1f))
        state.nextTitle?.let { Text("Next: $it", style = MaterialTheme.typography.bodyMedium, color = Color(0xFFDDDDDD), maxLines = 1) }
    }
    state.error?.let {
        Spacer(Modifier.height(6.dp))
        Text(it, color = Color(0xFFFF8A80), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun InfoBar(state: PlayerOverlayState, modifier: Modifier) {
    Column(modifier.fillMaxWidth().background(bottomShade).padding(start = 56.dp, end = 56.dp, top = 80.dp, bottom = 40.dp)) {
        NowBlock(state)
        Spacer(Modifier.height(10.dp))
        Text(
            if (state.paused) "Paused · Press OK to go back to live"
            else "${state.channelPosition} of ${state.channelCount} · Up and Down change channel · OK for options",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF9A9CA2),
        )
    }
}

@Composable
private fun PlayerMenu(state: PlayerOverlayState, actions: PlayerMenuActions, previewFocused: Int?, modifier: Modifier) {
    val first = remember { FocusRequester() }
    Column(
        modifier.fillMaxWidth().background(bottomShade).ignoreHeldOk()
            .padding(start = 56.dp, end = 56.dp, top = 120.dp, bottom = 40.dp),
    ) {
        NowBlock(state)
        Spacer(Modifier.height(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val versions = if (state.versionCount > 1) "Versions · ${state.versionCount}" else "Versions"
            MenuButton("☰", versions, previewFocused == 0, actions.openVersions, Modifier.focusRequester(first))
            MenuButton(if (state.favourite) "★" else "☆", if (state.favourite) "In Favourites" else "Add to Favourites", previewFocused == 1, actions.toggleFavourite)
            MenuButton("▦", "Guide", previewFocused == 2, actions.backToGuide)
        }
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}

@Composable
private fun MenuButton(icon: String, label: String, forceFocused: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(24.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (forceFocused) Color.White else Color(0x33FFFFFF),
            contentColor = if (forceFocused) Color.Black else Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(scale = if (forceFocused) 1.06f else 1f, focusedScale = 1.06f),
    ) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(icon, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.width(10.dp))
            Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1)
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
            .width(480.dp)
            .fillMaxHeight()
            .background(Color(0xF21C1D21))
            .ignoreHeldOk()
            .padding(28.dp),
    ) {
        Text("Versions", style = MaterialTheme.typography.titleLarge, color = Color.White)
        Text(channelName, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFB9BBC0))
        Spacer(Modifier.height(4.dp))
        Text("Pick one to switch. Back keeps the one that's playing.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF9A9CA2))
        Spacer(Modifier.height(14.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                        { Text("Playing", color = MaterialTheme.colorScheme.primary) }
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
