package com.example.ai

import com.example.model.CuratedAppRegistry
import com.example.model.PilotActionStep
import com.example.model.PilotActionType
import com.example.model.PilotPlan
import com.example.model.PlannerSource
import com.example.watch.AccessibilityWatchStep
import com.example.watch.ObservedUiActionType
import com.example.watch.WatchEventKind
import com.example.watch.WatchObservedEvent
import java.util.UUID

/**
 * Secondary, deterministic on-device fallback parser.
 * NEVER invoked ahead of Gemini API; used strictly as a user-confirmed or last-resort fallback
 * when Gemini AI cannot be reached due to network unavailability or timeout.
 */
class OfflineFallbackPlanner {

    fun buildFallbackPlan(userPrompt: String): PilotPlan {
        val start = System.currentTimeMillis()
        val normalized = userPrompt.trim()
        val lower = normalized.lowercase()
        val steps = mutableListOf<PilotActionStep>()

        if ("alarm" in lower || "wake" in lower) {
            val (hour, minute) = extractTimeHHMM(lower)
            val hhmm = hour * 100 + minute
            val displayTime = String.format("%02d:%02d", hour, minute)
            steps += PilotActionStep(
                id = UUID.randomUUID().toString(),
                actionType = PilotActionType.SET_ALARM,
                title = "Set Alarm for $displayTime",
                detail = "Offline rule parsed alarm time $displayTime",
                primaryParam = "Pocket Pilot Alarm",
                numericParam = hhmm
            )
        }

        if ("timer" in lower || "countdown" in lower || "pomodoro" in lower) {
            val seconds = extractDurationSeconds(lower)
            val mins = (seconds / 60).coerceAtLeast(1)
            steps += PilotActionStep(
                id = UUID.randomUUID().toString(),
                actionType = PilotActionType.SET_TIMER,
                title = "Start ${mins}m Timer",
                detail = "Offline rule parsed ${seconds}s countdown",
                primaryParam = "Pocket Pilot Timer",
                numericParam = seconds
            )
        }

        if ("navigate" in lower || "map" in lower || "directions" in lower || "coffee" in lower) {
            val query = normalized
                .replace(Regex("(?i)navigate to|directions to|open maps for|find on maps"), "")
                .trim()
                .ifBlank { normalized }
            steps += PilotActionStep(
                id = UUID.randomUUID().toString(),
                actionType = PilotActionType.OPEN_MAP,
                title = "Open Maps: $query",
                detail = "Launch Android Maps for \"$query\"",
                primaryParam = query,
                secondaryParam = if ("navigate" in lower) "navigate" else "search"
            )
        }

        if ("wifi" in lower || "wi-fi" in lower || "bluetooth" in lower || "battery" in lower || "display" in lower || "settings" in lower) {
            val target = when {
                "wifi" in lower || "wi-fi" in lower -> "wifi"
                "bluetooth" in lower -> "bluetooth"
                "battery" in lower -> "battery"
                "display" in lower -> "display"
                "sound" in lower -> "sound"
                "location" in lower -> "location"
                else -> "general"
            }
            steps += PilotActionStep(
                id = UUID.randomUUID().toString(),
                actionType = PilotActionType.OPEN_SETTINGS,
                title = "Open ${target.replaceFirstChar { it.uppercase() }} Settings",
                detail = "Direct system settings panel",
                primaryParam = target
            )
        }

        if ("email" in lower || "mail" in lower) {
            steps += PilotActionStep(
                id = UUID.randomUUID().toString(),
                actionType = PilotActionType.DRAFT_EMAIL,
                title = "Open Email Composer",
                detail = "Draft email in your default mail client",
                primaryParam = "",
                secondaryParam = "Pocket Pilot Draft",
                tertiaryParam = normalized,
                validationHint = "Tap Edit to add recipient email address"
            )
        }

        if ("sms" in lower || "text message" in lower) {
            steps += PilotActionStep(
                id = UUID.randomUUID().toString(),
                actionType = PilotActionType.DRAFT_SMS,
                title = "Open SMS Composer",
                detail = "Draft message in default SMS app",
                primaryParam = "",
                secondaryParam = normalized,
                validationHint = "Tap Edit to add recipient phone number"
            )
        }

        if ("call " in lower || "dial " in lower) {
            val digits = Regex("""\+?\d[\d\-\s]{5,}""").find(normalized)?.value?.trim().orEmpty()
            steps += PilotActionStep(
                id = UUID.randomUUID().toString(),
                actionType = PilotActionType.DIAL_NUMBER,
                title = "Open Phone Dialer",
                detail = if (digits.isNotBlank()) "Dial $digits" else "Open dialer",
                primaryParam = digits,
                validationHint = if (digits.isBlank()) "Tap Edit to enter phone number" else ""
            )
        }

        if (Regex("""\b(camera|photo|selfie)\b""").containsMatchIn(lower)) {
            steps += PilotActionStep(
                id = UUID.randomUUID().toString(),
                actionType = PilotActionType.OPEN_CAMERA,
                title = "Open Camera",
                detail = "Launch device camera",
                primaryParam = if ("video" in lower) "video" else "photo"
            )
        }

        if ("calendar" in lower || "event" in lower || "meeting" in lower || "standup" in lower) {
            steps += PilotActionStep(
                id = UUID.randomUUID().toString(),
                actionType = PilotActionType.CREATE_CALENDAR_EVENT,
                title = "Create Calendar Event",
                detail = "Open calendar insert sheet",
                primaryParam = normalized.take(48),
                secondaryParam = normalized,
                numericParam = 30,
                extraNumericParam = 60
            )
        }

        val matchedApp = CuratedAppRegistry.resolvePackage(lower)
        if (matchedApp != null && !("maps" in lower && steps.any { it.actionType == PilotActionType.OPEN_MAP })) {
            steps += PilotActionStep(
                id = UUID.randomUUID().toString(),
                actionType = PilotActionType.LAUNCH_APP,
                title = "Launch ${matchedApp.displayName}",
                detail = "Open ${matchedApp.displayName} (${matchedApp.packageName})",
                primaryParam = matchedApp.packageName,
                secondaryParam = matchedApp.displayName
            )
        }

        if ("referral" in lower || "share" in lower || "invite" in lower) {
            steps += PilotActionStep(
                id = UUID.randomUUID().toString(),
                actionType = PilotActionType.SHARE_TEXT,
                title = "Share Text",
                detail = "Open Android share sheet",
                primaryParam = if ("textnow" in lower || "text now" in lower) {
                    "Try TextNow for free calling and texting on Android!"
                } else {
                    normalized
                },
                secondaryParam = "Share via Pocket Pilot"
            )
        }

        if ("http://" in lower || "https://" in lower) {
            val url = Regex("""https?://\S+""").find(normalized)?.value.orEmpty()
            if (url.isNotBlank()) {
                steps += PilotActionStep(
                    id = UUID.randomUUID().toString(),
                    actionType = PilotActionType.OPEN_URL,
                    title = "Open Web Link",
                    detail = "Launch $url in browser",
                    primaryParam = url
                )
            }
        }

        if (steps.isEmpty()) {
            steps += PilotActionStep(
                id = UUID.randomUUID().toString(),
                actionType = PilotActionType.WEB_SEARCH,
                title = "Web Search Fallback",
                detail = "Search \"$normalized\" using device browser",
                primaryParam = normalized
            )
        }

        val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        return PilotPlan(
            id = UUID.randomUUID().toString(),
            userPrompt = userPrompt,
            planTitle = "Offline Fallback Plan",
            summary = "Generated locally on-device because Gemini AI was unreachable. Retry Gemini AI when online for full reasoning.",
            safetyNote = "Offline parser supports basic keywords only; verify action parameters before confirming.",
            source = PlannerSource.OFFLINE_FALLBACK,
            latencyMs = latency,
            ttftMs = latency,
            steps = steps
        )
    }

