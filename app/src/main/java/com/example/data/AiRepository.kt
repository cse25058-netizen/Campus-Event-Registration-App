package com.example.data

import android.util.Log
import com.example.model.Announcement
import com.example.model.CampusEvent
import com.example.model.Registration
import com.example.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AiRecommendation(
    val eventId: String,
    val reason: String,
    val matchScore: Int
)

data class SmartSearchResult(
    val matchedEventIds: List<String>,
    val summary: String
)

data class ChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String
)

private const val AI_TAG = "CampusAiRepo"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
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

class AiRepository {

    private fun createTextModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstruction: Content? = null
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            maxOutputTokens = 4096
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = systemInstruction
    )

    private val assistantSystemInstruction = content {
        text(
            "You are Campus Connect AI, a concise, helpful university campus event assistant. " +
                "Answer student questions accurately using ONLY the provided live campus events, schedules, venues, " +
                "seat availability, and campus announcements. If asked about an event not in the context, clearly say so."
        )
    }

    private val primaryChatModel by lazy {
        createTextModel(PRIMARY_MODEL, ThinkingLevel.LOW, assistantSystemInstruction)
    }
    private val fallbackChatModel by lazy {
        createTextModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, assistantSystemInstruction)
    }

    private val primaryWriterModel by lazy {
        createTextModel(PRIMARY_MODEL, ThinkingLevel.LOW)
    }
    private val fallbackWriterModel by lazy {
        createTextModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

    private val recommendationSchema = Schema.obj(
        properties = mapOf(
            "recommendations" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "eventId" to Schema.string(description = "Exact ID of the recommended event"),
                        "reason" to Schema.string(description = "Concise personalized 1-sentence reason"),
                        "matchScore" to Schema.integer(description = "Relevance score from 60 to 99")
                    )
                ),
                description = "Up to 4 recommended upcoming campus events"
            )
        )
    )

    private fun recommendationConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = recommendationSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val primaryRecommendationModel by lazy {
        Firebase.ai.generativeModel(PRIMARY_MODEL, generationConfig = recommendationConfig(ThinkingLevel.LOW))
    }
    private val fallbackRecommendationModel by lazy {
        Firebase.ai.generativeModel(FALLBACK_MODEL, generationConfig = recommendationConfig(ThinkingLevel.MINIMAL))
    }

    private val smartSearchSchema = Schema.obj(
        properties = mapOf(
            "matchedEventIds" to Schema.array(
                items = Schema.string(),
                description = "IDs of matching campus events ordered by relevance"
            ),
            "summary" to Schema.string(description = "Brief 1-sentence explanation of the search results")
        )
    )

    private fun smartSearchConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = smartSearchSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val primarySearchModel by lazy {
        Firebase.ai.generativeModel(PRIMARY_MODEL, generationConfig = smartSearchConfig(ThinkingLevel.LOW))
    }
    private val fallbackSearchModel by lazy {
        Firebase.ai.generativeModel(FALLBACK_MODEL, generationConfig = smartSearchConfig(ThinkingLevel.MINIMAL))
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_REGEX.containsMatchIn(message) ||
                TRANSIENT_PHRASES.any { it in message }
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
            Log.w(AI_TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(AI_TAG, "Primary model transient failure; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun formatEventsContext(events: List<CampusEvent>): String {
        if (events.isEmpty()) return "No published campus events currently exist."
        val sdf = SimpleDateFormat("MMM d, yyyy h:mm a", Locale.US)
        return events.take(25).joinToString("\n") { e ->
            "- ID: ${e.id} | Title: ${e.title} | Category: ${e.category} | Venue: ${e.venue} | " +
                "Starts: ${sdf.format(Date(e.startTimeMillis))} | Seats Left: ${e.availableSeats}/${e.capacity} | " +
                "Status: ${e.status} | Organizer: ${e.organizerName}"
        }
    }

    suspend fun getEventRecommendations(
        profile: UserProfile?,
        events: List<CampusEvent>,
        pastRegistrations: List<Registration>
    ): Result<List<AiRecommendation>> {
        if (events.isEmpty()) return Result.success(emptyList())
        return try {
            val registeredIds = pastRegistrations.filter { it.status != "cancelled" }.map { it.eventId }.toSet()
            val candidateEvents = events.filter { it.id !in registeredIds && it.status == "published" }
            if (candidateEvents.isEmpty()) return Result.success(emptyList())

            val prompt = buildString {
                appendLine("Recommend up to 4 best campus events for this student.")
                appendLine("Student Department: ${profile?.department?.ifBlank { "General" } ?: "General"}")
                appendLine("Student Course/Semester: ${profile?.course.orEmpty()} ${profile?.semester.orEmpty()}")
                appendLine("Student Interests: ${profile?.interests?.joinToString(", ").orEmpty()}")
                appendLine("Previously Registered Categories: ${pastRegistrations.joinToString(", ") { it.eventCategory }}")
                appendLine("Available Events:")
                appendLine(formatEventsContext(candidateEvents))
            }

            val jsonStr = runWithFallback(primaryRecommendationModel, fallbackRecommendationModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }

            if (jsonStr.isBlank()) {
                return Result.failure(IllegalStateException("AI returned an empty recommendation response."))
            }

            val root = JSONObject(jsonStr)
            val arr = root.optJSONArray("recommendations")
            val validIds = candidateEvents.map { it.id }.toSet()
            val list = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val eventId = obj.optString("eventId")
                        if (eventId in validIds) {
                            add(
                                AiRecommendation(
                                    eventId = eventId,
                                    reason = obj.optString("reason", "Matches your academic profile and campus interests."),
                                    matchScore = obj.optInt("matchScore", 88).coerceIn(60, 99)
                                )
                            )
                        }
                    }
                }
            }
            Result.success(list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: TimeoutCancellationException) {
            Log.e(AI_TAG, "Recommendation timed out", e)
            Result.failure(Exception("AI recommendations timed out. Please try again."))
        } catch (e: Exception) {
            Log.e(AI_TAG, "Recommendation failed", e)
            Result.failure(e)
        }
    }

    suspend fun smartSearchEvents(
        naturalQuery: String,
        events: List<CampusEvent>
    ): Result<SmartSearchResult> {
        if (events.isEmpty()) return Result.success(SmartSearchResult(emptyList(), "No events available yet."))
        return try {
            val prompt = buildString {
                appendLine("Match campus events for the natural-language search query: \"$naturalQuery\"")
                appendLine("Events Catalog:")
                appendLine(formatEventsContext(events))
            }
            val jsonStr = runWithFallback(primarySearchModel, fallbackSearchModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }
            if (jsonStr.isBlank()) {
                return Result.failure(IllegalStateException("AI search returned an empty response."))
            }
            val root = JSONObject(jsonStr)
            val arr = root.optJSONArray("matchedEventIds")
            val validIds = events.map { it.id }.toSet()
            val ids = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val id = arr.optString(i)
                        if (id in validIds) add(id)
                    }
                }
            }
            val summary = root.optString("summary", "Found ${ids.size} matching campus events.")
            Result.success(SmartSearchResult(ids, summary))
        } catch (e: CancellationException) {
            throw e
        } catch (e: TimeoutCancellationException) {
            Log.e(AI_TAG, "Smart search timed out", e)
            Result.failure(Exception("Smart search timed out. Please try again."))
        } catch (e: Exception) {
            Log.e(AI_TAG, "Smart search failed", e)
            Result.failure(e)
        }
    }

    suspend fun streamEventDescription(
        title: String,
        category: String,
        venue: String,
        organizer: String,
        onPartial: (String) -> Unit
    ): Result<String> {
        return try {
            val prompt = """
                Write a compelling, professional campus event description (2 concise paragraphs, max 120 words) for:
                - Title: $title
                - Category: $category
                - Venue: $venue
                - Organizer: $organizer
                Include who should attend, what participants will learn or experience, and why they should reserve their QR seat early. Plain text only, no markdown headers.
            """.trimIndent()
            val fullText = runWithFallback(primaryWriterModel, fallbackWriterModel) { model ->
                val sb = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        sb.append(delta)
                        onPartial(sb.toString())
                    }
                }
                sb.toString()
            }
            if (fullText.isBlank()) Result.failure(IllegalStateException("Empty description returned."))
            else Result.success(fullText.trim())
        } catch (e: CancellationException) {
            throw e
        } catch (e: TimeoutCancellationException) {
            Log.e(AI_TAG, "Description generation timed out", e)
            Result.failure(Exception("Description generation timed out. Please try again."))
        } catch (e: Exception) {
            Log.e(AI_TAG, "Description generation failed", e)
            Result.failure(e)
        }
    }

    suspend fun streamAnnouncementCopy(
        topic: String,
        eventTitle: String,
        priority: String,
        onPartial: (String) -> Unit
    ): Result<String> {
        return try {
            val prompt = """
                Write a crisp, high-engagement university campus announcement message (max 70 words) about:
                - Topic: $topic
                - Related Event: ${eventTitle.ifBlank { "General Campus" }}
                - Priority: $priority
                Plain text only, clear call-to-action for students.
            """.trimIndent()
            val fullText = runWithFallback(primaryWriterModel, fallbackWriterModel) { model ->
                val sb = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        sb.append(delta)
                        onPartial(sb.toString())
                    }
                }
                sb.toString()
            }
            if (fullText.isBlank()) Result.failure(IllegalStateException("Empty announcement returned."))
            else Result.success(fullText.trim())
        } catch (e: CancellationException) {
            throw e
        } catch (e: TimeoutCancellationException) {
            Log.e(AI_TAG, "Announcement generation timed out", e)
            Result.failure(Exception("Announcement generation timed out. Please try again."))
        } catch (e: Exception) {
            Log.e(AI_TAG, "Announcement generation failed", e)
            Result.failure(e)
        }
    }

    suspend fun streamAssistantReply(
        userMessage: String,
        history: List<ChatMessage>,
        events: List<CampusEvent>,
        announcements: List<Announcement>,
        profile: UserProfile?,
        onPartial: (String) -> Unit
    ): Result<String> {
        return try {
            val chatHistory = history.takeLast(10).map { msg ->
                content(if (msg.isUser) "user" else "model") { text(msg.text) }
            }
            val contextualPrompt = buildString {
                appendLine("Student Context: ${profile?.fullName ?: "Student"}, Dept: ${profile?.department ?: "General"}, Sem: ${profile?.semester ?: ""}")
                appendLine("Live Campus Events:")
                appendLine(formatEventsContext(events))
                if (announcements.isNotEmpty()) {
                    appendLine("Recent Announcements:")
                    announcements.take(5).forEach { a ->
                        appendLine("- [${a.priority}] ${a.title}: ${a.message}")
                    }
                }
                appendLine("Student Question: $userMessage")
            }

            val fullReply = runWithFallback(primaryChatModel, fallbackChatModel) { model ->
                val chat = model.startChat(history = chatHistory)
                val sb = StringBuilder()
                chat.sendMessageStream(contextualPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        sb.append(delta)
                        onPartial(sb.toString())
                    }
                }
                sb.toString()
            }
            if (fullReply.isBlank()) Result.failure(IllegalStateException("Assistant returned an empty reply."))
            else Result.success(fullReply.trim())
        } catch (e: CancellationException) {
            throw e
        } catch (e: TimeoutCancellationException) {
            Log.e(AI_TAG, "Assistant timed out", e)
            Result.failure(Exception("Campus AI Assistant timed out. Please try again."))
        } catch (e: Exception) {
            Log.e(AI_TAG, "Assistant failed", e)
            Result.failure(e)
        }
    }
}
