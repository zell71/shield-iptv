package io.github.zell71.shieldiptv.ui.live

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.data.guide.GuideLayout
import io.github.zell71.shieldiptv.data.guide.GuideProgramme
import io.github.zell71.shieldiptv.domain.MergedChannel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class GuideRowModel(
    val channel: MergedChannel,
    val programmes: List<GuideProgramme>,
    val favourite: Boolean,
    val playing: Boolean,
)

data class NowPlayingModel(
    val channelName: String,
    val programmeTitle: String?,
    val minutesLeft: Int?,
    val nextTitle: String?,
)

private const val NAME_WIDTH = 180

/**
 * The guide for one category: the live preview at the top, a time ruler, then a row per channel
 * with its programmes laid across the next two hours and a line at the current time.
 */
@Composable
fun GuidePanel(
    title: String,
    rows: List<GuideRowModel>,
    windowStart: Long,
    windowEnd: Long,
    now: Long,
    nowPlaying: NowPlayingModel?,
    preview: @Composable () -> Unit,
    onRowClick: (Int) -> Unit,
    onRowLongClick: (Int) -> Unit,
    onPreviewClick: () -> Unit,
    onRefreshGuide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                onClick = onPreviewClick,
                modifier = Modifier.width(256.dp).height(144.dp),
                shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
            ) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                    if (nowPlaying != null) {
                        preview()
                    } else {
                        Text(
                            "Pick a channel to watch it here",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.align(Alignment.Center).padding(12.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                if (nowPlaying != null) {
                    Text("Now playing", style = MaterialTheme.typography.labelMedium)
                    Text(nowPlaying.channelName, style = MaterialTheme.typography.titleLarge, maxLines = 1)
                    nowPlaying.programmeTitle?.let { t ->
                        val left = nowPlaying.minutesLeft?.let { " · $it min left" } ?: ""
                        Text(t + left, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    }
                    nowPlaying.nextTitle?.let { Text("Next: $it", style = MaterialTheme.typography.bodySmall, maxLines = 1) }
                    Text(
                        "Select the window, or the same channel again, for full screen",
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    Text("Hold OK on a channel to add it to Favourites", style = MaterialTheme.typography.bodySmall)
                }
            }
            OutlinedButton(onClick = onRefreshGuide) { Text("Refresh guide") }
        }
        Spacer(Modifier.height(12.dp))
        TimeRuler(windowStart, windowEnd, now)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            itemsIndexed(rows, key = { _, r -> r.channel.key }) { index, row ->
                GuideRow(row, windowStart, windowEnd, now, onClick = { onRowClick(index) }, onLongClick = { onRowLongClick(index) })
            }
        }
    }
}

@Composable
private fun TimeRuler(from: Long, to: Long, now: Long) {
    val format = SimpleDateFormat("h:mm a", Locale.getDefault())
    Row(Modifier.fillMaxWidth().height(28.dp)) {
        Spacer(Modifier.width(NAME_WIDTH.dp))
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = maxWidth
            var t = from
            while (t < to) {
                Text(
                    format.format(Date(t)),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.offset(x = width * GuideLayout.fraction(t, from, to) + 6.dp),
                )
                t += 30 * 60 * 1000L
            }
            Box(
                Modifier
                    .offset(x = width * GuideLayout.fraction(now, from, to))
                    .width(2.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
    }
}

@Composable
private fun GuideRow(
    row: GuideRowModel,
    from: Long,
    to: Long,
    now: Long,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = Modifier.fillMaxWidth().height(60.dp),
        shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(NAME_WIDTH.dp).padding(horizontal = 12.dp)) {
                Text(
                    (if (row.favourite) "★ " else "") + row.channel.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (row.playing) Text("Playing", style = MaterialTheme.typography.labelSmall, color = colors.primary)
            }
            BoxWithConstraints(Modifier.fillMaxSize().padding(vertical = 4.dp)) {
                val width = maxWidth
                val blocks = GuideLayout.blocks(row.programmes, from, to, now)
                if (blocks.isEmpty()) {
                    Text(
                        "No guide information",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp),
                    )
                }
                blocks.forEach { block ->
                    Box(
                        Modifier
                            .offset(x = width * block.startFraction)
                            .width(width * (block.endFraction - block.startFraction))
                            .fillMaxHeight()
                            .padding(horizontal = 2.dp)
                            .background(
                                if (block.isNow) colors.primary.copy(alpha = 0.28f) else colors.onSurface.copy(alpha = 0.08f),
                                RoundedCornerShape(6.dp),
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Column {
                            Text(block.programme.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            block.minutesLeft?.let {
                                Text("$it min left", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                    }
                }
                Box(
                    Modifier
                        .offset(x = width * GuideLayout.fraction(now, from, to))
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(colors.primary)
                )
            }
        }
    }
}
