package com.josiskino.fieldops.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.Intervention
import com.josiskino.fieldops.domain.InterventionStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReassignmentSheet(
    intervention: Intervention,
    state: WorkspaceUiState,
    onDismiss: () -> Unit,
    onAssign: (String) -> Unit,
) {
    var choice by rememberSaveable(intervention.id) { mutableStateOf<String?>(null) }
    val candidates = state.technicians.filter { it.id != intervention.technicianId }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        LazyColumn(
            Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text("${intervention.reference} · ${intervention.displayTitle}")
                Text(stringResource(R.string.reassign_to), style = MaterialTheme.typography.headlineSmall)
            }
            items(candidates, key = { it.id }) { tech ->
                val active = state.interventions.count {
                    it.technicianId == tech.id &&
                        (it.status == InterventionStatus.IN_PROGRESS || it.status == InterventionStatus.SCHEDULED)
                }
                Row(
                    Modifier.fillMaxWidth()
                        .selectable(choice == tech.id, role = Role.RadioButton, onClick = { choice = tech.id })
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RadioButton(choice == tech.id, onClick = null)
                    Text("${tech.name} · " + stringResource(R.string.open_assignments, active))
                }
            }
            item {
                Button(
                    onClick = { choice?.let(onAssign) },
                    enabled = choice != null,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.confirm_reassignment)) }
            }
        }
    }
}
