package io.github.zell71.shieldiptv.ui.shell

import io.github.zell71.shieldiptv.ui.search.SearchScreen
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.LocalAppContainer
import io.github.zell71.shieldiptv.domain.NavLayout
import io.github.zell71.shieldiptv.data.db.KIND_MOVIE
import io.github.zell71.shieldiptv.data.db.KIND_SERIES
import io.github.zell71.shieldiptv.ui.home.HomeScreen
import io.github.zell71.shieldiptv.ui.media.MediaBrowseScreen
import io.github.zell71.shieldiptv.ui.media.MediaDetailScreen
import io.github.zell71.shieldiptv.ui.media.MediaGridRef
import io.github.zell71.shieldiptv.ui.media.MediaGridScreen
import io.github.zell71.shieldiptv.ui.media.MediaRef
import io.github.zell71.shieldiptv.ui.media.PlayRequest
import io.github.zell71.shieldiptv.ui.media.VodPlayerScreen
import io.github.zell71.shieldiptv.ui.live.LiveTvScreen
import io.github.zell71.shieldiptv.ui.player.PlayerScreen
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import io.github.zell71.shieldiptv.ui.common.requestWhenReady
import io.github.zell71.shieldiptv.ui.sources.SourcesScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** The whole app: the side menu and the chosen screen, or the full-screen player. */
@Composable
fun AppShell(onQuit: () -> Unit) {
    var selected by rememberSaveable { mutableStateOf(Destination.Home) }
    var fullScreen by rememberSaveable { mutableStateOf(false) }
    var detail by remember { mutableStateOf<MediaRef?>(null) }
    var grid by remember { mutableStateOf<MediaGridRef?>(null) }
    // Not saved with the screen's state, because a replay's address holds the login.
    var vod by remember { mutableStateOf<PlayRequest?>(null) }
    // Whether you're back from something you opened, so the list puts focus on that card again.
    var cameBack by remember { mutableStateOf(false) }
    var bannerOpen by remember { mutableStateOf(false) }
    var launching by remember { mutableStateOf(true) }
    var anythingFocused by remember { mutableStateOf(false) }

    val container = LocalAppContainer.current
    // Keeps the guide's category, scroll and day while the player is full screen, so Back returns
    // you to the same place.
    val saved = rememberSaveableStateHolder()
    Box(Modifier.fillMaxSize().onFocusChanged { anythingFocused = it.hasFocus }) {
        val request = vod
        when {
            request != null -> VodPlayerScreen(request, onBack = {
                vod = null
                cameBack = true
                // After a replay, go back to the live channel you were on.
                if (request.isCatchup) container.playback.resumeLast()
            }, bannerOpen = bannerOpen)
            fullScreen -> PlayerScreen(onBack = { fullScreen = false; cameBack = true }, bannerOpen = bannerOpen)
            else -> saved.SaveableStateProvider("main") {
                MainFrame(
                    selected, { selected = it }, detail, { detail = it }, grid, { grid = it },
                    onVod = { vod = it }, onFullScreen = { fullScreen = true },
                    cameBack = cameBack, setCameBack = { cameBack = it },
                    // Only on the first screen after opening the app, and only if you haven't moved yet.
                    startFocus = launching, hasFocus = { anythingFocused }, onStarted = { launching = false },
                    onQuit = onQuit,
                )
            }
        }
        ReminderBanner(onWatching = { vod = null; fullScreen = true }, onShown = { bannerOpen = it })
    }
}

