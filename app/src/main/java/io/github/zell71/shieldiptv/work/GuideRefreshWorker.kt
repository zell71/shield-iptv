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

/** Every few hours, tops up any guide with less than a day left, one source at a time. */
class GuideRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? ShieldApp ?: return Result.success()
        app.container.repository.refreshAllGuides(force = false)
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<GuideRefreshWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork("guide-refresh", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
