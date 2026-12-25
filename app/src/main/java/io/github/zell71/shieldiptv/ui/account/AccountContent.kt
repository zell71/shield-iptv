package io.github.zell71.shieldiptv.ui.account

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import io.github.zell71.shieldiptv.data.sync.ProfileCrypto
import io.github.zell71.shieldiptv.data.sync.ProfileStore
import io.github.zell71.shieldiptv.data.sync.SyncPhase
import io.github.zell71.shieldiptv.data.sync.SyncUiState
import io.github.zell71.shieldiptv.ui.common.ClockFormat
import io.github.zell71.shieldiptv.ui.common.FormField
import io.github.zell71.shieldiptv.ui.common.LocalClock

data class AccountActions(
    val signIn: () -> Unit = {},
    val cancelSignIn: () -> Unit = {},
    val submitPassphrase: (passphrase: String, confirm: String?) -> Unit = { _, _ -> },
    val startOver: () -> Unit = {},
    val syncNow: () -> Unit = {},
    val setSyncOn: (Boolean) -> Unit = {},
    val restore: (Long) -> Unit = {},
    val signOut: (removeFromTv: Boolean) -> Unit = {},
    val done: () -> Unit = {},
)

/** Settings > Account: sign in with a code like Plex, set the sync passphrase, and manage sync. */
@Composable
fun AccountContent(
    state: SyncUiState,
    actions: AccountActions,
    now: Long = System.currentTimeMillis(),
    startSigningOut: Boolean = false,
    startForgot: Boolean = false,
) {
    Column(Modifier.fillMaxSize().padding(end = 24.dp)) {
        when (state.phase) {
            SyncPhase.Loading -> Body("Getting your account ready...")
            SyncPhase.NotConfigured -> NotConfigured(actions)
            SyncPhase.SignedOut -> SignedOut(state, actions)
            SyncPhase.ShowingCode -> ShowingCode(state, actions)
            SyncPhase.Passphrase -> Passphrase(state, actions, startForgot)
            SyncPhase.Ready -> Ready(state, actions, now, startSigningOut)
        }
    }
}

@Composable
private fun Title(text: String) {
    Text(text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun Body(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f))
}

@Composable
private fun Point(text: String) {
    Row(Modifier.padding(vertical = 3.dp)) {
        Text("•", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.width(22.dp))
        Body(text)
    }
}

