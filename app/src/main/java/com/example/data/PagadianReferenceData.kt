package com.example.data

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class BarangayInfo(
    val name: String,
    val riskLevel: SeverityLevel,
    val latitude: Double,
    val longitude: Double,
    val waterwayNote: String
)

data class MapRoadSegment(
    val name: String,
    val status: RouteStatus,
    val startLat: Double,
    val startLng: Double,
    val endLat: Double,
    val endLng: Double
)

data class EmergencyHotline(
    val agency: String,
    val role: String,
    val number: String
)

data class PreparednessGuide(
    val id: String,
    val title: String,
    val phase: String,
    val summary: String,
    val steps: List<String>
)

data class ChecklistItem(
    val id: String,
    val label: String,
    val category: String
)

data class TrainingDrill(
    val id: String,
    val title: String,
    val barangay: String,
    val schedule: String,
    val leadAgency: String
)

object PagadianReferenceData {
    // Map geographic bounding box covering Pagadian City urban core, Balangasan creek, coastal strip & Labangan border
    const val MIN_LAT = 7.805
    const val MAX_LAT = 7.865
    const val MIN_LNG = 123.405
    const val MAX_LNG = 123.475

    val barangays: List<BarangayInfo> = listOf(
        BarangayInfo("Balangasan", SeverityLevel.CRITICAL, 7.8265, 123.4352, "Balangasan River & Purok Tabing Ilog dike"),
        BarangayInfo("Santiago", SeverityLevel.HIGH, 7.8220, 123.4425, "Illana Bay low coastal outfall"),
        BarangayInfo("Santa Lucia", SeverityLevel.HIGH, 7.8240, 123.4480, "Coastal surge & drainage basin"),
        BarangayInfo("San Pedro", SeverityLevel.MODERATE, 7.8257, 123.4370, "Urban creek & market runoff"),
        BarangayInfo("Gatas", SeverityLevel.MODERATE, 7.8310, 123.4395, "Downtown slope drainage"),
        BarangayInfo("Kawit", SeverityLevel.HIGH, 7.8165, 123.4285, "Coastal low-lying strip"),
        BarangayInfo("Dumagoc", SeverityLevel.HIGH, 7.8210, 123.4550, "Coastal highway & storm tide"),
        BarangayInfo("Dao", SeverityLevel.MODERATE, 7.8410, 123.4430, "Elevated hub / regional center"),
        BarangayInfo("Tiguma", SeverityLevel.MODERATE, 7.8455, 123.4220, "Upstream runoff tributary"),
        BarangayInfo("Tuburan", SeverityLevel.MODERATE, 7.8330, 123.4305, "Low creek crossing"),
        BarangayInfo("San Jose", SeverityLevel.LOW, 7.8365, 123.4345, "Elevated safe zone"),
        BarangayInfo("Tawagan Sur", SeverityLevel.HIGH, 7.8520, 123.4580, "Labangan River basin approach"),
        BarangayInfo("Lumbia", SeverityLevel.LOW, 7.8485, 123.4320, "Upland safe evacuation corridor"),
        BarangayInfo("Buenavista", SeverityLevel.LOW, 7.8540, 123.4280, "Elevated eastern ridge")
    )

    val roadSegments: List<MapRoadSegment> = listOf(
        MapRoadSegment("Rizal Ave. (San Pedro–Balangasan)", RouteStatus.CAUTION, 7.8258, 123.4310, 7.8270, 123.4410),
        MapRoadSegment("F.S. Pajares Coastal Blvd.", RouteStatus.BLOCKED, 7.8220, 123.4390, 7.8215, 123.4540),
        MapRoadSegment("Balangasan–Tiguma Bypass", RouteStatus.PASSABLE, 7.8295, 123.4330, 7.8455, 123.4220),
        MapRoadSegment("Dao Regional Gov't Road", RouteStatus.PASSABLE, 7.8310, 123.4395, 7.8485, 123.4320),
        MapRoadSegment("Kawit–San Pedro Highway", RouteStatus.CAUTION, 7.8165, 123.4285, 7.8257, 123.4370),
        MapRoadSegment("Santa Lucia–Dumagoc Strip", RouteStatus.CAUTION, 7.8240, 123.4480, 7.8210, 123.4550),
        MapRoadSegment("Tawagan Sur–Labangan Link", RouteStatus.PASSABLE, 7.8410, 123.4430, 7.8520, 123.4580)
    )

    val hotlines: List<EmergencyHotline> = listOf(
        EmergencyHotline("Pagadian CDRRMO Operations", "24/7 Flood Dispatch & Coordination", "911"),
        EmergencyHotline("City Health Office / EMS", "Medical emergencies & ambulance", "0622141555"),
        EmergencyHotline("BFP Pagadian Fire & Rescue", "Water rescue & extrication", "0622142222"),
        EmergencyHotline("PNP Pagadian City Station", "Traffic, road closure & security", "0622141333"),
        EmergencyHotline("Philippine Red Cross ZDS", "Evacuation welfare & relief support", "0622143666")
    )

