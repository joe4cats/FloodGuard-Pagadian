package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.*
import com.example.ui.components.*
import com.example.ui.theme.LocalEmergencyColors

@Composable
fun OperationsScreen(
    role: UserRole,
    unitsState: UiState<List<RescueUnit>>,
    dispatchesState: UiState<List<DispatchRecord>>,
    centersState: UiState<List<EvacuationCenter>>,
    evacueesState: UiState<List<EvacueeRecord>>,
    reliefItemsState: UiState<List<ReliefItem>>,
    reliefTxState: UiState<List<ReliefTransaction>>,
    onAddUnit: (String, RescueUnitType, String, Int, String) -> Unit,
    onUpdateUnitStatus: (RescueUnit, RescueUnitStatus, String) -> Unit,
    onAdvanceDispatch: (DispatchRecord, DispatchStatus) -> Unit,
    onAddCenter: (String, String, Int, RouteStatus, String) -> Unit,
    onRegisterEvacuee: (String, EvacuationCenter, Int, List<String>, String, String) -> Unit,
    onUpdateReunification: (EvacueeRecord, ReunificationStatus) -> Unit,
    onAddReliefItem: (String, ReliefCategory, String, Int, Int, String) -> Unit,
    onRecordReliefTx: (ReliefTxType, ReliefItem, String, String, String, Int, String) -> Unit,
    onApproveReliefTx: (ReliefTransaction) -> Unit
) {
    var subTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Rescue", "Evacuation", "Relief")

    Column(modifier = Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = subTab) {
            tabs.forEachIndexed { idx, title ->
                Tab(
                    selected = subTab == idx,
                    onClick = { subTab = idx },
                    text = { Text(title) },
                    modifier = Modifier.testTag("ops_tab_${title.lowercase()}")
                )
            }
        }

        when (subTab) {
            0 -> RescueTab(role, unitsState, dispatchesState, onAddUnit, onUpdateUnitStatus, onAdvanceDispatch)
            1 -> EvacuationTab(role, centersState, evacueesState, onAddCenter, onRegisterEvacuee, onUpdateReunification)
            else -> ReliefTab(role, reliefItemsState, reliefTxState, onAddReliefItem, onRecordReliefTx, onApproveReliefTx)
        }
    }
}

