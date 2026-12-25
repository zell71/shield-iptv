package io.github.zell71.shieldiptv.data.sync

import android.content.Context
import android.util.Base64
import androidx.room.InvalidationTracker
import io.github.zell71.shieldiptv.data.db.AppDatabase
import io.github.zell71.shieldiptv.data.prefs.UiPrefs
import io.github.zell71.shieldiptv.data.secure.SecretVault
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/** Loading only lasts a moment at launch, while the saved sign-in is unlocked. */
enum class SyncPhase { Loading, NotConfigured, SignedOut, ShowingCode, Passphrase, Ready }

/** What Settings > Account shows. Holds no secrets: no tokens, no passphrase, no key. */
data class SyncUiState(
    val phase: SyncPhase,
    val email: String? = null,
    val userCode: String? = null,
    val verificationUrl: String? = null,
    val codeExpiresAt: Long? = null,
    /** True when this Google account already has a profile, so the passphrase is entered, not made. */
    val existingProfile: Boolean = false,
    val busy: String? = null,
    val error: String? = null,
    val syncOn: Boolean = true,
    val lastSyncAt: Long? = null,
    /** Save times of the copies kept in Google Drive, newest first. */
    val versions: List<Long> = emptyList(),
)

/**
 * Sign-in and settings sync. Signed out (the default), nothing leaves the TV and the app works fully.
 * Signed in, this TV's settings are encrypted with a key from your passphrase and kept in your own
 * Google Drive's hidden app folder, and other TVs signed in to the same account pick them up.
 */
