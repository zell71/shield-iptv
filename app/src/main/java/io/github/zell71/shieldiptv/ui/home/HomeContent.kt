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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.domain.MergedChannel
import io.github.zell71.shieldiptv.ui.common.CatchupBadge
import io.github.zell71.shieldiptv.ui.common.ChannelLogo
import io.github.zell71.shieldiptv.ui.common.LocalClock
import io.github.zell71.shieldiptv.ui.common.OpenedCard
import io.github.zell71.shieldiptv.ui.common.ReturnToCard
import io.github.zell71.shieldiptv.ui.common.ReturnWithinRow
import io.github.zell71.shieldiptv.ui.common.requestWhenReady
import io.github.zell71.shieldiptv.ui.common.returnsFocus

data class HomeCard(
    val channel: MergedChannel,
    val programmeTitle: String?,
    val progress: Float?,
    val minutesLeft: Int?,
    val context: List<MergedChannel>,
    val index: Int,
    val start: Long? = null,
    val stop: Long? = null,
    val description: String? = null,
)

data class HomeRow(val title: String, val cards: List<HomeCard>)

data class HomeState(
    val heroes: List<HomeCard>,
    val heroIndex: Int,
    val rows: List<HomeRow>,
    val emptyMessage: String?,
)

/** Home: a large Live now panel that cycles through picks, then rows of channel cards with logos. */
@Composable
fun HomeContent(
    state: HomeState,
    onWatch: (HomeCard) -> Unit,
    onNextHero: () -> Unit = {},
    /** Placed on Watch live, so the app can start there. */
    heroFocus: FocusRequester = remember { FocusRequester() },
    opened: OpenedCard? = null,
) {
    if (state.emptyMessage != null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(state.emptyMessage, style = MaterialTheme.typography.titleMedium)
        }
        return
    }
    val hero = state.heroes.getOrNull(state.heroIndex)
    val rows = state.rows.filter { it.cards.isNotEmpty() }
    val listState = rememberLazyListState()
    ReturnToCard(opened, rows.map { it.title }, listState, offset = if (hero != null) 1 else 0)
    LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (hero != null) {
            item(key = "hero") {
                val watch = { card: HomeCard ->
                    opened?.open(HERO, HERO)
                    onWatch(card)
                }
                LaunchedEffect(Unit) { if (opened?.isAt(HERO, HERO) == true) heroFocus.requestWhenReady() }
                Hero(hero, state.heroIndex, state.heroes.size, watch, onNextHero, heroFocus)
            }
        }
        rows.forEach { row ->
            item(key = "row-${row.title}") {
                Column {
                    Text(row.title, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(10.dp))
                    val rowState = rememberLazyListState()
                    ReturnWithinRow(opened, row.title, row.cards.map { it.channel.key }, rowState)
                    LazyRow(state = rowState, horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                        items(row.cards, key = { "${row.title}-${it.channel.key}" }) { card ->
                            LogoCard(card, Modifier.returnsFocus(opened, row.title, card.channel.key)) {
                                opened?.open(row.title, card.channel.key)
                                onWatch(card)
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val HERO = "hero"

@Composable
private fun Hero(card: HomeCard, index: Int, count: Int, onWatch: (HomeCard) -> Unit, onNext: () -> Unit, focus: FocusRequester) {
    val colors = MaterialTheme.colorScheme
    val clock = LocalClock.current
    Box(
        Modifier
            .fillMaxWidth()
            .height(270.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF4A3A1C), Color(0xFF26282D), Color(0xFF1C1D21)))),
    ) {
        ChannelLogo(
            card.channel.name,
            card.channel.logoUrl,
            Modifier.align(Alignment.CenterEnd).padding(end = 40.dp).size(width = 280.dp, height = 158.dp).clip(RoundedCornerShape(16.dp)),
        )
        Column(Modifier.align(Alignment.CenterStart).padding(start = 36.dp, end = 350.dp)) {
            Text(
                "Live now",
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                modifier = Modifier.background(colors.primary, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 3.dp),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                card.programmeTitle ?: card.channel.name,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val times = if (card.start != null && card.stop != null) " · ${clock.time(card.start)} – ${clock.time(card.stop)}" else ""
            val left = card.minutesLeft?.let { " · $it min left" } ?: ""
            Text(card.channel.name + times + left, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            card.description?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { onWatch(card) }, modifier = Modifier.focusRequester(focus)) { Text("▶  Watch live") }
                if (count > 1) OutlinedButton(onClick = onNext) { Text("›") }
            }
        }
        if (count > 1) {
            Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(count) { i ->
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (i == index) Color.White else Color(0x66FFFFFF)))
                }
            }
        }
    }
}

@Composable
private fun LogoCard(card: HomeCard, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(onClick = onClick, modifier = modifier.size(width = 210.dp, height = 150.dp)) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().height(84.dp)) {
                ChannelLogo(card.channel.name, card.channel.logoUrl, Modifier.fillMaxSize())
                CatchupBadge(card.channel.archiveDays, Modifier.align(Alignment.TopEnd).padding(6.dp))
            }
            card.progress?.let { p ->
                Box(Modifier.fillMaxWidth().height(3.dp).background(colors.onSurface.copy(alpha = 0.2f))) {
                    Box(Modifier.fillMaxWidth(p.coerceIn(0f, 1f)).fillMaxHeight().background(colors.primary))
                }
            }
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(card.programmeTitle ?: card.channel.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(card.channel.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, color = colors.onSurface.copy(alpha = 0.7f))
            }
        }
    }
}

