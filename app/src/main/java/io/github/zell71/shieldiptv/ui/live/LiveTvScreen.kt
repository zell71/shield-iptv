package io.github.zell71.shieldiptv.ui.live

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.LocalAppContainer
import io.github.zell71.shieldiptv.data.guide.GuideLayout
import io.github.zell71.shieldiptv.data.guide.GuideProgramme
import io.github.zell71.shieldiptv.data.toInfo
import io.github.zell71.shieldiptv.domain.CategoryGrouping
import io.github.zell71.shieldiptv.domain.ChannelMerging
import io.github.zell71.shieldiptv.domain.CountryGroup
import io.github.zell71.shieldiptv.domain.MergedChannel
import io.github.zell71.shieldiptv.ui.common.VideoSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

const val GUIDE_WINDOW_MS = 2 * 60 * 60 * 1000L

/** Tabs across the guide: the country picker, Favourites, then the chosen country's categories. */
fun guideTabs(countries: List<CountryGroup>, country: String?, favouritesOnly: Boolean, showHidden: Boolean = false): List<GuideTab> {
    if (favouritesOnly) return listOf(GuideTab(FAVOURITES_KEY, "Favourites"))
    val group = countries.firstOrNull { it.code == country }
    return buildList {
        add(GuideTab(COUNTRY_KEY, "${country ?: "Country"} ▾"))
        add(GuideTab(FAVOURITES_KEY, "Favourites"))
        group?.categories?.filter { showHidden || !it.hidden }?.forEach { add(GuideTab(it.key, it.name)) }
    }
}

fun focusedShow(rows: List<GuideRowModel>, rowIndex: Int, programme: GuideProgramme?, now: Long): FocusedShow? {
    val row = rows.getOrNull(rowIndex) ?: rows.firstOrNull() ?: return null
    val p = programme ?: GuideLayout.nowAndNext(row.programmes, now).first
    return FocusedShow(
        channelName = row.channel.name,
        programme = p,
        minutesLeft = p?.takeIf { it.start <= now && it.stop > now }?.let { ((it.stop - now + 59_999) / 60_000).toInt() },
    )
}

