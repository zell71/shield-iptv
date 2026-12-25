package io.github.zell71.shieldiptv.ui.sources

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.data.EditableSource
import io.github.zell71.shieldiptv.data.media.KeyCheck
import io.github.zell71.shieldiptv.data.remote.XtreamUrls
import io.github.zell71.shieldiptv.ui.common.FormField
import io.github.zell71.shieldiptv.ui.common.requestWhenReady
import kotlinx.coroutines.launch

/** Plain http sends the login unencrypted, so the form says so and suggests https. */
@Composable
fun PlainHttpNote(vararg addresses: String) {
    if (addresses.none { XtreamUrls.sendsPlainHttp(it) }) return
    Text(
        "This address uses plain http, so your login travels across the internet unencrypted. " +
            "If your provider offers an https address, use that instead.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

/** Where a login is kept, told truthfully for a TV that syncs. */
@Composable
private fun StoredNote(syncOn: Boolean) = Text(
    if (syncOn) "Stored encrypted on this TV and in your synced profile." else "Stored encrypted on this TV.",
    style = MaterialTheme.typography.bodySmall,
)

/** Adds an Xtream login, or with [editing] changes one that's saved. The saved password is never shown. */
@Composable
internal fun XtreamForm(
    error: String?,
    onCancel: () -> Unit,
    onSave: (name: String, server: String, username: String, password: String) -> Unit,
    initialName: String = "",
    initialServer: String = "",
    initialUsername: String = "",
    syncOn: Boolean = false,
    editing: EditableSource? = null,
) {
    var name by remember(editing) { mutableStateOf(editing?.name ?: initialName) }
    var server by remember(editing) { mutableStateOf(editing?.server ?: initialServer) }
    var username by remember(editing) { mutableStateOf(editing?.username ?: initialUsername) }
    var password by remember(editing) { mutableStateOf("") }
    val start = remember { FocusRequester() }
    LaunchedEffect(Unit) { start.requestWhenReady() }
    Column(Modifier.width(640.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(if (editing != null) "Edit ${editing.name}" else "Add an Xtream login", style = MaterialTheme.typography.headlineSmall)
        FormField("Name", name, { name = it }, focus = start)
        FormField("Server address, such as http://example.com:8080", server, { server = it })
        FormField("Username", username, { username = it })
        FormField(if (editing != null) "Password. Leave blank to keep the current one" else "Password", password, { password = it }, secret = true)
        PlainHttpNote(server)
        if (editing != null) KeepsNote()
        StoredNote(syncOn)
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(
                onClick = { onSave(name, server, username, password) },
                enabled = server.isNotBlank() && username.isNotBlank() && (password.isNotBlank() || editing != null),
            ) { Text("Save and refresh") }
            OutlinedButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}

/** The same for an M3U playlist. A saved address can hold a login, so only its host name is shown. */
@Composable
internal fun M3uForm(
    error: String?,
    onCancel: () -> Unit,
    onSave: (name: String, playlist: String, guide: String) -> Unit,
    syncOn: Boolean = false,
    editing: EditableSource? = null,
) {
    var name by remember(editing) { mutableStateOf(editing?.name.orEmpty()) }
    var playlist by remember { mutableStateOf("") }
    var guide by remember { mutableStateOf("") }
    val start = remember { FocusRequester() }
    LaunchedEffect(Unit) { start.requestWhenReady() }
    fun keep(host: String?) = if (host != null) ". Leave blank to keep the one at $host" else ""
    Column(Modifier.width(640.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(if (editing != null) "Edit ${editing.name}" else "Add an M3U playlist", style = MaterialTheme.typography.headlineSmall)
        FormField("Name", name, { name = it }, focus = start)
        FormField("Playlist address" + keep(editing?.playlistHost), playlist, { playlist = it })
        FormField("Guide (XMLTV) address, optional" + keep(editing?.guideHost), guide, { guide = it })
        PlainHttpNote(playlist, guide)
        if (editing != null) KeepsNote()
        StoredNote(syncOn)
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(onClick = { onSave(name, playlist, guide) }, enabled = playlist.isNotBlank() || editing?.playlistHost != null) {
                Text("Save and refresh")
            }
            OutlinedButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}

@Composable
private fun KeepsNote() = Text("Your favourites, groups, reminders and history stay.", style = MaterialTheme.typography.bodySmall)

@Composable
internal fun TmdbForm(
    hasKey: Boolean,
    onCancel: () -> Unit,
    onCheck: suspend (String) -> KeyCheck,
    onSave: (String) -> Unit,
    onRemove: () -> Unit,
    syncOn: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    val start = remember { FocusRequester() }
    LaunchedEffect(Unit) { start.requestWhenReady() }
    Column(Modifier.width(720.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Pictures from TMDB", style = MaterialTheme.typography.headlineSmall)
        Text(
            "TMDB is free for personal use. Make a free account at themoviedb.org, then copy your API key from its " +
                "settings into this box. Only movie and show titles are sent to TMDB.",
            style = MaterialTheme.typography.bodyMedium,
        )
        StoredNote(syncOn)
        if (hasKey) Text("A key is saved.", style = MaterialTheme.typography.bodySmall)
        FormField("TMDB API key or read access token", key, { key = it }, secret = true, focus = start)
        note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(onClick = {
                scope.launch {
                    note = "Checking with TMDB..."
                    when (onCheck(key)) {
                        KeyCheck.Works -> onSave(key.trim())
                        KeyCheck.Refused -> note = "TMDB didn't accept that key. Check it and try again."
                        KeyCheck.Unreachable -> note = "Couldn't reach TMDB. Check the TV's internet connection and try again."
                    }
                }
            }, enabled = key.isNotBlank()) { Text("Check and save") }
            if (hasKey) OutlinedButton(onClick = onRemove) { Text("Remove key") }
            OutlinedButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}