@Composable
private fun MainFrame(
    selected: Destination,
    setSelected: (Destination) -> Unit,
    detail: MediaRef?,
    setDetail: (MediaRef?) -> Unit,
    grid: MediaGridRef?,
    setGrid: (MediaGridRef?) -> Unit,
    onVod: (PlayRequest) -> Unit,
    onFullScreen: () -> Unit,
    cameBack: Boolean,
    setCameBack: (Boolean) -> Unit,
    startFocus: Boolean,
    hasFocus: () -> Boolean,
    onStarted: () -> Unit,
    onQuit: () -> Unit,
) {
    // Each screen keeps its own scroll, tab and typed words while another one covers it.
    val screens = rememberSaveableStateHolder()
    fun openDetail(ref: MediaRef?) {
        screens.removeState(DETAIL)
        setDetail(ref)
    }
    fun openGrid(ref: MediaGridRef?) {
        screens.removeState(GRID)
        setGrid(ref)
    }
    fun fromMenu() {
        setCameBack(false)
        openDetail(null)
        openGrid(null)
    }
    val menuFocus = remember { FocusRequester() }
    val heroFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (!startFocus) return@LaunchedEffect
        onStarted()
        // Watch live appears once the saved channels have loaded. Without it, start on Home in the menu.
        withTimeoutOrNull(1_500) {
            while (!hasFocus()) {
                runCatching { heroFocus.requestFocus() }
                delay(50)
            }
        }
        if (!hasFocus()) menuFocus.requestWhenReady()
    }
    val prefs = LocalAppContainer.current.uiPrefs
    val ui by prefs.state.collectAsState()
    val sources by LocalAppContainer.current.repository.sources.collectAsState(initial = emptyList())
    val playlists = sources.map { PlaylistChoice(it.id, it.name, it.type) }
    AppFrame(
        selected, ui.nav,
        NavActions(select = { setSelected(it); fromMenu() }, setLayout = prefs::setNav,
            choosePlaylist = { prefs.setActiveSource(it); fromMenu() }, quit = onQuit),
        playlists = playlists,
        activePlaylist = ui.activeSourceId,
        startFocus = menuFocus,
    ) {
        val open = detail
        val all = grid
        if (open != null) {
            BackHandler { openDetail(null); setCameBack(true) }
            screens.SaveableStateProvider(DETAIL) { MediaDetailScreen(open, onPlay = { onVod(it) }) }
        } else if (all != null) {
            BackHandler { openGrid(null); setCameBack(true) }
            screens.SaveableStateProvider(GRID) { MediaGridScreen(all, onOpen = { openDetail(it) }, cameBack = cameBack) }
        } else screens.SaveableStateProvider(selected.name) { when (selected) {
            Destination.Movies -> MediaBrowseScreen(KIND_MOVIE, onOpen = { openDetail(it) }, onPlay = { onVod(it) },
                onSeeAll = { setCameBack(false); openGrid(it) }, cameBack = cameBack)
            Destination.Series -> MediaBrowseScreen(KIND_SERIES, onOpen = { openDetail(it) }, onPlay = { onVod(it) },
                onSeeAll = { setCameBack(false); openGrid(it) }, cameBack = cameBack)
            Destination.Home -> HomeScreen(onFullScreen = { onFullScreen() }, heroFocus = heroFocus, cameBack = cameBack)
            Destination.LiveTv -> LiveTvScreen(onFullScreen = { onFullScreen() }, favouritesOnly = false, onReplay = { onVod(it) })
            Destination.Favourites -> LiveTvScreen(onFullScreen = { onFullScreen() }, favouritesOnly = true, onReplay = { onVod(it) })
            Destination.Search -> SearchScreen(onOpen = { openDetail(it) }, onFullScreen = { onFullScreen() }, cameBack = cameBack)
            Destination.Settings -> SourcesScreen(startAdding = false)
            Destination.AddPlaylist -> SourcesScreen(startAdding = true)
            else -> ComingSoon(selected.label)
        } }
    }
}

private const val DETAIL = "detail"
private const val GRID = "grid"

@Composable
fun AppFrame(
    selected: Destination,
    layout: NavLayout = NavLayout.Default,
    actions: NavActions = NavActions(),
    clockOverride: Long? = null,
    navUi: NavUi? = null,
    playlists: List<PlaylistChoice> = emptyList(),
    activePlaylist: Long? = null,
    startFocus: FocusRequester = remember { FocusRequester() },
    content: @Composable () -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize()) {
        SideNav(selected, layout, actions, clockOverride, navUi, playlists, activePlaylist, startFocus, content)
    }
}

@Composable
private fun ComingSoon(name: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("$name arrives in a later phase", style = MaterialTheme.typography.headlineSmall)
    }
}
