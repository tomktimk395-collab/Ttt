package com.example.watch

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class ObservedUiActionType(val label: String) {
    APP_SWITCH("Open App"),
    CLICK("Tap Control"),
    INPUT_TEXT("Type Text"),
    SCROLL("Scroll Screen")
}

data class AccessibilityWatchStep(
    val id: String = UUID.randomUUID().toString(),
    val actionType: ObservedUiActionType,
    val packageName: String,
    val appLabel: String,
    val viewId: String = "",
    val nodeText: String = "",
    val contentDesc: String = "",
    val inputText: String = "",
    val centerX: Int = 0,
    val centerY: Int = 0,
    val delaySincePrevMs: Long = 700L,
    val timestampMillis: Long = System.currentTimeMillis()
) {
    fun displayTitle(): String = when (actionType) {
        ObservedUiActionType.APP_SWITCH -> "Open $appLabel"
        ObservedUiActionType.CLICK -> {
            val target = nodeText.ifBlank { contentDesc }.ifBlank { viewId.substringAfterLast('/') }.ifBlank { "($centerX, $centerY)" }
            "Tap \"$target\" in $appLabel"
        }
        ObservedUiActionType.INPUT_TEXT -> "Type \"${inputText.take(28)}\" in $appLabel"
        ObservedUiActionType.SCROLL -> "Scroll in $appLabel"
    }
}

data class ReplayStatusState(
    val isReplaying: Boolean = false,
    val currentStep: Int = 0,
    val totalSteps: Int = 0,
    val statusMessage: String = ""
)

object AccessibilityWatchBridge {
    private val _isServiceConnected = MutableStateFlow(false)
    val isServiceConnected: StateFlow<Boolean> = _isServiceConnected.asStateFlow()

    private val _isWatching = MutableStateFlow(false)
    val isWatching: StateFlow<Boolean> = _isWatching.asStateFlow()

    private val _capturedSteps = MutableStateFlow<List<AccessibilityWatchStep>>(emptyList())
    val capturedSteps: StateFlow<List<AccessibilityWatchStep>> = _capturedSteps.asStateFlow()

    private val _replayState = MutableStateFlow(ReplayStatusState())
    val replayState: StateFlow<ReplayStatusState> = _replayState.asStateFlow()

    @Volatile
    private var activeService: PilotAccessibilityService? = null

    fun setServiceConnected(service: PilotAccessibilityService?, connected: Boolean) {
        activeService = service
        _isServiceConnected.value = connected
        if (!connected) {
            _isWatching.value = false
            _replayState.value = ReplayStatusState()
        }
    }

    fun startWatching(clearExisting: Boolean = false) {
        if (clearExisting) {
            _capturedSteps.value = emptyList()
        }
        _isWatching.value = true
    }

    fun stopWatching() {
        _isWatching.value = false
    }

    fun clearSteps() {
        _capturedSteps.value = emptyList()
    }

    fun removeStep(id: String) {
        _capturedSteps.value = _capturedSteps.value.filterNot { it.id == id }
    }

    fun appendOrCoalesceStep(step: AccessibilityWatchStep) {
        val current = _capturedSteps.value.toMutableList()
        val last = current.lastOrNull()

        if (last != null) {
            // Coalesce continuous typing in the same input field
            if (step.actionType == ObservedUiActionType.INPUT_TEXT &&
                last.actionType == ObservedUiActionType.INPUT_TEXT &&
                last.packageName == step.packageName &&
                last.viewId == step.viewId &&
                last.centerX == step.centerX &&
                last.centerY == step.centerY
            ) {
                current[current.lastIndex] = last.copy(
                    inputText = step.inputText,
                    timestampMillis = step.timestampMillis
                )
                _capturedSteps.value = current
                return
            }

            // Skip duplicate immediate app-switch announcements
            if (step.actionType == ObservedUiActionType.APP_SWITCH &&
                last.actionType == ObservedUiActionType.APP_SWITCH &&
                last.packageName == step.packageName &&
                (step.timestampMillis - last.timestampMillis) < 2500L
            ) {
                return
            }

            // Coalesce rapid scroll events
            if (step.actionType == ObservedUiActionType.SCROLL &&
                last.actionType == ObservedUiActionType.SCROLL &&
                last.packageName == step.packageName &&
                (step.timestampMillis - last.timestampMillis) < 1500L
            ) {
                return
            }
        }

        val computedDelay = if (last != null) {
            (step.timestampMillis - last.timestampMillis).coerceIn(500L, 4000L)
        } else {
            700L
        }
        current += step.copy(delaySincePrevMs = computedDelay)
        _capturedSteps.value = current.takeLast(60)
    }

