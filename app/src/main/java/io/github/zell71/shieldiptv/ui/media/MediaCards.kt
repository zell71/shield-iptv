package io.github.zell71.shieldiptv.ui.media

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import io.github.zell71.shieldiptv.ui.common.ChannelLogo

/** One movie, series or episode in a row. */
data class MediaCard(
    val key: String,
    val title: String,
    val subtitle: String?,
    val posterUrl: String?,
    val progress: Float? = null,
    /** Its place in a Top 10 row, drawn large on the poster. */
    val rank: Int? = null,
)

/** A picture from the provider or TMDB, or the title on a coloured tile when there's none. */
@Composable
fun MediaPicture(title: String, url: String?, modifier: Modifier = Modifier, crop: Boolean = true) {
    if (url == null) {
        ChannelLogo(title, null, modifier)
        return
    }
    // The tile shows until the picture has loaded, and stays if it can't.
    var loaded by remember(url) { mutableStateOf(false) }
    Box(modifier) {
        if (!loaded) ChannelLogo(title, null, Modifier.fillMaxSize())
        AsyncImage(
            model = url,
            contentDescription = title,
            contentScale = if (crop) ContentScale.Crop else ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
            onState = { loaded = it is AsyncImagePainter.State.Success },
        )
    }
}

@Composable
fun PosterCard(card: MediaCard, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(Modifier.width(120.dp)) {
        Card(onClick = onClick, modifier = modifier.size(120.dp, 180.dp), shape = CardDefaults.shape(RoundedCornerShape(10.dp))) {
            Box(Modifier.fillMaxSize()) {
                MediaPicture(card.title, card.posterUrl, Modifier.fillMaxSize())
                card.progress?.let { p ->
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color(0x66000000))) {
                        Box(Modifier.fillMaxWidth(p).height(4.dp).background(MaterialTheme.colorScheme.primary))
                    }
                }
                card.rank?.let { n ->
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(64.dp)
                        .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))))
                    Text(
                        n.toString(),
                        modifier = Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 2.dp),
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Black,
                        color = Color.White,
                    )
                }
            }
        }
        Text(card.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp))
        card.subtitle?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
        }
    }
}

/** A wide still for an episode, with its progress. */
@Composable
fun StillPicture(title: String, url: String?, progress: Float?, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(8.dp))) {
        MediaPicture(title, url, Modifier.fillMaxSize())
        progress?.let { p ->
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color(0x66000000))) {
                Box(Modifier.fillMaxWidth(p).height(4.dp).background(MaterialTheme.colorScheme.primary))
            }
        }
    }
}