    val guides: List<PreparednessGuide> = listOf(
        PreparednessGuide(
            id = "before_flood",
            title = "Before Flooding Strikes",
            phase = "PRE-EVENT",
            summary = "Prepare your family, documents, and high-ground evacuation path during heavy monsoon or ITCZ rainfall.",
            steps = listOf(
                "Identify your barangay's designated covered court, school, or barangay hall shelter.",
                "Monitor Balangasan River levels and high-tide advisories if near Illana Bay.",
                "Pack a waterproof 72-hour Go-Bag with drinking water, meds, flashlight, whistle, and IDs.",
                "Pre-register senior citizens, PWD, pregnant, or bedridden family members with your barangay focal person."
            )
        ),
        PreparednessGuide(
            id = "during_flood",
            title = "During Active Flood & Evacuation",
            phase = "RESPONSE",
            summary = "Prioritize life safety, avoid fast-moving runoff water, and submit geotagged reports early.",
            steps = listOf(
                "Switch off main electrical breakers if water approaches outlet height.",
                "Evacuate immediately when CDRRMO issues an Evacuation Notice—do not wait for waist-deep water.",
                "Never walk or drive across submerged bridges or creeks near Tabing Ilog or Labangan tributaries.",
                "Use FloodGuard Report Emergency with exact pin and vulnerable-person count if stranded."
            )
        ),
        PreparednessGuide(
            id = "after_flood",
            title = "Safe Return & Post-Flood Recovery",
            phase = "RECOVERY",
            summary = "Wait for an All Clear notice and inspect structures and utilities before returning home.",
            steps = listOf(
                "Confirm road passability and All Clear status on the Situation Map.",
                "Check for structural damage, downed power lines, and snake or debris hazards.",
                "Boil or purify drinking water and wash skin thoroughly if exposed to floodwater.",
                "Present your household QR/claim code at your barangay hub to receive verified relief packs."
            )
        )
    )

    val checklistItems: List<ChecklistItem> = listOf(
        ChecklistItem("water_3d", "Drinking water (3L per person/day for 3 days)", "Supplies"),
        ChecklistItem("food_ready", "Non-perishable ready-to-eat food & opener", "Supplies"),
        ChecklistItem("meds_kit", "First-aid kit & 7-day maintenance medicines", "Health"),
        ChecklistItem("docs_bag", "Waterproof pouch for IDs, health cards & land titles", "Documents"),
        ChecklistItem("light_radio", "Flashlight, spare batteries & battery radio", "Gear"),
        ChecklistItem("whistle_rope", "Emergency whistle & power bank (fully charged)", "Gear"),
        ChecklistItem("clothes_blanket", "Dry clothes, raincoats & compact blankets", "Supplies"),
        ChecklistItem("evac_route", "Verified safe uphill route away from creek/coast", "Planning"),
        ChecklistItem("vuln_plan", "Assigned helper for seniors, PWD, or infants", "Planning"),
        ChecklistItem("reunion_spot", "Agreed family meetup point & emergency contact", "Planning")
    )

    val trainingDrills: List<TrainingDrill> = listOf(
        TrainingDrill(
            id = "drill_balangasan_q1",
            title = "Balangasan Creek Evacuation Drill",
            barangay = "Balangasan",
            schedule = "Next Saturday • 07:30 AM",
            leadAgency = "CDRRMO & Brgy. BDRRMC"
        ),
        TrainingDrill(
            id = "drill_coastal_surge",
            title = "Illana Bay Coastal Flood Readiness",
            barangay = "Santiago",
            schedule = "2nd Friday • 08:00 AM",
            leadAgency = "CDRRMO & BFP Rescue"
        ),
        TrainingDrill(
            id = "drill_first_aid",
            title = "Community Water Safety & First Aid",
            barangay = "Dao",
            schedule = "End of Month • 09:00 AM",
            leadAgency = "City Health Office & Red Cross"
        )
    )

    fun barangayByName(name: String): BarangayInfo =
        barangays.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: barangays.first()

    /** Haversine distance in kilometers between two GPS coordinates. */
    fun distanceKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return r * c
    }

    fun nearestBarangay(lat: Double, lng: Double): BarangayInfo =
        barangays.minByOrNull { distanceKm(lat, lng, it.latitude, it.longitude) } ?: barangays.first()

    fun findNearestAvailableUnit(lat: Double, lng: Double, units: List<RescueUnit>): Pair<RescueUnit, Double>? =
        units.filter { RescueUnitStatus.fromRaw(it.status) == RescueUnitStatus.AVAILABLE }
            .map { unit -> unit to distanceKm(lat, lng, unit.latitude, unit.longitude) }
            .minByOrNull { it.second }
}
