package com.josiskino.fieldops.data

import androidx.room.withTransaction
import com.josiskino.fieldops.data.local.DoualaSeed
import com.josiskino.fieldops.data.local.FieldOpsDatabase
import com.josiskino.fieldops.data.local.InterventionRow
import com.josiskino.fieldops.data.local.OutboxRow
import com.josiskino.fieldops.data.remote.SendOutcome
import com.josiskino.fieldops.data.remote.ServerStatus
import com.josiskino.fieldops.data.remote.SyncGateway
import com.josiskino.fieldops.domain.ChecklistItem
import com.josiskino.fieldops.domain.ConflictResolution
import com.josiskino.fieldops.domain.Intervention
import com.josiskino.fieldops.domain.InterventionStatus
import com.josiskino.fieldops.domain.OperationsRepository
import com.josiskino.fieldops.domain.Priority
import com.josiskino.fieldops.domain.SyncOperation
import com.josiskino.fieldops.domain.SyncOperationType
import com.josiskino.fieldops.domain.SyncProgress
import com.josiskino.fieldops.domain.SyncReport
import com.josiskino.fieldops.domain.SyncState
import com.josiskino.fieldops.domain.Technician
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONException

internal class RoomOperationsRepository(
    private val database: FieldOpsDatabase,
    private val gateway: SyncGateway,
    private val clock: Clock,
    private val scheduleSync: () -> Unit,
) : OperationsRepository {
    private val dao = database.operations()
    private val syncLock = Mutex()

    override val interventions = dao.observeInterventions().onStart { seed() }
        .map { rows -> rows.map(InterventionRow::toDomain) }

    override val technicians = dao.observeTechnicians().onStart { seed() }
        .map { rows ->
            rows.map { row ->
                Technician(row.id, row.name, row.zone, row.latitude, row.longitude, Instant.ofEpochMilli(row.lastActivityAt))
            }
        }

    override val outbox = dao.observeOutbox().map { rows ->
        rows.map { row ->
            SyncOperation(
                row.id, row.interventionId, SyncOperationType.valueOf(row.type),
                Instant.ofEpochMilli(row.createdAt), row.attempts, row.lastError,
                InterventionStatus.valueOf(JSONObject(row.payload).getString("status")),
                row.remoteStatus?.let(InterventionStatus::valueOf),
            )
        }
    }

    override fun observeChecklist(interventionId: String) = dao.observeChecklist(interventionId)
        .map { rows -> rows.map { ChecklistItem(it.id, it.interventionId, it.label, it.checked) } }

    override suspend fun setChecklistItem(interventionId: String, itemId: String, checked: Boolean) {
        database.withTransaction {
            val intervention = requireNotNull(dao.intervention(interventionId))
            check(intervention.status == InterventionStatus.IN_PROGRESS.name && intervention.syncState != SyncState.ERROR.name)
            dao.setChecklistItem(interventionId, itemId, checked)
        }
    }

    override suspend fun start(id: String) =
        changeStatus(id, SyncOperationType.START, InterventionStatus.IN_PROGRESS)

    override suspend fun complete(id: String) =
        changeStatus(id, SyncOperationType.COMPLETE, InterventionStatus.COMPLETED)

    private suspend fun changeStatus(id: String, type: SyncOperationType, target: InterventionStatus) {
        val changed = database.withTransaction {
            val row = dao.intervention(id) ?: return@withTransaction false
            val current = InterventionStatus.valueOf(row.status)
            val allowed = when (type) {
                SyncOperationType.START -> current == InterventionStatus.SCHEDULED
                SyncOperationType.COMPLETE -> current == InterventionStatus.IN_PROGRESS
            }
            if (!allowed || row.syncState == SyncState.ERROR.name) return@withTransaction false
            val checklist = if (type == SyncOperationType.COMPLETE) dao.checklist(id) else emptyList()
            check(checklist.all { it.checked })
            val now = maxOf(clock.millis(), (dao.lastOperationTime(id) ?: 0L) + 1)
            val payload = JSONObject()
                .put("id", id)
                .put("status", target.name)
                .put("updatedAt", now)
            if (checklist.isNotEmpty()) {
                payload.put("checklist", JSONArray(checklist.map {
                    JSONObject().put("id", it.id).put("checked", it.checked)
                }))
            }
            dao.updateIntervention(row.copy(status = target.name, syncState = SyncState.PENDING.name, updatedAt = now))
            dao.putOperation(
                OutboxRow(
                    id = UUID.randomUUID().toString(),
                    interventionId = id,
                    type = type.name,
                    payload = payload.toString(),
                    baseRevision = row.serverRevision,
                    previousStatus = row.status,
                    createdAt = now,
                ),
            )
            true
        }
        if (changed) scheduleSync()
    }

    override suspend fun synchronize(onProgress: suspend (SyncProgress) -> Unit): SyncReport = syncLock.withLock {
        seed()
        var sent = 0
        var retryable = 0
        var conflicts = 0
        val operations = dao.operations()
        val blocked = operations.filter { it.remoteRevision != null }.map { it.interventionId }.toSet()
        val batch = operations.filterNot { it.interventionId in blocked }
        onProgress(SyncProgress(batch.size, SyncReport(sent, retryable, conflicts)))
        for (queued in batch) {
            val operation = dao.firstOperationFor(queued.interventionId) ?: continue
            if (operation.id != queued.id || operation.remoteRevision != null) continue
            when (val result = gateway.send(operation)) {
                is SendOutcome.Accepted -> {
                    acknowledge(operation, result.status)
                    sent++
                }
                is SendOutcome.Conflict -> {
                    storeConflict(operation, result.status)
                    conflicts++
                }
                SendOutcome.Retry -> {
                    database.withTransaction {
                        val current = dao.operation(operation.id) ?: return@withTransaction
                        dao.putOperation(current.copy(attempts = current.attempts + 1, lastError = "network"))
                    }
                    retryable++
                }
            }
            onProgress(SyncProgress(batch.size, SyncReport(sent, retryable, conflicts)))
        }
        if (!refresh()) retryable++
        SyncReport(sent, retryable, conflicts)
    }

    override suspend fun refresh(): Boolean {
        val statuses = try {
            gateway.pull()
        } catch (_: IOException) {
            return false
        } catch (_: JSONException) {
            return false
        }
        database.withTransaction {
            for (remote in statuses) {
                val local = dao.intervention(remote.id) ?: continue
                if (local.syncState == SyncState.SYNCED.name && remote.revision > local.serverRevision) {
                    dao.updateIntervention(local.withRemote(remote))
                }
            }
        }
        return true
    }

    override suspend fun resolveConflict(operationId: String, resolution: ConflictResolution) {
        val retry = database.withTransaction {
            val operation = dao.operation(operationId) ?: return@withTransaction false
            val revision = operation.remoteRevision ?: return@withTransaction false
            val remoteStatus = operation.remoteStatus ?: return@withTransaction false
            val local = dao.intervention(operation.interventionId) ?: return@withTransaction false
            when (resolution) {
                ConflictResolution.KEEP_REMOTE -> {
                    dao.updateIntervention(
                        local.copy(status = remoteStatus, syncState = SyncState.SYNCED.name, serverRevision = revision),
                    )
                    dao.deleteOperationsFor(operation.interventionId)
                    false
                }
                ConflictResolution.RETRY_LOCAL -> {
                    dao.updateIntervention(local.copy(syncState = SyncState.PENDING.name, serverRevision = revision))
                    dao.deleteOperation(operationId)
                    dao.putOperation(
                        operation.copy(
                            id = UUID.randomUUID().toString(),
                            baseRevision = revision,
                            previousStatus = remoteStatus,
                            lastError = null,
                            remoteStatus = null,
                            remoteRevision = null,
                        ),
                    )
                    true
                }
            }
        }
        if (retry) scheduleSync()
    }

    private suspend fun seed() = database.withTransaction {
        if (!dao.hasSeed()) DoualaSeed.insert(dao, clock.instant())
    }

    private suspend fun acknowledge(operation: OutboxRow, remote: ServerStatus) = database.withTransaction {
        val local = dao.intervention(operation.interventionId) ?: return@withTransaction
        if (dao.operation(operation.id) == null) return@withTransaction
        dao.deleteOperation(operation.id)
        val next = dao.firstOperationFor(local.id)
        if (next == null) {
            dao.updateIntervention(local.withRemote(remote))
        } else {
            dao.updateIntervention(local.copy(serverRevision = remote.revision))
            dao.putOperation(next.copy(baseRevision = remote.revision, previousStatus = remote.status))
        }
    }

    private suspend fun storeConflict(operation: OutboxRow, remote: ServerStatus) = database.withTransaction {
        val current = dao.operation(operation.id) ?: return@withTransaction
        val local = dao.intervention(current.interventionId) ?: return@withTransaction
        dao.updateIntervention(local.copy(syncState = SyncState.ERROR.name))
        dao.putOperation(
            current.copy(
                attempts = current.attempts + 1,
                lastError = "conflict",
                remoteStatus = remote.status,
                remoteRevision = remote.revision,
            ),
        )
    }
}

private fun InterventionRow.withRemote(remote: ServerStatus) = copy(
    status = remote.status,
    updatedAt = remote.updatedAt,
    syncState = SyncState.SYNCED.name,
    serverRevision = remote.revision,
)

private fun InterventionRow.toDomain() = Intervention(
    id, reference, title, client, address, description, latitude, longitude,
    Instant.ofEpochMilli(scheduledAt), Priority.valueOf(priority), InterventionStatus.valueOf(status),
    technicianId, Instant.ofEpochMilli(updatedAt), SyncState.valueOf(syncState), photoUri, signaturePath,
)
