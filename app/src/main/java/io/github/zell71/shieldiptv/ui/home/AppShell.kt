package io.github.zell71.shieldiptv.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Tab
import androidx.tv.material3.TabRow
import androidx.tv.material3.Text

private val Tabs = listOf("Home", "Live TV", "Movies", "Series")

/** Top-level layout: tabs across the top, the selected screen below. Placeholder content for phase 1. */
@Composable
fun AppShell() {
    var selected by remember { mutableIntStateOf(0) }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 48.dp, vertical = 24.dp)) {
            TabRow(selectedTabIndex = selected) {
                Tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selected == index,
                        onFocus = { selected = index },
                    ) {
                        Text(
                            text = title,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            when (selected) {
                0 -> HomePlaceholder()
                else -> ComingSoon(Tabs[selected])
            }
        }
    }
}

@Composable
private fun HomePlaceholder() {
    val rows = listOf("Continue watching", "Favourite channels", "Most watched", "Trending movies")
    LazyColumn(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        items(rows) { row -> PlaceholderRow(row) }
    }
}

@Composable
private fun PlaceholderRow(title: String) {
    Column {
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            items((1..8).toList()) { n ->
                Card(onClick = {}, modifier = Modifier.size(width = 220.dp, height = 124.dp)) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Item $n")
                    }
                }
            }
        }
    }
}

@Composable
private fun ComingSoon(name: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("$name arrives in a later phase", style = MaterialTheme.typography.headlineSmall)
    }
}
