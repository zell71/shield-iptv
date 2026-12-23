package io.github.zell71.shieldiptv.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import io.github.zell71.shieldiptv.LocalAppContainer
import io.github.zell71.shieldiptv.data.guide.GuideLayout
import io.github.zell71.shieldiptv.data.guide.GuideProgramme
import io.github.zell71.shieldiptv.domain.MergedChannel
import io.github.zell71.shieldiptv.domain.WatchStats
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf

@Composable
fun HomeScreen(onFullScreen: () -> Unit) {
    val container = LocalAppContainer.current
    val repo = container.repository
    val sources by repo.sources.collectAsState(initial = emptyList())
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    val sourceId = sources.firstOrNull()?.id
    val since = remember { System.currentTimeMillis() - 30L * 24 * 3_600_000 }

    val favourites by remember(sourceId) {
        if (sourceId == null) flowOf(emptyList()) else repo.favouriteChannels(sourceId)
    }.collectAsState(initial = emptyList())
    val history by remember(sourceId) {
        if (sourceId == null) flowOf(emptyList()) else repo.watchHistory(sourceId, since)
    }.collectAsState(initial = emptyList())

    val recentKeys = WatchStats.recent(history, 12)
    val mostKeys = WatchStats.mostWatched(history, now, 12)
    val watched by produceState(emptyList<MergedChannel>(), sourceId, recentKeys, mostKeys) {
        value = if (sourceId == null) emptyList() else repo.channelsByKeys(sourceId, (recentKeys + mostKeys).distinct())
    }
    val byKey = watched.associateBy { it.key }
    val recent = recentKeys.mapNotNull { byKey[it] }
    val most = mostKeys.mapNotNull { byKey[it] }

    val guideIds = (favourites + watched).mapNotNull { it.guideId }.distinct()
    val programmes by remember(sourceId, guideIds, now / 600_000) {
        if (sourceId == null) flowOf(emptyList()) else repo.programmes(sourceId, guideIds, now - 6 * 3_600_000L, now + 6 * 3_600_000L)
    }.collectAsState(initial = emptyList())

    val state = buildHomeState(
        hasSource = sourceId != null,
        favourites = favourites,
        recent = recent,
        most = most,
        programmes = programmes,
        now = now,
    )
    HomeContent(state) { card ->
        if (sourceId != null) {
            container.playback.play(sourceId, card.context, card.index)
            onFullScreen()
        }
    }
}

/** Turns channels and the saved guide into the home screen's banner and rows. */
fun buildHomeState(
    hasSource: Boolean,
    favourites: List<MergedChannel>,
    recent: List<MergedChannel>,
    most: List<MergedChannel>,
    programmes: List<GuideProgramme>,
    now: Long,
): HomeState {
    if (!hasSource) return HomeState(null, emptyList(), "Add a source in the Sources tab to get started.")
    if (favourites.isEmpty() && recent.isEmpty()) {
        return HomeState(null, emptyList(), "Watch a few channels or add favourites, and your home rows will fill in here.")
    }
    val byGuide = programmes.groupBy { it.channelId }
    fun cards(list: List<MergedChannel>) = list.mapIndexed { i, c ->
        val (current, _) = GuideLayout.nowAndNext(byGuide[c.guideId].orEmpty(), now)
        HomeCard(
            channel = c,
            programmeTitle = current?.title,
            progress = current?.let { ((now - it.start).toFloat() / (it.stop - it.start).toFloat()) },
            minutesLeft = current?.let { ((it.stop - now + 59_999) / 60_000).toInt() },
            context = list,
            index = i,
        )
    }
    val favouriteCards = cards(favourites)
    val recentCards = cards(recent)
    val mostCards = cards(most)
    val banner = (favouriteCards + mostCards + recentCards).firstOrNull { it.programmeTitle != null }
        ?: (favouriteCards + recentCards).firstOrNull()
    return HomeState(
        banner = banner,
        rows = listOf(
            HomeRow("Continue watching", recentCards),
            HomeRow("Favourite channels", favouriteCards),
            HomeRow("Most watched", mostCards),
        ),
        emptyMessage = null,
    )
}
