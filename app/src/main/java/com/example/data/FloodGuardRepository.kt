package com.example.data

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.extractFirestoreRootError
import com.example.core.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FloodGuardRepository(
    private val db: FirebaseFirestore
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    internal val auth = Firebase.auth
    internal val firestore: FirebaseFirestore get() = db

    internal fun requireUserId(): String =
        auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Please sign in with Google before accessing FloodGuard data.")

    internal fun currentDisplayName(): String =
        auth.currentUser?.displayName?.takeIf { it.isNotBlank() }
            ?: auth.currentUser?.email?.substringBefore("@")?.takeIf { it.isNotBlank() }
            ?: "Responder"

    internal fun currentEmail(): String =
        auth.currentUser?.email.orEmpty()

    private fun <T> observeCityCollection(
        collectionName: String,
        clazz: Class<T>
    ): Flow<List<T>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection(collectionName)
                .whereEqualTo("cityScope", CITY_SCOPE_PAGADIAN)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(clazz, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val root = extractFirestoreRootError(error) ?: throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(root, OperationType.LIST, collectionName)
                    }
                    throw root
                }
        )
    }

    fun observeUserProfile(): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    val root = extractFirestoreRootError(error) ?: throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(root, OperationType.GET, path)
                    }
                    throw root
                }
        )
    }

    suspend fun ensureUserProfile(): Result<UserProfile> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Unauthenticated"))
        val path = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (snap.exists()) {
                val existing = snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (existing != null) return Result.success(existing)
            }
            val payload = mapOf(
                "userId" to uid,
                "displayName" to currentDisplayName().take(100),
                "email" to currentEmail().take(160),
                "activeRole" to UserRole.RESIDENT.name,
                "homeBarangay" to "Balangasan",
                "checklistDone" to emptyList<String>(),
                "registeredDrills" to emptyList<String>(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(
                UserProfile(
                    id = uid,
                    userId = uid,
                    displayName = currentDisplayName().take(100),
                    email = currentEmail().take(160),
                    activeRole = UserRole.RESIDENT.name,
                    homeBarangay = "Balangasan"
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateRoleLens(role: UserRole): Result<Unit> =
        updateUserFields(mapOf("activeRole" to role.name, "updatedAt" to FieldValue.serverTimestamp()))

    suspend fun updateHomeBarangay(barangay: String): Result<Unit> =
        updateUserFields(mapOf("homeBarangay" to barangay.take(80), "updatedAt" to FieldValue.serverTimestamp()))

    suspend fun toggleChecklistItem(itemId: String, current: List<String>): Result<Unit> {
        val next = if (itemId in current) current - itemId else (current + itemId).take(40)
        return updateUserFields(mapOf("checklistDone" to next, "updatedAt" to FieldValue.serverTimestamp()))
    }

    suspend fun toggleDrillRegistration(drillId: String, current: List<String>): Result<Unit> {
        val next = if (drillId in current) current - drillId else (current + drillId).take(30)
        return updateUserFields(mapOf("registeredDrills" to next, "updatedAt" to FieldValue.serverTimestamp()))
    }

    private suspend fun updateUserFields(fields: Map<String, Any>): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            path = "users/$uid"
            db.collection("users").document(uid).update(fields).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeIncidents(): Flow<List<Incident>> = observeCityCollection("incidents", Incident::class.java)
    fun observeRescueUnits(): Flow<List<RescueUnit>> = observeCityCollection("rescue_units", RescueUnit::class.java)
    fun observeDispatches(): Flow<List<DispatchRecord>> = observeCityCollection("dispatches", DispatchRecord::class.java)
    fun observeAuditLogs(): Flow<List<AuditLog>> = observeCityCollection("audit_logs", AuditLog::class.java)

    suspend fun logAudit(
        role: UserRole,
        actionType: String,
        entityType: String,
        entityId: String,
        summary: String
    ): Result<Unit> {
        var path = "audit_logs"
        return try {
            val uid = requireUserId()
            val ref = db.collection("audit_logs").document()
            path = ref.path
            val payload = mapOf(
                "cityScope" to CITY_SCOPE_PAGADIAN,
                "actorUid" to uid,
                "actorRole" to role.name,
                "actionType" to actionType.take(60),
                "entityType" to entityType.take(60),
                "entityId" to entityId.take(128),
                "summary" to summary.take(400),
                "createdAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun submitIncident(
        role: UserRole,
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
        duplicateOfId: String?
    ): Result<String> {
        var path = "incidents"
        return try {
            val uid = requireUserId()
            val cleanDesc = description.trim()
            require(cleanDesc.length >= 3) { "Please describe the incident (at least 3 characters)." }
            val clampedLat = latitude.coerceIn(7.6, 8.1)
            val clampedLng = longitude.coerceIn(123.2, 123.7)
            val clampedAffected = affectedCount.coerceIn(0, 50000).toLong()
            val ref = db.collection("incidents").document()
            path = ref.path
            val payload = mapOf(
                "cityScope" to CITY_SCOPE_PAGADIAN,
                "userId" to uid,
                "reporterName" to currentDisplayName().take(100),
                "category" to category.name,
                "severity" to severity.name,
                "barangay" to barangay.take(80),
                "latitude" to clampedLat,
                "longitude" to clampedLng,
                "description" to cleanDesc.take(1000),
                "affectedCount" to clampedAffected,
                "vulnerableTags" to vulnerableTags.take(8),
                "photoLabel" to photoLabel?.take(240),
                "status" to IncidentStatus.SUBMITTED.name,
                "aiPriorityScore" to aiPriorityScore.coerceIn(0, 100).toLong(),
                "aiRationale" to aiRationale?.take(600),
                "duplicateOfId" to duplicateOfId?.take(128),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
            logAudit(
                role,
                "REPORT_INCIDENT",
                "INCIDENT",
                ref.id,
                "Reported ${severity.label} ${category.label} in $barangay ($clampedAffected affected)"
            )
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateIncidentStatus(
        role: UserRole,
        incidentId: String,
        newStatus: IncidentStatus,
        note: String? = null,
        duplicateOfId: String? = null
    ): Result<Unit> {
        var path = "incidents/$incidentId"
        return try {
            val uid = requireUserId()
            require(incidentId.isNotBlank()) { "Incident ID is required." }
            val ref = db.collection("incidents").document(incidentId)
            path = ref.path
            val updates = mutableMapOf<String, Any>(
                "status" to newStatus.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (newStatus == IncidentStatus.VERIFIED) updates["verifiedByUid"] = uid
            if (!note.isNullOrBlank()) updates["afterActionNote"] = note.trim().take(800)
            if (!duplicateOfId.isNullOrBlank()) updates["duplicateOfId"] = duplicateOfId.trim().take(128)
            ref.update(updates).await()
            logAudit(
                role,
                "STATUS_${newStatus.name}",
                "INCIDENT",
                incidentId,
                "Updated incident status to ${newStatus.label}${if (!note.isNullOrBlank()) ": ${note.take(80)}" else ""}"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun dispatchUnitToIncident(
        role: UserRole,
        incident: Incident,
        unit: RescueUnit,
        notes: String
    ): Result<Unit> {
        val incPath = "incidents/${incident.id}"
        return try {
            val uid = requireUserId()
            if (RescueUnitStatus.fromRaw(unit.status) != RescueUnitStatus.AVAILABLE) {
                return Result.failure(IllegalStateException("${unit.name} is currently ${unit.status.lowercase()} and cannot be double-assigned."))
            }
            val batch = db.batch()
            val incRef = db.collection("incidents").document(incident.id)
            val unitRef = db.collection("rescue_units").document(unit.id)
            val dispatchRef = db.collection("dispatches").document()
            val auditRef = db.collection("audit_logs").document()

            batch.update(
                incRef,
                mapOf(
                    "status" to IncidentStatus.DISPATCHED.name,
                    "assignedUnitId" to unit.id,
                    "assignedUnitName" to unit.name.take(120),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                unitRef,
                mapOf(
                    "status" to RescueUnitStatus.DISPATCHED.name,
                    "assignedIncidentId" to incident.id,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                dispatchRef,
                mapOf(
                    "cityScope" to CITY_SCOPE_PAGADIAN,
                    "incidentId" to incident.id,
                    "unitId" to unit.id,
                    "unitName" to unit.name.take(100),
                    "barangay" to incident.barangay.take(80),
                    "dispatchedByUid" to uid,
                    "status" to DispatchStatus.DISPATCHED.name,
                    "notes" to notes.trim().take(600),
                    "dispatchedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                auditRef,
                mapOf(
                    "cityScope" to CITY_SCOPE_PAGADIAN,
                    "actorUid" to uid,
                    "actorRole" to role.name,
                    "actionType" to "DISPATCH_UNIT",
                    "entityType" to "INCIDENT",
                    "entityId" to incident.id,
                    "summary" to "Dispatched ${unit.name} to ${incident.barangay}",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, incPath)
            Result.failure(e)
        }
    }

    suspend fun advanceDispatchLifecycle(
        role: UserRole,
        dispatch: DispatchRecord,
        nextStatus: DispatchStatus,
        note: String = ""
    ): Result<Unit> {
        val path = "dispatches/${dispatch.id}"
        return try {
            val uid = requireUserId()
            val batch = db.batch()
            val dRef = db.collection("dispatches").document(dispatch.id)
            val dUpdates = mutableMapOf<String, Any>(
                "status" to nextStatus.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (note.isNotBlank()) dUpdates["notes"] = note.trim().take(600)
            when (nextStatus) {
                DispatchStatus.ACKNOWLEDGED -> dUpdates["acknowledgedAt"] = FieldValue.serverTimestamp()
                DispatchStatus.ARRIVED -> dUpdates["arrivedAt"] = FieldValue.serverTimestamp()
                DispatchStatus.COMPLETED -> dUpdates["completedAt"] = FieldValue.serverTimestamp()
                DispatchStatus.DISPATCHED -> Unit
            }
            batch.update(dRef, dUpdates)

            val incStatus = when (nextStatus) {
                DispatchStatus.ACKNOWLEDGED -> IncidentStatus.ACKNOWLEDGED
                DispatchStatus.ARRIVED -> IncidentStatus.ARRIVED
                DispatchStatus.COMPLETED -> IncidentStatus.RESOLVED
                DispatchStatus.DISPATCHED -> IncidentStatus.DISPATCHED
            }
            batch.update(
                db.collection("incidents").document(dispatch.incidentId),
                mapOf("status" to incStatus.name, "updatedAt" to FieldValue.serverTimestamp())
            )
            if (nextStatus == DispatchStatus.COMPLETED) {
                batch.update(
                    db.collection("rescue_units").document(dispatch.unitId),
                    mapOf(
                        "status" to RescueUnitStatus.AVAILABLE.name,
                        "assignedIncidentId" to "",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            val auditRef = db.collection("audit_logs").document()
            batch.set(
                auditRef,
                mapOf(
                    "cityScope" to CITY_SCOPE_PAGADIAN,
                    "actorUid" to uid,
                    "actorRole" to role.name,
                    "actionType" to "DISPATCH_${nextStatus.name}",
                    "entityType" to "DISPATCH",
                    "entityId" to dispatch.id,
                    "summary" to "${dispatch.unitName} marked ${nextStatus.label} in ${dispatch.barangay}",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun addRescueUnit(
        role: UserRole,
        name: String,
        type: RescueUnitType,
        barangay: String,
        personnelCount: Int,
        maintenanceNote: String
    ): Result<Unit> {
        var path = "rescue_units"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim()
            require(cleanName.length >= 2) { "Unit name must be at least 2 characters." }
            val brgy = PagadianReferenceData.barangayByName(barangay)
            val ref = db.collection("rescue_units").document()
            path = ref.path
            ref.set(
                mapOf(
                    "cityScope" to CITY_SCOPE_PAGADIAN,
                    "name" to cleanName.take(100),
                    "unitType" to type.name,
                    "status" to RescueUnitStatus.AVAILABLE.name,
                    "baseBarangay" to brgy.name,
                    "latitude" to brgy.latitude,
                    "longitude" to brgy.longitude,
                    "personnelCount" to personnelCount.coerceIn(0, 100).toLong(),
                    "maintenanceNote" to maintenanceNote.trim().ifBlank { "Ready for deployment" }.take(400),
                    "assignedIncidentId" to "",
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAudit(role, "ADD_UNIT", "RESCUE_UNIT", ref.id, "Registered $cleanName (${type.label})")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateUnitStatus(
        role: UserRole,
        unit: RescueUnit,
        newStatus: RescueUnitStatus,
        maintenanceNote: String
    ): Result<Unit> {
        val path = "rescue_units/${unit.id}"
        return try {
            requireUserId()
            db.collection("rescue_units").document(unit.id).update(
                mapOf(
                    "status" to newStatus.name,
                    "assignedIncidentId" to if (newStatus == RescueUnitStatus.DISPATCHED) unit.assignedIncidentId else "",
                    "maintenanceNote" to maintenanceNote.trim().take(400),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAudit(role, "UNIT_${newStatus.name}", "RESCUE_UNIT", unit.id, "${unit.name} set to ${newStatus.label}")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}
