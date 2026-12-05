package com.josiskino.fieldops.domain

data class InterventionMetrics(
    val total: Int,
    val eligible: Int,
    val completed: Int,
    val pending: Int,
    val errors: Int,
    val byStatus: Map<InterventionStatus, Int>,
) {
    val completion: Float
        get() = if (eligible == 0) 0f else completed.toFloat() / eligible

    fun share(status: InterventionStatus): Float =
        if (total == 0) 0f else byStatus.getValue(status).toFloat() / total

    companion object {
        fun from(interventions: List<Intervention>): InterventionMetrics {
            val statusCounts = interventions.groupingBy(Intervention::status).eachCount()
            val counts = InterventionStatus.entries.associateWith { statusCounts[it] ?: 0 }
            return InterventionMetrics(
                total = interventions.size,
                eligible = interventions.size - counts.getValue(InterventionStatus.CANCELLED),
                completed = counts.getValue(InterventionStatus.COMPLETED),
                pending = interventions.count { it.syncState == SyncState.PENDING },
                errors = interventions.count { it.syncState == SyncState.ERROR },
                byStatus = counts,
            )
        }
    }
}
