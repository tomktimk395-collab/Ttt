package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.actions.DeviceActionExecutor
import com.example.ai.GeminiPlanResult
import com.example.ai.ResearchAttemptRecord
import com.example.ai.ResearchCitation
import com.example.ai.ResearchPhase
import com.example.ai.TaskResearchBackend
import com.example.ai.TaskResearchEngine
import com.example.ai.WebResearchFindings
import com.example.model.PilotActionStep
import com.example.model.PilotActionType
import com.example.model.PilotPlan
import com.example.model.PlannerSource
import com.example.model.StepExecutionStatus
import com.example.viewmodel.PocketPilotViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TaskResearchEngineTest {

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
    fun `research loop detects failure, conducts remediation research, rewrites workflow, and succeeds`() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        var remediationCalledWith: String? = null

        val fakeBackend = object : TaskResearchBackend {
            override suspend fun conductInitialResearch(
                taskPrompt: String,
                onStreamProgress: (chars: Int) -> Unit
            ): WebResearchFindings {
                onStreamProgress(42)
                return WebResearchFindings(
                    summaryText = "Initial search suggests launching Notion app.",
                    searchQueries = listOf("notion android automation"),
                    citations = listOf(ResearchCitation("Notion Docs", "https://www.notion.so", "notion.so"))
                )
            }

            override suspend fun conductRemediationResearch(
                taskPrompt: String,
                failedPlan: PilotPlan,
                failureReason: String,
                priorAttempts: List<ResearchAttemptRecord>,
                onStreamProgress: (chars: Int) -> Unit
            ): WebResearchFindings {
                remediationCalledWith = failureReason
                onStreamProgress(64)
                return WebResearchFindings(
                    summaryText = "Notion app is missing; fallback to Notion web app URL and clipboard template.",
                    searchQueries = listOf("notion web app fallback android"),
                    citations = listOf(ResearchCitation("Notion Web", "https://www.notion.so/login", "notion.so"))
                )
            }

            override suspend fun synthesizeWorkflow(
                taskPrompt: String,
                researchFindings: WebResearchFindings,
                priorFailureContext: String?,
                attemptNumber: Int,
                onStreamProgress: (chars: Int, modelLabel: String) -> Unit
            ): GeminiPlanResult {
                onStreamProgress(128, "Gemini 4 Hydrogen")
                val plan = if (attemptNumber == 1) {
                    // Attempt 1 uses an uninstalled package so diagnostic verification catches the failure
                    PilotPlan(
                        id = "plan_1",
                        userPrompt = taskPrompt,
                        planTitle = "Notion Native Plan",
                        summary = "Launch uninstalled Notion app",
                        safetyNote = "",
                        source = PlannerSource.GEMINI_PRIMARY,
                        latencyMs = 100L,
                        steps = listOf(
                            PilotActionStep(
                                id = "s1",
                                actionType = PilotActionType.LAUNCH_APP,
                                title = "Launch Notion",
                                detail = "Open notion.id",
                                primaryParam = "notion.id",
                                secondaryParam = "Notion"
                            )
                        )
                    )
                } else {
                    // Attempt 2 rewrites to working clipboard + briefing steps
                    PilotPlan(
                        id = "plan_2",
                        userPrompt = taskPrompt,
                        planTitle = "Notion Web Fallback",
                        summary = "Uses researched web link & template",
                        safetyNote = "",
                        source = PlannerSource.GEMINI_PRIMARY,
                        latencyMs = 120L,
                        steps = listOf(
                            PilotActionStep(
                                id = "s2",
                                actionType = PilotActionType.COPY_TO_CLIPBOARD,
                                title = "Copy Daily Template",
                                detail = "Copies daily notes template",
                                primaryParam = "## Daily Notes\n- Top 3 Priorities"
                            ),
                            PilotActionStep(
                                id = "s3",
                                actionType = PilotActionType.ANSWER_ONLY,
                                title = "Open Web Link",
                                detail = "Verified Notion Web URL",
                                primaryParam = "https://www.notion.so/login"
                            )
                        )
                    )
                }
                return GeminiPlanResult(plan = plan, rawJson = "{}")
            }
        }

        val engine = TaskResearchEngine(app, fakeBackend, DeviceActionExecutor(app))
        val observedPhases = mutableListOf<ResearchPhase>()

        val result = engine.runResearchUntilSuccess(
            taskPrompt = "Set up daily Notion workflow",
            maxAttempts = 3
        ) { state ->
            observedPhases += state.phase
        }

        assertEquals(ResearchPhase.SUCCEEDED, result.phase)
        assertFalse(result.isRunning)
        assertEquals(2, result.attempts.size)
        assertFalse(result.attempts[0].succeeded)
        assertTrue(result.attempts[0].failureReason.orEmpty().contains("not installed", ignoreCase = true))
        assertNotNull(remediationCalledWith)
        assertTrue(result.attempts[1].succeeded)
        assertEquals(StepExecutionStatus.EXECUTED, result.attempts[1].plan.steps[0].status)
        assertEquals(2, result.citations.size)
        assertTrue(ResearchPhase.RE_RESEARCHING in observedPhases)
        assertTrue(ResearchPhase.REWRITING in observedPhases)
    }

    @Test
    fun `research loop stops at maxAttempts with FAILED phase when steps remain invalid`() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val brokenBackend = object : TaskResearchBackend {
            override suspend fun conductInitialResearch(taskPrompt: String, onStreamProgress: (Int) -> Unit) =
                WebResearchFindings("Initial", listOf("q1"), emptyList())

            override suspend fun conductRemediationResearch(
                taskPrompt: String,
                failedPlan: PilotPlan,
                failureReason: String,
                priorAttempts: List<ResearchAttemptRecord>,
                onStreamProgress: (Int) -> Unit
            ) = WebResearchFindings("Retry", listOf("q2"), emptyList())

            override suspend fun synthesizeWorkflow(
                taskPrompt: String,
                researchFindings: WebResearchFindings,
                priorFailureContext: String?,
                attemptNumber: Int,
                onStreamProgress: (Int, String) -> Unit
            ) = GeminiPlanResult(
                plan = PilotPlan(
                    id = "bad_$attemptNumber",
                    userPrompt = taskPrompt,
                    planTitle = "Broken URL Plan",
                    summary = "Invalid URL",
                    safetyNote = "",
                    source = PlannerSource.GEMINI_PRIMARY,
                    latencyMs = 50L,
                    steps = listOf(
                        PilotActionStep(
                            id = "bad_step",
                            actionType = PilotActionType.OPEN_URL,
                            title = "Open Missing URL",
                            detail = "Blank URL",
                            primaryParam = ""
                        )
                    )
                ),
                rawJson = "{}"
            )
        }

        val engine = TaskResearchEngine(app, brokenBackend, DeviceActionExecutor(app))
        val result = engine.runResearchUntilSuccess(taskPrompt = "Open portal", maxAttempts = 2) {}

        assertEquals(ResearchPhase.FAILED, result.phase)
        assertEquals(2, result.attempts.size)
        assertTrue(result.attempts.all { !it.succeeded })
    }

    @Test
    fun `viewmodel updates and clears research input cleanly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = PocketPilotViewModel(app)

        vm.updateResearchTaskInput("Research Android wireless debugging setup")
        assertEquals("Research Android wireless debugging setup", vm.researchState.value.taskPrompt)

        vm.clearResearchState()
        assertEquals("", vm.researchState.value.taskPrompt)
        assertEquals(ResearchPhase.IDLE, vm.researchState.value.phase)
    }
}
