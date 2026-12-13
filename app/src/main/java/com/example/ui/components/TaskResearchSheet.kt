package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.ResearchPhase
import com.example.ai.TaskResearchState
import com.example.model.StepExecutionStatus
import com.example.ui.theme.LocalPilotExtraColors

private val RESEARCH_PRESETS = listOf(
    "Research & launch a Pomodoro web timer + 25m clock timer" to "Focus Web + Timer",
    "Research how to enable Wireless Debugging on Android and open Settings" to "Wireless ADB Setup",
    "Research best free Markdown notes web app, open it, and copy daily template" to "Markdown Notes",
    "Research legitimate TextNow daily check-in & referral workflow" to "TextNow Bonus Research"
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskResearchSheet(
    state: TaskResearchState,
    onTaskInputChange: (String) -> Unit,
    onStartLoop: (maxAttempts: Int) -> Unit,
    onStopLoop: () -> Unit,
    onReportFailureAndRetry: (String) -> Unit,
    onSaveWorkflow: (String) -> Unit,
    onLoadPlanToCockpit: () -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val extraColors = LocalPilotExtraColors.current
    val uriHandler = LocalUriHandler.current
    var maxRetries by remember { mutableIntStateOf(3) }
    var failureFeedback by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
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
                            imageVector = Icons.Filled.TravelExplore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.task_research_title),
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = "Web Search → Build → Attempt → Re-Research on Failure",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                    if (!state.isRunning && (state.attempts.isNotEmpty() || state.taskPrompt.isNotBlank())) {
                        TextButton(
                            onClick = onClear,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("research_clear_button")
                        ) {
                            Text("Clear")
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = state.taskPrompt,
                    onValueChange = onTaskInputChange,
                    label = { Text("Advanced Task to Research & Automate") },
                    placeholder = { Text("e.g. Research how to pair wireless ADB and open developer settings") },
                    minLines = 2,
                    maxLines = 4,
                    enabled = !state.isRunning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("research_task_input")
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Advanced Research Examples",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(RESEARCH_PRESETS) { idx, (prompt, label) ->
                            Surface(
                                onClick = { if (!state.isRunning) onTaskInputChange(prompt) },
                                enabled = !state.isRunning,
                                shape = RoundedCornerShape(10.dp),
                                color = extraColors.elevatedCard,
                                border = BorderStroke(1.dp, extraColors.borderSubtle),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("research_preset_$idx")
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Max Auto-Retries on Failure",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(2, 3, 5).forEach { count ->
                            Surface(
                                onClick = { if (!state.isRunning) maxRetries = count },
                                shape = CircleShape,
                                color = if (maxRetries == count) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    extraColors.elevatedCard
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (maxRetries == count) MaterialTheme.colorScheme.primary else extraColors.borderSubtle
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("research_max_attempts_$count")
                            ) {
                                Text(
                                    text = "${count}x",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (maxRetries == count) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }

            item {
                if (state.isRunning) {
                    OutlinedButton(
                        onClick = onStopLoop,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("stop_research_loop_button")
                    ) {
                        Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Stop Research Loop")
                    }
                } else {
                    Button(
                        onClick = { onStartLoop(maxRetries) },
                        enabled = state.taskPrompt.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("start_research_loop_button")
                    ) {
                        Icon(Icons.Filled.TravelExplore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Research, Build & Retry Until Success")
                    }
                }
            }

            if (state.phase != ResearchPhase.IDLE || !state.errorMessage.isNullOrBlank()) {
                item {
                    val isSuccess = state.phase == ResearchPhase.SUCCEEDED
                    val isError = state.phase == ResearchPhase.FAILED || !state.errorMessage.isNullOrBlank()
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = when {
                            isSuccess -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                            isError -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                            else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        },
                        border = BorderStroke(
                            1.dp,
                            when {
                                isSuccess -> MaterialTheme.colorScheme.secondary
                                isError -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.primary
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("research_status_card")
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
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = when {
                                            isSuccess -> Icons.Filled.CheckCircle
                                            isError -> Icons.Filled.ErrorOutline
                                            else -> Icons.Filled.Autorenew
                                        },
                                        contentDescription = null,
                                        tint = when {
                                            isSuccess -> MaterialTheme.colorScheme.secondary
                                            isError -> MaterialTheme.colorScheme.error
                                            else -> MaterialTheme.colorScheme.primary
                                        },
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = state.phase.label,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                }
                                if (state.currentAttempt > 0) {
                                    Text(
                                        text = "Attempt ${state.currentAttempt}/${state.maxAttempts}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Text(
                                text = state.errorMessage ?: state.statusDetail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (state.isRunning) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }

            if (state.citations.isNotEmpty() || state.latestResearchSummary.isNotBlank()) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = extraColors.elevatedCard,
                        border = BorderStroke(1.dp, extraColors.borderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("research_findings_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Public,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Google Search Findings (${state.citations.size} source(s))",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                            if (state.searchQueries.isNotEmpty()) {
                                Text(
                                    text = "Queries: ${state.searchQueries.joinToString(" • ")}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (state.latestResearchSummary.isNotBlank()) {
                                Text(
                                    text = state.latestResearchSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 8,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (state.citations.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    state.citations.take(6).forEachIndexed { idx, cite ->
                                        Surface(
                                            onClick = { runCatching { uriHandler.openUri(cite.uri) } },
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(1.dp, extraColors.borderSubtle),
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("research_citation_$idx")
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                            ) {
                                                Text(
                                                    text = cite.title.take(26),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                                    contentDescription = "Open source link",
                                                    modifier = Modifier.size(12.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (state.attempts.isNotEmpty()) {
                item {
                    Text(
                        text = "Attempt & Self-Healing Log (${state.attempts.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                itemsIndexed(state.attempts) { idx, attempt ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = extraColors.elevatedCard,
                        border = BorderStroke(
                            1.dp,
                            if (attempt.succeeded) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("research_attempt_row_$idx")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Attempt #${attempt.attemptNumber}: ${attempt.plan.planTitle}",
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (attempt.succeeded) "PASSED" else "FAILED",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (attempt.succeeded) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                                )
                            }
                            if (!attempt.failureReason.isNullOrBlank()) {
                                Text(
                                    text = "Diagnosed Failure: ${attempt.failureReason}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            attempt.plan.steps.forEachIndexed { sIdx, step ->
                                val statusTag = when (step.status) {
                                    StepExecutionStatus.EXECUTED -> "✓"
                                    StepExecutionStatus.FAILED -> "✗"
                                    StepExecutionStatus.SKIPPED -> "–"
                                    else -> "•"
                                }
                                Text(
                                    text = "  $statusTag ${sIdx + 1}. ${step.title} (${step.actionType.label})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            if (!state.isRunning && state.activePlan != null) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onSaveWorkflow(state.activePlan.planTitle) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("save_researched_workflow_button")
                        ) {
                            Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Save Workflow", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = onLoadPlanToCockpit,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("load_researched_plan_button")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Open Flight Plan", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                item {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = extraColors.elevatedCard,
                        border = BorderStroke(1.dp, extraColors.borderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "External App Didn't Work? Tell Task Researcher What Failed",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = failureFeedback,
                                    onValueChange = { failureFeedback = it },
                                    placeholder = { Text("e.g. URL gave 404 or menu option missing") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("research_failure_feedback_input")
                                )
                                Button(
                                    onClick = {
                                        val msg = failureFeedback.trim()
                                        if (msg.isNotEmpty()) {
                                            onReportFailureAndRetry(msg)
                                            failureFeedback = ""
                                        }
                                    },
                                    enabled = failureFeedback.isNotBlank(),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("research_remediate_button")
                                ) {
                                    Text("Fix & Retry")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
