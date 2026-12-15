package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.actions.DeviceActionExecutor
import com.example.ai.FirebaseTaskResearchBackend
import com.example.ai.GeminiPilotRepository
import com.example.ai.MISSING_FIREBASE_CONFIG_MESSAGE
import com.example.ai.OfflineFallbackPlanner
import com.example.ai.ResearchPhase
import com.example.ai.TaskResearchEngine
import com.example.ai.TaskResearchState
import com.example.ai.ensureFirebaseInitialized
import com.example.ai.getAppCheckDebugToken
import com.example.ai.getFirebaseProjectId
import com.example.ai.isFirebaseInitialized
import com.example.ai.saveAndInitializeFirebaseFromJson
import com.example.ai.saveAndInitializeFirebaseManual
import com.example.ai.saveAppCheckDebugToken
import com.example.data.FirestoreSyncRepository
import com.example.data.MissionHistoryEntity
import com.example.data.NetworkMonitor
import com.example.data.PocketPilotDatabase
import com.example.data.SavedWorkflowEntity
import com.example.data.TextNowPointLogEntity
import com.example.model.GuidedQueueState
import com.example.model.PilotActionStep
import com.example.model.PilotActionType
import com.example.model.PilotPlan
import com.example.model.PilotStepSerializer
import com.example.model.PilotUiState
import com.example.model.PlannerSource
import com.example.model.StepExecutionStatus
import com.example.model.TelemetrySnapshot
import com.example.model.TextNowActivityType
import com.example.surfaces.PilotShortcutsHelper
import com.example.surfaces.PilotTtsSpeaker
import com.example.surfaces.RoutineReminderScheduler
import com.example.watch.AccessibilityWatchBridge
import com.example.watch.AccessibilityWatchSerializer
import com.example.watch.AccessibilityWatchStep
import com.example.watch.FrequentPatternSuggestion
import com.example.watch.ReplayStatusState
import com.example.watch.WatchEventKind
import com.example.watch.WatchObservedEvent
import com.example.watch.WatchSessionRecorder
import com.example.watch.WatchSessionState
import com.google.firebase.Firebase
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private const val TAG = "PocketPilotVM"
private const val PREFS_NAME = "pocket_pilot_prefs"
private const val KEY_DARK_THEME = "dark_theme"
private const val KEY_WEEKLY_POINT_GOAL = "weekly_point_goal"

class PocketPilotViewModel(application: Application) : AndroidViewModel(application) {

    private val geminiRepository = GeminiPilotRepository()
    private val offlinePlanner = OfflineFallbackPlanner()
    private val actionExecutor = DeviceActionExecutor(application)
    private val networkMonitor = NetworkMonitor(application)
    private val db = PocketPilotDatabase.getInstance(application)
    private val historyDao = db.missionHistoryDao()
    private val savedWorkflowDao = db.savedWorkflowDao()
    private val textNowDao = db.textNowPointLogDao()
    private val firestoreSync = FirestoreSyncRepository(application)
    private val ttsSpeaker = PilotTtsSpeaker(application)
    private val watchRecorder = WatchSessionRecorder()
    private val taskResearchEngine = TaskResearchEngine(
        context = application,
        backend = FirebaseTaskResearchBackend(geminiRepository),
        actionExecutor = actionExecutor
    )
    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val chatHistory = mutableListOf<Content>()
    private var lastStepOutput: String? = null
    private var cloudSyncJob: Job? = null
    private var researchJob: Job? = null
    private var lastFailedWatchPrompt: String? = null

    private val _commandInput = MutableStateFlow("")
    val commandInput: StateFlow<String> = _commandInput.asStateFlow()

    private val _attachedImage = MutableStateFlow<Bitmap?>(null)
    val attachedImage: StateFlow<Bitmap?> = _attachedImage.asStateFlow()

    private val _uiState = MutableStateFlow<PilotUiState>(PilotUiState.Idle)
    val uiState: StateFlow<PilotUiState> = _uiState.asStateFlow()

    private val _guidedQueue = MutableStateFlow<GuidedQueueState?>(null)
    val guidedQueue: StateFlow<GuidedQueueState?> = _guidedQueue.asStateFlow()

    private val _isDarkTheme = MutableStateFlow(prefs.getBoolean(KEY_DARK_THEME, true))
    val isDarkTheme: StateFlow<Boolean> = _isDarkTheme.asStateFlow()

    private val _weeklyPointGoal = MutableStateFlow(prefs.getInt(KEY_WEEKLY_POINT_GOAL, 500))
    val weeklyPointGoal: StateFlow<Int> = _weeklyPointGoal.asStateFlow()

    private val _signedInEmail = MutableStateFlow(runCatching { Firebase.auth.currentUser?.email }.getOrNull())
    val signedInEmail: StateFlow<String?> = _signedInEmail.asStateFlow()

    private val _signedInUid = MutableStateFlow(runCatching { Firebase.auth.currentUser?.uid }.getOrNull())
    val signedInUid: StateFlow<String?> = _signedInUid.asStateFlow()

    private val _syncMessage = MutableStateFlow<String?>(null)
    val syncMessage: StateFlow<String?> = _syncMessage.asStateFlow()

    private val _telemetry = MutableStateFlow(
        TelemetrySnapshot(
            firebaseInitialized = isFirebaseInitialized(application),
            appCheckConfigured = isFirebaseInitialized(application),
            appCheckDebugToken = getAppCheckDebugToken(application),
            firebaseProjectId = getFirebaseProjectId(application),
            isOnline = networkMonitor.isOnline.value,
            installedCuratedAppsCount = actionExecutor.countInstalledCuratedApps()
        )
    )
    val telemetry: StateFlow<TelemetrySnapshot> = _telemetry.asStateFlow()

    val isOnline: StateFlow<Boolean> = networkMonitor.isOnline
    val isSpeaking: StateFlow<Boolean> = ttsSpeaker.isSpeaking

