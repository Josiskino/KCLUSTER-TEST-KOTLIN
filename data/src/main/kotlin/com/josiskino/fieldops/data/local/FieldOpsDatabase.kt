package com.josiskino.fieldops.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "interventions")
internal data class InterventionRow(
    @PrimaryKey val id: String,
    val reference: String,
    val title: String,
    val client: String,
    val address: String,
    val description: String,
    val latitude: Double,
    val longitude: Double,
    val scheduledAt: Long,
    val priority: String,
    val status: String,
    val technicianId: String,
    val updatedAt: Long,
    val syncState: String,
    val serverRevision: Long = 0,
    val photoUri: String? = null,
    val signaturePath: String? = null,
    val acceptedAt: Long? = null,
)

@Entity(tableName = "technicians")
internal data class TechnicianRow(
    @PrimaryKey val id: String,
    val name: String,
    val zone: String,
    val latitude: Double,
    val longitude: Double,
    val lastActivityAt: Long,
)

@Entity(tableName = "checklist", indices = [Index("interventionId")])
internal data class ChecklistRow(
    @PrimaryKey val id: String,
    val interventionId: String,
    val label: String,
    val checked: Boolean,
)

@Entity(tableName = "intervention_evidence")
internal data class EvidenceRow(
    @PrimaryKey val interventionId: String,
    val beforePhotoId: String? = null,
    val afterPhotoId: String? = null,
    val observations: String = "",
    val signatureId: String? = null,
    val signer: String? = null,
    val signedAt: Long? = null,
)

@Entity(tableName = "outbox", indices = [Index("interventionId")])
internal data class OutboxRow(
    @PrimaryKey val id: String,
    val interventionId: String,
    val type: String,
    val payload: String,
    val baseRevision: Long,
    val previousStatus: String,
    val createdAt: Long,
    val attempts: Int = 0,
    val lastError: String? = null,
    val remoteStatus: String? = null,
    val remoteRevision: Long? = null,
    val remoteTechnicianId: String? = null,
    val remoteUpdatedAt: Long? = null,
)

@Dao
internal interface OperationsDao {
    @Query("SELECT * FROM interventions ORDER BY scheduledAt, id")
    fun observeInterventions(): Flow<List<InterventionRow>>

    @Query("SELECT * FROM technicians ORDER BY name")
    fun observeTechnicians(): Flow<List<TechnicianRow>>

    @Query("SELECT * FROM checklist WHERE interventionId = :interventionId ORDER BY id")
    fun observeChecklist(interventionId: String): Flow<List<ChecklistRow>>

    @Query("SELECT * FROM checklist WHERE interventionId = :interventionId ORDER BY id")
    suspend fun checklist(interventionId: String): List<ChecklistRow>

    @Query("UPDATE checklist SET checked = :checked WHERE id = :id AND interventionId = :interventionId")
    suspend fun setChecklistItem(interventionId: String, id: String, checked: Boolean)

    @Query("SELECT * FROM intervention_evidence WHERE interventionId = :id")
    fun observeEvidence(id: String): Flow<EvidenceRow?>

    @Query("SELECT * FROM intervention_evidence WHERE interventionId = :id")
    suspend fun evidence(id: String): EvidenceRow?

    @Upsert
    suspend fun putEvidence(row: EvidenceRow)

    @Query("SELECT * FROM intervention_evidence")
    suspend fun allEvidence(): List<EvidenceRow>

    @Query(
        """
        SELECT intervention_evidence.* FROM intervention_evidence
        JOIN interventions ON interventions.id = intervention_evidence.interventionId
        WHERE intervention_evidence.signedAt < :cutoff
            AND interventions.status = 'COMPLETED' AND interventions.syncState = 'SYNCED'
            AND NOT EXISTS (SELECT 1 FROM outbox WHERE outbox.interventionId = interventions.id)
        """,
    )
    suspend fun uploadedEvidenceSignedBefore(cutoff: Long): List<EvidenceRow>

    @Query("SELECT * FROM outbox ORDER BY createdAt, id")
    fun observeOutbox(): Flow<List<OutboxRow>>

    @Query("SELECT EXISTS(SELECT 1 FROM technicians WHERE id = :id)")
    suspend fun hasTechnician(id: String): Boolean

    @Query("SELECT * FROM interventions WHERE id = :id")
    suspend fun intervention(id: String): InterventionRow?

    @Query("SELECT * FROM outbox WHERE id = :id")
    suspend fun operation(id: String): OutboxRow?

    @Query("SELECT * FROM outbox WHERE interventionId = :id ORDER BY createdAt, id LIMIT 1")
    suspend fun firstOperationFor(id: String): OutboxRow?

    @Query("SELECT MAX(createdAt) FROM outbox WHERE interventionId = :id")
    suspend fun lastOperationTime(id: String): Long?

    @Query("DELETE FROM outbox WHERE interventionId = :id")
    suspend fun deleteOperationsFor(id: String)

    @Query("SELECT * FROM outbox ORDER BY createdAt, id")
    suspend fun operations(): List<OutboxRow>

    @Query("DELETE FROM outbox WHERE id = :id")
    suspend fun deleteOperation(id: String)

    @Query("SELECT EXISTS(SELECT 1 FROM technicians)")
    suspend fun hasSeed(): Boolean

    @Insert
    suspend fun insertInterventions(rows: List<InterventionRow>)

    @Insert
    suspend fun insertTechnicians(rows: List<TechnicianRow>)

    @Insert
    suspend fun insertChecklist(rows: List<ChecklistRow>)

    @Update
    suspend fun updateIntervention(row: InterventionRow)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putOperation(row: OutboxRow)
}

@Database(
    entities = [InterventionRow::class, TechnicianRow::class, ChecklistRow::class, EvidenceRow::class, OutboxRow::class],
    version = 8,
    exportSchema = true,
)
internal abstract class FieldOpsDatabase : RoomDatabase() {
    abstract fun operations(): OperationsDao
}
