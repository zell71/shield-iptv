package io.github.zell71.shieldiptv.ui.account

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import io.github.zell71.shieldiptv.LocalAppContainer
import kotlinx.coroutines.launch

@Composable
fun AccountScreen(onDone: () -> Unit) {
    val sync = LocalAppContainer.current.sync
    val state by sync.state.collectAsState()
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onDone)
    AccountContent(
        state,
        AccountActions(
            signIn = sync::startSignIn,
            cancelSignIn = sync::cancelSignIn,
            submitPassphrase = sync::submitPassphrase,
            startOver = sync::startOver,
            syncNow = { scope.launch { sync.syncNow() } },
            setSyncOn = sync::setSyncOn,
            restore = sync::restore,
            signOut = sync::signOut,
            done = onDone,
        ),
    )
}