    fun updateReplayState(state: ReplayStatusState) {
        _replayState.value = state
    }

    fun startReplay(steps: List<AccessibilityWatchStep>): Boolean {
        val svc = activeService ?: return false
        if (steps.isEmpty()) return false
        _isWatching.value = false
        svc.replaySteps(steps)
        return true
    }

    fun stopReplay() {
        activeService?.cancelReplay()
        _replayState.value = ReplayStatusState(isReplaying = false, statusMessage = "Replay stopped")
    }

    fun isServiceEnabledInSystem(context: Context): Boolean {
        if (_isServiceConnected.value) return true
        return runCatching {
            val expected = ComponentName(context, PilotAccessibilityService::class.java).flattenToString()
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            enabled.split(':').any { it.equals(expected, ignoreCase = true) }
        }.getOrDefault(false)
    }

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
    }
}

object AccessibilityWatchSerializer {
    fun toJson(steps: List<AccessibilityWatchStep>): String {
        val arr = JSONArray()
        steps.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("actionType", s.actionType.name)
                    put("packageName", s.packageName)
                    put("appLabel", s.appLabel)
                    put("viewId", s.viewId)
                    put("nodeText", s.nodeText)
                    put("contentDesc", s.contentDesc)
                    put("inputText", s.inputText)
                    put("centerX", s.centerX)
                    put("centerY", s.centerY)
                    put("delaySincePrevMs", s.delaySincePrevMs)
                }
            )
        }
        return arr.toString()
    }

    fun fromJson(raw: String): List<AccessibilityWatchStep> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val type = ObservedUiActionType.entries.firstOrNull {
                        it.name == obj.optString("actionType")
                    } ?: ObservedUiActionType.CLICK
                    add(
                        AccessibilityWatchStep(
                            id = obj.optString("id", "acc_$i"),
                            actionType = type,
                            packageName = obj.optString("packageName", ""),
                            appLabel = obj.optString("appLabel", "App"),
                            viewId = obj.optString("viewId", ""),
                            nodeText = obj.optString("nodeText", ""),
                            contentDesc = obj.optString("contentDesc", ""),
                            inputText = obj.optString("inputText", ""),
                            centerX = obj.optInt("centerX", 0),
                            centerY = obj.optInt("centerY", 0),
                            delaySincePrevMs = obj.optLong("delaySincePrevMs", 700L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun formatForPrompt(steps: List<AccessibilityWatchStep>): String {
        return steps.mapIndexed { idx, s ->
            val details = buildList {
                if (s.packageName.isNotBlank()) add("pkg=${s.packageName}")
                if (s.viewId.isNotBlank()) add("viewId=${s.viewId}")
                if (s.nodeText.isNotBlank()) add("text=\"${s.nodeText}\"")
                if (s.contentDesc.isNotBlank()) add("desc=\"${s.contentDesc}\"")
                if (s.inputText.isNotBlank()) add("input=\"${s.inputText}\"")
                if (s.centerX > 0 || s.centerY > 0) add("xy=(${s.centerX},${s.centerY})")
            }.joinToString(", ")
            "${idx + 1}. [ACCESSIBILITY_${s.actionType.name}] ${s.displayTitle()} ($details)"
        }.joinToString("\n")
    }
}
