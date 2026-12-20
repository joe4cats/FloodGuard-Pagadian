package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

const val CITY_SCOPE_PAGADIAN = "PAGADIAN"

enum class UserRole(val label: String, val shortLabel: String, val description: String) {
    RESIDENT("Resident", "Resident", "Report floods, check safe routes, follow alerts & household checklist"),
    BARANGAY("Barangay Official", "Barangay", "Verify local reports, register evacuees, request relief & issue notices"),
    CDRRMO("CDRRMO Command", "CDRRMO", "Dispatch rescue units, manage inventory, broadcast alerts & view analytics");

    companion object {
        fun fromRaw(raw: String?): UserRole =
            entries.firstOrNull { it.name == raw } ?: RESIDENT
    }
}

enum class IncidentCategory(val label: String) {
    FLOOD("Flooding"),
    STRANDED("Stranded Residents"),
    LANDSLIDE("Landslide / Erosion"),
    MEDICAL("Medical Emergency"),
    ROAD_OBSTRUCTION("Road Obstruction");

    companion object {
        fun fromRaw(raw: String?): IncidentCategory =
            entries.firstOrNull { it.name == raw } ?: FLOOD
    }
}

enum class SeverityLevel(val label: String, val weight: Int) {
    LOW("Low", 1),
    MODERATE("Moderate", 2),
    HIGH("High", 3),
    CRITICAL("Critical", 4);

    companion object {
        fun fromRaw(raw: String?): SeverityLevel =
            entries.firstOrNull { it.name == raw } ?: MODERATE
    }
}

enum class IncidentStatus(val label: String) {
    SUBMITTED("Submitted"),
    VERIFIED("Verified"),
    DISPATCHED("Dispatched"),
    ACKNOWLEDGED("Acknowledged"),
    ARRIVED("Arrived"),
    RESOLVED("Resolved"),
    DUPLICATE("Duplicate");

    companion object {
        fun fromRaw(raw: String?): IncidentStatus =
            entries.firstOrNull { it.name == raw } ?: SUBMITTED
    }
}

enum class RescueUnitType(val label: String) {
    BOAT("Rescue Boat"),
    AMBULANCE("Ambulance"),
    TRUCK("Rescue Truck"),
    TEAM("Response Team"),
    EQUIPMENT("Equipment");

    companion object {
        fun fromRaw(raw: String?): RescueUnitType =
            entries.firstOrNull { it.name == raw } ?: TEAM
    }
}

enum class RescueUnitStatus(val label: String) {
    AVAILABLE("Available"),
    DISPATCHED("Dispatched"),
    MAINTENANCE("Maintenance");

    companion object {
        fun fromRaw(raw: String?): RescueUnitStatus =
            entries.firstOrNull { it.name == raw } ?: AVAILABLE
    }
}

enum class DispatchStatus(val label: String) {
    DISPATCHED("Dispatched"),
    ACKNOWLEDGED("Acknowledged"),
    ARRIVED("Arrived"),
    COMPLETED("Completed");

    companion object {
        fun fromRaw(raw: String?): DispatchStatus =
            entries.firstOrNull { it.name == raw } ?: DISPATCHED
    }
}

enum class CenterStatus(val label: String) {
    OPEN("Open"),
    NEAR_FULL("Near Full"),
    FULL("Full"),
    CLOSED("Closed");

    companion object {
        fun fromRaw(raw: String?): CenterStatus =
            entries.firstOrNull { it.name == raw } ?: OPEN
    }
}

enum class RouteStatus(val label: String) {
    PASSABLE("Passable"),
    CAUTION("Caution"),
    BLOCKED("Blocked");

    companion object {
        fun fromRaw(raw: String?): RouteStatus =
            entries.firstOrNull { it.name == raw } ?: PASSABLE
    }
}

enum class ReunificationStatus(val label: String) {
    SAFE_AT_CENTER("Safe at Center"),
    SEEKING_FAMILY("Seeking Family"),
    REUNITED("Reunited");

    companion object {
        fun fromRaw(raw: String?): ReunificationStatus =
            entries.firstOrNull { it.name == raw } ?: SAFE_AT_CENTER
    }
}

enum class ReliefCategory(val label: String) {
    FOOD("Food Pack"),
    WATER("Drinking Water"),
    HYGIENE("Hygiene Kit"),
    MEDICAL("Medical Kit"),
    SHELTER("Shelter / Mat");

    companion object {
        fun fromRaw(raw: String?): ReliefCategory =
            entries.firstOrNull { it.name == raw } ?: FOOD
    }
}

enum class ReliefTxType(val label: String) {
    DONATION_IN("Donation In"),
    REQUEST("Barangay Request"),
    DISTRIBUTION("Distribution");

    companion object {
        fun fromRaw(raw: String?): ReliefTxType =
            entries.firstOrNull { it.name == raw } ?: DISTRIBUTION
    }
}

enum class ReliefTxStatus(val label: String) {
    PENDING("Pending"),
    APPROVED("Approved"),
    COMPLETED("Completed");