@Composable
private fun RescueTab(
    role: UserRole,
    unitsState: UiState<List<RescueUnit>>,
    dispatchesState: UiState<List<DispatchRecord>>,
    onAddUnit: (String, RescueUnitType, String, Int, String) -> Unit,
    onUpdateUnitStatus: (RescueUnit, RescueUnitStatus, String) -> Unit,
    onAdvanceDispatch: (DispatchRecord, DispatchStatus) -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }
    val units = (unitsState as? UiState.Success)?.data.orEmpty()
    val dispatches = (dispatchesState as? UiState.Success)?.data.orEmpty()
    val ec = LocalEmergencyColors.current

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            SectionHeader(
                title = "Rescue Fleet & Teams",
                subtitle = "${units.count { RescueUnitStatus.fromRaw(it.status) == RescueUnitStatus.AVAILABLE }} available • Duplicate-assignment guarded",
                actionLabel = if (role != UserRole.RESIDENT) "+ Add Unit" else null,
                onAction = { showAddDialog = true }
            )
        }

        if (units.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.DirectionsBoat,
                    title = "No rescue units registered",
                    message = "Register boats, ambulances, trucks, or response teams to prevent double-booking during emergencies.",
                    actionLabel = "Register Unit",
                    onAction = { showAddDialog = true }
                )
            }
        } else {
            items(units, key = { it.id }) { unit ->
                val status = RescueUnitStatus.fromRaw(unit.status)
                val (fg, bg) = when (status) {
                    RescueUnitStatus.AVAILABLE -> ec.safe to ec.safeBg
                    RescueUnitStatus.DISPATCHED -> ec.info to ec.infoBg
                    RescueUnitStatus.MAINTENANCE -> ec.moderate to ec.moderateBg
                }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(unit.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            StatusPill(status.label, fg, bg)
                        }
                        Text(
                            "${RescueUnitType.fromRaw(unit.unitType).label} • Brgy. ${unit.baseBarangay} • ${unit.personnelCount} personnel",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(unit.maintenanceNote, style = MaterialTheme.typography.bodySmall)
                        if (role != UserRole.RESIDENT && status != RescueUnitStatus.DISPATCHED) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (status == RescueUnitStatus.AVAILABLE) {
                                    TextButton(onClick = { onUpdateUnitStatus(unit, RescueUnitStatus.MAINTENANCE, "Scheduled inspection") }) {
                                        Text("Mark Maintenance")
                                    }
                                } else {
                                    TextButton(onClick = { onUpdateUnitStatus(unit, RescueUnitStatus.AVAILABLE, "Cleared for service") }) {
                                        Text("Return to Service")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (dispatches.isNotEmpty()) {
            item {
                Spacer(Modifier.height(6.dp))
                SectionHeader(title = "Active Dispatch Log", subtitle = "Acknowledge → Arrived → Completed")
            }
            items(dispatches.take(10), key = { it.id }) { d ->
                val ds = DispatchStatus.fromRaw(d.status)
                val next = when (ds) {
                    DispatchStatus.DISPATCHED -> DispatchStatus.ACKNOWLEDGED
                    DispatchStatus.ACKNOWLEDGED -> DispatchStatus.ARRIVED
                    DispatchStatus.ARRIVED -> DispatchStatus.COMPLETED
                    DispatchStatus.COMPLETED -> null
                }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${d.unitName} → ${d.barangay}", style = MaterialTheme.typography.titleSmall)
                            Text("${ds.label} • ${d.notes}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (next != null && role != UserRole.RESIDENT) {
                            FilledTonalButton(onClick = { onAdvanceDispatch(d, next) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(next.label)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var type by remember { mutableStateOf(RescueUnitType.BOAT) }
        var barangay by remember { mutableStateOf("Balangasan") }
        var personnel by remember { mutableStateOf("5") }
        var note by remember { mutableStateOf("Checked and ready") }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Register Rescue Resource") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Unit name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RescueUnitType.entries.forEach { t ->
                            FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.label) })
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PagadianReferenceData.barangays.take(8).forEach { b ->
                            FilterChip(selected = barangay == b.name, onClick = { barangay = b.name }, label = { Text(b.name) })
                        }
                    }
                    OutlinedTextField(
                        value = personnel,
                        onValueChange = { personnel = it.filter(Char::isDigit) },
                        label = { Text("Personnel count") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Maintenance / readiness note") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.trim().length >= 2) {
                        onAddUnit(name, type, barangay, personnel.toIntOrNull() ?: 4, note)
                        showAddDialog = false
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun EvacuationTab(
    role: UserRole,
    centersState: UiState<List<EvacuationCenter>>,
    evacueesState: UiState<List<EvacueeRecord>>,
    onAddCenter: (String, String, Int, RouteStatus, String) -> Unit,
    onRegisterEvacuee: (String, EvacuationCenter, Int, List<String>, String, String) -> Unit,
    onUpdateReunification: (EvacueeRecord, ReunificationStatus) -> Unit
) {
    val centers = (centersState as? UiState.Success)?.data.orEmpty()
    val evacuees = (evacueesState as? UiState.Success)?.data.orEmpty()
    var showAddCenter by remember { mutableStateOf(false) }
    var regTargetCenter by remember { mutableStateOf<EvacuationCenter?>(null) }
    val ec = LocalEmergencyColors.current

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            SectionHeader(
                title = "Evacuation Centers",
                subtitle = "${centers.sumOf { it.occupancy }} / ${centers.sumOf { it.capacity }} total capacity",
                actionLabel = if (role != UserRole.RESIDENT) "+ Center" else null,
                onAction = { showAddCenter = true }
            )
        }

        if (centers.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.NightShelter,
                    title = "No evacuation centers listed",
                    message = "Add barangay halls, covered courts, or schools to track live capacity and safe routes.",
                    actionLabel = "Add Shelter",
                    onAction = { showAddCenter = true }
                )
            }
        } else {
            items(centers, key = { it.id }) { c ->
                val pct = (c.occupancy.toFloat() / c.capacity.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
                val status = CenterStatus.fromRaw(c.status)
                val (fg, bg) = when (status) {
                    CenterStatus.FULL -> ec.critical to ec.criticalBg
                    CenterStatus.NEAR_FULL -> ec.high to ec.highBg
                    else -> ec.safe to ec.safeBg
                }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(c.name, style = MaterialTheme.typography.titleMedium)
                                Text("Brgy. ${c.barangay} • Route: ${RouteStatus.fromRaw(c.routeStatus).label}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatusPill(status.label, fg, bg)
                        }
                        LinearProgressIndicator(
                            progress = { pct },
                            color = fg,
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${c.occupancy} / ${c.capacity} evacuees (${(pct * 100).toInt()}%)", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                            FilledTonalButton(
                                onClick = { regTargetCenter = c },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Register Family")
                            }
                        }
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(6.dp))
            SectionHeader(
                title = "Vulnerable & Family Registry",
                subtitle = "${evacuees.size} households • Seniors, PWD, pregnant & bedridden tracked"
            )
        }
        items(evacuees, key = { it.id }) { ev ->
            val rStatus = ReunificationStatus.fromRaw(ev.reunificationStatus)
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${ev.familyHeadName} (${ev.memberCount})", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        StatusPill(rStatus.label, if (rStatus == ReunificationStatus.SEEKING_FAMILY) ec.high else ec.safe, if (rStatus == ReunificationStatus.SEEKING_FAMILY) ec.highBg else ec.safeBg)
                    }
                    if (ev.vulnerabilities.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ev.vulnerabilities.forEach { v ->
                                StatusPill(VulnerabilityTag.fromRaw(v)?.label ?: v, ec.moderate, ec.moderateBg)
                            }
                        }
                    }
                    if (ev.specialNeeds.isNotBlank()) {
                        Text(ev.specialNeeds, style = MaterialTheme.typography.bodySmall)
                    }
                    if (role != UserRole.RESIDENT && rStatus != ReunificationStatus.REUNITED) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (rStatus != ReunificationStatus.SEEKING_FAMILY) {
                                TextButton(onClick = { onUpdateReunification(ev, ReunificationStatus.SEEKING_FAMILY) }) { Text("Seeking Family") }
                            }
                            TextButton(onClick = { onUpdateReunification(ev, ReunificationStatus.REUNITED) }) { Text("Mark Reunited") }
                        }
                    }
                }
            }
        }
    }

    if (showAddCenter) {
        var name by remember { mutableStateOf("") }
        var barangay by remember { mutableStateOf("Dao") }
        var capacity by remember { mutableStateOf("200") }
        var route by remember { mutableStateOf(RouteStatus.PASSABLE) }
        AlertDialog(
            onDismissRequest = { showAddCenter = false },
            title = { Text("Add Evacuation Center") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Center name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PagadianReferenceData.barangays.take(8).forEach { b ->
                            FilterChip(selected = barangay == b.name, onClick = { barangay = b.name }, label = { Text(b.name) })
                        }
                    }
                    OutlinedTextField(value = capacity, onValueChange = { capacity = it.filter(Char::isDigit) }, label = { Text("Max capacity") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RouteStatus.entries.forEach { r ->
                            FilterChip(selected = route == r, onClick = { route = r }, label = { Text(r.label) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.trim().length >= 2) {
                        onAddCenter(name, barangay, capacity.toIntOrNull() ?: 150, route, "Ready for intake")
                        showAddCenter = false
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddCenter = false }) { Text("Cancel") } }
        )
    }

    regTargetCenter?.let { center ->
        var head by remember { mutableStateOf("") }
        var members by remember { mutableStateOf("4") }
        var needs by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var tags by remember { mutableStateOf(setOf<String>()) }
        AlertDialog(
            onDismissRequest = { regTargetCenter = null },
            title = { Text("Register at ${center.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = head, onValueChange = { head = it }, label = { Text("Family head name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = members, onValueChange = { members = it.filter(Char::isDigit) }, label = { Text("Household members") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        VulnerabilityTag.entries.forEach { v ->
                            FilterChip(selected = v.name in tags, onClick = { tags = if (v.name in tags) tags - v.name else tags + v.name }, label = { Text(v.label) })
                        }
                    }
                    OutlinedTextField(value = needs, onValueChange = { needs = it }, label = { Text("Special needs / medications") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Contact number (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (head.trim().length >= 2) {
                        onRegisterEvacuee(head, center, members.toIntOrNull() ?: 1, tags.toList(), needs, phone)
                        regTargetCenter = null
                    }
                }) { Text("Register") }
            },
            dismissButton = { TextButton(onClick = { regTargetCenter = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ReliefTab(
    role: UserRole,
    itemsState: UiState<List<ReliefItem>>,
    txState: UiState<List<ReliefTransaction>>,
    onAddReliefItem: (String, ReliefCategory, String, Int, Int, String) -> Unit,
    onRecordReliefTx: (ReliefTxType, ReliefItem, String, String, String, Int, String) -> Unit,
    onApproveReliefTx: (ReliefTransaction) -> Unit
) {
    val items = (itemsState as? UiState.Success)?.data.orEmpty()
    val txs = (txState as? UiState.Success)?.data.orEmpty()
    var showAddItem by remember { mutableStateOf(false) }
    var txTargetItem by remember { mutableStateOf<ReliefItem?>(null) }
    val ec = LocalEmergencyColors.current

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            SectionHeader(
                title = "Relief Supply Inventory",
                subtitle = "${items.count { it.quantity <= it.lowStockThreshold }} low-stock alerts • Duplicate-claim protected",
                actionLabel = if (role != UserRole.RESIDENT) "+ Item" else null,
                onAction = { showAddItem = true }
            )
        }

        if (items.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Inventory2,
                    title = "No relief inventory items",
                    message = "Track food packs, water, hygiene, and medical kits with QR claim-code duplicate prevention.",
                    actionLabel = "Add Relief Item",
                    onAction = { showAddItem = true }
                )
            }
        } else {
            items(items, key = { it.id }) { item ->
                val isLow = item.quantity <= item.lowStockThreshold
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, if (isLow) ec.critical.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.titleMedium)
                                Text(item.lastNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (isLow) {
                                StatusPill("LOW STOCK", ec.critical, ec.criticalBg)
                            } else {
                                StatusPill("OK", ec.safe, ec.safeBg)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${item.quantity} ${item.unit}",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            FilledTonalButton(
                                onClick = { txTargetItem = item },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Log Distribution / Donation")
                            }
                        }
                    }
                }
            }
        }

        if (txs.isNotEmpty()) {
            item {
                Spacer(Modifier.height(6.dp))
                SectionHeader(title = "Distribution & Donation Log", subtitle = "QR claim codes prevent repeat claims")
            }
            items(txs.take(15), key = { it.id }) { tx ->
                val type = ReliefTxType.fromRaw(tx.txType)
                val st = ReliefTxStatus.fromRaw(tx.status)
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${type.label}: ${tx.quantity} × ${tx.itemName}", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${tx.beneficiaryName} • Brgy. ${tx.barangay}" + if (tx.claimCode.isNotBlank()) " • Code ${tx.claimCode}" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (st == ReliefTxStatus.PENDING && role == UserRole.CDRRMO) {
                            TextButton(onClick = { onApproveReliefTx(tx) }) { Text("Approve") }
                        } else {
                            StatusPill(st.label, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                        }
                    }
                }
            }
        }
    }

    if (showAddItem) {
        var name by remember { mutableStateOf("") }
        var cat by remember { mutableStateOf(ReliefCategory.FOOD) }
        var unit by remember { mutableStateOf("packs") }
        var qty by remember { mutableStateOf("100") }
        var threshold by remember { mutableStateOf("30") }
        AlertDialog(
            onDismissRequest = { showAddItem = false },
            title = { Text("Add Relief Inventory Item") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Item name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ReliefCategory.entries.forEach { c ->
                            FilterChip(selected = cat == c, onClick = { cat = c }, label = { Text(c.label) })
                        }
                    }
                    OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text("Unit (packs, jugs, kits)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = qty, onValueChange = { qty = it.filter(Char::isDigit) }, label = { Text("Starting quantity") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = threshold, onValueChange = { threshold = it.filter(Char::isDigit) }, label = { Text("Low-stock alert threshold") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.trim().length >= 2) {
                        onAddReliefItem(name, cat, unit, qty.toIntOrNull() ?: 0, threshold.toIntOrNull() ?: 20, "Initial inventory")
                        showAddItem = false
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddItem = false }) { Text("Cancel") } }
        )
    }

    txTargetItem?.let { item ->
        var txType by remember { mutableStateOf(ReliefTxType.DISTRIBUTION) }
        var beneficiary by remember { mutableStateOf("") }
        var claimCode by remember { mutableStateOf("HH-PAG-001") }
        var barangay by remember { mutableStateOf("Balangasan") }
        var qty by remember { mutableStateOf("1") }
        AlertDialog(
            onDismissRequest = { txTargetItem = null },
            title = { Text(item.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ReliefTxType.entries.forEach { t ->
                            FilterChip(selected = txType == t, onClick = { txType = t }, label = { Text(t.label) })
                        }
                    }
                    OutlinedTextField(
                        value = beneficiary,
                        onValueChange = { beneficiary = it },
                        label = { Text(if (txType == ReliefTxType.DONATION_IN) "Donor / agency" else "Beneficiary household / barangay") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (txType == ReliefTxType.DISTRIBUTION) {
                        OutlinedTextField(
                            value = claimCode,
                            onValueChange = { claimCode = it },
                            label = { Text("QR / Household Claim Code (duplicate guarded)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PagadianReferenceData.barangays.take(8).forEach { b ->
                            FilterChip(selected = barangay == b.name, onClick = { barangay = b.name }, label = { Text(b.name) })
                        }
                    }
                    OutlinedTextField(value = qty, onValueChange = { qty = it.filter(Char::isDigit) }, label = { Text("Quantity (${item.unit})") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (beneficiary.isNotBlank()) {
                        onRecordReliefTx(txType, item, barangay, beneficiary, claimCode, qty.toIntOrNull() ?: 1, "")
                        txTargetItem = null
                    }
                }) { Text("Record") }
            },
            dismissButton = { TextButton(onClick = { txTargetItem = null }) { Text("Cancel") } }
        )
    }
}
