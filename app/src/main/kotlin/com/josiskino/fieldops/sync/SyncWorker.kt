package com.josiskino.fieldops.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.josiskino.fieldops.domain.OperationsRepository
import kotlinx.coroutines.flow.first
import org.koin.core.context.GlobalContext

class SyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val repository = GlobalContext.get().get<OperationsRepository>()
        val pending = repository.outbox.first().count { it.lastError != "conflict" }
        val notifications = FieldOpsNotifications(applicationContext)
        if (pending > 0) notifications.syncStarted(pending)
        val report = repository.synchronize()
        setProgress(workDataOf("sent" to report.sent, "retryable" to report.retryable, "conflicts" to report.conflicts))
        if (pending > 0) notifications.syncFinished(report.sent, report.retryable, report.conflicts)
        return if (report.retryable > 0) Result.retry() else Result.success()
    }
}

class SyncRecoveryWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        GlobalContext.get().get<SyncScheduler>().request()
        return Result.success()
    }
}
