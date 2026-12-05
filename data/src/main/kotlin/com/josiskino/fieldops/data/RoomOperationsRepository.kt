package com.josiskino.fieldops.data

import androidx.room.withTransaction
import com.josiskino.fieldops.data.local.DoualaSeed
import com.josiskino.fieldops.data.local.EvidenceFiles
import com.josiskino.fieldops.data.local.EvidenceRow
import com.josiskino.fieldops.data.local.FieldOpsDatabase
import com.josiskino.fieldops.data.local.InterventionRow
import com.josiskino.fieldops.data.local.OutboxRow
import com.josiskino.fieldops.data.remote.SendOutcome
import com.josiskino.fieldops.data.remote.ServerStatus
import com.josiskino.fieldops.data.remote.SyncGateway
import com.josiskino.fieldops.domain.ChecklistItem
import com.josiskino.fieldops.domain.ClientSignature
import com.josiskino.fieldops.domain.ConflictResolution
import com.josiskino.fieldops.domain.Intervention
import com.josiskino.fieldops.domain.InterventionEvidence
import com.josiskino.fieldops.domain.InterventionStatus
import com.josiskino.fieldops.domain.OperationsRepository
import com.josiskino.fieldops.domain.PhotoSlot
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
import java.util.Optional
import java.util.UUID
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONException

