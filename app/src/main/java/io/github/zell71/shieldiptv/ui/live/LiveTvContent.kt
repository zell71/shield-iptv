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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.focusRequester
import io.github.zell71.shieldiptv.ui.common.FocusPanel
import io.github.zell71.shieldiptv.ui.common.FormField
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Button
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import io.github.zell71.shieldiptv.ui.common.SideTabs
import io.github.zell71.shieldiptv.ui.common.ignoreHeldOk
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.data.guide.GuideProgramme
import io.github.zell71.shieldiptv.domain.CountryGroup

const val FAVOURITES_KEY = "*favourites"
const val COUNTRY_KEY = "*country"
const val GROUP_PREFIX = "group:"

/** The menu you get by holding OK on a channel: favourites and your own groups. */
data class ChannelMenuState(
    val channelName: String,
    val favourite: Boolean,
    val groups: List<Triple<Long, String, Boolean>>,
    /** The group tab you're on, which can be deleted from here. */
    val currentGroup: Pair<Long, String>? = null,
    val naming: Boolean = false,
    val newName: String = "",
)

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
    val showHidden: Boolean = false,
    /** Earlier or later in the guide: the label for the day shown, and whether you've moved off now. */
    val dayLabel: String = "TODAY",
    val movedFromNow: Boolean = false,
    val menu: ChannelMenuState? = null,
    /** A short message after an action, such as "Reminder set". */
    val notice: String? = null,
    /** Screenshots only: draw this tab as if it had focus. */
    val previewFocusedTab: Int? = null,
    /** After full screen: the channel to put focus back on. */
    val restoreFocusKey: String? = null,
    /** Whether the guide can go further back than it shows. */
    val canGoBack: Boolean = true,
    val canGoForward: Boolean = true,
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
    val shiftWindow: (Int) -> Unit = {},
    val backToNow: () -> Unit = {},
    val openMenu: (Int) -> Unit = {},
    val closeMenu: () -> Unit = {},
    val menuFavourite: () -> Unit = {},
    val menuGroup: (Long) -> Unit = {},
    val menuStartNewGroup: () -> Unit = {},
    val menuNewName: (String) -> Unit = {},
    val menuSaveNewGroup: () -> Unit = {},
    val menuDeleteGroup: (Long) -> Unit = {},
    val focusRestored: () -> Unit = {},
)

/**
 * The guide, laid out like Plex: the focused show and the live window across the top, category tabs
 * (Favourites first, then the chosen country's categories), then a row per channel.
 */
@Composable
fun LiveTvContent(
    state: LiveTvState,
    actions: LiveTvActions,
    /** The show the guide is pointing at. Only the header reads it, so moving redraws nothing else. */
    focused: () -> FocusedShow? = { null },
    preview: @Composable () -> Unit,
) {
    val selectedIndex = state.tabs.indexOfFirst { it.key == state.selectedKey }.coerceAtLeast(0)
    // The tab that focus moves to when what had it is gone.
    var focusTab by remember { mutableStateOf<Int?>(null) }
    val pickerWasOpen = remember { mutableStateOf(state.countryPickerOpen) }
    LaunchedEffect(state.countryPickerOpen) {
        if (pickerWasOpen.value && !state.countryPickerOpen) focusTab = state.tabs.indexOfFirst { it.key == COUNTRY_KEY }.coerceAtLeast(0)
        pickerWasOpen.value = state.countryPickerOpen
    }
    // When the last channel leaves a list, such as Favourites, its rows go and take focus with them.
    val grid = remember { GridFocus() }
    val emptied = remember(state.rows.isEmpty()) { state.rows.isEmpty() && (grid.inside || grid.menuKey != null) }
    LaunchedEffect(emptied, state.menu == null) {
        if (emptied && state.menu == null) {
            grid.menuKey = null
            focusTab = selectedIndex
        }
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            GuideHeader(focused, state.nowPlaying, preview, actions.openFullScreen)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxSize()) {
                // Categories run down the left, like a TV guide, with the channels beside them.
                SideTabs(
                    labels = state.tabs.map { it.label },
                    selectedIndex = selectedIndex,
                    onClick = { i ->
                        val tab = state.tabs[i]
                        if (tab.key == COUNTRY_KEY) actions.openCountryPicker() else actions.selectTab(tab.key)
                    },
                    previewFocusedIndex = state.previewFocusedTab,
                    moveFocusTo = focusTab,
                    onFocusMoved = { focusTab = null },
                    modifier = Modifier.width(220.dp).fillMaxHeight(),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.fillMaxSize()) {
                    TimeControls(state, actions)
                    Spacer(Modifier.height(8.dp))
                    if (state.rows.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                when {
                                    state.selectedKey == FAVOURITES_KEY -> "Hold OK on a channel's logo, then pick Add to Favourites."
                                    state.selectedKey?.startsWith(GROUP_PREFIX) == true -> "Hold OK on a channel's logo to add it to this group."
                                    else -> "Pick a category on the left."
                                },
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
                            onChannelLongClick = actions.openMenu,
                            dayLabel = state.dayLabel,
                            restoreFocusKey = state.restoreFocusKey,
                            onFocusRestored = actions.focusRestored,
                            onGoBack = if (state.canGoBack) ({ actions.shiftWindow(-1) }) else null,
                            onGoForward = if (state.canGoForward) ({ actions.shiftWindow(1) }) else null,
                            menuOpen = state.menu != null,
                            focus = grid,
                        )
                    }
                }
            }
        }
        state.notice?.let {
            Text(
                it,
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp)
                    .background(Color(0xE0202228), RoundedCornerShape(10.dp)).padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }
        // Back from earlier or later in the guide returns to now first, then leaves as usual.
        BackHandler(enabled = state.movedFromNow && state.menu == null && !state.countryPickerOpen, onBack = actions.backToNow)
        state.menu?.let { menu ->
            ChannelMenu(menu, actions, Modifier.align(Alignment.Center))
        }
        if (state.countryPickerOpen) {
            CountryPicker(state, actions, Modifier.align(Alignment.CenterStart))
        }
    }
}

