package io.github.zell71.shieldiptv.ui.media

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
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Tab
import androidx.tv.material3.TabRow
import androidx.tv.material3.Text

data class MediaRow(val title: String, val cards: List<MediaCard>, val categoryId: String? = null)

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
) {
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(state.heading, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.padding(start = 24.dp))
            if (state.countries.size > 1) {
                val selected = state.countries.indexOf(state.country).coerceAtLeast(0)
                TabRow(selectedTabIndex = selected) {
                    state.countries.forEach { code ->
                        Tab(selected = code == state.country, onFocus = {}, onClick = { onCountry(code) }) {
                            Text(code, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp), style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (state.message != null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(state.message, style = MaterialTheme.typography.titleMedium)
            }
            return@Column
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(18.dp), contentPadding = PaddingValues(bottom = 32.dp)) {
            items(state.rows, key = { it.title }) { row ->
                Column {
                    Text(row.title, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                        items(row.cards, key = { it.key }) { card -> PosterCard(card) { onOpen(card) } }
                        if (row.categoryId != null && row.cards.size >= 10) {
                            item(key = "see-all") { SeeAllCard { onSeeAll(row) } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeeAllCard(onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.size(120.dp, 180.dp), shape = CardDefaults.shape(RoundedCornerShape(10.dp))) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("See all  ›", style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** A category's full list from See all. */
@Composable
fun MediaGridContent(title: String, cards: List<MediaCard>?, onOpen: (MediaCard) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        when {
            cards == null -> Text("Loading...", style = MaterialTheme.typography.titleMedium)
            cards.isEmpty() -> Text("Nothing in this category yet.", style = MaterialTheme.typography.titleMedium)
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(132.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 32.dp),
            ) {
                items(cards, key = { it.key }) { card -> PosterCard(card) { onOpen(card) } }
            }
        }
    }
}
