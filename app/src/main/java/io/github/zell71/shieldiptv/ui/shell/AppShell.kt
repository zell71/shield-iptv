package io.github.zell71.shieldiptv.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import io.github.zell71.shieldiptv.ui.home.HomeScreen
import io.github.zell71.shieldiptv.ui.live.LiveTvScreen
import io.github.zell71.shieldiptv.ui.player.PlayerScreen
import io.github.zell71.shieldiptv.ui.sources.SourcesScreen

/** The whole app: the side menu and the chosen screen, or the full-screen player. */
@Composable
fun AppShell() {
    var selected by rememberSaveable { mutableStateOf(Destination.Home) }
    var fullScreen by remember { mutableStateOf(false) }

    if (fullScreen) {
        PlayerScreen(onBack = { fullScreen = false })
        return
    }

    val prefs = LocalAppContainer.current.uiPrefs
    val ui by prefs.state.collectAsState()
    AppFrame(selected, ui.nav, NavActions(select = { selected = it }, setLayout = prefs::setNav)) {
        when (selected) {
            Destination.Home -> HomeScreen(onFullScreen = { fullScreen = true })
            Destination.LiveTv -> LiveTvScreen(onFullScreen = { fullScreen = true }, favouritesOnly = false)
            Destination.Favourites -> LiveTvScreen(onFullScreen = { fullScreen = true }, favouritesOnly = true)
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
    content: @Composable () -> Unit,
) {
    // The menu sits over the screen's left edge; the screen itself starts after the icon rail.
    Surface(modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().padding(top = 24.dp, end = 32.dp, bottom = 16.dp, start = RailWidth + 8.dp)) {
                content()
            }
            SideNav(selected, layout, actions, clockOverride, navUi)
        }
    }
}

@Composable
private fun ComingSoon(name: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("$name arrives in a later phase", style = MaterialTheme.typography.headlineSmall)
    }
}
