package com.example.ui.screens

import android.graphics.Paint
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.*
import com.example.ui.components.*
import com.example.ui.theme.*
import kotlin.math.hypot

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SituationMapScreen(
    role: UserRole,
    incidentsState: UiState<List<Incident>>,
    centersState: UiState<List<EvacuationCenter>>,
    unitsState: UiState<List<RescueUnit>>,
    alertsState: UiState<List<EmergencyAlert>>,
    onReportAtPin: (Pair<Double, Double>) -> Unit,
    onVerifyIncident: (String) -> Unit,
    onDispatchUnit: (Incident, RescueUnit, String) -> Unit,
    onLoadDrillData: () -> Unit,
    isBusy: Boolean
) {
    val incidents = (incidentsState as? UiState.Success)?.data.orEmpty()
    val centers = (centersState as? UiState.Success)?.data.orEmpty()
    val units = (unitsState as? UiState.Success)?.data.orEmpty()
    val alerts = (alertsState as? UiState.Success)?.data.orEmpty()

    var showIncidents by remember { mutableStateOf(true) }
    var showRiskZones by remember { mutableStateOf(true) }
    var showCenters by remember { mutableStateOf(true) }
    var showUnits by remember { mutableStateOf(true) }
    var showRoads by remember { mutableStateOf(true) }
    var showWeather by remember { mutableStateOf(true) }
    var pinMode by remember { mutableStateOf(false) }

    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }

    var selectedIncident by remember { mutableStateOf<Incident?>(null) }
    var selectedCenter by remember { mutableStateOf<EvacuationCenter?>(null) }
    var selectedUnit by remember { mutableStateOf<RescueUnit?>(null) }

    val pulseTransition = rememberInfiniteTransition(label = "pinPulse")
    val pulse by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing)),
        label = "pulseVal"
    )

    val emergencyColors = LocalEmergencyColors.current
    val isDark = emergencyColors.isDark
    val landColor = if (isDark) MapLandDark else MapLandBase
    val contourColor = if (isDark) Color(0xFF28413C) else MapHillContour
    val labelInk = if (isDark) Color(0xFFD9E6EE) else SlateInk

    val activeIncidents = remember(incidents) {
        incidents.filter {
            val st = IncidentStatus.fromRaw(it.status)
            st != IncidentStatus.RESOLVED && st != IncidentStatus.DUPLICATE
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Interactive Pagadian City Flood Situation Canvas
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val canvasWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            val canvasHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

            fun project(lat: Double, lng: Double): Offset {
                val nx = ((lng - PagadianReferenceData.MIN_LNG) /
                    (PagadianReferenceData.MAX_LNG - PagadianReferenceData.MIN_LNG)).toFloat()
                val ny = (1.0 - (lat - PagadianReferenceData.MIN_LAT) /
                    (PagadianReferenceData.MAX_LAT - PagadianReferenceData.MIN_LAT)).toFloat()
                val cx = canvasWidthPx / 2f
                val cy = canvasHeightPx / 2f
                return Offset(
                    x = cx + (nx * canvasWidthPx - cx) * zoom + pan.x,
                    y = cy + (ny * canvasHeightPx - cy) * zoom + pan.y
                )
            }

            fun unproject(point: Offset): Pair<Double, Double> {
                val cx = canvasWidthPx / 2f
                val cy = canvasHeightPx / 2f
                val nx = ((point.x - pan.x - cx) / zoom + cx) / canvasWidthPx
                val ny = ((point.y - pan.y - cy) / zoom + cy) / canvasHeightPx
                val lng = (PagadianReferenceData.MIN_LNG + nx * (PagadianReferenceData.MAX_LNG - PagadianReferenceData.MIN_LNG))
                    .coerceIn(7.6, 123.7)
                val lat = (PagadianReferenceData.MAX_LAT - ny * (PagadianReferenceData.MAX_LAT - PagadianReferenceData.MIN_LAT))
                    .coerceIn(PagadianReferenceData.MIN_LAT, PagadianReferenceData.MAX_LAT)
                return lat to lng.coerceIn(PagadianReferenceData.MIN_LNG, PagadianReferenceData.MAX_LNG)
            }

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("pagadian_disaster_map")
                    .pointerInput(Unit) {
                        detectTransformGestures { _, panChange, zoomChange, _ ->
                            val newZoom = (zoom * zoomChange).coerceIn(0.85f, 3.2f)
                            zoom = newZoom
                            pan = Offset(
                                (pan.x + panChange.x).coerceIn(-canvasWidthPx * 0.6f * newZoom, canvasWidthPx * 0.6f * newZoom),
                                (pan.y + panChange.y).coerceIn(-canvasHeightPx * 0.6f * newZoom, canvasHeightPx * 0.6f * newZoom)
                            )
                        }
                    }
                    .pointerInput(pinMode, activeIncidents, centers, units, zoom, pan) {
                        detectTapGestures { tap ->
                            if (pinMode) {
                                pinMode = false
                                onReportAtPin(unproject(tap))
                                return@detectTapGestures
                            }
                            if (showIncidents) {
                                val hitInc = activeIncidents.minByOrNull { inc ->
                                    val p = project(inc.latitude, inc.longitude)
                                    hypot(tap.x - p.x, tap.y - p.y)
                                }?.takeIf { inc ->
                                    val p = project(inc.latitude, inc.longitude)
                                    hypot(tap.x - p.x, tap.y - p.y) <= 52f
                                }
                                if (hitInc != null) {
                                    selectedIncident = hitInc
                                    return@detectTapGestures
                                }
                            }
                            if (showCenters) {
                                val hitCenter = centers.minByOrNull { c ->
                                    val p = project(c.latitude, c.longitude)
                                    hypot(tap.x - p.x, tap.y - p.y)
                                }?.takeIf { c ->
                                    val p = project(c.latitude, c.longitude)
                                    hypot(tap.x - p.x, tap.y - p.y) <= 46f
                                }
                                if (hitCenter != null) {
                                    selectedCenter = hitCenter
                                    return@detectTapGestures
                                }
                            }
                            if (showUnits) {
                                val hitUnit = units.minByOrNull { u ->
                                    val p = project(u.latitude, u.longitude)
                                    hypot(tap.x - p.x, tap.y - p.y)
                                }?.takeIf { u ->
                                    val p = project(u.latitude, u.longitude)
                                    hypot(tap.x - p.x, tap.y - p.y) <= 42f
                                }
                                if (hitUnit != null) {
                                    selectedUnit = hitUnit
                                    return@detectTapGestures
                                }
                            }
                        }
                    }
            ) {
                // 1. Base land fill
                drawRect(color = landColor)

                // 2. Topographic grid lines & contour ridges (Pagadian elevated hills)
                val gridPaint = Stroke(width = 1f)
                for (i in 1..6) {
                    val y = size.height * i / 7f
                    drawLine(contourColor.copy(alpha = 0.45f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    val x = size.width * i / 7f
                    drawLine(contourColor.copy(alpha = 0.45f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                }
                val hillContour = Path().apply {
                    moveTo(project(7.856, 123.405).x, project(7.856, 123.405).y)
                    cubicTo(
                        project(7.848, 123.425).x, project(7.848, 123.425).y,
                        project(7.842, 123.450).x, project(7.842, 123.450).y,
                        project(7.858, 123.475).x, project(7.858, 123.475).y
                    )
                }
                drawPath(hillContour, contourColor, style = Stroke(width = 2.5f * zoom))

                // 3. Illana Bay coastline (southern edge of Pagadian)
                val bayPath = Path().apply {
                    val p0 = project(7.805, 123.405)
                    val p1 = project(7.813, 123.418)
                    val p2 = project(7.816, 123.431)
                    val p3 = project(7.821, 123.442)
                    val p4 = project(7.822, 123.456)
                    val p5 = project(7.817, 123.475)
                    val p6 = project(7.805, 123.475)
                    moveTo(p0.x, p0.y)
                    lineTo(p1.x, p1.y)
                    lineTo(p2.x, p2.y)
                    lineTo(p3.x, p3.y)
                    lineTo(p4.x, p4.y)
                    lineTo(p5.x, p5.y)
                    lineTo(p6.x, p6.y)
                    close()
                }
                drawPath(
                    bayPath,
                    Brush.verticalGradient(listOf(MapBayWater, MapBayDeep))
                )

                // 4. Balangasan River & Labangan Basin tributaries
                val balangasanRiver = Path().apply {
                    val r0 = project(7.845, 123.422)
                    val r1 = project(7.835, 123.430)
                    val r2 = project(7.827, 123.435)
                    val r3 = project(7.819, 123.437)
                    moveTo(r0.x, r0.y)
                    quadraticTo(r1.x, r1.y, r2.x, r2.y)
                    lineTo(r3.x, r3.y)
                }
                drawPath(balangasanRiver, Color(0xFF38BDF8).copy(alpha = 0.72f), style = Stroke(width = 7f * zoom, cap = StrokeCap.Round))

                val labanganRiver = Path().apply {
                    val l0 = project(7.865, 123.462)
                    val l1 = project(7.852, 123.457)
                    val l2 = project(7.836, 123.460)
                    val l3 = project(7.819, 123.465)
                    moveTo(l0.x, l0.y)
                    quadraticTo(l1.x, l1.y, l2.x, l2.y)
                    lineTo(l3.x, l3.y)
                }
                drawPath(labanganRiver, Color(0xFF38BDF8).copy(alpha = 0.65f), style = Stroke(width = 6f * zoom, cap = StrokeCap.Round))

                // 5. Flood-risk zone halos
                if (showRiskZones) {
                    PagadianReferenceData.barangays.forEach { brgy ->
                        val p = project(brgy.latitude, brgy.longitude)
                        val zoneColor = when (brgy.riskLevel) {
                            SeverityLevel.CRITICAL -> CriticalCrimson
                            SeverityLevel.HIGH -> HighAmber
                            SeverityLevel.MODERATE -> Color(0xFF0284C7)
                            SeverityLevel.LOW -> SafeEmerald
                        }
                        val radius = when (brgy.riskLevel) {
                            SeverityLevel.CRITICAL -> 46f * zoom
                            SeverityLevel.HIGH -> 38f * zoom
                            SeverityLevel.MODERATE -> 28f * zoom
                            SeverityLevel.LOW -> 22f * zoom
                        }
                        drawCircle(color = zoneColor.copy(alpha = 0.14f), radius = radius, center = p)
                        drawCircle(
                            color = zoneColor.copy(alpha = 0.36f),
                            radius = radius,
                            center = p,
                            style = Stroke(width = 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
                        )
                    }
                }

                // 6. Road accessibility indicators
                if (showRoads) {
                    PagadianReferenceData.roadSegments.forEach { road ->
                        val s = project(road.startLat, road.startLng)
                        val e = project(road.endLat, road.endLng)
                        val rc = when (road.status) {
                            RouteStatus.PASSABLE -> MapRoadSafe
                            RouteStatus.CAUTION -> MapRoadCaution
                            RouteStatus.BLOCKED -> MapRoadClosed
                        }
                        drawLine(
                            color = rc.copy(alpha = 0.9f),
                            start = s,
                            end = e,
                            strokeWidth = (if (road.status == RouteStatus.BLOCKED) 5f else 3.5f) * zoom,
                            cap = StrokeCap.Round,
                            pathEffect = if (road.status == RouteStatus.BLOCKED)
                                PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null
                        )
                    }
                }

                // 7. Weather / rainfall warning overlay
                if (showWeather) {
                    val rainCenter = project(7.832, 123.440)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x331D4ED8), Color(0x1838BDF8), Color.Transparent),
                            center = rainCenter,
                            radius = 190f * zoom
                        ),
                        center = rainCenter,
                        radius = 190f * zoom
                    )
                }

                // 8. Barangay labels
                val textPaint = Paint().apply {
                    isAntiAlias = true
                    color = labelInk.toArgb()
                    textSize = (24f * zoom.coerceIn(0.85f, 1.35f))
                    textAlign = Paint.Align.CENTER
                    isFakeBoldText = true
                }
                val bayLabelPaint = Paint().apply {
                    isAntiAlias = true
                    color = Color.White.copy(alpha = 0.85f).toArgb()
                    textSize = 26f
                    textAlign = Paint.Align.CENTER
                    isFakeBoldText = true
                }
                PagadianReferenceData.barangays.forEach { brgy ->
                    val p = project(brgy.latitude, brgy.longitude)
                    drawContext.canvas.nativeCanvas.drawText(brgy.name, p.x, p.y - 12f * zoom, textPaint)
                }
                val bayTextPos = project(7.809, 123.440)
                drawContext.canvas.nativeCanvas.drawText("ILLANA BAY", bayTextPos.x, bayTextPos.y, bayLabelPaint)

                // 9. Evacuation center pins (emerald squares/diamonds)
                if (showCenters) {
                    centers.forEach { c ->
                        val p = project(c.latitude, c.longitude)
                        val color = when (CenterStatus.fromRaw(c.status)) {
                            CenterStatus.FULL -> CriticalCrimson
                            CenterStatus.NEAR_FULL -> HighAmber
                            else -> SafeEmerald
                        }
                        drawCircle(color = Color.White, radius = 14f, center = p)
                        drawCircle(color = color, radius = 10f, center = p)
                    }
                }

                // 10. Rescue unit beacons (teal rings)
                if (showUnits) {
                    units.forEach { u ->
                        val p = project(u.latitude, u.longitude)
                        val uc = when (RescueUnitStatus.fromRaw(u.status)) {
                            RescueUnitStatus.AVAILABLE -> SeaTealPrimary
                            RescueUnitStatus.DISPATCHED -> InfoIndigo
                            RescueUnitStatus.MAINTENANCE -> Color(0xFF64748B)
                        }
                        drawCircle(color = Color.White, radius = 12f, center = p)
                        drawCircle(color = uc, radius = 9f, center = p)
                        drawCircle(color = Color.White, radius = 3.5f, center = p)
                    }
                }

                // 11. Active incident pins with pulsing halo for Critical/High
                if (showIncidents) {
                    activeIncidents.forEach { inc ->
                        val p = project(inc.latitude, inc.longitude)
                        val sev = SeverityLevel.fromRaw(inc.severity)
                        val color = when (sev) {
                            SeverityLevel.CRITICAL -> CriticalCrimson
                            SeverityLevel.HIGH -> HighAmber
                            SeverityLevel.MODERATE -> ModerateOchre
                            SeverityLevel.LOW -> RescueCyanSecondary
                        }
                        if (sev == SeverityLevel.CRITICAL || sev == SeverityLevel.HIGH) {
                            drawCircle(
                                color = color.copy(alpha = (1f - pulse) * 0.45f),
                                radius = 16f + pulse * 30f,
                                center = p
                            )
                        }
                        drawCircle(color = Color.White, radius = 17f, center = p)
                        drawCircle(color = color, radius = 13f, center = p)
                    }
                }
            }
        }

        // Top floating alert banner + filter chips
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, start = 12.dp, end = 12.dp)
                .align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val topAlert = alerts.firstOrNull()
            if (topAlert != null) {
                val (fg, bg) = alertColors(AlertLevel.fromRaw(topAlert.level))
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = bg.copy(alpha = 0.96f),
                    border = BorderStroke(1.dp, fg.copy(alpha = 0.35f)),
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Campaign, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${AlertLevel.fromRaw(topAlert.level).label.uppercase()} • ${topAlert.scope}",
                                style = MaterialTheme.typography.labelMedium,
                                color = fg
                            )
                            Text(
                                text = topAlert.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = fg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = showIncidents,
                    onClick = { showIncidents = !showIncidents },
                    label = { Text("Incidents (${activeIncidents.size})") },
                    leadingIcon = { Icon(Icons.Default.Warning, null, Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("filter_incidents")
                )
                FilterChip(
                    selected = showRiskZones,
                    onClick = { showRiskZones = !showRiskZones },
                    label = { Text("Risk Zones") },
                    modifier = Modifier.testTag("filter_risk_zones")
                )
                FilterChip(
                    selected = showCenters,
                    onClick = { showCenters = !showCenters },
                    label = { Text("Shelters (${centers.size})") },
                    modifier = Modifier.testTag("filter_shelters")
                )
                FilterChip(
                    selected = showUnits,
                    onClick = { showUnits = !showUnits },
                    label = { Text("Units (${units.size})") },
                    modifier = Modifier.testTag("filter_units")
                )
                FilterChip(
                    selected = showRoads,
                    onClick = { showRoads = !showRoads },
                    label = { Text("Roads") }
                )
                FilterChip(
                    selected = showWeather,
                    onClick = { showWeather = !showWeather },
                    label = { Text("Rain Overlay") }
                )
            }

            if (pinMode) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primary,
                    shadowElevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.TouchApp, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Tap anywhere on Pagadian map to drop report pin", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary)
                    }
                }
            }
        }

        // Bottom-left compact legend & empty drill helper
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (incidents.isEmpty() && centers.isEmpty() && units.isEmpty()) {
                FilledTonalButton(
                    onClick = onLoadDrillData,
                    enabled = !isBusy,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("load_drill_data_button")
                ) {
                    Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Load Pagadian Drill Data")
                }
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LegendDot(CriticalCrimson, "Critical")
                    LegendDot(SafeEmerald, "Shelter")
                    LegendDot(SeaTealPrimary, "Unit")
                    LegendDot(MapRoadClosed, "Blocked")
                }
            }
        }

        // Bottom-right controls: pin-mode, recenter, report FAB
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(14.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SmallFloatingActionButton(
                onClick = { zoom = 1f; pan = Offset.Zero },
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("map_recenter_button")
            ) {
                Icon(Icons.Default.MyLocation, contentDescription = "Reset map view")
            }
            SmallFloatingActionButton(
                onClick = { pinMode = !pinMode },
                containerColor = if (pinMode) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondaryContainer,
                contentColor = if (pinMode) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.testTag("map_pin_mode_button")
            ) {
                Icon(Icons.Default.AddLocationAlt, contentDescription = "Drop pin on map")
            }
            ExtendedFloatingActionButton(
                onClick = { onReportAtPin(7.8265 to 123.4352) },
                icon = { Icon(Icons.Default.Sos, contentDescription = null) },
                text = { Text("Report") },
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
                modifier = Modifier.testTag("map_report_fab")
            )
        }
    }

    // Incident inspector bottom sheet
    selectedIncident?.let { inc ->
        val (sevFg, sevBg) = severityColors(SeverityLevel.fromRaw(inc.severity))
        val nearest = PagadianReferenceData.findNearestAvailableUnit(inc.latitude, inc.longitude, units)
        ModalBottomSheet(onDismissRequest = { selectedIncident = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill(SeverityLevel.fromRaw(inc.severity).label, sevFg, sevBg)
                    StatusPill(
                        IncidentStatus.fromRaw(inc.status).label,
                        MaterialTheme.colorScheme.primary,
                        MaterialTheme.colorScheme.primaryContainer
                    )
                    Spacer(Modifier.weight(1f))
                    Text("AI ${inc.aiPriorityScore}/100", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                Text(
                    "${IncidentCategory.fromRaw(inc.category).label} • ${inc.barangay}",
                    style = MaterialTheme.typography.titleLarge
                )
                Text(inc.description, style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Affected: ${inc.affectedCount} • ${String.format("%.4f", inc.latitude)}°N, ${String.format("%.4f", inc.longitude)}°E • ${formatRelativeTime(inc.createdAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!inc.aiRationale.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            "AI Support: ${inc.aiRationale}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                if (role != UserRole.RESIDENT) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (IncidentStatus.fromRaw(inc.status) == IncidentStatus.SUBMITTED) {
                            FilledTonalButton(
                                onClick = {
                                    onVerifyIncident(inc.id)
                                    selectedIncident = null
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) { Text("Verify Case") }
                        }
                        if (nearest != null && inc.assignedUnitId.isNullOrBlank()) {
                            Button(
                                onClick = {
                                    onDispatchUnit(inc, nearest.first, "Dispatched closest unit (${String.format("%.1f", nearest.second)} km)")
                                    selectedIncident = null
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text("Dispatch ${nearest.first.name.take(14)}", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }

    selectedCenter?.let { c ->
        val occPct = ((c.occupancy.toFloat() / c.capacity.coerceAtLeast(1L).toFloat()) * 100).toInt().coerceIn(0, 100)
        ModalBottomSheet(onDismissRequest = { selectedCenter = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(c.name, style = MaterialTheme.typography.titleLarge)
                Text("${c.barangay} • Route: ${RouteStatus.fromRaw(c.routeStatus).label}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LinearProgressIndicator(
                    progress = { (occPct / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                )
                Text("${c.occupancy} / ${c.capacity} evacuees ($occPct% occupied)", style = MaterialTheme.typography.labelLarge)
                Text(c.suppliesNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    selectedUnit?.let { u ->
        ModalBottomSheet(onDismissRequest = { selectedUnit = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(u.name, style = MaterialTheme.typography.titleLarge)
                Text("${RescueUnitType.fromRaw(u.unitType).label} • Base: ${u.baseBarangay}", style = MaterialTheme.typography.bodyMedium)
                Text("Status: ${RescueUnitStatus.fromRaw(u.status).label} • Personnel: ${u.personnelCount}", style = MaterialTheme.typography.labelLarge)
                Text(u.maintenanceNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(shape = CircleShape, color = color, modifier = Modifier.size(9.dp)) {}
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}
