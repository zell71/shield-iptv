package io.github.zell71.shieldiptv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import io.github.zell71.shieldiptv.ui.home.AppShell
import io.github.zell71.shieldiptv.ui.theme.ShieldIptvTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as ShieldApp).container
        if (savedInstanceState == null) container.refreshOnLaunch()
        setContent {
            CompositionLocalProvider(LocalAppContainer provides container) {
                ShieldIptvTheme {
                    AppShell()
                }
            }
        }
    }
}
