package io.github.zell71.shieldiptv.ui.live

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.domain.CountryGroup
import io.github.zell71.shieldiptv.domain.MergedCategory

const val FAVOURITES_KEY = "*favourites"

data class LiveTvState(
    val sources: List<Pair<Long, String>>,
    val sourceId: Long,
    val groups: List<CountryGroup>,
    val expandedCodes: Set<String>,
    val showHidden: Boolean,
    val selectedKey: String?,
    val favouriteCount: Int,
    val title: String?,
    val rows: List<GuideRowModel>,
    val windowStart: Long,
    val windowEnd: Long,
    val now: Long,
    val nowPlaying: NowPlayingModel?,
)

class LiveTvActions(
    val chooseSource: (Long) -> Unit = {},
    val toggleShowHidden: () -> Unit = {},
    val toggleExpanded: (String) -> Unit = {},
    val togglePinned: (String) -> Unit = {},
    val select: (String) -> Unit = {},
    val toggleHidden: (MergedCategory) -> Unit = {},
    val playRow: (Int) -> Unit = {},
    val toggleFavourite: (Int) -> Unit = {},
    val openFullScreen: () -> Unit = {},
    val refreshGuide: () -> Unit = {},
)

/**
 * Live TV: Favourites and the country groups on the left (UK pinned by default), the guide on the right.
 * Hold OK on a country to pin it, on a category to hide it, on a channel to make it a favourite.
 */
@Composable
fun LiveTvContent(
    state: LiveTvState,
    actions: LiveTvActions,
    preview: @Composable () -> Unit,
) {
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        LazyColumn(Modifier.width(300.dp).fillMaxHeight()) {
            if (state.sources.size > 1) {
                state.sources.forEach { (id, name) ->
                    item(key = "source-$id") {
                        ListItem(
                            selected = id == state.sourceId,
                            onClick = { actions.chooseSource(id) },
                            headlineContent = { Text(name) },
                            overlineContent = { Text("Source") },
                        )
                    }
                }
            }
            item(key = "favourites") {
                ListItem(
                    selected = state.selectedKey == FAVOURITES_KEY,
                    onClick = { actions.select(FAVOURITES_KEY) },
                    headlineContent = { Text("★ Favourites") },
                    supportingContent = { Text("${state.favouriteCount} channels") },
                )
            }
            state.groups.forEach { group ->
                val expanded = group.code in state.expandedCodes
                item(key = "group-${group.code}") {
                    ListItem(
                        selected = false,
                        onClick = { actions.toggleExpanded(group.code) },
                        onLongClick = { actions.togglePinned(group.code) },
                        headlineContent = {
                            Text((if (expanded) "▾ " else "▸ ") + group.code + (if (group.pinned) "  ★" else ""))
                        },
                        supportingContent = { Text("${group.categories.size} categories") },
                    )
                }
                if (expanded) {
                    group.categories.forEach { category ->
                        item(key = "cat-${category.key}") {
                            ListItem(
                                selected = category.key == state.selectedKey,
                                onClick = { actions.select(category.key) },
                                onLongClick = { actions.toggleHidden(category) },
                                headlineContent = {
                                    Text("    " + category.name + if (category.hidden) " (hidden)" else "")
                                },
                                supportingContent = if (category.qualities.isNotEmpty()) {
                                    { Text("    " + category.qualities.joinToString(" · ")) }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }
            }
            item(key = "show-hidden") {
                ListItem(
                    selected = false,
                    onClick = actions.toggleShowHidden,
                    headlineContent = { Text(if (state.showHidden) "Hide hidden categories" else "Show hidden categories") },
                )
            }
            item(key = "hint") {
                Text(
                    "Hold OK on a country to pin it, on a category to hide it.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        if (state.title == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Open Favourites or a country and pick a category.", style = MaterialTheme.typography.titleMedium)
            }
        } else {
            GuidePanel(
                title = state.title,
                rows = state.rows,
                windowStart = state.windowStart,
                windowEnd = state.windowEnd,
                now = state.now,
                nowPlaying = state.nowPlaying,
                preview = preview,
                onRowClick = actions.playRow,
                onRowLongClick = actions.toggleFavourite,
                onPreviewClick = actions.openFullScreen,
                onRefreshGuide = actions.refreshGuide,
            )
        }
    }
}
