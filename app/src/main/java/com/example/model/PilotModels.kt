package com.example.model

import org.json.JSONArray
import org.json.JSONObject

enum class PilotActionType(val label: String, val isExternalActivity: Boolean, val isHighImpact: Boolean) {
    SET_ALARM("Alarm", isExternalActivity = true, isHighImpact = false),
    SET_TIMER("Timer", isExternalActivity = true, isHighImpact = false),
    OPEN_MAP("Maps", isExternalActivity = true, isHighImpact = false),
    WEB_SEARCH("Search", isExternalActivity = true, isHighImpact = false),
    OPEN_URL("Browser", isExternalActivity = true, isHighImpact = false),
    DRAFT_EMAIL("Email", isExternalActivity = true, isHighImpact = true),
    DRAFT_SMS("Message", isExternalActivity = true, isHighImpact = true),
    DIAL_NUMBER("Dialer", isExternalActivity = true, isHighImpact = true),
    CREATE_CALENDAR_EVENT("Calendar", isExternalActivity = true, isHighImpact = false),
    OPEN_SETTINGS("Settings", isExternalActivity = true, isHighImpact = false),
    OPEN_CAMERA("Camera", isExternalActivity = true, isHighImpact = false),
    SHARE_TEXT("Share", isExternalActivity = true, isHighImpact = true),
    COPY_TO_CLIPBOARD("Clipboard", isExternalActivity = false, isHighImpact = false),
    LAUNCH_APP("Launch App", isExternalActivity = true, isHighImpact = false),
    ANSWER_ONLY("Briefing", isExternalActivity = false, isHighImpact = false);

    companion object {
        fun fromRaw(raw: String): PilotActionType {
            return entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
                ?: ANSWER_ONLY
        }
    }
}

enum class PlannerSource(val displayLabel: String) {
    GEMINI_PRIMARY("Gemini 4 Hydrogen"),
    GEMINI_FALLBACK_LITE("Gemini 3.5 Flash-Lite"),
    OFFLINE_FALLBACK("Offline Fallback"),
    CACHED_REPLAY("Cached Replay")
}

enum class StepExecutionStatus {
    PENDING,
    RUNNING,
    EXECUTED,
    FAILED,
    SKIPPED
}

data class PilotActionStep(
    val id: String,
    val actionType: PilotActionType,
    val title: String,
    val detail: String,
    val primaryParam: String = "",
    val secondaryParam: String = "",
    val tertiaryParam: String = "",
    val numericParam: Int = 0,
    val extraNumericParam: Int = 0,
    val validationHint: String = "",
    val isEnabled: Boolean = true,
    val status: StepExecutionStatus = StepExecutionStatus.PENDING,
    val executionMessage: String? = null
)

data class PilotPlan(
    val id: String,
    val userPrompt: String,
    val planTitle: String,
    val summary: String,
    val safetyNote: String,
    val source: PlannerSource,
    val latencyMs: Long,
    val ttftMs: Long = latencyMs,
    val steps: List<PilotActionStep>
)

sealed interface PilotUiState {
    data object Idle : PilotUiState
    data class Loading(val prompt: String) : PilotUiState
    data class Streaming(val prompt: String, val bytesReceived: Int, val modelLabel: String) : PilotUiState
    data class Success(val plan: PilotPlan) : PilotUiState
    data class Error(
        val prompt: String,
        val message: String,
        val canOfferOfflineFallback: Boolean,
        val isMissingFirebaseConfig: Boolean = false,
        val isAppCheckError: Boolean = false
    ) : PilotUiState
}

data class GuidedQueueState(
    val currentStepIndex: Int,
    val totalSteps: Int,
    val currentStepId: String,
    val currentStepTitle: String,
    val waitingForResume: Boolean,
    val launchedExternalIntent: Boolean
)

