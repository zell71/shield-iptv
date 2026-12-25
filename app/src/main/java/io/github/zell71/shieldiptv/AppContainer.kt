package io.github.zell71.shieldiptv

import android.content.Context
import android.util.Log
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.room.Room
import io.github.zell71.shieldiptv.data.SourceRepository
import io.github.zell71.shieldiptv.data.db.ALL_MIGRATIONS
import io.github.zell71.shieldiptv.data.db.AppDatabase
import io.github.zell71.shieldiptv.data.db.FIRST_KEPT_DB_VERSION
import io.github.zell71.shieldiptv.data.guide.GuideClient
import io.github.zell71.shieldiptv.data.media.ArtworkClient
import io.github.zell71.shieldiptv.data.media.MediaRepository
import io.github.zell71.shieldiptv.data.prefs.UiPrefs
import io.github.zell71.shieldiptv.data.remote.M3uClient
import io.github.zell71.shieldiptv.data.remote.XtreamClient
import io.github.zell71.shieldiptv.data.secure.FieldCipher
import io.github.zell71.shieldiptv.data.secure.SecretStore
import io.github.zell71.shieldiptv.data.secure.SecretVault
import io.github.zell71.shieldiptv.data.sync.GoogleAuthClient
import io.github.zell71.shieldiptv.data.sync.ProfileBridge
import io.github.zell71.shieldiptv.data.sync.SyncManager
import io.github.zell71.shieldiptv.data.sync.SyncMarks
import io.github.zell71.shieldiptv.data.update.UpdateManager
import io.github.zell71.shieldiptv.ui.player.ActiveSession
import io.github.zell71.shieldiptv.ui.player.PlaybackController
import io.github.zell71.shieldiptv.work.ReminderScheduler
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

const val USER_AGENT = "ShieldIPTV/${BuildConfig.VERSION_NAME} (Android TV)"

/** Hand-wired app objects. Small enough that a DI library isn't worth it yet. */
class AppContainer(context: Context) {
    val appScope = backgroundScope()

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        // No disk cache: addresses and replies carry provider logins, and a cache would write them as plain text.
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
        }
        .build()

    /** For logos and posters, which the image loader keeps in a cache of its own. */
    val imageHttp: OkHttpClient by lazy {
        http.newBuilder().readTimeout(20, TimeUnit.SECONDS).build()
    }

    // Only databases from before the first kept version start fresh. Every later change has a migration.
    private val db = Room.databaseBuilder(context, AppDatabase::class.java, "shield-iptv.db")
        .addMigrations(*ALL_MIGRATIONS)
        .fallbackToDestructiveMigrationFrom(true, *IntArray(FIRST_KEPT_DB_VERSION - 1) { it + 1 })
        .addCallback(SyncMarks.ClearOnNewDatabase(context.applicationContext))
        .build()

    val uiPrefs = UiPrefs(context)
    private val secrets: SecretVault = SecretStore(context)
    private val xtream = XtreamClient(http)
    val repository = SourceRepository(
        db, secrets, xtream, M3uClient(http), GuideClient(http, File(context.cacheDir, "guide")), FieldCipher { secrets.fieldKey() },
    )
    val media = MediaRepository(db, repository, secrets, xtream, ArtworkClient(http))
    val sessions = ActiveSession(context.applicationContext)
    val playback = PlaybackController(context.applicationContext, repository, uiPrefs, sessions, appScope)
    val reminderScheduler = ReminderScheduler(context.applicationContext)
    val updates = UpdateManager(context.applicationContext, http.newBuilder().followSslRedirects(false).build(), appScope)

    val sync = SyncManager(
        context = context.applicationContext,
        db = db,
        uiPrefs = uiPrefs,
        secrets = secrets,
        auth = GoogleAuthClient(http, BuildConfig.GOOGLE_CLIENT_ID, BuildConfig.GOOGLE_CLIENT_SECRET),
        http = http,
        bridge = ProfileBridge(db, secrets, repository, media, uiPrefs),
        scope = appScope,
        afterApply = { refresh ->
            rescheduleReminders()
            appScope.launch { refresh.forEach { refreshNow(it) } }
        },
    )

    init {
        val startedAt = System.currentTimeMillis()
        appScope.launch {
            media.loadTmdbKey()
            // Earlier versions kept downloads here, logins and all.
            File(context.cacheDir, "http").deleteRecursively()
            // A power cut can leave a half-read guide behind.
            File(context.cacheDir, "guide").listFiles()?.filter { it.lastModified() < startedAt }?.forEach { it.delete() }
        }
    }

    /** One playlist's channels, guide, movies and series. */
    private suspend fun refreshNow(sourceId: Long) {
        repository.refresh(sourceId)
        repository.refreshGuide(sourceId, force = false)
        media.refresh(sourceId, force = true)
    }

    // These run for as long as the app does, so leaving the screen that asked can't stop them partway.

    fun refreshInBackground(sourceId: Long) {
        appScope.launch { refreshNow(sourceId) }
    }

    fun refreshAllInBackground() {
        appScope.launch {
            repository.refreshAll(force = true)
            media.refreshAll(force = true)
        }
    }

    fun removeInBackground(sourceId: Long) {
        appScope.launch {
            repository.remove(sourceId)
            sync.changed()
        }
    }

    /** Alarms don't survive a restart, so the saved reminders are set again when the app starts. */
    fun rescheduleReminders() {
        appScope.launch { reminderScheduler.scheduleAll(repository.upcomingReminders()) }
    }

    /** Runs on every launch: refreshes playlists, and any guide that's running low, in the background. */
    fun refreshOnLaunch() {
        appScope.launch {
            repository.refreshAll(force = false)
            media.refreshAll(force = false)
        }
        sync.syncOnLaunch()
        updates.checkIfDue()
    }
}

/**
 * For work that outlives any screen. An unexpected error in one job ends that job and nothing else.
 * Only its kind is noted, and only in debug builds, because a message can hold an address or a login.
 */
internal fun backgroundScope(): CoroutineScope = CoroutineScope(
    SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e ->
        if (BuildConfig.DEBUG) Log.w("ShieldIPTV", "A background job failed: ${e.javaClass.simpleName}")
    }
)

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer not provided") }
