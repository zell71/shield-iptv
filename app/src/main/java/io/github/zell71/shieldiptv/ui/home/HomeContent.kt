package io.github.zell71.shieldiptv.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.domain.MergedChannel

data class HomeCard(
    val channel: MergedChannel,
    val programmeTitle: String?,
    val progress: Float?,
    val minutesLeft: Int?,
    val context: List<MergedChannel>,
    val index: Int,
)

data class HomeRow(val title: String, val cards: List<HomeCard>)

data class HomeState(val banner: HomeCard?, val rows: List<HomeRow>, val emptyMessage: String?)

/** Home: a Live now banner, then rows of channels built from what you watch and your favourites. */
@Composable
fun HomeContent(state: HomeState, onWatch: (HomeCard) -> Unit) {
    if (state.emptyMessage != null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(state.emptyMessage, style = MaterialTheme.typography.titleMedium)
        }
        return
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        state.banner?.let { banner ->
            item(key = "banner") { Banner(banner, onWatch) }
        }
        state.rows.filter { it.cards.isNotEmpty() }.forEach { row ->
            item(key = "row-${row.title}") {
                Column {
                    Text(row.title, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        contentPadding = PaddingValues(vertical = 6.dp),
                    ) {
                        items(row.cards, key = { "${row.title}-${it.channel.key}" }) { card -> ChannelCard(card, onWatch) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Banner(card: HomeCard, onWatch: (HomeCard) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .height(180.dp)
            .background(colors.surface, RoundedCornerShape(16.dp))
            .padding(28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "Live now",
                style = MaterialTheme.typography.labelLarge,
                color = colors.onPrimary,
                modifier = Modifier.background(colors.primary, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 3.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text(card.programmeTitle ?: card.channel.name, style = MaterialTheme.typography.headlineMedium, maxLines = 1)
            val left = card.minutesLeft?.let { " · $it min left" } ?: ""
            Text(card.channel.name + left, style = MaterialTheme.typography.bodyLarge)
        }
        Button(onClick = { onWatch(card) }) { Text("Watch live") }
    }
}

@Composable
private fun ChannelCard(card: HomeCard, onWatch: (HomeCard) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(onClick = { onWatch(card) }, modifier = Modifier.size(width = 240.dp, height = 120.dp)) {
        Column(Modifier.fillMaxSize().padding(14.dp)) {
            Text(card.channel.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(
                card.programmeTitle ?: "No guide information",
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.weight(1f))
            card.progress?.let { p ->
                Box(Modifier.fillMaxWidth().height(4.dp).background(colors.onSurface.copy(alpha = 0.2f), RoundedCornerShape(2.dp))) {
                    Box(Modifier.fillMaxWidth(p.coerceIn(0f, 1f)).fillMaxHeight().background(colors.primary, RoundedCornerShape(2.dp)))
                }
            }
        }
    }
}
