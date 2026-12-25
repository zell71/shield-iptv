package io.github.zell71.shieldiptv.ui.sources

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.BuildConfig
import io.github.zell71.shieldiptv.LocalAppContainer
import io.github.zell71.shieldiptv.data.EditableSource
import io.github.zell71.shieldiptv.data.db.SourceEntity
import io.github.zell71.shieldiptv.data.remote.SourceException
import io.github.zell71.shieldiptv.data.sync.SyncPhase
import io.github.zell71.shieldiptv.data.sync.SyncUiState
import io.github.zell71.shieldiptv.ui.account.AccountScreen
import io.github.zell71.shieldiptv.ui.common.requestWhenReady
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class Mode { List, AddXtream, AddM3u, Edit, Tmdb, HomeRows, Account }

// A free, no-login free-to-air list for testing. Only debug builds have a button for it.
private const val SAMPLE_NAME = "Sydney free-to-air (test)"
private const val SAMPLE_PLAYLIST = "https://i.mjh.nz/au/Sydney/raw-tv.m3u8"
private const val SAMPLE_GUIDE = "https://i.mjh.nz/au/Sydney/epg.xml.gz"

private const val ALLOW_INSTALLS = "Allow Shield IPTV under Settings > Apps > Special access > Install unknown apps. " +
    "On a Fire TV, it's under My Fire TV > Developer options."

