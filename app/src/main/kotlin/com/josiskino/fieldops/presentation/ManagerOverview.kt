package com.josiskino.fieldops.presentation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.InterventionMetrics
import com.josiskino.fieldops.domain.InterventionStatus
import com.josiskino.fieldops.domain.isOverdue
import java.time.Instant
import kotlin.math.roundToInt

@Composable
internal fun ManagerOverview(
    state: WorkspaceUiState,
    now: Instant,
    onTechnician: (String) -> Unit,
    onSync: () -> Unit,
) {
    val metrics = state.metrics
    val animatedCompletion by animateFloatAsState(metrics.completion)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { SectionHeading(stringResource(R.string.operations_overview)) }
        item {
            MetricCard {
                Text(stringResource(R.string.completion), style = MaterialTheme.typography.titleMedium)
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(110.dp)) {
                    CircularProgressIndicator(progress = { animatedCompletion }, modifier = Modifier.fillMaxSize())
                    Text(
                        stringResource(R.string.percent, (metrics.completion * 100).roundToInt()),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(stringResource(R.string.completion_summary, metrics.completed, metrics.eligible))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricTile(stringResource(R.string.pending_count), metrics.pending, Modifier.weight(1f))
                MetricTile(
                    stringResource(R.string.error_count), metrics.errors,
                    Modifier.weight(1f).clickable(onClick = onSync), error = metrics.errors > 0,
                )
            }
        }
        item {
            MetricCard {
                Text(stringResource(R.string.status_breakdown), style = MaterialTheme.typography.titleMedium)
                if (metrics.total > 0) {
                    Row(
                        Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(4.dp)),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        InterventionStatus.entries.forEach { status ->
                            val share = metrics.share(status)
                            if (share > 0) Box(Modifier.fillMaxHeight().weight(share).background(status.tone()))
                        }
                    }
                }
                InterventionStatus.entries.forEach { status ->
                    val count = metrics.byStatus.getValue(status)
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(Modifier.size(12.dp).background(status.tone(), RoundedCornerShape(3.dp)))
                        Text(stringResource(status.label()), Modifier.weight(1f))
                        Text(
                            stringResource(R.string.percent, (metrics.share(status) * 100).roundToInt()),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(count.toString(), Modifier.width(28.dp), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
                    }
                }
            }
        }
        item { SectionHeading(stringResource(R.string.by_technician)) }
        items(state.technicians, key = { it.id }) { technician ->
            val assigned = state.interventions.filter { it.technicianId == technician.id }
            val individual = InterventionMetrics.from(assigned)
            val overdue = assigned.count { it.isOverdue(now) }
            MetricCard(Modifier.clickable { onTechnician(technician.id) }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TechnicianInitials(technician.name)
                    Column(Modifier.weight(1f)) {
                        Text(technician.name, fontWeight = FontWeight.SemiBold)
                        Text(
                            technician.zone,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        stringResource(R.string.technician_summary, individual.completed, individual.eligible),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                LinearProgressIndicator(
                    progress = { individual.completion },
                    modifier = Modifier.fillMaxWidth(),
                    drawStopIndicator = {},
                )
                if (overdue > 0) {
                    StatusPill(stringResource(R.string.overdue_badge, overdue), overdueTone())
                } else {
                    StatusPill(stringResource(R.string.on_track), InterventionStatus.COMPLETED.tone())
                }
            }
        }
    }
}

@Composable
private fun MetricTile(label: String, count: Int, modifier: Modifier, error: Boolean = false) = MetricCard(modifier) {
    Text(
        count.toString(),
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.headlineSmall,
    )
    Text(label, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun MetricCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            content()
        }
    }
}