data class TelemetrySnapshot(
    val activeModel: String = "gemini-4-hydrogen",
    val lastSource: String = "Not yet run",
    val lastTtftMs: Long = 0L,
    val lastTotalLatencyMs: Long = 0L,
    val firebaseInitialized: Boolean = true,
    val appCheckConfigured: Boolean = true,
    val appCheckDebugToken: String? = null,
    val firebaseProjectId: String? = null,
    val isOnline: Boolean = true,
    val installedCuratedAppsCount: Int = 0,
    val lastError: String? = null
)

data class CuratedAppEntry(
    val displayName: String,
    val packageName: String,
    val aliases: List<String>
)

object CuratedAppRegistry {
    val entries = listOf(
        CuratedAppEntry("TextNow", "com.enflick.android.TextNow", listOf("textnow", "text now")),
        CuratedAppEntry("WhatsApp", "com.whatsapp", listOf("whatsapp", "whats app")),
        CuratedAppEntry("Spotify", "com.spotify.music", listOf("spotify")),
        CuratedAppEntry("YouTube", "com.google.android.youtube", listOf("youtube", "yt")),
        CuratedAppEntry("Gmail", "com.google.android.gm", listOf("gmail", "google mail")),
        CuratedAppEntry("Google Maps", "com.google.android.apps.maps", listOf("google maps", "maps")),
        CuratedAppEntry("Slack", "com.Slack", listOf("slack")),
        CuratedAppEntry("Notion", "notion.id", listOf("notion")),
        CuratedAppEntry("Clock", "com.google.android.deskclock", listOf("clock", "deskclock")),
        CuratedAppEntry("Calendar", "com.google.android.calendar", listOf("google calendar", "calendar"))
    )

    fun resolvePackage(queryOrPackage: String): CuratedAppEntry? {
        val clean = queryOrPackage.trim().lowercase()
        if (clean.isEmpty()) return null
        return entries.firstOrNull { entry ->
            entry.packageName.equals(clean, ignoreCase = true) ||
                entry.displayName.equals(clean, ignoreCase = true) ||
                entry.aliases.any { alias -> alias in clean }
        }
    }
}

enum class TextNowActivityType(val label: String, val defaultPoints: Int) {
    CHECK_IN("Daily Check-In", 25),
    OFFER("Offer Session", 100),
    REFERRAL("Referral Bonus", 250),
    WEEKLY_GOAL("Milestone Bonus", 50)
}

data class QuickMission(
    val title: String,
    val prompt: String,
    val category: String
)

val DEFAULT_QUICK_MISSIONS = listOf(
    QuickMission(
        title = "Morning Alarm",
        prompt = "Set a 7:15 AM alarm labeled Morning Focus and create a 9:00 AM standup calendar event for 30 minutes",
        category = "Routine"
    ),
    QuickMission(
        title = "Coffee Route",
        prompt = "Navigate to the nearest specialty coffee shop on Maps",
        category = "Maps"
    ),
    QuickMission(
        title = "Pomodoro 25m",
        prompt = "Start a 25 minute deep work timer and open Display settings",
        category = "Focus"
    ),
    QuickMission(
        title = "Client Follow-Up",
        prompt = "Draft a polite follow-up email about tomorrow's product demo and copy the draft to clipboard using {{prev_output}}",
        category = "Comms"
    ),
    QuickMission(
        title = "Spotify Focus",
        prompt = "Open Spotify and start a 30 minute deep focus timer",
        category = "Media"
    )
)

data class TextNowWorkflow(
    val id: String,
    val title: String,
    val badge: String,
    val durationLabel: String,
    val summary: String,
    val geminiPrompt: String
)

