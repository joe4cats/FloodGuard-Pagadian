package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.data.*
import com.example.ui.components.*
import com.example.ui.theme.LocalEmergencyColors
import com.google.android.gms.location.LocationServices

@Composable
fun ReportsScreen(
    role: UserRole,
    currentUserId: String,
    incidentsState: UiState<List<Incident>>,
    unitsState: UiState<List<RescueUnit>>,
    aiTriageState: UiState<AiTriageResult>,
    isBusy: Boolean,
    pendingPin: Pair<Double, Double>?,
    openReportSheetTrigger: Boolean,
    onDismissReportSheetTrigger: () -> Unit,
    onRunAiTriage: (String, String, Int, List<String>, IncidentCategory) -> Unit,
    onResetAiTriage: () -> Unit,
    onSubmitIncident: (IncidentCategory, SeverityLevel, String, Double, Double, String, Int, List<String>, String?, Int, String?, String?, () -> Unit) -> Unit,
    onUpdateStatus: (String, IncidentStatus, String?) -> Unit,
    onDispatchUnit: (Incident, RescueUnit, String) -> Unit
) {
    var filterStatus by remember { mutableStateOf("ALL") }
    var onlyMine by remember { mutableStateOf(role == UserRole.RESIDENT) }
    var showCreateSheet by remember { mutableStateOf(false) }
    var dispatchTarget by remember { mutableStateOf<Incident?>(null) }
    var resolveTarget by remember { mutableStateOf<Incident?>(null) }

    LaunchedEffect(openReportSheetTrigger) {
        if (openReportSheetTrigger) {
            showCreateSheet = true
            onDismissReportSheetTrigger()
        }
    }

    LaunchedEffect(role) {
        onlyMine = (role == UserRole.RESIDENT)
    }

    val incidents = (incidentsState as? UiState.Success)?.data.orEmpty()
    val units = (unitsState as? UiState.Success)?.data.orEmpty()

    val filtered = remember(incidents, filterStatus, onlyMine, currentUserId) {
        incidents.filter { inc ->
            val mineOk = !onlyMine || inc.userId == currentUserId
            val statusOk = when (filterStatus) {
                "ACTIVE" -> IncidentStatus.fromRaw(inc.status) !in listOf(IncidentStatus.RESOLVED, IncidentStatus.DUPLICATE)
                "SUBMITTED" -> IncidentStatus.fromRaw(inc.status) == IncidentStatus.SUBMITTED
                "RESOLVED" -> IncidentStatus.fromRaw(inc.status) == IncidentStatus.RESOLVED
                else -> true
            }
            mineOk && statusOk
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Filters
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = onlyMine,
                    onClick = { onlyMine = !onlyMine },
                    label = { Text(if (onlyMine) "My Reports" else "All Pagadian") },
                    modifier = Modifier.testTag("filter_my_reports")
                )
                listOf("ALL" to "All", "ACTIVE" to "Active", "SUBMITTED" to "Needs Verify", "RESOLVED" to "Resolved").forEach { (key, label) ->
                    FilterChip(
                        selected = filterStatus == key,
                        onClick = { filterStatus = key },
                        label = { Text(label) }
                    )
                }
            }

            when (incidentsState) {
                is UiState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                is UiState.Error -> Box(Modifier.padding(16.dp)) { ErrorBanner(incidentsState.message) }
                is UiState.Success, UiState.Idle -> {
                    if (filtered.isEmpty()) {
                        Box(Modifier.padding(16.dp)) {
                            EmptyStateCard(
                                icon = Icons.Default.AssignmentLate,
                                title = "No matching incident reports",
                                message = "Submit a geotagged flood, stranded resident, landslide, or medical report to alert barangay and CDRRMO teams.",
                                actionLabel = "Report Emergency",
                                onAction = { showCreateSheet = true }
                            )
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 92.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(filtered, key = { it.id }) { inc ->
                                IncidentCard(
                                    incident = inc,
                                    role = role,
                                    onVerify = { onUpdateStatus(inc.id, IncidentStatus.VERIFIED, "Verified by ${role.shortLabel}") },
                                    onMarkDuplicate = { onUpdateStatus(inc.id, IncidentStatus.DUPLICATE, "Flagged as duplicate report") },
                                    onDispatch = { dispatchTarget = inc },
                                    onResolve = { resolveTarget = inc }
                                )
                            }
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { showCreateSheet = true },
            icon = { Icon(Icons.Default.AddAlert, null) },
            text = { Text("Report Emergency") },
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("reports_new_fab")
        )
    }

    if (showCreateSheet) {
        ReportIncidentSheet(
            initialPin = pendingPin,
            aiTriageState = aiTriageState,
            isBusy = isBusy,
            onDismiss = {
                onResetAiTriage()
                showCreateSheet = false
            },
            onRunAi = onRunAiTriage,
            onSubmit = { cat, sev, brgy, lat, lng, desc, affected, tags, photoLabel, score, rationale, dupId ->
                onSubmitIncident(cat, sev, brgy, lat, lng, desc, affected, tags, photoLabel, score, rationale, dupId) {
                    showCreateSheet = false
                }
            }
        )
    }

    dispatchTarget?.let { inc ->
        DispatchPickerDialog(
            incident = inc,
            units = units,
            onDismiss = { dispatchTarget = null },
            onSelectUnit = { unit, note ->
                onDispatchUnit(inc, unit, note)
                dispatchTarget = null
            }
        )
    }

    resolveTarget?.let { inc ->
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { resolveTarget = null },
            title = { Text("Close & After-Action Note") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Mark ${inc.barangay} case as Resolved. Add a brief after-action summary for reporting.")
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("After-action note") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateStatus(inc.id, IncidentStatus.RESOLVED, note.ifBlank { "Resolved by ${role.shortLabel}" })
                    resolveTarget = null
                }) { Text("Mark Resolved") }
            },
            dismissButton = {
                TextButton(onClick = { resolveTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun IncidentCard(
    incident: Incident,
    role: UserRole,
    onVerify: () -> Unit,
    onMarkDuplicate: () -> Unit,
    onDispatch: () -> Unit,
    onResolve: () -> Unit
) {
    val sev = SeverityLevel.fromRaw(incident.severity)
    val st = IncidentStatus.fromRaw(incident.status)
    val cat = IncidentCategory.fromRaw(incident.category)
    val (sevFg, sevBg) = severityColors(sev)
    val ec = LocalEmergencyColors.current

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusPill(sev.label, sevFg, sevBg, categoryIcon(cat))
                StatusPill(
                    st.label,
                    when (st) {
                        IncidentStatus.RESOLVED -> ec.safe
                        IncidentStatus.DUPLICATE -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.primary
                    },
                    when (st) {
                        IncidentStatus.RESOLVED -> ec.safeBg
                        IncidentStatus.DUPLICATE -> MaterialTheme.colorScheme.surfaceVariant
                        else -> MaterialTheme.colorScheme.primaryContainer
                    }
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "AI ${incident.aiPriorityScore}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Text(
                "${cat.label} • Brgy. ${incident.barangay}",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                incident.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${incident.affectedCount} affected", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "${String.format("%.4f", incident.latitude)}, ${String.format("%.4f", incident.longitude)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.weight(1f))
                Text(formatRelativeTime(incident.createdAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            if (incident.vulnerableTags.isNotEmpty() || !incident.photoLabel.isNullOrBlank()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    incident.vulnerableTags.forEach { raw ->
                        val tag = VulnerabilityTag.fromRaw(raw)?.label ?: raw
                        StatusPill(tag, ec.high, ec.highBg)
                    }
                    if (!incident.photoLabel.isNullOrBlank()) {
                        StatusPill("Photo attached", ec.info, ec.infoBg, Icons.Default.Image)
                    }
                }
            }

            if (!incident.duplicateOfId.isNullOrBlank() && st != IncidentStatus.DUPLICATE) {
                Surface(color = ec.moderateBg, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Possible duplicate of ${incident.duplicateOfId.take(10)} — review before dispatch.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ec.moderate,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }

            if (!incident.assignedUnitName.isNullOrBlank()) {
                Text(
                    "Assigned Unit: ${incident.assignedUnitName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (!incident.aiRationale.isNullOrBlank()) {
                Text(
                    "Decision support: ${incident.aiRationale}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!incident.afterActionNote.isNullOrBlank()) {
                Text(
                    "Note: ${incident.afterActionNote}",
                    style = MaterialTheme.typography.bodySmall,
                    color = ec.safe
                )
            }

            // Agency actions
            if (role != UserRole.RESIDENT && st != IncidentStatus.RESOLVED && st != IncidentStatus.DUPLICATE) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    if (st == IncidentStatus.SUBMITTED) {
                        FilledTonalButton(onClick = onVerify, modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(Icons.Default.Verified, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Verify")
                        }
                        OutlinedButton(onClick = onMarkDuplicate, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Duplicate")
                        }
                    }
                    if (incident.assignedUnitId.isNullOrBlank()) {
                        Button(onClick = onDispatch, modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(Icons.Default.DirectionsBoat, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Assign Unit")
                        }
                    }
                    OutlinedButton(onClick = onResolve, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Resolve")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("MissingPermission")
@Composable
private fun ReportIncidentSheet(
    initialPin: Pair<Double, Double>?,
    aiTriageState: UiState<AiTriageResult>,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onRunAi: (String, String, Int, List<String>, IncidentCategory) -> Unit,
    onSubmit: (IncidentCategory, SeverityLevel, String, Double, Double, String, Int, List<String>, String?, Int, String?, String?) -> Unit
) {
    val context = LocalContext.current
    val nearest = initialPin?.let { PagadianReferenceData.nearestBarangay(it.first, it.second) }

    var category by remember { mutableStateOf(IncidentCategory.FLOOD) }
    var severity by remember { mutableStateOf(SeverityLevel.HIGH) }
    var barangay by remember { mutableStateOf(nearest?.name ?: "Balangasan") }
    var lat by remember { mutableDoubleStateOf(initialPin?.first ?: 7.8265) }
    var lng by remember { mutableDoubleStateOf(initialPin?.second ?: 123.4352) }
    var description by remember { mutableStateOf("") }
    var affectedText by remember { mutableStateOf("4") }
    var selectedTags by remember { mutableStateOf(setOf<String>()) }
    var pickedPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var gpsStatus by remember { mutableStateOf(if (initialPin != null) "Map pin selected" else "Using barangay center") }
    var formError by remember { mutableStateOf<String?>(null) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        pickedPhotoUri = uri
    }

    val fetchLocation = {
        val fused = LocationServices.getFusedLocationProviderClient(context)
        fused.lastLocation.addOnSuccessListener { loc ->
            if (loc != null && loc.latitude in 7.6..8.1 && loc.longitude in 123.2..123.7) {
                lat = loc.latitude
                lng = loc.longitude
                barangay = PagadianReferenceData.nearestBarangay(lat, lng).name
                gpsStatus = "GPS lock acquired"
            } else {
                gpsStatus = "Outside Pagadian or no fix — using selected barangay"
            }
        }.addOnFailureListener {
            gpsStatus = "GPS unavailable — using selected barangay"
        }
    }

    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) fetchLocation() else gpsStatus = "Location denied — manual barangay pin used"
    }

    val aiResult = (aiTriageState as? UiState.Success)?.data
    LaunchedEffect(aiResult) {
        if (aiResult != null) {
            category = aiResult.suggestedCategory
            severity = aiResult.suggestedSeverity
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Report Flood Emergency", style = MaterialTheme.typography.headlineSmall)

            // Category chips
            Text("Incident Category", style = MaterialTheme.typography.titleSmall)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IncidentCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { category = cat },
                        label = { Text(cat.label) }
                    )
                }
            }

            // Severity chips
            Text("Severity Level", style = MaterialTheme.typography.titleSmall)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SeverityLevel.entries.forEach { sev ->
                    FilterChip(
                        selected = severity == sev,
                        onClick = { severity = sev },
                        label = { Text(sev.label) }
                    )
                }
            }

            // Barangay picker
            Text("Barangay", style = MaterialTheme.typography.titleSmall)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PagadianReferenceData.barangays.forEach { b ->
                    FilterChip(
                        selected = barangay == b.name,
                        onClick = {
                            barangay = b.name
                            lat = b.latitude
                            lng = b.longitude
                            gpsStatus = "Centered on Brgy. ${b.name}"
                        },
                        label = { Text(b.name) }
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                        if (fine) fetchLocation()
                        else locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.GpsFixed, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Use GPS")
                }
                Column {
                    Text(gpsStatus, style = MaterialTheme.typography.bodySmall)
                    Text("${String.format("%.4f", lat)}°N, ${String.format("%.4f", lng)}°E", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            OutlinedTextField(
                value = description,
                onValueChange = { description = it; formError = null },
                label = { Text("Situation details (water depth, landmarks, needs)") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth().testTag("report_description_input")
            )

            OutlinedTextField(
                value = affectedText,
                onValueChange = { affectedText = it.filter { ch -> ch.isDigit() } },
                label = { Text("Estimated affected residents") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text("Vulnerable persons present", style = MaterialTheme.typography.titleSmall)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                VulnerabilityTag.entries.forEach { tag ->
                    val active = tag.name in selectedTags
                    FilterChip(
                        selected = active,
                        onClick = {
                            selectedTags = if (active) selectedTags - tag.name else selectedTags + tag.name
                        },
                        label = { Text(tag.label) }
                    )
                }
            }

            // Zero-permission Photo Picker
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.AddAPhoto, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (pickedPhotoUri == null) "Attach Photo" else "Change Photo")
                }
                if (pickedPhotoUri != null) {
                    AsyncImage(
                        model = pickedPhotoUri,
                        contentDescription = "Selected incident photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(10.dp))
                    )
                }
            }

            // AI-Assisted Triage & Duplicate Check
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AutoAwesome, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("AI Risk & Duplicate Check", style = MaterialTheme.typography.titleSmall)
                        }
                        FilledTonalButton(
                            onClick = {
                                onRunAi(
                                    barangay,
                                    description,
                                    affectedText.toIntOrNull() ?: 0,
                                    selectedTags.toList(),
                                    category
                                )
                            },
                            enabled = aiTriageState !is UiState.Loading,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("run_ai_triage_button")
                        ) {
                            Text(if (aiTriageState is UiState.Loading) "Analyzing…" else "Run Triage")
                        }
                    }

                    when (aiTriageState) {
                        is UiState.Loading -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        is UiState.Error -> Text(aiTriageState.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        is UiState.Success -> {
                            val r = aiTriageState.data
                            Text("Priority Score: ${r.priorityScore}/100 • Suggested: ${r.suggestedSeverity.label} ${r.suggestedCategory.label}", style = MaterialTheme.typography.labelLarge)
                            Text(r.rationale, style = MaterialTheme.typography.bodySmall)
                            if (!r.likelyDuplicateId.isNullOrBlank()) {
                                Text("Possible Duplicate: ${r.likelyDuplicateId} (${r.duplicateReason.orEmpty()})", style = MaterialTheme.typography.bodySmall, color = LocalEmergencyColors.current.moderate, fontWeight = FontWeight.SemiBold)
                            }
                            if (!r.recommendedUnitName.isNullOrBlank()) {
                                Text("Suggested Responder: ${r.recommendedUnitName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            }
                            Text("Decision support only — verified by Barangay/CDRRMO.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        UiState.Idle -> Text(
                            "Optional Gemini assessment checks urgency, nearby duplicates, and recommended responders.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (formError != null) {
                ErrorBanner(formError!!)
            }

            Button(
                onClick = {
                    if (description.trim().length < 3) {
                        formError = "Please describe the incident (at least 3 characters)."
                        return@Button
                    }
                    val affected = affectedText.toIntOrNull() ?: 0
                    val defaultScore = (severity.weight * 18 + (selectedTags.size * 6) + (affected.coerceAtMost(20))).coerceIn(10, 95)
                    onSubmit(
                        category,
                        severity,
                        barangay,
                        lat,
                        lng,
                        description,
                        affected,
                        selectedTags.toList(),
                        pickedPhotoUri?.lastPathSegment?.take(200),
                        aiResult?.priorityScore ?: defaultScore,
                        aiResult?.rationale,
                        aiResult?.likelyDuplicateId
                    )
                },
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("submit_incident_button")
            ) {
                Text(if (isBusy) "Submitting…" else "Submit Incident Report")
            }
        }
    }
}

@Composable
private fun DispatchPickerDialog(
    incident: Incident,
    units: List<RescueUnit>,
    onDismiss: () -> Unit,
    onSelectUnit: (RescueUnit, String) -> Unit
) {
    var notes by remember { mutableStateOf("Proceed to Brgy. ${incident.barangay}") }
    val sorted = remember(units, incident) {
        units.sortedBy {
            val avail = if (RescueUnitStatus.fromRaw(it.status) == RescueUnitStatus.AVAILABLE) 0 else 1
            avail * 1000.0 + PagadianReferenceData.distanceKm(incident.latitude, incident.longitude, it.latitude, it.longitude)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Assign Rescue Resource") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Dispatch instructions") },
                    modifier = Modifier.fillMaxWidth()
                )
                if (sorted.isEmpty()) {
                    Text("No rescue units registered yet. Add one under Ops → Rescue.")
                } else {
                    sorted.take(6).forEach { unit ->
                        val avail = RescueUnitStatus.fromRaw(unit.status) == RescueUnitStatus.AVAILABLE
                        val km = PagadianReferenceData.distanceKm(incident.latitude, incident.longitude, unit.latitude, unit.longitude)
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = if (avail) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clickable(enabled = avail) { onSelectUnit(unit, notes) }
                        ) {
                            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(unit.name, style = MaterialTheme.typography.titleSmall)
                                    Text("${RescueUnitType.fromRaw(unit.unitType).label} • ${String.format("%.1f", km)} km • ${unit.baseBarangay}", style = MaterialTheme.typography.bodySmall)
                                }
                                Text(
                                    if (avail) "Assign" else RescueUnitStatus.fromRaw(unit.status).label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (avail) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
