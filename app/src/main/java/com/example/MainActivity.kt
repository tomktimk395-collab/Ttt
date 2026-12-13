package com.example

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.surfaces.EXTRA_START_VOICE
import com.example.surfaces.EXTRA_WORKFLOW_PROMPT
import com.example.ui.PocketPilotScreen
import com.example.ui.theme.PocketPilotTheme
import com.example.viewmodel.PocketPilotViewModel

class MainActivity : ComponentActivity() {

    private var pendingWorkflowPrompt by mutableStateOf<String?>(null)
    private var pendingVoiceLaunch by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI or ViewModel operations.
        configureAppCheck(this, intent)

        applyLaunchIntent(intent)

        enableEdgeToEdge()
        setContent {
            val viewModel: PocketPilotViewModel = viewModel()
            val isDarkTheme by viewModel.isDarkTheme.collectAsStateWithLifecycle()

            LaunchedEffect(isDarkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDarkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (isDarkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                )
            }

            PocketPilotTheme(darkTheme = isDarkTheme) {
                PocketPilotScreen(
                    viewModel = viewModel,
                    pendingWorkflowPrompt = pendingWorkflowPrompt,
                    pendingVoiceLaunch = pendingVoiceLaunch,
                    onConsumePendingLaunch = {
                        pendingWorkflowPrompt = null
                        pendingVoiceLaunch = false
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyLaunchIntent(intent)
    }

    private fun applyLaunchIntent(launchIntent: Intent?) {
        if (launchIntent == null) return
        if (launchIntent.action == Intent.ACTION_SEND && launchIntent.type == "text/plain") {
            val sharedText = launchIntent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
            val subject = launchIntent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
            if (sharedText.isNotEmpty()) {
                val prefix = if (subject.isNotEmpty()) "Subject: $subject\n" else ""
                pendingWorkflowPrompt =
                    "Analyze this shared content, summarize key details, and turn any address, date, link, or contact into Android actions:\n$prefix$sharedText"
            }
            return
        }
        val extraPrompt = launchIntent.getStringExtra(EXTRA_WORKFLOW_PROMPT)?.trim()
        if (!extraPrompt.isNullOrEmpty()) {
            pendingWorkflowPrompt = extraPrompt
        }
        if (launchIntent.getBooleanExtra(EXTRA_START_VOICE, false)) {
            pendingVoiceLaunch = true
        }
    }
}
