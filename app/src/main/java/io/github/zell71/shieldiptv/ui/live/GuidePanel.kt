package io.github.zell71.shieldiptv.ui.live

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.data.guide.GuideLayout
import io.github.zell71.shieldiptv.data.guide.GuideProgramme
import io.github.zell71.shieldiptv.domain.Catchup
import io.github.zell71.shieldiptv.domain.MergedChannel
import io.github.zell71.shieldiptv.ui.common.CatchupBadge
import io.github.zell71.shieldiptv.ui.common.ChannelLogo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class GuideRowModel(
    val channel: MergedChannel,
    val programmes: List<GuideProgramme>,
    val favourite: Boolean,
    val playing: Boolean,
    /** Start times of shows on this channel you've asked to be reminded about. */
    val reminderStarts: Set<Long> = emptySet(),
)

data class NowPlayingModel(
    val channelName: String,
    val programmeTitle: String?,
    val minutesLeft: Int?,
    val nextTitle: String?,
)

/** The show the guide is pointing at, shown large at the top. */
data class FocusedShow(
    val channelName: String,
    val programme: GuideProgramme?,
    val minutesLeft: Int?,
    /** What pressing OK does on this show: watch, replay from the start, or set a reminder. */
    val note: String? = null,
)

/** One formatter, made again only if the time zone changes, rather than two for every show drawn. */
private var cachedFormat: Pair<String, SimpleDateFormat>? = null
private val timeFormat: SimpleDateFormat
    get() {
        val zone = java.util.TimeZone.getDefault().id
        cachedFormat?.let { (z, f) -> if (z == zone) return f }
        return SimpleDateFormat("h:mm a", Locale.getDefault()).also { cachedFormat = zone to it }
    }
private const val LOGO_WIDTH = 120

