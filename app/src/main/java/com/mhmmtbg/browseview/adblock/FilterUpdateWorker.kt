package com.mhmmtbg.browseview.adblock

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** Filtre listelerini haftada bir arka planda günceller. */
class FilterUpdateWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ok = AdBlocker.updateLists()
        return if (ok > 0) Result.success() else Result.retry()
    }

    companion object {
        fun schedule(ctx: Context) {
            val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            val wm = WorkManager.getInstance(ctx)
            val periodic = PeriodicWorkRequestBuilder<FilterUpdateWorker>(7, TimeUnit.DAYS)
                .setConstraints(constraints)
                .setInitialDelay(1, TimeUnit.DAYS)
                .build()
            wm.enqueueUniquePeriodicWork("filter-update", ExistingPeriodicWorkPolicy.KEEP, periodic)
            if (!AdBlocker.hasDownloadedLists()) {
                val once = OneTimeWorkRequestBuilder<FilterUpdateWorker>().setConstraints(constraints).build()
                wm.enqueueUniqueWork("filter-first", ExistingWorkPolicy.KEEP, once)
            }
        }
    }
}
