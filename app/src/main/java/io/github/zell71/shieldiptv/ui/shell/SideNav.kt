package io.github.zell71.shieldiptv.ui.shell

import androidx.compose.foundation.BorderStroke
import androidx.tv.material3.Border
import androidx.tv.material3.Glow
import io.github.zell71.shieldiptv.ui.common.ChosenOutline
import io.github.zell71.shieldiptv.ui.common.FocusFill
import io.github.zell71.shieldiptv.ui.common.FocusPanel
import io.github.zell71.shieldiptv.ui.common.LocalClock
import io.github.zell71.shieldiptv.ui.common.requestWhenReady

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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

/** Recordings isn't built yet, so it's left out. Its name stays in the list above for menus saved with it. */
val AllDestinationKeys = (Destination.entries - Destination.Recordings).map { it.name }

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
    val quitOpen: Boolean = false,
) {
    val dialogOpen get() = optionsFor != null || moreOpen || playlistsOpen || quitOpen
}

/** A playlist in the switcher at the top of the menu. */
data class PlaylistChoice(val id: Long, val name: String, val kind: String)

class NavActions(
    val select: (Destination) -> Unit = {},
    val setLayout: (NavLayout) -> Unit = {},
    val choosePlaylist: (Long) -> Unit = {},
    val quit: () -> Unit = {},
)

