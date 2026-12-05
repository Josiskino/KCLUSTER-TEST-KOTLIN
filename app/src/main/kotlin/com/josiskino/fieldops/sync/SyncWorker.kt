package com.josiskino.fieldops.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.josiskino.fieldops.domain.OperationsRepository
import com.josiskino.fieldops.widget.FieldOpsWidgets
import java.io.IOException
import org.koin.core.context.GlobalContext

class SyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val repository = GlobalContext.get().get<OperationsRepository>()
        val notifications = FieldOpsNotifications(applicationContext)
        var hasOperations = false
        val report = repository.synchronize { progress ->
            if (progress.total > 0) {
                hasOperations = true
                setProgress(workDataOf(
                    "total" to progress.total,
                    "sent" to progress.report.sent,
                    "retryable" to progress.report.retryable,
                    "conflicts" to progress.report.conflicts,
                    "rejected" to progress.report.rejected,
                ))
                notifications.syncProgress(progress)
            }
        }
        if (hasOperations) notifications.syncFinished(report)
        try {
            repository.purgeEvidence()
        } catch (_: IOException) {
            // Retention cleanup runs again after the next synchronization.
        }
        if (report.retryable == 0) FieldOpsWidgets.markSynced(applicationContext)
        FieldOpsWidgets.updateAll(applicationContext)
        return if (report.retryable > 0) Result.retry() else Result.success()
    }
}

class SyncRecoveryWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        GlobalContext.get().get<SyncScheduler>().request()
        return Result.success()
    }
}
