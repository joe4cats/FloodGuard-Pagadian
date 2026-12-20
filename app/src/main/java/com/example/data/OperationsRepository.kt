package com.example.data

import com.example.core.OperationType
import com.example.core.extractFirestoreRootError
import com.example.core.handleFirestoreError
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Extension operations repository for Evacuation Centers, Vulnerable Evacuee Registry,
 * Relief Inventory & Duplicate-Guarded Distribution, Alerts, and Sample Drill Data seeding.
 */
class OperationsRepository(
    private val core: FloodGuardRepository
) {
    private val db get() = core.firestore
    private val auth get() = core.auth

    private fun <T> observeCityCollection(
        collectionName: String,
        clazz: Class<T>
    ): Flow<List<T>> = flow {
        val uid = core.requireUserId()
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

    fun observeEvacuationCenters(): Flow<List<EvacuationCenter>> =
        observeCityCollection("evacuation_centers", EvacuationCenter::class.java)

    fun observeEvacuees(): Flow<List<EvacueeRecord>> =
        observeCityCollection("evacuees", EvacueeRecord::class.java)

    fun observeReliefItems(): Flow<List<ReliefItem>> =
        observeCityCollection("relief_items", ReliefItem::class.java)

    fun observeReliefTransactions(): Flow<List<ReliefTransaction>> =
        observeCityCollection("relief_transactions", ReliefTransaction::class.java)

    fun observeAlerts(): Flow<List<EmergencyAlert>> =
        observeCityCollection("alerts", EmergencyAlert::class.java)

    suspend fun addEvacuationCenter(
        role: UserRole,
        name: String,
        barangay: String,
        capacity: Int,
        routeStatus: RouteStatus,
        suppliesNote: String
    ): Result<Unit> {
        var path = "evacuation_centers"
        return try {
            val uid = core.requireUserId()
            val cleanName = name.trim()
            require(cleanName.length >= 2) { "Center name must be at least 2 characters." }
            val brgy = PagadianReferenceData.barangayByName(barangay)
            val ref = db.collection("evacuation_centers").document()
            path = ref.path
            ref.set(
                mapOf(
                    "cityScope" to CITY_SCOPE_PAGADIAN,
                    "name" to cleanName.take(120),
                    "barangay" to brgy.name,
                    "latitude" to brgy.latitude,
                    "longitude" to brgy.longitude,
                    "capacity" to capacity.coerceIn(1, 50000).toLong(),
                    "occupancy" to 0L,
                    "status" to CenterStatus.OPEN.name,
                    "routeStatus" to routeStatus.name,
                    "suppliesNote" to suppliesNote.trim().ifBlank { "Ready for intake" }.take(400),
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            core.logAudit(role, "ADD_CENTER", "EVAC_CENTER", ref.id, "Added evacuation center $cleanName")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateCenterStatus(
        role: UserRole,
        center: EvacuationCenter,
        occupancy: Int,
        routeStatus: RouteStatus
    ): Result<Unit> {
        val path = "evacuation_centers/${center.id}"
        return try {
            core.requireUserId()
            val safeOcc = occupancy.coerceIn(0, (center.capacity.toInt() * 2).coerceAtLeast(1)).toLong()
            val ratio = safeOcc.toFloat() / center.capacity.coerceAtLeast(1L).toFloat()
            val status = when {
                ratio >= 1f -> CenterStatus.FULL
                ratio >= 0.8f -> CenterStatus.NEAR_FULL
                else -> CenterStatus.OPEN
            }
            db.collection("evacuation_centers").document(center.id).update(
                mapOf(
                    "occupancy" to safeOcc,
                    "status" to status.name,
                    "routeStatus" to routeStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            core.logAudit(role, "UPDATE_CENTER", "EVAC_CENTER", center.id, "${center.name}: $safeOcc/${center.capacity} (${routeStatus.label})")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun registerEvacuee(
        role: UserRole,
        familyHeadName: String,
        center: EvacuationCenter,
        memberCount: Int,
        vulnerabilities: List<String>,
        specialNeeds: String,
        contactPhone: String
    ): Result<Unit> {
        val path = "evacuees"
        return try {
            val uid = core.requireUserId()
            val cleanName = familyHeadName.trim()
            require(cleanName.length >= 2) { "Family head name is required." }
            val safeMembers = memberCount.coerceIn(1, 50).toLong()
            val newOcc = (center.occupancy + safeMembers).coerceAtMost(center.capacity * 2)
            val ratio = newOcc.toFloat() / center.capacity.coerceAtLeast(1L).toFloat()
            val newStatus = when {
                ratio >= 1f -> CenterStatus.FULL
                ratio >= 0.8f -> CenterStatus.NEAR_FULL
                else -> CenterStatus.OPEN
            }

            val batch = db.batch()
            val evacRef = db.collection("evacuees").document()
            batch.set(
                evacRef,
                mapOf(
                    "cityScope" to CITY_SCOPE_PAGADIAN,
                    "familyHeadName" to cleanName.take(100),
                    "centerId" to center.id,
                    "barangay" to center.barangay,
                    "memberCount" to safeMembers,
                    "vulnerabilities" to vulnerabilities.take(8),
                    "specialNeeds" to specialNeeds.trim().take(400),
                    "reunificationStatus" to ReunificationStatus.SAFE_AT_CENTER.name,
                    "contactPhone" to contactPhone.trim().take(32),
                    "registeredByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("evacuation_centers").document(center.id),
                mapOf(
                    "occupancy" to newOcc,
                    "status" to newStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val auditRef = db.collection("audit_logs").document()
            batch.set(
                auditRef,
                mapOf(
                    "cityScope" to CITY_SCOPE_PAGADIAN,
                    "actorUid" to uid,
                    "actorRole" to role.name,
                    "actionType" to "REGISTER_EVACUEE",
                    "entityType" to "EVACUEE",
                    "entityId" to evacRef.id,
                    "summary" to "Registered $cleanName ($safeMembers) at ${center.name}",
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

    suspend fun updateReunificationStatus(
        role: UserRole,
        evacuee: EvacueeRecord,
        status: ReunificationStatus
    ): Result<Unit> {
        val path = "evacuees/${evacuee.id}"
        return try {
            core.requireUserId()
            db.collection("evacuees").document(evacuee.id).update(
                mapOf("reunificationStatus" to status.name, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            core.logAudit(role, "REUNIFICATION_${status.name}", "EVACUEE", evacuee.id, "${evacuee.familyHeadName} marked ${status.label}")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addReliefItem(
        role: UserRole,
        name: String,
        category: ReliefCategory,
        unit: String,
        quantity: Int,
        lowStockThreshold: Int,
        note: String
    ): Result<Unit> {
        var path = "relief_items"
        return try {
            val uid = core.requireUserId()
            val cleanName = name.trim()
            require(cleanName.length >= 2) { "Item name must be at least 2 characters." }
            val ref = db.collection("relief_items").document()
            path = ref.path
            ref.set(
                mapOf(
                    "cityScope" to CITY_SCOPE_PAGADIAN,
                    "name" to cleanName.take(100),
                    "category" to category.name,
                    "unit" to unit.trim().ifBlank { "packs" }.take(30),
                    "quantity" to quantity.coerceIn(0, 1000000).toLong(),
                    "lowStockThreshold" to lowStockThreshold.coerceIn(0, 100000).toLong(),
                    "lastNote" to note.trim().ifBlank { "Initial stock" }.take(400),
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            core.logAudit(role, "ADD_RELIEF_ITEM", "RELIEF_ITEM", ref.id, "Added $quantity ${unit.ifBlank { "packs" }} of $cleanName")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordReliefTransaction(
        role: UserRole,
        txType: ReliefTxType,
        item: ReliefItem,
        barangay: String,
        beneficiaryName: String,
        claimCodeRaw: String,
        quantity: Int,
        notes: String
    ): Result<Unit> {
        val path = "relief_transactions"
        return try {
            val uid = core.requireUserId()
            val safeQty = quantity.coerceIn(1, 100000).toLong()
            val sanitizedCode = claimCodeRaw.trim().uppercase().replace(Regex("[^A-Z0-9_-]"), "")
            val cleanBeneficiary = beneficiaryName.trim()
            require(cleanBeneficiary.isNotBlank()) { "Donor or beneficiary name is required." }

            if (txType == ReliefTxType.DISTRIBUTION) {
                if (sanitizedCode.length < 3) {
                    return Result.failure(IllegalArgumentException("Enter a valid QR/claim code (at least 3 characters) to prevent duplicate claims."))
                }
                if (item.quantity < safeQty) {
                    return Result.failure(IllegalStateException("Insufficient stock: only ${item.quantity} ${item.unit} available."))
                }
            }

            // Deterministic doc ID enforces atomic duplicate-claim rejection per item + code.
            val txDocRef = if (txType == ReliefTxType.DISTRIBUTION) {
                val lockId = "claim_${item.id.take(40)}_${sanitizedCode.take(40)}"
                val existing = db.collection("relief_transactions").document(lockId).get().await()
                if (existing.exists()) {
                    return Result.failure(IllegalStateException("Duplicate claim blocked: code $sanitizedCode already claimed ${item.name}."))
                }
                db.collection("relief_transactions").document(lockId)
            } else {
                db.collection("relief_transactions").document()
            }

            val batch = db.batch()
            val status = if (txType == ReliefTxType.REQUEST) ReliefTxStatus.PENDING else ReliefTxStatus.COMPLETED
            batch.set(
                txDocRef,
                mapOf(
                    "cityScope" to CITY_SCOPE_PAGADIAN,
                    "txType" to txType.name,
                    "itemId" to item.id,
                    "itemName" to item.name.take(100),
                    "barangay" to barangay.take(80),
                    "beneficiaryName" to cleanBeneficiary.take(120),
                    "claimCode" to sanitizedCode.take(80),
                    "quantity" to safeQty,
                    "status" to status.name,
                    "notes" to notes.trim().take(400),
                    "processedByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            when (txType) {
                ReliefTxType.DONATION_IN -> {
                    batch.update(
                        db.collection("relief_items").document(item.id),
                        mapOf(
                            "quantity" to (item.quantity + safeQty).coerceAtMost(1000000L),
                            "lastNote" to "Donation from ${cleanBeneficiary.take(60)} (+$safeQty)",
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                ReliefTxType.DISTRIBUTION -> {
                    batch.update(
                        db.collection("relief_items").document(item.id),
                        mapOf(
                            "quantity" to (item.quantity - safeQty).coerceAtLeast(0L),
                            "lastNote" to "Distributed $safeQty to $barangay ($sanitizedCode)",
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                ReliefTxType.REQUEST -> Unit
            }
            val auditRef = db.collection("audit_logs").document()
            batch.set(
                auditRef,
                mapOf(
                    "cityScope" to CITY_SCOPE_PAGADIAN,
                    "actorUid" to uid,
                    "actorRole" to role.name,
                    "actionType" to "RELIEF_${txType.name}",
                    "entityType" to "RELIEF_TX",
                    "entityId" to txDocRef.id,
                    "summary" to "${txType.label}: $safeQty ${item.unit} of ${item.name} ($barangay)",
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

    suspend fun approveReliefRequest(role: UserRole, tx: ReliefTransaction): Result<Unit> {
        val path = "relief_transactions/${tx.id}"
        return try {
            core.requireUserId()
            db.collection("relief_transactions").document(tx.id).update(
                mapOf("status" to ReliefTxStatus.APPROVED.name, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            core.logAudit(role, "APPROVE_RELIEF", "RELIEF_TX", tx.id, "Approved request for ${tx.quantity} ${tx.itemName} in ${tx.barangay}")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun publishAlert(
        role: UserRole,
        title: String,
        message: String,
        level: AlertLevel,
        scope: String
    ): Result<Unit> {
        var path = "alerts"
        return try {
            val uid = core.requireUserId()
            val cleanTitle = title.trim()
            val cleanMsg = message.trim()
            require(cleanTitle.length >= 3) { "Alert title must be at least 3 characters." }
            require(cleanMsg.length >= 5) { "Alert message must be at least 5 characters." }
            val ref = db.collection("alerts").document()
            path = ref.path
            ref.set(
                mapOf(
                    "cityScope" to CITY_SCOPE_PAGADIAN,
                    "title" to cleanTitle.take(120),
                    "message" to cleanMsg.take(800),
                    "level" to level.name,
                    "scope" to scope.trim().ifBlank { "City-Wide" }.take(80),
                    "issuedByUid" to uid,
                    "issuedByName" to core.currentDisplayName().take(100),
                    "acknowledgedByUids" to emptyList<String>(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            core.logAudit(role, "PUBLISH_ALERT", "ALERT", ref.id, "Published ${level.label} alert: $cleanTitle ($scope)")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun acknowledgeAlert(alert: EmergencyAlert): Result<Unit> {
        val path = "alerts/${alert.id}"
        return try {
            val uid = core.requireUserId()
            if (uid in alert.acknowledgedByUids) return Result.success(Unit)
            val next = (alert.acknowledgedByUids + uid).take(500)
            db.collection("alerts").document(alert.id).update(
                mapOf(
                    "acknowledgedByUids" to next,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /** Populates an authentic Pagadian City flood readiness drill dataset on explicit user request. */
    suspend fun seedPagadianDrillScenario(role: UserRole): Result<Unit> {
        return try {
            val uid = core.requireUserId()
            val batch = db.batch()
            val ts = FieldValue.serverTimestamp()

            // Designated evacuation centers
            val centers = listOf(
                Triple("center_balangasan_court", "Balangasan Covered Court", "Balangasan") to Triple(220L, 148L, RouteStatus.CAUTION),
                Triple("center_dao_school", "Dao Elementary School", "Dao") to Triple(380L, 112L, RouteStatus.PASSABLE),
                Triple("center_san_pedro_hall", "San Pedro Barangay Hall", "San Pedro") to Triple(140L, 64L, RouteStatus.PASSABLE),
                Triple("center_lumbia_gym", "Lumbia Upland Gymnasium", "Lumbia") to Triple(450L, 45L, RouteStatus.PASSABLE)
            )
            centers.forEach { (idNameBrgy, capOccRoute) ->
                val brgy = PagadianReferenceData.barangayByName(idNameBrgy.third)
                val ratio = capOccRoute.second.toFloat() / capOccRoute.first.toFloat()
                val st = when {
                    ratio >= 1f -> CenterStatus.FULL
                    ratio >= 0.8f -> CenterStatus.NEAR_FULL
                    else -> CenterStatus.OPEN
                }
                batch.set(
                    db.collection("evacuation_centers").document(idNameBrgy.first),
                    mapOf(
                        "cityScope" to CITY_SCOPE_PAGADIAN,
                        "name" to idNameBrgy.second,
                        "barangay" to brgy.name,
                        "latitude" to brgy.latitude + 0.0018,
                        "longitude" to brgy.longitude + 0.0012,
                        "capacity" to capOccRoute.first,
                        "occupancy" to capOccRoute.second,
                        "status" to st.name,
                        "routeStatus" to capOccRoute.third.name,
                        "suppliesNote" to "Water, mats & medical triage desk active",
                        "createdByUid" to uid,
                        "createdAt" to ts,
                        "updatedAt" to ts
                    )
                )
            }

            // Rescue units
            data class SeedUnit(
                val id: String,
                val name: String,
                val type: String,
                val status: String,
                val barangay: String,
                val personnel: Long,
                val note: String
            )
            val units = listOf(
                SeedUnit("unit_boat_1", "CDRRMO Rescue Boat Alpha", RescueUnitType.BOAT.name, RescueUnitStatus.AVAILABLE.name, "Balangasan", 6L, "Hull & outboard verified"),
                SeedUnit("unit_amb_1", "CHO Ambulance 02", RescueUnitType.AMBULANCE.name, RescueUnitStatus.AVAILABLE.name, "San Pedro", 4L, "Trauma kit stocked"),
                SeedUnit("unit_truck_1", "BFP Rescue Truck 01", RescueUnitType.TRUCK.name, RescueUnitStatus.AVAILABLE.name, "Dao", 8L, "Winch & rope gear ready"),
                SeedUnit("unit_team_1", "Swift Water Team Bravo", RescueUnitType.TEAM.name, RescueUnitStatus.AVAILABLE.name, "Santiago", 5L, "Standby at coastal post"),
                SeedUnit("unit_pump_1", "Dewatering Pump Unit 3", RescueUnitType.EQUIPMENT.name, RescueUnitStatus.MAINTENANCE.name, "Gatas", 2L, "Scheduled hose seal check")
            )
            units.forEach { u ->
                val brgy = PagadianReferenceData.barangayByName(u.barangay)
                batch.set(
                    db.collection("rescue_units").document(u.id),
                    mapOf(
                        "cityScope" to CITY_SCOPE_PAGADIAN,
                        "name" to u.name,
                        "unitType" to u.type,
                        "status" to u.status,
                        "baseBarangay" to brgy.name,
                        "latitude" to brgy.latitude - 0.0012,
                        "longitude" to brgy.longitude - 0.0010,
                        "personnelCount" to u.personnel,
                        "maintenanceNote" to u.note,
                        "assignedIncidentId" to "",
                        "createdByUid" to uid,
                        "createdAt" to ts,
                        "updatedAt" to ts
                    )
                )
            }

            // Relief inventory
            data class SeedRelief(
                val id: String,
                val name: String,
                val category: String,
                val unit: String,
                val qty: Long,
                val threshold: Long
            )
            val items = listOf(
                SeedRelief("relief_food", "Family Food Pack (5kg rice)", ReliefCategory.FOOD.name, "packs", 420L, 120L),
                SeedRelief("relief_water", "Purified Drinking Water (5L)", ReliefCategory.WATER.name, "jugs", 260L, 100L),
                SeedRelief("relief_hygiene", "Family Hygiene Kit", ReliefCategory.HYGIENE.name, "kits", 75L, 90L),
                SeedRelief("relief_meds", "First Aid & Meds Kit", ReliefCategory.MEDICAL.name, "kits", 52L, 30L)
            )
            items.forEach { item ->
                batch.set(
                    db.collection("relief_items").document(item.id),
                    mapOf(
                        "cityScope" to CITY_SCOPE_PAGADIAN,
                        "name" to item.name,
                        "category" to item.category,
                        "unit" to item.unit,
                        "quantity" to item.qty,
                        "lowStockThreshold" to item.threshold,
                        "lastNote" to "CDRRMO warehouse baseline count",
                        "createdByUid" to uid,
                        "createdAt" to ts,
                        "updatedAt" to ts
                    )
                )
            }

            // Sample incidents for drill readiness
            data class SeedIncident(
                val id: String,
                val barangay: String,
                val category: IncidentCategory,
                val severity: SeverityLevel,
                val description: String,
                val affected: Long,
                val tags: List<String>,
                val aiScore: Long
            )
            val sampleIncidents = listOf(
                SeedIncident("inc_drill_1", "Balangasan", IncidentCategory.STRANDED, SeverityLevel.CRITICAL, "Rising overflow near Purok Tabing Ilog footbridge; 4 families requesting boat extraction.", 16L, listOf("SENIOR", "INFANT"), 92L),
                SeedIncident("inc_drill_2", "Santiago", IncidentCategory.FLOOD, SeverityLevel.HIGH, "Knee-to-waist coastal flood pooling along lower barangay lane during high tide.", 28L, listOf("PWD"), 76L),
                SeedIncident("inc_drill_3", "Tawagan Sur", IncidentCategory.ROAD_OBSTRUCTION, SeverityLevel.MODERATE, "Debris and mudflow narrowing shoulder near Labangan tributary approach.", 6L, emptyList(), 54L)
            )
            sampleIncidents.forEach { inc ->
                val brgy = PagadianReferenceData.barangayByName(inc.barangay)
                batch.set(
                    db.collection("incidents").document(inc.id),
                    mapOf(
                        "cityScope" to CITY_SCOPE_PAGADIAN,
                        "userId" to uid,
                        "reporterName" to core.currentDisplayName().take(100),
                        "category" to inc.category.name,
                        "severity" to inc.severity.name,
                        "barangay" to brgy.name,
                        "latitude" to brgy.latitude,
                        "longitude" to brgy.longitude,
                        "description" to inc.description,
                        "affectedCount" to inc.affected,
                        "vulnerableTags" to inc.tags,
                        "status" to IncidentStatus.SUBMITTED.name,
                        "aiPriorityScore" to inc.aiScore,
                        "aiRationale" to "High-water & vulnerable household baseline priority (Drill Record).",
                        "createdAt" to ts,
                        "updatedAt" to ts
                    )
                )
            }

            // Sample official alert
            batch.set(
                db.collection("alerts").document("alert_drill_1"),
                mapOf(
                    "cityScope" to CITY_SCOPE_PAGADIAN,
                    "title" to "Balangasan Creek Water Level Advisory",
                    "message" to "Heavy upland rainfall reported. Residents in low-lying Purok Tabing Ilog and coastal Santiago are advised to prepare Go-Bags and monitor updates for possible pre-emptive evacuation.",
                    "level" to AlertLevel.PRE_WARNING.name,
                    "scope" to "Balangasan",
                    "issuedByUid" to uid,
                    "issuedByName" to "Pagadian CDRRMO",
                    "acknowledgedByUids" to emptyList<String>(),
                    "createdAt" to ts,
                    "updatedAt" to ts
                )
            )

            // Sample vulnerable family record
            batch.set(
                db.collection("evacuees").document("evac_drill_1"),
                mapOf(
                    "cityScope" to CITY_SCOPE_PAGADIAN,
                    "familyHeadName" to "Reyes Household (Drill)",
                    "centerId" to "center_balangasan_court",
                    "barangay" to "Balangasan",
                    "memberCount" to 5L,
                    "vulnerabilities" to listOf("SENIOR", "BEDRIDDEN"),
                    "specialNeeds" to "Needs wheelchair ramp access and daily hypertension medication",
                    "reunificationStatus" to ReunificationStatus.SAFE_AT_CENTER.name,
                    "contactPhone" to "09170001122",
                    "registeredByUid" to uid,
                    "createdAt" to ts,
                    "updatedAt" to ts
                )
            )

            batch.set(
                db.collection("audit_logs").document(),
                mapOf(
                    "cityScope" to CITY_SCOPE_PAGADIAN,
                    "actorUid" to uid,
                    "actorRole" to role.name,
                    "actionType" to "SEED_DRILL_DATA",
                    "entityType" to "SYSTEM",
                    "entityId" to "pagadian_drill",
                    "summary" to "Loaded Pagadian City flood readiness drill baseline records",
                    "createdAt" to ts
                )
            )

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "seed_drill")
            Result.failure(e)
        }
    }
}