@Composable
fun LiveTvScreen(onFullScreen: () -> Unit, favouritesOnly: Boolean = false) {
    val container = LocalAppContainer.current
    val repo = container.repository
    val playback = container.playback
    val scope = rememberCoroutineScope()

    val sources by repo.sources.collectAsState(initial = emptyList())
    val refreshing by repo.refreshing.collectAsState()
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    if (sources.isEmpty()) {
        Message("Add a playlist from the menu to see your channels.")
        return
    }

    var chosenSourceId by rememberSaveable { mutableStateOf<Long?>(null) }
    val source = sources.firstOrNull { it.id == chosenSourceId } ?: sources.first()
    val sourceId = source.id

    val categoryRows by remember(sourceId) { repo.categories(sourceId) }.collectAsState(initial = emptyList())
    val prefRows by remember(sourceId) { repo.categoryPrefs(sourceId) }.collectAsState(initial = emptyList())
    val favouriteRows by remember(sourceId) { repo.favourites(sourceId) }.collectAsState(initial = emptyList())
    val favouriteChannels by remember(sourceId) { repo.favouriteChannels(sourceId) }.collectAsState(initial = emptyList())
    val ui by container.uiPrefs.state.collectAsState()
    val playing by playback.state.collectAsState()

    val groups = remember(categoryRows, prefRows, ui.pinnedCountries, ui.showHidden) {
        CategoryGrouping.group(
            categories = categoryRows.map { it.toInfo() },
            pinned = ui.pinnedCountries,
            hiddenKeys = prefRows.filter { it.hidden }.map { it.mergedKey }.toSet(),
            showHidden = true,
        )
    }

    var chosenCountry by rememberSaveable(sourceId) { mutableStateOf<String?>(null) }
    val country = chosenCountry ?: groups.firstOrNull()?.code
    var pickerOpen by rememberSaveable { mutableStateOf(false) }
    val tabs = guideTabs(groups, country, favouritesOnly, ui.showHidden)

    var chosenKey by rememberSaveable(sourceId, favouritesOnly) { mutableStateOf<String?>(null) }
    val selectedKey = chosenKey?.takeIf { k -> tabs.any { it.key == k } }
        ?: if (favouritesOnly || favouriteRows.isNotEmpty()) FAVOURITES_KEY else tabs.getOrNull(2)?.key
    val selectedCategory = groups.flatMap { it.categories }.firstOrNull { it.key == selectedKey }

    val categoryChannelRows by remember(sourceId, selectedCategory?.key) {
        if (selectedCategory == null) flowOf(emptyList()) else repo.channels(sourceId, selectedCategory.categoryIds)
    }.collectAsState(initial = emptyList())
    val channels: List<MergedChannel> = when (selectedKey) {
        FAVOURITES_KEY -> favouriteChannels
        else -> remember(categoryChannelRows) { ChannelMerging.merge(categoryChannelRows.map { it.toInfo() }) }
    }

    val windowStart = GuideLayout.windowStart(now)
    val windowEnd = windowStart + GUIDE_WINDOW_MS
    val guideIds = channels.mapNotNull { it.guideId }.distinct() + listOfNotNull(playing?.channel?.guideId)
    val programmes by remember(sourceId, guideIds, windowStart) {
        repo.programmes(sourceId, guideIds, windowStart - 6 * 60 * 60 * 1000L, windowEnd + 6 * 60 * 60 * 1000L)
    }.collectAsState(initial = emptyList())
    val byGuideId = programmes.groupBy { it.channelId }
    val favouriteKeys = favouriteRows.map { it.channelKey }.toSet()

    if (categoryRows.isEmpty()) {
        Message(
            when {
                refreshing -> "Loading channels from ${source.name}..."
                source.lastError != null -> "${source.name}: ${source.lastError}"
                else -> "No channels yet. Refresh ${source.name} in Settings."
            }
        )
        return
    }

    val nowPlaying = playing?.takeIf { it.sourceId == sourceId }?.let { p ->
        val (current, next) = GuideLayout.nowAndNext(byGuideId[p.channel.guideId].orEmpty(), now)
        NowPlayingModel(
            channelName = p.channel.name,
            programmeTitle = current?.title,
            minutesLeft = current?.let { ((it.stop - now + 59_999) / 60_000).toInt() },
            nextTitle = next?.title,
        )
    }

    val rows = channels.map { c ->
        GuideRowModel(
            channel = c,
            programmes = byGuideId[c.guideId].orEmpty(),
            favourite = c.key in favouriteKeys,
            playing = playing?.sourceId == sourceId && playing?.channel?.key == c.key,
        )
    }
    var focusedRow by remember(selectedKey) { mutableStateOf(0) }
    var focusedProgramme by remember(selectedKey) { mutableStateOf<GuideProgramme?>(null) }

    val state = LiveTvState(
        sources = sources.map { it.id to it.name },
        sourceId = sourceId,
        countries = groups,
        country = country,
        countryPickerOpen = pickerOpen,
        tabs = tabs,
        selectedKey = selectedKey,
        rows = rows,
        windowStart = windowStart,
        windowEnd = windowEnd,
        now = now,
        nowPlaying = nowPlaying,
        focused = focusedShow(rows, focusedRow, focusedProgramme, now),
        showHidden = ui.showHidden,
    )

    fun playRow(index: Int) {
        val channel = channels.getOrNull(index) ?: return
        // The first press plays it in the live window; pressing the playing channel goes full screen.
        if (playing?.sourceId == sourceId && playing?.channel?.key == channel.key) onFullScreen()
        else playback.play(sourceId, channels, index)
    }

    LiveTvContent(
        state = state,
        actions = LiveTvActions(
            chooseSource = { chosenSourceId = it; pickerOpen = false },
            openCountryPicker = { pickerOpen = true },
            closeCountryPicker = { pickerOpen = false },
            chooseCountry = { chosenCountry = it; chosenKey = null; pickerOpen = false },
            togglePinned = { code -> container.uiPrefs.togglePinned(code) },
            toggleShowHidden = { container.uiPrefs.setShowHidden(!ui.showHidden) },
            selectTab = { chosenKey = it; pickerOpen = false },
            toggleHiddenCategory = { key ->
                val cat = groups.flatMap { it.categories }.firstOrNull { it.key == key }
                if (cat != null) scope.launch { repo.setHidden(sourceId, cat.key, !cat.hidden) }
            },
            focusShow = { index, p -> focusedRow = index; focusedProgramme = p },
            clickShow = { index, p ->
                // A show that's on now (or the logo) plays; a later show just stays selected for now.
                if (p == null || (p.start <= now && p.stop > now)) playRow(index)
            },
            toggleFavourite = { index ->
                channels.getOrNull(index)?.let { channel ->
                    scope.launch { repo.toggleFavourite(sourceId, channel, channel.key in favouriteKeys) }
                }
            },
            openFullScreen = { if (playing != null) onFullScreen() },
            refreshGuide = { container.appScope.launch { repo.refreshGuide(sourceId, force = true) } },
        ),
        preview = { VideoSurface(playback.player, Modifier.fillMaxSize()) },
    )
}

@Composable
private fun Message(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}
