package io.github.zell71.shieldiptv.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Tab
import androidx.tv.material3.TabRow
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.ui.live.LiveTvScreen
import io.github.zell71.shieldiptv.ui.player.PlayerScreen
import io.github.zell71.shieldiptv.ui.sources.SourcesScreen

val AppTabs = listOf("Home", "Live TV", "Movies", "Series", "Sources")

/** Top-level layout: tabs across the top, or the full-screen player. */
@Composable
fun AppShell() {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var fullScreen by remember { mutableStateOf(false) }

    if (fullScreen) {
        PlayerScreen(onBack = { fullScreen = false })
        return
    }

    TabbedFrame(selected, onSelect = { selected = it }) {
        when (selected) {
            0 -> HomeScreen(onFullScreen = { fullScreen = true })
            1 -> LiveTvScreen(onFullScreen = { fullScreen = true })
            4 -> SourcesScreen()
            else -> ComingSoon(AppTabs[selected])
        }
    }
}

@Composable
fun TabbedFrame(selected: Int, onSelect: (Int) -> Unit, content: @Composable () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 48.dp, vertical = 24.dp)) {
            TabRow(selectedTabIndex = selected) {
                AppTabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selected == index,
                        onFocus = { onSelect(index) },
                    ) {
                        Text(
                            text = title,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            content()
        }
    }
}

@Composable
private fun ComingSoon(name: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("$name arrives in a later phase", style = MaterialTheme.typography.headlineSmall)
    }
}
