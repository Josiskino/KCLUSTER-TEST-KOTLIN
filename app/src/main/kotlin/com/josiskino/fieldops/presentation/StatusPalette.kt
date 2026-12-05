package com.josiskino.fieldops.presentation

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.josiskino.fieldops.domain.InterventionStatus
import com.josiskino.fieldops.domain.Priority

/** One status palette shared by list badges, map pins, legends and supervision charts. */
@Composable
internal fun InterventionStatus.tone(): Color {
    val dark = isSystemInDarkTheme()
    return when (this) {
        InterventionStatus.SCHEDULED -> if (dark) Color(0xFFA9C1FF) else Color(0xFF2F5BC4)
        InterventionStatus.IN_PROGRESS -> MaterialTheme.colorScheme.primary
        InterventionStatus.COMPLETED -> if (dark) Color(0xFF7DDABA) else Color(0xFF087658)
        InterventionStatus.CANCELLED -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

/** Normal priority has no tone so that only urgent and high work stands out. */
@Composable
internal fun Priority.tone(): Color? {
    val dark = isSystemInDarkTheme()
    return when (this) {
        Priority.NORMAL -> null
        Priority.HIGH -> if (dark) Color(0xFFFFB868) else Color(0xFF9A5200)
        Priority.URGENT -> MaterialTheme.colorScheme.error
    }
}

@Composable
internal fun overdueTone(): Color = MaterialTheme.colorScheme.error
