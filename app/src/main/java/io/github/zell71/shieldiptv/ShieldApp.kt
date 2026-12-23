package io.github.zell71.shieldiptv

import android.app.Application
import io.github.zell71.shieldiptv.work.GuideRefreshWorker
import io.github.zell71.shieldiptv.work.LibraryRefreshWorker

class ShieldApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // The player's own logging can include stream details, so it's off outside debug builds.
        if (!BuildConfig.DEBUG) androidx.media3.common.util.Log.setLogLevel(androidx.media3.common.util.Log.LOG_LEVEL_OFF)
        container = AppContainer(this)
        GuideRefreshWorker.schedule(this)
        LibraryRefreshWorker.schedule(this)
        container.rescheduleReminders()
        container.sync.start()
    }
}
