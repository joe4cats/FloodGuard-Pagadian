package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.*
import com.example.ui.components.*
import com.example.ui.theme.LocalEmergencyColors

@Composable
fun AlertsPreparednessScreen(
    role: UserRole,
    currentUserId: String,
    alertsState: UiState<List<EmergencyAlert>>,
    profileState: UiState<UserProfile?>,
    onPublishAlert: (String, String, AlertLevel, String) -> Unit,
    onAcknowledgeAlert: (EmergencyAlert) -> Unit,
    onToggleChecklist: (String) -> Unit,
    onToggleDrill: (String) -> Unit
) {
    var subTab by remember { mutableIntStateOf(0) }
    Column(modifier = Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = subTab) {
            Tab(
                selected = subTab == 0,
                onClick = { subTab = 0 },
                text = { Text("Advisories") },
                modifier = Modifier.testTag("alerts_tab_advisories")
            )
            Tab(
                selected = subTab == 1,
                onClick = { subTab = 1 },
                text = { Text("Preparedness") },
                modifier = Modifier.testTag("alerts_tab_preparedness")
            )
        }
        when (subTab) {
            0 -> AdvisoriesTab(role, currentUserId, alertsState, onPublishAlert, onAcknowledgeAlert)
            else -> PreparednessTab(profileState, onToggleChecklist, onToggleDrill)
        }
    }
}

