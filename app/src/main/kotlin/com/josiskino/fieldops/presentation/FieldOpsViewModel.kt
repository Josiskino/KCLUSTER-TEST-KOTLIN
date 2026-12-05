package com.josiskino.fieldops.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.josiskino.fieldops.domain.ClientSignature
import com.josiskino.fieldops.domain.ConflictResolution
import com.josiskino.fieldops.domain.Coordinates
import com.josiskino.fieldops.domain.Intervention
import com.josiskino.fieldops.domain.InterventionMetrics
import com.josiskino.fieldops.domain.Language
import com.josiskino.fieldops.domain.OperationsRepository
import com.josiskino.fieldops.domain.PhotoSlot
import com.josiskino.fieldops.domain.Role
import com.josiskino.fieldops.domain.RouteRepository
import com.josiskino.fieldops.domain.SyncOperation
import com.josiskino.fieldops.domain.Technician
import com.josiskino.fieldops.domain.WorkspacePreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class WorkspaceUiState(
    val role: Role = Role.TECHNICIAN,
    val technicianId: String = "tech-1",
    val language: Language = Language.SYSTEM,
    val interventions: List<Intervention> = emptyList(),
    val technicians: List<Technician> = emptyList(),
    val outbox: List<SyncOperation> = emptyList(),
    val metrics: InterventionMetrics = InterventionMetrics.from(emptyList()),
    val loading: Boolean = true,
) {
    val visibleInterventions: List<Intervention>
        get() = if (role == Role.MANAGER) interventions else interventions.filter { it.technicianId == technicianId }

}

class FieldOpsViewModel(
    private val operations: OperationsRepository,
    private val preferences: WorkspacePreferences,
    private val routes: RouteRepository,
    val online: StateFlow<Boolean>,
    private val enqueueSync: () -> Unit,
) : ViewModel() {
    private val mutableError = MutableStateFlow(false)
    val error = mutableError.asStateFlow()
    private val workspace = combine(preferences.role, preferences.language, preferences.technicianId, ::Triple)
    val state = combine(
        workspace, operations.interventions, operations.technicians, operations.outbox,
    ) { (role, language, technicianId), interventions, technicians, outbox ->
        WorkspaceUiState(
            role = role, technicianId = technicianId, language = language, interventions = interventions,
            technicians = technicians, outbox = outbox, metrics = InterventionMetrics.from(interventions), loading = false,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WorkspaceUiState())

    fun selectRole(role: Role) = submit { preferences.setRole(role) }
    fun selectTechnician(technicianId: String) = submit { preferences.setTechnicianId(technicianId) }
    fun reassign(id: String, technicianId: String) = submit { operations.reassign(id, technicianId) }
    fun selectLanguage(language: Language) = submit { preferences.setLanguage(language) }
    fun observeChecklist(interventionId: String) = operations.observeChecklist(interventionId)
    fun setChecklistItem(interventionId: String, itemId: String, checked: Boolean) =
        submit { operations.setChecklistItem(interventionId, itemId, checked) }

    fun start(id: String) = submit { operations.start(id) }
    fun observeEvidence(id: String) = operations.observeEvidence(id)
    fun savePhoto(id: String, slot: PhotoSlot, jpeg: ByteArray) = submit { operations.savePhoto(id, slot, jpeg) }
    fun saveObservations(id: String, value: String) = submit { operations.saveObservations(id, value) }
    suspend fun loadEvidenceFile(fileId: String) = operations.loadEvidenceFile(fileId)
    fun complete(id: String, signature: ClientSignature) = submit { operations.complete(id, signature) }
    fun resolve(id: String, resolution: ConflictResolution) = submit { operations.resolveConflict(id, resolution) }
    suspend fun routeTo(id: String, from: Coordinates) = routes.drivingRoute(id, from)
    suspend fun refresh() = operations.refresh()

    suspend fun observeRemoteChanges() {
        operations.remoteChanges.collect { refresh() }
    }
    fun sync() = enqueueSync()
    fun dismissError() {
        mutableError.value = false
    }

    private fun submit(action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableError.value = true
            }
        }
    }
}