    companion object {
        fun fromRaw(raw: String?): ReliefTxStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

enum class AlertLevel(val label: String) {
    PRE_WARNING("Pre-Warning"),
    EVACUATION("Evacuation Notice"),
    RESCUE("Active Rescue"),
    ROAD_CLOSURE("Road Closure"),
    ALL_CLEAR("All Clear");

    companion object {
        fun fromRaw(raw: String?): AlertLevel =
            entries.firstOrNull { it.name == raw } ?: PRE_WARNING
    }
}

enum class VulnerabilityTag(val label: String) {
    SENIOR("Senior Citizen"),
    PWD("PWD"),
    PREGNANT("Pregnant"),
    BEDRIDDEN("Bedridden"),
    INFANT("Infant / Child");

    companion object {
        fun fromRaw(raw: String?): VulnerabilityTag? =
            entries.firstOrNull { it.name == raw }
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val activeRole: String = UserRole.RESIDENT.name,
    val homeBarangay: String = "Balangasan",
    val checklistDone: List<String> = emptyList(),
    val registeredDrills: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Incident(
    @DocumentId val id: String = "",
    val cityScope: String = CITY_SCOPE_PAGADIAN,
    val userId: String = "",
    val reporterName: String = "",
    val category: String = IncidentCategory.FLOOD.name,
    val severity: String = SeverityLevel.MODERATE.name,
    val barangay: String = "Balangasan",
    val latitude: Double = 7.8265,
    val longitude: Double = 123.4352,
    val description: String = "",
    val affectedCount: Long = 0L,
    val vulnerableTags: List<String> = emptyList(),
    val photoLabel: String? = null,
    val status: String = IncidentStatus.SUBMITTED.name,
    val assignedUnitId: String? = null,
    val assignedUnitName: String? = null,
    val aiPriorityScore: Long = 0L,
    val aiRationale: String? = null,
    val duplicateOfId: String? = null,
    val afterActionNote: String? = null,
    val verifiedByUid: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RescueUnit(
    @DocumentId val id: String = "",
    val cityScope: String = CITY_SCOPE_PAGADIAN,
    val name: String = "",
    val unitType: String = RescueUnitType.TEAM.name,
    val status: String = RescueUnitStatus.AVAILABLE.name,
    val baseBarangay: String = "San Pedro",
    val latitude: Double = 7.8257,
    val longitude: Double = 123.4370,
    val personnelCount: Long = 4L,
    val maintenanceNote: String = "Operational",
    val assignedIncidentId: String = "",
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DispatchRecord(
    @DocumentId val id: String = "",
    val cityScope: String = CITY_SCOPE_PAGADIAN,
    val incidentId: String = "",
    val unitId: String = "",
    val unitName: String = "",
    val barangay: String = "",
    val dispatchedByUid: String = "",
    val status: String = DispatchStatus.DISPATCHED.name,
    val notes: String = "",
    @ServerTimestamp val dispatchedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    val acknowledgedAt: Timestamp? = null,
    val arrivedAt: Timestamp? = null,
    val completedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EvacuationCenter(
    @DocumentId val id: String = "",
    val cityScope: String = CITY_SCOPE_PAGADIAN,
    val name: String = "",
    val barangay: String = "",
    val latitude: Double = 7.8270,
    val longitude: Double = 123.4380,
    val capacity: Long = 100L,
    val occupancy: Long = 0L,
    val status: String = CenterStatus.OPEN.name,
    val routeStatus: String = RouteStatus.PASSABLE.name,
    val suppliesNote: String = "Standby supplies ready",
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EvacueeRecord(
    @DocumentId val id: String = "",
    val cityScope: String = CITY_SCOPE_PAGADIAN,
    val familyHeadName: String = "",
    val centerId: String = "",
    val barangay: String = "",
    val memberCount: Long = 1L,
    val vulnerabilities: List<String> = emptyList(),
    val specialNeeds: String = "",
    val reunificationStatus: String = ReunificationStatus.SAFE_AT_CENTER.name,
    val contactPhone: String = "",
    val registeredByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ReliefItem(
    @DocumentId val id: String = "",
    val cityScope: String = CITY_SCOPE_PAGADIAN,
    val name: String = "",
    val category: String = ReliefCategory.FOOD.name,
    val unit: String = "packs",
    val quantity: Long = 0L,
    val lowStockThreshold: Long = 20L,
    val lastNote: String = "",
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ReliefTransaction(
    @DocumentId val id: String = "",
    val cityScope: String = CITY_SCOPE_PAGADIAN,
    val txType: String = ReliefTxType.DISTRIBUTION.name,
    val itemId: String = "",
    val itemName: String = "",
    val barangay: String = "",
    val beneficiaryName: String = "",
    val claimCode: String = "",
    val quantity: Long = 1L,
    val status: String = ReliefTxStatus.COMPLETED.name,
    val notes: String = "",
    val processedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EmergencyAlert(
    @DocumentId val id: String = "",
    val cityScope: String = CITY_SCOPE_PAGADIAN,
    val title: String = "",
    val message: String = "",
    val level: String = AlertLevel.PRE_WARNING.name,
    val scope: String = "City-Wide",
    val issuedByUid: String = "",
    val issuedByName: String = "",
    val acknowledgedByUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuditLog(
    @DocumentId val id: String = "",
    val cityScope: String = CITY_SCOPE_PAGADIAN,
    val actorUid: String = "",
    val actorRole: String = UserRole.RESIDENT.name,
    val actionType: String = "",
    val entityType: String = "",
    val entityId: String = "",
    val summary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

/** Structured result from Firebase AI Logic risk & priority support. */
data class AiTriageResult(
    val suggestedCategory: IncidentCategory,
    val suggestedSeverity: SeverityLevel,
    val priorityScore: Int,
    val rationale: String,
    val likelyDuplicateId: String?,
    val duplicateReason: String?,
    val recommendedUnitName: String?,
    val weatherRiskNote: String
)

sealed interface UiState<out T> {
    data object Idle : UiState<Nothing>
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
