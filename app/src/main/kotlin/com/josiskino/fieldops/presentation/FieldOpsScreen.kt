package com.josiskino.fieldops.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.josiskino.fieldops.R
import com.josiskino.fieldops.headingFont
import com.josiskino.fieldops.domain.DrivingRoute
import com.josiskino.fieldops.domain.InterventionEvidence
import com.josiskino.fieldops.domain.Role
import com.josiskino.fieldops.domain.SyncProgress
import java.time.Instant
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FieldOpsScreen(
    state: WorkspaceUiState,
    online: Boolean,
    error: Boolean,
    syncProgress: SyncProgress?,
    model: FieldOpsViewModel,
    mapInterventionId: String? = null,
    onMapRequestHandled: () -> Unit = {},
) {
    var pane by rememberSaveable { mutableStateOf(WorkspacePane.OPERATIONS) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var route by remember { mutableStateOf<DrivingRoute?>(null) }
    var reassignmentId by rememberSaveable { mutableStateOf<String?>(null) }
    var technicianId by rememberSaveable { mutableStateOf<String?>(null) }
    var mapSelectionId by rememberSaveable { mutableStateOf<String?>(null) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val selection = state.visibleInterventions.firstOrNull { it.id == selectedId }
    val now by produceState(Instant.now()) {
        while (true) {
            delay(30_000)
            value = Instant.now()
        }
    }
    val technicianSelection = state.technicians.firstOrNull { it.id == technicianId }
    val mapSelection = state.visibleInterventions.firstOrNull { it.id == mapSelectionId }
    val snackbar = remember { SnackbarHostState() }
    val failure = stringResource(R.string.action_failed)

    LaunchedEffect(mapInterventionId, state.loading, state.role, online) {
        val id = mapInterventionId ?: return@LaunchedEffect
        if (state.loading) return@LaunchedEffect
        if (state.role != Role.TECHNICIAN) {
            model.selectRole(Role.TECHNICIAN)
            return@LaunchedEffect
        }
        if (online) model.refresh()
        selectedId = null
        pane = WorkspacePane.MAP
        route = null
        mapSelectionId = id
        onMapRequestHandled()
    }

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
                expandedHeight = 56.dp,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = if (isSystemInDarkTheme()) Color.White else Color.Black,
                ),
                title = {
                    val titleSize = if (LocalConfiguration.current.screenWidthDp < 360) 16 else 17
                    Text(
                        stringResource(if (selection == null) R.string.app_name else R.string.intervention),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = titleSize.sp,
                        fontFamily = remember(titleSize) { headingFont(titleSize) },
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
                        RoleMenu(state.role) { role ->
                            pane = WorkspacePane.OPERATIONS
                            route = null
                            model.selectRole(role)
                        }
                        IconButton(onClick = { showSettings = true }) {
                            Icon(Icons.Default.Settings, stringResource(R.string.settings))
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (selection == null) {
                WorkspaceTabs(pane, state.role) { pane = it }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.fillMaxSize()) {
                if (selection != null) {
                    val checklist by remember(selection.id) { model.observeChecklist(selection.id) }
                        .collectAsStateWithLifecycle(null)
                    val evidence by remember(selection.id) { model.observeEvidence(selection.id) }
                        .collectAsStateWithLifecycle(InterventionEvidence())
                    InterventionDetails(
                        selection,
                        checklist = checklist,
                        canEdit = state.role == Role.TECHNICIAN,
                        onChecklistChange = { itemId, checked -> model.setChecklistItem(selection.id, itemId, checked) },
                        onStart = { model.start(selection.id) },
                        evidence = evidence,
                        onPhoto = { slot, jpeg -> model.savePhoto(selection.id, slot, jpeg) },
                        onSaveObservations = { model.saveObservations(selection.id, it) },
                        loadEvidenceFile = model::loadEvidenceFile,
                        onComplete = { model.complete(selection.id, it) },
                    )
                } else {
                    val currentRoute = route
                    if (online && currentRoute != null && pane == WorkspacePane.MAP && state.role == Role.TECHNICIAN) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(
                                    R.string.route_summary, currentRoute.distanceMeters / 1000.0,
                                    ((currentRoute.durationSeconds + 59) / 60).toInt(),
                                ),
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { route = null }) { Text(stringResource(R.string.clear_route)) }
                        }
                    }
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        if (state.loading) {
                            CircularProgressIndicator(Modifier.align(Alignment.Center))
                        } else {
                            when (pane) {
                                WorkspacePane.OPERATIONS -> if (state.role == Role.MANAGER) {
                                    ManagerOverview(state, now, { technicianId = it }, { pane = WorkspacePane.SYNC })
                                } else {
                                    TechnicianInterventions(state.visibleInterventions, { selectedId = it }, { model.start(it) })
                                }
                                WorkspacePane.MAP -> if (state.role == Role.MANAGER) {
                                ManagerMap(state, now, online, { technicianId = it }, { mapSelectionId = it })
                            } else {
                                InterventionsMap(state.visibleInterventions, online, route) {
                                    route = null
                                    mapSelectionId = it
                                }
                            }
                                WorkspacePane.SYNC -> SyncQueue(state, online, syncProgress, model::sync, model::resolve)
                            }
                        }
                    }
                }
            }
            ConnectivityBanner(online)
        }
    }

    if (technicianSelection != null && state.role == Role.MANAGER && selection == null) {
        TechnicianSummarySheet(
            technicianSelection,
            state.interventions.filter { it.technicianId == technicianSelection.id },
            now = now,
            onDismiss = { technicianId = null },
            onOpen = {
                technicianId = null
                selectedId = it
            },
            onReassign = {
                technicianId = null
                reassignmentId = it
            },
        )
    }

    if (mapSelection != null && pane == WorkspacePane.MAP && selection == null) {
        MapInterventionSheet(
            mapSelection,
            online,
            canStart = state.role == Role.TECHNICIAN,
            onDismiss = { mapSelectionId = null },
            onOpen = {
                selectedId = mapSelection.id
                mapSelectionId = null
            },
            onStart = { model.start(mapSelection.id) },
            loadRoute = { model.routeTo(mapSelection.id, it) },
            onRoute = { result ->
                route = result
                mapSelectionId = null
            },
        )
    }

    val reassignment = state.interventions.firstOrNull { it.id == reassignmentId }
    if (reassignment != null && state.role == Role.MANAGER) {
        ReassignmentSheet(
            reassignment,
            state,
            onDismiss = { reassignmentId = null },
            onAssign = { newTechnician ->
                model.reassign(reassignment.id, newTechnician)
                reassignmentId = null
            },
        )
    }

    if (showSettings) {
        WorkspaceSettings(
            state.role,
            { role ->
                pane = WorkspacePane.OPERATIONS
                route = null
                model.selectRole(role)
            },
            state.language,
            model::selectLanguage,
            state.technicians.firstOrNull { it.id == state.technicianId },
            state.technicians,
            model::selectTechnician,
            onDismiss = { showSettings = false },
        )
    }
}
