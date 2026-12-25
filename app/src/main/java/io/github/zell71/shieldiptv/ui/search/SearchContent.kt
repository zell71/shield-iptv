package io.github.zell71.shieldiptv.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.ui.common.CatchupBadge
import io.github.zell71.shieldiptv.ui.common.ChannelLogo
import io.github.zell71.shieldiptv.ui.common.FormField
import io.github.zell71.shieldiptv.ui.common.OpenedCard
import io.github.zell71.shieldiptv.ui.common.ReturnToCard
import io.github.zell71.shieldiptv.ui.common.ReturnWithinRow
import io.github.zell71.shieldiptv.ui.common.returnsFocus
import io.github.zell71.shieldiptv.ui.media.MediaCard
import io.github.zell71.shieldiptv.ui.media.PosterCard

/** A channel in the results, with what's on now if the guide has it. */
data class SearchChannel(val name: String, val logoUrl: String?, val nowOn: String?, val replayDays: Int = 0)

data class SearchState(
    val query: String,
    val playlist: String?,
    val channels: List<SearchChannel>,
    val movies: List<MediaCard>,
    val series: List<MediaCard>,
    val message: String? = null,
)

/** Search: type at the top, then Channels, Movies and Series from the playlist you're on. */
@Composable
fun SearchContent(
    state: SearchState,
    onQuery: (String) -> Unit,
    onChannel: (Int) -> Unit,
    onOpen: (MediaCard) -> Unit,
    opened: OpenedCard? = null,
) {
    Column(Modifier.fillMaxSize()) {
        Text("Search", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        FormField(
            label = state.playlist?.let { "Channels, movies and series in $it" } ?: "Channels, movies and series",
            value = state.query,
            onValueChange = onQuery,
            modifier = Modifier.width(560.dp),
        )
        Spacer(Modifier.height(18.dp))
        if (state.message != null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(state.message, style = MaterialTheme.typography.titleMedium)
            }
            return@Column
        }
        val rows = listOfNotNull(
            CHANNELS.takeIf { state.channels.isNotEmpty() },
            MOVIES.takeIf { state.movies.isNotEmpty() },
            SERIES.takeIf { state.series.isNotEmpty() },
        )
        val listState = rememberLazyListState()
        ReturnToCard(opened, rows, listState)
        LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(18.dp), contentPadding = PaddingValues(bottom = 32.dp)) {
            if (state.channels.isNotEmpty()) item(key = CHANNELS) {
                Section("Channels") {
                    val rowState = rememberLazyListState()
                    ReturnWithinRow(opened, CHANNELS, state.channels.mapIndexed { i, c -> "$i:${c.name}" }, rowState)
                    LazyRow(state = rowState, horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                        itemsIndexed(state.channels, key = { i, c -> "$i:${c.name}" }) { i, c ->
                            ChannelResult(c, Modifier.returnsFocus(opened, CHANNELS, "$i:${c.name}")) {
                                opened?.open(CHANNELS, "$i:${c.name}")
                                onChannel(i)
                            }
                        }
                    }
                }
            }
            if (state.movies.isNotEmpty()) item(key = MOVIES) { PosterSection("Movies", MOVIES, state.movies, opened, onOpen) }
            if (state.series.isNotEmpty()) item(key = SERIES) { PosterSection("Series", SERIES, state.series, opened, onOpen) }
        }
    }
}

private const val CHANNELS = "channels"
private const val MOVIES = "movies"
private const val SERIES = "series"

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun PosterSection(title: String, row: String, cards: List<MediaCard>, opened: OpenedCard?, onOpen: (MediaCard) -> Unit) = Section(title) {
    val rowState = rememberLazyListState()
    ReturnWithinRow(opened, row, cards.map { it.key }, rowState)
    LazyRow(state = rowState, horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
        items(cards, key = { it.key }) { card ->
            PosterCard(card, Modifier.returnsFocus(opened, row, card.key)) {
                opened?.open(row, card.key)
                onOpen(card)
            }
        }
    }
}

@Composable
private fun ChannelResult(channel: SearchChannel, modifier: Modifier, onClick: () -> Unit) {
    Column(Modifier.width(180.dp)) {
        Card(onClick = onClick, modifier = modifier.size(180.dp, 100.dp), shape = CardDefaults.shape(RoundedCornerShape(10.dp))) {
            Box(Modifier.fillMaxSize()) {
                ChannelLogo(channel.name, channel.logoUrl, Modifier.fillMaxSize())
                CatchupBadge(channel.replayDays, Modifier.align(Alignment.TopEnd).padding(6.dp))
            }
        }
        Text(channel.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp).fillMaxWidth())
        channel.nowOn?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
        }
    }
}
