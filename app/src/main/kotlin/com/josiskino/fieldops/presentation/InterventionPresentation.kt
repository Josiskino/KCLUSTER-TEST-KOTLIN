package com.josiskino.fieldops.presentation

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.ChecklistItem
import com.josiskino.fieldops.domain.ClientSignature
import com.josiskino.fieldops.domain.Intervention
import com.josiskino.fieldops.domain.InterventionEvidence
import com.josiskino.fieldops.domain.InterventionStatus
import com.josiskino.fieldops.domain.PhotoSlot
import com.josiskino.fieldops.domain.Priority
import com.josiskino.fieldops.domain.SyncState
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun SectionHeading(label: String) {
    Text(
        label,
        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.SemiBold,
    )
}

@StringRes
internal fun InterventionStatus.label(): Int = when (this) {
    InterventionStatus.SCHEDULED -> R.string.scheduled
    InterventionStatus.IN_PROGRESS -> R.string.in_progress
    InterventionStatus.COMPLETED -> R.string.completed
    InterventionStatus.CANCELLED -> R.string.cancelled
}

@StringRes
private fun SyncState.label(): Int = when (this) {
    SyncState.SYNCED -> R.string.synced
    SyncState.PENDING -> R.string.pending
    SyncState.ERROR -> R.string.error
}

@StringRes
private fun Priority.label(): Int = when (this) {
    Priority.NORMAL -> R.string.normal
    Priority.HIGH -> R.string.high
    Priority.URGENT -> R.string.urgent
}

@Composable
internal fun InterventionCard(intervention: Intervention, onClick: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
        .withLocale(locale).withZone(ZoneId.of("Africa/Douala")).format(intervention.scheduledAt)
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    "$time · ${intervention.reference}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(intervention.title, style = MaterialTheme.typography.titleMedium)
                Text(intervention.address, style = MaterialTheme.typography.bodyMedium)
                InterventionBadges(intervention)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InterventionBadges(intervention: Intervention) {
    val colors = MaterialTheme.colorScheme
    val statusColor = when (intervention.status) {
        InterventionStatus.SCHEDULED, InterventionStatus.CANCELLED -> colors.onSurfaceVariant
        InterventionStatus.IN_PROGRESS -> colors.primary
        InterventionStatus.COMPLETED -> if (isSystemInDarkTheme()) Color(0xFF7DDABA) else Color(0xFF087658)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        StatusPill(stringResource(intervention.status.label()), statusColor)
        if (intervention.syncState != SyncState.SYNCED) {
            StatusPill(
                stringResource(intervention.syncState.label()),
                if (intervention.syncState == SyncState.ERROR) colors.error else colors.primary,
            )
        }
    }
}

@Composable
private fun StatusPill(label: String, tint: Color) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = tint.copy(alpha = 0.10f),
        contentColor = tint,
    ) {
        Text(label, Modifier.padding(horizontal = 10.dp, vertical = 5.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun InterventionDetails(
    intervention: Intervention,
    checklist: List<ChecklistItem>?,
    canEdit: Boolean,
    onChecklistChange: (String, Boolean) -> Unit,
    onStart: () -> Unit,
    evidence: InterventionEvidence,
    onPhoto: (PhotoSlot, ByteArray) -> Unit,
    onSaveObservations: (String) -> Unit,
    loadEvidenceFile: suspend (String) -> ByteArray?,
    onComplete: (ClientSignature) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val time = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM)
        .withLocale(locale).withZone(ZoneId.of("Africa/Douala")).format(intervention.scheduledAt)
    val feedback = LocalHapticFeedback.current
    var showSignature by remember(intervention.id) { mutableStateOf(false) }
    var awaitingCompletion by remember(intervention.id) { mutableStateOf(false) }

    LaunchedEffect(intervention.status) {
        if (awaitingCompletion && intervention.status == InterventionStatus.COMPLETED) {
            awaitingCompletion = false
            feedback.performHapticFeedback(HapticFeedbackType.Confirm)
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(intervention.reference, style = MaterialTheme.typography.labelLarge)
        SectionHeading(intervention.title)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(time, style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(intervention.priority.label()), style = MaterialTheme.typography.bodyMedium)
        }
        InterventionBadges(intervention)
        if (intervention.acceptedAt != null) Text(
            stringResource(R.string.assignment_accepted),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.site), style = MaterialTheme.typography.titleMedium)
                Text(intervention.client)
                Text(intervention.address)
                Text(stringResource(R.string.instructions), style = MaterialTheme.typography.titleMedium)
                Text(intervention.description)
            }
        }
        val editable = canEdit && intervention.syncState != SyncState.ERROR
        if (editable && intervention.status == InterventionStatus.SCHEDULED) {
            Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.start)) }
        }
        if (checklist != null && checklist.isNotEmpty() && intervention.status != InterventionStatus.SCHEDULED) {
            ChecklistCard(
                items = checklist,
                enabled = editable && intervention.status == InterventionStatus.IN_PROGRESS,
                onChange = onChecklistChange,
            )
        }
        val inProgress = editable && intervention.status == InterventionStatus.IN_PROGRESS
        if (inProgress || evidence.photoCount > 0 || evidence.signatureId != null) {
            InterventionEvidencePanel(evidence, inProgress, onPhoto, onSaveObservations, loadEvidenceFile)
        }
        if (inProgress) {
            val ready = checklist?.all { it.checked } == true && evidence.photoCount > 0
            Button(
                enabled = ready,
                onClick = { showSignature = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.continue_signature))
            }
            if (!ready) {
                Text(stringResource(R.string.closure_requirements), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    if (showSignature) {
        SignatureDialog(
            photoCount = evidence.photoCount,
            onDismiss = { showSignature = false },
            onSign = { signature ->
                awaitingCompletion = true
                showSignature = false
                onComplete(signature)
            },
        )
    }
}

@Composable
private fun ChecklistCard(
    items: List<ChecklistItem>,
    enabled: Boolean,
    onChange: (String, Boolean) -> Unit,
) {
    val completed = items.count { it.checked }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.checklist), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.technician_summary, completed, items.size))
            }
            LinearProgressIndicator(progress = { completed.toFloat() / items.size }, modifier = Modifier.fillMaxWidth())
            items.forEach { item ->
                Row(
                    Modifier.fillMaxWidth()
                        .toggleable(item.checked, enabled = enabled, role = Role.Checkbox) { onChange(item.id, it) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Checkbox(item.checked, onCheckedChange = null, enabled = enabled)
                    Text(item.label, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
