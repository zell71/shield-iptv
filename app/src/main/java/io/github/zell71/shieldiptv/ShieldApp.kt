package io.github.zell71.shieldiptv

import android.app.Application
import io.github.zell71.shieldiptv.work.GuideRefreshWorker

class ShieldApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        GuideRefreshWorker.schedule(this)
    }
}
