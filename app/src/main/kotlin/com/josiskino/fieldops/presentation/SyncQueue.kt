package com.josiskino.fieldops.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
import com.josiskino.fieldops.domain.InterventionStatus
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.ConflictResolution
import com.josiskino.fieldops.domain.SyncOperationType
import com.josiskino.fieldops.domain.SyncProgress

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SyncQueue(
    state: WorkspaceUiState,
    online: Boolean,
    progress: SyncProgress?,
    onSync: () -> Unit,
    onResolve: (String, ConflictResolution) -> Unit,
) {
    val interventions = state.interventions.associateBy { it.id }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SectionHeading(stringResource(R.string.sync)) }
                StatusPill(
                    stringResource(if (online) R.string.network_online else R.string.network_offline),
                    if (online) InterventionStatus.COMPLETED.tone() else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (progress != null) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(R.string.sync_progress, progress.processed, progress.total),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        LinearProgressIndicator(
                            progress = { progress.processed.toFloat() / progress.total },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(stringResource(
                            R.string.sync_result, progress.report.sent, progress.report.retryable, progress.report.conflicts + progress.report.rejected,
                        ))
                    }
                }
            }
        }
        if (state.outbox.isEmpty()) {
            item {
                // Fill the remaining height so the empty state sits in the middle of the screen.
                Column(
                    Modifier.fillParentMaxHeight(0.8f).fillMaxWidth().padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                ) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = InterventionStatus.COMPLETED.tone(),
                        modifier = Modifier.size(48.dp),
                    )
                    Text(stringResource(R.string.sync_up_to_date), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.sync_up_to_date_detail),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            item {
                Button(
                    onClick = onSync,
                    enabled = progress == null && online,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.sync_now))
                }
            }
        }
        items(state.outbox, key = { it.id }) { operation ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val change = stringResource(
                        when (operation.type) {
                            SyncOperationType.START -> R.string.change_start
                            SyncOperationType.COMPLETE -> R.string.change_complete
                            SyncOperationType.REASSIGN -> R.string.confirm_reassignment
                            SyncOperationType.ACCEPT -> R.string.accept_intervention
                        },
                    )
                    Text(
                        "${interventions[operation.interventionId]?.reference ?: operation.interventionId} · $change",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(stringResource(R.string.attempt_count, operation.attempts))
                    if (operation.lastError == "conflict") {
                        Text(stringResource(R.string.conflict), color = MaterialTheme.colorScheme.error)
                        Text(stringResource(R.string.local_version, stringResource(operation.localStatus.label())))
                        operation.remoteStatus?.let { remote ->
                            Text(stringResource(R.string.server_version, stringResource(remote.label())))
                        }
                        operation.remoteTechnicianId?.let { id ->
                            val name = state.technicians.firstOrNull { it.id == id }?.name ?: id
                            Text(stringResource(R.string.server_assigned_technician, name))
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (operation.canRetryConflict) {
                                OutlinedButton(onClick = { onResolve(operation.id, ConflictResolution.RETRY_LOCAL) }) {
                                    Text(stringResource(R.string.retry_local))
                                }
                            }
                            OutlinedButton(onClick = { onResolve(operation.id, ConflictResolution.KEEP_REMOTE) }) {
                                Text(stringResource(R.string.keep_remote))
                            }
                        }
                    } else if (operation.lastError == "rejected") {
                        Text(stringResource(R.string.sync_rejected), color = MaterialTheme.colorScheme.error)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onResolve(operation.id, ConflictResolution.RETRY_LOCAL) }) {
                                Text(stringResource(R.string.retry_send))
                            }
                            OutlinedButton(onClick = { onResolve(operation.id, ConflictResolution.KEEP_REMOTE) }) {
                                Text(stringResource(R.string.discard_local))
                            }
                        }
                    } else {
                        Text(stringResource(R.string.pending))
                    }
                }
            }
        }
    }
}