/**
 * The menu down the left. It sits as a thin row of icons until you press Left into it, then opens
 * with names. Pressing Left again on an item shows a ⋯ button; that opens Unpin and Reorder.
 * Unpinned items move under More at the bottom, where they can be opened or pinned again.
 *
 * Back from a screen comes here first, and Back here asks before it closes the app.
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
    /** Placed on the chosen item, so the app can start there. */
    startFocus: FocusRequester = remember { FocusRequester() },
    content: @Composable () -> Unit,
) {
    var ui by remember { mutableStateOf(NavUi()) }
    // Where focus goes back to when a dialog closes, since the dialog took it away from the menu.
    var returnTo by remember { mutableStateOf<FocusRequester?>(null) }
    val rowFocus = remember { Destination.entries.associateWith { FocusRequester() } }
    val moreFocus = remember { FocusRequester() }
    val playlistFocus = remember { FocusRequester() }
    // The menu item you were last on, which the quit question goes back to.
    var lastOn by remember { mutableStateOf<FocusRequester?>(null) }
    fun Modifier.menuItem(focus: FocusRequester) = focusRequester(focus).onFocusChanged { if (it.hasFocus) lastOn = focus }
    LaunchedEffect(returnTo, ui.dialogOpen) {
        val target = returnTo
        if (target != null && !ui.dialogOpen) {
            // Its place in the menu can be gone, such as More once everything is pinned again.
            if (!target.requestWhenReady()) rowFocus.getValue(Destination.Home).requestWhenReady()
            returnTo = null
        }
    }
    fun closeDialogs(change: (NavUi) -> NavUi, focus: FocusRequester) {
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

    // Added before the screen's own, so Back closes whatever the screen has open before it comes here.
    BackHandler(enabled = forcedUi == null) {
        if (ui.expanded) {
            ui = ui.copy(quitOpen = true)
        } else {
            val item = if (selected in pinned) rowFocus.getValue(selected) else moreFocus
            // A screen left out of the menu altogether has no item of its own.
            if (runCatching { item.requestFocus() }.isFailure) rowFocus.getValue(Destination.Home).requestFocus()
        }
    }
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
                        ui = when {
                            state.hasFocus -> ui.copy(expanded = true)
                            ui.dialogOpen || returnTo != null -> ui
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
                modifier = Modifier.fillMaxWidth().height(44.dp).menuItem(playlistFocus),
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
                        Text(LocalClock.current.time(now), style = MaterialTheme.typography.titleSmall)
                    } else {
                        Text(title.take(1).uppercase(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            pinned.forEach { destination ->
                NavRow(
                    destination = destination,
                    modifier = Modifier.menuItem(rowFocus.getValue(destination))
                        .then(if (destination == selected) Modifier.focusRequester(startFocus) else Modifier),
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
                    modifier = Modifier.menuItem(moreFocus),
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
                onChoose = { position ->
                    // Unpin is left out for the items that always stay, so Reorder comes first there.
                    val choice = if (destination.name in LockedDestinations) position + 1 else position
                    when (choice) {
                        0 -> {
                            actions.setLayout(layout.unpin(destination.name, LockedDestinations))
                            // It has just moved under More.
                            closeDialogs({ it.copy(optionsFor = null, handleFor = null) }, moreFocus)
                        }
                        1 -> closeDialogs({ it.copy(optionsFor = null, handleFor = null, reordering = destination) }, rowFocus.getValue(destination))
                        else -> closeDialogs({ it.copy(optionsFor = null, handleFor = null) }, rowFocus.getValue(destination))
                    }
                },
                onDismiss = { closeDialogs({ it.copy(optionsFor = null, handleFor = null) }, rowFocus.getValue(destination)) },
                note = if (destination.name in LockedDestinations) "${destination.label} always stays in the menu." else null,
            )
        }

        if (shown.playlistsOpen) {
            OptionsDialog(
                title = "Playlists",
                choices = playlists.map { (if (it.id == active?.id) "✓  " else "") + it.name },
                startOn = playlists.indexOfFirst { it.id == active?.id }.coerceAtLeast(0),
                // By position, because two playlists can share a name.
                onChoose = { position ->
                    playlists.getOrNull(position)?.let { actions.choosePlaylist(it.id) }
                    closeDialogs({ it.copy(playlistsOpen = false) }, playlistFocus)
                },
                onDismiss = { closeDialogs({ it.copy(playlistsOpen = false) }, playlistFocus) },
                note = "Home, Live TV, Movies and Series show the playlist you pick. Add or remove playlists in Settings.",
            )
        }

        if (shown.quitOpen) {
            val stay = { closeDialogs({ it.copy(quitOpen = false) }, lastOn ?: rowFocus.getValue(Destination.Home)) }
            OptionsDialog(
                title = "Are you sure you want to quit?",
                choices = listOf("Yes", "No"),
                // On No, so pressing one button too many doesn't close the app.
                startOn = 1,
                onChoose = { position -> if (position == 0) actions.quit() else stay() },
                onDismiss = stay,
            )
        }

        if (shown.moreOpen) {
            MoreDialog(
                items = more,
                onOpen = {
                    actions.select(it)
                    closeDialogs({ it.copy(moreOpen = false) }, moreFocus)
                },
                onPin = { d ->
                    actions.setLayout(layout.pin(d.name))
                    if (more.size == 1) closeDialogs({ it.copy(moreOpen = false) }, rowFocus.getValue(d))
                },
                onDismiss = { closeDialogs({ it.copy(moreOpen = false) }, moreFocus) },
            )
        }
    }
}

@Composable
private fun NavRow(
    destination: Destination?,
    modifier: Modifier,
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
            modifier = modifier
                .weight(1f)
                .fillMaxHeight()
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
    /** Gets the position picked, since two choices can read the same. */
    onChoose: (Int) -> Unit,
    onDismiss: () -> Unit,
    note: String? = null,
    startOn: Int = 0,
) {
    Box(Modifier.fillMaxSize().background(Color(0xF0101114)), contentAlignment = Alignment.Center) {
        FocusPanel(
            onBack = onDismiss,
            // The padding leaves room for the last button to grow when it has focus.
            modifier = Modifier.width(460.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { start ->
            Text(title, style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(8.dp))
            choices.forEachIndexed { i, choice ->
                DialogButton(choice, if (i == startOn) Modifier.focusRequester(start) else Modifier) { onChoose(i) }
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
    Box(Modifier.fillMaxSize().background(Color(0xF0101114)), contentAlignment = Alignment.Center) {
        FocusPanel(
            onBack = onDismiss,
            // Pinning an item takes its row away, so focus moves to the first one that's left.
            page = items.size,
            modifier = Modifier.width(560.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { start ->
            Text("More", style = MaterialTheme.typography.headlineMedium)
            Text("Items you unpinned from the menu", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            items.forEachIndexed { i, d ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DialogButton("${d.icon}  ${d.label}", Modifier.weight(1f).then(if (i == 0) Modifier.focusRequester(start) else Modifier)) { onOpen(d) }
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
