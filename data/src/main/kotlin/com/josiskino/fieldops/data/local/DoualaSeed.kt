package com.josiskino.fieldops.data.local

import com.josiskino.fieldops.domain.InterventionStatus
import com.josiskino.fieldops.domain.Priority
import com.josiskino.fieldops.domain.SyncState
import java.time.Instant
import java.time.ZoneId

internal object DoualaSeed {
    private data class Site(val zone: String, val latitude: Double, val longitude: Double)

    private val sites = listOf(
        Site("Bonapriso", 4.0245, 9.7061),
        Site("Akwa", 4.0515, 9.6971),
        Site("Deido", 4.0656, 9.7103),
        Site("Bonamoussadi", 4.0924, 9.7395),
        Site("Bassa", 4.0488, 9.7510),
        Site("Bonabéri", 4.0740, 9.6724),
    )
    private val names = listOf("Paul N.", "Linda T.", "Eric M.", "Jules B.", "Nadia F.", "Samuel K.")
    private val jobs = listOf(
        "Inverter maintenance",
        "Network outage inspection",
        "Router replacement",
        "Agency network audit",
    )
    private val clients = listOf("City clinic", "District hospital", "Service desk", "Regional office")

    /** Offsets of a few hundred metres that scatter the four jobs of a zone instead of aligning them. */
    private val jobOffsets = listOf(0.0 to 0.0, 0.0031 to -0.0024, -0.0027 to -0.0035, 0.0018 to 0.0041)

    const val INTERVENTION_COUNT = 24

    /** Seeded position of `job-(sequence + 1)`. The demo backend uses the same table for routes. */
    fun position(sequence: Int): Pair<Double, Double> {
        val siteIndex = sequence / jobs.size
        val site = sites[siteIndex]
        val (latitude, longitude) = jobOffsets[(sequence % jobs.size + siteIndex) % jobOffsets.size]
        return (site.latitude + latitude) to (site.longitude + longitude)
    }

    suspend fun insert(dao: OperationsDao, now: Instant) {
        val zone = ZoneId.of("Africa/Douala")
        val today = now.atZone(zone).toLocalDate()
        val technicians = sites.mapIndexed { index, site ->
            TechnicianRow(
                id = "tech-${index + 1}",
                name = names[index],
                zone = site.zone,
                latitude = site.latitude,
                longitude = site.longitude,
                lastActivityAt = now.minusSeconds(300L * index).toEpochMilli(),
            )
        }
        val interventions = sites.flatMapIndexed { siteIndex, site ->
            jobs.mapIndexed { jobIndex, title ->
                val sequence = siteIndex * jobs.size + jobIndex
                val (latitude, longitude) = position(sequence)
                InterventionRow(
                    id = "job-${sequence + 1}",
                    reference = "INT-${2041 + sequence}",
                    title = title,
                    client = clients[jobIndex],
                    address = site.zone,
                    description = "Inspect the site, verify service, and record the outcome.",
                    latitude = latitude,
                    longitude = longitude,
                    scheduledAt = today.atTime(8 + jobIndex * 2, siteIndex * 7)
                        .atZone(zone).toInstant().toEpochMilli(),
                    priority = when (jobIndex) {
                        0 -> Priority.HIGH
                        1 -> Priority.URGENT
                        else -> Priority.NORMAL
                    }.name,
                    status = when {
                        jobIndex == 2 -> InterventionStatus.COMPLETED
                        jobIndex == 1 && siteIndex % 2 == 0 -> InterventionStatus.IN_PROGRESS
                        jobIndex == 3 && siteIndex == 5 -> InterventionStatus.CANCELLED
                        else -> InterventionStatus.SCHEDULED
                    }.name,
                    technicianId = technicians[siteIndex].id,
                    updatedAt = now.toEpochMilli(),
                    syncState = SyncState.SYNCED.name,
                )
            }
        }
        dao.insertTechnicians(technicians)
        dao.insertInterventions(interventions)
        dao.insertChecklist(
            interventions.flatMap { intervention ->
                listOf("Confirm site access", "Verify equipment", "Record test result").mapIndexed { index, label ->
                    ChecklistRow("${intervention.id}-$index", intervention.id, label, false)
                }
            },
        )
    }
}
