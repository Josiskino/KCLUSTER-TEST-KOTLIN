package com.josiskino.fieldops.domain

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

class InterventionMetricsTest {
    @Test
    fun completionExcludesCancelledAndIncludesLocalCompletions() {
        val metrics = InterventionMetrics.from(
            listOf(
                intervention(InterventionStatus.COMPLETED, SyncState.PENDING),
                intervention(InterventionStatus.IN_PROGRESS, SyncState.ERROR),
                intervention(InterventionStatus.CANCELLED),
            ),
        )

        assertEquals(0.5f, metrics.completion)
        assertEquals(1f / 3, metrics.share(InterventionStatus.COMPLETED))
        assertEquals(1, metrics.pending)
        assertEquals(1, metrics.errors)
    }

    @Test
    fun noEligibleInterventionsHaveZeroCompletion() {
        assertEquals(0f, InterventionMetrics.from(emptyList()).completion)
        assertEquals(
            0f,
            InterventionMetrics.from(listOf(intervention(InterventionStatus.CANCELLED))).completion,
        )
    }

    private fun intervention(status: InterventionStatus, sync: SyncState = SyncState.SYNCED) =
        Intervention(
            id = status.name,
            reference = "INT-2041",
            title = "Inverter inspection",
            client = "Clinic",
            address = "Bonapriso",
            description = "Check power",
            latitude = 4.04,
            longitude = 9.71,
            scheduledAt = Instant.EPOCH,
            priority = Priority.NORMAL,
            status = status,
            technicianId = "tech-1",
            updatedAt = Instant.EPOCH,
            syncState = sync,
        )
}
