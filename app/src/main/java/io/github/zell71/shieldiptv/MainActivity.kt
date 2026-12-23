package io.github.zell71.shieldiptv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import io.github.zell71.shieldiptv.ui.home.AppShell
import io.github.zell71.shieldiptv.ui.theme.ShieldIptvTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ShieldIptvTheme {
                AppShell()
            }
        }
    }
}
