package io.github.zell71.shieldiptv.ui.common

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester

/**
 * The card you opened from a list, so focus goes back to it when you return. It's saved with the
 * list's scroll position. [row] tells the same title apart in two rows.
 */
@Stable
class OpenedCard(row: String? = null, card: String? = null) {
    var row by mutableStateOf(row)
        private set
    var card by mutableStateOf(card)
        private set
    internal val focus = FocusRequester()

    fun open(row: String, card: String) {
        this.row = row
        this.card = card
    }

    fun clear() {
        row = null
        card = null
    }

    fun isAt(row: String, card: String) = this.row == row && this.card == card

    companion object {
        val Saver = Saver<OpenedCard, List<String>>(
            save = { opened -> opened.row?.let { listOf(it, opened.card.orEmpty()) } ?: emptyList() },
            restore = { if (it.size == 2) OpenedCard(it[0], it[1]) else OpenedCard() },
        )
    }
}

/** With [cameBack] false you arrived from the menu, which keeps focus, so an older card is forgotten. */
@Composable
fun rememberOpenedCard(cameBack: Boolean): OpenedCard {
    val opened = rememberSaveable(saver = OpenedCard.Saver) { OpenedCard() }
    val returning = remember { cameBack }
    if (!returning) remember { opened.clear() }
    return opened
}

/** Marks the card that focus goes back to. */
fun Modifier.returnsFocus(opened: OpenedCard?, row: String, card: String): Modifier =
    if (opened != null && opened.isAt(row, card)) focusRequester(opened.focus) else this

/** Scrolls down to the opened card's row and focuses the card, once the rows have loaded. */
@Composable
fun ReturnToCard(opened: OpenedCard?, rows: List<String>, listState: LazyListState, offset: Int = 0) {
    val index = opened?.row?.let { rows.indexOf(it) } ?: -1
    // Only for the card that was open when the list appeared, not for the one being opened now.
    val returning = remember { opened?.row != null }
    LaunchedEffect(index >= 0) {
        if (!returning || opened == null || index < 0) return@LaunchedEffect
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == index + offset }) listState.scrollToItem(index + offset)
        opened.focus.requestWhenReady(1_000)
    }
}

/** Brings the opened card into view within its row. */
@Composable
fun ReturnWithinRow(opened: OpenedCard?, row: String, cards: List<String>, rowState: LazyListState) {
    LaunchedEffect(Unit) {
        val index = opened?.takeIf { it.row == row }?.let { cards.indexOf(it.card) } ?: return@LaunchedEffect
        if (index >= 0 && rowState.layoutInfo.visibleItemsInfo.none { it.index == index }) rowState.scrollToItem(index)
    }
}

/** The same for a grid. With nothing to go back to, focus starts on the first card. */
@Composable
fun ReturnToGridCard(opened: OpenedCard, cards: List<String>, gridState: LazyGridState, first: FocusRequester) {
    LaunchedEffect(Unit) {
        val index = opened.card?.let { cards.indexOf(it) } ?: -1
        if (index < 0) {
            first.requestWhenReady(1_000)
        } else {
            if (gridState.layoutInfo.visibleItemsInfo.none { it.index == index }) gridState.scrollToItem(index)
            opened.focus.requestWhenReady(1_000)
        }
    }
}
