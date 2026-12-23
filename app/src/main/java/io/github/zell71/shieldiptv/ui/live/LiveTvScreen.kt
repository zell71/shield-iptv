package io.github.zell71.shieldiptv.ui.live

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.LocalAppContainer
import io.github.zell71.shieldiptv.data.guide.GuideLayout
import io.github.zell71.shieldiptv.data.toInfo
import io.github.zell71.shieldiptv.domain.CategoryGrouping
import io.github.zell71.shieldiptv.domain.ChannelMerging
import io.github.zell71.shieldiptv.domain.MergedChannel
import io.github.zell71.shieldiptv.ui.common.VideoSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

private const val WINDOW_MS = 2 * 60 * 60 * 1000L

@Composable
fun LiveTvScreen(onFullScreen: () -> Unit) {
    val container = LocalAppContainer.current
    val repo = container.repository
    val playback = container.playback
    val scope = rememberCoroutineScope()

    val sources by repo.sources.collectAsState(initial = emptyList())
    val refreshing by repo.refreshing.collectAsState()
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    if (sources.isEmpty()) {
        Message("Add a source in the Sources tab to see your channels.")
        return
    }

    var chosenSourceId by rememberSaveable { mutableStateOf<Long?>(null) }
    val source = sources.firstOrNull { it.id == chosenSourceId } ?: sources.first()
    val sourceId = source.id

    val categoryRows by remember(sourceId) { repo.categories(sourceId) }.collectAsState(initial = emptyList())
    val prefRows by remember(sourceId) { repo.categoryPrefs(sourceId) }.collectAsState(initial = emptyList())
    val favouriteRows by remember(sourceId) { repo.favourites(sourceId) }.collectAsState(initial = emptyList())
    val favouriteChannels by remember(sourceId) { repo.favouriteChannels(sourceId) }.collectAsState(initial = emptyList())
    val ui by container.uiPrefs.state.collectAsState()
    val playing by playback.state.collectAsState()

    val groups = remember(categoryRows, prefRows, ui.pinnedCountries, ui.showHidden) {
        CategoryGrouping.group(
            categories = categoryRows.map { it.toInfo() },
            pinned = ui.pinnedCountries,
            hiddenKeys = prefRows.filter { it.hidden }.map { it.mergedKey }.toSet(),
            showHidden = ui.showHidden,
        )
    }

    var selectedKey by rememberSaveable(sourceId) { mutableStateOf<String?>(null) }
    val selectedCategory = groups.flatMap { it.categories }.firstOrNull { it.key == selectedKey }

    val categoryChannelRows by remember(sourceId, selectedCategory?.key) {
        if (selectedCategory == null) flowOf(emptyList()) else repo.channels(sourceId, selectedCategory.categoryIds)
    }.collectAsState(initial = emptyList())
    val channels: List<MergedChannel> = when {
        selectedKey == FAVOURITES_KEY -> favouriteChannels
        else -> remember(categoryChannelRows) { ChannelMerging.merge(categoryChannelRows.map { it.toInfo() }) }
    }

    val windowStart = GuideLayout.windowStart(now)
    val windowEnd = windowStart + WINDOW_MS
    val guideIds = channels.mapNotNull { it.guideId }.distinct() + listOfNotNull(playing?.channel?.guideId)
    val programmes by remember(sourceId, guideIds, windowStart) {
        repo.programmes(sourceId, guideIds, windowStart - 6 * 60 * 60 * 1000L, windowEnd + 6 * 60 * 60 * 1000L)
    }.collectAsState(initial = emptyList())
    val byGuideId = programmes.groupBy { it.channelId }
    val favouriteKeys = favouriteRows.map { it.channelKey }.toSet()

    if (categoryRows.isEmpty()) {
        Message(
            when {
                refreshing -> "Loading channels from ${source.name}..."
                source.lastError != null -> "${source.name}: ${source.lastError}"
                else -> "No channels yet. Refresh ${source.name} in the Sources tab."
            }
        )
        return
    }

    val nowPlaying = playing?.takeIf { it.sourceId == sourceId }?.let { p ->
        val (current, next) = GuideLayout.nowAndNext(byGuideId[p.channel.guideId].orEmpty(), now)
        NowPlayingModel(
            channelName = p.channel.name,
            programmeTitle = current?.title,
            minutesLeft = current?.let { ((it.stop - now + 59_999) / 60_000).toInt() },
            nextTitle = next?.title,
        )
    }

    val state = LiveTvState(
        sources = sources.map { it.id to it.name },
        sourceId = sourceId,
        groups = groups,
        expandedCodes = ui.expandedGroups.filter { it.startsWith("$sourceId:") }.map { it.substringAfter(':') }.toSet(),
        showHidden = ui.showHidden,
        selectedKey = selectedKey,
        favouriteCount = favouriteRows.size,
        title = when {
            selectedKey == FAVOURITES_KEY -> "Favourites"
            selectedCategory != null -> selectedCategory.name
            else -> null
        },
        rows = channels.map { c ->
            GuideRowModel(
                channel = c,
                programmes = byGuideId[c.guideId].orEmpty(),
                favourite = c.key in favouriteKeys,
                playing = playing?.sourceId == sourceId && playing?.channel?.key == c.key,
            )
        },
        windowStart = windowStart,
        windowEnd = windowEnd,
        now = now,
        nowPlaying = nowPlaying,
    )

    LiveTvContent(
        state = state,
        actions = LiveTvActions(
            chooseSource = { chosenSourceId = it },
            toggleShowHidden = { container.uiPrefs.setShowHidden(!ui.showHidden) },
            toggleExpanded = { code -> container.uiPrefs.toggleExpanded("$sourceId:$code") },
            togglePinned = { code -> container.uiPrefs.togglePinned(code) },
            select = { selectedKey = it },
            toggleHidden = { category -> scope.launch { repo.setHidden(sourceId, category.key, !category.hidden) } },
            playRow = { index ->
                channels.getOrNull(index)?.let { channel ->
                    // The first press plays it in the preview window; pressing the playing channel goes full screen.
                    if (playing?.sourceId == sourceId && playing?.channel?.key == channel.key) {
                        onFullScreen()
                    } else {
                        playback.play(sourceId, channels, index)
                    }
                }
            },
            toggleFavourite = { index ->
                channels.getOrNull(index)?.let { channel ->
                    scope.launch { repo.toggleFavourite(sourceId, channel, channel.key in favouriteKeys) }
                }
            },
            openFullScreen = { if (playing != null) onFullScreen() },
            refreshGuide = { container.appScope.launch { repo.refreshGuide(sourceId, force = true) } },
        ),
        preview = { VideoSurface(playback.player, Modifier.fillMaxSize()) },
    )
}

@Composable
private fun Message(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}
