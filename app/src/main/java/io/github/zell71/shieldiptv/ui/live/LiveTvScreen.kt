package io.github.zell71.shieldiptv.ui.live

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.LocalAppContainer
import io.github.zell71.shieldiptv.data.toInfo
import io.github.zell71.shieldiptv.domain.CategoryGrouping
import io.github.zell71.shieldiptv.domain.ChannelMerging
import io.github.zell71.shieldiptv.domain.MergedChannel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * Live TV: country groups on the left (UK pinned by default), the chosen category's channels on the right.
 * Hold OK on a country to pin it to the top. Hold OK on a category to hide it.
 */
@Composable
fun LiveTvScreen(onPlay: (sourceId: Long, channels: List<MergedChannel>, index: Int) -> Unit) {
    val container = LocalAppContainer.current
    val repo = container.repository
    val scope = rememberCoroutineScope()

    val sources by repo.sources.collectAsState(initial = emptyList())
    val refreshing by repo.refreshing.collectAsState()
    if (sources.isEmpty()) {
        Message("Add a source in the Sources tab to see your channels.")
        return
    }

    var chosenSourceId by rememberSaveable { mutableStateOf<Long?>(null) }
    val source = sources.firstOrNull { it.id == chosenSourceId } ?: sources.first()
    val sourceId = source.id

    val categoryRows by remember(sourceId) { repo.categories(sourceId) }.collectAsState(initial = emptyList())
    val prefRows by remember(sourceId) { repo.categoryPrefs(sourceId) }.collectAsState(initial = emptyList())
    val ui by container.uiPrefs.state.collectAsState()

    val groups = remember(categoryRows, prefRows, ui.pinnedCountries, ui.showHidden) {
        CategoryGrouping.group(
            categories = categoryRows.map { it.toInfo() },
            pinned = ui.pinnedCountries,
            hiddenKeys = prefRows.filter { it.hidden }.map { it.mergedKey }.toSet(),
            showHidden = ui.showHidden,
        )
    }

    var selectedKey by rememberSaveable(sourceId) { mutableStateOf<String?>(null) }
    val selected = groups.flatMap { it.categories }.firstOrNull { it.key == selectedKey }

    val channelRows by remember(sourceId, selected?.key) {
        if (selected == null) flowOf(emptyList()) else repo.channels(sourceId, selected.categoryIds)
    }.collectAsState(initial = emptyList())
    val channels = remember(channelRows) { ChannelMerging.merge(channelRows.map { it.toInfo() }) }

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

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        LazyColumn(Modifier.width(320.dp).fillMaxHeight()) {
            if (sources.size > 1) {
                itemsIndexed(sources, key = { _, s -> "source-${s.id}" }) { _, s ->
                    ListItem(
                        selected = s.id == sourceId,
                        onClick = { chosenSourceId = s.id },
                        headlineContent = { Text(s.name) },
                        overlineContent = { Text("Source") },
                    )
                }
            }
            item(key = "show-hidden") {
                ListItem(
                    selected = false,
                    onClick = { container.uiPrefs.setShowHidden(!ui.showHidden) },
                    headlineContent = { Text(if (ui.showHidden) "Hiding nothing" else "Show hidden categories") },
                )
            }
            groups.forEach { group ->
                val expandKey = "$sourceId:${group.code}"
                val expanded = expandKey in ui.expandedGroups
                item(key = "group-${group.code}") {
                    ListItem(
                        selected = false,
                        onClick = { container.uiPrefs.toggleExpanded(expandKey) },
                        onLongClick = { container.uiPrefs.togglePinned(group.code) },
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
                                selected = category.key == selectedKey,
                                onClick = { selectedKey = category.key },
                                onLongClick = {
                                    scope.launch { repo.setHidden(sourceId, category.key, !category.hidden) }
                                },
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
            item(key = "hint") {
                Text(
                    "Hold OK on a country to pin it. Hold OK on a category to hide it.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        Column(Modifier.fillMaxSize()) {
            if (selected == null) {
                Message("Open a country and pick a category.")
            } else {
                Text(selected.name, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(channels, key = { _, c -> c.key }) { index, channel ->
                        ListItem(
                            selected = false,
                            onClick = { onPlay(sourceId, channels, index) },
                            headlineContent = { Text(channel.name) },
                            supportingContent = if (channel.variants.size > 1) {
                                { Text(channel.variants.joinToString(" · ") { it.label }) }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Message(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}
