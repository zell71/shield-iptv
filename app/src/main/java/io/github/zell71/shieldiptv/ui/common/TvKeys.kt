package io.github.zell71.shieldiptv.ui.common

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

val KeyEvent.isOk: Boolean
    get() = key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter

/**
 * For a panel that opens while OK may still be held, as after holding OK on a channel. Remotes keep
 * sending OK while it's held and send its release last; without this the panel's first item would
 * get them and be picked when you let go. A fresh press after the panel opens goes through.
 */
fun Modifier.ignoreHeldOk(): Modifier = composed {
    var armed by remember { mutableStateOf(false) }
    onPreviewKeyEvent { e ->
        when {
            armed -> false
            !e.isOk -> { armed = true; false }
            e.type == KeyEventType.KeyUp -> { armed = true; true }
            e.nativeKeyEvent.repeatCount > 0 -> true
            else -> { armed = true; false }
        }
    }
}
