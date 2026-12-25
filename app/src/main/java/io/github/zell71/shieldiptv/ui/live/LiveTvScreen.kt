package io.github.zell71.shieldiptv.ui.live

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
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
import io.github.zell71.shieldiptv.data.secure.KeyUnreadableException
import io.github.zell71.shieldiptv.data.toInfo
import io.github.zell71.shieldiptv.domain.CategoryGrouping
import io.github.zell71.shieldiptv.domain.Catchup
import io.github.zell71.shieldiptv.domain.CountryGroup
import io.github.zell71.shieldiptv.domain.MergedChannel
import io.github.zell71.shieldiptv.ui.common.LocalClock
import io.github.zell71.shieldiptv.ui.common.VideoSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

const val GUIDE_WINDOW_MS = 2 * 60 * 60 * 1000L

/** Tabs across the guide: the country picker, Favourites, then the chosen country's categories. */
fun guideTabs(
    countries: List<CountryGroup>,
    country: String?,
    favouritesOnly: Boolean,
    showHidden: Boolean = false,
    groups: List<Pair<Long, String>> = emptyList(),
): List<GuideTab> {
    val own = groups.map { (id, name) -> GuideTab("$GROUP_PREFIX$id", name) }
    if (favouritesOnly) return listOf(GuideTab(FAVOURITES_KEY, "Favourites")) + own
    val group = countries.firstOrNull { it.code == country }
    return buildList {
        add(GuideTab(COUNTRY_KEY, "${country ?: "Country"} ▾"))
        add(GuideTab(FAVOURITES_KEY, "Favourites"))
        addAll(own)
        group?.categories?.filter { showHidden || !it.hidden }?.forEach { add(GuideTab(it.key, it.name)) }
    }
}

fun focusedShow(rows: List<GuideRowModel>, rowIndex: Int, programme: GuideProgramme?, now: Long): FocusedShow? {
    val row = rows.getOrNull(rowIndex) ?: rows.firstOrNull() ?: return null
    val p = programme ?: GuideLayout.nowAndNext(row.programmes, now).first
    val note = when {
        p == null -> "Press OK to watch"
        p.start <= now && p.stop > now -> "Press OK to watch"
        p.stop <= now && Catchup.available(row.channel.archiveDays, p.start, p.stop, now) -> "Press OK to watch it from the start"
        p.stop <= now -> "This channel doesn't keep past shows"
        p.start in row.reminderStarts -> "Reminder set. Press OK to cancel it"
        else -> "Press OK for a reminder when it starts"
    }
    return FocusedShow(
        channelName = row.channel.name,
        programme = p,
        minutesLeft = p?.takeIf { it.start <= now && it.stop > now }?.let { ((it.stop - now + 59_999) / 60_000).toInt() },
        note = note,
    )
}

/** "Today", "Yesterday", "Tomorrow" or the date, for the guide's ruler. */
fun guideDayLabel(windowStart: Long, now: Long): String {
    val zone = java.time.ZoneId.systemDefault()
    val day = java.time.Instant.ofEpochMilli(windowStart).atZone(zone).toLocalDate()
    val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return when (day) {
        today -> "TODAY"
        today.minusDays(1) -> "YESTERDAY"
        today.plusDays(1) -> "TOMORROW"
        else -> day.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM")).uppercase()
    }
}

/** The guide moves in 2-hour steps: as far back as the channels keep past shows, and two days ahead. */
const val STEPS_PER_DAY = 12
const val LATEST_STEP = 2 * STEPS_PER_DAY

