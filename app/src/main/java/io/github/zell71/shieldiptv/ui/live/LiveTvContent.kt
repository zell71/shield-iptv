package io.github.zell71.shieldiptv.ui.live

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Tab
import androidx.tv.material3.TabRow
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.data.guide.GuideProgramme
import io.github.zell71.shieldiptv.domain.CountryGroup

const val FAVOURITES_KEY = "*favourites"
const val COUNTRY_KEY = "*country"

data class GuideTab(val key: String, val label: String)

data class LiveTvState(
    val sources: List<Pair<Long, String>>,
    val sourceId: Long,
    val countries: List<CountryGroup>,
    val country: String?,
    val countryPickerOpen: Boolean,
    val tabs: List<GuideTab>,
    val selectedKey: String?,
    val rows: List<GuideRowModel>,
    val windowStart: Long,
    val windowEnd: Long,
    val now: Long,
    val nowPlaying: NowPlayingModel?,
    val focused: FocusedShow?,
    val showHidden: Boolean = false,
)

/** The chosen country's categories, for hiding and unhiding in the country picker. */
val LiveTvState.countryCategories get() = countries.firstOrNull { it.code == country }?.categories.orEmpty()

class LiveTvActions(
    val chooseSource: (Long) -> Unit = {},
    val openCountryPicker: () -> Unit = {},
    val closeCountryPicker: () -> Unit = {},
    val chooseCountry: (String) -> Unit = {},
    val togglePinned: (String) -> Unit = {},
    val toggleShowHidden: () -> Unit = {},
    val selectTab: (String) -> Unit = {},
    val toggleHiddenCategory: (String) -> Unit = {},
    val focusShow: (Int, GuideProgramme?) -> Unit = { _, _ -> },
    val clickShow: (Int, GuideProgramme?) -> Unit = { _, _ -> },
    val toggleFavourite: (Int) -> Unit = {},
    val openFullScreen: () -> Unit = {},
    val refreshGuide: () -> Unit = {},
)

/**
 * The guide, laid out like Plex: the focused show and the live window across the top, category tabs
 * (Favourites first, then the chosen country's categories), then a row per channel.
 */
@Composable
fun LiveTvContent(state: LiveTvState, actions: LiveTvActions, preview: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            GuideHeader(state.focused, state.nowPlaying, preview, actions.openFullScreen)
            Spacer(Modifier.height(12.dp))
            val selectedIndex = state.tabs.indexOfFirst { it.key == state.selectedKey }.coerceAtLeast(0)
            TabRow(selectedTabIndex = selectedIndex) {
                state.tabs.forEach { tab ->
                    Tab(
                        selected = tab.key == state.selectedKey,
                        onFocus = {},
                        onClick = {
                            if (tab.key == COUNTRY_KEY) actions.openCountryPicker() else actions.selectTab(tab.key)
                        },
                    ) {
                        Text(tab.label, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp), style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            if (state.rows.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        if (state.selectedKey == FAVOURITES_KEY) "Hold OK on a channel's logo to add it to Favourites." else "Pick a category above.",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            } else {
                GuideGrid(
                    rows = state.rows,
                    windowStart = state.windowStart,
                    windowEnd = state.windowEnd,
                    now = state.now,
                    onShowFocus = actions.focusShow,
                    onShowClick = actions.clickShow,
                    onChannelLongClick = actions.toggleFavourite,
                )
            }
        }
        if (state.countryPickerOpen) {
            BackHandler(onBack = actions.closeCountryPicker)
            CountryPicker(state, actions, Modifier.align(Alignment.CenterStart))
        }
    }
}

/** Countries from the category names (UK, US and so on), pinned ones first. Hold OK to pin. */
@Composable
private fun CountryPicker(state: LiveTvState, actions: LiveTvActions, modifier: Modifier) {
    Column(
        modifier.width(360.dp).fillMaxHeight().background(Color(0xFF141519), RoundedCornerShape(16.dp)).padding(16.dp),
    ) {
        Text("Countries", style = MaterialTheme.typography.titleLarge)
        Text("Hold OK on a country to pin it to the top", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        LazyColumn {
            if (state.sources.size > 1) {
                state.sources.forEach { (id, name) ->
                    item(key = "source-$id") {
                        ListItem(selected = id == state.sourceId, onClick = { actions.chooseSource(id) }, headlineContent = { Text(name) }, overlineContent = { Text("Source") })
                    }
                }
            }
            state.countries.forEach { group ->
                item(key = "country-${group.code}") {
                    ListItem(
                        selected = group.code == state.country,
                        onClick = { actions.chooseCountry(group.code) },
                        onLongClick = { actions.togglePinned(group.code) },
                        headlineContent = { Text(group.code + if (group.pinned) "  ★" else "") },
                        supportingContent = { Text(if (group.categories.size == 1) "1 category" else "${group.categories.size} categories") },
                    )
                }
            }
            if (state.countryCategories.isNotEmpty()) {
                item(key = "cat-header") {
                    Text("${state.country} categories (hold OK to hide)", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                }
                state.countryCategories.forEach { cat ->
                    item(key = "cat-${cat.key}") {
                        ListItem(
                            selected = false,
                            onClick = { actions.selectTab(cat.key) },
                            onLongClick = { actions.toggleHiddenCategory(cat.key) },
                            headlineContent = { Text(cat.name + if (cat.hidden) "  (hidden)" else "") },
                            supportingContent = { Text(cat.qualities.joinToString(" · ")) },
                        )
                    }
                }
            }
            item(key = "show-hidden") {
                ListItem(
                    selected = false,
                    onClick = actions.toggleShowHidden,
                    headlineContent = { Text(if (state.showHidden) "Leave hidden categories out" else "Show hidden categories") },
                )
            }
        }
    }
}