@Composable
private fun Notes(state: SyncUiState) {
    state.busy?.let {
        Spacer(Modifier.height(10.dp))
        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
    }
    state.error?.let {
        Spacer(Modifier.height(10.dp))
        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun NotConfigured(actions: AccountActions) {
    Title("Sign in and sync")
    Body("Sign-in isn't set up in this build yet. It needs a free Google Cloud sign-in client, and the steps are in the project's setup guide.")
    Spacer(Modifier.height(8.dp))
    Body("Everything else works without it, and your settings stay on this TV.")
    Spacer(Modifier.height(20.dp))
    OutlinedButton(onClick = actions.done) { Text("Back") }
}

@Composable
private fun SignedOut(state: SyncUiState, actions: AccountActions) {
    Title("Sign in to keep your settings on every TV")
    Point("Your playlists, favourites, groups, menu, Home rows, hidden categories, reminders and what you've watched follow you to any TV you sign in on.")
    Point("They're encrypted on this TV with a passphrase only you know, then kept in a hidden folder in your own Google Drive. Google can't read them.")
    Point("The app can see that folder and your email address, and nothing else in your Google account.")
    Point("Each person signs in with their own Google account and gets their own settings.")
    Point("Without signing in, everything stays on this TV and the app works just the same.")
    Spacer(Modifier.height(20.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Button(onClick = actions.signIn, enabled = state.busy == null) { Text("Sign in with Google") }
        OutlinedButton(onClick = actions.done) { Text("Not now") }
    }
    Notes(state)
}

@Composable
private fun ShowingCode(state: SyncUiState, actions: AccountActions) {
    val url = state.verificationUrl ?: "https://www.google.com/device"
    Title("Sign in with Google")
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(48.dp)) {
        Column(Modifier.weight(1f)) {
            Body("On your phone or computer, go to")
            Spacer(Modifier.height(6.dp))
            Text(url.removePrefix("https://").removePrefix("www."), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(18.dp))
            Body("and enter this code:")
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                    .padding(horizontal = 28.dp, vertical = 14.dp)
            ) {
                Text(
                    state.userCode ?: "",
                    fontSize = 52.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, letterSpacing = 6.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(18.dp))
            Body("Choose your Google account and allow access. This TV signs in by itself a few seconds later.")
            state.codeExpiresAt?.let {
                Spacer(Modifier.height(6.dp))
                Text("The code works until ${LocalClock.current.time(it)}.", style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(20.dp))
            OutlinedButton(onClick = actions.cancelSignIn) { Text("Cancel") }
            Notes(state)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            QrCode(url, Modifier.size(260.dp))
            Spacer(Modifier.height(10.dp))
            Text("Or scan this to open the page", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Passphrase(state: SyncUiState, actions: AccountActions, startForgot: Boolean) {
    var passphrase by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var forgot by remember { mutableStateOf(startForgot) }
    val email = state.email?.let { " as $it" } ?: ""

    Column(Modifier.width(760.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.existingProfile) {
            Title("Enter your sync passphrase")
            Body("You're signed in$email, and your settings are saved in your Google Drive. Enter the passphrase you set on your other TV to unlock them here.")
            if (forgot) {
                Body("Nobody can open the saved settings without the passphrase, not even Google. You can delete them and start a new profile. The settings on this TV stay.")
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Button(onClick = { forgot = false; actions.startOver() }, enabled = state.busy == null) { Text("Delete saved settings and start over") }
                    OutlinedButton(onClick = { forgot = false }) { Text("Cancel") }
                }
            } else {
                FormField("Sync passphrase", passphrase, { passphrase = it }, secret = true)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Button(onClick = { actions.submitPassphrase(passphrase, null) }, enabled = passphrase.isNotEmpty() && state.busy == null) {
                        Text("Unlock")
                    }
                    OutlinedButton(onClick = { forgot = true }) { Text("Forgot it?") }
                    OutlinedButton(onClick = { actions.signOut(false) }) { Text("Sign out") }
                }
            }
        } else {
            Title("Make a sync passphrase")
            Body("You're signed in$email. Your settings are locked with this passphrase before they leave this TV, and it's never sent anywhere.")
            Body("You'll type it once on each TV you sign in on. If it's forgotten, the saved settings can't be opened, so pick a few words you'll remember.")
            FormField("New passphrase, at least ${ProfileCrypto.MIN_PASSPHRASE} characters", passphrase, { passphrase = it }, secret = true)
            FormField("Type it again", confirm, { confirm = it }, secret = true)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button(onClick = { actions.submitPassphrase(passphrase, confirm) }, enabled = passphrase.isNotEmpty() && confirm.isNotEmpty() && state.busy == null) {
                    Text("Save and turn on sync")
                }
                OutlinedButton(onClick = { actions.signOut(false) }) { Text("Sign out") }
            }
        }
        Notes(state)
    }
}

@Composable
private fun Ready(state: SyncUiState, actions: AccountActions, now: Long, startSigningOut: Boolean) {
    var signingOut by remember { mutableStateOf(startSigningOut) }
    val clock = LocalClock.current
    Title("Signed in as ${state.email ?: "your Google account"}")
    val synced = state.lastSyncAt?.let { "last synced ${ago(it, now, clock)}" } ?: "not synced yet"
    Body(if (state.syncOn) "Sync is on, $synced." else "Sync is paused, $synced. Changes stay on this TV until you turn it back on.")
    Spacer(Modifier.height(6.dp))
    Text(
        "Encrypted on this TV before upload. Google only holds scrambled data in a hidden folder of your Drive.",
        style = MaterialTheme.typography.bodySmall,
    )
    Spacer(Modifier.height(18.dp))
    if (signingOut) {
        Body("Signing out stops sync on this TV and deletes its copy of your sync key. Your saved settings stay in your Google Drive for your other TVs.")
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(onClick = { signingOut = false; actions.signOut(false) }) { Text("Sign out, keep this TV's playlists") }
            OutlinedButton(onClick = { signingOut = false; actions.signOut(true) }) { Text("Sign out and remove my playlists from this TV") }
            OutlinedButton(onClick = { signingOut = false }) { Text("Cancel") }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(onClick = actions.syncNow, enabled = state.busy == null && state.syncOn) { Text("Sync now") }
            OutlinedButton(onClick = { actions.setSyncOn(!state.syncOn) }) { Text(if (state.syncOn) "Pause sync" else "Turn sync back on") }
            OutlinedButton(onClick = { signingOut = true }) { Text("Sign out") }
            OutlinedButton(onClick = actions.done) { Text("Done") }
        }
    }
    Notes(state)
    if (state.versions.isNotEmpty()) {
        Spacer(Modifier.height(24.dp))
        Text("Saved copies in your Google Drive", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "Up to ${ProfileStore.KEEP_VERSIONS} copies are kept. Restoring one puts it on this TV and your other TVs.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(state.versions.size) { i ->
                val savedAt = state.versions[i]
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(clock.dayAndTime(savedAt) + if (i == 0) "  (newest)" else "", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.width(340.dp))
                    if (i > 0) OutlinedButton(onClick = { actions.restore(savedAt) }, enabled = state.busy == null) { Text("Restore") }
                }
            }
        }
    }
}

/** A QR code drawn square by square, black on white so phone cameras read it. */
@Composable
fun QrCode(text: String, modifier: Modifier = Modifier) {
    val matrix = remember(text) {
        QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 2))
    }
    Canvas(modifier.clip(RoundedCornerShape(10.dp)).background(Color.White)) {
        val cells = matrix.width
        val cell = size.minDimension / cells
        for (y in 0 until cells) for (x in 0 until cells) {
            if (matrix.get(x, y)) drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
        }
    }
}

private fun ago(at: Long, now: Long, clock: ClockFormat): String {
    val minutes = ((now - at) / 60_000L).coerceAtLeast(0)
    return when {
        minutes < 1 -> "just now"
        minutes == 1L -> "a minute ago"
        minutes < 60 -> "$minutes minutes ago"
        minutes < 120 -> "an hour ago"
        minutes < 24 * 60 -> "${minutes / 60} hours ago"
        else -> "on " + clock.dayAndTime(at)
    }
}