val TEXTNOW_POINT_WORKFLOWS = listOf(
    TextNowWorkflow(
        id = "tn_daily_checkin",
        title = "Daily Check-In & Streak",
        badge = "STREAK",
        durationLabel = "2 min/day",
        summary = "Schedule a daily 9:00 AM check-in alarm, launch TextNow manually, and copy a streak checklist.",
        geminiPrompt = "Create a TextNow point earning workflow for daily check-in and streak maintenance: set a 9:00 AM alarm labeled TextNow Daily Check-In, launch the TextNow app (com.enflick.android.TextNow), and copy a concise 3-step daily bonus checklist to clipboard."
    ),
    TextNowWorkflow(
        id = "tn_offer_sprint",
        title = "Timed Offerwall Sprint",
        badge = "OFFERS",
        durationLabel = "10 min",
        summary = "Run a 10-minute focus timer, open TextNow, and review tips for picking high-value legitimate offers.",
        geminiPrompt = "Create a 10-minute TextNow point earning sprint workflow: start a 10 minute timer labeled TextNow Offer Sprint, launch TextNow (com.enflick.android.TextNow), and provide a helpful briefing on choosing legitimate high-point offers and avoiding spam."
    ),
    TextNowWorkflow(
        id = "tn_referral_share",
        title = "Referral Invite Share",
        badge = "REFERRAL",
        durationLabel = "3 min",
        summary = "Draft a friendly referral invite message, copy it to clipboard, and open the system share sheet.",
        geminiPrompt = "Create a TextNow referral point earning workflow: write a friendly referral invite message explaining TextNow free calling/texting in an ANSWER_ONLY step, then copy {{prev_output}} to clipboard, and open the Android share sheet with {{prev_output}}."
    ),
    TextNowWorkflow(
        id = "tn_weekly_schedule",
        title = "Weekly Points Schedule",
        badge = "PLANNER",
        durationLabel = "15 min blocks",
        summary = "Block a 15-minute TextNow points session on Calendar and plan a realistic weekly point goal.",
        geminiPrompt = "Create a weekly TextNow point earning workflow: create a 15 minute calendar event starting in 60 minutes titled TextNow Points Session, and give me a structured weekly routine to reach 500 points cleanly without violating app terms."
    )
)

object PilotStepSerializer {
    fun stepsToJson(steps: List<PilotActionStep>): String {
        val arr = JSONArray()
        steps.forEach { step ->
            arr.put(
                JSONObject().apply {
                    put("id", step.id)
                    put("actionType", step.actionType.name)
                    put("title", step.title)
                    put("detail", step.detail)
                    put("primaryParam", step.primaryParam)
                    put("secondaryParam", step.secondaryParam)
                    put("tertiaryParam", step.tertiaryParam)
                    put("numericParam", step.numericParam)
                    put("extraNumericParam", step.extraNumericParam)
                    put("validationHint", step.validationHint)
                    put("isEnabled", step.isEnabled)
                    put("status", step.status.name)
                    put("executionMessage", step.executionMessage ?: "")
                }
            )
        }
        return arr.toString()
    }

    fun stepsFromJson(rawJson: String): List<PilotActionStep> {
        if (rawJson.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(rawJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val statusRaw = obj.optString("status", StepExecutionStatus.PENDING.name)
                    val status = StepExecutionStatus.entries.firstOrNull { it.name == statusRaw }
                        ?: StepExecutionStatus.PENDING
                    val execMsg = obj.optString("executionMessage", "").ifBlank { null }
                    add(
                        PilotActionStep(
                            id = obj.optString("id", "step_$i"),
                            actionType = PilotActionType.fromRaw(obj.optString("actionType")),
                            title = obj.optString("title", "Action"),
                            detail = obj.optString("detail", ""),
                            primaryParam = obj.optString("primaryParam", ""),
                            secondaryParam = obj.optString("secondaryParam", ""),
                            tertiaryParam = obj.optString("tertiaryParam", ""),
                            numericParam = obj.optInt("numericParam", 0),
                            extraNumericParam = obj.optInt("extraNumericParam", 0),
                            validationHint = obj.optString("validationHint", ""),
                            isEnabled = obj.optBoolean("isEnabled", true),
                            status = status,
                            executionMessage = execMsg
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun extractPlaceholders(template: String): List<String> {
        return Regex("\\{([a-zA-Z0-9_]+)\\}")
            .findAll(template)
            .map { it.groupValues[1] }
            .filter { it != "prev_output" }
            .distinct()
            .toList()
    }
}
