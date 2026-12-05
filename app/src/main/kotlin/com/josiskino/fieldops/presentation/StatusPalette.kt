package com.josiskino.fieldops.presentation

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.josiskino.fieldops.domain.InterventionStatus
import com.josiskino.fieldops.domain.Priority

/**
 * One status palette shared by badges, map pins, the calendar and supervision charts. The four
 * hues are far apart so a stacked bar stays readable; the brand violet is kept for actions.
 */
@Composable
internal fun InterventionStatus.tone(): Color {
    val dark = isSystemInDarkTheme()
    return when (this) {
        InterventionStatus.SCHEDULED -> if (dark) Color(0xFF8AB4FF) else Color(0xFF2563EB)
        InterventionStatus.IN_PROGRESS -> if (dark) Color(0xFFFFB45C) else Color(0xFFC2620A)
        InterventionStatus.COMPLETED -> if (dark) Color(0xFF6FD6A8) else Color(0xFF0E7A55)
        InterventionStatus.CANCELLED -> if (dark) Color(0xFF9A9A96) else Color(0xFF8A8A86)
    }
}

/** Only urgent work gets a colour; high priority stays neutral to keep screens calm. */
@Composable
internal fun Priority.tone(): Color? = when (this) {
    Priority.NORMAL -> null
    Priority.HIGH -> MaterialTheme.colorScheme.onSurfaceVariant
    Priority.URGENT -> MaterialTheme.colorScheme.error
}

@Composable
internal fun overdueTone(): Color = MaterialTheme.colorScheme.error
