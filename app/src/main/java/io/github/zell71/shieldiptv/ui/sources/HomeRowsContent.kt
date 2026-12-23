package io.github.zell71.shieldiptv.ui.sources

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.domain.NavLayout
import io.github.zell71.shieldiptv.ui.home.HomeRows

/** Settings > Home rows: show or hide each row, and move it up or down. */
@Composable
fun HomeRowsContent(layout: NavLayout, onChange: (NavLayout) -> Unit, onDone: () -> Unit, refreshNote: String? = null) {
    val shown = layout.pinned(HomeRows.keys)
    val hidden = layout.more(HomeRows.keys)
    Column(Modifier.fillMaxWidth()) {
        Text("Home rows", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Pick which rows Home shows, and their order.", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(16.dp))
        shown.forEachIndexed { i, key ->
            RowLine(HomeRows.label(key), "Shown") {
                OutlinedButton(onClick = { onChange(layout.move(key, -1, HomeRows.keys)) }, enabled = i > 0) { Text("Up") }
                OutlinedButton(onClick = { onChange(layout.move(key, 1, HomeRows.keys)) }, enabled = i < shown.lastIndex) { Text("Down") }
                OutlinedButton(onClick = { onChange(layout.unpin(key, emptySet())) }, enabled = shown.size > 1) { Text("Hide") }
            }
        }
        hidden.forEach { key ->
            RowLine(HomeRows.label(key), "Hidden") {
                OutlinedButton(onClick = { onChange(layout.pin(key)) }) { Text("Show") }
            }
        }
        Spacer(Modifier.height(16.dp))
        refreshNote?.let {
            Text(it, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
        }
        Button(onClick = onDone) { Text("Done") }
    }
}

@Composable
private fun RowLine(label: String, state: String, buttons: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(280.dp))
        Text(state, style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(100.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { buttons() }
    }
}
