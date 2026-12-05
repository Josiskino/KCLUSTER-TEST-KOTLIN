package com.josiskino.fieldops.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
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
import com.josiskino.fieldops.domain.InterventionEvidence
import com.josiskino.fieldops.domain.Role
import com.josiskino.fieldops.domain.SyncProgress
import java.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    openInterventionId: String? = null,
    routeInterventionId: String? = null,
    openPane: String? = null,
) {
    var pane by rememberSaveable { mutableStateOf(WorkspacePane.OPERATIONS) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var routeTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    var settingsRoute by rememberSaveable { mutableStateOf(SettingsRoute.MAIN) }
    var focusedTechnicianId by rememberSaveable { mutableStateOf<String?>(null) }
    var reassignmentId by rememberSaveable { mutableStateOf<String?>(null) }
    var technicianId by rememberSaveable { mutableStateOf<String?>(null) }
    var mapSelectionId by rememberSaveable { mutableStateOf<String?>(null) }
    val focusManager = LocalFocusManager.current
    val routeTarget = state.interventions.firstOrNull { it.id == routeTargetId }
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
        routeTargetId = null
        pane = WorkspacePane.MAP
        mapSelectionId = id
        onMapRequestHandled()
    }

    val inSettingsPage = selectedId == null && routeTargetId == null &&
        pane == WorkspacePane.SETTINGS && settingsRoute != SettingsRoute.MAIN
    // A notification or widget can open a mission directly in the technician workspace.
    LaunchedEffect(openInterventionId, state.loading, state.role) {
        val id = openInterventionId ?: return@LaunchedEffect
        if (state.loading) return@LaunchedEffect
        if (state.role != Role.TECHNICIAN) {
            model.selectRole(Role.TECHNICIAN)
            return@LaunchedEffect
        }
        routeTargetId = null
        pane = WorkspacePane.OPERATIONS
        selectedId = id
        onMapRequestHandled()
    }

    // Widgets open the route screen or a tab directly.
    LaunchedEffect(routeInterventionId, openPane, state.loading, state.role) {
        if (state.loading || (routeInterventionId == null && openPane == null)) return@LaunchedEffect
        if (state.role != Role.TECHNICIAN) {
            model.selectRole(Role.TECHNICIAN)
            return@LaunchedEffect
        }
        selectedId = null
        routeTargetId = routeInterventionId
        pane = when (openPane) {
            "sync" -> WorkspacePane.SYNC
            else -> WorkspacePane.OPERATIONS
        }
        onMapRequestHandled()
    }

    BackHandler(routeTargetId != null || selectedId != null || inSettingsPage) {
        when {
            routeTargetId != null -> routeTargetId = null
            selectedId != null -> selectedId = null
            else -> settingsRoute = SettingsRoute.MAIN
        }
    }
    val scope = rememberCoroutineScope()
    val roleMessages = Role.entries.associateWith { stringResource(R.string.role_switched, stringResource(it.label())) }
    // Switching role resets the workspace and confirms the change, so it is never silent.
    fun switchRole(role: Role) {
        if (role == state.role) return
        settingsRoute = SettingsRoute.MAIN
        focusedTechnicianId = null
        model.selectRole(role)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(roleMessages.getValue(role))
        }
    }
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
                        stringResource(
                            when {
                                routeTarget != null -> R.string.directions
                                selection != null -> R.string.intervention
                                pane == WorkspacePane.SETTINGS -> settingsRoute.title
                                else -> R.string.app_name
                            },
                        ),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = titleSize.sp,
                        fontFamily = remember(titleSize) { headingFont(titleSize) },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (routeTarget != null || selection != null || inSettingsPage) {
                        IconButton(onClick = {
                            when {
                                routeTarget != null -> routeTargetId = null
                                selection != null -> selectedId = null
                                else -> settingsRoute = SettingsRoute.MAIN
                            }
                        }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                        }
                    }
                },
                actions = {
                    if (routeTarget == null && selection == null && pane != WorkspacePane.SETTINGS) {
                        RoleMenu(state.role) { role ->
                            pane = WorkspacePane.OPERATIONS
                            switchRole(role)
                        }
                    }
                },
            )
        },
        bottomBar = {
            // Settings sub-pages open as their own page, outside the tab navigation.
            if (selection == null && routeTarget == null && !inSettingsPage) {
                WorkspaceTabs(pane, state.role) {
                    if (it == WorkspacePane.SETTINGS && pane == WorkspacePane.SETTINGS) settingsRoute = SettingsRoute.MAIN
                    pane = it
                }
            }
        },
    ) { padding ->
        Box(
            Modifier.fillMaxSize().padding(padding)
                // Tapping outside a text field closes the keyboard and clears its focus.
                .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } },
        ) {
            Column(Modifier.fillMaxSize()) {
                if (routeTarget != null) {
                    RouteScreen(routeTarget, online) { origin -> model.routeTo(routeTarget.id, origin) }
                } else if (selection != null) {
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
                        onDirections = { routeTargetId = selection.id },
                    )
                } else {
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        if (state.loading) {
                            CircularProgressIndicator(Modifier.align(Alignment.Center))
                        } else {
                            // The map stays composed under the other tabs so tiles are ready before it is opened.
                            if (state.role == Role.MANAGER) {
                                ManagerMap(
                                    state, now, online, { technicianId = it }, { mapSelectionId = it },
                                    focusedTechnicianId = focusedTechnicianId,
                                    onClearFocus = { focusedTechnicianId = null },
                                )
                            } else {
                                InterventionsMap(state.visibleInterventions, online, null) { mapSelectionId = it }
                            }
                            if (pane != WorkspacePane.MAP) Box(
                                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
                            ) { when (pane) {
                                WorkspacePane.OPERATIONS -> if (state.role == Role.MANAGER) {
                                    ManagerOverview(state, now, { technicianId = it }, { pane = WorkspacePane.SYNC })
                                } else {
                                    TechnicianInterventions(state.visibleInterventions, { selectedId = it }, { model.start(it) })
                                }
                                WorkspacePane.MAP -> Unit
                                WorkspacePane.CALENDAR -> CalendarPane(
                                    state.visibleInterventions,
                                    onSelect = { selectedId = it },
                                    technicianNames = if (state.role == Role.MANAGER) state.technicians.associate { it.id to it.name } else emptyMap(),
                                )
                                WorkspacePane.SYNC -> SyncQueue(state, online, syncProgress, model::sync, model::resolve)
                                WorkspacePane.SETTINGS -> SettingsPage(
                                    state = state,
                                    now = now,
                                    route = settingsRoute,
                                    onNavigate = { settingsRoute = it },
                                    selectRole = ::switchRole,
                                    selectLanguage = model::selectLanguage,
                                    selectTechnician = model::selectTechnician,
                                    onTechnicianDetails = { technicianId = it },
                                    onLocateTechnician = {
                                        focusedTechnicianId = it
                                        settingsRoute = SettingsRoute.MAIN
                                        pane = WorkspacePane.MAP
                                    },
                                )
                            } }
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

    if (mapSelection != null && pane == WorkspacePane.MAP && selection == null && routeTarget == null) {
        MapInterventionSheet(
            mapSelection,
            canStart = state.role == Role.TECHNICIAN,
            onDismiss = { mapSelectionId = null },
            onOpen = {
                selectedId = mapSelection.id
                mapSelectionId = null
            },
            onStart = { model.start(mapSelection.id) },
            onDirections = {
                routeTargetId = mapSelection.id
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
}
