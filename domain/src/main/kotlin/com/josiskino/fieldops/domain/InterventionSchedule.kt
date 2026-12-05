package com.josiskino.fieldops.domain

import java.time.Duration
import java.time.Instant

fun Intervention.isOverdue(now: Instant): Boolean = when (status) {
    InterventionStatus.SCHEDULED -> now.isAfter(scheduledAt)
    InterventionStatus.IN_PROGRESS -> now.isAfter(scheduledAt.plus(Duration.ofHours(1)))
    InterventionStatus.COMPLETED, InterventionStatus.CANCELLED -> false
}