/** Settings lists your playlists; Add playlist opens straight on the Xtream form. */
@Composable
fun SourcesScreen(startAdding: Boolean = false) {
    val container = LocalAppContainer.current
    val repo = container.repository
    val media = container.media
    val uiPrefs = container.uiPrefs
    val ui by uiPrefs.state.collectAsState()
    val sync = container.sync
    val account by sync.state.collectAsState()
    val syncOn = account.phase == SyncPhase.Ready && account.syncOn
    val scope = rememberCoroutineScope()
    val sources by repo.sources.collectAsState(initial = emptyList())
    val refreshing by repo.refreshing.collectAsState()
    var mode by remember(startAdding) { mutableStateOf(if (startAdding) Mode.AddXtream else Mode.List) }
    var chosen by remember { mutableStateOf<Long?>(null) }
    var editing by remember { mutableStateOf<EditableSource?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }
    var listError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    // The list's first button gets focus when a form closes or the playlist you were on is removed.
    val firstButton = remember { FocusRequester() }
    var focusList by remember { mutableStateOf(false) }

    fun backToList() {
        mode = Mode.List
        formError = null
        editing = null
        focusList = true
    }

    /** Saves in the background, says what's wrong if it can't, and then loads the playlist. */
    fun save(showError: (String) -> Unit, block: suspend () -> Long) {
        if (saving) return
        saving = true
        // Saving outlives the screen, so leaving straight away can't lose the playlist.
        container.appScope.launch {
            val result = try {
                Result.success(block())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            result.onSuccess { id ->
                sync.changed()
                container.refreshInBackground(id)
            }
            // Back on the screen's own thread for what it shows.
            scope.launch {
                saving = false
                result.onSuccess { backToList() }
                    .onFailure { showError((it as? SourceException)?.message ?: "That playlist couldn't be saved") }
            }
        }
    }

    if (mode != Mode.List && mode != Mode.Account) BackHandler { backToList() }

    when (mode) {
        Mode.AddXtream -> XtreamForm(
            error = formError,
            onCancel = ::backToList,
            onSave = { name, server, user, pass -> save({ formError = it }) { repo.addXtream(name, server, user, pass) } },
            syncOn = syncOn,
        )
        Mode.AddM3u -> M3uForm(
            error = formError,
            onCancel = ::backToList,
            onSave = { name, playlist, guide -> save({ formError = it }) { repo.addM3u(name, playlist, guide.ifBlank { null }) } },
            syncOn = syncOn,
        )
        Mode.Edit -> editing?.let { source ->
            if (source.type == SourceEntity.TYPE_XTREAM) {
                XtreamForm(
                    error = formError,
                    onCancel = ::backToList,
                    onSave = { name, server, user, pass ->
                        save({ formError = it }) { repo.updateXtream(source.id, name, server, user, pass); source.id }
                    },
                    syncOn = syncOn,
                    editing = source,
                )
            } else {
                M3uForm(
                    error = formError,
                    onCancel = ::backToList,
                    onSave = { name, playlist, guide ->
                        save({ formError = it }) { repo.updateM3u(source.id, name, playlist, guide); source.id }
                    },
                    syncOn = syncOn,
                    editing = source,
                )
            }
        }
        Mode.Tmdb -> {
            val hasKey by media.hasTmdbKey.collectAsState()
            fun setKey(key: String?) {
                container.appScope.launch { media.setTmdbKey(key); sync.changed() }
                backToList()
            }
            TmdbForm(
                hasKey = hasKey,
                onCancel = ::backToList,
                onCheck = { key -> media.checkTmdbKey(key) },
                onSave = { key -> setKey(key) },
                onRemove = { setKey(null) },
                syncOn = syncOn,
            )
        }
        Mode.HomeRows -> HomeRowsContent(ui.homeRows, onChange = uiPrefs::setHomeRows, onDone = ::backToList)
        Mode.Account -> AccountScreen(onDone = ::backToList)
        Mode.List -> Column(Modifier.fillMaxSize()) {
            LaunchedEffect(focusList) {
                if (focusList) firstButton.requestWhenReady()
                focusList = false
            }
            val updates = container.updates
            val updateState by updates.state.collectAsState()
            val context = LocalContext.current
            UpdateCard(
                updateState,
                UpdateActions(
                    check = updates::check,
                    download = updates::download,
                    install = {
                        // Android asks once whether this app may install updates, then shows its installer.
                        val allowed = updates.canInstall()
                        val intent = if (allowed) updates.installIntent() else updates.allowInstallsIntent()
                        when {
                            intent == null -> updates.explain("The download is no longer there. Check for updates to get it again.")
                            runCatching { context.startActivity(intent) }.isSuccess -> Unit
                            allowed -> updates.explain("Android's installer couldn't open on this TV.")
                            else -> updates.explain(ALLOW_INSTALLS)
                        }
                    },
                    includeTests = updates::setIncludeTests,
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
                Button(onClick = { mode = Mode.AddXtream }, modifier = Modifier.focusRequester(firstButton)) { Text("Add Xtream login") }
                Button(onClick = { mode = Mode.AddM3u }) { Text("Add M3U playlist") }
                if (BuildConfig.DEBUG) {
                    OutlinedButton(onClick = { save({ listError = it }) { repo.addM3u(SAMPLE_NAME, SAMPLE_PLAYLIST, SAMPLE_GUIDE) } }) {
                        Text("Add free Sydney test list")
                    }
                }
                OutlinedButton(onClick = container::refreshAllInBackground) { Text(if (refreshing) "Refreshing..." else "Refresh all") }
                OutlinedButton(onClick = { mode = Mode.Tmdb }) { Text("Pictures (TMDB key)") }
                OutlinedButton(onClick = { mode = Mode.HomeRows }) { Text("Home rows") }
            }
            listError?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(16.dp))
            if (sources.isEmpty()) {
                Text("No playlists yet. Logins you add are stored encrypted on this TV" + if (syncOn) " and in your synced profile." else ".")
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
                    SourceRow(
                        source = source,
                        open = chosen == source.id,
                        syncOn = syncOn,
                        actions = SourceRowActions(
                            toggle = { chosen = if (chosen == source.id) null else source.id; listError = null },
                            refresh = { container.refreshInBackground(source.id) },
                            edit = {
                                scope.launch {
                                    editing = repo.editable(source.id) ?: return@launch
                                    mode = Mode.Edit
                                }
                            },
                            remove = {
                                chosen = null
                                listError = null
                                container.removeInBackground(source.id)
                                focusList = true
                            },
                        ),
                    )
                }
            }
        }
    }
}

private fun accountTitle(state: SyncUiState) = when (state.phase) {
    SyncPhase.Loading -> "Account"
    SyncPhase.Ready -> "Account: ${state.email ?: "signed in"}"
    SyncPhase.Passphrase, SyncPhase.ShowingCode -> "Account: finish signing in"
    SyncPhase.NotConfigured, SyncPhase.SignedOut -> "Account: not signed in"
}

private fun accountSummary(state: SyncUiState) = when (state.phase) {
    SyncPhase.Loading -> "Checking whether you're signed in"
    SyncPhase.Ready -> if (state.syncOn) "Settings sync to your other TVs, encrypted" else "Sync is paused"
    SyncPhase.Passphrase -> "Set or enter your sync passphrase"
    SyncPhase.ShowingCode -> "A sign-in code is waiting"
    SyncPhase.NotConfigured -> "Sign-in isn't set up in this build yet"
    SyncPhase.SignedOut -> "Sign in with Google to keep your settings on every TV"
}