internal class RoomOperationsRepository(
    private val database: FieldOpsDatabase,
    private val gateway: SyncGateway,
    private val files: EvidenceFiles,
    private val clock: Clock,
    private val scheduleSync: () -> Unit,
) : OperationsRepository {
    private val dao = database.operations()
    private val syncLock = Mutex()

    override val remoteChanges = gateway.changes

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
                row.remoteTechnicianId,
                row.canRetryConflict(),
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

    override fun observeEvidence(interventionId: String) = dao.observeEvidence(interventionId).map { row ->
        if (row == null) InterventionEvidence() else InterventionEvidence(
            row.beforePhotoId, row.afterPhotoId, row.observations,
            row.signatureId, row.signer, row.signedAt?.let(Instant::ofEpochMilli),
        )
    }

    override suspend fun savePhoto(interventionId: String, slot: PhotoSlot, jpeg: ByteArray) =
        withContext(NonCancellable) {
            val file = files.store(jpeg, "jpg")
            val replaced = try {
                database.withTransaction {
                    requireEditable(interventionId)
                    val row = dao.evidence(interventionId) ?: EvidenceRow(interventionId)
                    when (slot) {
                        PhotoSlot.BEFORE -> {
                            dao.putEvidence(row.copy(beforePhotoId = file))
                            row.beforePhotoId
                        }
                        PhotoSlot.AFTER -> {
                            dao.putEvidence(row.copy(afterPhotoId = file))
                            row.afterPhotoId
                        }
                    }
                }
            } catch (error: Exception) {
                files.delete(file)
                throw error
            }
            if (replaced != null) files.delete(replaced)
        }

    override suspend fun saveObservations(interventionId: String, observations: String) {
        require(observations.length <= 1_000)
        database.withTransaction {
            requireEditable(interventionId)
            val row = dao.evidence(interventionId) ?: EvidenceRow(interventionId)
            dao.putEvidence(row.copy(observations = observations))
        }
    }

    override suspend fun loadEvidenceFile(id: String) = files.read(id)

    override suspend fun start(id: String) {
        if (changeStatus(id, SyncOperationType.START, InterventionStatus.IN_PROGRESS)) scheduleSync()
    }

    override suspend fun complete(id: String, signature: ClientSignature) {
        val signer = signature.signer.trim()
        require(signer.isNotEmpty() && signer.length <= 120)
        withContext(NonCancellable) {
            val file = files.store(signature.png, "png")
            val committed = try {
                changeStatus(id, SyncOperationType.COMPLETE, InterventionStatus.COMPLETED, file, signer)
            } catch (error: Exception) {
                files.delete(file)
                throw error
            }
            if (committed) scheduleSync() else files.delete(file)
        }
    }

    override suspend fun reassign(id: String, technicianId: String) {
        database.withTransaction {
            val row = requireNotNull(dao.intervention(id))
            check(row.status == InterventionStatus.SCHEDULED.name && row.syncState == SyncState.SYNCED.name)
            check(technicianId != row.technicianId && dao.hasTechnician(technicianId))
            val now = clock.millis()
            val payload = JSONObject()
                .put("id", id)
                .put("status", row.status)
                .put("updatedAt", now)
                .put("technicianId", technicianId)
                .put("previousTechnicianId", row.technicianId)
            dao.updateIntervention(row.copy(technicianId = technicianId, acceptedAt = null, syncState = SyncState.PENDING.name, updatedAt = now))
            enqueue(row, SyncOperationType.REASSIGN, payload, now)
        }
        scheduleSync()
    }

    override suspend fun accept(id: String, technicianId: String) {
        val changed = database.withTransaction {
            val row = dao.intervention(id) ?: return@withTransaction false
            if (row.technicianId != technicianId || row.status != InterventionStatus.SCHEDULED.name ||
                row.syncState == SyncState.ERROR.name || row.acceptedAt != null
            ) return@withTransaction false
            val now = maxOf(clock.millis(), (dao.lastOperationTime(id) ?: 0L) + 1)
            val payload = JSONObject()
                .put("id", id)
                .put("status", row.status)
                .put("updatedAt", now)
                .put("acceptedAt", now)
                .put("previousTechnicianId", technicianId)
            dao.updateIntervention(row.copy(acceptedAt = now, syncState = SyncState.PENDING.name, updatedAt = now))
            enqueue(row, SyncOperationType.ACCEPT, payload, now)
            true
        }
        if (changed) scheduleSync()
    }

    private suspend fun requireEditable(id: String) {
        val row = requireNotNull(dao.intervention(id))
        check(row.status == InterventionStatus.IN_PROGRESS.name && row.syncState != SyncState.ERROR.name)
    }

    private suspend fun changeStatus(
        id: String,
        type: SyncOperationType,
        target: InterventionStatus,
        signatureId: String? = null,
        signer: String? = null,
    ): Boolean = database.withTransaction {
        val row = dao.intervention(id) ?: return@withTransaction false
        val current = InterventionStatus.valueOf(row.status)
        val allowed = when (type) {
            SyncOperationType.START -> current == InterventionStatus.SCHEDULED
            SyncOperationType.COMPLETE -> current == InterventionStatus.IN_PROGRESS
            SyncOperationType.REASSIGN, SyncOperationType.ACCEPT -> false
        }
        if (!allowed || row.syncState == SyncState.ERROR.name) return@withTransaction false
        val checklist = if (type == SyncOperationType.COMPLETE) dao.checklist(id) else emptyList()
        check(checklist.all { it.checked })
        val now = maxOf(clock.millis(), (dao.lastOperationTime(id) ?: 0L) + 1)
        val payload = JSONObject()
            .put("id", id)
            .put("status", target.name)
            .put("updatedAt", now)
            .put("previousTechnicianId", row.technicianId)
        if (checklist.isNotEmpty()) {
            payload.put("checklist", JSONArray(checklist.map {
                JSONObject().put("id", it.id).put("checked", it.checked)
            }))
        }
        val evidence = if (type == SyncOperationType.COMPLETE) {
            val draft = requireNotNull(dao.evidence(id))
            check(draft.beforePhotoId != null || draft.afterPhotoId != null)
            requireNotNull(signatureId)
            requireNotNull(signer)
            draft.copy(signatureId = signatureId, signer = signer, signedAt = now).also { signed ->
                dao.putEvidence(signed)
                payload.put("evidence", JSONObject()
                    .put("beforePhotoId", signed.beforePhotoId)
                    .put("afterPhotoId", signed.afterPhotoId)
                    .put("observations", signed.observations)
                    .put("signatureId", signatureId)
                    .put("signer", signer)
                    .put("signedAt", now))
            }
        } else null
        dao.updateIntervention(row.copy(
            status = target.name,
            syncState = SyncState.PENDING.name,
            updatedAt = now,
            photoUri = evidence?.beforePhotoId ?: evidence?.afterPhotoId ?: row.photoUri,
            signaturePath = evidence?.signatureId ?: row.signaturePath,
        ))
        enqueue(row, type, payload, now)
        true
    }

    private suspend fun enqueue(row: InterventionRow, type: SyncOperationType, payload: JSONObject, now: Long) {
        dao.putOperation(
            OutboxRow(
                id = UUID.randomUUID().toString(),
                interventionId = row.id,
                type = type.name,
                payload = payload.toString(),
                baseRevision = row.serverRevision,
                previousStatus = row.status,
                createdAt = now,
            ),
        )
    }

    override suspend fun synchronize(onProgress: suspend (SyncProgress) -> Unit): SyncReport = syncLock.withLock {
        seed()
        var sent = 0
        var retryable = 0
        var conflicts = 0
        var rejected = 0
        val operations = dao.operations()
        val blocked = operations.filter { it.remoteRevision != null || it.lastError == REJECTED }.map { it.interventionId }.toSet()
        val batch = operations.filterNot { it.interventionId in blocked }
        onProgress(SyncProgress(batch.size, SyncReport(sent, retryable, conflicts, rejected)))
        for (queued in batch) {
            val operation = dao.firstOperationFor(queued.interventionId) ?: continue
            if (operation.id != queued.id || operation.remoteRevision != null) continue
            when (val result = gateway.send(operation)) {
                is SendOutcome.Accepted -> {
                    acknowledge(operation, result.status)
                    sent++
                }
                is SendOutcome.Conflict -> {
                    val owner = JSONObject(operation.payload).optString("previousTechnicianId")
                    val matchingStart = operation.type == SyncOperationType.START.name &&
                        result.status.status == InterventionStatus.IN_PROGRESS.name &&
                        owner.isNotEmpty() && owner == result.status.technicianId
                    if (matchingStart) {
                        acknowledge(operation, result.status)
                        sent++
                    } else {
                        storeConflict(operation, result.status)
                        conflicts++
                    }
                }
                SendOutcome.Rejected -> {
                    database.withTransaction {
                        val current = dao.operation(operation.id) ?: return@withTransaction
                        val local = dao.intervention(operation.interventionId) ?: return@withTransaction
                        dao.updateIntervention(local.copy(syncState = SyncState.ERROR.name))
                        dao.putOperation(current.copy(attempts = current.attempts + 1, lastError = REJECTED))
                    }
                    rejected++
                }
                SendOutcome.Retry -> {
                    database.withTransaction {
                        val current = dao.operation(operation.id) ?: return@withTransaction
                        dao.putOperation(current.copy(attempts = current.attempts + 1, lastError = "network"))
                    }
                    retryable++
                }
            }
            onProgress(SyncProgress(batch.size, SyncReport(sent, retryable, conflicts, rejected)))
        }
        if (!refresh()) retryable++
        SyncReport(sent, retryable, conflicts, rejected)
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
        val rejected = withContext(NonCancellable) { resolveRejected(operationId, resolution) }
        if (rejected) return
        val retry = database.withTransaction {
            val operation = dao.operation(operationId) ?: return@withTransaction false
            val revision = operation.remoteRevision ?: return@withTransaction false
            val remoteStatus = operation.remoteStatus ?: return@withTransaction false
            val local = dao.intervention(operation.interventionId) ?: return@withTransaction false
            when (resolution) {
                ConflictResolution.KEEP_REMOTE -> {
                    dao.updateIntervention(
                        local.copy(
                            status = remoteStatus,
                            technicianId = operation.remoteTechnicianId ?: local.technicianId,
                            acceptedAt = if (operation.type == SyncOperationType.ACCEPT.name) null else local.acceptedAt,
                            updatedAt = operation.remoteUpdatedAt ?: local.updatedAt,
                            syncState = SyncState.SYNCED.name,
                            serverRevision = revision,
                        ),
                    )
                    dao.deleteOperationsFor(operation.interventionId)
                    false
                }
                ConflictResolution.RETRY_LOCAL -> {
                    check(operation.canRetryConflict())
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
                            remoteTechnicianId = null,
                            remoteUpdatedAt = null,
                        ),
                    )
                    true
                }
            }
        }
        if (retry) scheduleSync()
    }

    /**
     * A rejected operation has no server snapshot. Retrying resends it unchanged. Keeping the server
     * version discards every queued change for the intervention, restores the last acknowledged state
     * and lets the next pull apply newer server data.
     */
    private suspend fun resolveRejected(operationId: String, resolution: ConflictResolution): Boolean {
        val obsoleteSignature = database.withTransaction {
            val operation = dao.operation(operationId)
            if (operation?.lastError != REJECTED) return@withTransaction null
            val local = dao.intervention(operation.interventionId) ?: return@withTransaction null
            when (resolution) {
                ConflictResolution.RETRY_LOCAL -> {
                    dao.putOperation(operation.copy(lastError = null))
                    dao.updateIntervention(local.copy(syncState = SyncState.PENDING.name))
                    Optional.empty()
                }
                ConflictResolution.KEEP_REMOTE -> {
                    val discarded = dao.operations().filter { it.interventionId == local.id }
                    val type = SyncOperationType.valueOf(operation.type)
                    val owner = JSONObject(operation.payload).optString("previousTechnicianId")
                    val completed = operation.previousStatus == InterventionStatus.COMPLETED.name
                    val evidence = dao.evidence(local.id)
                    val unsigned = discarded.any { it.type == SyncOperationType.COMPLETE.name } &&
                        evidence?.signatureId != null
                    if (unsigned) {
                        dao.putEvidence(requireNotNull(evidence).copy(signatureId = null, signer = null, signedAt = null))
                    }
                    dao.updateIntervention(
                        local.copy(
                            status = operation.previousStatus,
                            technicianId = if (type == SyncOperationType.REASSIGN && owner.isNotEmpty()) owner else local.technicianId,
                            acceptedAt = if (type == SyncOperationType.ACCEPT) null else local.acceptedAt,
                            syncState = SyncState.SYNCED.name,
                            serverRevision = operation.baseRevision,
                            signaturePath = if (completed) local.signaturePath else null,
                        ),
                    )
                    dao.deleteOperationsFor(local.id)
                    Optional.ofNullable(evidence?.signatureId?.takeIf { unsigned })
                }
            }
        } ?: return false
        obsoleteSignature.orElse(null)?.let { files.deleteQuietly(it) }
        scheduleSync()
        return true
    }

    override suspend fun purgeEvidence() = withContext(NonCancellable) {
        val now = clock.millis()
        if (gateway.uploadsEvidence) {
            val uploaded = database.withTransaction {
                dao.uploadedEvidenceSignedBefore(now - EVIDENCE_RETENTION_MILLIS).flatMap { row ->
                    val local = dao.intervention(row.interventionId)
                    if (local != null) dao.updateIntervention(local.copy(photoUri = null, signaturePath = null))
                    dao.putEvidence(row.copy(beforePhotoId = null, afterPhotoId = null, signatureId = null))
                    listOfNotNull(row.beforePhotoId, row.afterPhotoId, row.signatureId)
                }
            }
            uploaded.forEach { files.deleteQuietly(it) }
        }
        val referenced = dao.allEvidence()
            .flatMap { listOfNotNull(it.beforePhotoId, it.afterPhotoId, it.signatureId) }
            .toSet()
        files.deleteUnreferenced(referenced, now - ORPHAN_GRACE_MILLIS)
        Unit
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
                remoteTechnicianId = remote.technicianId,
                remoteUpdatedAt = remote.updatedAt,
            ),
        )
    }
}

