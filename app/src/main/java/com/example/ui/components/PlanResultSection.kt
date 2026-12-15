package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.GuidedQueueState
import com.example.model.PilotActionStep
import com.example.model.PilotActionType
import com.example.model.PilotPlan
import com.example.model.PilotUiState
import com.example.model.PlannerSource
import com.example.model.StepExecutionStatus
import com.example.ui.theme.LocalPilotExtraColors
import java.util.Locale

@Composable
fun PlanResultSection(
    uiState: PilotUiState,
    guidedQueue: GuidedQueueState?,
    isSpeaking: Boolean,
    onRetryGemini: (String) -> Unit,
    onUseOfflineFallback: (String) -> Unit,
    onExecuteStep: (String) -> Unit,
    onStartGuidedRunAll: () -> Unit,
    onContinueQueue: () -> Unit,
    onSkipQueueStep: () -> Unit,
    onStopQueue: () -> Unit,
    onRefinePlan: (String) -> Unit,
    onEditStepParams: (String, String, String, String, String, Int) -> Unit,
    onToggleStepEnabled: (String) -> Unit,
    onMoveStep: (String, Int) -> Unit,
    onSaveWorkflowClick: (PilotPlan) -> Unit,
    onSpeakBriefing: (String) -> Unit,
    onStopSpeaking: () -> Unit,
    onConfigureFirebase: () -> Unit = {},
    appCheckDebugToken: String? = null,
    onCopyAppCheckToken: (String) -> Unit = {},
    onOpenFirebaseConsole: () -> Unit = {},
    onConfigureAppCheck: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var editingStep by remember { mutableStateOf<PilotActionStep?>(null) }
    var preFlightSteps by remember { mutableStateOf<List<PilotActionStep>?>(null) }

    Column(modifier = modifier.fillMaxWidth()) {
        when (uiState) {
            is PilotUiState.Idle -> IdleEmptyCard()
            is PilotUiState.Loading -> PlanningProgressCard(
                prompt = uiState.prompt,
                modelLabel = PlannerSource.GEMINI_PRIMARY.displayLabel,
                bytesReceived = 0
            )
            is PilotUiState.Streaming -> PlanningProgressCard(
                prompt = uiState.prompt,
                modelLabel = uiState.modelLabel,
                bytesReceived = uiState.bytesReceived
            )
            is PilotUiState.Error -> GeminiErrorCard(
                state = uiState,
                appCheckDebugToken = appCheckDebugToken,
                onRetryGemini = { onRetryGemini(uiState.prompt) },
                onUseOfflineFallback = { onUseOfflineFallback(uiState.prompt) },
                onConfigureFirebase = onConfigureFirebase,
                onCopyAppCheckToken = onCopyAppCheckToken,
                onOpenFirebaseConsole = onOpenFirebaseConsole,
                onConfigureAppCheck = onConfigureAppCheck
            )
            is PilotUiState.Success -> {
                val plan = uiState.plan
                ActiveFlightPlanCard(
                    plan = plan,
                    guidedQueue = guidedQueue,
                    isSpeaking = isSpeaking,
                    onExecuteStep = onExecuteStep,
                    onExecuteAll = {
                        val highImpact = plan.steps.filter {
                            it.isEnabled && it.actionType.isHighImpact && it.status != StepExecutionStatus.EXECUTED
                        }
                        if (highImpact.isNotEmpty()) {
                            preFlightSteps = highImpact
                        } else {
                            onStartGuidedRunAll()
                        }
                    },
                    onContinueQueue = onContinueQueue,
                    onSkipQueueStep = onSkipQueueStep,
                    onStopQueue = onStopQueue,
                    onRetryWithGemini = { onRetryGemini(plan.userPrompt) },
                    onRefinePlan = onRefinePlan,
                    onEditStep = { editingStep = it },
                    onToggleStepEnabled = onToggleStepEnabled,
                    onMoveStep = onMoveStep,
                    onSaveWorkflowClick = { onSaveWorkflowClick(plan) },
                    onSpeakBriefing = onSpeakBriefing,
                    onStopSpeaking = onStopSpeaking
                )
            }
        }
    }

    editingStep?.let { target ->
        StepEditorDialog(
            step = target,
            onSave = { title, primary, secondary, tertiary, numeric ->
                onEditStepParams(target.id, title, primary, secondary, tertiary, numeric)
                editingStep = null
            },
            onDismiss = { editingStep = null }
        )
    }

    preFlightSteps?.let { highImpact ->
        PreFlightConfirmationDialog(
            highImpactSteps = highImpact,
            onConfirm = {
                preFlightSteps = null
                onStartGuidedRunAll()
            },
            onDismiss = { preFlightSteps = null }
        )
    }
}

