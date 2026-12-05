package com.josiskino.fieldops.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.Intervention
import com.josiskino.fieldops.domain.InterventionMetrics
import com.josiskino.fieldops.domain.InterventionStatus
import com.josiskino.fieldops.domain.SyncState
import com.josiskino.fieldops.domain.Technician
import com.josiskino.fieldops.domain.isOverdue
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TechnicianSummarySheet(
    technician: Technician,
    interventions: List<Intervention>,
    now: Instant,
    onDismiss: () -> Unit,
    onOpen: (String) -> Unit,
    onReassign: (String) -> Unit,
) {
    val metrics = InterventionMetrics.from(interventions)
    val activity = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
        .withLocale(LocalConfiguration.current.locales[0])
        .withZone(ZoneId.of("Africa/Douala"))
        .format(technician.lastActivityAt)
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        LazyColumn(
            Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(technician.name, style = MaterialTheme.typography.headlineSmall)
                Text("${technician.zone} · " + stringResource(R.string.technician_summary, metrics.completed, metrics.eligible))
                Text(stringResource(R.string.last_reported_activity, activity), style = MaterialTheme.typography.labelMedium)
            }
            items(interventions.sortedByDescending { it.isOverdue(now) }, key = Intervention::id) { job ->
                if (job.isOverdue(now)) Text(stringResource(R.string.overdue), color = MaterialTheme.colorScheme.error)
                InterventionCard(job) { onOpen(job.id) }
                if (job.status == InterventionStatus.SCHEDULED && job.syncState == SyncState.SYNCED) {
                    TextButton(onClick = { onReassign(job.id) }) { Text(stringResource(R.string.reassign_to)) }
                }
            }
        }
    }
}
