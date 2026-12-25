package io.github.zell71.shieldiptv.ui.media

import io.github.zell71.shieldiptv.ui.common.PillTabs
import io.github.zell71.shieldiptv.ui.common.requestWhenReady

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text

data class EpisodeRow(
    val id: String,
    val label: String,
    val title: String,
    val plot: String?,
    val length: String?,
    val imageUrl: String?,
    val progress: Float?,
)

data class MediaDetailState(
    val title: String,
    val meta: String,
    val plot: String?,
    val credits: String?,
    val posterUrl: String?,
    val backdropUrl: String?,
    /** "Resume from 42:10" or "Resume S2 E4", when there's somewhere to resume. */
    val resumeLabel: String?,
    val playLabel: String,
    val seasons: List<String> = emptyList(),
    val selectedSeason: Int = 0,
    val episodes: List<EpisodeRow> = emptyList(),
    val loading: Boolean = false,
    val credit: String? = null,
)

class MediaDetailActions(
    val play: () -> Unit = {},
    val resume: () -> Unit = {},
    val selectSeason: (Int) -> Unit = {},
    val playEpisode: (String) -> Unit = {},
)

/** A movie or a series: backdrop, details and Play or Resume, and for a series its seasons and episodes. */
@Composable
fun MediaDetailContent(state: MediaDetailState, actions: MediaDetailActions) {
    val start = remember { FocusRequester() }
    LaunchedEffect(Unit) { start.requestWhenReady() }
    Box(Modifier.fillMaxSize()) {
        state.backdropUrl?.let { url ->
            MediaPicture(state.title, url, Modifier.fillMaxWidth().height(360.dp).clip(RoundedCornerShape(16.dp)))
            Box(
                Modifier.fillMaxWidth().height(360.dp).clip(RoundedCornerShape(16.dp)).background(
                    Brush.horizontalGradient(listOf(Color(0xF0101114), Color(0xB0101114), Color(0x30101114)))
                )
            )
        }
        Column(Modifier.fillMaxSize()) {
            val compact = state.seasons.isNotEmpty()
            Row(Modifier.padding(horizontal = 28.dp, vertical = if (compact) 12.dp else 28.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                MediaPicture(state.title, state.posterUrl,
                    Modifier.size(if (compact) 120.dp else 180.dp, if (compact) 180.dp else 270.dp).clip(RoundedCornerShape(12.dp)))
                Column(Modifier.weight(1f)) {
                    Text(state.title, style = if (state.seasons.isNotEmpty()) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, maxLines = 2,
                        overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    Text(state.meta, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(12.dp))
                    Text(state.plot ?: if (state.loading) "Loading details..." else "No description from your provider.",
                        style = MaterialTheme.typography.bodyLarge, maxLines = if (state.seasons.isNotEmpty()) 2 else 4, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(820.dp))
                    state.credits?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f), modifier = Modifier.width(820.dp))
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        // One button for both, so it keeps focus when the saved place loads a moment later.
                        Button(
                            onClick = if (state.resumeLabel != null) actions.resume else actions.play,
                            modifier = Modifier.focusRequester(start),
                        ) { Text("▶  ${state.resumeLabel ?: state.playLabel}") }
                        if (state.resumeLabel != null) OutlinedButton(onClick = actions.play) { Text(state.playLabel) }
                    }
                    state.credit?.let {
                        Spacer(Modifier.height(10.dp))
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                    }
                }
            }
            if (state.seasons.isNotEmpty()) {
                PillTabs(
                    labels = state.seasons,
                    selectedIndex = state.selectedSeason,
                    onClick = actions.selectSeason,
                    onFocus = actions.selectSeason,
                    modifier = Modifier.padding(horizontal = 28.dp),
                )
                LazyColumn(contentPadding = PaddingValues(horizontal = 28.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(state.episodes, key = { it.id }) { e ->
                        ListItem(
                            selected = false,
                            onClick = { actions.playEpisode(e.id) },
                            leadingContent = { StillPicture(e.title, e.imageUrl, e.progress, Modifier.size(128.dp, 72.dp)) },
                            overlineContent = { Text(listOfNotNull(e.label, e.length).joinToString(" · ")) },
                            headlineContent = { Text(e.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = e.plot?.let { p -> { Text(p, maxLines = 2, overflow = TextOverflow.Ellipsis) } },
                        )
                    }
                }
            }
        }
    }
}