    val recentMissions: StateFlow<List<MissionHistoryEntity>> =
        historyDao.observeRecentMissions()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val frequentPatterns: StateFlow<List<FrequentPatternSuggestion>> =
        recentMissions
            .map { watchRecorder.detectRepeatedPatterns(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _watchState = MutableStateFlow(WatchSessionState())
    val watchState: StateFlow<WatchSessionState> = _watchState.asStateFlow()

    val isAccessibilityConnected: StateFlow<Boolean> = AccessibilityWatchBridge.isServiceConnected
    val accessibilitySteps: StateFlow<List<AccessibilityWatchStep>> = AccessibilityWatchBridge.capturedSteps
    val accessibilityReplayState: StateFlow<ReplayStatusState> = AccessibilityWatchBridge.replayState

    private val _researchState = MutableStateFlow(TaskResearchState())
    val researchState: StateFlow<TaskResearchState> = _researchState.asStateFlow()

    val savedWorkflows: StateFlow<List<SavedWorkflowEntity>> =
        savedWorkflowDao.observeSavedWorkflows()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val textNowLogs: StateFlow<List<TextNowPointLogEntity>> =
        textNowDao.observeLogs()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        PilotShortcutsHelper.publishDynamicShortcuts(application)
        viewModelScope.launch {
            networkMonitor.isOnline.collect { online ->
                _telemetry.value = _telemetry.value.copy(isOnline = online)
            }
        }
        refreshAuthState()
    }

    fun updateCommandInput(text: String) {
        _commandInput.value = text
    }

    fun attachImage(bitmap: Bitmap?) {
        _attachedImage.value = bitmap
    }

    fun toggleTheme() {
        val next = !_isDarkTheme.value
        _isDarkTheme.value = next
        prefs.edit().putBoolean(KEY_DARK_THEME, next).apply()
    }

    fun updateWeeklyPointGoal(goal: Int) {
        val clamped = goal.coerceIn(50, 10000)
        _weeklyPointGoal.value = clamped
        prefs.edit().putInt(KEY_WEEKLY_POINT_GOAL, clamped).apply()
    }

    /**
     * Always routes through Gemini API FIRST (priority over offline).
     */
    fun submitCommand(overridePrompt: String? = null) {
        val image = _attachedImage.value
        val prompt = (overridePrompt ?: _commandInput.value).trim()
        if (prompt.isEmpty() && image == null) return
        if (overridePrompt != null) _commandInput.value = prompt

        val effectivePrompt = prompt.ifBlank { "Extract actionable Android tasks from this image" }
        _guidedQueue.value = null
        lastStepOutput = null

        viewModelScope.launch {
            if (!ensureFirebaseInitialized(getApplication())) {
                syncFirebaseTelemetryStatus()
                handleGeminiError(
                    prompt = effectivePrompt,
                    message = MISSING_FIREBASE_CONFIG_MESSAGE,
                    canFallback = true,
                    error = IllegalStateException("Default FirebaseApp is not initialized."),
                    isMissingFirebaseConfig = true
                )
                return@launch
            }
            syncFirebaseTelemetryStatus()
            _uiState.value = PilotUiState.Loading(effectivePrompt)
            try {
                val result = if (image != null) {
                    geminiRepository.planCommandWithImage(effectivePrompt, image) { bytes, model ->
                        _uiState.value = PilotUiState.Streaming(effectivePrompt, bytes, model)
                    }
                } else {
                    geminiRepository.planCommand(effectivePrompt) { bytes, model ->
                        _uiState.value = PilotUiState.Streaming(effectivePrompt, bytes, model)
                    }
                }

                chatHistory.clear()
                chatHistory += content("user") { text(effectivePrompt) }
                chatHistory += content("model") { text(result.rawJson) }

                _uiState.value = PilotUiState.Success(result.plan)
                updateTelemetrySuccess(result.plan)
                recordHistory(result.plan)
            } catch (e: TimeoutCancellationException) {
                handleGeminiError(effectivePrompt, "Gemini AI timed out while planning your task. Retry or use Offline Fallback.", true, e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val rawMessage = e.localizedMessage ?: "Failed to reach Gemini AI."
                val isAppCheck = rawMessage.contains("app check", ignoreCase = true) ||
                    rawMessage.contains("403", ignoreCase = true)
                val isAuthOrBadRequest = rawMessage.contains("401", ignoreCase = true) ||
                    rawMessage.contains("400", ignoreCase = true)
                handleGeminiError(
                    prompt = effectivePrompt,
                    message = rawMessage,
                    canFallback = !(isAppCheck || isAuthOrBadRequest),
                    error = e,
                    isAppCheckError = isAppCheck
                )
            }
        }
    }

    fun refineActivePlan(refinementPrompt: String) {
        val clean = refinementPrompt.trim()
        val currentPlan = (_uiState.value as? PilotUiState.Success)?.plan ?: return
        if (clean.isEmpty()) return

        _guidedQueue.value = null
        viewModelScope.launch {
            if (!ensureFirebaseInitialized(getApplication())) {
                syncFirebaseTelemetryStatus()
                handleGeminiError(
                    prompt = clean,
                    message = MISSING_FIREBASE_CONFIG_MESSAGE,
                    canFallback = true,
                    error = IllegalStateException("Default FirebaseApp is not initialized."),
                    isMissingFirebaseConfig = true
                )
                return@launch
            }
            syncFirebaseTelemetryStatus()
            _uiState.value = PilotUiState.Loading(clean)
            try {
                if (chatHistory.isEmpty()) {
                    chatHistory += content("user") { text(currentPlan.userPrompt) }
                    chatHistory += content("model") {
                        text(PilotStepSerializer.stepsToJson(currentPlan.steps))
                    }
                }
                val result = geminiRepository.refinePlan(chatHistory.toList(), clean) { bytes, model ->
                    _uiState.value = PilotUiState.Streaming(clean, bytes, model)
                }
                chatHistory += content("user") { text(clean) }
                chatHistory += content("model") { text(result.rawJson) }

                val refinedPlan = result.plan.copy(userPrompt = "${currentPlan.userPrompt} → $clean")
                _uiState.value = PilotUiState.Success(refinedPlan)
                updateTelemetrySuccess(refinedPlan)
                recordHistory(refinedPlan)
            } catch (e: TimeoutCancellationException) {
                handleGeminiError(clean, "Gemini refinement timed out. Please retry.", false, e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleGeminiError(clean, e.localizedMessage ?: "Refinement failed.", false, e)
            }
        }
    }

    fun runOfflineFallback(prompt: String) {
        _guidedQueue.value = null
        lastStepOutput = null
        viewModelScope.launch {
            val plan = if (lastFailedWatchPrompt != null && prompt == lastFailedWatchPrompt) {
                val curWatch = _watchState.value
                offlinePlanner.buildPlanFromObservedEvents(
                    events = curWatch.events,
                    goalNote = curWatch.goalNote,
                    accessibilitySteps = AccessibilityWatchBridge.capturedSteps.value
                )
            } else {
                offlinePlanner.buildFallbackPlan(prompt)
            }
            _uiState.value = PilotUiState.Success(plan)
            updateTelemetrySuccess(plan)
            recordHistory(plan)
        }
    }

    fun replayCachedMission(entry: MissionHistoryEntity) {
        _guidedQueue.value = null
        lastStepOutput = null
        val restoredSteps = PilotStepSerializer.stepsFromJson(entry.stepsJson)
            .map { it.copy(status = StepExecutionStatus.PENDING, executionMessage = null) }
        if (restoredSteps.isEmpty()) {
            submitCommand(entry.prompt)
            return
        }
        val plan = PilotPlan(
            id = UUID.randomUUID().toString(),
            userPrompt = entry.prompt,
            planTitle = entry.planTitle,
            summary = entry.summary.ifBlank { "Replayed from local mission cache (0 ms)." },
            safetyNote = entry.safetyNote,
            source = PlannerSource.CACHED_REPLAY,
            latencyMs = 0L,
            ttftMs = 0L,
            steps = restoredSteps
        )
        _commandInput.value = entry.prompt
        _uiState.value = PilotUiState.Success(plan)
    }

    fun executeStep(stepId: String) {
        val current = (_uiState.value as? PilotUiState.Success)?.plan ?: return
        val target = current.steps.firstOrNull { it.id == stepId } ?: return
        updateStep(stepId) { it.copy(status = StepExecutionStatus.RUNNING, executionMessage = null) }
        val result = actionExecutor.execute(target, lastStepOutput)
        if (result.success && !result.outputText.isNullOrBlank()) {
            lastStepOutput = result.outputText
        }
        if (result.success && _watchState.value.isRecording) {
            recordObservedStep(target)
        }
        updateStep(stepId) {
            it.copy(
                status = if (result.success) StepExecutionStatus.EXECUTED else StepExecutionStatus.FAILED,
                executionMessage = result.message
            )
        }
    }

    // --- Guided Co-Pilot Queue ---
    fun startGuidedRunAll() {
        val plan = (_uiState.value as? PilotUiState.Success)?.plan ?: return
        advanceGuidedQueueFrom(index = 0, steps = plan.steps)
    }

    fun onAppResumed() {
        processWatchModeOnResume()
        val queue = _guidedQueue.value ?: return
        if (!queue.launchedExternalIntent) return
        val plan = (_uiState.value as? PilotUiState.Success)?.plan ?: return
        val nextIndex = queue.currentStepIndex + 1
        if (nextIndex >= plan.steps.size) {
            _guidedQueue.value = null
            return
        }
        val nextStep = plan.steps[nextIndex]
        if (!nextStep.isEnabled || nextStep.status == StepExecutionStatus.EXECUTED || !nextStep.actionType.isExternalActivity) {
            advanceGuidedQueueFrom(index = nextIndex, steps = plan.steps)
        } else {
            _guidedQueue.value = GuidedQueueState(
                currentStepIndex = nextIndex,
                totalSteps = plan.steps.size,
                currentStepId = nextStep.id,
                currentStepTitle = nextStep.title,
                waitingForResume = true,
                launchedExternalIntent = false
            )
        }
    }

    fun continueGuidedQueue() {
        val queue = _guidedQueue.value ?: return
        val plan = (_uiState.value as? PilotUiState.Success)?.plan ?: return
        advanceGuidedQueueFrom(queue.currentStepIndex, plan.steps)
    }

    fun skipGuidedQueueStep() {
        val queue = _guidedQueue.value ?: return
        val plan = (_uiState.value as? PilotUiState.Success)?.plan ?: return
        updateStep(queue.currentStepId) {
            it.copy(status = StepExecutionStatus.SKIPPED, executionMessage = "Skipped by user")
        }
        val updated = (_uiState.value as? PilotUiState.Success)?.plan?.steps ?: plan.steps
        advanceGuidedQueueFrom(queue.currentStepIndex + 1, updated)
    }

    fun stopGuidedQueue() {
        _guidedQueue.value = null
    }

    private fun advanceGuidedQueueFrom(index: Int, steps: List<PilotActionStep>) {
        var idx = index
        while (idx < steps.size) {
            val step = steps[idx]
            if (!step.isEnabled || step.status == StepExecutionStatus.EXECUTED) {
                idx++
                continue
            }
            if (!step.actionType.isExternalActivity) {
                val result = actionExecutor.execute(step, lastStepOutput)
                if (result.success && !result.outputText.isNullOrBlank()) {
                    lastStepOutput = result.outputText
                }
                updateStep(step.id) {
                    it.copy(
                        status = if (result.success) StepExecutionStatus.EXECUTED else StepExecutionStatus.FAILED,
                        executionMessage = result.message
                    )
                }
                idx++
                continue
            }

            val result = actionExecutor.execute(step, lastStepOutput)
            updateStep(step.id) {
                it.copy(
                    status = if (result.success) StepExecutionStatus.EXECUTED else StepExecutionStatus.FAILED,
                    executionMessage = result.message
                )
            }
            val remainingExternal = steps.drop(idx + 1).any { it.isEnabled && it.status != StepExecutionStatus.EXECUTED }
            _guidedQueue.value = if (remainingExternal) {
                GuidedQueueState(
                    currentStepIndex = idx,
                    totalSteps = steps.size,
                    currentStepId = step.id,
                    currentStepTitle = step.title,
                    waitingForResume = false,
                    launchedExternalIntent = true
                )
            } else {
                null
            }
            return
        }
        _guidedQueue.value = null
    }

    // --- Inline Step Editor & Reorder ---
    fun updateStepParams(
        stepId: String,
        title: String,
        primaryParam: String,
        secondaryParam: String,
        tertiaryParam: String,
        numericParam: Int
    ) {
        updateStep(stepId) {
            it.copy(
                title = title.ifBlank { it.title },
                primaryParam = primaryParam,
                secondaryParam = secondaryParam,
                tertiaryParam = tertiaryParam,
                numericParam = numericParam,
                validationHint = ""
            )
        }
    }

    fun toggleStepEnabled(stepId: String) {
        updateStep(stepId) { step ->
            val nextEnabled = !step.isEnabled
            step.copy(
                isEnabled = nextEnabled,
                status = if (nextEnabled) StepExecutionStatus.PENDING else StepExecutionStatus.SKIPPED
            )
        }
    }

    fun moveStep(stepId: String, direction: Int) {
        val current = (_uiState.value as? PilotUiState.Success)?.plan ?: return
        val idx = current.steps.indexOfFirst { it.id == stepId }
        val target = idx + direction
        if (idx < 0 || target !in current.steps.indices) return
        val mutable = current.steps.toMutableList()
        val item = mutable.removeAt(idx)
        mutable.add(target, item)
        _uiState.value = PilotUiState.Success(current.copy(steps = mutable))
    }

    // --- Custom Saved Workflows & Reminders ---
    fun saveCurrentPlanAsWorkflow(
        title: String,
        category: String,
        promptTemplate: String,
        reminderHour: Int,
        reminderMinute: Int
    ) {
        val plan = (_uiState.value as? PilotUiState.Success)?.plan ?: return
        val workflowId = UUID.randomUUID().toString()
        val cleanTitle = title.trim().ifBlank { plan.planTitle }
        val cleanPrompt = promptTemplate.trim().ifBlank { plan.userPrompt }
        val vars = PilotStepSerializer.extractPlaceholders(cleanPrompt).joinToString(",")
        val entity = SavedWorkflowEntity(
            id = workflowId,
            title = cleanTitle,
            category = category.trim().ifBlank { "Custom" },
            iconName = plan.steps.firstOrNull()?.actionType?.name ?: "ANSWER_ONLY",
            promptTemplate = cleanPrompt,
            stepsJson = PilotStepSerializer.stepsToJson(plan.steps),
            variablesCsv = vars,
            reminderHour = reminderHour,
            reminderMinute = reminderMinute,
            createdAtMillis = System.currentTimeMillis()
        )
        viewModelScope.launch {
            savedWorkflowDao.upsertWorkflow(entity)
            if (reminderHour in 0..23 && reminderMinute in 0..59) {
                RoutineReminderScheduler.scheduleDailyReminder(
                    context = getApplication(),
                    workflowId = workflowId,
                    title = cleanTitle,
                    prompt = cleanPrompt,
                    hourOfDay = reminderHour,
                    minute = reminderMinute
                )
            }
            if (_signedInUid.value != null) {
                firestoreSync.upsertWorkflow(entity)
            }
        }
    }

    fun runSavedWorkflow(
        workflow: SavedWorkflowEntity,
        variableValues: Map<String, String>,
        replanWithGemini: Boolean
    ): String? {
        var resolvedPrompt = workflow.promptTemplate
        var resolvedStepsJson = workflow.stepsJson
        variableValues.forEach { (key, value) ->
            resolvedPrompt = resolvedPrompt.replace("{$key}", value)
            resolvedStepsJson = resolvedStepsJson.replace("{$key}", value)
        }
        if (resolvedStepsJson.startsWith("ACC:") && !replanWithGemini) {
            val macroSteps = AccessibilityWatchSerializer.fromJson(resolvedStepsJson.removePrefix("ACC:"))
            if (macroSteps.isEmpty()) {
                submitCommand(resolvedPrompt)
                return null
            }
            val started = AccessibilityWatchBridge.startReplay(macroSteps)
            return if (started) {
                "Replaying ${macroSteps.size} recorded UI step(s)…"
            } else {
                "Enable Pocket Pilot Accessibility Service in Settings to replay UI macros."
            }
        }
        if (replanWithGemini) {
            val promptToSend = if (resolvedStepsJson.startsWith("ACC:")) {
                val macroSteps = AccessibilityWatchSerializer.fromJson(resolvedStepsJson.removePrefix("ACC:"))
                if (macroSteps.isNotEmpty()) {
                    "$resolvedPrompt\n\nRecorded UI steps:\n${AccessibilityWatchSerializer.formatForPrompt(macroSteps)}"
                } else resolvedPrompt
            } else resolvedPrompt
            submitCommand(promptToSend)
            return null
        } else {
            val steps = PilotStepSerializer.stepsFromJson(resolvedStepsJson)
                .map { it.copy(status = StepExecutionStatus.PENDING, executionMessage = null) }
            if (steps.isEmpty()) {
                submitCommand(resolvedPrompt)
            } else {
                _commandInput.value = resolvedPrompt
                _uiState.value = PilotUiState.Success(
                    PilotPlan(
                        id = UUID.randomUUID().toString(),
                        userPrompt = resolvedPrompt,
                        planTitle = workflow.title,
                        summary = "Loaded saved workflow (${workflow.category}).",
                        safetyNote = "",
                        source = PlannerSource.CACHED_REPLAY,
                        latencyMs = 0L,
                        steps = steps
                    )
                )
            }
            return null
        }
    }

    fun deleteSavedWorkflow(id: String) {
        viewModelScope.launch {
            savedWorkflowDao.deleteWorkflow(id)
            RoutineReminderScheduler.cancelReminder(getApplication(), id)
            if (_signedInUid.value != null) {
                firestoreSync.deleteWorkflow(id)
            }
        }
    }

    // --- Manual TextNow Point Logging ---
    fun logTextNowPoints(activityType: TextNowActivityType, points: Int, note: String) {
        val safePoints = points.coerceIn(1, 100000)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val entry = TextNowPointLogEntity(
            id = UUID.randomUUID().toString(),
            activityType = activityType.name,
            pointsEarned = safePoints,
            note = note.trim().take(240),
            loggedDay = today,
            timestampMillis = System.currentTimeMillis()
        )
        viewModelScope.launch {
            textNowDao.insertLog(entry)
            if (_signedInUid.value != null) {
                firestoreSync.upsertTextNowLog(entry)
            }
        }
    }

    fun deleteTextNowLog(id: String) {
        viewModelScope.launch { textNowDao.deleteLog(id) }
    }

    // --- TTS ---
    fun speakBriefing(text: String) {
        ttsSpeaker.speak(text)
    }

    fun stopSpeaking() {
        ttsSpeaker.stop()
    }

    // --- Cloud Sync Auth ---
    fun refreshAuthState() {
        ensureFirebaseInitialized(getApplication())
        syncFirebaseTelemetryStatus()
        val user = runCatching { Firebase.auth.currentUser }.getOrNull()
        val uid = user?.uid
        _signedInEmail.value = user?.email
        _signedInUid.value = uid

        cloudSyncJob?.cancel()
        if (uid.isNullOrBlank()) {
            _syncMessage.value = null
            return
        }
        cloudSyncJob = viewModelScope.launch {
            launch {
                firestoreSync.observeWorkflows(uid)
                    .catch { err -> _syncMessage.value = err.localizedMessage }
                    .collect { cloudDocs ->
                        cloudDocs.forEach { doc ->
                            savedWorkflowDao.upsertWorkflow(
                                SavedWorkflowEntity(
                                    id = doc.id,
                                    title = doc.title,
                                    category = doc.category,
                                    iconName = "ANSWER_ONLY",
                                    promptTemplate = doc.promptTemplate,
                                    stepsJson = doc.stepsJson,
                                    variablesCsv = PilotStepSerializer.extractPlaceholders(doc.promptTemplate).joinToString(","),
                                    createdAtMillis = doc.createdAt?.toDate()?.time ?: System.currentTimeMillis()
                                )
                            )
                        }
                    }
            }
            launch {
                firestoreSync.observeTextNowLogs(uid)
                    .catch { err -> _syncMessage.value = err.localizedMessage }
                    .collect { cloudLogs ->
                        cloudLogs.forEach { doc ->
                            textNowDao.insertLog(
                                TextNowPointLogEntity(
                                    id = doc.id,
                                    activityType = doc.activityType,
                                    pointsEarned = doc.pointsEarned.toInt(),
                                    note = doc.note.orEmpty(),
                                    loggedDay = doc.loggedDay,
                                    timestampMillis = doc.createdAt?.toDate()?.time ?: System.currentTimeMillis()
                                )
                            )
                        }
                    }
            }
        }
    }

    fun pushLocalDataToCloud() {
        val uid = _signedInUid.value ?: return
        if (uid.isBlank()) return
        viewModelScope.launch {
            var failures = 0
            savedWorkflows.value.forEach { wf ->
                if (firestoreSync.upsertWorkflow(wf).isFailure) failures++
            }
            textNowLogs.value.forEach { log ->
                if (firestoreSync.upsertTextNowLog(log).isFailure) failures++
            }
            _syncMessage.value = if (failures == 0) {
                "Cloud Sync complete (${savedWorkflows.value.size} workflows, ${textNowLogs.value.size} logs)"
            } else {
                "Cloud Sync finished with $failures item errors."
            }
        }
    }

    fun clearHistory() {
        viewModelScope.launch { historyDao.clearAll() }
    }

    // --- Watch & Learn Feature ---
    fun startWatchMode() {
        val initialClip = watchRecorder.readForegroundClipboard(getApplication())
        AccessibilityWatchBridge.startWatching(clearExisting = true)
        _watchState.value = WatchSessionState(
            isRecording = true,
            startedAtMillis = System.currentTimeMillis(),
            watchClipboard = _watchState.value.watchClipboard,
            events = emptyList(),
            screenshots = emptyList(),
            goalNote = "",
            lastCapturedClipboardText = initialClip
        )
    }

    fun stopWatchMode() {
        AccessibilityWatchBridge.stopWatching()
        _watchState.value = _watchState.value.copy(
            isRecording = false,
            awaitingExternalReturnFor = null
        )
    }

    fun clearWatchTrace() {
        AccessibilityWatchBridge.clearSteps()
        _watchState.value = _watchState.value.copy(
            events = emptyList(),
            screenshots = emptyList(),
            goalNote = "",
            awaitingExternalReturnFor = null
        )
    }

    fun removeAccessibilityStep(id: String) {
        AccessibilityWatchBridge.removeStep(id)
    }

    fun replayAccessibilitySteps(): Boolean {
        _watchState.value = _watchState.value.copy(isRecording = false, awaitingExternalReturnFor = null)
        return AccessibilityWatchBridge.startReplay(AccessibilityWatchBridge.capturedSteps.value)
    }

    fun stopAccessibilityReplay() {
        AccessibilityWatchBridge.stopReplay()
    }

    fun saveAccessibilityMacro(title: String): Boolean {
        val steps = AccessibilityWatchBridge.capturedSteps.value
        if (steps.isEmpty()) return false
        val cleanTitle = title.trim().ifBlank { "Watched UI Macro (${steps.size} steps)" }
        val promptSummary = _watchState.value.goalNote.trim().ifBlank {
            "Replay watched sequence across ${steps.map { it.appLabel }.distinct().joinToString(", ")}"
        }
        val entity = SavedWorkflowEntity(
            id = UUID.randomUUID().toString(),
            title = cleanTitle,
            category = "UI Macro",
            iconName = "VISIBILITY",
            promptTemplate = promptSummary,
            stepsJson = "ACC:" + AccessibilityWatchSerializer.toJson(steps),
            variablesCsv = "",
            createdAtMillis = System.currentTimeMillis()
        )
        viewModelScope.launch {
            savedWorkflowDao.upsertWorkflow(entity)
            if (_signedInUid.value != null) {
                firestoreSync.upsertWorkflow(entity)
            }
        }
        return true
    }

    fun toggleWatchClipboard() {
        val next = !_watchState.value.watchClipboard
        _watchState.value = _watchState.value.copy(watchClipboard = next)
    }

    fun updateWatchGoalNote(note: String) {
        _watchState.value = _watchState.value.copy(goalNote = note)
    }

    fun addWatchNote(title: String, note: String) {
        val cleanNote = note.trim()
        if (cleanNote.isEmpty()) return
        val event = WatchObservedEvent(
            kind = WatchEventKind.NOTE_ADDED,
            title = title.trim().ifBlank { "Manual Observation" },
            summary = cleanNote,
            primaryParam = cleanNote
        )
        _watchState.value = _watchState.value.copy(events = _watchState.value.events + event)
    }

    fun addWatchScreenshot(bitmap: Bitmap) {
        val cur = _watchState.value
        if (!cur.isRecording) {
            startWatchMode()
        }
        val updated = (_watchState.value.screenshots + bitmap).take(4)
        _watchState.value = _watchState.value.copy(screenshots = updated)
    }

    fun removeWatchScreenshot(index: Int) {
        val list = _watchState.value.screenshots.toMutableList()
        if (index in list.indices) {
            list.removeAt(index)
            _watchState.value = _watchState.value.copy(screenshots = list)
        }
    }

    fun removeWatchEvent(id: String) {
        _watchState.value = _watchState.value.copy(
            events = _watchState.value.events.filterNot { it.id == id }
        )
    }

    fun performAndRecordWatchStep(step: PilotActionStep): String {
        if (!_watchState.value.isRecording) {
            startWatchMode()
        }
        val result = actionExecutor.execute(step, lastStepOutput)
        if (result.success) {
            if (!result.outputText.isNullOrBlank()) {
                lastStepOutput = result.outputText
            }
            recordObservedStep(step)
        }
        return result.message
    }

    private fun recordObservedStep(step: PilotActionStep) {
        val event = watchRecorder.stepToObservedEvent(step)
        val cur = _watchState.value
        _watchState.value = cur.copy(
            events = cur.events + event,
            awaitingExternalReturnFor = if (step.actionType.isExternalActivity) step.title else cur.awaitingExternalReturnFor,
            externalLaunchTimestampMillis = if (step.actionType.isExternalActivity) System.currentTimeMillis() else cur.externalLaunchTimestampMillis
        )
    }

    private fun processWatchModeOnResume() {
        val cur = _watchState.value
        if (!cur.isRecording) return
        val updatedEvents = cur.events.toMutableList()
        var pendingApp = cur.awaitingExternalReturnFor

        if (!pendingApp.isNullOrBlank() && cur.externalLaunchTimestampMillis > 0L) {
            val dwellSec = ((System.currentTimeMillis() - cur.externalLaunchTimestampMillis) / 1000L)
                .toInt()
                .coerceAtLeast(1)
            updatedEvents += WatchObservedEvent(
                kind = WatchEventKind.EXTERNAL_APP_RETURN,
                title = "Returned from $pendingApp",
                summary = "User completed interaction in $pendingApp (${dwellSec}s)",
                dwellSeconds = dwellSec
            )
            pendingApp = null
        }

        var nextClip = cur.lastCapturedClipboardText
        if (cur.watchClipboard) {
            val currentClip = watchRecorder.readForegroundClipboard(getApplication())
            if (currentClip.isNotBlank() && currentClip != cur.lastCapturedClipboardText) {
                nextClip = currentClip
                updatedEvents += WatchObservedEvent(
                    kind = WatchEventKind.CLIPBOARD_COPIED,
                    actionType = PilotActionType.COPY_TO_CLIPBOARD,
                    title = "Copied Clipboard Text",
                    summary = currentClip.take(80),
                    primaryParam = currentClip
                )
            }
        }

        _watchState.value = cur.copy(
            events = updatedEvents,
            awaitingExternalReturnFor = pendingApp,
            lastCapturedClipboardText = nextClip
        )
    }

    fun learnWorkflowFromWatch() {
        val cur = _watchState.value
        val accSteps = AccessibilityWatchBridge.capturedSteps.value
        if (cur.events.isEmpty() && accSteps.isEmpty() && cur.screenshots.isEmpty() && cur.goalNote.isBlank()) return
        val demoPrompt = watchRecorder.formatDemonstrationPrompt(
            events = cur.events,
            goalNote = cur.goalNote,
            screenshotCount = cur.screenshots.size,
            accessibilitySteps = accSteps
        )
        val goalLabel = cur.goalNote.ifBlank { "Learned Watch & Learn Routine" }
        val totalCount = cur.events.size + accSteps.size
        lastFailedWatchPrompt = demoPrompt
        _guidedQueue.value = null
        lastStepOutput = null

        viewModelScope.launch {
            if (!ensureFirebaseInitialized(getApplication())) {
                syncFirebaseTelemetryStatus()
                handleGeminiError(
                    prompt = demoPrompt,
                    message = MISSING_FIREBASE_CONFIG_MESSAGE,
                    canFallback = true,
                    error = IllegalStateException("Default FirebaseApp is not initialized."),
                    isMissingFirebaseConfig = true
                )
                return@launch
            }
            syncFirebaseTelemetryStatus()
            _uiState.value = PilotUiState.Loading("Learning workflow from $totalCount observed steps…")
            try {
                val result = geminiRepository.learnFromDemonstration(
                    demonstrationPrompt = demoPrompt,
                    screenshots = cur.screenshots,
                    goalTitle = goalLabel
                ) { bytes, model ->
                    _uiState.value = PilotUiState.Streaming(goalLabel, bytes, model)
                }

                chatHistory.clear()
                chatHistory += content("user") { text(demoPrompt) }
                chatHistory += content("model") { text(result.rawJson) }

                AccessibilityWatchBridge.stopWatching()
                _watchState.value = _watchState.value.copy(isRecording = false, awaitingExternalReturnFor = null)
                lastFailedWatchPrompt = null
                _uiState.value = PilotUiState.Success(result.plan)
                updateTelemetrySuccess(result.plan)
                recordHistory(result.plan)
            } catch (e: TimeoutCancellationException) {
                handleGeminiError(demoPrompt, "Gemini timed out learning your Watch trace. Retry or use Offline Fallback.", true, e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Failed to learn workflow with Gemini AI."
                val isAppCheck = msg.contains("app check", ignoreCase = true) ||
                    msg.contains("403", ignoreCase = true)
                val isAuthOrBadRequest = msg.contains("401", ignoreCase = true) ||
                    msg.contains("400", ignoreCase = true)
                handleGeminiError(
                    prompt = demoPrompt,
                    message = msg,
                    canFallback = !(isAppCheck || isAuthOrBadRequest),
                    error = e,
                    isAppCheckError = isAppCheck
                )
            }
        }
    }

    private fun updateStep(stepId: String, transform: (PilotActionStep) -> PilotActionStep) {
        val currentState = _uiState.value as? PilotUiState.Success ?: return
        val updatedSteps = currentState.plan.steps.map { if (it.id == stepId) transform(it) else it }
        _uiState.value = PilotUiState.Success(currentState.plan.copy(steps = updatedSteps))
    }

    private fun updateTelemetrySuccess(plan: PilotPlan) {
        _telemetry.value = _telemetry.value.copy(
            activeModel = when (plan.source) {
                PlannerSource.GEMINI_PRIMARY -> "gemini-4-hydrogen"
                PlannerSource.GEMINI_FALLBACK_LITE -> "gemini-3.5-flash-lite"
                PlannerSource.OFFLINE_FALLBACK -> "offline-fallback"
                PlannerSource.CACHED_REPLAY -> "cached-room"
            },
            lastSource = plan.source.displayLabel,
            lastTtftMs = plan.ttftMs,
            lastTotalLatencyMs = plan.latencyMs,
            lastError = null
        )
    }

    private fun handleGeminiError(
        prompt: String,
        message: String,
        canFallback: Boolean,
        error: Throwable,
        isMissingFirebaseConfig: Boolean = false,
        isAppCheckError: Boolean = false
    ) {
        Log.e(TAG, "Gemini planning failed: $message", error)
        syncFirebaseTelemetryStatus()
        _telemetry.value = _telemetry.value.copy(lastError = message)
        _uiState.value = PilotUiState.Error(
            prompt = prompt,
            message = message,
            canOfferOfflineFallback = canFallback,
            isMissingFirebaseConfig = isMissingFirebaseConfig,
            isAppCheckError = isAppCheckError
        )
    }

    fun configureAppCheckDebugToken(rawToken: String): Result<Unit> {
        val res = saveAppCheckDebugToken(getApplication(), rawToken)
        syncFirebaseTelemetryStatus()
        if (res.isSuccess) {
            val pendingErr = _uiState.value as? PilotUiState.Error
            if (pendingErr != null && pendingErr.isAppCheckError) {
                submitCommand(pendingErr.prompt)
            }
        }
        return res
    }

    fun configureFirebaseFromJson(rawJson: String): Result<Unit> {
        val res = saveAndInitializeFirebaseFromJson(getApplication(), rawJson)
        syncFirebaseTelemetryStatus()
        if (res.isSuccess) {
            refreshAuthState()
            val pendingErr = _uiState.value as? PilotUiState.Error
            if (pendingErr != null && pendingErr.isMissingFirebaseConfig) {
                submitCommand(pendingErr.prompt)
            }
        }
        return res
    }

    fun configureFirebaseManual(projectId: String, appId: String, apiKey: String): Result<Unit> {
        val res = saveAndInitializeFirebaseManual(
            context = getApplication(),
            projectId = projectId,
            appId = appId,
            apiKey = apiKey
        )
        syncFirebaseTelemetryStatus()
        if (res.isSuccess) {
            refreshAuthState()
            val pendingErr = _uiState.value as? PilotUiState.Error
            if (pendingErr != null && pendingErr.isMissingFirebaseConfig) {
                submitCommand(pendingErr.prompt)
            }
        }
        return res
    }

    private suspend fun recordHistory(plan: PilotPlan) {
        val entity = MissionHistoryEntity(
            id = plan.id,
            prompt = plan.userPrompt,
            planTitle = plan.planTitle,
            summary = plan.summary,
            safetyNote = plan.safetyNote,
            sourceLabel = plan.source.displayLabel,
            stepCount = plan.steps.size,
            stepsJson = PilotStepSerializer.stepsToJson(plan.steps),
            latencyMs = plan.latencyMs,
            timestampMillis = System.currentTimeMillis()
        )
        runCatching {
            historyDao.insertMission(entity)
            if (_signedInUid.value != null) {
                firestoreSync.uploadMission(entity)
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed to persist mission history", err)
        }
    }

    // --- Task Researcher (Web Research -> Attempt -> Re-Research & Rewrite Loop) ---
    fun updateResearchTaskInput(text: String) {
        _researchState.value = _researchState.value.copy(taskPrompt = text, errorMessage = null)
    }

    fun startTaskResearchLoop(taskOverride: String? = null, maxAttempts: Int = 3) {
        val task = (taskOverride ?: _researchState.value.taskPrompt).trim()
        if (task.isEmpty()) return

        researchJob?.cancel()
        _researchState.value = TaskResearchState(
            taskPrompt = task,
            isRunning = true,
            phase = ResearchPhase.RESEARCHING,
            currentAttempt = 1,
            maxAttempts = maxAttempts.coerceIn(1, 5),
            statusDetail = "Initializing Google Search web research…"
        )

        researchJob = viewModelScope.launch {
            runResearchLoopInternal(
                taskPrompt = task,
                maxAttempts = maxAttempts,
                initialFailureFeedback = null,
                existingAttempts = emptyList()
            )
        }
    }

    fun reportResearchFailureAndRetry(failureFeedback: String, maxAdditionalAttempts: Int = 2) {
        val current = _researchState.value
        val task = current.taskPrompt.trim()
        val reason = failureFeedback.trim()
        if (task.isEmpty() || reason.isEmpty()) return

        researchJob?.cancel()
        researchJob = viewModelScope.launch {
            runResearchLoopInternal(
                taskPrompt = task,
                maxAttempts = maxAdditionalAttempts,
                initialFailureFeedback = reason,
                existingAttempts = current.attempts
            )
        }
    }

    private fun syncFirebaseTelemetryStatus() {
        val app = getApplication<Application>()
        val initialized = isFirebaseInitialized(app)
        _telemetry.value = _telemetry.value.copy(
            firebaseInitialized = initialized,
            appCheckConfigured = initialized,
            appCheckDebugToken = getAppCheckDebugToken(app),
            firebaseProjectId = getFirebaseProjectId(app)
        )
    }

    private suspend fun runResearchLoopInternal(
        taskPrompt: String,
        maxAttempts: Int,
        initialFailureFeedback: String?,
        existingAttempts: List<com.example.ai.ResearchAttemptRecord>
    ) {
        if (!ensureFirebaseInitialized(getApplication())) {
            syncFirebaseTelemetryStatus()
            _researchState.value = _researchState.value.copy(
                isRunning = false,
                phase = ResearchPhase.FAILED,
                errorMessage = MISSING_FIREBASE_CONFIG_MESSAGE
            )
            return
        }
        syncFirebaseTelemetryStatus()
        try {
            val finalState = taskResearchEngine.runResearchUntilSuccess(
                taskPrompt = taskPrompt,
                maxAttempts = maxAttempts,
                initialFailureFeedback = initialFailureFeedback,
                existingAttempts = existingAttempts
            ) { state ->
                _researchState.value = state
            }
            val finalPlan = finalState.activePlan
            if (finalPlan != null) {
                updateTelemetrySuccess(finalPlan)
                recordHistory(finalPlan)
                if (finalState.phase == ResearchPhase.SUCCEEDED) {
                    _uiState.value = PilotUiState.Success(finalPlan)
                }
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Task Researcher timed out", e)
            _researchState.value = _researchState.value.copy(
                isRunning = false,
                phase = ResearchPhase.FAILED,
                errorMessage = "Research loop timed out reaching Gemini or Google Search. Tap Retry to continue."
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Task Researcher failed", e)
            _researchState.value = _researchState.value.copy(
                isRunning = false,
                phase = ResearchPhase.FAILED,
                errorMessage = e.localizedMessage ?: "Task Researcher failed."
            )
        }
    }

    fun stopTaskResearchLoop() {
        researchJob?.cancel()
        researchJob = null
        _researchState.value = _researchState.value.copy(
            isRunning = false,
            statusDetail = "Paused by user."
        )
    }

    fun clearResearchState() {
        researchJob?.cancel()
        researchJob = null
        _researchState.value = TaskResearchState()
    }

    fun loadResearchedPlanToCockpit() {
        val plan = _researchState.value.activePlan ?: return
        _uiState.value = PilotUiState.Success(plan)
    }

    fun saveResearchedWorkflow(title: String = ""): Boolean {
        val state = _researchState.value
        val plan = state.activePlan ?: return false
        val cleanTitle = title.trim().ifBlank { plan.planTitle }
        val cleanPrompt = state.taskPrompt.trim().ifBlank { plan.userPrompt }
        val entity = SavedWorkflowEntity(
            id = UUID.randomUUID().toString(),
            title = cleanTitle,
            category = "Researched",
            iconName = plan.steps.firstOrNull()?.actionType?.name ?: "WEB_SEARCH",
            promptTemplate = cleanPrompt,
            stepsJson = PilotStepSerializer.stepsToJson(plan.steps),
            variablesCsv = PilotStepSerializer.extractPlaceholders(cleanPrompt).joinToString(","),
            createdAtMillis = System.currentTimeMillis()
        )
        viewModelScope.launch {
            savedWorkflowDao.upsertWorkflow(entity)
            if (_signedInUid.value != null) {
                firestoreSync.upsertWorkflow(entity)
            }
        }
        return true
    }

    override fun onCleared() {
        super.onCleared()
        cloudSyncJob?.cancel()
        researchJob?.cancel()
        networkMonitor.unregister()
        ttsSpeaker.shutdown()
    }
}
