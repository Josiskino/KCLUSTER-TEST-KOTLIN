package com.josiskino.fieldops.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.Role

private enum class WorkspacePane { OPERATIONS, MAP, SYNC }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FieldOpsScreen(state: WorkspaceUiState, online: Boolean, error: Boolean, model: FieldOpsViewModel) {
    var pane by rememberSaveable { mutableStateOf(WorkspacePane.OPERATIONS) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val selection = state.interventions.firstOrNull { it.id == selectedId }
    val snackbar = remember { SnackbarHostState() }
    val failure = stringResource(R.string.action_failed)

    BackHandler(selectedId != null) { selectedId = null }
    LaunchedEffect(error) {
        if (error) {
            snackbar.showSnackbar(failure)
            model.dismissError()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(if (selection == null) R.string.app_name else R.string.intervention),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = if (LocalConfiguration.current.screenWidthDp < 360) 16.sp else 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (selection != null) {
                        IconButton(onClick = { selectedId = null }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                        }
                    }
                },
                actions = {
                    if (selection == null) {
                        IconButton(onClick = { showSettings = true }) {
                            Icon(Icons.Default.Settings, stringResource(R.string.settings))
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (selection == null) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    NavigationBarItem(
                        selected = pane == WorkspacePane.OPERATIONS,
                        onClick = { pane = WorkspacePane.OPERATIONS },
                        icon = { Icon(Icons.AutoMirrored.Filled.List, null) },
                        label = { Text(stringResource(if (state.role == Role.MANAGER) R.string.overview else R.string.list)) },
                    )
                    NavigationBarItem(
                        selected = pane == WorkspacePane.MAP,
                        onClick = { pane = WorkspacePane.MAP },
                        icon = { Icon(Icons.Default.LocationOn, null) },
                        label = { Text(stringResource(R.string.map)) },
                    )
                    NavigationBarItem(
                        selected = pane == WorkspacePane.SYNC,
                        onClick = { pane = WorkspacePane.SYNC },
                        icon = { Icon(Icons.Default.Refresh, null) },
                        label = { Text(stringResource(R.string.sync)) },
                    )
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (selection != null) {
                InterventionDetails(
                    selection,
                    canEdit = state.role == Role.TECHNICIAN,
                    onStart = { model.start(selection.id) },
                    onComplete = { model.complete(selection.id) },
                )
            } else {
                RoleSelector(state.role) { role ->
                    pane = WorkspacePane.OPERATIONS
                    model.selectRole(role)
                }
                if (!online) OfflineBanner()
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    if (state.loading) {
                        CircularProgressIndicator(Modifier.align(Alignment.Center))
                    } else {
                        when (pane) {
                            WorkspacePane.OPERATIONS -> if (state.role == Role.MANAGER) {
                                ManagerOverview(state)
                            } else {
                                TechnicianInterventions(state) { selectedId = it }
                            }
                            WorkspacePane.MAP -> InterventionsMap(state.visibleInterventions, online) { selectedId = it }
                            WorkspacePane.SYNC -> SyncQueue(state, model::sync, model::resolve)
                        }
                    }
                }
            }
        }
    }

    if (showSettings) {
        WorkspaceSettings(state.language, model::selectLanguage, onDismiss = { showSettings = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoleSelector(selected: Role, onSelect: (Role) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp)) {
        Role.entries.forEachIndexed { index, role ->
            SegmentedButton(
                selected = selected == role,
                onClick = { onSelect(role) },
                shape = SegmentedButtonDefaults.itemShape(index, Role.entries.size),
                icon = {},
            ) {
                Text(stringResource(if (role == Role.TECHNICIAN) R.string.technician else R.string.manager))
            }
        }
    }
}

@Composable
private fun OfflineBanner() {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Row(
            Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Info, null)
            Text(stringResource(R.string.offline), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun TechnicianInterventions(state: WorkspaceUiState, onSelect: (String) -> Unit) {
    val interventions = state.visibleInterventions
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { SectionHeading(stringResource(R.string.interventions)) }
        if (interventions.isEmpty()) item { Text(stringResource(R.string.empty_interventions)) }
        items(interventions, key = { it.id }) { intervention ->
            InterventionCard(intervention) { onSelect(intervention.id) }
        }
    }
}
