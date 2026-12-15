package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.data.SavedWorkflowEntity
import com.example.data.launchInteractiveGoogleSignIn
import com.example.data.signOutGoogleAccount
import com.example.model.TelemetrySnapshot
import com.example.ui.theme.LocalPilotExtraColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudSyncBottomSheet(
    signedInEmail: String?,
    syncMessage: String?,
    onAuthChanged: () -> Unit,
    onSyncNow: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val extraColors = LocalPilotExtraColors.current
    var authError by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (signedInEmail != null) Icons.Filled.CloudDone else Icons.Filled.CloudOff,
                    contentDescription = null,
                    tint = if (signedInEmail != null) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Optional Cloud Sync",
                    style = MaterialTheme.typography.titleLarge
                )
            }

            Text(
                text = "Sign in with Google to back up your Saved Workflows, Mission History, and TextNow Point Logs across devices via Firebase Firestore.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = extraColors.elevatedCard,
                border = BorderStroke(1.dp, extraColors.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = if (signedInEmail != null) "Connected Account" else "Local-Only Mode",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = signedInEmail ?: "Not signed in. All data remains safely saved in local Room storage.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            if (!authError.isNullOrBlank()) {
                Text(
                    text = authError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (!syncMessage.isNullOrBlank()) {
                Text(
                    text = syncMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            if (signedInEmail == null) {
                Button(
                    onClick = {
                        authError = null
                        launchInteractiveGoogleSignIn(
                            context = context,
                            credentialManager = credentialManager,
                            scope = scope,
                            onSuccess = {
                                onAuthChanged()
                            },
                            onCancelled = {
                                authError = "Google Sign-In was cancelled."
                            },
                            onError = { err ->
                                authError = err
                            }
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("google_signin_button")
                ) {
                    Text("Sign in with Google")
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = onSyncNow,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("cloud_sync_now_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Sync,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sync Now")
                    }
                    OutlinedButton(
                        onClick = {
                            signOutGoogleAccount(
                                credentialManager = credentialManager,
                                scope = scope,
                                onComplete = { onAuthChanged() }
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("google_signout_button")
                    ) {
                        Text("Sign Out")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsBottomSheet(
    telemetry: TelemetrySnapshot,
    onOpenFirebaseConfig: () -> Unit = {},
    onOpenAppCheckConfig: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val extraColors = LocalPilotExtraColors.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Speed,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Execution Diagnostics & Telemetry",
                    style = MaterialTheme.typography.titleLarge
                )
            }

            TelemetryRow("Active Gemini Model", telemetry.activeModel, extraColors)
            TelemetryRow("Last Planner Source", telemetry.lastSource, extraColors)
            TelemetryRow("Time to First Token (TTFT)", "${telemetry.lastTtftMs} ms", extraColors)
            TelemetryRow("Total Planning Latency", "${telemetry.lastTotalLatencyMs} ms", extraColors)
            TelemetryRow(
                "Firebase Config",
                if (telemetry.firebaseInitialized) "Initialized" else "Missing google-services.json",
                extraColors
            )
            TelemetryRow(
                "App Check Status",
                if (telemetry.appCheckConfigured) "Active (Play Integrity / Debug)" else "Inactive (No FirebaseApp)",
                extraColors
            )
            if (!telemetry.appCheckDebugToken.isNullOrBlank()) {
                TelemetryRow(
                    "App Check Debug Token",
                    "${telemetry.appCheckDebugToken.take(8)}…${telemetry.appCheckDebugToken.takeLast(4)}",
                    extraColors
                )
            }
            TelemetryRow(
                "Network Connectivity",
                if (telemetry.isOnline) "Online (Gemini Priority)" else "Offline",
                extraColors
            )
            TelemetryRow(
                "Curated App Registry Installed",
                "${telemetry.installedCuratedAppsCount} / 10 target apps",
                extraColors
            )

            if (!telemetry.firebaseInitialized) {
                Button(
                    onClick = onOpenFirebaseConfig,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("diagnostics_configure_firebase_button")
                ) {
                    Text("Configure Firebase (Paste google-services.json)")
                }
            } else if (!telemetry.appCheckDebugToken.isNullOrBlank()) {
                OutlinedButton(
                    onClick = onOpenAppCheckConfig,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("diagnostics_manage_appcheck_button")
                ) {
                    Text("Manage App Check Debug Token")
                }
            }

            if (!telemetry.lastError.isNullOrBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Last Error: ${telemetry.lastError}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TelemetryRow(
    label: String,
    value: String,
    extraColors: com.example.ui.theme.PilotExtraColors
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = extraColors.elevatedCard,
        border = BorderStroke(1.dp, extraColors.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun WeeklyGoalDialog(
    currentGoal: Int,
    onSave: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var goalText by remember(currentGoal) { mutableStateOf(currentGoal.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Weekly TextNow Point Goal") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Set your weekly manual tracking target (50 to 10,000 points).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = goalText,
                    onValueChange = { goalText = it.filter(Char::isDigit).take(5) },
                    label = { Text("Weekly Goal (pts)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("weekly_goal_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsed = goalText.toIntOrNull() ?: currentGoal
                    onSave(parsed)
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("weekly_goal_save")
            ) {
                Text("Save Goal")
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
fun VariableFillDialog(
    workflow: SavedWorkflowEntity,
    variables: List<String>,
    replanWithGemini: Boolean,
    onRun: (Map<String, String>) -> Unit,
    onDismiss: () -> Unit
) {
    val values = remember(workflow.id) {
        mutableStateMapOf<String, String>().apply {
            variables.forEach { put(it, "") }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Fill Workflow Parameters") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = workflow.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                variables.forEach { variable ->
                    OutlinedTextField(
                        value = values[variable].orEmpty(),
                        onValueChange = { values[variable] = it },
                        label = { Text(variable) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("var_input_$variable")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onRun(values.toMap()) },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("var_dialog_run")
            ) {
                Text(if (replanWithGemini) "Plan with Gemini" else "Load Steps")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
