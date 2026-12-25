package io.github.zell71.shieldiptv.ui.common

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Writes times the way the TV is set to show them: "7:30 PM" or "19:30". */
@Immutable
data class ClockFormat(val is24Hour: Boolean) {
    private val timePattern = DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a", Locale.getDefault())
    private val dayPattern = DateTimeFormatter.ofPattern("EEE d MMM, " + if (is24Hour) "HH:mm" else "h:mm a", Locale.getDefault())

    fun time(at: Long): String = timePattern.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))

    /** With the day: "Wed 23 Dec, 7:30 PM". */
    fun dayAndTime(at: Long): String = dayPattern.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))
}

/** Every time on screen goes through this, so they all follow the TV's setting together. */
val LocalClock = staticCompositionLocalOf { ClockFormat(is24Hour = false) }

/** The TV's setting, looked at again whenever you come back to the app. */
@Composable
fun rememberClockFormat(): ClockFormat {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var format by remember { mutableStateOf(ClockFormat(DateFormat.is24HourFormat(context))) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) format = ClockFormat(DateFormat.is24HourFormat(context))
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return format
}
