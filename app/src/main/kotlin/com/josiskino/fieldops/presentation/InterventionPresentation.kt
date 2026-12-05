package com.josiskino.fieldops.presentation

import androidx.annotation.StringRes
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.core.net.toUri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.selection.toggleable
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
internal fun Priority.label(): Int = when (this) {
    Priority.NORMAL -> R.string.normal
    Priority.HIGH -> R.string.high
    Priority.URGENT -> R.string.urgent
}

@Composable
internal fun InterventionCard(intervention: Intervention, onClick: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
        .withLocale(locale).withZone(DOUALA).format(intervention.scheduledAt)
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
                Text(intervention.displayTitle, style = MaterialTheme.typography.titleMedium)
                Text(
                    "${intervention.displayClient} · ${intervention.address}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                InterventionBadges(intervention)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InterventionBadges(intervention: Intervention, showPriority: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val priority = intervention.priority.tone()
        if (showPriority && priority != null && intervention.status.isOpen()) {
            StatusPill(
                stringResource(intervention.priority.label()),
                priority,
                icon = if (intervention.priority == Priority.URGENT) Icons.Default.Warning else null,
            )
        }
        StatusPill(stringResource(intervention.status.label()), intervention.status.tone())
        if (intervention.syncState != SyncState.SYNCED) {
            StatusPill(
                stringResource(intervention.syncState.label()),
                if (intervention.syncState == SyncState.ERROR) colors.error else colors.onSurfaceVariant,
            )
        }
    }
}

internal fun InterventionStatus.isOpen() =
    this == InterventionStatus.SCHEDULED || this == InterventionStatus.IN_PROGRESS

@Composable
internal fun StatusPill(label: String, tint: Color, icon: ImageVector? = null, compact: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = tint.copy(alpha = 0.08f),
        contentColor = tint,
        border = BorderStroke(1.dp, tint.copy(alpha = 0.45f)),
    ) {
        Row(
            Modifier.padding(horizontal = if (compact) 6.dp else 8.dp, vertical = if (compact) 1.dp else 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp))
            Text(
                label,
                style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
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
    onDirections: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val time = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withLocale(locale).withZone(DOUALA).format(intervention.scheduledAt)
    val feedback = LocalHapticFeedback.current
    var showSignature by remember(intervention.id) { mutableStateOf(false) }
    var awaitingCompletion by remember(intervention.id) { mutableStateOf(false) }

    LaunchedEffect(intervention.status) {
        if (awaitingCompletion && intervention.status == InterventionStatus.COMPLETED) {
            awaitingCompletion = false
            feedback.performHapticFeedback(HapticFeedbackType.Confirm)
        }
    }

    val editable = canEdit && intervention.syncState != SyncState.ERROR
    val canStart = editable && intervention.status == InterventionStatus.SCHEDULED
    val inProgress = editable && intervention.status == InterventionStatus.IN_PROGRESS
    val remaining = checklist?.count { !it.checked } ?: 0
    val ready = checklist != null && remaining == 0 && evidence.photoCount > 0

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "${intervention.reference} · $time",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SectionHeading(intervention.displayTitle)
            InterventionBadges(intervention)
            if (intervention.acceptedAt != null) Text(
                stringResource(R.string.assignment_accepted),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.site), style = MaterialTheme.typography.titleMedium)
                    Text(intervention.displayClient)
                    Text(intervention.address, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(
                        onClick = onDirections,
                        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_directions),
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text(stringResource(R.string.directions))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.instructions), style = MaterialTheme.typography.titleMedium)
                    Text(intervention.displayDescription)
                }
            }
            if (checklist != null && checklist.isNotEmpty() && intervention.status != InterventionStatus.SCHEDULED) {
                ChecklistCard(
                    items = checklist,
                    enabled = inProgress,
                    onChange = onChecklistChange,
                )
            }
            if (inProgress || evidence.photoCount > 0 || evidence.signatureId != null) {
                InterventionEvidencePanel(evidence, inProgress, onPhoto, onSaveObservations, loadEvidenceFile)
            }
        }
        if (canStart || inProgress) {
            Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (inProgress) {
                        val hint = if (ready) {
                            stringResource(R.string.closure_ready)
                        } else {
                            listOfNotNull(
                                pluralStringResource(R.plurals.closure_checklist_left, remaining, remaining)
                                    .takeIf { remaining > 0 },
                                stringResource(R.string.closure_photo_missing).takeIf { evidence.photoCount == 0 },
                            ).joinToString(" · ")
                        }
                        Text(
                            hint,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            enabled = ready,
                            onClick = { showSignature = true },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        ) {
                            Text(stringResource(R.string.continue_signature))
                        }
                    } else {
                        Button(onClick = onStart, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Text(stringResource(R.string.start))
                        }
                    }
                }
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
            LinearProgressIndicator(
                progress = { completed.toFloat() / items.size },
                modifier = Modifier.fillMaxWidth(),
                drawStopIndicator = {},
            )
            items.forEach { item ->
                Row(
                    Modifier.fillMaxWidth()
                        .toggleable(item.checked, enabled = enabled, role = Role.Checkbox) { onChange(item.id, it) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Checkbox(item.checked, onCheckedChange = null, enabled = enabled)
                    Text(item.displayLabel, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

internal val DOUALA: ZoneId = ZoneId.of("Africa/Douala")

/** Hands the trip to Google Maps, or any app that handles a geo link, for turn-by-turn guidance. */
internal fun Context.openNavigation(latitude: Double, longitude: Double) {
    val navigation = Intent(Intent.ACTION_VIEW, "google.navigation:q=$latitude,$longitude".toUri())
    val fallback = Intent(Intent.ACTION_VIEW, "geo:$latitude,$longitude?q=$latitude,$longitude".toUri())
    try {
        startActivity(navigation)
    } catch (_: ActivityNotFoundException) {
        try {
            startActivity(fallback)
        } catch (_: ActivityNotFoundException) {
            // No map application is installed.
        }
    }
}
