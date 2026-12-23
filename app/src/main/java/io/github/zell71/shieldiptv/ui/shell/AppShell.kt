package io.github.zell71.shieldiptv.ui.shell

import io.github.zell71.shieldiptv.ui.search.SearchScreen
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
import io.github.zell71.shieldiptv.ui.sources.SourcesScreen

/** The whole app: the side menu and the chosen screen, or the full-screen player. */
@Composable
fun AppShell() {
    var selected by rememberSaveable { mutableStateOf(Destination.Home) }
    var fullScreen by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<MediaRef?>(null) }
    var grid by remember { mutableStateOf<MediaGridRef?>(null) }
    var vod by remember { mutableStateOf<PlayRequest?>(null) }

    vod?.let { request ->
        VodPlayerScreen(request, onBack = { vod = null })
        return
    }
    if (fullScreen) {
        PlayerScreen(onBack = { fullScreen = false })
        return
    }

    val prefs = LocalAppContainer.current.uiPrefs
    val ui by prefs.state.collectAsState()
    val sources by LocalAppContainer.current.repository.sources.collectAsState(initial = emptyList())
    val playlists = sources.map { PlaylistChoice(it.id, it.name, it.type) }
    AppFrame(
        selected, ui.nav,
        NavActions(select = { selected = it; detail = null; grid = null }, setLayout = prefs::setNav,
            choosePlaylist = { prefs.setActiveSource(it); detail = null; grid = null }),
        playlists = playlists,
        activePlaylist = ui.activeSourceId,
    ) {
        val open = detail
        if (open != null) {
            BackHandler { detail = null }
            MediaDetailScreen(open, onPlay = { vod = it })
            return@AppFrame
        }
        val all = grid
        if (all != null) {
            BackHandler { grid = null }
            MediaGridScreen(all, onOpen = { detail = it })
            return@AppFrame
        }
        when (selected) {
            Destination.Movies -> MediaBrowseScreen(KIND_MOVIE, onOpen = { detail = it }, onPlay = { vod = it }, onSeeAll = { grid = it })
            Destination.Series -> MediaBrowseScreen(KIND_SERIES, onOpen = { detail = it }, onPlay = { vod = it }, onSeeAll = { grid = it })
            Destination.Home -> HomeScreen(onFullScreen = { fullScreen = true })
            Destination.LiveTv -> LiveTvScreen(onFullScreen = { fullScreen = true }, favouritesOnly = false)
            Destination.Favourites -> LiveTvScreen(onFullScreen = { fullScreen = true }, favouritesOnly = true)
            Destination.Search -> SearchScreen(onOpen = { detail = it }, onFullScreen = { fullScreen = true })
            Destination.Settings -> SourcesScreen(startAdding = false)
            Destination.AddPlaylist -> SourcesScreen(startAdding = true)
            else -> ComingSoon(selected.label)
        }
    }
}

@Composable
fun AppFrame(
    selected: Destination,
    layout: NavLayout = NavLayout.Default,
    actions: NavActions = NavActions(),
    clockOverride: Long? = null,
    navUi: NavUi? = null,
    playlists: List<PlaylistChoice> = emptyList(),
    activePlaylist: Long? = null,
    content: @Composable () -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize()) {
        SideNav(selected, layout, actions, clockOverride, navUi, playlists, activePlaylist, content)
    }
}

@Composable
private fun ComingSoon(name: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("$name arrives in a later phase", style = MaterialTheme.typography.headlineSmall)
    }
}