/** Countries from the category names (UK, US and so on), pinned ones first. Hold OK to pin. */
@Composable
private fun CountryPicker(state: LiveTvState, actions: LiveTvActions, modifier: Modifier) {
    val sources = if (state.sources.size > 1) state.sources else emptyList()
    val chosen = state.countries.indexOfFirst { it.code == state.country }.coerceAtLeast(0)
    // Opens with the chosen country in view, a couple of rows down so you can see there's more above.
    val listState = rememberLazyListState((sources.size + chosen - 2).coerceAtLeast(0))
    FocusPanel(
        onBack = actions.closeCountryPicker,
        modifier = modifier.width(360.dp).fillMaxHeight().background(Color(0xFF1A1B1F), RoundedCornerShape(16.dp)).ignoreHeldOk().padding(16.dp),
    ) { start ->
        Text("Countries", style = MaterialTheme.typography.titleLarge)
        Text("Hold OK on a country to pin it to the top", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        LazyColumn(state = listState) {
            sources.forEach { (id, name) ->
                item(key = "source-$id") {
                    ListItem(selected = id == state.sourceId, onClick = { actions.chooseSource(id) }, headlineContent = { Text(name) }, overlineContent = { Text("Source") })
                }
            }
            state.countries.forEachIndexed { i, group ->
                item(key = "country-${group.code}") {
                    ListItem(
                        modifier = if (i == chosen) Modifier.focusRequester(start) else Modifier,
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
                    modifier = if (state.countries.isEmpty()) Modifier.focusRequester(start) else Modifier,
                    selected = false,
                    onClick = actions.toggleShowHidden,
                    headlineContent = { Text(if (state.showHidden) "Leave hidden categories out" else "Show hidden categories") },
                )
            }
        }
    }
}


/** Move the guide earlier for catch-up, or later to plan ahead. */
@Composable
private fun TimeControls(state: LiveTvState, actions: LiveTvActions) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CompactButton("‹ Day") { actions.shiftWindow(-12) }
        CompactButton("‹ 2h") { actions.shiftWindow(-1) }
        CompactButton("Now", highlighted = !state.movedFromNow) { actions.backToNow() }
        CompactButton("2h ›") { actions.shiftWindow(1) }
        CompactButton("Day ›") { actions.shiftWindow(12) }
        Spacer(Modifier.width(8.dp))
        Text(
            if (state.movedFromNow) "Shows marked Replay can be watched from the start. Back returns to now." else "Hold Left or Right at either end of a row to move through time",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
        )
    }
}

@Composable
private fun CompactButton(label: String, highlighted: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (highlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp))
    }
}

/** Hold OK on a channel: add it to Favourites or to one of your own groups, or start a new group. */
@Composable
private fun ChannelMenu(menu: ChannelMenuState, actions: LiveTvActions, modifier: Modifier) {
    FocusPanel(
        onBack = actions.closeMenu,
        modifier = modifier.width(440.dp).background(Color(0xFF1A1B1F), RoundedCornerShape(16.dp)).ignoreHeldOk().padding(18.dp),
        page = menu.naming,
    ) { start ->
        Text(menu.channelName, style = MaterialTheme.typography.titleLarge, maxLines = 1)
        Spacer(Modifier.height(8.dp))
        if (menu.naming) {
            FormField(label = "New group name", value = menu.newName, onValueChange = actions.menuNewName, focus = start)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = actions.menuSaveNewGroup, enabled = menu.newName.isNotBlank()) { Text("Make group") }
                OutlinedButton(onClick = actions.closeMenu) { Text("Cancel") }
            }
            return@FocusPanel
        }
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            item(key = "fav") {
                ListItem(
                    modifier = Modifier.focusRequester(start),
                    selected = false,
                    onClick = actions.menuFavourite,
                    headlineContent = { Text(if (menu.favourite) "Remove from Favourites" else "Add to Favourites") },
                )
            }
            menu.groups.forEach { (id, name, inGroup) ->
                item(key = "group-$id") {
                    ListItem(
                        selected = false,
                        onClick = { actions.menuGroup(id) },
                        headlineContent = { Text(if (inGroup) "Remove from $name" else "Add to $name") },
                        trailingContent = { if (inGroup) Text("✓") },
                    )
                }
            }
            item(key = "new") {
                ListItem(selected = false, onClick = actions.menuStartNewGroup, headlineContent = { Text("New group…") })
            }
            menu.currentGroup?.let { (id, name) ->
                item(key = "delete") {
                    ListItem(selected = false, onClick = { actions.menuDeleteGroup(id) }, headlineContent = { Text("Delete the $name group") })
                }
            }
            item(key = "close") {
                ListItem(selected = false, onClick = actions.closeMenu, headlineContent = { Text("Cancel") })
            }
        }
    }
}
