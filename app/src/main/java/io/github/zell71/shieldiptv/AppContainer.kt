package io.github.zell71.shieldiptv

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.room.Room
import io.github.zell71.shieldiptv.data.SourceRepository
import io.github.zell71.shieldiptv.data.db.AppDatabase
import io.github.zell71.shieldiptv.data.prefs.UiPrefs
import io.github.zell71.shieldiptv.data.remote.M3uClient
import io.github.zell71.shieldiptv.data.remote.XtreamClient
import io.github.zell71.shieldiptv.data.secure.SecretStore
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

const val USER_AGENT = "ShieldIPTV/0.2 (Android TV)"

/** Hand-wired app objects. Small enough that a DI library isn't worth it yet. */
class AppContainer(context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
        }
        .build()

    private val db = Room.databaseBuilder(context, AppDatabase::class.java, "shield-iptv.db").build()

    val uiPrefs = UiPrefs(context)
    val repository = SourceRepository(db, SecretStore(context), XtreamClient(http), M3uClient(http))

    /** Runs on every launch: refreshes sources in the background while the app shows saved data. */
    fun refreshOnLaunch() {
        appScope.launch { repository.refreshAll(force = false) }
    }
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer not provided") }
