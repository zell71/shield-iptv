package io.github.zell71.shieldiptv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import io.github.zell71.shieldiptv.ui.common.LocalClock
import io.github.zell71.shieldiptv.ui.common.rememberClockFormat

/** A warm gold on charcoal, in the spirit of the big media apps on TV. */
private val Accent = Color(0xFFE5A00D)

private val ShieldColors = darkColorScheme(
    primary = Accent,
    onPrimary = Color.Black,
    background = Color(0xFF111214),
    onBackground = Color(0xFFEDEDED),
    surface = Color(0xFF1C1D21),
    onSurface = Color(0xFFEDEDED),
    surfaceVariant = Color(0xFF26282D),
    onSurfaceVariant = Color(0xFFB9BBC0),
)

@Composable
fun ShieldIptvTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalClock provides rememberClockFormat()) {
        MaterialTheme(colorScheme = ShieldColors, content = content)
    }
}
