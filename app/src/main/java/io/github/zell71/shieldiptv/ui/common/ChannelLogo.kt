package io.github.zell71.shieldiptv.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter

private val tileColours = listOf(
    Color(0xFF8C3B3B), Color(0xFF2F6E5E), Color(0xFF3B4F8C), Color(0xFF7A5A2E),
    Color(0xFF5B3B7A), Color(0xFF2E6A7A), Color(0xFF7A2E55), Color(0xFF4A6A2E),
)

/** A channel's logo from the playlist, or its name on a coloured tile when there's no logo. */
@Composable
fun ChannelLogo(name: String, logoUrl: String?, modifier: Modifier = Modifier) {
    val colour = tileColours[(name.hashCode() and 0x7fffffff) % tileColours.size]
    Box(modifier.background(colour), contentAlignment = Alignment.Center) {
        // The name shows until the logo has loaded, and stays if it can't.
        var loaded by remember(logoUrl) { mutableStateOf(false) }
        if (!loaded) NameTile(name)
        if (logoUrl != null) {
            AsyncImage(
                model = logoUrl,
                contentDescription = name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(10.dp),
                onState = { loaded = it is AsyncImagePainter.State.Success },
            )
        }
    }
}

@Composable
private fun NameTile(name: String) {
    Box(Modifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.Center) {
        Text(
            name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
    }
}

/**
 * Marks a channel that keeps past shows, so you can tell which ones you can watch from the start
 * or go back to. Shows how many days it keeps when there's room.
 */
@Composable
fun CatchupBadge(days: Int, modifier: Modifier = Modifier, compact: Boolean = false) {
    if (days <= 0) return
    Text(
        if (compact) "↺ ${days}d" else "↺ Replay ${days}d",
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = Color.Black,
        maxLines = 1,
        modifier = modifier
            .background(MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}
