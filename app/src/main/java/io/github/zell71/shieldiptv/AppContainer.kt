package io.github.zell71.shieldiptv

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.room.Room
import io.github.zell71.shieldiptv.data.SourceRepository
import io.github.zell71.shieldiptv.data.db.AppDatabase
import io.github.zell71.shieldiptv.data.guide.GuideClient
import io.github.zell71.shieldiptv.data.media.ArtworkClient
import io.github.zell71.shieldiptv.data.media.MediaRepository
import io.github.zell71.shieldiptv.data.prefs.UiPrefs
import io.github.zell71.shieldiptv.data.remote.M3uClient
import io.github.zell71.shieldiptv.data.remote.XtreamClient
import io.github.zell71.shieldiptv.data.secure.FieldCipher
import io.github.zell71.shieldiptv.data.secure.SecretStore
import io.github.zell71.shieldiptv.data.sync.GoogleAuthClient
import io.github.zell71.shieldiptv.data.sync.ProfileBridge
import io.github.zell71.shieldiptv.data.sync.SyncManager
import io.github.zell71.shieldiptv.data.update.UpdateManager
import io.github.zell71.shieldiptv.ui.player.PlaybackController
import io.github.zell71.shieldiptv.work.ReminderScheduler
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.Cache
import okhttp3.OkHttpClient

const val USER_AGENT = "ShieldIPTV/${BuildConfig.VERSION_NAME} (Android TV)"

/** Hand-wired app objects. Small enough that a DI library isn't worth it yet. */
class AppContainer(context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        // The cache lets an unchanged guide come back as "not modified" instead of downloading again.
        .cache(Cache(File(context.cacheDir, "http"), 200L * 1024 * 1024))
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
        }
        .build()

    /** For logos and posters: their own disk cache, so the HTTP cache keeps room for guides. */
    val imageHttp: OkHttpClient by lazy {
        http.newBuilder().cache(null).readTimeout(20, TimeUnit.SECONDS).build()
    }

    // Not released yet, so a schema change simply starts the database fresh.
    private val db = Room.databaseBuilder(context, AppDatabase::class.java, "shield-iptv.db")
        .fallbackToDestructiveMigration(true)
        .build()

    val uiPrefs = UiPrefs(context)
    private val secrets = SecretStore(context)
    private val xtream = XtreamClient(http)
    val repository = SourceRepository(db, secrets, xtream, M3uClient(http), GuideClient(http), FieldCipher { secrets.fieldKey() })
    val media = MediaRepository(db, repository, secrets, xtream, ArtworkClient(http))
    val playback = PlaybackController(context.applicationContext, repository, uiPrefs, appScope)
    val reminderScheduler = ReminderScheduler(context.applicationContext)
    val updates = UpdateManager(context.applicationContext, http.newBuilder().cache(null).build(), appScope)

    // Sign-in and sync talk only to Google, with no disk cache, so nothing of yours is kept in a cache file.
    private val googleHttp = http.newBuilder().cache(null).build()
    val sync = SyncManager(
        context = context.applicationContext,
        db = db,
        uiPrefs = uiPrefs,
        secrets = secrets,
        auth = GoogleAuthClient(googleHttp, BuildConfig.GOOGLE_CLIENT_ID, BuildConfig.GOOGLE_CLIENT_SECRET),
        http = googleHttp,
        bridge = ProfileBridge(db, secrets, repository, media, uiPrefs),
        scope = appScope,
        afterApply = { refresh ->
            rescheduleReminders()
            appScope.launch { refresh.forEach { repository.refresh(it); media.refresh(it, force = true) } }
        },
    )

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

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer not provided") }
