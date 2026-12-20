package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.*
import com.example.ui.components.*
import com.example.ui.theme.LocalEmergencyColors
import com.example.viewmodel.AiStreamState

@Composable
fun InsightsAuditScreen(
    role: UserRole,
    incidentsState: UiState<List<Incident>>,
    unitsState: UiState<List<RescueUnit>>,
    centersState: UiState<List<EvacuationCenter>>,
    reliefTxState: UiState<List<ReliefTransaction>>,
    auditState: UiState<List<AuditLog>>,
    aiOutlookState: AiStreamState,
    onGenerateAiOutlook: () -> Unit,
    onBuildExportReport: () -> String
) {
    val context = LocalContext.current
    val incidents = (incidentsState as? UiState.Success)?.data.orEmpty()
    val units = (unitsState as? UiState.Success)?.data.orEmpty()
    val centers = (centersState as? UiState.Success)?.data.orEmpty()
    val reliefTxs = (reliefTxState as? UiState.Success)?.data.orEmpty()
    val logs = (auditState as? UiState.Success)?.data.orEmpty()
    val ec = LocalEmergencyColors.current

    val totalAffected = incidents.sumOf { it.affectedCount }
    val resolved = incidents.count { IncidentStatus.fromRaw(it.status) == IncidentStatus.RESOLVED }
    val evacOcc = centers.sumOf { it.occupancy }
    val reliefDist = reliefTxs.filter { ReliefTxType.fromRaw(it.txType) == ReliefTxType.DISTRIBUTION }.sumOf { it.quantity }
    val barangayCounts = incidents.groupBy { it.barangay }.mapValues { it.value.size }.entries.sortedByDescending { it.value }
    val maxBrgyCount = (barangayCounts.maxOfOrNull { it.value } ?: 1).coerceAtLeast(1)

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            SectionHeader(
                title = "Disaster Analytics & Reporting",
                subtitle = "Real-time Pagadian City operational metrics",
                actionLabel = "Export",
                onAction = {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "FloodGuard Pagadian Situation Report")
                        putExtra(Intent.EXTRA_TEXT, onBuildExportReport())
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Share Situation Report"))
                }
            )
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                KpiTile("Incidents", "${incidents.size}", MaterialTheme.colorScheme.primary, Icons.Default.Warning, Modifier.weight(1f))
                KpiTile("Affected", "$totalAffected", ec.high, Icons.Default.Groups, Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                KpiTile("Resolved", "$resolved", ec.safe, Icons.Default.TaskAlt, Modifier.weight(1f))
                KpiTile("Evacuees", "$evacOcc", MaterialTheme.colorScheme.secondary, Icons.Default.NightShelter, Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                KpiTile("Avail Units", "${units.count { RescueUnitStatus.fromRaw(it.status) == RescueUnitStatus.AVAILABLE }}/${units.size}", ec.info, Icons.Default.DirectionsBoat, Modifier.weight(1f))
                KpiTile("Relief Out", "$reliefDist", ec.moderate, Icons.Default.Inventory2, Modifier.weight(1f))
            }
        }

        // AI Flood Risk Decision-Support Brief
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.AutoAwesome, null, tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("AI Flood Risk Brief", style = MaterialTheme.typography.titleMedium)
                            Text("Decision support • Not automated orders", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        FilledTonalButton(
                            onClick = onGenerateAiOutlook,
                            enabled = aiOutlookState !is AiStreamState.Loading && aiOutlookState !is AiStreamState.Streaming,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("generate_ai_outlook_button")
                        ) {
                            Text(if (aiOutlookState is AiStreamState.Loading) "Thinking…" else "Analyze")
                        }
                    }

                    when (aiOutlookState) {
                        is AiStreamState.Idle -> Text(
                            "Tap Analyze for a live Gemini summary of high-risk Pagadian barangays, responder gaps, and relief readiness.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        is AiStreamState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        is AiStreamState.Streaming -> Text(aiOutlookState.text, style = MaterialTheme.typography.bodyMedium)
                        is AiStreamState.Success -> Text(aiOutlookState.text, style = MaterialTheme.typography.bodyMedium)
                        is AiStreamState.Error -> ErrorBanner(aiOutlookState.message)
                    }
                }
            }
        }

        // Severity Breakdown Bars
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Reports by Severity", style = MaterialTheme.typography.titleMedium)
                    val total = incidents.size.coerceAtLeast(1)
                    SeverityLevel.entries.reversed().forEach { sev ->
                        val count = incidents.count { SeverityLevel.fromRaw(it.severity) == sev }
                        val (fg, _) = severityColors(sev)
                        BarRow(sev.label, count, count.toFloat() / total.toFloat(), fg)
                    }
                }
            }
        }

        // Barangay Flood Frequency Bars
        if (barangayCounts.isNotEmpty()) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Flood Frequency by Barangay", style = MaterialTheme.typography.titleMedium)
                        barangayCounts.take(6).forEach { (brgy, count) ->
                            BarRow(brgy, count, count.toFloat() / maxBrgyCount.toFloat(), MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }

        // Append-only Audit Log
        item {
            Spacer(Modifier.height(4.dp))
            SectionHeader(
                title = "Immutable Audit Trail",
                subtitle = "Recent actions recorded across agencies (${logs.size})"
            )
        }
        if (logs.isEmpty()) {
            item {
                Text("No audit entries yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            items(logs.take(15), key = { it.id }) { log ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(log.actionType, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text("${log.actorRole} • ${formatRelativeTime(log.createdAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(log.summary, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun BarRow(label: String, count: Int, fraction: Float, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text("$count", style = MaterialTheme.typography.labelLarge, color = color)
        }
        LinearProgressIndicator(
            progress = { fraction.coerceIn(0f, 1f) },
            color = color,
            trackColor = color.copy(alpha = 0.14f),
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
        )
    }
}
