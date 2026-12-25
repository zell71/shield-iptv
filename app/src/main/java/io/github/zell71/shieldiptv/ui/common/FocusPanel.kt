package io.github.zell71.shieldiptv.ui.common

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A menu or a question drawn over the screen. Focus moves into it when it opens, onto the item that
 * was given [start], and the arrows can't leave it. Whoever opened it puts focus back when it closes.
 */
@Composable
fun FocusPanel(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** Focus moves to the start again when this changes, such as when a menu turns into a form. */
    page: Any = Unit,
    start: FocusRequester = remember { FocusRequester() },
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.(start: FocusRequester) -> Unit,
) {
    BackHandler(onBack = onBack)
    LaunchedEffect(page) { start.requestWhenReady() }
    Column(modifier.keepFocusInside(), verticalArrangement, horizontalAlignment) { content(start) }
}

/** The arrows, and Tab on a keyboard, stay within this. Focus can still be moved out on purpose. */
fun Modifier.keepFocusInside(): Modifier = this
    .focusProperties { onExit = { if (requestedFocusDirection in REMOTE_MOVES) cancelFocusChange() } }
    .focusGroup()

private val REMOTE_MOVES = setOf(
    FocusDirection.Up, FocusDirection.Down, FocusDirection.Left, FocusDirection.Right, FocusDirection.Next, FocusDirection.Previous,
)

/**
 * Asks for focus as soon as the item is on screen, which can be a few frames after it's first drawn.
 * Returns false if it never appeared.
 */
suspend fun FocusRequester.requestWhenReady(waitMs: Long = 600): Boolean = withTimeoutOrNull(waitMs) {
    withFrameNanos { }
    // It throws while no item holds this requester yet.
    while (runCatching { requestFocus() }.isFailure) withFrameNanos { }
    true
} ?: false
