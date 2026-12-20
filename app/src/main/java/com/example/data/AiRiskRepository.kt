package com.example.data

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val AI_TAG = "FloodGuardAI"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

/**
 * Gemini-powered decision-support service via Firebase AI Logic (no API key required).
 * Always pairs gemini-4-hydrogen (ThinkingLevel.LOW) with gemini-3.5-flash-lite (ThinkingLevel.MINIMAL).
 */
class AiRiskRepository {

    private val triageSchema = Schema.obj(
        properties = mapOf(
            "suggestedCategory" to Schema.enumeration(
                values = IncidentCategory.entries.map { it.name },
                description = "Most appropriate incident category"
            ),
            "suggestedSeverity" to Schema.enumeration(
                values = SeverityLevel.entries.map { it.name },
                description = "Recommended urgency severity"
            ),
            "priorityScore" to Schema.integer(
                description = "0 to 100 urgency score considering life safety, vulnerable people, and water depth"
            ),
            "rationale" to Schema.string(
                description = "Concise 1-2 sentence explanation for human responders"
            ),
            "likelyDuplicateId" to Schema.string(
                description = "ID of matching active incident if likely duplicate, otherwise empty string",
                nullable = true
            ),
            "duplicateReason" to Schema.string(
                description = "Short reason why this matches an active report, or empty string",
                nullable = true
            ),
            "recommendedUnitName" to Schema.string(
                description = "Best available rescue unit name from the provided list, or empty string",
                nullable = true
            ),
            "weatherRiskNote" to Schema.string(
                description = "Short localized Pagadian waterway or coastal tide advisory note"
            )
        ),
        optionalProperties = listOf("likelyDuplicateId", "duplicateReason", "recommendedUnitName")
    )

    private val systemPrompt = content {
        text(
            "You are the FloodGuard Pagadian AI Decision-Support Assistant for Pagadian City, Zamboanga del Sur. " +
                "Your role is to assist residents, barangay officials, and the CDRRMO by classifying flood incident reports, " +
                "scoring urgency (0-100), flagging likely duplicate reports, and recommending the best available rescue unit. " +
                "Always provide concise, factual decision-support outputs—never claim final command authority."
        )
    }

