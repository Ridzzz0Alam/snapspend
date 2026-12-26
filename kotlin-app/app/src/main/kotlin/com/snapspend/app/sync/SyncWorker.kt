package com.snapspend.app.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.snapspend.app.SnapSpendApp
import com.snapspend.app.data.db.LegacyImportResult
import java.util.concurrent.TimeUnit

class SyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? SnapSpendApp ?: return Result.failure()
        val container = app.container
        return try {
            val result = container.initialize()
            if (result is LegacyImportResult.Failed) return Result.failure()
            val service = container.syncService
            service.start()
            service.syncNow().await()
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "snapspend-sync"

        fun schedule(context: Context) {
            val request =
                PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build()
            WorkManager
                .getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(
                    WORK_NAME,
                    // Not KEEP: phones that already have this work must get its new constraint too.
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request,
                )
        }
    }
}
