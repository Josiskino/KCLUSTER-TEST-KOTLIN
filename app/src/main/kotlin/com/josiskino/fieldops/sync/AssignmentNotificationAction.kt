package com.josiskino.fieldops.sync

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.josiskino.fieldops.domain.OperationsRepository
import com.josiskino.fieldops.domain.WorkspacePreferences
import kotlinx.coroutines.flow.first
import org.koin.core.context.GlobalContext

internal const val EXTRA_MAP_INTERVENTION = "fieldops.map_intervention"
internal const val EXTRA_TECHNICIAN = "fieldops.technician"

internal fun String.isDemoMissionId() = matches(Regex("job-([1-9]|1[0-9]|2[0-4])"))

class AssignmentNotificationAction : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(EXTRA_MAP_INTERVENTION)?.takeIf(String::isDemoMissionId) ?: return
        val owner = intent.getStringExtra(EXTRA_TECHNICIAN) ?: return
        val request = OneTimeWorkRequestBuilder<AcceptAssignmentWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf(EXTRA_MAP_INTERVENTION to id, EXTRA_TECHNICIAN to owner))
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork("fieldops-accept-$id-$owner", ExistingWorkPolicy.KEEP, request)
    }
}

class AcceptAssignmentWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val id = inputData.getString(EXTRA_MAP_INTERVENTION) ?: return Result.failure()
        val owner = inputData.getString(EXTRA_TECHNICIAN) ?: return Result.failure()
        val dependencies = GlobalContext.get()
        if (dependencies.get<WorkspacePreferences>().technicianId.first() != owner) return Result.success()
        val repository = dependencies.get<OperationsRepository>()
        repository.interventions.first()
        if (!repository.refresh()) return Result.retry()
        repository.accept(id, owner)
        return Result.success()
    }
}
