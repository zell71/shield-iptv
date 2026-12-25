package io.github.zell71.shieldiptv

import android.app.ActivityManager
import android.app.Application
import androidx.annotation.OptIn
import androidx.media3.common.util.Log
import androidx.media3.common.util.UnstableApi
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import io.github.zell71.shieldiptv.work.GuideRefreshWorker
import io.github.zell71.shieldiptv.work.LibraryRefreshWorker

class ShieldApp : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        // The player's own logging can include stream details, so it's off outside debug builds.
        if (!BuildConfig.DEBUG) Log.setLogLevel(Log.LOG_LEVEL_OFF)
        container = AppContainer(this)
        GuideRefreshWorker.schedule(this)
        LibraryRefreshWorker.schedule(this)
        container.rescheduleReminders()
        container.sync.start()
    }

    /**
     * One image loader for logos and posters, tuned for small TV boxes: a modest memory cache,
     * a disk cache that keeps logos even when providers say not to, and lighter bitmaps on
     * low-memory devices such as a Fire TV Stick.
     */
    override fun newImageLoader(): ImageLoader {
        val lowRam = getSystemService(ActivityManager::class.java)?.isLowRamDevice == true
        return ImageLoader.Builder(this)
            .okHttpClient { container.imageHttp }
            .memoryCache { MemoryCache.Builder(this).maxSizePercent(if (lowRam) 0.12 else 0.2).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("images"))
                    .maxSizeBytes(300L * 1024 * 1024)
                    .build()
            }
            // Many providers send logos with "don't cache" headers; logos rarely change.
            .respectCacheHeaders(false)
            .allowRgb565(lowRam)
            .crossfade(false)
            .build()
    }
}