    fun buildPlanFromObservedEvents(
        events: List<WatchObservedEvent>,
        goalNote: String,
        accessibilitySteps: List<AccessibilityWatchStep> = emptyList()
    ): PilotPlan {
        val start = System.currentTimeMillis()
        val stepsFromEvents = events.mapNotNull { ev ->
            when {
                ev.actionType != null -> PilotActionStep(
                    id = UUID.randomUUID().toString(),
                    actionType = ev.actionType,
                    title = ev.title,
                    detail = ev.summary,
                    primaryParam = ev.primaryParam,
                    secondaryParam = ev.secondaryParam,
                    tertiaryParam = ev.tertiaryParam,
                    numericParam = ev.numericParam
                )
                ev.kind == WatchEventKind.CLIPBOARD_COPIED -> PilotActionStep(
                    id = UUID.randomUUID().toString(),
                    actionType = PilotActionType.COPY_TO_CLIPBOARD,
                    title = "Copy Captured Text",
                    detail = "Observed clipboard copy during Watch Mode",
                    primaryParam = ev.primaryParam,
                    secondaryParam = "Learned Clipboard"
                )
                ev.kind == WatchEventKind.NOTE_ADDED -> PilotActionStep(
                    id = UUID.randomUUID().toString(),
                    actionType = PilotActionType.ANSWER_ONLY,
                    title = ev.title,
                    detail = ev.summary,
                    primaryParam = ev.summary
                )
                else -> null
            }
        }
        val stepsFromAcc = accessibilitySteps.mapNotNull { acc ->
            when (acc.actionType) {
                ObservedUiActionType.APP_SWITCH -> PilotActionStep(
                    id = UUID.randomUUID().toString(),
                    actionType = PilotActionType.LAUNCH_APP,
                    title = "Open ${acc.appLabel}",
                    detail = "Launch ${acc.appLabel} (${acc.packageName})",
                    primaryParam = acc.packageName,
                    secondaryParam = acc.appLabel
                )
                ObservedUiActionType.INPUT_TEXT -> PilotActionStep(
                    id = UUID.randomUUID().toString(),
                    actionType = PilotActionType.COPY_TO_CLIPBOARD,
                    title = "Copy Typed Text (${acc.appLabel})",
                    detail = "Text typed during Watch Mode",
                    primaryParam = acc.inputText,
                    secondaryParam = acc.appLabel
                )
                else -> null
            }
        }
        val steps = (stepsFromEvents + stepsFromAcc).ifEmpty {
            listOf(
                PilotActionStep(
                    id = UUID.randomUUID().toString(),
                    actionType = PilotActionType.ANSWER_ONLY,
                    title = "Observed Routine Note",
                    detail = goalNote.ifBlank { "Use Accessibility Replay for exact screen taps." },
                    primaryParam = goalNote.ifBlank { "Use Replay Exact Actions to repeat your Accessibility trace." }
                )
            )
        }
        val totalCount = events.size + accessibilitySteps.size
        val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        return PilotPlan(
            id = UUID.randomUUID().toString(),
            userPrompt = goalNote.ifBlank { "Learned from Watch & Learn trace ($totalCount events)" },
            planTitle = goalNote.take(48).ifBlank { "Learned Watch Routine" },
            summary = "Converted $totalCount observed action(s) offline because Gemini AI was unreachable.",
            safetyNote = "Review learned steps or use Accessibility Replay for exact cross-app taps.",
            source = PlannerSource.OFFLINE_FALLBACK,
            latencyMs = latency,
            ttftMs = latency,
            steps = steps
        )
    }

