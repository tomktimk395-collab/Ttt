package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.PilotActionStep
import com.example.ui.theme.LocalPilotExtraColors
import com.example.watch.AccessibilityWatchStep
import com.example.watch.FrequentPatternSuggestion
import com.example.watch.ReplayStatusState
import com.example.watch.WATCH_QUICK_ACTIONS
import com.example.watch.WatchSessionState

@Composable
fun WatchModeBanner(
    watchState: WatchSessionState,
    accessibilityStepCount: Int = 0,
    replayState: ReplayStatusState = ReplayStatusState(),
    onOpenStudio: () -> Unit,
    onLearnNow: () -> Unit,
    onStopReplay: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val pulse by rememberInfiniteTransition(label = "watchPulse").animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "alpha"
    )
    val totalActions = watchState.events.size + accessibilityStepCount
    val canLearn = totalActions > 0 || watchState.screenshots.isNotEmpty() || watchState.goalNote.isNotBlank()

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (replayState.isReplaying) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.9f)
        } else {
            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f)
        },
        border = BorderStroke(
            1.dp,
            if (replayState.isReplaying) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("watch_mode_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = if (replayState.isReplaying) Icons.Filled.PlayArrow else Icons.Filled.FiberManualRecord,
                    contentDescription = if (replayState.isReplaying) "Replay active" else "Recording active",
                    tint = if (replayState.isReplaying) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .size(16.dp)
                        .alpha(pulse)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = if (replayState.isReplaying) "Replaying Watched Macro" else "Watch Mode Recording",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Text(
                        text = if (replayState.isReplaying) {
                            replayState.statusMessage.ifBlank { "Step ${replayState.currentStep}/${replayState.totalSteps}" }
                        } else {
                            "$totalActions action(s) • ${watchState.screenshots.size} frame(s)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (replayState.isReplaying) {
                OutlinedButton(
                    onClick = onStopReplay,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("banner_stop_replay_button")
                ) {
                    Text("Stop", style = MaterialTheme.typography.labelMedium)
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = onOpenStudio,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("watch_banner_open_studio")
                    ) {
                        Text("Studio", style = MaterialTheme.typography.labelMedium)
                    }
                    Button(
                        onClick = onLearnNow,
                        enabled = canLearn,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("watch_banner_learn_now")
                    ) {
                        Text("Learn", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchAndLearnSheet(
    watchState: WatchSessionState,
    isAccessibilityEnabled: Boolean,
    accessibilitySteps: List<AccessibilityWatchStep>,
    replayState: ReplayStatusState,
    frequentPatterns: List<FrequentPatternSuggestion>,
    onOpenAccessibilitySettings: () -> Unit,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onClearTrace: () -> Unit,
    onToggleClipboard: () -> Unit,
    onUpdateGoalNote: (String) -> Unit,
    onAddNote: (String, String) -> Unit,
    onPerformQuickAction: (PilotActionStep) -> Unit,
    onPickScreenshot: () -> Unit,
    onRemoveScreenshot: (Int) -> Unit,
    onRemoveEvent: (String) -> Unit,
    onRemoveAccessibilityStep: (String) -> Unit,
    onReplayAccessibilitySteps: () -> Unit,
    onStopAccessibilityReplay: () -> Unit,
    onSaveAccessibilityMacro: (String) -> Unit,
    onLearnWorkflow: () -> Unit,
    onUseFrequentPattern: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val extraColors = LocalPilotExtraColors.current
    var noteInput by remember { mutableStateOf("") }
    val canLearn = watchState.events.isNotEmpty() ||
        accessibilitySteps.isNotEmpty() ||
        watchState.screenshots.isNotEmpty() ||
        watchState.goalNote.isNotBlank()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 660.dp)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Visibility,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.watch_studio_title),
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = if (watchState.isRecording) "Recording your actions" else "Cross-app watcher & replay studio",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (watchState.isRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (watchState.events.isNotEmpty() || accessibilitySteps.isNotEmpty() || watchState.screenshots.isNotEmpty()) {
                        TextButton(
                            onClick = onClearTrace,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("watch_clear_button")
                        ) {
                            Text("Clear")
                        }
                    }
                }
            }

            item {
                AccessibilityStatusCard(
                    isAccessibilityEnabled = isAccessibilityEnabled,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings
                )
            }

            if (replayState.isReplaying || replayState.statusMessage.isNotBlank()) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("watch_replay_status_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = replayState.statusMessage.ifBlank { "Replaying watched macro…" },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                if (replayState.isReplaying) {
                                    OutlinedButton(
                                        onClick = onStopAccessibilityReplay,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("watch_stop_replay_button")
                                    ) {
                                        Text("Stop", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                            if (replayState.isReplaying && replayState.totalSteps > 0) {
                                LinearProgressIndicator(
                                    progress = {
                                        (replayState.currentStep.toFloat() / replayState.totalSteps.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (watchState.isRecording) {
                        OutlinedButton(
                            onClick = onStopRecording,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("watch_toggle_recording_button")
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pause Watch")
                        }
                    } else {
                        Button(
                            onClick = onStartRecording,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("watch_toggle_recording_button")
                        ) {
                            Icon(Icons.Filled.FiberManualRecord, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Start Watch Mode")
                        }
                    }

                    OutlinedButton(
                        onClick = onPickScreenshot,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("watch_add_screenshot_button")
                    ) {
                        Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Frame (${watchState.screenshots.size}/4)")
                    }
                }
            }

            if (accessibilitySteps.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Cross-App Watched Actions (${accessibilitySteps.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onReplayAccessibilitySteps,
                                enabled = isAccessibilityEnabled && !replayState.isReplaying,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("watch_replay_accessibility_button")
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Replay Actions", style = MaterialTheme.typography.labelMedium)
                            }
                            OutlinedButton(
                                onClick = {
                                    val defaultTitle = watchState.goalNote.trim().ifBlank {
                                        val firstApp = accessibilitySteps.firstOrNull()?.appLabel ?: "Cross-App"
                                        "$firstApp Macro (${accessibilitySteps.size})"
                                    }
                                    onSaveAccessibilityMacro(defaultTitle)
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("watch_save_macro_button")
                            ) {
                                Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Save Macro", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
                itemsIndexed(accessibilitySteps, key = { _, step -> step.id }) { idx, step ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = extraColors.elevatedCard,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("acc_event_row_$idx")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${idx + 1}. ${step.actionType.label} • ${step.appLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = step.displayTitle(),
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val meta = buildList {
                                    if (step.viewId.isNotBlank()) add(step.viewId.substringAfterLast('/'))
                                    if (step.centerX > 0 || step.centerY > 0) add("(${step.centerX}, ${step.centerY})")
                                }.joinToString(" • ")
                                if (meta.isNotBlank()) {
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onRemoveAccessibilityStep(step.id) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("delete_acc_step_$idx")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "Remove accessibility step",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Do & Record Quick Actions (tap to perform + log)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(WATCH_QUICK_ACTIONS) { idx, step ->
                            Surface(
                                onClick = { onPerformQuickAction(step) },
                                shape = RoundedCornerShape(10.dp),
                                color = extraColors.elevatedCard,
                                border = BorderStroke(1.dp, extraColors.borderSubtle),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("watch_quick_action_$idx")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = step.title,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Watch Foreground Clipboard",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Detects text copied while returning to Pocket Pilot",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = watchState.watchClipboard,
                        onCheckedChange = { onToggleClipboard() },
                        modifier = Modifier.testTag("watch_clipboard_switch")
                    )
                }
            }

            if (watchState.screenshots.isNotEmpty()) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(watchState.screenshots) { idx, bmp ->
                            Box {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Demonstration screenshot ${idx + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                IconButton(
                                    onClick = { onRemoveScreenshot(idx) },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Remove frame",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = noteInput,
                        onValueChange = { noteInput = it },
                        placeholder = { Text("Add a manual step note (optional)") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("watch_note_input")
                    )
                    OutlinedButton(
                        onClick = {
                            onAddNote("Step Observation", noteInput)
                            noteInput = ""
                        },
                        enabled = noteInput.isNotBlank(),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("watch_add_note_button")
                    ) {
                        Text("Log")
                    }
                }
            }

            if (watchState.events.isNotEmpty()) {
                item {
                    Text(
                        text = "In-App Observed Timeline (${watchState.events.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                itemsIndexed(watchState.events, key = { _, ev -> ev.id }) { idx, ev ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = extraColors.elevatedCard,
                        border = BorderStroke(1.dp, extraColors.borderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("watch_event_row_$idx")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "${idx + 1}. ${ev.kind.label}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                    if (ev.dwellSeconds > 0) {
                                        Text(
                                            text = "${ev.dwellSeconds}s dwell",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.tertiary
                                        )
                                    }
                                }
                                Text(
                                    text = ev.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = ev.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onRemoveEvent(ev.id) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "Remove observed step",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = watchState.goalNote,
                    onValueChange = onUpdateGoalNote,
                    label = { Text("Routine Name / Goal Rule") },
                    placeholder = { Text("e.g. TextNow daily bonus check-in") },
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("watch_goal_input")
                )
            }

            item {
                Button(
                    onClick = onLearnWorkflow,
                    enabled = canLearn,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("learn_from_watch_button")
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Stop & Learn Workflow with Gemini AI")
                }
            }

            if (frequentPatterns.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Detected Repetitive History Patterns",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                itemsIndexed(frequentPatterns) { idx, pattern ->
                    Surface(
                        onClick = { onUseFrequentPattern(pattern.samplePrompt) },
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("frequent_pattern_btn_$idx")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Repeat,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = pattern.displayTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = pattern.samplePrompt,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondary
                            ) {
                                Text(
                                    text = "${pattern.repeatCount}x",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccessibilityStatusCard(
    isAccessibilityEnabled: Boolean,
    onOpenAccessibilitySettings: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = if (isAccessibilityEnabled) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
        },
        border = BorderStroke(
            1.dp,
            if (isAccessibilityEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("accessibility_status_card")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (isAccessibilityEnabled) Icons.Filled.CheckCircle else Icons.Filled.AccessibilityNew,
                    contentDescription = null,
                    tint = if (isAccessibilityEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isAccessibilityEnabled) {
                            "Accessibility Watcher Active"
                        } else {
                            "Enable Accessibility Service"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.watch_compliance_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (!isAccessibilityEnabled) {
                Button(
                    onClick = onOpenAccessibilitySettings,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("open_accessibility_settings_button")
                ) {
                    Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open Android Accessibility Settings")
                }
            }
        }
    }
}