private const val REJECTED = "rejected"
private const val EVIDENCE_RETENTION_MILLIS = 7L * 24 * 60 * 60 * 1000
private const val ORPHAN_GRACE_MILLIS = 24L * 60 * 60 * 1000

private fun OutboxRow.canRetryConflict(): Boolean {
    val status = remoteStatus ?: return false
    val owner = JSONObject(payload).optString("previousTechnicianId")
    if (remoteTechnicianId != null && owner.isNotEmpty() && remoteTechnicianId != owner) return false
    return when (SyncOperationType.valueOf(type)) {
        SyncOperationType.START, SyncOperationType.REASSIGN, SyncOperationType.ACCEPT -> status == InterventionStatus.SCHEDULED.name
        SyncOperationType.COMPLETE -> status == InterventionStatus.IN_PROGRESS.name
    }
}

private fun InterventionRow.withRemote(remote: ServerStatus) = copy(
    status = remote.status,
    technicianId = remote.technicianId ?: technicianId,
    acceptedAt = remote.acceptedAt ?: acceptedAt.takeIf { remote.technicianId == null || remote.technicianId == technicianId },
    updatedAt = remote.updatedAt,
    syncState = SyncState.SYNCED.name,
    serverRevision = remote.revision,
)

private fun InterventionRow.toDomain() = Intervention(
    id, reference, title, client, address, description, latitude, longitude,
    Instant.ofEpochMilli(scheduledAt), Priority.valueOf(priority), InterventionStatus.valueOf(status),
    technicianId, Instant.ofEpochMilli(updatedAt), SyncState.valueOf(syncState), photoUri, signaturePath,
    acceptedAt?.let(Instant::ofEpochMilli),
)
