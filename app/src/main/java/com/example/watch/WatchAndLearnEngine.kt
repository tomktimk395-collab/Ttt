package com.example.watch

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import com.example.data.MissionHistoryEntity
import com.example.model.PilotActionStep
import com.example.model.PilotActionType
import java.util.UUID

enum class WatchEventKind(val label: String) {
    ACTION_EXECUTED("Executed Action"),
    EXTERNAL_APP_RETURN("Returned from App"),
    CLIPBOARD_COPIED("Copied Text"),
    NOTE_ADDED("User Note")
}

data class WatchObservedEvent(
    val id: String = UUID.randomUUID().toString(),
    val kind: WatchEventKind,
    val actionType: PilotActionType? = null,
    val title: String,
    val summary: String,
    val primaryParam: String = "",
    val secondaryParam: String = "",
    val tertiaryParam: String = "",
    val numericParam: Int = 0,
    val dwellSeconds: Int = 0,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class WatchSessionState(
    val isRecording: Boolean = false,
    val startedAtMillis: Long = 0L,
    val watchClipboard: Boolean = true,
    val events: List<WatchObservedEvent> = emptyList(),
    val screenshots: List<Bitmap> = emptyList(),
    val goalNote: String = "",
    val awaitingExternalReturnFor: String? = null,
    val externalLaunchTimestampMillis: Long = 0L,
    val lastCapturedClipboardText: String = ""
)

data class FrequentPatternSuggestion(
    val normalizedPrompt: String,
    val displayTitle: String,
    val repeatCount: Int,
    val samplePrompt: String
)

class WatchSessionRecorder {

    fun detectRepeatedPatterns(missions: List<MissionHistoryEntity>): List<FrequentPatternSuggestion> {
        if (missions.isEmpty()) return emptyList()
        return missions
            .groupBy { it.prompt.trim().lowercase().replace(Regex("\\s+"), " ") }
            .filter { (key, group) -> key.isNotBlank() && group.size >= 2 }
            .map { (key, group) ->
                val latest = group.maxByOrNull { it.timestampMillis } ?: group.first()
                FrequentPatternSuggestion(
                    normalizedPrompt = key,
                    displayTitle = latest.planTitle.ifBlank { latest.prompt.take(40) },
                    repeatCount = group.size,
                    samplePrompt = latest.prompt
                )
            }
            .sortedByDescending { it.repeatCount }
            .take(3)
    }

    fun formatDemonstrationPrompt(
        events: List<WatchObservedEvent>,
        accessibilitySteps: List<AccessibilityWatchStep> = emptyList(),
        goalNote: String,
        screenshotCount: Int
    ): String {
        val sb = StringBuilder()
        sb.appendLine("WATCH & LEARN DEMONSTRATION TRACE:")
        if (goalNote.isNotBlank()) {
            sb.appendLine("User's stated goal for this repetitive routine: $goalNote")
        }
        if (screenshotCount > 0) {
            sb.appendLine("Attached demonstration screenshots: $screenshotCount frame(s) showing the user's steps.")
        }
        if (accessibilitySteps.isNotEmpty()) {
            sb.appendLine("Observed cross-app Accessibility actions:")
            sb.appendLine(AccessibilityWatchSerializer.formatForPrompt(accessibilitySteps))
        }
        if (events.isNotEmpty()) {
            sb.appendLine("Observed Pocket Pilot actions:")
            events.forEachIndexed { idx, ev ->
                val typeTag = ev.actionType?.name ?: ev.kind.name
                val dwellTag = if (ev.dwellSeconds > 0) " [user spent ${ev.dwellSeconds}s in external app]" else ""
                val params = listOfNotNull(
                    ev.primaryParam.takeIf { it.isNotBlank() }?.let { "primary=\"$it\"" },
                    ev.secondaryParam.takeIf { it.isNotBlank() }?.let { "secondary=\"$it\"" },
                    ev.numericParam.takeIf { it > 0 }?.let { "numeric=$it" }
                ).joinToString(", ")
                sb.appendLine("${idx + 1}. [$typeTag] ${ev.title} — ${ev.summary}$dwellTag${if (params.isNotBlank()) " ($params)" else ""}")
            }
        }
        sb.appendLine()
        sb.appendLine("Task: Analyze this user demonstration, remove redundant or accidental repetitions, generalize any repeatable values cleanly (or use {{prev_output}} if text is copied and reused), and return an optimized, clean Android Pocket Pilot workflow JSON plan that reproduces what the user did.")
        return sb.toString().trim()
    }

    fun stepToObservedEvent(step: PilotActionStep): WatchObservedEvent {
        return WatchObservedEvent(
            kind = WatchEventKind.ACTION_EXECUTED,
            actionType = step.actionType,
            title = step.title,
            summary = step.detail.ifBlank { step.primaryParam.ifBlank { step.actionType.label } },
            primaryParam = step.primaryParam,
            secondaryParam = step.secondaryParam,
            tertiaryParam = step.tertiaryParam,
            numericParam = step.numericParam
        )
    }

    fun readForegroundClipboard(context: Context): String {
        return runCatching {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return ""
            val item = clipboard.primaryClip?.getItemAt(0) ?: return ""
            item.coerceToText(context)?.toString()?.trim().orEmpty()
        }.getOrDefault("")
    }
}

val WATCH_QUICK_ACTIONS: List<PilotActionStep> = listOf(
    PilotActionStep(
        id = "watch_textnow",
        actionType = PilotActionType.LAUNCH_APP,
        title = "Open TextNow",
        detail = "Launch TextNow app and track return timing",
        primaryParam = "com.enflick.android.TextNow",
        secondaryParam = "TextNow"
    ),
    PilotActionStep(
        id = "watch_alarm",
        actionType = PilotActionType.SET_ALARM,
        title = "Set 9:00 AM Alarm",
        detail = "Open Clock alarm at 09:00",
        primaryParam = "Routine Reminder",
        numericParam = 900
    ),
    PilotActionStep(
        id = "watch_timer",
        actionType = PilotActionType.SET_TIMER,
        title = "Start 10m Timer",
        detail = "Start 600s countdown timer",
        primaryParam = "Routine Sprint",
        numericParam = 600
    ),
    PilotActionStep(
        id = "watch_maps",
        actionType = PilotActionType.OPEN_MAP,
        title = "Search Coffee on Maps",
        detail = "Open Maps search",
        primaryParam = "coffee",
        secondaryParam = "search"
    ),
    PilotActionStep(
        id = "watch_spotify",
        actionType = PilotActionType.LAUNCH_APP,
        title = "Open Spotify",
        detail = "Launch Spotify player",
        primaryParam = "com.spotify.music",
        secondaryParam = "Spotify"
    ),
    PilotActionStep(
        id = "watch_settings",
        actionType = PilotActionType.OPEN_SETTINGS,
        title = "Wi-Fi Settings",
        detail = "Open Android Wi-Fi panel",
        primaryParam = "wifi"
    )
)

