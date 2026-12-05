package com.josiskino.fieldops.presentation

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.Alignment
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.InterventionMetrics
import com.josiskino.fieldops.domain.SyncState
import com.josiskino.fieldops.domain.isOverdue
import java.time.Instant
import kotlin.math.roundToInt

private enum class ManagerMapFilter(@param:StringRes val label: Int) {
    ALL(R.string.filter_all), OVERDUE(R.string.overdue), ERRORS(R.string.error_count)
}

private enum class ManagerMapView(@param:StringRes val label: Int) {
    INTERVENTIONS(R.string.interventions), TECHNICIANS(R.string.technicians)
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun ManagerMap(
    state: WorkspaceUiState,
    now: Instant,
    online: Boolean,
    onTechnician: (String) -> Unit,
    onIntervention: (String) -> Unit,
    focusedTechnicianId: String? = null,
    onClearFocus: () -> Unit = {},
) {
    var view by rememberSaveable { mutableStateOf(ManagerMapView.INTERVENTIONS) }
    LaunchedEffect(focusedTechnicianId) {
        if (focusedTechnicianId != null) view = ManagerMapView.TECHNICIANS
    }
    val focused = state.technicians.firstOrNull { it.id == focusedTechnicianId }
    var filter by rememberSaveable { mutableStateOf(ManagerMapFilter.ALL) }
    var zone by rememberSaveable { mutableStateOf<String?>(null) }
    val interventions = when (filter) {
        ManagerMapFilter.ALL -> state.interventions
        ManagerMapFilter.OVERDUE -> state.interventions.filter { it.isOverdue(now) }
        ManagerMapFilter.ERRORS -> state.interventions.filter { it.syncState == SyncState.ERROR }
    }
    val pins = if (view == ManagerMapView.TECHNICIANS) {
        state.technicians.filter { focused == null || it.id == focused.id }.map { tech ->
            FieldMapPin(tech.id, tech.name, tech.latitude, tech.longitude, PinTone.TECHNICIAN) { onTechnician(tech.id) }
        }
    } else {
        interventions.groupBy { it.address }.map { (address, jobs) ->
            // Zones stay neutral; a red badge counts the overdue work so only real problems stand out.
            FieldMapPin(
                address, address, jobs.map { it.latitude }.average(), jobs.map { it.longitude }.average(),
                if (filter == ManagerMapFilter.ERRORS) PinTone.OVERDUE else PinTone.SCHEDULED,
                count = jobs.size,
                alerts = if (filter == ManagerMapFilter.ERRORS) 0 else jobs.count { it.isOverdue(now) },
            ) { zone = address }
        }
    }
    Column(Modifier.fillMaxSize()) {
        SegmentedTabs(
            labels = ManagerMapView.entries.map { stringResource(it.label) },
            selectedIndex = view.ordinal,
            onSelected = {
                view = ManagerMapView.entries[it]
                if (focused != null) onClearFocus()
            },
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
        )
        if (focused != null && view == ManagerMapView.TECHNICIANS) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(focused.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = onClearFocus) { Text(stringResource(R.string.show_all)) }
            }
        }
        if (view == ManagerMapView.INTERVENTIONS) {
            SegmentedTabs(
                labels = ManagerMapFilter.entries.map { stringResource(it.label) },
                selectedIndex = filter.ordinal,
                onSelected = { filter = ManagerMapFilter.entries[it] },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        } else if (focused == null) {
            Spacer(Modifier.height(8.dp))
        }
        Box(Modifier.weight(1f)) {
            FieldMap(
                pins, online,
                pulse = if (view == ManagerMapView.TECHNICIANS) pins.firstOrNull { it.id == focused?.id } else null,
            )
        }
    }

    val selectedZone = zone
    if (selectedZone != null) {
        val jobs = state.interventions.filter { it.address == selectedZone }
        val overdue = jobs.count { it.isOverdue(now) }
        val completion = InterventionMetrics.from(jobs).completion
        val technicians = state.technicians.filter { tech -> jobs.any { it.technicianId == tech.id } }
        ModalBottomSheet(onDismissRequest = { zone = null }, containerColor = MaterialTheme.colorScheme.surface) {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Text(selectedZone, style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.zone_summary, jobs.size, (completion * 100).roundToInt()))
                    if (overdue > 0) {
                        Text(stringResource(R.string.overdue_count, overdue), color = MaterialTheme.colorScheme.error)
                    }
                }
                items(technicians, key = { it.id }) { tech ->
                    OutlinedButton(onClick = {
                        zone = null
                        onTechnician(tech.id)
                    }) { Text(tech.name) }
                }
                items(jobs, key = { it.id }) { job ->
                    InterventionCard(job) {
                        zone = null
                        onIntervention(job.id)
                    }
                }
            }
        }
    }
}
