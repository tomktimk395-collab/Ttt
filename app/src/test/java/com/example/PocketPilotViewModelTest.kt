package com.example

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.ai.getAppCheckDebugToken
import com.example.ai.parseGoogleServicesJson
import com.example.ai.saveAppCheckDebugToken
import com.example.data.MissionHistoryEntity
import com.example.data.SavedWorkflowEntity
import com.example.model.PilotActionStep
import com.example.model.PilotActionType
import com.example.model.PilotStepSerializer
import com.example.model.PilotUiState
import com.example.model.PlannerSource
import com.example.model.StepExecutionStatus
import com.example.model.TextNowActivityType
import com.example.viewmodel.PocketPilotViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PocketPilotViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        val app = ApplicationProvider.getApplicationContext<Application>()
        if (FirebaseApp.getApps(app).isEmpty()) {
            if (FirebaseApp.initializeApp(app) == null) {
                FirebaseApp.initializeApp(
                    app,
                    FirebaseOptions.Builder()
                        .setApplicationId("1:100000000000:android:0000000000000000")
                        .setApiKey("AIzaSyDummyKeyForRobolectricTestsOnly")
                        .setProjectId("pocket-pilot-ci-test")
                        .build()
                )
            }
        }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `offline fallback, inline editing, skip, and reorder mutate active plan`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = PocketPilotViewModel(app)

        vm.runOfflineFallback("Set a 7:15 AM alarm and start a 10 minute timer")
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val initial = (vm.uiState.value as PilotUiState.Success).plan
        assertEquals(PlannerSource.OFFLINE_FALLBACK, initial.source)
        assertTrue(initial.steps.size >= 2)

        val firstId = initial.steps[0].id
        vm.updateStepParams(firstId, "Custom Alarm", "Standup", "", "", 645)
        vm.toggleStepEnabled(firstId)
        vm.moveStep(firstId, 1)

        val updated = (vm.uiState.value as PilotUiState.Success).plan
        val moved = updated.steps[1]
        assertEquals(firstId, moved.id)
        assertEquals("Custom Alarm", moved.title)
        assertEquals(645, moved.numericParam)
        assertEquals(false, moved.isEnabled)
        assertEquals(StepExecutionStatus.SKIPPED, moved.status)
    }

    @Test
    fun `guided run all pauses for external steps and advances on resume`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = PocketPilotViewModel(app)

        val steps = listOf(
            PilotActionStep(
                id = "s1",
                actionType = PilotActionType.ANSWER_ONLY,
                title = "Briefing",
                detail = "Checklist ready",
                primaryParam = "Step 1 complete"
            ),
            PilotActionStep(
                id = "s2",
                actionType = PilotActionType.SET_ALARM,
                title = "Alarm",
                detail = "7:00",
                numericParam = 700
            ),
            PilotActionStep(
                id = "s3",
                actionType = PilotActionType.SET_TIMER,
                title = "Timer",
                detail = "5m",
                numericParam = 300
            )
        )
        val cached = MissionHistoryEntity(
            id = "m_queue",
            prompt = "Test queue",
            planTitle = "Queue Plan",
            summary = "Cached",
            safetyNote = "",
            sourceLabel = "Gemini",
            stepCount = steps.size,
            stepsJson = PilotStepSerializer.stepsToJson(steps),
            latencyMs = 200L,
            timestampMillis = 1000L
        )

        vm.replayCachedMission(cached)
        val replayed = (vm.uiState.value as PilotUiState.Success).plan
        assertEquals(PlannerSource.CACHED_REPLAY, replayed.source)
        assertEquals(0L, replayed.latencyMs)

        vm.startGuidedRunAll()
        val afterStart = vm.guidedQueue.value
        assertNotNull(afterStart)
        assertEquals(1, afterStart?.currentStepIndex)
        assertEquals(true, afterStart?.launchedExternalIntent)

        // Simulate returning to Pocket Pilot from the Clock activity
        vm.onAppResumed()
        val onResume = vm.guidedQueue.value
        assertNotNull(onResume)
        assertEquals(2, onResume?.currentStepIndex)
        assertEquals(true, onResume?.waitingForResume)

        vm.stopGuidedQueue()
        assertNull(vm.guidedQueue.value)
    }

    @Test
    fun `saved workflow variable substitution and manual point logging succeed`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = PocketPilotViewModel(app)

        val templateSteps = listOf(
            PilotActionStep(
                id = "w1",
                actionType = PilotActionType.OPEN_MAP,
                title = "Go to {place}",
                detail = "Navigate to {place}",
                primaryParam = "{place}",
                secondaryParam = "navigate"
            )
        )
        val wf = SavedWorkflowEntity(
            id = "wf_var",
            title = "Coffee Run",
            category = "Maps",
            iconName = "OPEN_MAP",
            promptTemplate = "Navigate to {place}",
            stepsJson = PilotStepSerializer.stepsToJson(templateSteps),
            variablesCsv = "place",
            createdAtMillis = 1000L
        )

        vm.runSavedWorkflow(wf, mapOf("place" to "Blue Bottle"), replanWithGemini = false)
        val plan = (vm.uiState.value as PilotUiState.Success).plan
        assertEquals("Blue Bottle", plan.steps.first().primaryParam)

        vm.logTextNowPoints(TextNowActivityType.CHECK_IN, 25, "Daily check")
        vm.updateWeeklyPointGoal(750)
        assertEquals(750, vm.weeklyPointGoal.value)
    }

    @Test
    fun `parseGoogleServicesJson selects matching package entry and rejects invalid payload`() {
        val sampleJson = """
            {
              "project_info": {
                "project_number": "999888",
                "project_id": "sample-pilot-proj",
                "storage_bucket": "sample-pilot-proj.appspot.com"
              },
              "client": [
                {
                  "client_info": {
                    "mobilesdk_app_id": "1:999888:android:111111",
                    "android_client_info": { "package_name": "com.other.app" }
                  },
                  "api_key": [{ "current_key": "other-test-val" }]
                },
                {
                  "client_info": {
                    "mobilesdk_app_id": "1:999888:android:222222",
                    "android_client_info": { "package_name": "com.aistudio.pocketpilot.k7m3vx" }
                  },
                  "api_key": [{ "current_key": "target-test-val" }]
                }
              ]
            }
        """.trimIndent()

        val parsed = parseGoogleServicesJson(sampleJson, "com.aistudio.pocketpilot.k7m3vx").getOrThrow()
        assertEquals("sample-pilot-proj", parsed.projectId)
        assertEquals("1:999888:android:222222", parsed.applicationId)
        assertEquals("target-test-val", parsed.apiKey)
        assertEquals("999888", parsed.gcmSenderId)

        assertTrue(parseGoogleServicesJson("{broken", "com.aistudio.pocketpilot.k7m3vx").isFailure)
    }

    @Test
    fun `saveAppCheckDebugToken persists secret and parseGoogleServicesJson extracts web client id`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val customToken = "11111111-2222-3333-4444-555555555555"
        val saveRes = saveAppCheckDebugToken(app, customToken)
        assertTrue(saveRes.isSuccess)
        assertEquals(customToken, getAppCheckDebugToken(app))
        assertTrue(saveAppCheckDebugToken(app, "bad").isFailure)

        val withOauth = """
            {
              "project_info": { "project_number": "999888", "project_id": "sample-pilot-proj" },
              "client": [
                {
                  "client_info": {
                    "mobilesdk_app_id": "1:999888:android:222222",
                    "android_client_info": { "package_name": "com.aistudio.pocketpilot.k7m3vx" }
                  },
                  "oauth_client": [
                    { "client_id": "999888-webclient.apps.googleusercontent.com", "client_type": 3 }
                  ],
                  "api_key": [{ "current_key": "target-test-val" }]
                }
              ]
            }
        """.trimIndent()
        val parsed = parseGoogleServicesJson(withOauth, "com.aistudio.pocketpilot.k7m3vx").getOrThrow()
        assertEquals("999888-webclient.apps.googleusercontent.com", parsed.defaultWebClientId)
    }
}
