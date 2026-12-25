package io.github.zell71.shieldiptv.ui.shell

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.LocalAppContainer
import io.github.zell71.shieldiptv.data.db.ReminderEntity
import io.github.zell71.shieldiptv.work.ReminderScheduler
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A reminder that's due: shown from two minutes before the show until five minutes in. */
fun dueReminder(reminders: List<ReminderEntity>, dismissed: Set<String>, now: Long): ReminderEntity? =
    reminders.firstOrNull { r ->
        reminderKey(r) !in dismissed && now >= r.start - ReminderScheduler.LEAD_MS && now < r.start + 5 * 60_000L
    }

fun reminderKey(r: ReminderEntity) = "${r.sourceId}|${r.channelKey}|${r.start}"

/** Watches for due reminders anywhere in the app and offers to switch to the channel. */
@Composable
fun ReminderBanner(onWatching: () -> Unit, onShown: (Boolean) -> Unit = {}) {
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val reminders by remember { container.repository.allReminders() }.collectAsState(initial = emptyList())
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(15_000)
            value = System.currentTimeMillis()
        }
    }
    var dismissed by remember { mutableStateOf(emptySet<String>()) }
    val due = dueReminder(reminders, dismissed, now)
    LaunchedEffect(due != null) { onShown(due != null) }
    if (due == null) return
    ReminderCard(
        due, now,
        onWatch = {
            dismissed = dismissed + reminderKey(due)
            scope.launch {
                val channels = container.repository.channelsByKeys(due.sourceId, listOf(due.channelKey))
                if (channels.isNotEmpty()) {
                    container.uiPrefs.setActiveSource(due.sourceId)
                    container.playback.play(due.sourceId, channels, 0)
                    onWatching()
                }
                container.repository.removeReminder(due)
            }
        },
        onDismiss = {
            dismissed = dismissed + reminderKey(due)
            scope.launch { container.repository.removeReminder(due) }
        },
    )
}

@Composable
fun ReminderCard(reminder: ReminderEntity, now: Long, onWatch: () -> Unit, onDismiss: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(reminder.start) { runCatching { focus.requestFocus() } }
    BackHandler(onBack = onDismiss)
    val minutes = ((reminder.start - now + 59_999) / 60_000).toInt()
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.BottomEnd) {
        Column(
            Modifier.width(460.dp).background(Color(0xFF202228), RoundedCornerShape(16.dp)).padding(20.dp),
        ) {
            Text(
                if (minutes > 0) "Starting in $minutes min" else "Starting now",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(reminder.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, color = Color.White)
            Text("On ${reminder.channelName}", style = MaterialTheme.typography.bodyMedium, color = Color(0xDDFFFFFF))
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onWatch, modifier = Modifier.focusRequester(focus)) { Text("Watch") }
                OutlinedButton(onClick = onDismiss) { Text("Dismiss") }
            }
        }
    }
}
