package io.github.zell71.shieldiptv.ui.sources

import androidx.compose.ui.platform.LocalContext
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.LocalAppContainer
import io.github.zell71.shieldiptv.data.db.SourceEntity
import io.github.zell71.shieldiptv.data.sync.SyncPhase
import io.github.zell71.shieldiptv.data.sync.SyncUiState
import io.github.zell71.shieldiptv.ui.account.AccountScreen
import io.github.zell71.shieldiptv.ui.common.FormField
import kotlinx.coroutines.launch

private enum class Mode { List, AddXtream, AddM3u, Tmdb, HomeRows, Account }

// A free, no-login free-to-air list for testing. Only added when you press its button.
private const val SAMPLE_NAME = "Sydney free-to-air (test)"
private const val SAMPLE_PLAYLIST = "https://i.mjh.nz/au/Sydney/raw-tv.m3u8"
private const val SAMPLE_GUIDE = "https://i.mjh.nz/au/Sydney/epg.xml.gz"

/** Settings lists your playlists; Add playlist opens straight on the Xtream form. */
@Composable
fun SourcesScreen(startAdding: Boolean = false) {
    val repo = LocalAppContainer.current.repository
    val media = LocalAppContainer.current.media
    val uiPrefs = LocalAppContainer.current.uiPrefs
    val ui by uiPrefs.state.collectAsState()
    val sync = LocalAppContainer.current.sync
    val account by sync.state.collectAsState()
    val scope = rememberCoroutineScope()
    val sources by repo.sources.collectAsState(initial = emptyList())
    val refreshing by repo.refreshing.collectAsState()
    var mode by remember(startAdding) { mutableStateOf(if (startAdding) Mode.AddXtream else Mode.List) }
    var chosen by remember { mutableStateOf<Long?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }

    when (mode) {
        Mode.AddXtream -> XtreamForm(
            error = formError,
            onCancel = { mode = Mode.List; formError = null },
            onSave = { name, server, user, pass ->
                scope.launch {
                    runCatching { repo.addXtream(name, server, user, pass) }
                        .onSuccess { id -> mode = Mode.List; formError = null; repo.refresh(id); media.refresh(id, force = true) }
                        .onFailure { formError = it.message ?: "That source couldn't be saved" }
                }
            },
        )
        Mode.AddM3u -> M3uForm(
            onCancel = { mode = Mode.List },
            onSave = { name, playlist, guide ->
                scope.launch {
                    val id = repo.addM3u(name, playlist, guide)
                    mode = Mode.List
                    repo.refresh(id)
                }
            },
        )
        Mode.Tmdb -> TmdbForm(
            hasKey = media.tmdbKey != null,
            onCancel = { mode = Mode.List },
            onCheck = { key -> media.checkTmdbKey(key) },
            onSave = { key -> media.tmdbKey = key; sync.changed(); mode = Mode.List },
            onRemove = { media.tmdbKey = null; sync.changed(); mode = Mode.List },
        )
        Mode.HomeRows -> HomeRowsContent(ui.homeRows, onChange = uiPrefs::setHomeRows, onDone = { mode = Mode.List })
        Mode.Account -> AccountScreen(onDone = { mode = Mode.List })
        Mode.List -> Column(Modifier.fillMaxSize()) {
            val updates = LocalAppContainer.current.updates
            val updateState by updates.state.collectAsState()
            val context = LocalContext.current
            UpdateCard(
                updateState,
                UpdateActions(
                    check = updates::check,
                    download = updates::download,
                    install = {
                        // Android asks once whether this app may install updates, then shows its installer.
                        val intent = if (updates.canInstall()) updates.installIntent() else updates.allowInstallsIntent()
                        intent?.let { runCatching { context.startActivity(it) } }
                    },
                ),
            )
            Spacer(Modifier.height(12.dp))
            ListItem(
                selected = false,
                onClick = { mode = Mode.Account },
                headlineContent = { Text(accountTitle(account)) },
                supportingContent = { Text(accountSummary(account)) },
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button(onClick = { mode = Mode.AddXtream }) { Text("Add Xtream login") }
                Button(onClick = { mode = Mode.AddM3u }) { Text("Add M3U playlist") }
                OutlinedButton(onClick = {
                    scope.launch {
                        val id = repo.addM3u(SAMPLE_NAME, SAMPLE_PLAYLIST, SAMPLE_GUIDE)
                        repo.refresh(id)
                    }
                }) { Text("Add free Sydney test list") }
                OutlinedButton(onClick = { scope.launch { repo.refreshAll(force = true); media.refreshAll(force = true) } }) {
                    Text(if (refreshing) "Refreshing..." else "Refresh all")
                }
                OutlinedButton(onClick = { mode = Mode.Tmdb }) { Text("Pictures (TMDB key)") }
                OutlinedButton(onClick = { mode = Mode.HomeRows }) { Text("Home rows") }
            }
            Spacer(Modifier.height(16.dp))
            if (sources.isEmpty()) {
                Text("No sources yet. Your logins are stored encrypted on this device only.")
            } else {
                Text(
                    "Playlists, movies and series refresh in the background every 12 hours, and each guide when it has under a day left.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(8.dp))
            }
            LazyColumn {
                item(key = "credits") {
                    Text(
                        "Pictures: from your provider first, then TMDB (with your own key) and TVmaze. " +
                            "This product uses the TMDB API but is not endorsed or certified by TMDB. " +
                            "TV show data from TVmaze, licensed CC BY-SA.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(12.dp))
                }
                items(sources, key = { it.id }) { source ->
                    ListItem(
                        selected = chosen == source.id,
                        onClick = { chosen = if (chosen == source.id) null else source.id },
                        headlineContent = { Text(source.name) },
                        supportingContent = { Text(summary(source)) },
                    )
                    if (chosen == source.id) {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Spacer(Modifier.width(16.dp))
                            Button(onClick = { scope.launch { repo.refresh(source.id); media.refresh(source.id, force = true) } }) { Text("Refresh now") }
                            OutlinedButton(onClick = {
                                chosen = null
                                scope.launch { repo.remove(source.id) }
                            }) { Text("Remove from this device") }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}

private fun accountTitle(state: SyncUiState) = when (state.phase) {
    SyncPhase.Ready -> "Account: ${state.email ?: "signed in"}"
    SyncPhase.Passphrase, SyncPhase.ShowingCode -> "Account: finish signing in"
    else -> "Account: not signed in"
}

private fun accountSummary(state: SyncUiState) = when (state.phase) {
    SyncPhase.Ready -> if (state.syncOn) "Settings sync to your other TVs, encrypted" else "Sync is paused"
    SyncPhase.Passphrase -> "Set or enter your sync passphrase"
    SyncPhase.ShowingCode -> "A sign-in code is waiting"
    SyncPhase.NotConfigured -> "Sign-in isn't set up in this build yet"
    SyncPhase.SignedOut -> "Sign in with Google to keep your settings on every TV"
}

private fun summary(source: SourceEntity): String {
    val kind = if (source.type == SourceEntity.TYPE_XTREAM) "Xtream" else "M3U"
    val refreshed = source.lastRefreshedAt?.let {
        "refreshed " + DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
    } ?: "not refreshed yet"
    val error = source.lastError?.let { " · Last refresh failed: $it" } ?: ""
    val vod = if (source.type == SourceEntity.TYPE_XTREAM) " · ${source.movieCount} movies · ${source.seriesCount} series" else ""
    val vodError = source.mediaError?.let { " · Movies and series: $it" } ?: ""
    return "$kind · ${source.channelCount} channels$vod · $refreshed$error$vodError"
}

/** Plain http sends the login unencrypted, so the form says so and suggests https. */
@Composable
fun PlainHttpNote(address: String) {
    if (!isPlainHttp(address)) return
    Text(
        "This address uses plain http, so your login travels across the internet unencrypted. " +
            "If your provider offers an https address, use that instead.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

fun isPlainHttp(address: String) = address.trim().startsWith("http://", ignoreCase = true)

@Composable
internal fun XtreamForm(
    error: String?,
    onCancel: () -> Unit,
    onSave: (name: String, server: String, username: String, password: String) -> Unit,
    initialName: String = "",
    initialServer: String = "",
    initialUsername: String = "",
) {
    var name by remember { mutableStateOf(initialName) }
    var server by remember { mutableStateOf(initialServer) }
    var username by remember { mutableStateOf(initialUsername) }
    var password by remember { mutableStateOf("") }
    Column(Modifier.width(640.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Add an Xtream login", style = MaterialTheme.typography.headlineSmall)
        FormField("Name", name, { name = it })
        FormField("Server address, such as http://example.com:8080", server, { server = it })
        FormField("Username", username, { username = it })
        FormField("Password", password, { password = it }, secret = true)
        PlainHttpNote(server)
        Text(
            "Stored encrypted on this Shield only.",
            style = MaterialTheme.typography.bodySmall,
        )
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(
                onClick = { onSave(name, server, username, password) },
                enabled = server.isNotBlank() && username.isNotBlank() && password.isNotBlank(),
            ) { Text("Save and refresh") }
            OutlinedButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}

@Composable
private fun M3uForm(
    onCancel: () -> Unit,
    onSave: (name: String, playlist: String, guide: String?) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var playlist by remember { mutableStateOf("") }
    var guide by remember { mutableStateOf("") }
    Column(Modifier.width(640.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Add an M3U playlist", style = MaterialTheme.typography.headlineSmall)
        FormField("Name", name, { name = it })
        FormField("Playlist address", playlist, { playlist = it })
        FormField("Guide (XMLTV) address, optional", guide, { guide = it })
        PlainHttpNote(playlist)
        Text("Stored encrypted on this Shield only.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(onClick = { onSave(name, playlist, guide.ifBlank { null }) }, enabled = playlist.isNotBlank()) {
                Text("Save and refresh")
            }
            OutlinedButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}

@Composable
private fun TmdbForm(
    hasKey: Boolean,
    onCancel: () -> Unit,
    onCheck: suspend (String) -> Boolean,
    onSave: (String) -> Unit,
    onRemove: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    Column(Modifier.width(720.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Pictures from TMDB", style = MaterialTheme.typography.headlineSmall)
        Text(
            "TMDB is free for personal use. Make a free account at themoviedb.org, then copy your API key from its " +
                "settings into this box. It's stored encrypted on this Shield only, and only movie and show titles are sent to TMDB.",
            style = MaterialTheme.typography.bodyMedium,
        )
        if (hasKey) Text("A key is saved.", style = MaterialTheme.typography.bodySmall)
        FormField("TMDB API key or read access token", key, { key = it }, secret = true)
        note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(onClick = {
                scope.launch {
                    note = "Checking with TMDB..."
                    if (onCheck(key)) onSave(key.trim()) else note = "TMDB didn't accept that key. Check it and try again."
                }
            }, enabled = key.isNotBlank()) { Text("Check and save") }
            if (hasKey) OutlinedButton(onClick = onRemove) { Text("Remove key") }
            OutlinedButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}
