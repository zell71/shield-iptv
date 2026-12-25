package io.github.zell71.shieldiptv.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text

/**
 * A row of tabs on a dark track, where the two states never look alike: the tab you're on is a
 * filled light pill with a soft glow, and the tab that's showing has a light outline. Coming back
 * to the row from below lands on the tab that's showing.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PillTabs(
    labels: List<String>,
    selectedIndex: Int,
    onClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onFocus: (Int) -> Unit = {},
    /** Screenshots only: draw this tab as if it had focus. */
    previewFocusedIndex: Int? = null,
) {
    val requesters = remember(labels.size) { List(labels.size) { FocusRequester() } }
    @Suppress("DEPRECATION")
    Row(
        modifier
            .focusProperties { enter = { requesters.getOrNull(selectedIndex) ?: FocusRequester.Default } }
            .focusGroup()
            .background(Color(0x8C000000), RoundedCornerShape(26.dp))
            .padding(5.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { i, label ->
            PillTab(
                label = label,
                selected = i == selectedIndex,
                forceFocused = i == previewFocusedIndex,
                onClick = { onClick(i) },
                onFocus = { onFocus(i) },
                modifier = Modifier.focusRequester(requesters[i]),
            )
        }
    }
}

/** The light fill for whatever has focus, and the outline for what's chosen. */
val FocusFill = Color(0xFFF2F2F2)
val ChosenOutline = Color(0xD9FFFFFF)

@Composable
fun PillTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocus: () -> Unit = {},
    forceFocused: Boolean = false,
    /** For a tab in a list down the side: squarer corners and the text to the left. */
    wide: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    val lit = focused || forceFocused
    val corner = RoundedCornerShape(if (wide) 10.dp else 20.dp)
    val outline = Border(BorderStroke(2.dp, ChosenOutline), shape = corner)
    Surface(
        onClick = onClick,
        modifier = modifier.onFocusChanged {
            focused = it.isFocused
            if (it.isFocused) onFocus()
        },
        shape = ClickableSurfaceDefaults.shape(corner),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (lit) FocusFill else Color.Transparent,
            contentColor = when {
                lit -> Color.Black
                selected -> Color.White
                else -> Color.White.copy(alpha = 0.7f)
            },
            focusedContainerColor = FocusFill,
            focusedContentColor = Color.Black,
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (selected && !lit) outline else Border.None,
            focusedBorder = Border.None,
        ),
        glow = ClickableSurfaceDefaults.glow(
            glow = if (forceFocused) Glow(Color(0x66FFFFFF), 10.dp) else Glow.None,
            focusedGlow = Glow(Color(0x66FFFFFF), 10.dp),
        ),
        scale = ClickableSurfaceDefaults.scale(scale = if (forceFocused) 1.03f else 1f, focusedScale = if (wide) 1.03f else 1.05f),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (selected || lit) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = if (wide) 11.dp else 8.dp),
        )
    }
}

/**
 * The same tabs in a list down the left, as a TV guide lays out its categories: the one you're on
 * is filled, the one that's showing is outlined, and coming back to the list lands on it.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SideTabs(
    labels: List<String>,
    selectedIndex: Int,
    onClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    previewFocusedIndex: Int? = null,
    /** Moves focus to this tab, then calls [onFocusMoved]. */
    moveFocusTo: Int? = null,
    onFocusMoved: () -> Unit = {},
) {
    val requesters = remember(labels.size) { List(labels.size) { FocusRequester() } }
    LaunchedEffect(moveFocusTo, labels.size) {
        requesters.getOrNull(moveFocusTo ?: return@LaunchedEffect)?.requestWhenReady()
        onFocusMoved()
    }
    @Suppress("DEPRECATION")
    Column(
        modifier
            // Without moveFocusTo here, a move to another tab would be sent to the one that's showing.
            .focusProperties { enter = { requesters.getOrNull(moveFocusTo ?: selectedIndex) ?: FocusRequester.Default } }
            .focusGroup()
            .background(Color(0x8C000000), RoundedCornerShape(14.dp))
            .padding(6.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        labels.forEachIndexed { i, label ->
            PillTab(
                label = label,
                selected = i == selectedIndex,
                forceFocused = i == previewFocusedIndex,
                onClick = { onClick(i) },
                wide = true,
                modifier = Modifier.fillMaxWidth().focusRequester(requesters[i]),
            )
        }
    }
}