@Composable
fun LiveTvScreen(
    onFullScreen: () -> Unit,
    favouritesOnly: Boolean = false,
    onReplay: (io.github.zell71.shieldiptv.ui.media.PlayRequest) -> Unit = {},
) {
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

    val source = io.github.zell71.shieldiptv.ui.common.activeSource() ?: sources.first()
    val sourceId = source.id

    val categoryRows by remember(sourceId) { repo.categories(sourceId) }.collectAsState(initial = emptyList())
    val prefRows by remember(sourceId) { repo.categoryPrefs(sourceId) }.collectAsState(initial = emptyList())
    val favouriteRows by remember(sourceId) { repo.favourites(sourceId) }.collectAsState(initial = emptyList())
    val favouriteChannels by remember(sourceId) { repo.favouriteChannels(sourceId) }.collectAsState(initial = emptyList())
    val ui by container.uiPrefs.state.collectAsState()
    val playing by playback.state.collectAsState()
    val reminderRows by remember(sourceId) { repo.reminders(sourceId) }.collectAsState(initial = emptyList())
    val groupRows by remember(sourceId) { repo.groups(sourceId) }.collectAsState(initial = emptyList())
    val memberRows by remember(sourceId) { repo.groupMembers(sourceId) }.collectAsState(initial = emptyList())
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(notice) { if (notice != null) { delay(4_000); notice = null } }
    var step by rememberSaveable { mutableIntStateOf(0) }
    // The channel to put focus back on when you come back from full screen.
    var restoreKey by rememberSaveable { mutableStateOf<String?>(null) }
    // Full screen can end on another channel, and then focus goes to that one.
    var restorePlaying by rememberSaveable { mutableStateOf(false) }
    val goFullScreen = {
        restoreKey = playing?.channel?.key
        restorePlaying = true
        onFullScreen()
    }
    val clock = LocalClock.current
    val askToNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (!allowed) notice = "Reminder set. It shows only while this app is open, because notifications are off."
    }
    val daysBack by remember(sourceId) { repo.guideDaysBack(sourceId) }.collectAsState(initial = 1)
    val earliestStep = -daysBack * STEPS_PER_DAY
    var menuIndex by remember { mutableStateOf<Int?>(null) }
    var naming by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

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
    val tabs = remember(groups, country, favouritesOnly, ui.showHidden, groupRows) {
        guideTabs(groups, country, favouritesOnly, ui.showHidden, groupRows.map { it.id to it.name })
    }

    var chosenKey by rememberSaveable(sourceId, favouritesOnly) { mutableStateOf<String?>(null) }
    val selectedKey = chosenKey?.takeIf { k -> tabs.any { it.key == k } }
        ?: if (favouritesOnly || favouriteRows.isNotEmpty()) FAVOURITES_KEY else tabs.getOrNull(2)?.key
    val selectedCategory = remember(groups, selectedKey) { groups.flatMap { it.categories }.firstOrNull { it.key == selectedKey } }

    val categoryChannels by remember(sourceId, selectedCategory?.key, selectedCategory?.categoryIds) {
        if (selectedCategory == null) flowOf(emptyList()) else repo.mergedChannels(sourceId, selectedCategory.categoryIds)
    }.collectAsState(initial = emptyList())
    val selectedGroupId = selectedKey?.takeIf { it.startsWith(GROUP_PREFIX) }?.removePrefix(GROUP_PREFIX)?.toLongOrNull()
    val groupChannels by remember(selectedGroupId) {
        if (selectedGroupId == null) flowOf(emptyList()) else repo.groupChannels(selectedGroupId)
    }.collectAsState(initial = emptyList())
    val channels: List<MergedChannel> = when {
        selectedKey == FAVOURITES_KEY -> favouriteChannels
        selectedGroupId != null -> groupChannels
        else -> categoryChannels
    }

    val windowStart = GuideLayout.windowStart(now) + step * GUIDE_WINDOW_MS
    val windowEnd = windowStart + GUIDE_WINDOW_MS
    val playingGuideId = playing?.channel?.guideId
    val guideIds = remember(channels, playingGuideId) { (channels.mapNotNull { it.guideId } + listOfNotNull(playingGuideId)).distinct() }
    // Keeps the last shows while the next window loads, so moving through time doesn't blank the
    // guide and lose your place.
    var programmes by remember(sourceId) { mutableStateOf(emptyList<GuideProgramme>()) }
    LaunchedEffect(sourceId, guideIds, windowStart) {
        repo.programmes(sourceId, guideIds, windowStart - 6 * 60 * 60 * 1000L, windowEnd + 6 * 60 * 60 * 1000L)
            .collect { programmes = it }
    }
    val favouriteKeys = remember(favouriteRows) { favouriteRows.map { it.channelKey }.toSet() }
    val reminders = remember(reminderRows) { reminderRows.groupBy({ it.channelKey }, { it.start }).mapValues { it.value.toSet() } }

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

    val playingShows = remember(programmes, playingGuideId) { programmes.filter { it.channelId == playingGuideId } }
    val nowPlaying = playing?.takeIf { it.sourceId == sourceId }?.let { p ->
        val (current, next) = GuideLayout.nowAndNext(playingShows, now)
        NowPlayingModel(
            channelName = p.channel.name,
            programmeTitle = current?.title,
            minutesLeft = current?.let { ((it.stop - now + 59_999) / 60_000).toInt() },
            nextTitle = next?.title,
        )
    }

    val playingKey = playing?.takeIf { it.sourceId == sourceId }?.channel?.key
    val rows = rememberGuideRows(GuideRowInputs(channels, programmes, favouriteKeys, reminders, playingKey))
    // Changed by every arrow press, so they're read only inside the header, never here.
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
        showHidden = ui.showHidden,
        dayLabel = guideDayLabel(windowStart, now),
        movedFromNow = step != 0,
        menu = menuIndex?.let { i -> channels.getOrNull(i) }?.let { c ->
            ChannelMenuState(
                channelName = c.name,
                favourite = c.key in favouriteKeys,
                groups = groupRows.map { g -> Triple(g.id, g.name, memberRows.any { it.groupId == g.id && it.channelKey == c.key }) },
                currentGroup = selectedGroupId?.let { id -> groupRows.firstOrNull { it.id == id }?.let { id to it.name } },
                naming = naming,
                newName = newName,
            )
        },
        notice = notice,
        restoreFocusKey = restoreKey?.let { key -> if (restorePlaying) playing?.channel?.key ?: key else key },
        canGoBack = step > earliestStep,
        canGoForward = step < LATEST_STEP,
    )

    fun playRow(index: Int) {
        val channel = channels.getOrNull(index) ?: return
        // The first press plays it in the live window; pressing the playing channel goes full screen.
        if (playing?.sourceId == sourceId && playing?.channel?.key == channel.key) goFullScreen()
        else playback.play(sourceId, channels, index)
    }

    LiveTvContent(
        state = state,
        actions = LiveTvActions(
            chooseSource = { container.uiPrefs.setActiveSource(it); pickerOpen = false },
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
                val channel = channels.getOrNull(index)
                when {
                    // The logo, or a show that's on now, plays live.
                    p == null || (p.start <= now && p.stop > now) -> playRow(index)
                    channel == null -> Unit
                    // A show that already aired plays from the start, if the channel keeps an archive.
                    p.stop <= now -> scope.launch {
                        val url = try {
                            repo.catchupUrl(sourceId, channel, p, System.currentTimeMillis())
                        } catch (e: KeyUnreadableException) {
                            notice = e.message
                            return@launch
                        }
                        if (url == null) {
                            notice = if (channel.archiveDays > 0) "That show is older than ${channel.name} keeps" else "${channel.name} doesn't keep past shows"
                        } else {
                            restoreKey = channel.key
                            restorePlaying = false
                            onReplay(
                                io.github.zell71.shieldiptv.ui.media.PlayRequest(
                                    sourceId = sourceId, kind = "catchup", id = "${channel.key}@${p.start}", extension = "ts",
                                    title = p.title, posterUrl = channel.logoUrl, catchupUrl = url, subtitle = "${channel.name} · aired ${clock.dayAndTime(p.start)}",
                                )
                            )
                        }
                    }
                    // A later show: set or clear a reminder.
                    else -> scope.launch {
                        val set = repo.toggleReminder(sourceId, channel, p)
                        val reminder = io.github.zell71.shieldiptv.data.db.ReminderEntity(sourceId, channel.key, p.start, p.stop, channel.name, p.title)
                        if (set) container.reminderScheduler.schedule(reminder) else container.reminderScheduler.cancel(reminder)
                        notice = if (set) "I'll remind you before ${p.title} starts" else "Reminder removed"
                        if (set && container.reminderScheduler.shouldAskToNotify()) {
                            // Some TVs have no screen for the question, and then only the banner in the app shows.
                            runCatching { askToNotify.launch(Manifest.permission.POST_NOTIFICATIONS) }
                        }
                    }
                }
            },
            shiftWindow = { delta -> step = (step + delta).coerceIn(earliestStep, LATEST_STEP) },
            backToNow = { step = 0 },
            openMenu = { index -> menuIndex = index; naming = false; newName = "" },
            closeMenu = { menuIndex = null; naming = false },
            menuFavourite = {
                menuIndex?.let { channels.getOrNull(it) }?.let { channel ->
                    val was = channel.key in favouriteKeys
                    scope.launch { repo.toggleFavourite(sourceId, channel, was) }
                    notice = if (was) "Removed from Favourites" else "Added to Favourites"
                }
                menuIndex = null
            },
            menuGroup = { groupId ->
                menuIndex?.let { channels.getOrNull(it) }?.let { channel ->
                    val inGroup = memberRows.any { it.groupId == groupId && it.channelKey == channel.key }
                    scope.launch { repo.setInGroup(sourceId, groupId, channel, !inGroup) }
                    val name = groupRows.firstOrNull { it.id == groupId }?.name ?: "the group"
                    notice = if (inGroup) "Removed from $name" else "Added to $name"
                }
                menuIndex = null
            },
            menuStartNewGroup = { naming = true; newName = "" },
            menuNewName = { newName = it },
            menuSaveNewGroup = {
                val channel = menuIndex?.let { channels.getOrNull(it) }
                val name = newName.trim()
                if (name.isNotEmpty()) {
                    scope.launch {
                        val id = repo.createGroup(sourceId, name, channel)
                        chosenKey = "$GROUP_PREFIX$id"
                    }
                    notice = "Made the $name group"
                }
                menuIndex = null; naming = false
            },
            menuDeleteGroup = { groupId ->
                val name = groupRows.firstOrNull { it.id == groupId }?.name ?: "group"
                scope.launch { repo.deleteGroup(groupId) }
                chosenKey = FAVOURITES_KEY
                notice = "Deleted the $name group"
                menuIndex = null
            },
            toggleFavourite = { index ->
                channels.getOrNull(index)?.let { channel ->
                    scope.launch { repo.toggleFavourite(sourceId, channel, channel.key in favouriteKeys) }
                }
            },
            openFullScreen = { if (playing != null) goFullScreen() },
            focusRestored = { restoreKey = null; restorePlaying = false },
            refreshGuide = { container.appScope.launch { repo.refreshGuide(sourceId, force = true) } },
        ),
        focused = { focusedShow(rows, focusedRow, focusedProgramme, now) },
        preview = { VideoSurface(playback.player, Modifier.fillMaxSize()) },
    )
}

@Composable
private fun Message(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}