/** The top half: the focused show's details on the left, the live window on the right. */
@Composable
fun GuideHeader(
    focused: FocusedShow?,
    nowPlaying: NowPlayingModel?,
    preview: @Composable () -> Unit,
    onPreviewClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth().height(220.dp)) {
        Column(Modifier.weight(1f).padding(end = 24.dp)) {
            val p = focused?.programme
            Text(
                p?.title ?: focused?.channelName ?: "Pick a show",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            p?.subtitle?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1) }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                focused?.channelName?.let { Text(it, style = MaterialTheme.typography.titleSmall, maxLines = 1) }
                if (p != null) {
                    Text("${timeFormat.format(Date(p.start))} – ${timeFormat.format(Date(p.stop))}", style = MaterialTheme.typography.titleSmall)
                    Text("${(p.stop - p.start) / 60_000}m", style = MaterialTheme.typography.titleSmall)
                }
                focused?.minutesLeft?.let {
                    Text(
                        "${it}m left",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                        color = Color.White,
                        modifier = Modifier.background(Color(0xFF000000), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            focused?.note?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1)
            }
            Spacer(Modifier.height(10.dp))
            p?.description?.let {
                Text(it, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        Surface(
            onClick = onPreviewClick,
            modifier = Modifier.width(340.dp).fillMaxHeight(),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                if (nowPlaying != null) {
                    preview()
                    Text(
                        nowPlaying.programmeTitle?.let { "Now On: $it · ${nowPlaying.channelName}" } ?: "Now On: ${nowPlaying.channelName}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
                            .background(Color(0x99000000), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                } else {
                    Text(
                        "Pick a show that's on now to watch it here",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xCCFFFFFF),
                        modifier = Modifier.align(Alignment.Center).padding(16.dp),
                    )
                }
            }
        }
    }
}

/** About half a second of holding Left, at the usual key repeat rate. */
private const val HOLD_REPEATS = 8

/** Time ruler and one row per channel. Every show is its own selectable block. */
@Composable
fun GuideGrid(
    rows: List<GuideRowModel>,
    windowStart: Long,
    windowEnd: Long,
    now: Long,
    onShowFocus: (Int, GuideProgramme?) -> Unit,
    onShowClick: (Int, GuideProgramme?) -> Unit,
    onChannelLongClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    dayLabel: String = "TODAY",
    /** After full screen: the channel to scroll back to and put focus on. */
    restoreFocusKey: String? = null,
    onFocusRestored: () -> Unit = {},
    /** Holding Left on a channel's first show goes back this way, one window at a time. */
    onGoBack: (() -> Unit)? = null,
    /** Holding Right on a channel's last show goes forward the same way. */
    onGoForward: (() -> Unit)? = null,
) {
    val listState = rememberLazyListState()
    val focusManager = LocalFocusManager.current
    // Where focus is: which row, and whether it's on the logo or first show, the left edge.
    var focusedRow by remember { mutableStateOf<Int?>(null) }
    var atLeftEdge by remember { mutableStateOf(false) }
    var atRightEdge by remember { mutableStateOf(false) }
    var rightRepeats by remember { mutableIntStateOf(0) }
    // After going forward, focus lands on that row's first show.
    var landFirstRow by remember { mutableStateOf<Int?>(null) }
    val landFirstRequester = remember { FocusRequester() }
    val landFirstBlocks = landFirstRow?.let { rows.getOrNull(it) }?.let { GuideLayout.blocks(it.programmes, windowStart, windowEnd, now).size } ?: 0
    LaunchedEffect(landFirstRow, windowStart, landFirstBlocks) {
        if (landFirstRow == null || landFirstBlocks == 0) return@LaunchedEffect
        withFrameNanos { }
        runCatching { landFirstRequester.requestFocus() }
        landFirstRow = null
    }
    // A Left press at the edge waits to see if it's held. Let go quickly and it moves on as usual.
    var leftPending by remember { mutableStateOf(false) }
    var edgeRepeats by remember { mutableIntStateOf(0) }
    var wentBack by remember { mutableStateOf(false) }
    // After going back, focus lands on that row's last show, so holding on keeps moving back.
    var landRow by remember { mutableStateOf<Int?>(null) }
    val landRequester = remember { FocusRequester() }
    val landBlocks = landRow?.let { rows.getOrNull(it) }?.let { GuideLayout.blocks(it.programmes, windowStart, windowEnd, now).size } ?: 0
    LaunchedEffect(landRow, windowStart, landBlocks) {
        if (landRow == null || landBlocks == 0) return@LaunchedEffect
        withFrameNanos { }
        runCatching { landRequester.requestFocus() }
        landRow = null
    }
    val restoreRequester = remember { FocusRequester() }
    val restoreIndex = restoreFocusKey?.let { k -> rows.indexOfFirst { it.channel.key == k } }?.takeIf { it >= 0 }
    LaunchedEffect(restoreFocusKey, rows.size) {
        if (restoreFocusKey == null || rows.isEmpty()) return@LaunchedEffect
        if (restoreIndex != null) {
            if (listState.layoutInfo.visibleItemsInfo.none { it.index == restoreIndex }) listState.scrollToItem(restoreIndex)
            withFrameNanos { }
            runCatching { restoreRequester.requestFocus() }
        }
        onFocusRestored()
    }
    Column(
        modifier.fillMaxSize().onPreviewKeyEvent { e ->
            // Holding Right on the last show: a quick press does nothing there anyway, so no wait is needed.
            if (e.key == Key.DirectionRight && onGoForward != null && e.type == KeyEventType.KeyDown) {
                if (!atRightEdge) { rightRepeats = 0; return@onPreviewKeyEvent false }
                if (e.nativeKeyEvent.repeatCount == 0) rightRepeats = 0
                else if (++rightRepeats >= HOLD_REPEATS) {
                    rightRepeats = 0
                    landFirstRow = focusedRow
                    onGoForward()
                }
                return@onPreviewKeyEvent true
            }
            if (onGoBack == null || e.key != Key.DirectionLeft) return@onPreviewKeyEvent false
            when (e.type) {
                KeyEventType.KeyDown -> {
                    if (!atLeftEdge) { edgeRepeats = 0; return@onPreviewKeyEvent false }
                    if (e.nativeKeyEvent.repeatCount == 0) {
                        leftPending = true
                        wentBack = false
                        edgeRepeats = 0
                    } else if (++edgeRepeats >= HOLD_REPEATS) {
                        edgeRepeats = 0
                        leftPending = false
                        wentBack = true
                        landRow = focusedRow
                        onGoBack()
                    }
                    true
                }
                KeyEventType.KeyUp -> {
                    val plainLeft = leftPending && !wentBack && atLeftEdge
                    leftPending = false
                    edgeRepeats = 0
                    if (plainLeft) focusManager.moveFocus(FocusDirection.Left)
                    plainLeft || wentBack
                }
                else -> false
            }
        },
    ) {
        TimeRuler(windowStart, windowEnd, dayLabel)
        Spacer(Modifier.height(4.dp))
        LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            itemsIndexed(rows, key = { _, r -> r.channel.key }) { index, row ->
                GuideRow(
                    row, windowStart, windowEnd, now,
                    focusRequester = if (index == restoreIndex) restoreRequester else null,
                    lastRequester = if (index == landRow) landRequester else null,
                    firstRequester = if (index == landFirstRow) landFirstRequester else null,
                    onFocus = { p, edge, last ->
                        focusedRow = index
                        atLeftEdge = edge
                        atRightEdge = last
                        onShowFocus(index, p)
                    },
                    onClick = { p -> onShowClick(index, p) },
                    onChannelLongClick = { onChannelLongClick(index) },
                )
            }
        }
    }
}

@Composable
private fun TimeRuler(from: Long, to: Long, dayLabel: String) {
    Row(Modifier.fillMaxWidth().height(30.dp)) {
        Box(
            Modifier.width(LOGO_WIDTH.dp).fillMaxHeight().background(Color(0xFF1C1D21), RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center,
        ) { Text(dayLabel, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
        BoxWithConstraints(Modifier.fillMaxSize().padding(start = 4.dp)) {
            val width = maxWidth
            var t = from
            while (t < to) {
                val start = GuideLayout.fraction(t, from, to)
                val end = GuideLayout.fraction(t + 30 * 60_000L, from, to)
                Box(
                    Modifier.offset(x = width * start).width(width * (end - start) - 4.dp).fillMaxHeight()
                        .background(Color(0xFF1C1D21), RoundedCornerShape(4.dp))
                        .padding(start = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) { Text(timeFormat.format(Date(t)), style = MaterialTheme.typography.labelLarge) }
                t += 30 * 60_000L
            }
        }
    }
}

@Composable
private fun GuideRow(
    row: GuideRowModel,
    from: Long,
    to: Long,
    now: Long,
    onFocus: (GuideProgramme?, Boolean, Boolean) -> Unit,
    onClick: (GuideProgramme?) -> Unit,
    onChannelLongClick: () -> Unit,
    focusRequester: FocusRequester? = null,
    lastRequester: FocusRequester? = null,
    firstRequester: FocusRequester? = null,
) {
    val colors = MaterialTheme.colorScheme
    // Worked out once per row rather than every time the row is drawn.
    val blocks = remember(row.programmes, from, to, now) { GuideLayout.blocks(row.programmes, from, to, now) }
    val anyNow = blocks.any { it.isNow }
    Row(Modifier.fillMaxWidth().height(64.dp)) {
        Surface(
            onClick = { onClick(null) },
            onLongClick = onChannelLongClick,
            modifier = Modifier.width(LOGO_WIDTH.dp).fillMaxHeight()
                .then(if (focusRequester != null && !anyNow) Modifier.focusRequester(focusRequester) else Modifier)
                .then(if (lastRequester != null && blocks.isEmpty()) Modifier.focusRequester(lastRequester) else Modifier)
                .then(if (firstRequester != null && blocks.isEmpty()) Modifier.focusRequester(firstRequester) else Modifier)
                .onFocusChanged { if (it.isFocused) onFocus(null, true, blocks.isEmpty()) },
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(6.dp)),
        ) {
            ChannelLogo(row.channel.name, row.channel.logoUrl, Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)))
            if (row.favourite) Text("♥", color = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp))
            CatchupBadge(row.channel.archiveDays, Modifier.align(Alignment.BottomStart).padding(4.dp), compact = true)
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(start = 4.dp)) {
            val width = maxWidth
            if (blocks.isEmpty()) {
                Box(Modifier.fillMaxSize().background(colors.onSurface.copy(alpha = 0.06f), RoundedCornerShape(6.dp)).padding(start = 12.dp), contentAlignment = Alignment.CenterStart) {
                    Text("No guide information", style = MaterialTheme.typography.bodySmall)
                }
            }
            blocks.forEachIndexed { blockIndex, block ->
                val p = block.programme
                val replay = p.stop <= now && Catchup.available(row.channel.archiveDays, p.start, p.stop, now)
                val reminded = p.start in row.reminderStarts
                Surface(
                    onClick = { onClick(p) },
                    onLongClick = onChannelLongClick,
                    modifier = Modifier
                        .offset(x = width * block.startFraction)
                        .width(width * (block.endFraction - block.startFraction) - 4.dp)
                        .fillMaxHeight()
                        .then(if (focusRequester != null && block.isNow) Modifier.focusRequester(focusRequester) else Modifier)
                        .then(if (lastRequester != null && blockIndex == blocks.lastIndex) Modifier.focusRequester(lastRequester) else Modifier)
                        .then(if (firstRequester != null && blockIndex == 0) Modifier.focusRequester(firstRequester) else Modifier)
                        .onFocusChanged { if (it.isFocused) onFocus(p, blockIndex == 0, blockIndex == blocks.lastIndex) },
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(6.dp)),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = when {
                            block.isNow -> Color(0xFF34363C)
                            replay -> colors.tertiary.copy(alpha = 0.22f)
                            p.stop <= now -> colors.onSurface.copy(alpha = 0.05f)
                            else -> colors.onSurface.copy(alpha = 0.10f)
                        },
                        focusedContainerColor = Color.White,
                        focusedContentColor = Color.Black,
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                ) {
                    if (block.isNow) {
                        // A gold line along the bottom shows how far into the show it is.
                        val done = ((now - p.start).toFloat() / (p.stop - p.start).coerceAtLeast(1)).coerceIn(0f, 1f)
                        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(done).height(3.dp).background(colors.primary))
                    }
                    Column(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.Center) {
                        Text(p.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val left = (block.minutesLeft?.let { " · ${it}m left" } ?: "") +
                            (if (replay) " · Replay" else "") + (if (reminded) " · Reminder set" else "")
                        Text(
                            "${timeFormat.format(Date(p.start))} – ${timeFormat.format(Date(p.stop))}$left",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (now in from..to) {
                Box(
                    Modifier.offset(x = width * GuideLayout.fraction(now, from, to)).width(2.dp).fillMaxHeight().background(colors.primary)
                )
            }
        }
    }
}
