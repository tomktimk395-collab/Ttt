package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.model.CuratedAppRegistry
import com.example.model.PilotActionStep
import com.example.model.PilotActionType
import com.example.model.PilotPlan
import com.example.model.PlannerSource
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
import java.util.UUID

private const val TAG = "GeminiPilotRepo"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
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

data class GeminiPlanResult(
    val plan: PilotPlan,
    val rawJson: String
)

class GeminiPilotRepository {

    private val curatedAppsListText = CuratedAppRegistry.entries.joinToString("\n") {
        "- ${it.displayName}: ${it.packageName}"
    }

    private val pilotSystemInstruction = content {
        text(
            """
            You are Pocket Pilot, an intelligent Android device task planner and agent controller.
            Convert any user request (or screenshot/photo) into a clear, actionable, multi-step Android execution plan using the exact JSON schema.

            Available actionType values and parameter conventions:
            1. SET_ALARM:
               - primaryParam: alarm label/message
               - numericParam: HHMM in 24-hour format (e.g. 730 for 7:30 AM, 1945 for 7:45 PM). Default 800 if unspecified.
            2. SET_TIMER:
               - primaryParam: timer label
               - numericParam: duration in seconds (e.g. 1500 for 25 minutes).
            3. OPEN_MAP:
               - primaryParam: destination or place search query
               - secondaryParam: "navigate" for turn-by-turn navigation, or "search" to view on map.
            4. WEB_SEARCH:
               - primaryParam: concise search query.
            5. OPEN_URL:
               - primaryParam: full https:// URL.
            6. DRAFT_EMAIL:
               - primaryParam: recipient email (or "" if not specified)
               - secondaryParam: email subject
               - tertiaryParam: complete email body text.
            7. DRAFT_SMS:
               - primaryParam: phone number or "" if not provided
               - secondaryParam: complete SMS message body.
            8. DIAL_NUMBER:
               - primaryParam: phone number digits or "".
            9. CREATE_CALENDAR_EVENT:
               - primaryParam: event title
               - secondaryParam: description
               - tertiaryParam: location
               - numericParam: duration in minutes (default 30)
               - extraNumericParam: minutes from now when event starts (default 60).
            10. OPEN_SETTINGS:
                - primaryParam: one of "wifi", "bluetooth", "display", "sound", "battery", "location", "apps", "general".
            11. OPEN_CAMERA:
                - primaryParam: "photo" or "video".
            12. SHARE_TEXT:
                - primaryParam: text content to share (may use {{prev_output}} to chain prior step output)
                - secondaryParam: share sheet title.
            13. COPY_TO_CLIPBOARD:
                - primaryParam: exact text to copy to clipboard (may use {{prev_output}} to chain prior step output)
                - secondaryParam: clipboard label.
            14. LAUNCH_APP:
                - primaryParam: exact Android package name from this curated list (or app name):
            $curatedAppsListText
                - secondaryParam: human-friendly app name.
            15. ANSWER_ONLY:
                - primaryParam: thorough, helpful response, drafted text, or checklist.

            Rules:
            - Break complex requests into logical sequential steps (1 to 6 steps).
            - Always fill human-readable title and detail on every step.
            - Set validationHint whenever an important parameter is missing or needs user input (e.g. "Add recipient email before running" or "Add phone number before dialing"); otherwise leave validationHint empty "".
            - Support workflow chaining: if a prior ANSWER_ONLY step drafts text/summary that a following COPY_TO_CLIPBOARD, SHARE_TEXT, or DRAFT_EMAIL step should reuse, set that parameter to "{{prev_output}}".
            - Include a concise safetyNote when actions open system composers/dialers, launch external apps, or modify alarms.
            - Never invent fake phone numbers or fake email addresses; leave primaryParam empty "" if unknown and explain in validationHint.
            - For reward/point-earning workflows (such as TextNow), plan ONLY legitimate, user-initiated productivity steps (reminders, timers, manual app launch, referrals, checklists). Never propose automated ad-clicking, bots, or accessibility auto-tappers.
            """.trimIndent()
        )
    }

