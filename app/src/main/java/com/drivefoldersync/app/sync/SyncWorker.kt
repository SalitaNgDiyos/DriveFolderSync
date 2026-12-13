package com.drivefoldersync.app.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.drivefoldersync.app.auth.GoogleAuthManager
import com.drivefoldersync.app.data.SyncDatabase
import com.drivefoldersync.app.data.SyncInterval
import com.drivefoldersync.app.data.SyncPairEntity
import com.drivefoldersync.app.drive.DriveApiClient
import com.drivefoldersync.app.local.LocalSafStorage
import java.util.concurrent.TimeUnit

class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val db = SyncDatabase.getInstance(applicationContext)
        val authManager = GoogleAuthManager(applicationContext)
        if (authManager.getSignedInAccount() == null) {
            return Result.failure()
        }

        val driveClient = DriveApiClient { authManager.getAccessToken() }
        val localStorage = LocalSafStorage(applicationContext)
        val engine = SyncEngine(db, localStorage, driveClient)

        val targetPairId = inputData.getLong(KEY_PAIR_ID, -1L)
        val pairs = if (targetPairId > 0L) {
            listOfNotNull(db.syncPairDao().getById(targetPairId))
        } else {
            db.syncPairDao().getEnabledPairs()
        }

        var allSucceeded = true
        for (pair in pairs) {
            val summary = engine.syncPair(pair)
            if (!summary.success) {
                allSucceeded = false
            }
        }
        return if (allSucceeded) Result.success() else Result.retry()
    }

    companion object {
        const val KEY_PAIR_ID = "pair_id"
        private const val ONE_TIME_WORK_PREFIX = "drive_sync_now_"
        private const val PERIODIC_WORK_PREFIX = "drive_sync_periodic_"

        fun enqueueImmediateSync(context: Context, pairId: Long = -1L) {
            val input = Data.Builder().putLong(KEY_PAIR_ID, pairId).build()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setInputData(input)
                .setConstraints(constraints)
                .build()
            val uniqueName = if (pairId > 0L) "$ONE_TIME_WORK_PREFIX$pairId" else "${ONE_TIME_WORK_PREFIX}all"
            WorkManager.getInstance(context).enqueueUniqueWork(
                uniqueName,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun scheduleForPair(context: Context, pair: SyncPairEntity) {
            val workManager = WorkManager.getInstance(context)
            val uniqueName = "$PERIODIC_WORK_PREFIX${pair.id}"
            if (!pair.enabled || pair.interval == SyncInterval.MANUAL) {
                workManager.cancelUniqueWork(uniqueName)
                return
            }

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(
                    if (pair.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
                )
                .setRequiresCharging(pair.chargingOnly)
                .build()

            val input = Data.Builder().putLong(KEY_PAIR_ID, pair.id).build()
            val request = PeriodicWorkRequestBuilder<SyncWorker>(
                pair.interval.minutes,
                TimeUnit.MINUTES
            )
                .setInputData(input)
                .setConstraints(constraints)
                .build()

            workManager.enqueueUniquePeriodicWork(
                uniqueName,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun cancelForPair(context: Context, pairId: Long) {
            WorkManager.getInstance(context).cancelUniqueWork("$PERIODIC_WORK_PREFIX$pairId")
        }
    }
}
