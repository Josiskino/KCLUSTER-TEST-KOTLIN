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
internal const val EXTRA_OPEN_INTERVENTION = "fieldops.open_intervention"
internal const val EXTRA_ACCEPT = "fieldops.accept"
internal const val EXTRA_NOTIFICATION_ID = "fieldops.notification_id"
internal const val EXTRA_ROUTE_INTERVENTION = "fieldops.route_intervention"
internal const val EXTRA_OPEN_PANE = "fieldops.open_pane"

/** Queues the acceptance so it is sent once the network allows it. */
internal fun enqueueAcceptance(context: Context, id: String, owner: String) {
    val request = OneTimeWorkRequestBuilder<AcceptAssignmentWorker>()
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .setInputData(workDataOf(EXTRA_MAP_INTERVENTION to id, EXTRA_TECHNICIAN to owner))
        .build()
    WorkManager.getInstance(context).enqueueUniqueWork("fieldops-accept-$id-$owner", ExistingWorkPolicy.KEEP, request)
}

internal fun String.isDemoMissionId() = matches(Regex("job-([1-9]|[12][0-9]|3[0-6])"))

class AssignmentNotificationAction : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(EXTRA_MAP_INTERVENTION)?.takeIf(String::isDemoMissionId) ?: return
        val owner = intent.getStringExtra(EXTRA_TECHNICIAN) ?: return
        enqueueAcceptance(context, id, owner)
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
