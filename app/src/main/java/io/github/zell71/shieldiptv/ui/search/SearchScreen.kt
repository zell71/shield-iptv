package io.github.zell71.shieldiptv.ui.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.zell71.shieldiptv.LocalAppContainer
import io.github.zell71.shieldiptv.data.db.KIND_MOVIE
import io.github.zell71.shieldiptv.data.db.KIND_SERIES
import io.github.zell71.shieldiptv.data.db.SourceEntity
import io.github.zell71.shieldiptv.data.media.SearchResults
import io.github.zell71.shieldiptv.ui.common.activeSource
import io.github.zell71.shieldiptv.ui.common.rememberOpenedCard
import io.github.zell71.shieldiptv.ui.media.MediaRef
import io.github.zell71.shieldiptv.ui.media.card
import kotlinx.coroutines.delay

@Composable
fun SearchScreen(onOpen: (MediaRef) -> Unit, onFullScreen: () -> Unit, cameBack: Boolean = false) {
    val opened = rememberOpenedCard(cameBack)
    val container = LocalAppContainer.current
    val source = activeSource()
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<SearchResults?>(null) }
    LaunchedEffect(query, source?.id) {
        results = null
        if (source == null || query.trim().length < 2) return@LaunchedEffect
        delay(300) // wait for a pause in typing
        results = runCatching { container.media.search(source.id, query) }.getOrNull()
    }
    val found = results
    val message = when {
        source == null -> "Add a playlist from the menu to get started."
        query.trim().length < 2 -> "Type at least two letters."
        found == null -> "Searching..."
        found.isEmpty -> "Nothing in ${source.name} matches \"${query.trim()}\"."
        else -> null
    }
    val hasMedia = source?.type == SourceEntity.TYPE_XTREAM
    SearchContent(
        SearchState(
            query = query,
            playlist = source?.name,
            channels = found?.channels.orEmpty().map { SearchChannel(it.name, it.logoUrl, null, it.archiveDays) },
            movies = if (hasMedia) found?.movies.orEmpty().map { it.card() } else emptyList(),
            series = if (hasMedia) found?.series.orEmpty().map { it.card() } else emptyList(),
            message = message,
        ),
        onQuery = { query = it },
        onChannel = { index ->
            val channels = found?.channels ?: return@SearchContent
            source ?: return@SearchContent
            container.playback.play(source.id, channels, index)
            onFullScreen()
        },
        onOpen = { card ->
            source ?: return@SearchContent
            val (prefix, id) = card.key.split(':', limit = 2).let { it[0] to it[1] }
            onOpen(MediaRef(source.id, if (prefix == "m") KIND_MOVIE else KIND_SERIES, id))
        },
        opened = opened,
    )
}
