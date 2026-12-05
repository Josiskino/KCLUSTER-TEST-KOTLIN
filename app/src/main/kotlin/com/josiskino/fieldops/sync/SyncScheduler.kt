package com.josiskino.fieldops.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.josiskino.fieldops.domain.SyncProgress
import com.josiskino.fieldops.domain.SyncReport
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class SyncScheduler(context: Context) {
    private val workManager = WorkManager.getInstance(context)
    private val connected = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    val progress = workManager.getWorkInfosForUniqueWorkFlow(SYNC_CHAIN).map { work ->
        work.firstOrNull { it.state == WorkInfo.State.RUNNING }?.progress?.let { progress ->
            val total = progress.getInt("total", 0)
            if (total == 0) null else SyncProgress(
                total,
                SyncReport(
                    progress.getInt("sent", 0), progress.getInt("retryable", 0),
                    progress.getInt("conflicts", 0), progress.getInt("rejected", 0),
                ),
            )
        }
    }.distinctUntilChanged()

    fun request() {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(connected)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(SYNC_CHAIN, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    fun scheduleRecovery() {
        val request = PeriodicWorkRequestBuilder<SyncRecoveryWorker>(15, TimeUnit.MINUTES)
            .setConstraints(connected)
            .build()
        workManager.enqueueUniquePeriodicWork("fieldops-sync-recovery", ExistingPeriodicWorkPolicy.KEEP, request)
    }

    private companion object {
        const val SYNC_CHAIN = "fieldops-sync"
    }
}
