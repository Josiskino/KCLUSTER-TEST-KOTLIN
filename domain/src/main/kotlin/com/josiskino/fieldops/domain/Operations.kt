package com.josiskino.fieldops.domain

import java.time.Instant
import kotlinx.coroutines.flow.Flow

enum class Role { TECHNICIAN, MANAGER }
enum class Language(val tag: String) { SYSTEM(""), ENGLISH("en"), FRENCH("fr") }
enum class Priority { NORMAL, HIGH, URGENT }
enum class InterventionStatus { SCHEDULED, IN_PROGRESS, COMPLETED, CANCELLED }
enum class SyncState { SYNCED, PENDING, ERROR }
enum class SyncOperationType { START, COMPLETE, REASSIGN, ACCEPT }
/**
 * Resolves a conflicted or rejected operation. For a rejection, RETRY_LOCAL resends the unchanged
 * operation and KEEP_REMOTE discards the queued changes and restores the last acknowledged state.
 */
enum class ConflictResolution { RETRY_LOCAL, KEEP_REMOTE }

data class Intervention(
    val id: String,
    val reference: String,
    val title: String,
    val client: String,
    val address: String,
    val description: String,
    val latitude: Double,
    val longitude: Double,
    val scheduledAt: Instant,
    val priority: Priority,
    val status: InterventionStatus,
    val technicianId: String,
    val updatedAt: Instant,
    val syncState: SyncState,
    val photoUri: String? = null,
    val signaturePath: String? = null,
    val acceptedAt: Instant? = null,
)

data class Technician(
    val id: String,
    val name: String,
    val zone: String,
    val latitude: Double,
    val longitude: Double,
    val lastActivityAt: Instant,
)

data class ChecklistItem(
    val id: String,
    val interventionId: String,
    val label: String,
    val checked: Boolean,
)

data class SyncOperation(
    val id: String,
    val interventionId: String,
    val type: SyncOperationType,
    val createdAt: Instant,
    val attempts: Int,
    val lastError: String?,
    val localStatus: InterventionStatus,
    val remoteStatus: InterventionStatus?,
    val remoteTechnicianId: String? = null,
    val canRetryConflict: Boolean = false,
)

data class SyncReport(val sent: Int, val retryable: Int, val conflicts: Int, val rejected: Int = 0)

data class SyncProgress(val total: Int, val report: SyncReport) {
    val processed: Int get() = report.sent + report.retryable + report.conflicts + report.rejected
}

interface OperationsRepository {
    val interventions: Flow<List<Intervention>>
    val technicians: Flow<List<Technician>>
    val outbox: Flow<List<SyncOperation>>
    val remoteChanges: Flow<Unit>

    fun observeChecklist(interventionId: String): Flow<List<ChecklistItem>>
    suspend fun setChecklistItem(interventionId: String, itemId: String, checked: Boolean)
    suspend fun start(id: String)
    fun observeEvidence(interventionId: String): Flow<InterventionEvidence>
    suspend fun savePhoto(interventionId: String, slot: PhotoSlot, jpeg: ByteArray)
    suspend fun saveObservations(interventionId: String, observations: String)
    suspend fun loadEvidenceFile(id: String): ByteArray?
    suspend fun complete(id: String, signature: ClientSignature)
    suspend fun reassign(id: String, technicianId: String)
    suspend fun accept(id: String, technicianId: String)
    suspend fun refresh(): Boolean
    suspend fun synchronize(onProgress: suspend (SyncProgress) -> Unit = {}): SyncReport
    suspend fun resolveConflict(operationId: String, resolution: ConflictResolution)

    /**
     * Deletes local photo and signature files once the server holds them and the retention period
     * has passed, plus abandoned files that no record references.
     */
    suspend fun purgeEvidence()
}

interface WorkspacePreferences {
    val role: Flow<Role>
    val language: Flow<Language>
    val technicianId: Flow<String>

    suspend fun setRole(role: Role)
    suspend fun setLanguage(language: Language)
    suspend fun setTechnicianId(id: String)
}
