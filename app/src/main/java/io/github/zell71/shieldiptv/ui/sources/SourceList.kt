package io.github.zell71.shieldiptv.ui.sources

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.data.db.SourceEntity
import io.github.zell71.shieldiptv.ui.common.requestWhenReady

class SourceRowActions(
    val toggle: () -> Unit = {},
    val refresh: () -> Unit = {},
    val edit: () -> Unit = {},
    val remove: () -> Unit = {},
)

/** One playlist in Settings. Pressing it shows Refresh, Edit and Remove; Remove asks first. */
@Composable
fun SourceRow(
    source: SourceEntity,
    open: Boolean,
    /** With sync on, removing a playlist here removes it from your other TVs too. */
    syncOn: Boolean,
    actions: SourceRowActions,
    now: Long = System.currentTimeMillis(),
    startConfirming: Boolean = false,
) {
    var confirming by remember(open) { mutableStateOf(startConfirming) }
    var backToRow by remember { mutableStateOf(false) }
    val row = remember { FocusRequester() }
    val cancel = remember { FocusRequester() }
    LaunchedEffect(confirming, backToRow) {
        if (confirming) cancel.requestWhenReady() else if (backToRow) row.requestWhenReady()
        backToRow = false
    }
    Column {
        ListItem(
            selected = open,
            onClick = actions.toggle,
            modifier = Modifier.focusRequester(row),
            headlineContent = { Text(source.name) },
            supportingContent = { Text(summary(source, now)) },
        )
        if (!open) return@Column
        Column(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 12.dp)) {
            if (confirming) {
                Text("Remove ${source.name}?", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Its favourites, groups, reminders and history go too." + if (syncOn) " It will also be removed from your other TVs." else "",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    OutlinedButton(onClick = { confirming = false; backToRow = true }, modifier = Modifier.focusRequester(cancel)) { Text("Cancel") }
                    Button(onClick = actions.remove) { Text("Remove") }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Button(onClick = actions.refresh) { Text("Refresh now") }
                    OutlinedButton(onClick = actions.edit) { Text("Edit") }
                    OutlinedButton(onClick = { confirming = true }) { Text("Remove playlist") }
                }
            }
        }
    }
}

private fun summary(source: SourceEntity, now: Long): String {
    val kind = if (source.type == SourceEntity.TYPE_XTREAM) "Xtream" else "M3U"
    val refreshed = source.lastRefreshedAt?.let {
        "refreshed " + DateUtils.getRelativeTimeSpanString(it, now, DateUtils.MINUTE_IN_MILLIS)
    } ?: "not refreshed yet"
    val error = source.lastError?.let { " · Last refresh failed: $it" } ?: ""
    val vod = if (source.type == SourceEntity.TYPE_XTREAM) " · ${source.movieCount} movies · ${source.seriesCount} series" else ""
    val vodError = source.mediaError?.let { " · Movies and series: $it" } ?: ""
    return "$kind · ${source.channelCount} channels$vod · $refreshed$error$vodError"
}
