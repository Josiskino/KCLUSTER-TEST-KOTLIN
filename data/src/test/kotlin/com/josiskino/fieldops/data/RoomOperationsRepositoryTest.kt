package com.josiskino.fieldops.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.josiskino.fieldops.data.local.EvidenceFiles
import com.josiskino.fieldops.data.local.FieldOpsDatabase
import com.josiskino.fieldops.data.local.OutboxRow
import com.josiskino.fieldops.data.remote.SendOutcome
import com.josiskino.fieldops.data.remote.ServerStatus
import com.josiskino.fieldops.data.remote.SyncGateway
import com.josiskino.fieldops.domain.ClientSignature
import com.josiskino.fieldops.domain.ConflictResolution
import com.josiskino.fieldops.domain.InterventionStatus
import com.josiskino.fieldops.domain.PhotoSlot
import com.josiskino.fieldops.domain.SyncOperationType
import com.josiskino.fieldops.domain.SyncReport
import com.josiskino.fieldops.domain.SyncState
import com.josiskino.fieldops.domain.isOverdue
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class RoomOperationsRepositoryTest {
    private lateinit var database: FieldOpsDatabase
    private lateinit var directory: File
    private lateinit var files: EvidenceFiles
    private lateinit var gateway: FakeGateway
    private lateinit var repository: RoomOperationsRepository
    private val clock = MutableClock(Instant.parse("2026-12-05T08:00:00Z"))
    private var scheduled = 0

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            FieldOpsDatabase::class.java,
        ).allowMainThreadQueries().build()
        directory = Files.createTempDirectory("evidence").toFile()
        files = EvidenceFiles(directory)
        gateway = FakeGateway()
        repository = RoomOperationsRepository(database, gateway, files, clock) { scheduled++ }
    }

    @After
    fun tearDown() {
        database.close()
        directory.deleteRecursively()
    }

    @Test
    fun seedsTwoCrewsOfTechnicians() = runTest {
        assertEquals(36, repository.interventions.first().size)
        assertEquals(12, repository.technicians.first().size)
    }

    @Test
    fun theSecondCrewStartsTheDayOnSchedule() = runTest {
        val now = clock.instant()
        val crew = repository.interventions.first().filter { it.technicianId in (7..12).map { n -> "tech-$n" } }
        assertEquals(12, crew.size)
        assertTrue(crew.none { it.isOverdue(now) }, "New technicians must not all be late")
        assertTrue(crew.any { it.status == InterventionStatus.COMPLETED })
    }

    @Test
    fun startQueuesAPendingOperationAndSchedulesSync() = runTest {
        seed()

        repository.start(SCHEDULED_JOB)

        val intervention = intervention(SCHEDULED_JOB)
        assertEquals(InterventionStatus.IN_PROGRESS.name, intervention.status)
        assertEquals(SyncState.PENDING.name, intervention.syncState)
        val operation = dao.operations().single()
        assertEquals(SyncOperationType.START.name, operation.type)
        assertEquals(InterventionStatus.SCHEDULED.name, operation.previousStatus)
        assertEquals("tech-1", JSONObject(operation.payload).getString("previousTechnicianId"))
        assertEquals(1, scheduled)
    }

    @Test
    fun startIgnoresAnInterventionThatIsNotScheduled() = runTest {
        seed()

        repository.start(IN_PROGRESS_JOB)

        assertTrue(dao.operations().isEmpty())
        assertEquals(0, scheduled)
    }

    @Test
    fun completeRequiresTheWholeChecklist() = runTest {
        seed()
        repository.savePhoto(IN_PROGRESS_JOB, PhotoSlot.BEFORE, JPEG)

        assertFailsWith<IllegalStateException> { repository.complete(IN_PROGRESS_JOB, signature()) }

        assertEquals(InterventionStatus.IN_PROGRESS.name, intervention(IN_PROGRESS_JOB).status)
        assertEquals(1, evidenceFileCount(), "Only the photo remains after a refused closure")
    }

    @Test
    fun completeRequiresAPhoto() = runTest {
        seed()
        checkAll(IN_PROGRESS_JOB)

        assertFails { repository.complete(IN_PROGRESS_JOB, signature()) }

        assertTrue(dao.operations().isEmpty())
        assertEquals(0, evidenceFileCount())
    }

    @Test
    fun completeStoresSignedEvidenceWithTheOperation() = runTest {
        seed()
        prepareClosure(IN_PROGRESS_JOB)

        repository.complete(IN_PROGRESS_JOB, signature(" Client name "))

        val evidence = repository.observeEvidence(IN_PROGRESS_JOB).first()
        assertEquals("Client name", evidence.signer)
        assertNotNull(evidence.signatureId)
        assertEquals(clock.instant(), evidence.signedAt)
        val payload = JSONObject(dao.operations().single().payload)
        assertEquals(InterventionStatus.COMPLETED.name, payload.getString("status"))
        assertEquals(3, payload.getJSONArray("checklist").length())
        assertEquals(evidence.signatureId, payload.getJSONObject("evidence").getString("signatureId"))
        assertEquals(InterventionStatus.COMPLETED.name, intervention(IN_PROGRESS_JOB).status)
    }

    @Test
    fun replacingAPhotoDeletesThePreviousFile() = runTest {
        seed()

        repository.savePhoto(IN_PROGRESS_JOB, PhotoSlot.BEFORE, JPEG)
        val first = repository.observeEvidence(IN_PROGRESS_JOB).first().beforePhotoId
        repository.savePhoto(IN_PROGRESS_JOB, PhotoSlot.BEFORE, JPEG)

        val second = repository.observeEvidence(IN_PROGRESS_JOB).first().beforePhotoId
        assertTrue(first != second)
        assertEquals(1, evidenceFileCount())
    }

    @Test
    fun evidenceCannotChangeOutsideAnInterventionInProgress() = runTest {
        seed()

        assertFailsWith<IllegalStateException> { repository.savePhoto(SCHEDULED_JOB, PhotoSlot.BEFORE, JPEG) }
        assertFailsWith<IllegalStateException> { repository.saveObservations(SCHEDULED_JOB, "Note") }
        assertEquals(0, evidenceFileCount())
    }

    @Test
    fun synchronizeAcknowledgesQueuedOperationsInOrder() = runTest {
        seed()
        repository.start(SCHEDULED_JOB)
        clock.advance(60)
        prepareClosure(SCHEDULED_JOB)
        repository.complete(SCHEDULED_JOB, signature())

        val report = repository.synchronize()

        assertEquals(SyncReport(sent = 2, retryable = 0, conflicts = 0), report)
        assertEquals(listOf(SyncOperationType.START.name, SyncOperationType.COMPLETE.name), gateway.sent.map { it.type })
        assertEquals(listOf(0L, 1L), gateway.sent.map { it.baseRevision })
        assertEquals(InterventionStatus.IN_PROGRESS.name, gateway.sent[1].previousStatus)
        val synced = intervention(SCHEDULED_JOB)
        assertEquals(SyncState.SYNCED.name, synced.syncState)
        assertEquals(InterventionStatus.COMPLETED.name, synced.status)
        assertEquals(2, synced.serverRevision)
        assertTrue(dao.operations().isEmpty())
    }

    @Test
    fun networkFailureKeepsTheOperationForRetry() = runTest {
        seed()
        repository.start(SCHEDULED_JOB)
        gateway.outcome = { SendOutcome.Retry }

        val report = repository.synchronize()

        assertEquals(1, report.retryable)
        val operation = dao.operations().single()
        assertEquals(1, operation.attempts)
        assertEquals("network", operation.lastError)
        assertEquals(SyncState.PENDING.name, intervention(SCHEDULED_JOB).syncState)
    }

    @Test
    fun aFailedPullCountsAsRetryable() = runTest {
        seed()
        gateway.pullFailure = IOException("offline")

        assertEquals(SyncReport(0, 1, 0), repository.synchronize())
    }

    @Test
    fun laterOperationsWaitBehindAFailedOperation() = runTest {
        seed()
        repository.start(SCHEDULED_JOB)
        prepareClosure(SCHEDULED_JOB)
        clock.advance(60)
        repository.complete(SCHEDULED_JOB, signature())
        gateway.outcome = { SendOutcome.Retry }

        repository.synchronize()

        assertEquals(1, gateway.sent.size, "The completion must not overtake the unsent start")
        assertEquals(2, dao.operations().size)
    }

    @Test
    fun conflictMarksTheInterventionAndOffersResolution() = runTest {
        seed()
        repository.start(SCHEDULED_JOB)
        gateway.outcome = { SendOutcome.Conflict(ServerStatus(SCHEDULED_JOB, "SCHEDULED", 4, 99, "tech-1")) }

        val report = repository.synchronize()

        assertEquals(1, report.conflicts)
        assertEquals(SyncState.ERROR.name, intervention(SCHEDULED_JOB).syncState)
        val operation = repository.outbox.first().single()
        assertEquals("conflict", operation.lastError)
        assertEquals(InterventionStatus.SCHEDULED, operation.remoteStatus)
        assertTrue(operation.canRetryConflict)
    }

    @Test
    fun aMatchingStartConflictIsTreatedAsAcknowledged() = runTest {
        seed()
        repository.start(SCHEDULED_JOB)
        gateway.outcome = { SendOutcome.Conflict(ServerStatus(SCHEDULED_JOB, "IN_PROGRESS", 2, 99, "tech-1")) }

        val report = repository.synchronize()

        assertEquals(SyncReport(1, 0, 0), report)
        assertEquals(SyncState.SYNCED.name, intervention(SCHEDULED_JOB).syncState)
        assertEquals(2, intervention(SCHEDULED_JOB).serverRevision)
    }

    @Test
    fun keepRemoteAdoptsTheServerVersionAndClearsTheQueue() = runTest {
        seed()
        repository.start(SCHEDULED_JOB)
        gateway.outcome = { SendOutcome.Conflict(ServerStatus(SCHEDULED_JOB, "SCHEDULED", 4, 99, "tech-3")) }
        repository.synchronize()
        val operation = dao.operations().single()

        repository.resolveConflict(operation.id, ConflictResolution.KEEP_REMOTE)

        val resolved = intervention(SCHEDULED_JOB)
        assertEquals(InterventionStatus.SCHEDULED.name, resolved.status)
        assertEquals("tech-3", resolved.technicianId)
        assertEquals(SyncState.SYNCED.name, resolved.syncState)
        assertEquals(4, resolved.serverRevision)
        assertTrue(dao.operations().isEmpty())
    }

    @Test
    fun retryLocalRebasesTheOperationOnTheServerRevision() = runTest {
        seed()
        repository.start(SCHEDULED_JOB)
        gateway.outcome = { SendOutcome.Conflict(ServerStatus(SCHEDULED_JOB, "SCHEDULED", 4, 99, "tech-1")) }
        repository.synchronize()
        val conflicted = dao.operations().single()
        scheduled = 0

        repository.resolveConflict(conflicted.id, ConflictResolution.RETRY_LOCAL)

        val retried = dao.operations().single()
        assertTrue(retried.id != conflicted.id)
        assertEquals(4, retried.baseRevision)
        assertNull(retried.lastError)
        assertNull(retried.remoteRevision)
        assertEquals(SyncState.PENDING.name, intervention(SCHEDULED_JOB).syncState)
        assertEquals(1, scheduled)
    }

    @Test
    fun retryLocalIsRefusedWhenAnotherTechnicianOwnsTheJob() = runTest {
        seed()
        repository.start(SCHEDULED_JOB)
        gateway.outcome = { SendOutcome.Conflict(ServerStatus(SCHEDULED_JOB, "SCHEDULED", 4, 99, "tech-2")) }
        repository.synchronize()
        val operation = dao.operations().single()

        assertEquals(false, repository.outbox.first().single().canRetryConflict)
        assertFailsWith<IllegalStateException> {
            repository.resolveConflict(operation.id, ConflictResolution.RETRY_LOCAL)
        }
    }

    @Test
    fun rejectionBlocksTheInterventionUntilResolved() = runTest {
        seed()
        repository.start(SCHEDULED_JOB)
        gateway.outcome = { SendOutcome.Rejected }

        assertEquals(1, repository.synchronize().rejected)
        assertEquals(SyncState.ERROR.name, intervention(SCHEDULED_JOB).syncState)
        assertEquals("rejected", dao.operations().single().lastError)

        gateway.sent.clear()
        gateway.outcome = { accepted(it) }
        repository.synchronize()
        assertTrue(gateway.sent.isEmpty(), "A rejected operation is not resent automatically")
    }

    @Test
    fun retryingARejectionResendsTheOperation() = runTest {
        seed()
        repository.start(SCHEDULED_JOB)
        gateway.outcome = { SendOutcome.Rejected }
        repository.synchronize()
        val rejected = dao.operations().single()

        repository.resolveConflict(rejected.id, ConflictResolution.RETRY_LOCAL)

        assertNull(dao.operations().single().lastError)
        assertEquals(SyncState.PENDING.name, intervention(SCHEDULED_JOB).syncState)
        gateway.outcome = { accepted(it) }
        assertEquals(1, repository.synchronize().sent)
        assertEquals(SyncState.SYNCED.name, intervention(SCHEDULED_JOB).syncState)
    }

    @Test
    fun discardingARejectedClosureRestoresTheWorkInProgress() = runTest {
        seed()
        prepareClosure(IN_PROGRESS_JOB)
        repository.complete(IN_PROGRESS_JOB, signature())
        gateway.outcome = { SendOutcome.Rejected }
        repository.synchronize()
        val rejected = dao.operations().single()
        assertEquals(2, evidenceFileCount())

        repository.resolveConflict(rejected.id, ConflictResolution.KEEP_REMOTE)

        val restored = intervention(IN_PROGRESS_JOB)
        assertEquals(InterventionStatus.IN_PROGRESS.name, restored.status)
        assertEquals(SyncState.SYNCED.name, restored.syncState)
        assertNull(restored.signaturePath)
        assertTrue(dao.operations().isEmpty())
        val evidence = repository.observeEvidence(IN_PROGRESS_JOB).first()
        assertNull(evidence.signatureId)
        assertNull(evidence.signer)
        assertNotNull(evidence.afterPhotoId, "The photo stays available for a new closure")
        assertEquals(1, evidenceFileCount())

        gateway.outcome = { accepted(it) }
        repository.complete(IN_PROGRESS_JOB, signature())
        assertEquals(1, repository.synchronize().sent)
    }

    @Test
    fun discardingARejectionAlsoDropsLaterQueuedChanges() = runTest {
        seed()
        repository.start(SCHEDULED_JOB)
        clock.advance(60)
        prepareClosure(SCHEDULED_JOB)
        repository.complete(SCHEDULED_JOB, signature())
        gateway.outcome = { SendOutcome.Rejected }
        repository.synchronize()
        val rejected = dao.operations().first()
        assertEquals(SyncOperationType.START.name, rejected.type)

        repository.resolveConflict(rejected.id, ConflictResolution.KEEP_REMOTE)

        assertEquals(InterventionStatus.SCHEDULED.name, intervention(SCHEDULED_JOB).status)
        assertTrue(dao.operations().isEmpty())
        assertNull(repository.observeEvidence(SCHEDULED_JOB).first().signatureId)
    }

    @Test
    fun discardingARejectedReassignmentRestoresTheOwner() = runTest {
        seed()
        repository.reassign(SCHEDULED_JOB, "tech-2")
        gateway.outcome = { SendOutcome.Rejected }
        repository.synchronize()

        repository.resolveConflict(dao.operations().single().id, ConflictResolution.KEEP_REMOTE)

        assertEquals("tech-1", intervention(SCHEDULED_JOB).technicianId)
        assertEquals(SyncState.SYNCED.name, intervention(SCHEDULED_JOB).syncState)
    }

    @Test
    fun refreshAppliesNewerServerStateOnlyToSyncedInterventions() = runTest {
        seed()
        repository.start(SCHEDULED_JOB)
        gateway.remote = listOf(
            ServerStatus(SCHEDULED_JOB, "COMPLETED", 9, 99, "tech-1"),
            ServerStatus(OTHER_SCHEDULED_JOB, "IN_PROGRESS", 3, 99, "tech-1"),
        )

        assertTrue(repository.refresh())

        assertEquals(InterventionStatus.IN_PROGRESS.name, intervention(SCHEDULED_JOB).status)
        assertEquals(SyncState.PENDING.name, intervention(SCHEDULED_JOB).syncState)
        assertEquals(InterventionStatus.IN_PROGRESS.name, intervention(OTHER_SCHEDULED_JOB).status)
        assertEquals(3, intervention(OTHER_SCHEDULED_JOB).serverRevision)
    }

    @Test
    fun reassignQueuesTheNewOwner() = runTest {
        seed()

        repository.reassign(SCHEDULED_JOB, "tech-2")

        assertEquals("tech-2", intervention(SCHEDULED_JOB).technicianId)
        val payload = JSONObject(dao.operations().single().payload)
        assertEquals("tech-2", payload.getString("technicianId"))
        assertEquals("tech-1", payload.getString("previousTechnicianId"))
        assertFailsWith<IllegalStateException> { repository.reassign(SCHEDULED_JOB, "tech-3") }
    }

    @Test
    fun acceptIsOnlyQueuedOnceForTheAssignedTechnician() = runTest {
        seed()

        repository.accept(SCHEDULED_JOB, "tech-2")
        assertTrue(dao.operations().isEmpty())

        repository.accept(SCHEDULED_JOB, "tech-1")
        repository.accept(SCHEDULED_JOB, "tech-1")

        assertEquals(1, dao.operations().size)
        assertNotNull(intervention(SCHEDULED_JOB).acceptedAt)
    }

    @Test
    fun purgesUploadedEvidenceAfterTheRetentionPeriod() = runTest {
        seed()
        closeAndSync(IN_PROGRESS_JOB)
        assertEquals(2, evidenceFileCount())
        clock.advance(Duration.ofDays(8).seconds)

        repository.purgeEvidence()

        assertEquals(0, evidenceFileCount())
        val evidence = repository.observeEvidence(IN_PROGRESS_JOB).first()
        assertNull(evidence.afterPhotoId)
        assertNull(evidence.signatureId)
        assertEquals("Client", evidence.signer, "The closure record outlives the files")
        assertNull(intervention(IN_PROGRESS_JOB).photoUri)
        assertNull(intervention(IN_PROGRESS_JOB).signaturePath)
    }

    @Test
    fun keepsRecentEvidence() = runTest {
        seed()
        closeAndSync(IN_PROGRESS_JOB)
        clock.advance(Duration.ofDays(6).seconds)

        repository.purgeEvidence()

        assertEquals(2, evidenceFileCount())
        assertNotNull(repository.observeEvidence(IN_PROGRESS_JOB).first().signatureId)
    }

    @Test
    fun keepsEvidenceThatNeverReachedAServer() = runTest {
        gateway.uploadsEvidence = false
        seed()
        closeAndSync(IN_PROGRESS_JOB)
        clock.advance(Duration.ofDays(30).seconds)

        repository.purgeEvidence()

        assertEquals(2, evidenceFileCount())
    }

    @Test
    fun keepsEvidenceWhileTheClosureIsQueued() = runTest {
        seed()
        prepareClosure(IN_PROGRESS_JOB)
        repository.complete(IN_PROGRESS_JOB, signature())
        clock.advance(Duration.ofDays(30).seconds)

        repository.purgeEvidence()

        assertEquals(2, evidenceFileCount())
    }

    @Test
    fun deletesOnlyStaleUnreferencedFiles() = runTest {
        seed()
        repository.savePhoto(IN_PROGRESS_JOB, PhotoSlot.BEFORE, JPEG)
        val kept = directory.listFiles().orEmpty().single()
        kept.setLastModified(clock.millis() - Duration.ofDays(3).toMillis())
        val stale = File(directory, "00000000-0000-0000-0000-000000000000.jpg").apply {
            writeBytes(JPEG)
            setLastModified(clock.millis() - Duration.ofDays(2).toMillis())
        }
        val staging = File(directory, "evidence-123.tmp").apply {
            writeBytes(JPEG)
            setLastModified(clock.millis() - Duration.ofDays(2).toMillis())
        }
        val fresh = File(directory, "11111111-1111-1111-1111-111111111111.png").apply {
            writeBytes(PNG)
            setLastModified(clock.millis())
        }

        repository.purgeEvidence()

        assertTrue(kept.exists())
        assertTrue(fresh.exists(), "A file being saved right now must survive")
        assertTrue(!stale.exists())
        assertTrue(!staging.exists())
    }

    private val dao get() = database.operations()

    private suspend fun seed() {
        repository.interventions.first()
    }

    private suspend fun intervention(id: String) = requireNotNull(dao.intervention(id))

    private suspend fun checkAll(id: String) {
        dao.checklist(id).forEach { repository.setChecklistItem(id, it.id, true) }
    }

    private suspend fun prepareClosure(id: String) {
        checkAll(id)
        repository.savePhoto(id, PhotoSlot.AFTER, JPEG)
    }

    private suspend fun closeAndSync(id: String) {
        prepareClosure(id)
        repository.complete(id, signature())
        assertEquals(1, repository.synchronize().sent)
    }

    private fun evidenceFileCount() = directory.listFiles().orEmpty().count { it.isFile }

    private fun signature(signer: String = "Client") = ClientSignature(signer, PNG)

    private class FakeGateway : SyncGateway {
        val sent = mutableListOf<OutboxRow>()
        var outcome: (OutboxRow) -> SendOutcome = ::accepted
        var remote = emptyList<ServerStatus>()
        var pullFailure: IOException? = null
        override var uploadsEvidence = true
        override val changes: Flow<Unit> = emptyFlow()

        override suspend fun send(operation: OutboxRow): SendOutcome {
            sent += operation
            return outcome(operation)
        }

        override suspend fun pull(): List<ServerStatus> {
            pullFailure?.let { throw it }
            return remote
        }
    }

    private class MutableClock(private var now: Instant) : Clock() {
        fun advance(seconds: Long) {
            now = now.plusSeconds(seconds)
        }

        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?): Clock = this
        override fun instant(): Instant = now
    }

    private companion object {
        const val SCHEDULED_JOB = "job-1"
        const val IN_PROGRESS_JOB = "job-2"
        const val OTHER_SCHEDULED_JOB = "job-4"
        val JPEG = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0x00, 0x01, 0x02, 0x03, 0x04)
        val PNG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

        fun accepted(operation: OutboxRow): SendOutcome {
            val payload = JSONObject(operation.payload)
            return SendOutcome.Accepted(
                ServerStatus(
                    operation.interventionId,
                    payload.getString("status"),
                    operation.baseRevision + 1,
                    operation.createdAt,
                    payload.optString("technicianId").takeIf { it.isNotEmpty() }
                        ?: payload.optString("previousTechnicianId").takeIf { it.isNotEmpty() },
                    payload.optLong("acceptedAt").takeIf { it > 0 },
                ),
            )
        }
    }
}
