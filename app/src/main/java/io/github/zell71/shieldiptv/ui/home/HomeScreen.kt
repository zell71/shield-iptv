package io.github.zell71.shieldiptv.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import io.github.zell71.shieldiptv.LocalAppContainer
import io.github.zell71.shieldiptv.data.guide.GuideLayout
import io.github.zell71.shieldiptv.data.guide.GuideProgramme
import io.github.zell71.shieldiptv.domain.MergedChannel
import io.github.zell71.shieldiptv.domain.NavLayout
import io.github.zell71.shieldiptv.domain.WatchStats
import io.github.zell71.shieldiptv.ui.common.rememberOpenedCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf

@Composable
fun HomeScreen(
    onFullScreen: () -> Unit,
    heroFocus: FocusRequester = remember { FocusRequester() },
    cameBack: Boolean = false,
) {
    val opened = rememberOpenedCard(cameBack)
    val container = LocalAppContainer.current
    val repo = container.repository
    val sources by repo.sources.collectAsState(initial = emptyList())
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    val sourceId = io.github.zell71.shieldiptv.ui.common.activeSource()?.id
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

    var heroIndex by remember { mutableIntStateOf(0) }
    val ui by container.uiPrefs.state.collectAsState()
    val state = buildHomeState(
        hasSource = sourceId != null,
        favourites = favourites,
        recent = recent,
        most = most,
        programmes = programmes,
        now = now,
        heroIndex = heroIndex,
        layout = ui.homeRows,
    )
    LaunchedEffect(state.heroes.size) {
        while (state.heroes.size > 1) {
            kotlinx.coroutines.delay(10_000)
            heroIndex = (heroIndex + 1) % state.heroes.size
        }
    }
    HomeContent(
        state,
        onWatch = { card ->
            if (sourceId != null) {
                container.playback.play(sourceId, card.context, card.index)
                onFullScreen()
            }
        },
        onNextHero = { if (state.heroes.isNotEmpty()) heroIndex = (heroIndex + 1) % state.heroes.size },
        heroFocus = heroFocus,
        opened = opened,
    )
}

/** Turns channels and the saved guide into the home screen's banner and rows. */
fun buildHomeState(
    hasSource: Boolean,
    favourites: List<MergedChannel>,
    recent: List<MergedChannel>,
    most: List<MergedChannel>,
    programmes: List<GuideProgramme>,
    now: Long,
    heroIndex: Int = 0,
    layout: NavLayout = NavLayout.Default,
): HomeState {
    if (!hasSource) return HomeState(emptyList(), 0, emptyList(), "Add a playlist from the menu to get started.")
    if (favourites.isEmpty() && recent.isEmpty()) {
        return HomeState(emptyList(), 0, emptyList(), "Watch a few channels or add favourites, and your home will fill in here.")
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
            start = current?.start,
            stop = current?.stop,
            description = current?.description,
        )
    }
    val favouriteCards = cards(favourites)
    val recentCards = cards(recent)
    val mostCards = cards(most)
    val shown = layout.pinned(HomeRows.keys)
    val heroes = if (HomeRows.LIVE_NOW !in shown) emptyList() else (favouriteCards + mostCards + recentCards)
        .filter { it.programmeTitle != null }
        .distinctBy { it.channel.key }
        .take(6)
        .ifEmpty { if (HomeRows.LIVE_NOW in shown) (favouriteCards + recentCards).take(1) else emptyList() }
    return HomeState(
        heroes = heroes,
        heroIndex = if (heroes.isEmpty()) 0 else heroIndex % heroes.size,
        rows = shown.mapNotNull { key ->
            when (key) {
                HomeRows.FAVOURITES -> HomeRow("Favourite channels", favouriteCards)
                HomeRows.CONTINUE -> HomeRow("Continue watching", recentCards)
                HomeRows.MOST -> HomeRow("Most watched", mostCards)
                else -> null
            }
        },
        emptyMessage = null,
    )
}

/** The Home rows you can show, hide and reorder in Settings. */
object HomeRows {
    const val LIVE_NOW = "live_now"
    const val FAVOURITES = "favourites"
    const val CONTINUE = "continue"
    const val MOST = "most"
    val keys = listOf(LIVE_NOW, FAVOURITES, CONTINUE, MOST)

    fun label(key: String) = when (key) {
        LIVE_NOW -> "Live now banner"
        FAVOURITES -> "Favourite channels"
        CONTINUE -> "Continue watching"
        MOST -> "Most watched"
        else -> key
    }
}
