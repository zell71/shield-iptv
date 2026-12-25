package io.github.zell71.shieldiptv.ui.sources

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.data.update.UpdatePhase
import io.github.zell71.shieldiptv.data.update.UpdateUiState
import io.github.zell71.shieldiptv.ui.common.LocalClock

class UpdateActions(
    val check: () -> Unit = {},
    val download: () -> Unit = {},
    val install: () -> Unit = {},
    val includeTests: (Boolean) -> Unit = {},
)

/** The app's version and updates, at the top of Settings. */
@Composable
fun UpdateCard(state: UpdateUiState, actions: UpdateActions, modifier: Modifier = Modifier) {
    val gold = MaterialTheme.colorScheme.primary
    val clock = LocalClock.current
    Row(
        modifier.fillMaxWidth().background(Color(0xFF1C1D21), RoundedCornerShape(12.dp)).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                when (state.phase) {
                    UpdatePhase.Available -> "Version ${state.newVersion} is ready to install"
                    UpdatePhase.Downloading -> "Downloading version ${state.newVersion}"
                    UpdatePhase.Ready -> "Version ${state.newVersion} is downloaded and checked"
                    UpdatePhase.Checking -> "Looking for updates"
                    UpdatePhase.UpToDate -> "Shield IPTV is up to date"
                    UpdatePhase.Failed -> "The update didn't go through"
                    UpdatePhase.Idle -> "Shield IPTV updates"
                },
                style = MaterialTheme.typography.titleMedium,
                color = if (state.phase == UpdatePhase.Available || state.phase == UpdatePhase.Ready) gold else Color.White,
            )
            Spacer(Modifier.height(2.dp))
            val checked = state.checkedAt?.let { " · Last looked ${clock.dayAndTime(it)}" }.orEmpty()
            Text(
                state.message ?: when (state.phase) {
                    UpdatePhase.Available -> "You have ${state.currentVersion}. Android asks you to confirm before it installs."
                    UpdatePhase.Ready -> "Install opens Android's installer. Your playlists and settings stay."
                    else -> "You have ${state.currentVersion}$checked"
                },
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFB9BBC0),
            )
            if (state.phase == UpdatePhase.Downloading) {
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().height(4.dp).background(Color(0x40FFFFFF), RoundedCornerShape(2.dp))) {
                    Box(Modifier.fillMaxWidth(state.progress).height(4.dp).background(gold, RoundedCornerShape(2.dp)))
                }
            }
        }
        Spacer(Modifier.width(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.phase != UpdatePhase.Checking && state.phase != UpdatePhase.Downloading) {
                OutlinedButton(onClick = { actions.includeTests(!state.includeTests) }) {
                    Text(if (state.includeTests) "Test builds: on" else "Test builds: off")
                }
            }
            when (state.phase) {
                UpdatePhase.Available -> Button(onClick = actions.download) { Text("Download") }
                UpdatePhase.Ready -> Button(onClick = actions.install) { Text("Install") }
                UpdatePhase.Checking, UpdatePhase.Downloading -> Unit
                else -> OutlinedButton(onClick = actions.check) { Text("Check for updates") }
            }
        }
    }
}
