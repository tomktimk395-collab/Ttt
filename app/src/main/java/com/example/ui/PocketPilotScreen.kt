package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.loadScaledBitmapFromUri
import com.example.data.SavedWorkflowEntity
import com.example.data.attemptSilentGoogleSignIn
import com.example.model.PilotPlan
import com.example.model.PilotStepSerializer
import com.example.model.PilotUiState
import com.example.ui.components.AppCheckDebugTokenDialog
import com.example.ui.components.CloudSyncBottomSheet
import com.example.ui.components.CockpitTopBar
import com.example.ui.components.CommandDock
import com.example.ui.components.DiagnosticsBottomSheet
import com.example.ui.components.FirebaseConfigDialog
import com.example.ui.components.HeroCockpitCard
import com.example.ui.components.HistoryBottomSheet
import com.example.ui.components.ManualViewerDialog
import com.example.ui.components.PlanResultSection
import com.example.ui.components.QuickMissionsRow
import com.example.ui.components.SaveWorkflowDialog
import com.example.ui.components.SavedWorkflowsSection
import com.example.ui.components.TaskResearchSheet
import com.example.ui.components.TextNowTrackerCard
import com.example.ui.components.TextNowWorkflowsSection
import com.example.ui.components.VariableFillDialog
import com.example.ui.components.WatchAndLearnSheet
import com.example.ui.components.WatchModeBanner
import com.example.ui.components.WeeklyGoalDialog
import com.example.viewmodel.PocketPilotViewModel
import com.example.watch.AccessibilityWatchBridge
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun PocketPilotScreen(
    viewModel: PocketPilotViewModel,
    pendingWorkflowPrompt: String? = null,
    pendingVoiceLaunch: Boolean = false,
    onConsumePendingLaunch: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val commandInput by viewModel.commandInput.collectAsStateWithLifecycle()
    val attachedImage by viewModel.attachedImage.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val guidedQueue by viewModel.guidedQueue.collectAsStateWithLifecycle()
    val isDarkTheme by viewModel.isDarkTheme.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val recentMissions by viewModel.recentMissions.collectAsStateWithLifecycle()
    val frequentPatterns by viewModel.frequentPatterns.collectAsStateWithLifecycle()
    val watchState by viewModel.watchState.collectAsStateWithLifecycle()
    val isAccessibilityConnected by viewModel.isAccessibilityConnected.collectAsStateWithLifecycle()
    val accessibilitySteps by viewModel.accessibilitySteps.collectAsStateWithLifecycle()
    val accessibilityReplayState by viewModel.accessibilityReplayState.collectAsStateWithLifecycle()
    val researchState by viewModel.researchState.collectAsStateWithLifecycle()
    val savedWorkflows by viewModel.savedWorkflows.collectAsStateWithLifecycle()
    val textNowLogs by viewModel.textNowLogs.collectAsStateWithLifecycle()
    val weeklyPointGoal by viewModel.weeklyPointGoal.collectAsStateWithLifecycle()
    val signedInEmail by viewModel.signedInEmail.collectAsStateWithLifecycle()
    val syncMessage by viewModel.syncMessage.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()

    var isSystemAccessibilityEnabled by remember {
        mutableStateOf(AccessibilityWatchBridge.isServiceEnabledInSystem(context))
    }
    val isAccessibilityEnabled = isAccessibilityConnected || isSystemAccessibilityEnabled

    var showHistorySheet by rememberSaveable { mutableStateOf(false) }
    var showWatchSheet by rememberSaveable { mutableStateOf(false) }
    var showResearchSheet by rememberSaveable { mutableStateOf(false) }
    var showCloudSyncSheet by rememberSaveable { mutableStateOf(false) }
    var showDiagnosticsSheet by rememberSaveable { mutableStateOf(false) }
    var showManualDialog by rememberSaveable { mutableStateOf(false) }
    var showFirebaseConfigDialog by rememberSaveable { mutableStateOf(false) }
    var showAppCheckTokenDialog by rememberSaveable { mutableStateOf(false) }
    var showWeeklyGoalDialog by rememberSaveable { mutableStateOf(false) }
    var saveWorkflowTargetPlan by remember { mutableStateOf<PilotPlan?>(null) }
    var pendingVariableWorkflow by remember { mutableStateOf<Pair<SavedWorkflowEntity, Boolean>?>(null) }
    var pendingNotificationCallback by remember { mutableStateOf<(() -> Unit)?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val copyAppCheckToken: (String) -> Unit = { token ->
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("App Check Debug Token", token))
        coroutineScope.launch {
            snackbarHostState.showSnackbar("Copied App Check debug token to clipboard.")
        }
    }

    val openFirebaseAppCheckConsole: (String?) -> Unit = { projId ->
        val url = if (!projId.isNullOrBlank()) {
            "https://console.firebase.google.com/project/$projId/appcheck/apps"
        } else {
            "https://console.firebase.google.com/"
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("No browser found to open Firebase Console.")
            }
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spokenText = matches?.firstOrNull()?.trim()
            if (!spokenText.isNullOrEmpty()) {
                viewModel.submitCommand(spokenText)
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val bitmap = loadScaledBitmapFromUri(context, uri)
                if (bitmap != null) {
                    viewModel.attachImage(bitmap)
                } else {
                    snackbarHostState.showSnackbar("Could not read selected image.")
                }
            }
        }
    }

    val watchScreenshotLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val bitmap = loadScaledBitmapFromUri(context, uri)
                if (bitmap != null) {
                    viewModel.addWatchScreenshot(bitmap)
                } else {
                    snackbarHostState.showSnackbar("Could not read screenshot frame.")
                }
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        pendingNotificationCallback?.invoke()
        pendingNotificationCallback = null
        if (!granted) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Workflow saved. Enable notifications in Settings to receive daily reminders.")
            }
        }
    }

    val launchVoiceRecognizer: () -> Unit = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your Pocket Pilot command")
        }
        try {
            speechLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Voice recognition service is unavailable on this device.")
            }
        }
    }

    LifecycleResumeEffect(Unit) {
        isSystemAccessibilityEnabled = AccessibilityWatchBridge.isServiceEnabledInSystem(context)
        viewModel.onAppResumed()
        onPauseOrDispose { }
    }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener {
            viewModel.refreshAuthState()
        }
        runCatching { Firebase.auth.addAuthStateListener(listener) }
        onDispose {
            runCatching { Firebase.auth.removeAuthStateListener(listener) }
        }
    }

    LaunchedEffect(Unit) {
        attemptSilentGoogleSignIn(
            context = context,
            credentialManager = credentialManager,
            scope = coroutineScope,
            onSignedIn = { viewModel.refreshAuthState() },
            onNotSignedIn = { }
        )
    }

    LaunchedEffect(pendingWorkflowPrompt, pendingVoiceLaunch) {
        if (!pendingWorkflowPrompt.isNullOrBlank()) {
            viewModel.submitCommand(pendingWorkflowPrompt)
            onConsumePendingLaunch()
        } else if (pendingVoiceLaunch) {
            launchVoiceRecognizer()
            onConsumePendingLaunch()
        }
    }

    val isPlanning = uiState is PilotUiState.Loading || uiState is PilotUiState.Streaming

    val handleSavedWorkflowRun: (SavedWorkflowEntity, Boolean) -> Unit = { wf, replan ->
        val vars = PilotStepSerializer.extractPlaceholders(wf.promptTemplate)
        if (vars.isNotEmpty()) {
            pendingVariableWorkflow = wf to replan
        } else {
            val statusMsg = viewModel.runSavedWorkflow(wf, emptyMap(), replan)
            if (!statusMsg.isNullOrBlank()) {
                coroutineScope.launch { snackbarHostState.showSnackbar(statusMsg) }
            }
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isExpandedTablet = maxWidth >= 840.dp

            if (isExpandedTablet) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CockpitTopBar(
                        isDarkTheme = isDarkTheme,
                        isSignedIn = signedInEmail != null,
                        historyCount = recentMissions.size,
                        onToggleTheme = { viewModel.toggleTheme() },
                        onOpenHistory = { showHistorySheet = true },
                        onOpenCloudSync = { showCloudSyncSheet = true },
                        onOpenDiagnostics = { showDiagnosticsSheet = true }
                    )

                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .weight(0.48f)
                                .fillMaxHeight(),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            if (watchState.isRecording || accessibilityReplayState.isReplaying) {
                                item {
                                    WatchModeBanner(
                                        watchState = watchState,
                                        accessibilityStepCount = accessibilitySteps.size,
                                        replayState = accessibilityReplayState,
                                        onOpenStudio = { showWatchSheet = true },
                                        onLearnNow = { viewModel.learnWorkflowFromWatch() },
                                        onStopReplay = { viewModel.stopAccessibilityReplay() }
                                    )
                                }
                            }
                            item { HeroCockpitCard(isOnline = isOnline, onOpenManual = { showManualDialog = true }) }
                            item {
                                CommandDock(
                                    commandInput = commandInput,
                                    attachedImage = attachedImage,
                                    isPlanning = isPlanning,
                                    isWatchRecording = watchState.isRecording,
                                    onInputChange = { viewModel.updateCommandInput(it) },
                                    onSubmit = {
                                        keyboardController?.hide()
                                        viewModel.submitCommand()
                                    },
                                    onVoiceInput = launchVoiceRecognizer,
                                    onPickImage = {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    onClearImage = { viewModel.attachImage(null) },
                                    onOpenWatchAndLearn = { showWatchSheet = true },
                                    onOpenTaskResearch = {
                                        if (researchState.taskPrompt.isBlank() && commandInput.isNotBlank()) {
                                            viewModel.updateResearchTaskInput(commandInput)
                                        }
                                        showResearchSheet = true
                                    }
                                )
                            }
                            item {
                                QuickMissionsRow(
                                    enabled = !isPlanning,
                                    onSelectMission = { mission ->
                                        keyboardController?.hide()
                                        viewModel.submitCommand(mission.prompt)
                                    }
                                )
                            }
                            if (savedWorkflows.isNotEmpty()) {
                                item {
                                    SavedWorkflowsSection(
                                        workflows = savedWorkflows,
                                        enabled = !isPlanning,
                                        onRunCached = { wf -> handleSavedWorkflowRun(wf, false) },
                                        onRunWithGemini = { wf -> handleSavedWorkflowRun(wf, true) },
                                        onDelete = { id -> viewModel.deleteSavedWorkflow(id) }
                                    )
                                }
                            }
                            item {
                                TextNowWorkflowsSection(
                                    enabled = !isPlanning,
                                    onSelectWorkflow = { workflow ->
                                        keyboardController?.hide()
                                        viewModel.submitCommand(workflow.geminiPrompt)
                                    }
                                )
                            }
                            item {
                                TextNowTrackerCard(
                                    logs = textNowLogs,
                                    weeklyGoal = weeklyPointGoal,
                                    onQuickLog = { act, pts, note ->
                                        viewModel.logTextNowPoints(act, pts, note)
                                        coroutineScope.launch {
                                            snackbarHostState.showSnackbar("Logged +$pts pts (${act.label})")
                                        }
                                    },
                                    onOpenGoalDialog = { showWeeklyGoalDialog = true }
                                )
                            }
                        }

                        LazyColumn(
                            modifier = Modifier
                                .weight(0.52f)
                                .fillMaxHeight(),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            item {
                                PlanResultSection(
                                    uiState = uiState,
                                    guidedQueue = guidedQueue,
                                    isSpeaking = isSpeaking,
                                    onRetryGemini = { prompt -> viewModel.submitCommand(prompt) },
                                    onUseOfflineFallback = { prompt -> viewModel.runOfflineFallback(prompt) },
                                    onExecuteStep = { stepId -> viewModel.executeStep(stepId) },
                                    onStartGuidedRunAll = { viewModel.startGuidedRunAll() },
                                    onContinueQueue = { viewModel.continueGuidedQueue() },
                                    onSkipQueueStep = { viewModel.skipGuidedQueueStep() },
                                    onStopQueue = { viewModel.stopGuidedQueue() },
                                    onRefinePlan = { refine -> viewModel.refineActivePlan(refine) },
                                    onEditStepParams = { id, t, p, s, ter, num ->
                                        viewModel.updateStepParams(id, t, p, s, ter, num)
                                    },
                                    onToggleStepEnabled = { id -> viewModel.toggleStepEnabled(id) },
                                    onMoveStep = { id, dir -> viewModel.moveStep(id, dir) },
                                    onSaveWorkflowClick = { plan -> saveWorkflowTargetPlan = plan },
                                    onSpeakBriefing = { txt -> viewModel.speakBriefing(txt) },
                                    onStopSpeaking = { viewModel.stopSpeaking() },
                                    onConfigureFirebase = { showFirebaseConfigDialog = true },
                                    appCheckDebugToken = telemetry.appCheckDebugToken,
                                    onCopyAppCheckToken = copyAppCheckToken,
                                    onOpenFirebaseConsole = { openFirebaseAppCheckConsole(telemetry.firebaseProjectId) },
                                    onConfigureAppCheck = { showAppCheckTokenDialog = true }
                                )
                            }
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 680.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item {
                            CockpitTopBar(
                                isDarkTheme = isDarkTheme,
                                isSignedIn = signedInEmail != null,
                                historyCount = recentMissions.size,
                                onToggleTheme = { viewModel.toggleTheme() },
                                onOpenHistory = { showHistorySheet = true },
                                onOpenCloudSync = { showCloudSyncSheet = true },
                                onOpenDiagnostics = { showDiagnosticsSheet = true }
                            )
                        }

                        if (watchState.isRecording || accessibilityReplayState.isReplaying) {
                            item {
                                WatchModeBanner(
                                    watchState = watchState,
                                    accessibilityStepCount = accessibilitySteps.size,
                                    replayState = accessibilityReplayState,
                                    onOpenStudio = { showWatchSheet = true },
                                    onLearnNow = { viewModel.learnWorkflowFromWatch() },
                                    onStopReplay = { viewModel.stopAccessibilityReplay() }
                                )
                            }
                        }

                        item { HeroCockpitCard(isOnline = isOnline, onOpenManual = { showManualDialog = true }) }

                        item {
                            CommandDock(
                                commandInput = commandInput,
                                attachedImage = attachedImage,
                                isPlanning = isPlanning,
                                isWatchRecording = watchState.isRecording,
                                onInputChange = { viewModel.updateCommandInput(it) },
                                onSubmit = {
                                    keyboardController?.hide()
                                    viewModel.submitCommand()
                                },
                                onVoiceInput = launchVoiceRecognizer,
                                onPickImage = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onClearImage = { viewModel.attachImage(null) },
                                onOpenWatchAndLearn = { showWatchSheet = true },
                                onOpenTaskResearch = {
                                    if (researchState.taskPrompt.isBlank() && commandInput.isNotBlank()) {
                                        viewModel.updateResearchTaskInput(commandInput)
                                    }
                                    showResearchSheet = true
                                }
                            )
                        }

                        item {
                            QuickMissionsRow(
                                enabled = !isPlanning,
                                onSelectMission = { mission ->
                                    keyboardController?.hide()
                                    viewModel.submitCommand(mission.prompt)
                                }
                            )
                        }

                        if (savedWorkflows.isNotEmpty()) {
                            item {
                                SavedWorkflowsSection(
                                    workflows = savedWorkflows,
                                    enabled = !isPlanning,
                                    onRunCached = { wf -> handleSavedWorkflowRun(wf, false) },
                                    onRunWithGemini = { wf -> handleSavedWorkflowRun(wf, true) },
                                    onDelete = { id -> viewModel.deleteSavedWorkflow(id) }
                                )
                            }
                        }

                        item {
                            TextNowWorkflowsSection(
                                enabled = !isPlanning,
                                onSelectWorkflow = { workflow ->
                                    keyboardController?.hide()
                                    viewModel.submitCommand(workflow.geminiPrompt)
                                }
                            )
                        }

                        item {
                            TextNowTrackerCard(
                                logs = textNowLogs,
                                weeklyGoal = weeklyPointGoal,
                                onQuickLog = { act, pts, note ->
                                    viewModel.logTextNowPoints(act, pts, note)
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar("Logged +$pts pts (${act.label})")
                                    }
                                },
                                onOpenGoalDialog = { showWeeklyGoalDialog = true }
                            )
                        }

                        item {
                            PlanResultSection(
                                uiState = uiState,
                                guidedQueue = guidedQueue,
                                isSpeaking = isSpeaking,
                                onRetryGemini = { prompt -> viewModel.submitCommand(prompt) },
                                onUseOfflineFallback = { prompt -> viewModel.runOfflineFallback(prompt) },
                                onExecuteStep = { stepId -> viewModel.executeStep(stepId) },
                                onStartGuidedRunAll = { viewModel.startGuidedRunAll() },
                                onContinueQueue = { viewModel.continueGuidedQueue() },
                                onSkipQueueStep = { viewModel.skipGuidedQueueStep() },
                                onStopQueue = { viewModel.stopGuidedQueue() },
                                onRefinePlan = { refine -> viewModel.refineActivePlan(refine) },
                                onEditStepParams = { id, t, p, s, ter, num ->
                                    viewModel.updateStepParams(id, t, p, s, ter, num)
                                },
                                onToggleStepEnabled = { id -> viewModel.toggleStepEnabled(id) },
                                onMoveStep = { id, dir -> viewModel.moveStep(id, dir) },
                                onSaveWorkflowClick = { plan -> saveWorkflowTargetPlan = plan },
                                onSpeakBriefing = { txt -> viewModel.speakBriefing(txt) },
                                onStopSpeaking = { viewModel.stopSpeaking() },
                                onConfigureFirebase = { showFirebaseConfigDialog = true },
                                appCheckDebugToken = telemetry.appCheckDebugToken,
                                onCopyAppCheckToken = copyAppCheckToken,
                                onOpenFirebaseConsole = { openFirebaseAppCheckConsole(telemetry.firebaseProjectId) },
                                onConfigureAppCheck = { showAppCheckTokenDialog = true }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showHistorySheet) {
        HistoryBottomSheet(
            missions = recentMissions,
            onDismiss = { showHistorySheet = false },
            onReplayCached = { entry ->
                showHistorySheet = false
                viewModel.replayCachedMission(entry)
            },
            onReplanGemini = { entry ->
                showHistorySheet = false
                viewModel.submitCommand(entry.prompt)
            },
            onClearHistory = { viewModel.clearHistory() }
        )
    }

    if (showCloudSyncSheet) {
        CloudSyncBottomSheet(
            signedInEmail = signedInEmail,
            syncMessage = syncMessage,
            onAuthChanged = { viewModel.refreshAuthState() },
            onSyncNow = { viewModel.pushLocalDataToCloud() },
            onDismiss = { showCloudSyncSheet = false }
        )
    }

    if (showDiagnosticsSheet) {
        DiagnosticsBottomSheet(
            telemetry = telemetry,
            onOpenFirebaseConfig = {
                showDiagnosticsSheet = false
                showFirebaseConfigDialog = true
            },
            onOpenAppCheckConfig = {
                showDiagnosticsSheet = false
                showAppCheckTokenDialog = true
            },
            onDismiss = { showDiagnosticsSheet = false }
        )
    }

    if (showFirebaseConfigDialog) {
        FirebaseConfigDialog(
            onSaveJson = { rawJson -> viewModel.configureFirebaseFromJson(rawJson) },
            onSaveManual = { proj, appId, key -> viewModel.configureFirebaseManual(proj, appId, key) },
            onDismiss = { showFirebaseConfigDialog = false }
        )
    }

    if (showAppCheckTokenDialog) {
        AppCheckDebugTokenDialog(
            currentToken = telemetry.appCheckDebugToken,
            projectId = telemetry.firebaseProjectId,
            onCopyCurrentToken = copyAppCheckToken,
            onOpenFirebaseConsole = openFirebaseAppCheckConsole,
            onSaveToken = { token -> viewModel.configureAppCheckDebugToken(token) },
            onDismiss = { showAppCheckTokenDialog = false }
        )
    }

    if (showWeeklyGoalDialog) {
        WeeklyGoalDialog(
            currentGoal = weeklyPointGoal,
            onSave = { goal ->
                viewModel.updateWeeklyPointGoal(goal)
                showWeeklyGoalDialog = false
            },
            onDismiss = { showWeeklyGoalDialog = false }
        )
    }

    saveWorkflowTargetPlan?.let { targetPlan ->
        SaveWorkflowDialog(
            plan = targetPlan,
            onSave = { title, category, promptTemplate, hour, minute ->
                viewModel.saveCurrentPlanAsWorkflow(title, category, promptTemplate, hour, minute)
                saveWorkflowTargetPlan = null
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Saved workflow \"$title\"")
                }
            },
            onRequestNotificationPermission = { proceed ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        proceed()
                    } else {
                        pendingNotificationCallback = proceed
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                } else {
                    proceed()
                }
            },
            onDismiss = { saveWorkflowTargetPlan = null }
        )
    }

    pendingVariableWorkflow?.let { (wf, replan) ->
        val vars = PilotStepSerializer.extractPlaceholders(wf.promptTemplate)
        VariableFillDialog(
            workflow = wf,
            variables = vars,
            replanWithGemini = replan,
            onRun = { values ->
                val statusMsg = viewModel.runSavedWorkflow(wf, values, replan)
                if (!statusMsg.isNullOrBlank()) {
                    coroutineScope.launch { snackbarHostState.showSnackbar(statusMsg) }
                }
                pendingVariableWorkflow = null
            },
            onDismiss = { pendingVariableWorkflow = null }
        )
    }

    if (showWatchSheet) {
        WatchAndLearnSheet(
            watchState = watchState,
            isAccessibilityEnabled = isAccessibilityEnabled,
            accessibilitySteps = accessibilitySteps,
            replayState = accessibilityReplayState,
            frequentPatterns = frequentPatterns,
            onOpenAccessibilitySettings = {
                AccessibilityWatchBridge.openAccessibilitySettings(context)
            },
            onStartRecording = { viewModel.startWatchMode() },
            onStopRecording = { viewModel.stopWatchMode() },
            onClearTrace = { viewModel.clearWatchTrace() },
            onToggleClipboard = { viewModel.toggleWatchClipboard() },
            onUpdateGoalNote = { viewModel.updateWatchGoalNote(it) },
            onAddNote = { title, note -> viewModel.addWatchNote(title, note) },
            onPerformQuickAction = { step ->
                val statusMsg = viewModel.performAndRecordWatchStep(step)
                coroutineScope.launch { snackbarHostState.showSnackbar(statusMsg) }
            },
            onPickScreenshot = {
                watchScreenshotLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onRemoveScreenshot = { idx -> viewModel.removeWatchScreenshot(idx) },
            onRemoveEvent = { id -> viewModel.removeWatchEvent(id) },
            onRemoveAccessibilityStep = { id -> viewModel.removeAccessibilityStep(id) },
            onReplayAccessibilitySteps = {
                val started = viewModel.replayAccessibilitySteps()
                if (!started) {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Enable Pocket Pilot Accessibility Service to replay UI steps.")
                    }
                } else {
                    showWatchSheet = false
                }
            },
            onStopAccessibilityReplay = { viewModel.stopAccessibilityReplay() },
            onSaveAccessibilityMacro = { title ->
                if (viewModel.saveAccessibilityMacro(title)) {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Saved UI Macro \"$title\" to Saved Workflows")
                    }
                }
            },
            onLearnWorkflow = {
                showWatchSheet = false
                viewModel.learnWorkflowFromWatch()
            },
            onUseFrequentPattern = { prompt ->
                showWatchSheet = false
                viewModel.submitCommand(prompt)
            },
            onDismiss = { showWatchSheet = false }
        )
    }

    if (showResearchSheet) {
        TaskResearchSheet(
            state = researchState,
            onTaskInputChange = { viewModel.updateResearchTaskInput(it) },
            onStartLoop = { maxAttempts -> viewModel.startTaskResearchLoop(maxAttempts = maxAttempts) },
            onStopLoop = { viewModel.stopTaskResearchLoop() },
            onReportFailureAndRetry = { feedback -> viewModel.reportResearchFailureAndRetry(feedback) },
            onSaveWorkflow = { title ->
                if (viewModel.saveResearchedWorkflow(title)) {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Saved researched workflow \"$title\"")
                    }
                }
            },
            onLoadPlanToCockpit = {
                viewModel.loadResearchedPlanToCockpit()
                showResearchSheet = false
            },
            onClear = { viewModel.clearResearchState() },
            onDismiss = { showResearchSheet = false }
        )
    }

    if (showManualDialog) {
        ManualViewerDialog(
            isDarkTheme = isDarkTheme,
            onDismiss = { showManualDialog = false }
        )
    }
}
