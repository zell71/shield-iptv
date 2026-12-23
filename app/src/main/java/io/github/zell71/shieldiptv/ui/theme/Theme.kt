package io.github.zell71.shieldiptv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

private val Accent = Color(0xFFE8553E)

private val ShieldColors = darkColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    background = Color(0xFF0B0C10),
    onBackground = Color(0xFFECECEC),
    surface = Color(0xFF14161C),
    onSurface = Color(0xFFECECEC),
)

@Composable
fun ShieldIptvTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = ShieldColors, content = content)
}
