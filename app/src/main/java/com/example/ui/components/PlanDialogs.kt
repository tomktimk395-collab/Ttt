package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.model.PilotActionStep
import com.example.model.PilotActionType
import com.example.model.PilotPlan
import com.example.ui.theme.LocalPilotExtraColors

@Composable
fun PreFlightConfirmationDialog(
    highImpactSteps: List<PilotActionStep>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val extraColors = LocalPilotExtraColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Filled.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary
            )
        },
        title = { Text("Confirm High-Impact Actions") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "This plan includes external communication actions. Pocket Pilot will pause after each external app launch so you stay in full control:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                highImpactSteps.forEach { step ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = extraColors.elevatedCard,
                        border = BorderStroke(1.dp, extraColors.borderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "${step.actionType.label}: ${step.title}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (step.primaryParam.isNotBlank()) {
                                Text(
                                    text = step.primaryParam,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("preflight_confirm_button")
            ) {
                Text("Start Guided Run")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("preflight_cancel_button")
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun StepEditorDialog(
    step: PilotActionStep,
    onSave: (title: String, primary: String, secondary: String, tertiary: String, numeric: Int) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember(step.id) { mutableStateOf(step.title) }
    var primary by remember(step.id) { mutableStateOf(step.primaryParam) }
    var secondary by remember(step.id) { mutableStateOf(step.secondaryParam) }
    var tertiary by remember(step.id) { mutableStateOf(step.tertiaryParam) }

    val initialHour = if (step.actionType == PilotActionType.SET_ALARM) (step.numericParam / 100).coerceIn(0, 23) else 7
    val initialMin = if (step.actionType == PilotActionType.SET_ALARM) (step.numericParam % 100).coerceIn(0, 59) else 0
    var alarmHour by remember(step.id) { mutableStateOf(initialHour.toString().padStart(2, '0')) }
    var alarmMinute by remember(step.id) { mutableStateOf(initialMin.toString().padStart(2, '0')) }
    var numericText by remember(step.id) { mutableStateOf(step.numericParam.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit ${step.actionType.label} Step") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (step.validationHint.isNotBlank()) {
                    Text(
                        text = "Tip: ${step.validationHint}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Step Title") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("step_editor_title")
                )

                OutlinedTextField(
                    value = primary,
                    onValueChange = { primary = it },
                    label = { Text(primaryLabelFor(step.actionType)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("step_editor_primary")
                )

                if (step.actionType in setOf(
                        PilotActionType.DRAFT_EMAIL,
                        PilotActionType.CREATE_CALENDAR_EVENT,
                        PilotActionType.SHARE_TEXT,
                        PilotActionType.COPY_TO_CLIPBOARD
                    ) || secondary.isNotBlank()
                ) {
                    OutlinedTextField(
                        value = secondary,
                        onValueChange = { secondary = it },
                        label = { Text(secondaryLabelFor(step.actionType)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("step_editor_secondary")
                    )
                }

                if (step.actionType in setOf(
                        PilotActionType.DRAFT_EMAIL,
                        PilotActionType.CREATE_CALENDAR_EVENT
                    ) || tertiary.isNotBlank()
                ) {
                    OutlinedTextField(
                        value = tertiary,
                        onValueChange = { tertiary = it },
                        label = { Text(tertiaryLabelFor(step.actionType)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("step_editor_tertiary")
                    )
                }

                when (step.actionType) {
                    PilotActionType.SET_ALARM -> {
                        Text(
                            text = "Alarm Time (24h)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = alarmHour,
                                onValueChange = { alarmHour = it.filter(Char::isDigit).take(2) },
                                label = { Text("Hour (0-23)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("step_editor_alarm_hour")
                            )
                            OutlinedTextField(
                                value = alarmMinute,
                                onValueChange = { alarmMinute = it.filter(Char::isDigit).take(2) },
                                label = { Text("Min (0-59)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("step_editor_alarm_minute")
                            )
                        }
                    }
                    PilotActionType.SET_TIMER -> {
                        OutlinedTextField(
                            value = numericText,
                            onValueChange = { numericText = it.filter(Char::isDigit).take(5) },
                            label = { Text("Duration (seconds)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("step_editor_numeric")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(60 to "+1m", 300 to "+5m", 600 to "+10m").forEach { (delta, label) ->
                                OutlinedButton(
                                    onClick = {
                                        val cur = numericText.toIntOrNull() ?: 0
                                        numericText = (cur + delta).coerceAtMost(86400).toString()
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(label, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                    PilotActionType.CREATE_CALENDAR_EVENT -> {
                        OutlinedTextField(
                            value = numericText,
                            onValueChange = { numericText = it.filter(Char::isDigit).take(4) },
                            label = { Text("Duration (minutes)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("step_editor_numeric")
                        )
                    }
                    else -> Unit
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val computedNumeric = when (step.actionType) {
                        PilotActionType.SET_ALARM -> {
                            val h = (alarmHour.toIntOrNull() ?: 7).coerceIn(0, 23)
                            val m = (alarmMinute.toIntOrNull() ?: 0).coerceIn(0, 59)
                            h * 100 + m
                        }
                        PilotActionType.SET_TIMER, PilotActionType.CREATE_CALENDAR_EVENT -> {
                            numericText.toIntOrNull() ?: step.numericParam
                        }
                        else -> step.numericParam
                    }
                    onSave(title.trim(), primary, secondary, tertiary, computedNumeric)
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("step_editor_save")
            ) {
                Text("Save Step")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun SaveWorkflowDialog(
    plan: PilotPlan,
    onSave: (title: String, category: String, promptTemplate: String, reminderHour: Int, reminderMinute: Int) -> Unit,
    onRequestNotificationPermission: (() -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    val categories = listOf("Custom", "TextNow", "Routine", "Focus", "Comms")
    var title by remember(plan.id) { mutableStateOf(plan.planTitle.take(60)) }
    var selectedCategory by remember(plan.id) { mutableStateOf("Custom") }
    var promptTemplate by remember(plan.id) { mutableStateOf(plan.userPrompt) }
    var enableReminder by remember { mutableStateOf(false) }
    var reminderHour by remember { mutableIntStateOf(9) }
    var reminderMinute by remember { mutableIntStateOf(0) }
    var hourText by remember { mutableStateOf("09") }
    var minText by remember { mutableStateOf("00") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save Reusable Workflow") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Workflow Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_workflow_title")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    categories.take(3).forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    categories.drop(3).forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                OutlinedTextField(
                    value = promptTemplate,
                    onValueChange = { promptTemplate = it },
                    label = { Text("Prompt Template") },
                    supportingText = {
                        Text("Optional: use {variable} placeholders like {destination} or {minutes}")
                    },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_workflow_prompt")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Daily Reminder Notification",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Optional WorkManager alert to launch this workflow",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = enableReminder,
                        onCheckedChange = { enableReminder = it },
                        modifier = Modifier.testTag("save_workflow_reminder_switch")
                    )
                }

                if (enableReminder) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = hourText,
                            onValueChange = {
                                hourText = it.filter(Char::isDigit).take(2)
                                reminderHour = (hourText.toIntOrNull() ?: 9).coerceIn(0, 23)
                            },
                            label = { Text("Hour (0-23)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = minText,
                            onValueChange = {
                                minText = it.filter(Char::isDigit).take(2)
                                reminderMinute = (minText.toIntOrNull() ?: 0).coerceIn(0, 59)
                            },
                            label = { Text("Min (0-59)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val h = if (enableReminder) reminderHour else -1
                    val m = if (enableReminder) reminderMinute else -1
                    if (enableReminder) {
                        onRequestNotificationPermission {
                            onSave(title, selectedCategory, promptTemplate, h, m)
                        }
                    } else {
                        onSave(title, selectedCategory, promptTemplate, -1, -1)
                    }
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("confirm_save_workflow")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private fun primaryLabelFor(type: PilotActionType): String = when (type) {
    PilotActionType.SET_ALARM, PilotActionType.SET_TIMER -> "Label"
    PilotActionType.OPEN_MAP -> "Destination or Search"
    PilotActionType.WEB_SEARCH -> "Search Query"
    PilotActionType.OPEN_URL -> "URL"
    PilotActionType.DRAFT_EMAIL -> "Recipient Email"
    PilotActionType.DRAFT_SMS, PilotActionType.DIAL_NUMBER -> "Phone Number"
    PilotActionType.CREATE_CALENDAR_EVENT -> "Event Title"
    PilotActionType.OPEN_SETTINGS -> "Settings Screen (wifi, bluetooth, display)"
    PilotActionType.OPEN_CAMERA -> "Mode (photo / video)"
    PilotActionType.SHARE_TEXT -> "Text to Share (supports {{prev_output}})"
    PilotActionType.COPY_TO_CLIPBOARD -> "Text to Copy (supports {{prev_output}})"
    PilotActionType.LAUNCH_APP -> "App Name or Package"
    PilotActionType.ANSWER_ONLY -> "Briefing Summary"
}

private fun secondaryLabelFor(type: PilotActionType): String = when (type) {
    PilotActionType.DRAFT_EMAIL -> "Subject"
    PilotActionType.CREATE_CALENDAR_EVENT -> "Location"
    PilotActionType.SHARE_TEXT -> "Share Title"
    PilotActionType.COPY_TO_CLIPBOARD -> "Clipboard Label"
    else -> "Secondary Parameter"
}

private fun tertiaryLabelFor(type: PilotActionType): String = when (type) {
    PilotActionType.DRAFT_EMAIL -> "Email Body"
    PilotActionType.CREATE_CALENDAR_EVENT -> "Description"
    else -> "Extra Parameter"
}

@Composable
fun FirebaseConfigDialog(
    onSaveJson: (String) -> Result<Unit>,
    onSaveManual: (projectId: String, appId: String, apiKey: String) -> Result<Unit>,
    onDismiss: () -> Unit
) {
    var useJsonMode by remember { mutableStateOf(true) }
    var rawJson by remember { mutableStateOf("") }
    var projectId by remember { mutableStateOf("") }
    var appId by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configure Firebase for Gemini AI") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "If this APK was built without google-services.json, paste your app/google-services.json contents below or enter the Firebase project fields.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = useJsonMode,
                        onClick = {
                            useJsonMode = true
                            errorMsg = null
                        },
                        label = { Text("Paste JSON") },
                        modifier = Modifier.testTag("firebase_mode_json")
                    )
                    FilterChip(
                        selected = !useJsonMode,
                        onClick = {
                            useJsonMode = false
                            errorMsg = null
                        },
                        label = { Text("Manual Fields") },
                        modifier = Modifier.testTag("firebase_mode_manual")
                    )
                }

                if (useJsonMode) {
                    OutlinedTextField(
                        value = rawJson,
                        onValueChange = {
                            rawJson = it
                            errorMsg = null
                        },
                        label = { Text("app/google-services.json") },
                        placeholder = { Text("{\"project_info\": { ... }, \"client\": [ ... ]}") },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("firebase_json_input")
                    )
                } else {
                    OutlinedTextField(
                        value = projectId,
                        onValueChange = {
                            projectId = it
                            errorMsg = null
                        },
                        label = { Text("Project ID") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("firebase_project_id_input")
                    )
                    OutlinedTextField(
                        value = appId,
                        onValueChange = {
                            appId = it
                            errorMsg = null
                        },
                        label = { Text("Mobile SDK App ID") },
                        placeholder = { Text("1:123456:android:abcdef") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("firebase_app_id_input")
                    )
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = {
                            apiKey = it
                            errorMsg = null
                        },
                        label = { Text("Firebase Android API Key") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("firebase_api_key_input")
                    )
                }

                if (!errorMsg.isNullOrBlank()) {
                    Text(
                        text = errorMsg.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val result = if (useJsonMode) {
                        onSaveJson(rawJson)
                    } else {
                        onSaveManual(projectId, appId, apiKey)
                    }
                    result.onSuccess {
                        onDismiss()
                    }.onFailure { err ->
                        errorMsg = err.localizedMessage ?: "Invalid Firebase configuration."
                    }
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("save_firebase_config_button")
            ) {
                Text("Initialize & Retry")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun AppCheckDebugTokenDialog(
    currentToken: String?,
    projectId: String?,
    onCopyCurrentToken: (String) -> Unit,
    onOpenFirebaseConsole: (String?) -> Unit,
    onSaveToken: (String) -> Result<Unit>,
    onDismiss: () -> Unit
) {
    var tokenInput by remember(currentToken) { mutableStateOf(currentToken.orEmpty()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("App Check Debug Token") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "1. Tap Copy Device Token below.\n2. Open Firebase Console -> App Check -> Apps -> Pocket Pilot -> Manage debug tokens -> Add debug token, and paste it.\n3. Or paste a token generated in Firebase Console below.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!currentToken.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Current Device Token",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = currentToken,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { onCopyCurrentToken(currentToken) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("copy_appcheck_token_button")
                                ) {
                                    Text("Copy Token", style = MaterialTheme.typography.labelMedium)
                                }
                                OutlinedButton(
                                    onClick = { onOpenFirebaseConsole(projectId) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("open_firebase_appcheck_console_button")
                                ) {
                                    Text("Firebase Console", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = tokenInput,
                    onValueChange = {
                        tokenInput = it
                        errorMsg = null
                    },
                    label = { Text("Active Debug Token UUID") },
                    placeholder = { Text("xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("appcheck_token_input")
                )

                if (!errorMsg.isNullOrBlank()) {
                    Text(
                        text = errorMsg.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSaveToken(tokenInput)
                        .onSuccess { onDismiss() }
                        .onFailure { err ->
                            errorMsg = err.localizedMessage ?: "Invalid debug token."
                        }
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("save_appcheck_token_button")
            ) {
                Text("Save & Retry")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Close")
            }
        }
    )
}

