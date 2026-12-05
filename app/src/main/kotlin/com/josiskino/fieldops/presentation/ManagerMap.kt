package com.josiskino.fieldops.presentation

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
    ALL(R.string.filter_all), OVERDUE(R.string.overdue), ERRORS(R.string.error_count), TECHNICIANS(R.string.technicians)
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun ManagerMap(
    state: WorkspaceUiState,
    now: Instant,
    online: Boolean,
    onTechnician: (String) -> Unit,
    onIntervention: (String) -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf(ManagerMapFilter.ALL) }
    var zone by rememberSaveable { mutableStateOf<String?>(null) }
    val interventions = when (filter) {
        ManagerMapFilter.ALL -> state.interventions
        ManagerMapFilter.OVERDUE -> state.interventions.filter { it.isOverdue(now) }
        ManagerMapFilter.ERRORS -> state.interventions.filter { it.syncState == SyncState.ERROR }
        ManagerMapFilter.TECHNICIANS -> emptyList()
    }
    val pins = if (filter == ManagerMapFilter.TECHNICIANS) {
        state.technicians.map { tech ->
            FieldMapPin(tech.id, tech.name, tech.latitude, tech.longitude, PinTone.TECHNICIAN) { onTechnician(tech.id) }
        }
    } else {
        interventions.groupBy { it.address }.map { (address, jobs) ->
            val urgent = filter == ManagerMapFilter.ERRORS || jobs.any { it.isOverdue(now) }
            FieldMapPin(
                address, address, jobs.map { it.latitude }.average(), jobs.map { it.longitude }.average(),
                if (urgent) PinTone.OVERDUE else PinTone.SCHEDULED,
                count = jobs.size,
            ) { zone = address }
        }
    }
    Column(Modifier.fillMaxSize()) {
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ManagerMapFilter.entries.forEach { entry ->
                FilterChip(filter == entry, { filter = entry }, label = { Text(stringResource(entry.label)) })
            }
        }
        Box(Modifier.weight(1f)) { FieldMap(pins, online) }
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