@Composable
private fun AdvisoriesTab(
    role: UserRole,
    currentUserId: String,
    alertsState: UiState<List<EmergencyAlert>>,
    onPublishAlert: (String, String, AlertLevel, String) -> Unit,
    onAcknowledgeAlert: (EmergencyAlert) -> Unit
) {
    val context = LocalContext.current
    val alerts = (alertsState as? UiState.Success)?.data.orEmpty()
    var showComposer by remember { mutableStateOf(false) }
    var showHotlines by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            SectionHeader(
                title = "Official Warnings & Notices",
                subtitle = "Barangay & city-wide in-app broadcast feed",
                actionLabel = if (role != UserRole.RESIDENT) "+ Broadcast" else "Hotlines",
                onAction = { if (role != UserRole.RESIDENT) showComposer = true else showHotlines = true }
            )
        }

        item {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.PhoneInTalk, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "24/7 Pagadian CDRRMO & Rescue Hotlines",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(onClick = { showHotlines = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Call")
                    }
                }
            }
        }

        if (alerts.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Campaign,
                    title = "No active emergency notices",
                    message = "When CDRRMO or barangay officials publish pre-warnings, evacuation orders, or road closures, they appear here in real time.",
                    actionLabel = if (role != UserRole.RESIDENT) "Publish Advisory" else null,
                    onAction = { showComposer = true }
                )
            }
        } else {
            items(alerts, key = { it.id }) { alert ->
                val level = AlertLevel.fromRaw(alert.level)
                val (fg, bg) = alertColors(level)
                val acked = currentUserId in alert.acknowledgedByUids
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, fg.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusPill(level.label, fg, bg, Icons.Default.Campaign)
                            StatusPill(alert.scope, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                            Spacer(Modifier.weight(1f))
                            Text(formatRelativeTime(alert.createdAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(alert.title, style = MaterialTheme.typography.titleMedium)
                        Text(alert.message, style = MaterialTheme.typography.bodyMedium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Issued by ${alert.issuedByName} • ${alert.acknowledgedByUids.size} acknowledged",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            if (acked) {
                                StatusPill("Acknowledged", LocalEmergencyColors.current.safe, LocalEmergencyColors.current.safeBg, Icons.Default.Check)
                            } else {
                                FilledTonalButton(
                                    onClick = { onAcknowledgeAlert(alert) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Acknowledge")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showComposer) {
        var title by remember { mutableStateOf("") }
        var message by remember { mutableStateOf("") }
        var level by remember { mutableStateOf(AlertLevel.PRE_WARNING) }
        var scope by remember { mutableStateOf("City-Wide") }
        AlertDialog(
            onDismissRequest = { showComposer = false },
            title = { Text("Broadcast Emergency Notice") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AlertLevel.entries.forEach { lv ->
                            FilterChip(selected = level == lv, onClick = { level = lv }, label = { Text(lv.label) })
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (listOf("City-Wide") + PagadianReferenceData.barangays.map { it.name }).take(9).forEach { sc ->
                            FilterChip(selected = scope == sc, onClick = { scope = sc }, label = { Text(sc) })
                        }
                    }
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Headline") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = message, onValueChange = { message = it }, label = { Text("Actionable safety instructions") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (title.trim().length >= 3 && message.trim().length >= 5) {
                        onPublishAlert(title, message, level, scope)
                        showComposer = false
                    }
                }) { Text("Broadcast") }
            },
            dismissButton = { TextButton(onClick = { showComposer = false }) { Text("Cancel") } }
        )
    }

    if (showHotlines) {
        HotlineDialog(context = context, onDismiss = { showHotlines = false })
    }
}

@Composable
private fun PreparednessTab(
    profileState: UiState<UserProfile?>,
    onToggleChecklist: (String) -> Unit,
    onToggleDrill: (String) -> Unit
) {
    val profile = (profileState as? UiState.Success)?.data
    val done = profile?.checklistDone.orEmpty().toSet()
    val drills = profile?.registeredDrills.orEmpty().toSet()
    val ec = LocalEmergencyColors.current
    val pct = done.size.toFloat() / PagadianReferenceData.checklistItems.size.coerceAtLeast(1).toFloat()

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Image(
                        painter = painterResource(id = R.drawable.img_preparedness_banner),
                        contentDescription = "Emergency go-bag and safe hilltop evacuation route illustration",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(155.dp)
                    )
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Household Flood Readiness", style = MaterialTheme.typography.titleLarge)
                        Text("${done.size} of ${PagadianReferenceData.checklistItems.size} essentials packed • Synced to your account", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LinearProgressIndicator(
                            progress = { pct },
                            color = ec.safe,
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                        )
                    }
                }
            }
        }

        item { SectionHeader(title = "72-Hour Emergency Checklist") }
        items(PagadianReferenceData.checklistItems, key = { it.id }) { item ->
            val checked = item.id in done
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = { onToggleChecklist(item.id) }
                    )
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(item.label, style = MaterialTheme.typography.bodyMedium, fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal)
                        Text(item.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            SectionHeader(title = "Safe & Caution Routes", subtitle = "Live road advisories across Pagadian City")
        }
        items(PagadianReferenceData.roadSegments) { road ->
            val (fg, bg) = when (road.status) {
                RouteStatus.PASSABLE -> ec.safe to ec.safeBg
                RouteStatus.CAUTION -> ec.high to ec.highBg
                RouteStatus.BLOCKED -> ec.critical to ec.criticalBg
            }
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(road.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    StatusPill(road.status.label, fg, bg)
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            SectionHeader(title = "Flood Preparedness Guides")
        }
        items(PagadianReferenceData.guides, key = { it.id }) { guide ->
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusPill(guide.phase, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                    Text(guide.title, style = MaterialTheme.typography.titleMedium)
                    Text(guide.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    guide.steps.forEachIndexed { idx, step ->
                        Text("${idx + 1}. $step", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            SectionHeader(title = "Community Drills & Training")
        }
        items(PagadianReferenceData.trainingDrills, key = { it.id }) { drill ->
            val joined = drill.id in drills
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(drill.title, style = MaterialTheme.typography.titleSmall)
                        Text("${drill.barangay} • ${drill.schedule}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(drill.leadAgency, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    if (joined) {
                        OutlinedButton(onClick = { onToggleDrill(drill.id) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Registered")
                        }
                    } else {
                        Button(onClick = { onToggleDrill(drill.id) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Register")
                        }
                    }
                }
            }
        }
    }
}
