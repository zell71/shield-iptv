package io.github.zell71.shieldiptv.ui.shell

import androidx.compose.foundation.BorderStroke
import androidx.tv.material3.Border
import androidx.tv.material3.Glow
import io.github.zell71.shieldiptv.ui.common.ChosenOutline
import io.github.zell71.shieldiptv.ui.common.FocusFill

import androidx.compose.ui.text.style.TextOverflow

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.domain.NavLayout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

enum class Destination(val label: String, val icon: String) {
    Home("Home", "⌂"),
    Search("Search", "⌕"),
    Favourites("Favourites", "♥"),
    LiveTv("Live TV", "◉"),
    Series("Series", "▭"),
    Movies("Movies", "▤"),
    Recordings("Recordings", "●"),
    Settings("Settings", "⚙"),
    AddPlaylist("Add playlist", "+"),
}

/** Home and Settings always stay in the menu, so there's always a way back to everything else. */
val LockedDestinations = setOf(Destination.Home.name, Destination.Settings.name)
val AllDestinationKeys = Destination.entries.map { it.name }

val RailWidth: Dp = 96.dp
private val OpenWidth: Dp = 270.dp

/** What the menu is showing. Screenshots set this directly; the app drives it from the remote. */
data class NavUi(
    val expanded: Boolean = false,
    val handleFor: Destination? = null,
    val optionsFor: Destination? = null,
    val reordering: Destination? = null,
    val moreOpen: Boolean = false,
    val playlistsOpen: Boolean = false,
)

/** A playlist in the switcher at the top of the menu. */
data class PlaylistChoice(val id: Long, val name: String, val kind: String)

class NavActions(
    val select: (Destination) -> Unit = {},
    val setLayout: (NavLayout) -> Unit = {},
    val choosePlaylist: (Long) -> Unit = {},
)

/**
 * The menu down the left. It sits as a thin row of icons until you press Left into it, then opens
 * with names. Pressing Left again on an item shows a ⋯ button; that opens Unpin and Reorder.
 * Unpinned items move under More at the bottom, where they can be opened or pinned again.
 */
