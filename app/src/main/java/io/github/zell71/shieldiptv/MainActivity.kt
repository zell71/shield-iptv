package io.github.zell71.shieldiptv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import io.github.zell71.shieldiptv.ui.shell.AppShell
import io.github.zell71.shieldiptv.ui.theme.ShieldIptvTheme

class MainActivity : ComponentActivity() {
    private val container get() = (application as ShieldApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) container.refreshOnLaunch()
        setContent {
            CompositionLocalProvider(LocalAppContainer provides container) {
                ShieldIptvTheme {
                    AppShell(onQuit = ::finish)
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // Leaving the app stops the stream, so it doesn't keep using a connection in the background.
        if (!isChangingConfigurations) container.playback.stop()
    }
}
