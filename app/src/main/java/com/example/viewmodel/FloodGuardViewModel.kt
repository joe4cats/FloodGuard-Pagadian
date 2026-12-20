package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.extractFirestoreRootError
import com.example.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

enum class AppDestination(val label: String) {
    MAP("Map"),
    REPORTS("Reports"),
    OPS("Ops"),
    ALERTS("Alerts"),
    INSIGHTS("Insights")
}

sealed interface AiStreamState {
    data object Idle : AiStreamState
    data object Loading : AiStreamState
    data class Streaming(val text: String) : AiStreamState
    data class Success(val text: String) : AiStreamState
    data class Error(val message: String) : AiStreamState
}

class FloodGuardViewModel(
    private val coreRepo: FloodGuardRepository,
    private val opsRepo: OperationsRepository,
    private val aiRepo: AiRiskRepository = AiRiskRepository()
) : ViewModel() {

    private fun <T> Flow<T>.toUiStateFlow(errorFallback: String): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val root = extractFirestoreRootError(error) ?: throw error
                emit(UiState.Error(root.message ?: errorFallback))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    val userProfile: StateFlow<UiState<UserProfile?>> =
        coreRepo.observeUserProfile().toUiStateFlow("Failed to load user profile")

    val incidents: StateFlow<UiState<List<Incident>>> =
        coreRepo.observeIncidents()
            .map { list -> list.sortedByDescending { it.createdAt?.seconds ?: Long.MAX_VALUE } }
            .toUiStateFlow("Failed to load incident reports")

    val rescueUnits: StateFlow<UiState<List<RescueUnit>>> =
        coreRepo.observeRescueUnits()
            .map { list -> list.sortedBy { it.name } }
            .toUiStateFlow("Failed to load rescue units")

    val dispatches: StateFlow<UiState<List<DispatchRecord>>> =
        coreRepo.observeDispatches()
            .map { list -> list.sortedByDescending { it.dispatchedAt?.seconds ?: Long.MAX_VALUE } }
            .toUiStateFlow("Failed to load dispatch records")

    val evacuationCenters: StateFlow<UiState<List<EvacuationCenter>>> =
        opsRepo.observeEvacuationCenters()
            .map { list -> list.sortedBy { it.name } }
            .toUiStateFlow("Failed to load evacuation centers")

    val evacuees: StateFlow<UiState<List<EvacueeRecord>>> =
        opsRepo.observeEvacuees()
            .map { list -> list.sortedByDescending { it.createdAt?.seconds ?: Long.MAX_VALUE } }
            .toUiStateFlow("Failed to load evacuee registry")

    val reliefItems: StateFlow<UiState<List<ReliefItem>>> =
        opsRepo.observeReliefItems()
            .map { list -> list.sortedBy { it.name } }
            .toUiStateFlow("Failed to load relief inventory")

    val reliefTransactions: StateFlow<UiState<List<ReliefTransaction>>> =
        opsRepo.observeReliefTransactions()
            .map { list -> list.sortedByDescending { it.createdAt?.seconds ?: Long.MAX_VALUE } }
            .toUiStateFlow("Failed to load relief transactions")

    val alerts: StateFlow<UiState<List<EmergencyAlert>>> =
        opsRepo.observeAlerts()
            .map { list -> list.sortedByDescending { it.createdAt?.seconds ?: Long.MAX_VALUE } }
            .toUiStateFlow("Failed to load alerts")

    val auditLogs: StateFlow<UiState<List<AuditLog>>> =
        coreRepo.observeAuditLogs()
            .map { list -> list.sortedByDescending { it.createdAt?.seconds ?: Long.MAX_VALUE } }
            .toUiStateFlow("Failed to load audit logs")

    private val _activeRole = MutableStateFlow(UserRole.RESIDENT)
    val activeRole: StateFlow<UserRole> = _activeRole.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _aiTriageState = MutableStateFlow<UiState<AiTriageResult>>(UiState.Idle)
    val aiTriageState: StateFlow<UiState<AiTriageResult>> = _aiTriageState.asStateFlow()

    private val _aiOutlookState = MutableStateFlow<AiStreamState>(AiStreamState.Idle)
    val aiOutlookState: StateFlow<AiStreamState> = _aiOutlookState.asStateFlow()

    private val _pendingReportPin = MutableStateFlow<Pair<Double, Double>?>(null)
    val pendingReportPin: StateFlow<Pair<Double, Double>?> = _pendingReportPin.asStateFlow()

    init {
        viewModelScope.launch {
            coreRepo.ensureUserProfile()
                .onSuccess { profile -> _activeRole.value = UserRole.fromRaw(profile.activeRole) }
        }
        viewModelScope.launch {
            userProfile.collect { state ->
                if (state is UiState.Success && state.data != null) {
                    _activeRole.value = UserRole.fromRaw(state.data.activeRole)
                }
            }
        }
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun setPendingReportPin(coords: Pair<Double, Double>?) {
        _pendingReportPin.value = coords
    }

    fun resetAiTriage() {
        _aiTriageState.value = UiState.Idle
    }

    fun switchRole(role: UserRole) {
        _activeRole.value = role
        viewModelScope.launch {
            coreRepo.updateRoleLens(role)
                .onSuccess { _snackbarMessage.value = "Switched to ${role.label} view" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Failed to switch role" }
        }
    }

    fun updateHomeBarangay(barangay: String) {
        viewModelScope.launch {
            coreRepo.updateHomeBarangay(barangay)
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Failed to update barangay" }
        }
    }

    fun toggleChecklist(itemId: String) {
        val current = (userProfile.value as? UiState.Success)?.data?.checklistDone ?: emptyList()
        viewModelScope.launch {
            coreRepo.toggleChecklistItem(itemId, current)
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Could not save checklist" }
        }
    }

    fun toggleDrill(drillId: String) {
        val current = (userProfile.value as? UiState.Success)?.data?.registeredDrills ?: emptyList()
        val adding = drillId !in current
        viewModelScope.launch {
            coreRepo.toggleDrillRegistration(drillId, current)
                .onSuccess {
                    _snackbarMessage.value = if (adding) "Registered for drill" else "Drill registration cancelled"
                }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Could not update registration" }
        }
    }

    fun runAiTriage(
        barangay: String,
        description: String,
        affectedCount: Int,
        vulnerableTags: List<String>,
        category: IncidentCategory
    ) {
        if (description.trim().length < 5) {
            _aiTriageState.value = UiState.Error("Add a short description first so AI can assess risk.")
            return
        }
        val activeIncidents = (incidents.value as? UiState.Success)?.data.orEmpty()
            .filter {
                val st = IncidentStatus.fromRaw(it.status)
                st != IncidentStatus.RESOLVED && st != IncidentStatus.DUPLICATE
            }
        val units = (rescueUnits.value as? UiState.Success)?.data.orEmpty()

        viewModelScope.launch {
            _aiTriageState.value = UiState.Loading
            try {
                aiRepo.triageIncident(
                    barangay = barangay,
                    description = description,
                    affectedCount = affectedCount,
                    vulnerableTags = vulnerableTags,
                    selectedCategory = category,
                    activeIncidents = activeIncidents,
                    availableUnits = units
                ).onSuccess {
                    _aiTriageState.value = UiState.Success(it)
                }.onFailure { err ->
                    _aiTriageState.value = UiState.Error(
                        err.localizedMessage ?: "AI triage unavailable right now."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun generateAiOutlook() {
        val incList = (incidents.value as? UiState.Success)?.data.orEmpty()
        val centerList = (evacuationCenters.value as? UiState.Success)?.data.orEmpty()
        val unitList = (rescueUnits.value as? UiState.Success)?.data.orEmpty()
        val reliefList = (reliefItems.value as? UiState.Success)?.data.orEmpty()

        viewModelScope.launch {
            _aiOutlookState.value = AiStreamState.Loading
            try {
                aiRepo.generateFloodRiskOutlook(
                    incidents = incList,
                    centers = centerList,
                    units = unitList,
                    reliefItems = reliefList,
                    onChunk = { partial -> _aiOutlookState.value = AiStreamState.Streaming(partial) }
                ).onSuccess { full ->
                    _aiOutlookState.value = AiStreamState.Success(full)
                }.onFailure { err ->
                    _aiOutlookState.value = AiStreamState.Error(
                        err.localizedMessage ?: "Unable to generate AI Flood Risk Brief."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun submitIncident(
        category: IncidentCategory,
        severity: SeverityLevel,
        barangay: String,
        latitude: Double,
        longitude: Double,
        description: String,
        affectedCount: Int,
        vulnerableTags: List<String>,
        photoLabel: String?,
        aiPriorityScore: Int,
        aiRationale: String?,
        duplicateOfId: String?,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            coreRepo.submitIncident(
                role = _activeRole.value,
                category = category,
                severity = severity,
                barangay = barangay,
                latitude = latitude,
                longitude = longitude,
                description = description,
                affectedCount = affectedCount,
                vulnerableTags = vulnerableTags,
                photoLabel = photoLabel,
                aiPriorityScore = aiPriorityScore,
                aiRationale = aiRationale,
                duplicateOfId = duplicateOfId
            ).onSuccess {
                _pendingReportPin.value = null
                _aiTriageState.value = UiState.Idle
                _snackbarMessage.value = "Incident report submitted to FloodGuard"
                onSuccess()
            }.onFailure {
                _snackbarMessage.value = it.localizedMessage ?: "Failed to submit incident"
            }
            _isBusy.value = false
        }
    }

    fun updateIncidentStatus(incidentId: String, status: IncidentStatus, note: String? = null) {
        viewModelScope.launch {
            _isBusy.value = true
            coreRepo.updateIncidentStatus(_activeRole.value, incidentId, status, note)
                .onSuccess { _snackbarMessage.value = "Marked as ${status.label}" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Update failed" }
            _isBusy.value = false
        }
    }

    fun dispatchUnit(incident: Incident, unit: RescueUnit, notes: String) {
        viewModelScope.launch {
            _isBusy.value = true
            coreRepo.dispatchUnitToIncident(_activeRole.value, incident, unit, notes)
                .onSuccess { _snackbarMessage.value = "Dispatched ${unit.name} to ${incident.barangay}" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Dispatch failed" }
            _isBusy.value = false
        }
    }

    fun advanceDispatch(dispatch: DispatchRecord, nextStatus: DispatchStatus) {
        viewModelScope.launch {
            _isBusy.value = true
            coreRepo.advanceDispatchLifecycle(_activeRole.value, dispatch, nextStatus)
                .onSuccess { _snackbarMessage.value = "${dispatch.unitName} → ${nextStatus.label}" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Could not update dispatch" }
            _isBusy.value = false
        }
    }

    fun addRescueUnit(name: String, type: RescueUnitType, barangay: String, personnel: Int, note: String) {
        viewModelScope.launch {
            _isBusy.value = true
            coreRepo.addRescueUnit(_activeRole.value, name, type, barangay, personnel, note)
                .onSuccess { _snackbarMessage.value = "Registered $name" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Failed to register unit" }
            _isBusy.value = false
        }
    }

    fun updateUnitStatus(unit: RescueUnit, newStatus: RescueUnitStatus, note: String) {
        viewModelScope.launch {
            _isBusy.value = true
            coreRepo.updateUnitStatus(_activeRole.value, unit, newStatus, note)
                .onSuccess { _snackbarMessage.value = "${unit.name} is now ${newStatus.label}" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Status update failed" }
            _isBusy.value = false
        }
    }

    fun addEvacuationCenter(name: String, barangay: String, capacity: Int, routeStatus: RouteStatus, note: String) {
        viewModelScope.launch {
            _isBusy.value = true
            opsRepo.addEvacuationCenter(_activeRole.value, name, barangay, capacity, routeStatus, note)
                .onSuccess { _snackbarMessage.value = "Added $name" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Failed to add center" }
            _isBusy.value = false
        }
    }

    fun updateCenterOccupancy(center: EvacuationCenter, occupancy: Int, routeStatus: RouteStatus) {
        viewModelScope.launch {
            opsRepo.updateCenterStatus(_activeRole.value, center, occupancy, routeStatus)
                .onSuccess { _snackbarMessage.value = "Updated ${center.name}" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Failed to update center" }
        }
    }

    fun registerEvacuee(
        familyHeadName: String,
        center: EvacuationCenter,
        members: Int,
        vulnerabilities: List<String>,
        specialNeeds: String,
        phone: String
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            opsRepo.registerEvacuee(_activeRole.value, familyHeadName, center, members, vulnerabilities, specialNeeds, phone)
                .onSuccess { _snackbarMessage.value = "Registered $familyHeadName at ${center.name}" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Registration failed" }
            _isBusy.value = false
        }
    }

    fun updateReunification(record: EvacueeRecord, status: ReunificationStatus) {
        viewModelScope.launch {
            opsRepo.updateReunificationStatus(_activeRole.value, record, status)
                .onSuccess { _snackbarMessage.value = "Reunification: ${status.label}" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Update failed" }
        }
    }

    fun addReliefItem(name: String, category: ReliefCategory, unit: String, qty: Int, threshold: Int, note: String) {
        viewModelScope.launch {
            _isBusy.value = true
            opsRepo.addReliefItem(_activeRole.value, name, category, unit, qty, threshold, note)
                .onSuccess { _snackbarMessage.value = "Added $name to inventory" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Failed to add relief item" }
            _isBusy.value = false
        }
    }

    fun recordReliefTx(
        txType: ReliefTxType,
        item: ReliefItem,
        barangay: String,
        beneficiaryName: String,
        claimCode: String,
        qty: Int,
        notes: String
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            opsRepo.recordReliefTransaction(_activeRole.value, txType, item, barangay, beneficiaryName, claimCode, qty, notes)
                .onSuccess { _snackbarMessage.value = "${txType.label} recorded" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Transaction failed" }
            _isBusy.value = false
        }
    }

    fun approveReliefRequest(tx: ReliefTransaction) {
        viewModelScope.launch {
            opsRepo.approveReliefRequest(_activeRole.value, tx)
                .onSuccess { _snackbarMessage.value = "Request approved" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Approval failed" }
        }
    }

    fun publishAlert(title: String, message: String, level: AlertLevel, scope: String) {
        viewModelScope.launch {
            _isBusy.value = true
            opsRepo.publishAlert(_activeRole.value, title, message, level, scope)
                .onSuccess { _snackbarMessage.value = "Advisory published ($scope)" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Failed to publish alert" }
            _isBusy.value = false
        }
    }

    fun acknowledgeAlert(alert: EmergencyAlert) {
        viewModelScope.launch {
            opsRepo.acknowledgeAlert(alert)
                .onSuccess { _snackbarMessage.value = "Alert acknowledged" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Could not acknowledge alert" }
        }
    }

    fun seedDrillData() {
        viewModelScope.launch {
            _isBusy.value = true
            opsRepo.seedPagadianDrillScenario(_activeRole.value)
                .onSuccess { _snackbarMessage.value = "Loaded Pagadian City drill baseline data" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Failed to load drill data" }
            _isBusy.value = false
        }
    }

    fun buildSummaryReportText(): String {
        val incList = (incidents.value as? UiState.Success)?.data.orEmpty()
        val unitList = (rescueUnits.value as? UiState.Success)?.data.orEmpty()
        val centerList = (evacuationCenters.value as? UiState.Success)?.data.orEmpty()
        val txList = (reliefTransactions.value as? UiState.Success)?.data.orEmpty()
        val totalAffected = incList.sumOf { it.affectedCount }
        val resolved = incList.count { IncidentStatus.fromRaw(it.status) == IncidentStatus.RESOLVED }
        val totalOcc = centerList.sumOf { it.occupancy }
        val totalCap = centerList.sumOf { it.capacity }
        val distQty = txList.filter { ReliefTxType.fromRaw(it.txType) == ReliefTxType.DISTRIBUTION }.sumOf { it.quantity }
        val byBarangay = incList.groupBy { it.barangay }.entries.sortedByDescending { it.value.size }
            .joinToString("\n") { "- ${it.key}: ${it.value.size} reports (${it.value.sumOf { r -> r.affectedCount }} affected)" }

        return buildString {
            appendLine("FLOODGUARD PAGADIAN — SITUATION & INCIDENT SUMMARY")
            appendLine("==================================================")
            appendLine("Total Incident Reports: ${incList.size} ($resolved resolved)")
            appendLine("Total Affected Residents: $totalAffected")
            appendLine("Rescue Units: ${unitList.count { RescueUnitStatus.fromRaw(it.status) == RescueUnitStatus.AVAILABLE }} available / ${unitList.size} total")
            appendLine("Evacuation Occupancy: $totalOcc / $totalCap")
            appendLine("Relief Units Distributed: $distQty")
            appendLine()
            appendLine("Breakdown by Barangay:")
            appendLine(byBarangay.ifBlank { "- No incidents recorded." })
        }
    }
}