@Composable
fun SideNav(
    selected: Destination,
    layout: NavLayout,
    actions: NavActions,
    clockOverride: Long? = null,
    forcedUi: NavUi? = null,
    playlists: List<PlaylistChoice> = emptyList(),
    activePlaylist: Long? = null,
    content: @Composable () -> Unit,
) {
    var ui by remember { mutableStateOf(NavUi()) }
    // Where focus goes back to when a dialog closes, since the dialog took it away from the menu.
    var returnTo by remember { mutableStateOf<Destination?>(null) }
    val rowFocus = remember { Destination.entries.associateWith { FocusRequester() } }
    LaunchedEffect(returnTo, ui.optionsFor, ui.moreOpen, ui.playlistsOpen) {
        val target = returnTo
        if (target != null && ui.optionsFor == null && !ui.moreOpen && !ui.playlistsOpen) {
            delay(50)
            runCatching { rowFocus.getValue(target).requestFocus() }
            returnTo = null
        }
    }
    fun closeDialogs(change: (NavUi) -> NavUi, focus: Destination?) {
        ui = change(ui)
        returnTo = focus
    }
    val shown = forcedUi ?: ui
    val now by produceState(clockOverride ?: System.currentTimeMillis()) {
        if (clockOverride != null) return@produceState
        while (true) {
            delay(20_000)
            value = System.currentTimeMillis()
        }
    }
    val active = playlists.firstOrNull { it.id == activePlaylist } ?: playlists.firstOrNull()
    val pinned = layout.pinned(AllDestinationKeys).map { Destination.valueOf(it) }
    val more = layout.more(AllDestinationKeys).map { Destination.valueOf(it) }
    val width by animateDpAsState(if (shown.expanded) OpenWidth else RailWidth, label = "nav width")
    val colors = MaterialTheme.colorScheme

    if (shown.reordering != null) BackHandler { ui = ui.copy(reordering = null) }
    if (shown.handleFor != null && shown.optionsFor == null) BackHandler { ui = ui.copy(handleFor = null) }

    Box(Modifier.fillMaxSize()) {
      // Like Plex, the open menu pushes the screen to the right instead of covering it.
      Row(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .width(width)
                .fillMaxHeight()
                .padding(14.dp)
                .background(Color(0xFF17181D), RoundedCornerShape(24.dp))
                .padding(horizontal = 10.dp, vertical = 18.dp)
                .onFocusChanged { state ->
                    if (forcedUi == null && state.hasFocus != ui.expanded) {
                        val dialogOpen = ui.optionsFor != null || ui.moreOpen || ui.playlistsOpen || returnTo != null
                        ui = when {
                            state.hasFocus -> ui.copy(expanded = true)
                            dialogOpen -> ui
                            else -> NavUi()
                        }
                    }
                },
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // Top left, like UHF: the playlist being shown. Press it to switch to another.
            val title = active?.name ?: "Shield IPTV"
            Surface(
                onClick = { if (playlists.size > 1) ui = ui.copy(playlistsOpen = true) },
                modifier = Modifier.fillMaxWidth().height(44.dp),
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(22.dp)),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = Color.Transparent,
                    focusedContainerColor = Color.White,
                    focusedContentColor = Color.Black,
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
            ) {
                Row(
                    Modifier.fillMaxSize().padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (shown.expanded) {
                        // A long playlist name is cut with an ellipsis, so the arrow and the clock always fit.
                        Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically) {
                            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1,
                                softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            if (playlists.size > 1) Text("  ▾", style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now)), style = MaterialTheme.typography.titleSmall)
                    } else {
                        Text(title.take(1).uppercase(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            pinned.forEach { destination ->
                NavRow(
                    destination = destination,
                    focusRequester = rowFocus.getValue(destination),
                    selected = destination == selected,
                    ui = shown,
                    onClick = {
                        if (shown.reordering == destination) ui = ui.copy(reordering = null) else actions.select(destination)
                    },
                    onLeft = { ui = ui.copy(handleFor = destination) },
                    onMove = { delta -> actions.setLayout(layout.move(destination.name, delta, AllDestinationKeys)) },
                    onHandle = { ui = ui.copy(optionsFor = destination) },
                )
            }
            if (more.isNotEmpty()) {
                NavRow(
                    destination = null,
                    focusRequester = remember { FocusRequester() },
                    selected = false,
                    ui = shown,
                    onClick = { ui = ui.copy(moreOpen = true) },
                    onLeft = {},
                    onMove = {},
                    onHandle = {},
                )
            }
        }
        Box(Modifier.weight(1f).fillMaxHeight().padding(top = 24.dp, end = 32.dp, bottom = 16.dp, start = 8.dp)) {
            content()
        }
      }

        shown.optionsFor?.let { destination ->
            OptionsDialog(
                title = destination.label,
                choices = buildList {
                    if (destination.name !in LockedDestinations) add("Unpin")
                    add("Reorder")
                    add("Cancel")
                },
                onChoose = { choice ->
                    when (choice) {
                        "Unpin" -> {
                            actions.setLayout(layout.unpin(destination.name, LockedDestinations))
                            closeDialogs({ it.copy(optionsFor = null, handleFor = null) }, selected.takeIf { it != destination } ?: Destination.Home)
                        }
                        "Reorder" -> closeDialogs({ it.copy(optionsFor = null, handleFor = null, reordering = destination) }, destination)
                        else -> closeDialogs({ it.copy(optionsFor = null, handleFor = null) }, destination)
                    }
                },
                onDismiss = { closeDialogs({ it.copy(optionsFor = null, handleFor = null) }, destination) },
                note = if (destination.name in LockedDestinations) "${destination.label} always stays in the menu." else null,
            )
        }

        if (shown.playlistsOpen) {
            OptionsDialog(
                title = "Playlists",
                choices = playlists.map { (if (it.id == active?.id) "✓  " else "") + it.name },
                onChoose = { label ->
                    val picked = playlists.firstOrNull { label.removePrefix("✓  ") == it.name }
                    if (picked != null) actions.choosePlaylist(picked.id)
                    closeDialogs({ it.copy(playlistsOpen = false) }, selected)
                },
                onDismiss = { closeDialogs({ it.copy(playlistsOpen = false) }, selected) },
                note = "Home, Live TV, Movies and Series show the playlist you pick. Add or remove playlists in Settings.",
            )
        }

        if (shown.moreOpen) {
            MoreDialog(
                items = more,
                onOpen = { ui = NavUi(); actions.select(it) },
                onPin = { d ->
                    actions.setLayout(layout.pin(d.name))
                    if (more.size == 1) closeDialogs({ it.copy(moreOpen = false) }, d)
                },
                onDismiss = { closeDialogs({ it.copy(moreOpen = false) }, selected) },
            )
        }
    }
}

@Composable
private fun NavRow(
    destination: Destination?,
    focusRequester: FocusRequester,
    selected: Boolean,
    ui: NavUi,
    onClick: () -> Unit,
    onLeft: () -> Unit,
    onMove: (Int) -> Unit,
    onHandle: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val reordering = destination != null && ui.reordering == destination
    val showHandle = destination != null && ui.expanded && ui.handleFor == destination
    val handleFocus = remember { FocusRequester() }
    LaunchedEffect(showHandle) { if (showHandle) runCatching { handleFocus.requestFocus() } }

    Row(Modifier.fillMaxWidth().height(42.dp), verticalAlignment = Alignment.CenterVertically) {
        if (showHandle) {
            Surface(
                onClick = onHandle,
                modifier = Modifier.size(42.dp).focusRequester(handleFocus),
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(21.dp)),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = colors.onSurface.copy(alpha = 0.15f),
                    focusedContainerColor = Color.White,
                    focusedContentColor = Color.Black,
                ),
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("⋯", style = MaterialTheme.typography.titleLarge) }
            }
            Spacer(Modifier.width(6.dp))
        }
        Surface(
            onClick = onClick,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .focusRequester(focusRequester)
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when {
                        reordering && e.key == Key.DirectionUp -> { onMove(-1); true }
                        reordering && e.key == Key.DirectionDown -> { onMove(+1); true }
                        reordering -> e.key == Key.DirectionLeft || e.key == Key.DirectionRight
                        destination != null && ui.expanded && e.key == Key.DirectionLeft && !showHandle -> { onLeft(); true }
                        else -> false
                    }
                },
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(21.dp)),
            colors = ClickableSurfaceDefaults.colors(
                // The row you're on is a filled light pill; the screen that's showing has an outline.
                containerColor = if (reordering) colors.primary else Color.Transparent,
                contentColor = when {
                    reordering -> colors.onPrimary
                    selected -> Color.White
                    else -> colors.onSurface.copy(alpha = 0.8f)
                },
                focusedContainerColor = if (reordering) colors.primary else FocusFill,
                focusedContentColor = if (reordering) colors.onPrimary else Color.Black,
            ),
            border = ClickableSurfaceDefaults.border(
                border = if (selected && !reordering) Border(BorderStroke(2.dp, ChosenOutline), shape = RoundedCornerShape(21.dp)) else Border.None,
                focusedBorder = Border.None,
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(Color(0x55FFFFFF), 10.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        ) {
            Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(destination?.icon ?: "⋯", style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(28.dp))
                if (ui.expanded) {
                    Text(destination?.label ?: "More", style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    if (reordering) {
                        Spacer(Modifier.weight(1f))
                        Text("↕", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionsDialog(
    title: String,
    choices: List<String>,
    onChoose: (String) -> Unit,
    onDismiss: () -> Unit,
    note: String? = null,
) {
    BackHandler(onBack = onDismiss)
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color(0xF0101114)), contentAlignment = Alignment.Center) {
        Column(Modifier.width(460.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(8.dp))
            choices.forEachIndexed { i, choice ->
                DialogButton(choice, Modifier.then(if (i == 0) Modifier.focusRequester(first) else Modifier)) { onChoose(choice) }
            }
            note?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun MoreDialog(
    items: List<Destination>,
    onOpen: (Destination) -> Unit,
    onPin: (Destination) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color(0xF0101114)), contentAlignment = Alignment.Center) {
        Column(Modifier.width(560.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("More", style = MaterialTheme.typography.headlineMedium)
            Text("Items you unpinned from the menu", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            items.forEachIndexed { i, d ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DialogButton("${d.icon}  ${d.label}", Modifier.weight(1f).then(if (i == 0) Modifier.focusRequester(first) else Modifier)) { onOpen(d) }
                    DialogButton("Pin", Modifier.width(140.dp)) { onPin(d) }
                }
            }
        }
    }
}

@Composable
private fun DialogButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(52.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color(0x33FFFFFF),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(label, style = MaterialTheme.typography.titleMedium) }
    }
}
