package io.github.zell71.shieldiptv.ui.media

import io.github.zell71.shieldiptv.ui.common.OpenedCard
import io.github.zell71.shieldiptv.ui.common.PillTabs
import io.github.zell71.shieldiptv.ui.common.ReturnToCard
import io.github.zell71.shieldiptv.ui.common.ReturnToGridCard
import io.github.zell71.shieldiptv.ui.common.ReturnWithinRow
import io.github.zell71.shieldiptv.ui.common.returnsFocus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

data class MediaRow(val title: String, val cards: List<MediaCard>, val categoryId: String? = null) {
    /** Two categories can share a name, such as "UK | Drama" and "UK: Drama", but never an id. */
    val key: String get() = categoryId?.let { "cat:$it" } ?: "row:$title"
}

data class MediaBrowseState(
    val heading: String,
    val countries: List<String>,
    val country: String?,
    val rows: List<MediaRow>,
    val message: String? = null,
)

/** The Movies or Series screen: countries across the top, then Continue watching, Recently added and a row per category. */
@Composable
fun MediaBrowseContent(
    state: MediaBrowseState,
    onCountry: (String) -> Unit,
    onOpen: (MediaCard) -> Unit,
    onSeeAll: (MediaRow) -> Unit = {},
    opened: OpenedCard? = null,
) {
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(state.heading, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.padding(start = 24.dp))
            if (state.countries.size > 1) {
                val selected = state.countries.indexOf(state.country).coerceAtLeast(0)
                PillTabs(labels = state.countries, selectedIndex = selected, onClick = { onCountry(state.countries[it]) })
            }
        }
        Spacer(Modifier.height(12.dp))
        if (state.message != null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(state.message, style = MaterialTheme.typography.titleMedium)
            }
            return@Column
        }
        val listState = rememberLazyListState()
        ReturnToCard(opened, state.rows.map { it.key }, listState)
        LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(18.dp), contentPadding = PaddingValues(bottom = 32.dp)) {
            items(state.rows, key = { it.key }) { row ->
                Column {
                    Text(row.title, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                    val rowState = rememberLazyListState()
                    ReturnWithinRow(opened, row.key, row.cards.map { it.key } + SEE_ALL, rowState)
                    LazyRow(state = rowState, horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                        items(row.cards, key = { it.key }) { card ->
                            PosterCard(card, Modifier.returnsFocus(opened, row.key, card.key)) {
                                opened?.open(row.key, card.key)
                                onOpen(card)
                            }
                        }
                        if (row.categoryId != null && row.cards.size >= 10) {
                            item(key = SEE_ALL) {
                                SeeAllCard(Modifier.returnsFocus(opened, row.key, SEE_ALL)) {
                                    opened?.open(row.key, SEE_ALL)
                                    onSeeAll(row)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val SEE_ALL = "see-all"

@Composable
private fun SeeAllCard(modifier: Modifier, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = modifier.size(120.dp, 180.dp), shape = CardDefaults.shape(RoundedCornerShape(10.dp))) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("See all  ›", style = MaterialTheme.typography.titleMedium)
        }
    }
}

private const val GRID_ROW = "grid"

/** A category's full list from See all. */
@Composable
fun MediaGridContent(title: String, cards: List<MediaCard>?, opened: OpenedCard = remember { OpenedCard() }, onOpen: (MediaCard) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        when {
            cards == null -> Text("Loading...", style = MaterialTheme.typography.titleMedium)
            cards.isEmpty() -> Text("Nothing in this category yet.", style = MaterialTheme.typography.titleMedium)
            else -> {
                val gridState = rememberLazyGridState()
                val first = remember { FocusRequester() }
                ReturnToGridCard(opened, cards.map { it.key }, gridState, first)
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(132.dp),
                    state = gridState,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    // Room for the first row to grow when it has focus.
                    contentPadding = PaddingValues(top = 12.dp, bottom = 32.dp),
                ) {
                    itemsIndexed(cards, key = { _, card -> card.key }) { i, card ->
                        val start = if (i == 0) Modifier.focusRequester(first) else Modifier
                        PosterCard(card, start.returnsFocus(opened, GRID_ROW, card.key)) {
                            opened.open(GRID_ROW, card.key)
                            onOpen(card)
                        }
                    }
                }
            }
        }
    }
}
