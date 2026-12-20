package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.configureAppCheck
import com.example.core.signOutUser
import com.example.data.FloodGuardRepository
import com.example.data.IncidentStatus
import com.example.data.OperationsRepository
import com.example.data.UserRole
import com.example.ui.components.RoleSwitcherSheet
import com.example.ui.screens.*
import com.example.ui.theme.FloodGuardTheme
import com.example.viewmodel.AppDestination
import com.example.viewmodel.FloodGuardViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent BEFORE Compose UI, ViewModels, or Firebase ops.
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            FloodGuardTheme {
                FloodGuardAppRoot()
            }
        }
    }
}

@Composable
private fun FloodGuardAppRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose {
            Firebase.auth.removeAuthStateListener(listener)
        }
    }

    if (currentUser == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        val uid = currentUser!!.uid
        val context = LocalContext.current
        key(uid) {
            val vm: FloodGuardViewModel = viewModel(
                key = uid,
                factory = viewModelFactory {
                    initializer {
                        val core = FloodGuardRepository(context.applicationContext)
                        val ops = OperationsRepository(core)
                        FloodGuardViewModel(core, ops)
                    }
                }
            )
            FloodGuardShell(currentUserId = uid, vm = vm)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FloodGuardShell(
    currentUserId: String,
    vm: FloodGuardViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    val activeRole by vm.activeRole.collectAsStateWithLifecycle()
    val userProfile by vm.userProfile.collectAsStateWithLifecycle()
    val incidents by vm.incidents.collectAsStateWithLifecycle()
    val rescueUnits by vm.rescueUnits.collectAsStateWithLifecycle()
    val dispatches by vm.dispatches.collectAsStateWithLifecycle()
    val centers by vm.evacuationCenters.collectAsStateWithLifecycle()
    val evacuees by vm.evacuees.collectAsStateWithLifecycle()
    val reliefItems by vm.reliefItems.collectAsStateWithLifecycle()
    val reliefTxs by vm.reliefTransactions.collectAsStateWithLifecycle()
    val alerts by vm.alerts.collectAsStateWithLifecycle()
    val auditLogs by vm.auditLogs.collectAsStateWithLifecycle()
    val aiTriageState by vm.aiTriageState.collectAsStateWithLifecycle()
    val aiOutlookState by vm.aiOutlookState.collectAsStateWithLifecycle()
    val pendingPin by vm.pendingReportPin.collectAsStateWithLifecycle()
    val snackbarMsg by vm.snackbarMessage.collectAsStateWithLifecycle()
    val isBusy by vm.isBusy.collectAsStateWithLifecycle()

    var currentDest by remember { mutableStateOf(AppDestination.MAP) }
    var showRoleSheet by remember { mutableStateOf(false) }
    var openReportTrigger by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    BackHandler(enabled = currentDest != AppDestination.MAP) {
        currentDest = AppDestination.MAP
    }

    LaunchedEffect(snackbarMsg) {
        val msg = snackbarMsg
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            vm.clearSnackbar()
        }
    }

    val destinations = AppDestination.entries

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (useRail) {
                NavigationRail(
                    modifier = Modifier
                        .fillMaxHeight()
                        .windowInsetsPadding(WindowInsets.statusBars)
                ) {
                    Spacer(Modifier.height(12.dp))
                    destinations.forEach { dest ->
                        val selected = currentDest == dest
                        NavigationRailItem(
                            selected = selected,
                            onClick = { currentDest = dest },
                            icon = { Icon(navIcon(dest, selected), contentDescription = dest.label) },
                            label = { Text(dest.label) },
                            modifier = Modifier.testTag("nav_${dest.name.lowercase()}")
                        )
                    }
                }
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    TopAppBar(
                        title = {
                            Column {
                                Text(
                                    text = "FloodGuard Pagadian",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${activeRole.label} View",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        },
                        actions = {
                            AssistChip(
                                onClick = { showRoleSheet = true },
                                label = { Text(activeRole.shortLabel) },
                                leadingIcon = {
                                    Icon(
                                        when (activeRole) {
                                            UserRole.RESIDENT -> Icons.Outlined.Home
                                            UserRole.BARANGAY -> Icons.Outlined.LocationCity
                                            UserRole.CDRRMO -> Icons.Outlined.Shield
                                        },
                                        contentDescription = "Switch role",
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .padding(end = 4.dp)
                                    .heightIn(min = 48.dp)
                                    .testTag("header_role_switcher")
                            )
                            IconButton(
                                onClick = { signOutUser(credentialManager, scope) },
                                modifier = Modifier.testTag("sign_out_button")
                            ) {
                                Icon(Icons.Default.Logout, contentDescription = "Sign out")
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        )
                    )
                },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            destinations.forEach { dest ->
                                val selected = currentDest == dest
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentDest = dest },
                                    icon = { Icon(navIcon(dest, selected), contentDescription = dest.label) },
                                    label = { Text(dest.label) },
                                    modifier = Modifier.testTag("nav_${dest.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    when (currentDest) {
                        AppDestination.MAP -> SituationMapScreen(
                            role = activeRole,
                            incidentsState = incidents,
                            centersState = centers,
                            unitsState = rescueUnits,
                            alertsState = alerts,
                            onReportAtPin = { coords ->
                                vm.setPendingReportPin(coords)
                                openReportTrigger = true
                                currentDest = AppDestination.REPORTS
                            },
                            onVerifyIncident = { id -> vm.updateIncidentStatus(id, IncidentStatus.VERIFIED, "Verified from map") },
                            onDispatchUnit = { inc, unit, note -> vm.dispatchUnit(inc, unit, note) },
                            onLoadDrillData = vm::seedDrillData,
                            isBusy = isBusy
                        )
                        AppDestination.REPORTS -> ReportsScreen(
                            role = activeRole,
                            currentUserId = currentUserId,
                            incidentsState = incidents,
                            unitsState = rescueUnits,
                            aiTriageState = aiTriageState,
                            isBusy = isBusy,
                            pendingPin = pendingPin,
                            openReportSheetTrigger = openReportTrigger,
                            onDismissReportSheetTrigger = { openReportTrigger = false },
                            onRunAiTriage = vm::runAiTriage,
                            onResetAiTriage = vm::resetAiTriage,
                            onSubmitIncident = { cat, sev, brgy, lat, lng, desc, aff, tags, photo, score, rationale, dupId, ok ->
                                vm.submitIncident(cat, sev, brgy, lat, lng, desc, aff, tags, photo, score, rationale, dupId, ok)
                            },
                            onUpdateStatus = vm::updateIncidentStatus,
                            onDispatchUnit = vm::dispatchUnit
                        )
                        AppDestination.OPS -> OperationsScreen(
                            role = activeRole,
                            unitsState = rescueUnits,
                            dispatchesState = dispatches,
                            centersState = centers,
                            evacueesState = evacuees,
                            reliefItemsState = reliefItems,
                            reliefTxState = reliefTxs,
                            onAddUnit = vm::addRescueUnit,
                            onUpdateUnitStatus = vm::updateUnitStatus,
                            onAdvanceDispatch = vm::advanceDispatch,
                            onAddCenter = vm::addEvacuationCenter,
                            onRegisterEvacuee = vm::registerEvacuee,
                            onUpdateReunification = vm::updateReunification,
                            onAddReliefItem = vm::addReliefItem,
                            onRecordReliefTx = vm::recordReliefTx,
                            onApproveReliefTx = vm::approveReliefRequest
                        )
                        AppDestination.ALERTS -> AlertsPreparednessScreen(
                            role = activeRole,
                            currentUserId = currentUserId,
                            alertsState = alerts,
                            profileState = userProfile,
                            onPublishAlert = vm::publishAlert,
                            onAcknowledgeAlert = vm::acknowledgeAlert,
                            onToggleChecklist = vm::toggleChecklist,
                            onToggleDrill = vm::toggleDrill
                        )
                        AppDestination.INSIGHTS -> InsightsAuditScreen(
                            role = activeRole,
                            incidentsState = incidents,
                            unitsState = rescueUnits,
                            centersState = centers,
                            reliefTxState = reliefTxs,
                            auditState = auditLogs,
                            aiOutlookState = aiOutlookState,
                            onGenerateAiOutlook = vm::generateAiOutlook,
                            onBuildExportReport = vm::buildSummaryReportText
                        )
                    }
                }
            }
        }
    }

    if (showRoleSheet) {
        RoleSwitcherSheet(
            currentRole = activeRole,
            onSelect = vm::switchRole,
            onDismiss = { showRoleSheet = false }
        )
    }
}

private fun navIcon(dest: AppDestination, selected: Boolean) = when (dest) {
    AppDestination.MAP -> if (selected) Icons.Filled.Map else Icons.Outlined.Map
    AppDestination.REPORTS -> if (selected) Icons.Filled.Assignment else Icons.Outlined.Assignment
    AppDestination.OPS -> if (selected) Icons.Filled.Inventory2 else Icons.Outlined.Inventory2
    AppDestination.ALERTS -> if (selected) Icons.Filled.Campaign else Icons.Outlined.Campaign
    AppDestination.INSIGHTS -> if (selected) Icons.Filled.Analytics else Icons.Outlined.Analytics
}
