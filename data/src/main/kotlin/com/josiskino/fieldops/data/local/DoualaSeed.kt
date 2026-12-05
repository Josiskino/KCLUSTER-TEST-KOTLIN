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

    /** Second crew added in schema 8: six technicians with two missions each, mostly on time. */
    private val crewSites = listOf(
        Site("Makepe", 4.0712, 9.7431),
        Site("Logbessou", 4.1023, 9.7591),
        Site("Bépanda", 4.0627, 9.7228),
        Site("Ndokoti", 4.0461, 9.7365),
        Site("Kotto", 4.0786, 9.7682),
        Site("Bali", 4.0395, 9.6905),
    )
    private val crewNames = listOf("Aïcha M.", "Boris E.", "Clarisse N.", "Didier O.", "Grace A.", "Hervé T.")
    const val CREW_JOB_COUNT = 12

    /** Seeded position of `job-(25 + crewSequence)`. The demo backend uses the same table. */
    fun crewPosition(crewSequence: Int): Pair<Double, Double> {
        val site = crewSites[crewSequence / 2]
        val (latitude, longitude) = jobOffsets[1 + crewSequence % 2]
        return (site.latitude + latitude) to (site.longitude + longitude)
    }

    class Crew(val technicians: List<TechnicianRow>, val interventions: List<InterventionRow>, val checklist: List<ChecklistRow>)

    /**
     * Times are relative to the seeding instant so these crews start on schedule: an upcoming job
     * for everyone, and either a completed job or one planned for tomorrow.
     */
    fun crew(now: Instant): Crew {
        val zone = ZoneId.of("Africa/Douala")
        val technicians = crewSites.mapIndexed { index, site ->
            TechnicianRow(
                id = "tech-${7 + index}",
                name = crewNames[index],
                zone = site.zone,
                latitude = site.latitude,
                longitude = site.longitude,
                lastActivityAt = now.minusSeconds(240L * (index + 1)).toEpochMilli(),
            )
        }
        val interventions = (0 until CREW_JOB_COUNT).map { crewSequence ->
            val member = crewSequence / 2
            val first = crewSequence % 2 == 0
            val (latitude, longitude) = crewPosition(crewSequence)
            val (status, scheduled) = when {
                first -> InterventionStatus.SCHEDULED to now.plusSeconds(3_600L * (2 + member)).toEpochMilli()
                member % 2 == 0 -> InterventionStatus.COMPLETED to now.minusSeconds(3_600L * 3).toEpochMilli()
                else -> InterventionStatus.SCHEDULED to
                    now.atZone(zone).toLocalDate().plusDays(1).atTime(9, member * 5).atZone(zone).toInstant().toEpochMilli()
            }
            InterventionRow(
                id = "job-${25 + crewSequence}",
                reference = "INT-${2065 + crewSequence}",
                title = jobs[(member + crewSequence) % jobs.size],
                client = clients[(member + 1 + crewSequence) % clients.size],
                address = crewSites[member].zone,
                description = "Inspect the site, verify service, and record the outcome.",
                latitude = latitude,
                longitude = longitude,
                scheduledAt = scheduled,
                priority = (if (crewSequence == 4) Priority.URGENT else if (first) Priority.HIGH else Priority.NORMAL).name,
                status = status.name,
                technicianId = technicians[member].id,
                updatedAt = now.toEpochMilli(),
                syncState = SyncState.SYNCED.name,
            )
        }
        val checklist = interventions.flatMap { intervention ->
            listOf("Confirm site access", "Verify equipment", "Record test result").mapIndexed { index, label ->
                ChecklistRow("${intervention.id}-$index", intervention.id, label, intervention.status == InterventionStatus.COMPLETED.name)
            }
        }
        return Crew(technicians, interventions, checklist)
    }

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
        val crew = crew(now)
        dao.insertTechnicians(technicians + crew.technicians)
        dao.insertInterventions(interventions + crew.interventions)
        dao.insertChecklist(crew.checklist)
        dao.insertChecklist(
            interventions.flatMap { intervention ->
                listOf("Confirm site access", "Verify equipment", "Record test result").mapIndexed { index, label ->
                    ChecklistRow("${intervention.id}-$index", intervention.id, label, false)
                }
            },
        )
    }
}