    private val pilotResponseSchema = Schema.obj(
        properties = mapOf(
            "planTitle" to Schema.string(description = "Short 2-5 word title for this mission plan"),
            "summary" to Schema.string(description = "1-2 sentence overview of what the plan accomplishes"),
            "safetyNote" to Schema.string(description = "Brief note on user confirmation or device safety"),
            "steps" to Schema.array(
                description = "Ordered list of executable Android action steps",
                items = Schema.obj(
                    properties = mapOf(
                        "actionType" to Schema.enumeration(
                            values = PilotActionType.entries.map { it.name },
                            description = "Exact Android action type"
                        ),
                        "title" to Schema.string(description = "Short imperative step title"),
                        "detail" to Schema.string(description = "Human-readable description of parameters"),
                        "primaryParam" to Schema.string(description = "Primary string parameter"),
                        "secondaryParam" to Schema.string(description = "Secondary string parameter"),
                        "tertiaryParam" to Schema.string(description = "Tertiary string parameter"),
                        "numericParam" to Schema.integer(description = "Primary integer parameter"),
                        "extraNumericParam" to Schema.integer(description = "Secondary integer parameter"),
                        "validationHint" to Schema.string(description = "Optional hint if user needs to supply a missing field")
                    ),
                    optionalProperties = listOf(
                        "secondaryParam",
                        "tertiaryParam",
                        "numericParam",
                        "extraNumericParam",
                        "validationHint"
                    )
                )
            )
        ),
        optionalProperties = listOf("safetyNote")
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = pilotResponseSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = pilotSystemInstruction
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = pilotSystemInstruction
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    suspend fun planCommand(
        userPrompt: String,
        onStreamingProgress: (bytesReceived: Int, modelLabel: String) -> Unit
    ): GeminiPlanResult {
        return executeWithFailover(userPrompt, onStreamingProgress) { model, modelLabel ->
            streamContent(
                model = model,
                promptContent = content { text(userPrompt) },
                modelLabel = modelLabel,
                onStreamingProgress = onStreamingProgress
            )
        }
    }

    suspend fun planCommandWithImage(
        userPrompt: String,
        bitmap: Bitmap,
        onStreamingProgress: (bytesReceived: Int, modelLabel: String) -> Unit
    ): GeminiPlanResult {
        val effectivePrompt = userPrompt.ifBlank {
            "Inspect this image/screenshot and generate actionable Android steps (calendar event, map location, email/SMS draft, URL, or summary)."
        }
        return executeWithFailover(effectivePrompt, onStreamingProgress) { model, modelLabel ->
            val promptContent = content {
                image(bitmap)
                text(effectivePrompt)
            }
            streamContent(
                model = model,
                promptContent = promptContent,
                modelLabel = modelLabel,
                onStreamingProgress = onStreamingProgress
            )
        }
    }

    suspend fun learnFromDemonstration(
        demonstrationPrompt: String,
        screenshots: List<Bitmap>,
        goalTitle: String,
        onStreamingProgress: (bytesReceived: Int, modelLabel: String) -> Unit
    ): GeminiPlanResult {
        val label = goalTitle.ifBlank { "Watch & Learn Workflow" }
        return executeWithFailover(label, onStreamingProgress) { model, modelLabel ->
            val promptContent = content {
                screenshots.take(4).forEach { frame ->
                    image(frame)
                }
                text(demonstrationPrompt)
            }
            streamContent(
                model = model,
                promptContent = promptContent,
                modelLabel = modelLabel,
                onStreamingProgress = onStreamingProgress
            )
        }
    }

    suspend fun refinePlan(
        chatHistory: List<Content>,
        refinementPrompt: String,
        onStreamingProgress: (bytesReceived: Int, modelLabel: String) -> Unit
    ): GeminiPlanResult {
        return executeWithFailover(refinementPrompt, onStreamingProgress) { model, modelLabel ->
            val chat = model.startChat(history = chatHistory)
            val buffer = StringBuilder()
            var ttft = 0L
            val attemptStart = System.currentTimeMillis()
            chat.sendMessageStream(refinementPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    if (ttft == 0L) ttft = System.currentTimeMillis() - attemptStart
                    buffer.append(delta)
                    onStreamingProgress(buffer.length, modelLabel)
                }
            }
            buffer.toString() to ttft
        }
    }

