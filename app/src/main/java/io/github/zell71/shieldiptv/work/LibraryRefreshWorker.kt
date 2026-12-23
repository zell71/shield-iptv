package io.github.zell71.shieldiptv.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.zell71.shieldiptv.ShieldApp
import java.util.concurrent.TimeUnit

/**
 * Twice a day, refreshes every playlist's channels and movies and series in the background, one at a
 * time, so the app opens up to date. Guides keep their own timer, which only fetches when one runs low.
 */
class LibraryRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? ShieldApp ?: return Result.success()
        app.container.repository.refreshAll(force = true)
        app.container.media.refreshAll(force = true)
        return Result.success()
    }

    companion object {
        const val EVERY_HOURS = 12L

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<LibraryRefreshWorker>(EVERY_HOURS, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInitialDelay(1, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork("library-refresh", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