@Composable
private fun IdleEmptyCard() {
    val extraColors = LocalPilotExtraColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("idle_empty_card"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extraColors.borderSubtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.FlightTakeoff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.empty_state_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.empty_state_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PlanningProgressCard(
    prompt: String,
    modelLabel: String,
    bytesReceived: Int
) {
    val extraColors = LocalPilotExtraColors.current
    val pulseTransition = rememberInfiniteTransition(label = "radarPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alpha"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("planning_progress_card"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(20.dp)
                            .alpha(pulseAlpha)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (bytesReceived > 0) stringResource(R.string.status_streaming) else stringResource(R.string.status_loading),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = modelLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "\"$prompt\"",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(14.dp))
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = extraColors.elevatedCard
            )
            if (bytesReceived > 0) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Streaming structured plan ($bytesReceived chars)…",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}

@Composable
private fun GeminiErrorCard(
    state: PilotUiState.Error,
    appCheckDebugToken: String?,
    onRetryGemini: () -> Unit,
    onUseOfflineFallback: () -> Unit,
    onConfigureFirebase: () -> Unit,
    onCopyAppCheckToken: (String) -> Unit,
    onOpenFirebaseConsole: () -> Unit,
    onConfigureAppCheck: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("gemini_error_card"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Gemini AI Unavailable",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = state.message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            if (state.isAppCheckError) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Debug APK App Check Setup",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Sideloaded Debug APKs need this phone's App Check debug token registered once in Firebase Console -> App Check -> Apps -> Manage debug tokens.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!appCheckDebugToken.isNullOrBlank()) {
                            Text(
                                text = appCheckDebugToken,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = { onCopyAppCheckToken(appCheckDebugToken) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("error_copy_appcheck_token")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Copy Token", style = MaterialTheme.typography.labelMedium)
                                }
                                OutlinedButton(
                                    onClick = onOpenFirebaseConsole,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("error_open_appcheck_console")
                                ) {
                                    Text("Add in Console", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                        TextButton(
                            onClick = onConfigureAppCheck,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("error_set_appcheck_token")
                        ) {
                            Text("Paste Existing Debug Token Instead")
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onRetryGemini,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("retry_gemini_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.btn_retry_gemini), style = MaterialTheme.typography.labelLarge)
                }

                if (state.canOfferOfflineFallback) {
                    OutlinedButton(
                        onClick = onUseOfflineFallback,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("offline_fallback_button")
                    ) {
                        Text(
                            text = stringResource(R.string.btn_use_offline_fallback),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (state.isMissingFirebaseConfig) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onConfigureFirebase,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("configure_firebase_button")
                ) {
                    Text(
                        text = "Configure Firebase (Paste google-services.json)",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun GuidedQueueBanner(
    queue: GuidedQueueState,
    onContinue: () -> Unit,
    onSkip: () -> Unit,
    onStop: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("guided_queue_banner")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = if (queue.waitingForResume) {
                    "Ready for Step ${queue.currentStepIndex + 1} of ${queue.totalSteps}"
                } else {
                    "Paused after Step ${queue.currentStepIndex + 1} of ${queue.totalSteps} — return here to continue"
                },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = queue.currentStepTitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onContinue,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("queue_continue_button")
                ) {
                    Text("Continue", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onSkip,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("queue_skip_button")
                ) {
                    Text("Skip", style = MaterialTheme.typography.labelMedium)
                }
                TextButton(
                    onClick = onStop,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("queue_stop_button")
                ) {
                    Text("Stop", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun ActiveFlightPlanCard(
    plan: PilotPlan,
    guidedQueue: GuidedQueueState?,
    isSpeaking: Boolean,
    onExecuteStep: (String) -> Unit,
    onExecuteAll: () -> Unit,
    onContinueQueue: () -> Unit,
    onSkipQueueStep: () -> Unit,
    onStopQueue: () -> Unit,
    onRetryWithGemini: () -> Unit,
    onRefinePlan: (String) -> Unit,
    onEditStep: (PilotActionStep) -> Unit,
    onToggleStepEnabled: (String) -> Unit,
    onMoveStep: (String, Int) -> Unit,
    onSaveWorkflowClick: () -> Unit,
    onSpeakBriefing: (String) -> Unit,
    onStopSpeaking: () -> Unit
) {
    val extraColors = LocalPilotExtraColors.current
    val isOfflineOrCached = plan.source == PlannerSource.OFFLINE_FALLBACK || plan.source == PlannerSource.CACHED_REPLAY
    val hasRunnableSteps = plan.steps.any {
        it.isEnabled && it.status != StepExecutionStatus.EXECUTED && it.status != StepExecutionStatus.SKIPPED
    }
    var refineInput by remember(plan.id) { mutableStateOf("") }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("flight_plan_card"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extraColors.borderSubtle),
        tonalElevation = 2.dp
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (plan.source == PlannerSource.OFFLINE_FALLBACK) {
                            MaterialTheme.colorScheme.tertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        }
                    ) {
                        Text(
                            text = plan.source.displayLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (plan.source == PlannerSource.OFFLINE_FALLBACK) {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = "${plan.latencyMs} ms",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (hasRunnableSteps && guidedQueue == null) {
                    Button(
                        onClick = onExecuteAll,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("run_all_button")
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.btn_execute_all), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = plan.planTitle,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = plan.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = {
                        if (isSpeaking) {
                            onStopSpeaking()
                        } else {
                            val briefings = plan.steps
                                .filter { it.actionType == PilotActionType.ANSWER_ONLY }
                                .joinToString(". ") { it.detail.ifBlank { it.primaryParam } }
                            onSpeakBriefing("${plan.planTitle}. ${plan.summary}. $briefings")
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("tts_speak_button")
                ) {
                    Icon(
                        imageVector = if (isSpeaking) Icons.Filled.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isSpeaking) stringResource(R.string.btn_stop_speaking) else stringResource(R.string.btn_read_aloud),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onSaveWorkflowClick,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("save_workflow_button")
                ) {
                    Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.btn_save_workflow),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isOfflineOrCached) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onRetryWithGemini,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("upgrade_to_gemini_button")
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Re-plan with Gemini AI", style = MaterialTheme.typography.labelLarge)
                }
            }

            AnimatedVisibility(visible = plan.safetyNote.isNotBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = plan.safetyNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            if (guidedQueue != null) {
                Spacer(modifier = Modifier.height(12.dp))
                GuidedQueueBanner(
                    queue = guidedQueue,
                    onContinue = onContinueQueue,
                    onSkip = onSkipQueueStep,
                    onStop = onStopQueue
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                plan.steps.forEachIndexed { index, step ->
                    ActionStepCard(
                        index = index,
                        totalSteps = plan.steps.size,
                        step = step,
                        onExecute = { onExecuteStep(step.id) },
                        onEdit = { onEditStep(step) },
                        onToggleEnabled = { onToggleStepEnabled(step.id) },
                        onMoveUp = { onMoveStep(step.id, -1) },
                        onMoveDown = { onMoveStep(step.id, 1) },
                        onSpeakStep = { onSpeakBriefing("${step.title}. ${step.detail}") }
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = refineInput,
                    onValueChange = { refineInput = it },
                    placeholder = {
                        Text(
                            text = "Refine plan (e.g. Change alarm to 6:45 AM)",
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (refineInput.isNotBlank()) {
                                val next = refineInput.trim()
                                refineInput = ""
                                onRefinePlan(next)
                            }
                        }
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("refine_plan_input")
                )
                Button(
                    onClick = {
                        val next = refineInput.trim()
                        if (next.isNotEmpty()) {
                            refineInput = ""
                            onRefinePlan(next)
                        }
                    },
                    enabled = refineInput.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("refine_plan_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Refine plan with Gemini")
                }
            }
        }
    }
}

@Composable
private fun ActionStepCard(
    index: Int,
    totalSteps: Int,
    step: PilotActionStep,
    onExecute: () -> Unit,
    onEdit: () -> Unit,
    onToggleEnabled: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onSpeakStep: () -> Unit
) {
    val extraColors = LocalPilotExtraColors.current
    val borderColor = when {
        !step.isEnabled || step.status == StepExecutionStatus.SKIPPED -> extraColors.borderSubtle
        step.status == StepExecutionStatus.EXECUTED -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)
        step.status == StepExecutionStatus.FAILED -> MaterialTheme.colorScheme.error.copy(alpha = 0.65f)
        step.status == StepExecutionStatus.RUNNING -> MaterialTheme.colorScheme.primary
        else -> extraColors.borderSubtle
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = extraColors.elevatedCard,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (step.isEnabled) 1f else 0.58f)
            .testTag("action_step_card_$index")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = iconForAction(step.actionType),
                                contentDescription = step.actionType.label,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${index + 1}. ${step.actionType.name}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = step.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                when (step.status) {
                    StepExecutionStatus.RUNNING -> {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    }
                    StepExecutionStatus.EXECUTED -> {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = "Executed",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    StepExecutionStatus.SKIPPED -> {
                        Text(
                            text = "SKIPPED",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    else -> {
                        Button(
                            onClick = onExecute,
                            enabled = step.isEnabled,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("step_run_button_$index")
                        ) {
                            Text(
                                text = if (step.actionType == PilotActionType.ANSWER_ONLY) "Done" else stringResource(R.string.btn_launch_step),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }

            if (step.detail.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = step.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (step.validationHint.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    onClick = onEdit,
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("step_validation_hint_$index")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${step.validationHint} (Tap to edit)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }

            val paramPreview = buildParamPreview(step)
            if (paramPreview.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = paramPreview,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }

            if (!step.executionMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = step.executionMessage,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (step.status == StepExecutionStatus.FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.secondary
                    }
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (step.actionType == PilotActionType.ANSWER_ONLY) {
                    IconButton(
                        onClick = onSpeakStep,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Read step aloud",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("step_edit_button_$index")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = "Edit step parameters",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onMoveUp,
                    enabled = index > 0,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("step_move_up_$index")
                ) {
                    Icon(
                        imageVector = Icons.Filled.ArrowUpward,
                        contentDescription = "Move step up",
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onMoveDown,
                    enabled = index < totalSteps - 1,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("step_move_down_$index")
                ) {
                    Icon(
                        imageVector = Icons.Filled.ArrowDownward,
                        contentDescription = "Move step down",
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onToggleEnabled,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("step_toggle_button_$index")
                ) {
                    Icon(
                        imageVector = if (step.isEnabled) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                        contentDescription = if (step.isEnabled) "Skip step" else "Enable step",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

private fun buildParamPreview(step: PilotActionStep): String {
    val parts = buildList {
        if (step.primaryParam.isNotBlank()) add(step.primaryParam)
        if (step.secondaryParam.isNotBlank()) add(step.secondaryParam)
        if (step.tertiaryParam.isNotBlank()) add(step.tertiaryParam)
        if (step.numericParam > 0) {
            when (step.actionType) {
                PilotActionType.SET_ALARM -> {
                    val h = (step.numericParam / 100).coerceIn(0, 23)
                    val m = (step.numericParam % 100).coerceIn(0, 59)
                    add(String.format(Locale.US, "time=%02d:%02d", h, m))
                }
                PilotActionType.SET_TIMER -> add("duration=${step.numericParam}s")
                PilotActionType.CREATE_CALENDAR_EVENT -> add("duration=${step.numericParam}m")
                else -> add("value=${step.numericParam}")
            }
        }
    }
    return parts.joinToString("  •  ")
}

private fun iconForAction(type: PilotActionType): ImageVector = when (type) {
    PilotActionType.SET_ALARM -> Icons.Filled.Alarm
    PilotActionType.SET_TIMER -> Icons.Filled.Timer
    PilotActionType.OPEN_MAP -> Icons.Filled.Map
    PilotActionType.WEB_SEARCH -> Icons.Filled.Search
    PilotActionType.OPEN_URL -> Icons.Filled.Language
    PilotActionType.DRAFT_EMAIL -> Icons.Filled.Email
    PilotActionType.DRAFT_SMS -> Icons.Filled.Sms
    PilotActionType.DIAL_NUMBER -> Icons.Filled.Phone
    PilotActionType.CREATE_CALENDAR_EVENT -> Icons.Filled.CalendarMonth
    PilotActionType.OPEN_SETTINGS -> Icons.Filled.Settings
    PilotActionType.OPEN_CAMERA -> Icons.Filled.CameraAlt
    PilotActionType.SHARE_TEXT -> Icons.Filled.Share
    PilotActionType.COPY_TO_CLIPBOARD -> Icons.Filled.ContentCopy
    PilotActionType.LAUNCH_APP -> Icons.AutoMirrored.Filled.OpenInNew
    PilotActionType.ANSWER_ONLY -> Icons.Filled.Info
}
