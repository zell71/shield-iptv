package io.github.zell71.shieldiptv.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

enum class Destination(val label: String, val icon: String) {
    Home("Home", "⌂"),
    Search("Search", "⌕"),
    Favourites("Favourites", "♥"),
    LiveTv("Live TV", "◉"),
    Series("Series", "▭"),
    Movies("Movies", "▤"),
    Recordings("Recordings", "●"),
    Settings("Settings", "⚙"),
    AddPlaylist("Add playlist", "+"),
}

/** The menu down the left: app name and the time, then one item per screen. */
@Composable
fun SideNav(
    selected: Destination,
    onSelect: (Destination) -> Unit,
    clockOverride: Long? = null,
    modifier: Modifier = Modifier,
) {
    val now by produceState(clockOverride ?: System.currentTimeMillis()) {
        if (clockOverride != null) return@produceState
        while (true) {
            delay(20_000)
            value = System.currentTimeMillis()
        }
    }
    val colors = MaterialTheme.colorScheme
    Column(
        modifier
            .width(240.dp)
            .fillMaxHeight()
            .padding(16.dp)
            .background(colors.surface.copy(alpha = 0.85f), RoundedCornerShape(24.dp))
            .padding(horizontal = 12.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Shield IPTV", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now)), style = MaterialTheme.typography.titleSmall)
        }
        Spacer(Modifier.height(16.dp))
        Destination.entries.forEach { destination ->
            val isSelected = destination == selected
            Surface(
                onClick = { onSelect(destination) },
                modifier = Modifier.fillMaxWidth().height(40.dp),
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(20.dp)),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = if (isSelected) Color.White else Color.Transparent,
                    contentColor = if (isSelected) Color.Black else colors.onSurface.copy(alpha = 0.8f),
                    focusedContainerColor = Color.White,
                    focusedContentColor = Color.Black,
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp).align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
                    Text(destination.icon, style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(26.dp))
                    Text(destination.label, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}