    private fun triageConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = triageSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun outlookConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 1024
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryTriageModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = triageConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackTriageModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = triageConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private val primaryOutlookModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = outlookConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackOutlookModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = outlookConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(AI_TAG, "Primary model timed out; failing over to flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(AI_TAG, "Primary model hit transient error; failing over to flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun triageIncident(
        barangay: String,
        description: String,
        affectedCount: Int,
        vulnerableTags: List<String>,
        selectedCategory: IncidentCategory,
        activeIncidents: List<Incident>,
        availableUnits: List<RescueUnit>
    ): Result<AiTriageResult> = try {
        val activeSummary = activeIncidents.take(15).joinToString("\n") { inc ->
            "- id=${inc.id} | brgy=${inc.barangay} | cat=${inc.category} | sev=${inc.severity} | desc=${inc.description.take(90)}"
        }.ifBlank { "None currently active." }

        val unitSummary = availableUnits
            .filter { RescueUnitStatus.fromRaw(it.status) == RescueUnitStatus.AVAILABLE }
            .take(12)
            .joinToString("\n") { u ->
                "- ${u.name} (${u.unitType}) based at ${u.baseBarangay}, personnel=${u.personnelCount}"
            }.ifBlank { "No units currently available." }

        val brgyInfo = PagadianReferenceData.barangayByName(barangay)
        val prompt = """
            Analyze this incoming flood/emergency report draft for Pagadian City:
            Barangay: ${brgyInfo.name} (Risk profile: ${brgyInfo.riskLevel.label}, waterway: ${brgyInfo.waterwayNote})
            Reporter-selected category: ${selectedCategory.name}
            Affected residents: $affectedCount
            Vulnerable tags: ${vulnerableTags.joinToString(", ").ifBlank { "None" }}
            Description: $description

            Active incidents to check for likely duplicates:
            $activeSummary

            Available rescue units to recommend:
            $unitSummary

            Return structured JSON with triage scores, duplicate check (only flag if same barangay/area & closely matching event), and closest suitable rescue unit recommendation.
        """.trimIndent()

        val jsonText = runWithFallback(primaryTriageModel, fallbackTriageModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) buffer.append(delta)
            }
            buffer.toString()
        }
        if (jsonText.isBlank()) {
            Result.failure(IllegalStateException("AI model returned an empty triage response."))
        } else {
            val obj = JSONObject(jsonText)
            val dupId = obj.optString("likelyDuplicateId").trim().takeIf { it.isNotBlank() && it != "null" }
            val dupReason = obj.optString("duplicateReason").trim().takeIf { it.isNotBlank() && it != "null" }
            val recUnit = obj.optString("recommendedUnitName").trim().takeIf { it.isNotBlank() && it != "null" }
            Result.success(
                AiTriageResult(
                    suggestedCategory = IncidentCategory.fromRaw(obj.optString("suggestedCategory")),
                    suggestedSeverity = SeverityLevel.fromRaw(obj.optString("suggestedSeverity")),
                    priorityScore = obj.optInt("priorityScore", 50).coerceIn(0, 100),
                    rationale = obj.optString("rationale", "Assess water depth and vulnerable household needs."),
                    likelyDuplicateId = dupId,
                    duplicateReason = dupReason,
                    recommendedUnitName = recUnit,
                    weatherRiskNote = obj.optString("weatherRiskNote", brgyInfo.waterwayNote)
                )
            )
        }
    } catch (e: TimeoutCancellationException) {
        Log.e(AI_TAG, "AI triage timed out", e)
        Result.failure(Exception("AI risk analysis timed out. You can still submit the report manually."))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(AI_TAG, "AI triage failed", e)
        Result.failure(e)
    }

    suspend fun generateFloodRiskOutlook(
        incidents: List<Incident>,
        centers: List<EvacuationCenter>,
        units: List<RescueUnit>,
        reliefItems: List<ReliefItem>,
        onChunk: (String) -> Unit
    ): Result<String> = try {
        val incSummary = incidents.groupBy { it.barangay }.entries
            .sortedByDescending { it.value.size }
            .take(8)
            .joinToString("\n") { (brgy, list) ->
                val crit = list.count { SeverityLevel.fromRaw(it.severity) == SeverityLevel.CRITICAL }
                val aff = list.sumOf { it.affectedCount }
                "- $brgy: ${list.size} reports ($crit critical), ~$aff affected"
            }.ifBlank { "No active reports logged yet." }

        val centerSummary = centers.joinToString("\n") { c ->
            "- ${c.name} (${c.barangay}): ${c.occupancy}/${c.capacity} (${c.status}, route ${c.routeStatus})"
        }.ifBlank { "No evacuation centers logged yet." }

        val availableUnits = units.count { RescueUnitStatus.fromRaw(it.status) == RescueUnitStatus.AVAILABLE }
        val lowStock = reliefItems.filter { it.quantity <= it.lowStockThreshold }.joinToString(", ") { it.name }
            .ifBlank { "All tracked stocks above threshold" }

        val prompt = """
            Provide a crisp, actionable 4-bullet Flood Risk & Resource Decision-Support Brief for Pagadian City CDRRMO and barangays based on current data:

            Reports by barangay:
            $incSummary

            Evacuation centers:
            $centerSummary

            Available rescue units: $availableUnits of ${units.size}
            Low-stock relief alerts: $lowStock

            Focus on: (1) high-risk barangay watchpoints (Balangasan Creek, Illana Bay coast, Labangan tributaries), (2) priority areas for pre-emptive action, (3) responder allocation suggestion, (4) relief readiness note. Remind briefly that this is AI decision support, not an automated command order.
        """.trimIndent()

        val result = runWithFallback(primaryOutlookModel, fallbackOutlookModel) { model ->
            val sb = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    sb.append(delta)
                    onChunk(sb.toString())
                }
            }
            sb.toString()
        }
        if (result.isBlank()) {
            Result.failure(IllegalStateException("AI returned an empty risk brief."))
        } else {
            Result.success(result)
        }
    } catch (e: TimeoutCancellationException) {
        Log.e(AI_TAG, "AI outlook timed out", e)
        Result.failure(Exception("AI Flood Risk Brief timed out. Please try again."))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(AI_TAG, "AI outlook failed", e)
        Result.failure(e)
    }
}