class SyncManager(
    context: Context,
    private val db: AppDatabase,
    private val uiPrefs: UiPrefs,
    private val secrets: SecretVault,
    private val auth: GoogleAuthClient,
    private val http: okhttp3.OkHttpClient,
    private val bridge: ProfileBridge,
    private val scope: CoroutineScope,
    private val afterApply: (refresh: List<Long>) -> Unit,
) {
    private val prefs = context.getSharedPreferences(SyncMarks.PREFS, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Mutex()
    private val _state = MutableStateFlow(SyncUiState(SyncPhase.Loading))
    val state: StateFlow<SyncUiState> = _state.asStateFlow()

    private var pollJob: Job? = null
    private val started = CompletableDeferred<Unit>()
    private val afterChange = Debouncer(scope, CHANGE_DELAY_MS) { syncIfChanged() }
    @Volatile private var access: GoogleTokens? = null

    /**
     * Unlocks the saved sign-in, then watches for changes to synced settings and syncs a minute after the
     * last one. All in the background, because the Keystore and the database are both slow to open.
     */
    fun start() {
        scope.launch {
            try {
                _state.value = initialState()
            } finally {
                started.complete(Unit)
            }
            db.invalidationTracker.addObserver(object : InvalidationTracker.Observer(WATCHED_TABLES) {
                override fun onInvalidated(tables: Set<String>) = changed()
            })
            uiPrefs.state.drop(1).collect { changed() }
        }
    }

    /** Called on launch: pulls anything changed on another TV. */
    fun syncOnLaunch() {
        scope.launch {
            started.await()
            if (_state.value.phase == SyncPhase.Ready && _state.value.syncOn) syncNow()
        }
    }

    /** Something synced changed on this TV (Room tables are watched; other callers use this directly). */
    fun changed() {
        if (_state.value.phase == SyncPhase.Ready) afterChange.poke()
    }

    private suspend fun syncIfChanged() {
        val now = System.currentTimeMillis()
        val anyChanged = try {
            lock.withLock { _state.value.phase == SyncPhase.Ready && noteChanges(bridge.snapshot(now), now) }
        } catch (e: UnreadableLoginException) {
            _state.update { it.copy(error = friendly(e)) }
            false
        }
        if (anyChanged && _state.value.syncOn) syncNow()
    }

    // ---- Signing in ----

    fun startSignIn() {
        if (!auth.isConfigured) return
        pollJob?.cancel()
        pollJob = scope.launch {
            started.await()
            _state.update { it.copy(busy = "Asking Google for a code...", error = null) }
            val code = try {
                auth.requestCode()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(phase = SyncPhase.SignedOut, busy = null, error = friendly(e)) }
                return@launch
            }
            _state.update {
                it.copy(phase = SyncPhase.ShowingCode, busy = null, userCode = code.userCode,
                    verificationUrl = code.verificationUrl, codeExpiresAt = code.expiresAt)
            }
            var interval = code.intervalSeconds
            while (System.currentTimeMillis() < code.expiresAt) {
                delay(interval * 1000L)
                val result = try { auth.poll(code) } catch (e: IOException) { TokenPoll.Pending }
                when (result) {
                    TokenPoll.Pending -> Unit
                    TokenPoll.SlowDown -> interval += 5
                    TokenPoll.Denied -> return@launch signedOut("Sign-in was declined on the phone.")
                    TokenPoll.Expired -> return@launch signedOut("The code ran out before it was used. Try again.")
                    is TokenPoll.Failed -> return@launch signedOut(result.message)
                    // Saving the sign-in uses the Keystore, which fails in its own ways on some TVs.
                    is TokenPoll.Granted -> return@launch try {
                        granted(result.tokens)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        signedOut(friendly(e))
                    }
                }
            }
            signedOut("The code ran out before it was used. Try again.")
        }
    }

    fun cancelSignIn() {
        pollJob?.cancel()
        _state.value = SyncUiState(SyncPhase.SignedOut)
    }

    private suspend fun granted(tokens: GoogleTokens) {
        if (tokens.scopes.isNotEmpty() && GoogleScopes.DRIVE_APPDATA !in tokens.scopes) {
            auth.revoke(tokens.refreshToken ?: tokens.accessToken)
            return signedOut("Google didn't give the app its Drive folder. Sign in again and tick the box for it on your phone.")
        }
        val refresh = tokens.refreshToken ?: return signedOut("Google didn't send a lasting sign-in. Try again.")
        val account = try {
            GoogleAuthParser.account(tokens.idToken ?: throw GoogleAuthException("Google's reply had no ID token"))
        } catch (e: IOException) {
            return signedOut(friendly(e))
        }
        secrets.putText(REFRESH, refresh)
        secrets.putText(ACCOUNT_ID, account.subject)
        secrets.putText(EMAIL, account.email)
        access = tokens
        prefs.edit().putBoolean(SIGNED_IN, true).apply()
        val existing = runCatching { store().versions().isNotEmpty() }.getOrDefault(false)
        _state.value = SyncUiState(SyncPhase.Passphrase, email = account.email, existingProfile = existing)
    }

    // ---- The passphrase ----

    /**
     * Checks the passphrase against the saved profile, or sets up a new one. The key it makes goes into
     * the Android Keystore; the passphrase itself isn't kept.
     */
    fun submitPassphrase(passphrase: String, confirm: String?) {
        scope.launch {
            val chars = passphrase.toCharArray()
            try {
                lock.withLock { setUpKey(chars, confirm) }
            } finally {
                chars.fill(' ')
            }
            if (_state.value.phase == SyncPhase.Ready) syncNow()
        }
    }

    private suspend fun setUpKey(chars: CharArray, confirm: String?) {
        val accountId = secrets.getText(ACCOUNT_ID) ?: return signedOut("Sign in again.")
        _state.update { it.copy(busy = "Checking your passphrase. This takes a few seconds.", error = null) }
        try {
            val latest = store().versions().firstOrNull()
            val (params, raw) = if (latest != null) {
                val bytes = store().read(latest)
                val params = ProfileCrypto.params(bytes)
                val raw = withContext(Dispatchers.Default) { ProfileCrypto.derive(chars, params) }
                try {
                    ProfileCrypto.open(RawAeadKey(raw), bytes, accountId)
                } catch (e: WrongPassphraseException) {
                    raw.fill(0)
                    _state.update { it.copy(busy = null, existingProfile = true, error = "That passphrase doesn't match the one set for this account.") }
                    return
                }
                params to raw
            } else {
                passphraseProblem(chars, confirm)?.let { msg -> _state.update { it.copy(busy = null, existingProfile = false, error = msg) }; return }
                val params = ProfileCrypto.newParams()
                params to withContext(Dispatchers.Default) { ProfileCrypto.derive(chars, params) }
            }
            KeystoreAeadKey.import(raw)
            saveParams(params)
            clearSyncMarks()
            prefs.edit().putBoolean(SYNC_ON, true).apply()
            _state.value = SyncUiState(SyncPhase.Ready, email = secrets.getText(EMAIL), syncOn = true, busy = "Syncing...")
        } catch (e: CancellationException) {
            throw e
        } catch (e: SignedOutException) {
            signedOut(friendly(e))
        } catch (e: OutOfMemoryError) {
            // Stretching the passphrase takes 64 MB at once, which a small TV may not have free.
            _state.update { it.copy(busy = null, error = "This TV ran out of memory. Close other apps, restart it and try again.") }
        } catch (e: Exception) {
            _state.update { it.copy(busy = null, error = friendly(e)) }
        }
    }

    /** Forgot the passphrase: deletes the saved profile from Google Drive, so a new one can be set. */
    fun startOver() {
        scope.launch {
            _state.update { it.copy(busy = "Removing the old profile from your Google Drive...", error = null) }
            try {
                store().deleteAll()
                _state.update { it.copy(busy = null, existingProfile = false) }
            } catch (e: Exception) {
                _state.update { it.copy(busy = null, error = friendly(e)) }
            }
        }
    }

    // ---- Syncing ----

    fun setSyncOn(on: Boolean) {
        prefs.edit().putBoolean(SYNC_ON, on).apply()
        _state.update { it.copy(syncOn = on) }
        if (on) scope.launch { syncNow() }
    }

    /** One full sync: read the newest saved copy, merge, apply what's new here, upload what's new here. */
    suspend fun syncNow() {
        if (_state.value.phase != SyncPhase.Ready) return
        lock.withLock {
            // Signing out while this waited for the lock is no reason to ask for a sign-in.
            if (_state.value.phase != SyncPhase.Ready) return@withLock
            val accountId = secrets.getText(ACCOUNT_ID) ?: return@withLock signedOut("Sign in again.")
            _state.update { it.copy(busy = "Syncing...", error = null) }
            val now = System.currentTimeMillis()
            try {
                val store = store()
                val versions = store.versions()
                val remote = versions.firstOrNull()?.let { decode(store.read(it), accountId) }
                val local = bridge.snapshot(now)
                noteChanges(local, now)
                val result = ProfileMerge.merge(local, stamps(), base(), remote, now)
                if (result.applyLocally.isNotEmpty()) afterApply(bridge.apply(result.applyLocally))
                result.upload?.let { profile ->
                    val savedAt = ProfileNames.nextTime(now, versions)
                    store.save(seal(profile.copy(savedAt = savedAt), accountId), savedAt)
                }
                saveBase(result.newBase)
                saveSeen(bridge.snapshot(now).mapValues { SectionCodec.hash(it.value) })
                prefs.edit().putLong(LAST_SYNC, now).apply()
                val kept = if (result.upload != null) runCatching { store.versions() }.getOrDefault(versions) else versions
                _state.update { it.copy(busy = null, lastSyncAt = now, versions = kept.map { v -> v.savedAt }) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: WrongPassphraseException) {
                KeystoreAeadKey.delete()
                _state.value = SyncUiState(SyncPhase.Passphrase, email = secrets.getText(EMAIL), existingProfile = true,
                    error = "The passphrase was changed on another TV. Enter the new one.")
            } catch (e: SignedOutException) {
                signedOut(friendly(e))
            } catch (e: Exception) {
                _state.update { it.copy(busy = null, error = friendly(e)) }
            }
        }
    }

    /** Puts an older saved copy back on this TV, then saves it as the newest so other TVs get it too. */
    fun restore(savedAt: Long) {
        scope.launch {
            lock.withLock {
                val accountId = secrets.getText(ACCOUNT_ID) ?: return@withLock
                _state.update { it.copy(busy = "Restoring the copy you picked...", error = null) }
                try {
                    val store = store()
                    val versions = store.versions()
                    val version = versions.firstOrNull { it.savedAt == savedAt }
                        ?: throw DriveException("That copy is no longer in your Google Drive")
                    val profile = decode(store.read(version), accountId)
                    val now = System.currentTimeMillis()
                    afterApply(bridge.apply(profile.sections.mapValues { it.value.data }))
                    val nextTime = ProfileNames.nextTime(now, versions)
                    val fresh = Profile(savedAt = nextTime, sections = profile.sections.mapValues { Section(now, it.value.data) })
                    store.save(seal(fresh, accountId), nextTime)
                    saveBase(fresh.sections.mapValues { SectionCodec.hash(it.value.data) })
                    saveSeen(bridge.snapshot(now).mapValues { SectionCodec.hash(it.value) })
                    _state.update { it.copy(busy = null, lastSyncAt = now, versions = store.versions().map { v -> v.savedAt }) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SignedOutException) {
                    signedOut(friendly(e))
                } catch (e: Exception) {
                    _state.update { it.copy(busy = null, error = friendly(e)) }
                }
            }
        }
    }

    // ---- Signing out ----

    /**
     * Ends this TV's sign-in: Google's access is revoked, the sync key is deleted from the Keystore and
     * the tokens are wiped. With [removeFromTv], your playlists and their logins go from this TV too.
     */
    fun signOut(removeFromTv: Boolean) {
        scope.launch {
            lock.withLock {
                afterChange.cancel()
                secrets.getText(REFRESH)?.let { auth.revoke(it) }
                forget()
                if (removeFromTv) bridge.clearAll()
                _state.value = SyncUiState(if (auth.isConfigured) SyncPhase.SignedOut else SyncPhase.NotConfigured)
            }
        }
    }

    private fun signedOut(message: String) {
        forget()
        _state.value = SyncUiState(SyncPhase.SignedOut, error = message)
    }

    private fun forget() {
        access = null
        KeystoreAeadKey.delete()
        secrets.putText(REFRESH, null)
        secrets.putText(ACCOUNT_ID, null)
        secrets.putText(EMAIL, null)
        prefs.edit().clear().apply()
    }

    // ---- Helpers ----

    private fun initialState(): SyncUiState {
        if (!auth.isConfigured) return SyncUiState(SyncPhase.NotConfigured)
        val email = secrets.getText(EMAIL)
        if (!prefs.getBoolean(SIGNED_IN, false) || email == null) return SyncUiState(SyncPhase.SignedOut)
        if (!KeystoreAeadKey.exists() || loadParams() == null) return SyncUiState(SyncPhase.Passphrase, email = email, existingProfile = true)
        return SyncUiState(
            SyncPhase.Ready, email = email, syncOn = prefs.getBoolean(SYNC_ON, true),
            lastSyncAt = prefs.getLong(LAST_SYNC, 0L).takeIf { it > 0 },
        )
    }

    private fun store() = DriveProfileStore(http, accessToken = { accessToken() }, dropAccessToken = { access = null })

    private suspend fun accessToken(): String {
        access?.takeIf { it.expiresAt > System.currentTimeMillis() }?.let { return it.accessToken }
        val refresh = secrets.getText(REFRESH) ?: throw SignedOutException()
        return auth.refresh(refresh).also { access = it }.accessToken
    }

    private fun decode(bytes: ByteArray, accountId: String): Profile {
        val params = loadParams() ?: throw WrongPassphraseException()
        // A different salt means the passphrase was set again elsewhere.
        if (ProfileCrypto.params(bytes) != params) throw WrongPassphraseException()
        val plain = ProfileCrypto.open(KeystoreAeadKey(), bytes, accountId)
        val profile = json.decodeFromString(Profile.serializer(), plain.decodeToString())
        if (profile.format > Profile.FORMAT) {
            throw BadProfileException("This profile was saved by a newer version of the app. Update this TV first.")
        }
        return profile
    }

    private fun seal(profile: Profile, accountId: String): ByteArray {
        val params = loadParams() ?: throw WrongPassphraseException()
        return ProfileCrypto.seal(KeystoreAeadKey(), params, accountId, json.encodeToString(Profile.serializer(), profile).toByteArray())
    }

    /** Stamps each part whose fingerprint changed since it was last seen. Returns whether any did. */
    private fun noteChanges(snapshot: Map<String, kotlinx.serialization.json.JsonElement>, now: Long): Boolean {
        val edit = prefs.edit()
        var any = false
        snapshot.forEach { (name, element) ->
            val hash = SectionCodec.hash(element)
            if (prefs.getString(SEEN + name, null) != hash) {
                edit.putString(SEEN + name, hash).putLong(STAMP + name, now)
                any = true
            }
        }
        edit.apply()
        return any
    }

    private fun stamps(): Map<String, Long> =
        Sections.all.mapNotNull { n -> prefs.getLong(STAMP + n, 0L).takeIf { it > 0 }?.let { n to it } }.toMap()

    private fun base(): Map<String, String> = Sections.all.mapNotNull { n -> prefs.getString(BASE + n, null)?.let { n to it } }.toMap()

    private fun saveBase(hashes: Map<String, String>) {
        val edit = prefs.edit()
        hashes.forEach { (n, h) -> edit.putString(BASE + n, h) }
        edit.apply()
    }

    private fun saveSeen(hashes: Map<String, String>) {
        val edit = prefs.edit()
        hashes.forEach { (n, h) -> edit.putString(SEEN + n, h) }
        edit.apply()
    }

    /** A new key starts a first sync again, which combines lists rather than replacing them. */
    private fun clearSyncMarks() {
        val edit = prefs.edit()
        Sections.all.forEach { edit.remove(BASE + it) }
        edit.apply()
    }

    private fun saveParams(p: KeyParams) {
        prefs.edit()
            .putInt(KDF_M, p.memoryKiB).putInt(KDF_T, p.iterations).putInt(KDF_P, p.parallelism)
            .putString(KDF_SALT, Base64.encodeToString(p.salt, Base64.NO_WRAP))
            .apply()
    }

    private fun loadParams(): KeyParams? {
        val salt = prefs.getString(KDF_SALT, null) ?: return null
        return KeyParams(prefs.getInt(KDF_M, 0), prefs.getInt(KDF_T, 0), prefs.getInt(KDF_P, 1), Base64.decode(salt, Base64.NO_WRAP))
    }

    private fun friendly(e: Exception): String = when (e) {
        is SignedOutException, is GoogleAuthException, is DriveException, is BadProfileException, is UnreadableLoginException -> e.message ?: "Something went wrong"
        is IOException -> "Couldn't reach Google. Check the internet connection and try again."
        else -> "Something went wrong with sync. Try again."
    }

    companion object {
        private val WATCHED_TABLES = arrayOf(
            "sources", "favourites", "category_prefs", "custom_groups", "custom_group_channels",
            "reminders", "watch_events", "progress",
        )
        private const val CHANGE_DELAY_MS = 60_000L
        private const val REFRESH = "google_refresh_token"
        private const val ACCOUNT_ID = "google_account_id"
        private const val EMAIL = "google_email"
        private const val SIGNED_IN = "signed_in"
        private const val SYNC_ON = "sync_on"
        private const val LAST_SYNC = "last_sync"
        private const val KDF_M = "kdf_memory"
        private const val KDF_T = "kdf_iterations"
        private const val KDF_P = "kdf_parallelism"
        private const val KDF_SALT = "kdf_salt"
        private const val BASE = SyncMarks.BASE
        private const val SEEN = SyncMarks.SEEN
        private const val STAMP = SyncMarks.STAMP

        /** Why a new passphrase can't be used, or null when it's fine. */
        fun passphraseProblem(passphrase: CharArray, confirm: String?): String? = when {
            passphrase.size < ProfileCrypto.MIN_PASSPHRASE ->
                "Use at least ${ProfileCrypto.MIN_PASSPHRASE} characters. A few words you'll remember work well."
            confirm != null && !confirm.toCharArray().contentEquals(passphrase) -> "The two passphrases don't match."
            else -> null
        }
    }
}