    private suspend fun executeWithFailover(
        promptLabel: String,
        onStreamingProgress: (bytesReceived: Int, modelLabel: String) -> Unit,
        runner: suspend (model: GenerativeModel, modelLabel: String) -> Pair<String, Long>
    ): GeminiPlanResult {
        val startMs = System.currentTimeMillis()
        var usedSource = PlannerSource.GEMINI_PRIMARY

        val (rawJson, ttftMs) = try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                runner(primaryModel, PlannerSource.GEMINI_PRIMARY.displayLabel)
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over to $FALLBACK_MODEL", e)
            usedSource = PlannerSource.GEMINI_FALLBACK_LITE
            withTimeout(FALLBACK_TIMEOUT_MS) {
                runner(fallbackModel, PlannerSource.GEMINI_FALLBACK_LITE.displayLabel)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; failing over to $FALLBACK_MODEL", e)
            usedSource = PlannerSource.GEMINI_FALLBACK_LITE
            withTimeout(FALLBACK_TIMEOUT_MS) {
                runner(fallbackModel, PlannerSource.GEMINI_FALLBACK_LITE.displayLabel)
            }
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("Gemini returned an empty action plan.")
        }

        val elapsed = System.currentTimeMillis() - startMs
        val plan = parsePlanJson(
            rawJson = rawJson,
            userPrompt = promptLabel,
            source = usedSource,
            latencyMs = elapsed,
            ttftMs = if (ttftMs > 0L) ttftMs else elapsed
        )
        return GeminiPlanResult(plan = plan, rawJson = rawJson)
    }

    private suspend fun streamContent(
        model: GenerativeModel,
        promptContent: Content,
        modelLabel: String,
        onStreamingProgress: (bytesReceived: Int, modelLabel: String) -> Unit
    ): Pair<String, Long> {
        val buffer = StringBuilder()
        var ttft = 0L
        val attemptStart = System.currentTimeMillis()
        model.generateContentStream(promptContent).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                if (ttft == 0L) ttft = System.currentTimeMillis() - attemptStart
                buffer.append(delta)
                onStreamingProgress(buffer.length, modelLabel)
            }
        }
        return buffer.toString() to ttft
    }

    companion object {
        fun parsePlanJson(
            rawJson: String,
            userPrompt: String,
            source: PlannerSource,
            latencyMs: Long,
            ttftMs: Long = latencyMs
        ): PilotPlan {
            val root = JSONObject(rawJson)
            val planTitle = root.optString("planTitle", "Mission Plan").ifBlank { "Mission Plan" }
            val summary = root.optString("summary", "Structured Android device execution plan.")
            val safetyNote = root.optString("safetyNote", "")
            val stepsArray = root.getJSONArray("steps")

            val steps = buildList {
                for (i in 0 until stepsArray.length()) {
                    val obj = stepsArray.getJSONObject(i)
                    val actionType = PilotActionType.fromRaw(obj.optString("actionType"))
                    add(
                        PilotActionStep(
                            id = UUID.randomUUID().toString(),
                            actionType = actionType,
                            title = obj.optString("title", actionType.label),
                            detail = obj.optString("detail", ""),
                            primaryParam = obj.optString("primaryParam", ""),
                            secondaryParam = obj.optString("secondaryParam", ""),
                            tertiaryParam = obj.optString("tertiaryParam", ""),
                            numericParam = obj.optInt("numericParam", 0),
                            extraNumericParam = obj.optInt("extraNumericParam", 0),
                            validationHint = obj.optString("validationHint", "")
                        )
                    )
                }
            }

            if (steps.isEmpty()) {
                throw IllegalStateException("Gemini returned zero action steps.")
            }

            return PilotPlan(
                id = UUID.randomUUID().toString(),
                userPrompt = userPrompt,
                planTitle = planTitle,
                summary = summary,
                safetyNote = safetyNote,
                source = source,
                latencyMs = latencyMs,
                ttftMs = ttftMs,
                steps = steps
            )
        }
    }
}