    private fun extractTimeHHMM(lower: String): Pair<Int, Int> {
        val match = Regex("""(\d{1,2})(?::(\d{2}))?\s*(am|pm)?""").find(lower)
        if (match != null) {
            var hour = match.groupValues[1].toIntOrNull()?.coerceIn(0, 23) ?: 8
            val minute = match.groupValues[2].toIntOrNull()?.coerceIn(0, 59) ?: 0
            val amPm = match.groupValues[3]
            if (amPm == "pm" && hour < 12) hour += 12
            if (amPm == "am" && hour == 12) hour = 0
            return hour to minute
        }
        return 8 to 0
    }

    private fun extractDurationSeconds(lower: String): Int {
        val minMatch = Regex("""(\d+)\s*(?:min|minute|minutes|m\b)""").find(lower)
        if (minMatch != null) {
            val mins = minMatch.groupValues[1].toIntOrNull() ?: 5
            return (mins * 60).coerceIn(10, 86400)
        }
        val secMatch = Regex("""(\d+)\s*(?:sec|second|seconds|s\b)""").find(lower)
        if (secMatch != null) {
            return (secMatch.groupValues[1].toIntOrNull() ?: 60).coerceIn(5, 86400)
        }
        return if ("pomodoro" in lower) 1500 else 300
    }
}
