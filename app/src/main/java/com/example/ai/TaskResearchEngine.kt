package com.example.ai

import android.content.Context
import android.util.Log
import com.example.actions.DeviceActionExecutor
import com.example.model.CuratedAppRegistry
import com.example.model.PilotActionStep
import com.example.model.PilotActionType
import com.example.model.PilotPlan
import com.example.model.StepExecutionStatus
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val RESEARCH_TAG = "TaskResearchEngine"
private const val RESEARCH_PRIMARY_MODEL = "gemini-4-hydrogen"
private const val RESEARCH_FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val RESEARCH_PRIMARY_TIMEOUT_MS = 25_000L
private const val RESEARCH_FALLBACK_TIMEOUT_MS = 35_000L

private val RESEARCH_TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val RESEARCH_NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val RESEARCH_TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

data class ResearchCitation(
    val title: String,
    val uri: String,
    val domain: String
)

enum class ResearchPhase(val label: String) {
    IDLE("Ready"),
    RESEARCHING("Web Researching"),
    PLANNING("Building Workflow"),
    ATTEMPTING("Attempting Workflow"),
    RE_RESEARCHING("Researching Failure Fix"),
    REWRITING("Rewriting Workflow"),
    SUCCEEDED("Workflow Succeeded"),
    FAILED("Needs Attention")
}

data class ResearchAttemptRecord(
    val attemptNumber: Int,
    val researchNotes: String,
    val searchQueries: List<String>,
    val citations: List<ResearchCitation>,
    val plan: PilotPlan,
    val succeeded: Boolean,
    val failureReason: String? = null
)

data class AttemptExecutionReport(
    val succeeded: Boolean,
    val updatedPlan: PilotPlan,
    val failureReason: String? = null
)

data class TaskResearchState(
    val taskPrompt: String = "",
    val isRunning: Boolean = false,
    val phase: ResearchPhase = ResearchPhase.IDLE,
    val currentAttempt: Int = 0,
    val maxAttempts: Int = 3,
    val statusDetail: String = "",
    val latestResearchSummary: String = "",
    val searchQueries: List<String> = emptyList(),
    val citations: List<ResearchCitation> = emptyList(),
    val activePlan: PilotPlan? = null,
    val attempts: List<ResearchAttemptRecord> = emptyList(),
    val errorMessage: String? = null
)

data class WebResearchFindings(
    val summaryText: String,
    val searchQueries: List<String>,
    val citations: List<ResearchCitation>
)

interface TaskResearchBackend {
    suspend fun conductInitialResearch(
        taskPrompt: String,
        onStreamProgress: (chars: Int) -> Unit
    ): WebResearchFindings

    suspend fun conductRemediationResearch(
        taskPrompt: String,
        failedPlan: PilotPlan,
        failureReason: String,
        priorAttempts: List<ResearchAttemptRecord>,
        onStreamProgress: (chars: Int) -> Unit
    ): WebResearchFindings

    suspend fun synthesizeWorkflow(
        taskPrompt: String,
        researchFindings: WebResearchFindings,
        priorFailureContext: String?,
        attemptNumber: Int,
        onStreamProgress: (chars: Int, modelLabel: String) -> Unit
    ): GeminiPlanResult
}

class FirebaseTaskResearchBackend(
    private val geminiRepository: GeminiPilotRepository
) : TaskResearchBackend {

    private val researchInstruction = content {
        text(
            """
            You are an expert Android & Web Task Researcher for Pocket Pilot.
            Use Google Search grounding to research up-to-date, accurate methods, official URLs, Android intents, app package IDs, settings paths, or step-by-step workarounds for advanced user tasks.
            Always focus on concrete, executable Android steps (URLs that actually exist, Android Settings screens, Calendar/Clock/Maps/Browser actions, or verified web alternatives when native apps aren't installed).
            Provide concise, practical bullet points with exact URLs, settings names, or action instructions discovered via web search.
            """.trimIndent()
        )
    }

    private fun createSearchModel(modelName: String, level: ThinkingLevel): GenerativeModel {
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            tools = listOf(Tool.googleSearch()),
            systemInstruction = researchInstruction
        )
    }

    private val primarySearchModel by lazy {
        createSearchModel(RESEARCH_PRIMARY_MODEL, ThinkingLevel.LOW)
    }

    private val fallbackSearchModel by lazy {
        createSearchModel(RESEARCH_FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

    override suspend fun conductInitialResearch(
        taskPrompt: String,
        onStreamProgress: (chars: Int) -> Unit
    ): WebResearchFindings {
        val prompt = """
            Research the best, currently working way on Android to accomplish this advanced task:
            "$taskPrompt"

            Find:
            1. Exact steps, official documentation links, or reliable web tools/URLs if a dedicated app isn't installed.
            2. Relevant Android Settings panes, system intents, or workflow tools needed.
            3. Common pitfalls and how to avoid them.
        """.trimIndent()
        return runGroundedSearch(prompt, onStreamProgress)
    }

    override suspend fun conductRemediationResearch(
        taskPrompt: String,
        failedPlan: PilotPlan,
        failureReason: String,
        priorAttempts: List<ResearchAttemptRecord>,
        onStreamProgress: (chars: Int) -> Unit
    ): WebResearchFindings {
        val triedSummary = priorAttempts.joinToString("\n") { rec ->
            "Attempt ${rec.attemptNumber}: ${rec.plan.steps.joinToString { "${it.actionType.name}(${it.primaryParam})" }} -> Failed: ${rec.failureReason}"
        }
        val prompt = """
            A previous Android workflow attempt for this task FAILED:
            Task: "$taskPrompt"
            Latest Failure Reason: "$failureReason"

            Prior attempts that failed:
            $triedSummary

            Use web search to research WHY this failed and find a WORKING alternative approach on Android:
            - If an app package wasn't installed or an intent wasn't handled, find the official web app URL (OPEN_URL) or an alternate Android capability.
            - If a URL or method failed, find a verified current URL or alternative workflow.
            - If a parameter was missing or invalid, specify the exact valid parameter or manual briefing step needed.
        """.trimIndent()
        return runGroundedSearch(prompt, onStreamProgress)
    }

    override suspend fun synthesizeWorkflow(
        taskPrompt: String,
        researchFindings: WebResearchFindings,
        priorFailureContext: String?,
        attemptNumber: Int,
        onStreamProgress: (chars: Int, modelLabel: String) -> Unit
    ): GeminiPlanResult {
        val failureSection = if (!priorFailureContext.isNullOrBlank()) {
            """
            IMPORTANT — PREVIOUS ATTEMPT FAILED:
            $priorFailureContext
            Rewrite the workflow using the new research findings below so it does NOT repeat the failed action/package/broken parameter. Prefer verified OPEN_URL web fallbacks, valid Android Settings intents, or clear COPY_TO_CLIPBOARD / ANSWER_ONLY steps if native apps are missing.
            """.trimIndent()
        } else {
            ""
        }

        val citationsText = if (researchFindings.citations.isNotEmpty()) {
            "\nVerified Web Sources:\n" + researchFindings.citations.take(6).joinToString("\n") {
                "- ${it.title}: ${it.uri}"
            }
        } else {
            ""
        }

        val synthesisPrompt = """
            Build an executable Android workflow (Attempt #$attemptNumber) for this advanced task:
            "$taskPrompt"

            $failureSection

            Live Web Research Findings:
            ${researchFindings.summaryText}
            $citationsText

            Requirements:
            - Output concrete, ready-to-run Pocket Pilot steps grounded in the research above.
            - Every OPEN_URL step must include a full https:// URL found in research or well-known official URLs.
            - Avoid leaving required primaryParam blank unless truly unknown; prefer working URLs/searches/settings/briefings so the workflow succeeds on Android.
        """.trimIndent()

        return geminiRepository.planCommand(synthesisPrompt, onStreamProgress)
    }

    private suspend fun runGroundedSearch(
        prompt: String,
        onStreamProgress: (chars: Int) -> Unit
    ): WebResearchFindings {
        return try {
            withTimeout(RESEARCH_PRIMARY_TIMEOUT_MS) {
                streamGroundedModel(primarySearchModel, prompt, onStreamProgress)
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(RESEARCH_TAG, "Primary research model timed out; failing over", e)
            withTimeout(RESEARCH_FALLBACK_TIMEOUT_MS) {
                streamGroundedModel(fallbackSearchModel, prompt, onStreamProgress)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(RESEARCH_TAG, "Primary research hit transient failure; failing over", e)
            withTimeout(RESEARCH_FALLBACK_TIMEOUT_MS) {
                streamGroundedModel(fallbackSearchModel, prompt, onStreamProgress)
            }
        }
    }

    private suspend fun streamGroundedModel(
        model: GenerativeModel,
        prompt: String,
        onStreamProgress: (chars: Int) -> Unit
    ): WebResearchFindings {
        val textBuffer = StringBuilder()
        val queries = linkedSetOf<String>()
        val citations = linkedMapOf<String, ResearchCitation>()

        model.generateContentStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                textBuffer.append(delta)
                onStreamProgress(textBuffer.length)
            }
            chunk.candidates.forEach { candidate ->
                val meta = candidate.groundingMetadata
                meta?.webSearchQueries?.forEach { q ->
                    if (q.isNotBlank()) queries += q.trim()
                }
                meta?.groundingChunks?.forEach { gChunk ->
                    val web = gChunk.web
                    val uri = web?.uri.orEmpty().trim()
                    if (uri.isNotBlank() && uri !in citations) {
                        citations[uri] = ResearchCitation(
                            title = web?.title.orEmpty().ifBlank { web?.domain.orEmpty().ifBlank { "Web Source" } },
                            uri = uri,
                            domain = web?.domain.orEmpty()
                        )
                    }
                }
            }
        }

        val summary = textBuffer.toString().trim()
        if (summary.isBlank()) {
            throw IllegalStateException("Web research returned empty findings.")
        }

        return WebResearchFindings(
            summaryText = summary,
            searchQueries = queries.toList(),
            citations = citations.values.toList()
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || RESEARCH_NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return RESEARCH_TRANSIENT_HTTP_REGEX.containsMatchIn(msg) ||
                RESEARCH_TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }
}

class TaskResearchEngine(
    private val context: Context,
    private val backend: TaskResearchBackend,
    private val actionExecutor: DeviceActionExecutor
) {

    suspend fun runResearchUntilSuccess(
        taskPrompt: String,
        maxAttempts: Int = 3,
        initialFailureFeedback: String? = null,
        existingAttempts: List<ResearchAttemptRecord> = emptyList(),
        onStateUpdate: (TaskResearchState) -> Unit
    ): TaskResearchState {
        val cleanTask = taskPrompt.trim()
        val safeMax = maxAttempts.coerceIn(1, 5)
        val attemptHistory = existingAttempts.toMutableList()
        val allQueries = linkedSetOf<String>().apply {
            existingAttempts.forEach { addAll(it.searchQueries) }
        }
        val allCitations = linkedMapOf<String, ResearchCitation>().apply {
            existingAttempts.forEach { rec -> rec.citations.forEach { put(it.uri, it) } }
        }

        var lastFindings: WebResearchFindings? = null
        var lastFailedPlan: PilotPlan? = existingAttempts.lastOrNull()?.plan
        var lastFailureReason: String? = initialFailureFeedback?.trim()?.ifBlank { null }

        val startAttemptNum = existingAttempts.size + 1
        val endAttemptNum = existingAttempts.size + safeMax

        for (attemptNum in startAttemptNum..endAttemptNum) {
            currentCoroutineContext().ensureActive()

            val prevPlan = lastFailedPlan
            val prevReason = lastFailureReason?.takeIf { it.isNotBlank() }
            val isRemediation = prevPlan != null && prevReason != null
            onStateUpdate(
                TaskResearchState(
                    taskPrompt = cleanTask,
                    isRunning = true,
                    phase = if (isRemediation) ResearchPhase.RE_RESEARCHING else ResearchPhase.RESEARCHING,
                    currentAttempt = attemptNum,
                    maxAttempts = endAttemptNum,
                    statusDetail = if (prevReason != null && prevPlan != null) {
                        "Attempt #$attemptNum: Researching fix for \"$prevReason\"…"
                    } else {
                        "Attempt #$attemptNum: Researching task on the web with Google Search…"
                    },
                    latestResearchSummary = lastFindings?.summaryText.orEmpty(),
                    searchQueries = allQueries.toList(),
                    citations = allCitations.values.toList(),
                    activePlan = prevPlan,
                    attempts = attemptHistory.toList()
                )
            )

            val findings = if (prevPlan != null && prevReason != null) {
                backend.conductRemediationResearch(
                    taskPrompt = cleanTask,
                    failedPlan = prevPlan,
                    failureReason = prevReason,
                    priorAttempts = attemptHistory.toList()
                ) { chars ->
                    onStateUpdate(
                        TaskResearchState(
                            taskPrompt = cleanTask,
                            isRunning = true,
                            phase = ResearchPhase.RE_RESEARCHING,
                            currentAttempt = attemptNum,
                            maxAttempts = endAttemptNum,
                            statusDetail = "Attempt #$attemptNum: Gathering remediation sources ($chars chars)…",
                            latestResearchSummary = lastFindings?.summaryText.orEmpty(),
                            searchQueries = allQueries.toList(),
                            citations = allCitations.values.toList(),
                            activePlan = lastFailedPlan,
                            attempts = attemptHistory.toList()
                        )
                    )
                }
            } else {
                backend.conductInitialResearch(cleanTask) { chars ->
                    onStateUpdate(
                        TaskResearchState(
                            taskPrompt = cleanTask,
                            isRunning = true,
                            phase = ResearchPhase.RESEARCHING,
                            currentAttempt = attemptNum,
                            maxAttempts = endAttemptNum,
                            statusDetail = "Attempt #$attemptNum: Web search streaming ($chars chars)…",
                            searchQueries = allQueries.toList(),
                            citations = allCitations.values.toList(),
                            attempts = attemptHistory.toList()
                        )
                    )
                }
            }

            lastFindings = findings
            allQueries.addAll(findings.searchQueries)
            findings.citations.forEach { allCitations[it.uri] = it }

            // 2. Synthesize or Rewrite Workflow
            onStateUpdate(
                TaskResearchState(
                    taskPrompt = cleanTask,
                    isRunning = true,
                    phase = if (isRemediation) ResearchPhase.REWRITING else ResearchPhase.PLANNING,
                    currentAttempt = attemptNum,
                    maxAttempts = endAttemptNum,
                    statusDetail = if (isRemediation) {
                        "Attempt #$attemptNum: Rewriting workflow with researched fix…"
                    } else {
                        "Attempt #$attemptNum: Building executable workflow from research…"
                    },
                    latestResearchSummary = findings.summaryText,
                    searchQueries = allQueries.toList(),
                    citations = allCitations.values.toList(),
                    activePlan = lastFailedPlan,
                    attempts = attemptHistory.toList()
                )
            )

            val priorContext = if (prevPlan != null && prevReason != null) {
                "Attempt #${attemptNum - 1} (${prevPlan.planTitle}) failed because: $prevReason"
            } else {
                null
            }

            val planResult = backend.synthesizeWorkflow(
                taskPrompt = cleanTask,
                researchFindings = findings,
                priorFailureContext = priorContext,
                attemptNumber = attemptNum
            ) { bytes, modelLabel ->
                onStateUpdate(
                    TaskResearchState(
                        taskPrompt = cleanTask,
                        isRunning = true,
                        phase = if (isRemediation) ResearchPhase.REWRITING else ResearchPhase.PLANNING,
                        currentAttempt = attemptNum,
                        maxAttempts = endAttemptNum,
                        statusDetail = "Attempt #$attemptNum: $modelLabel generating steps ($bytes B)…",
                        latestResearchSummary = findings.summaryText,
                        searchQueries = allQueries.toList(),
                        citations = allCitations.values.toList(),
                        activePlan = lastFailedPlan,
                        attempts = attemptHistory.toList()
                    )
                )
            }

            // 3. Attempt Execution & Failure Diagnosis
            onStateUpdate(
                TaskResearchState(
                    taskPrompt = cleanTask,
                    isRunning = true,
                    phase = ResearchPhase.ATTEMPTING,
                    currentAttempt = attemptNum,
                    maxAttempts = endAttemptNum,
                    statusDetail = "Attempt #$attemptNum: Testing & executing ${planResult.plan.steps.size} workflow step(s)…",
                    latestResearchSummary = findings.summaryText,
                    searchQueries = allQueries.toList(),
                    citations = allCitations.values.toList(),
                    activePlan = planResult.plan,
                    attempts = attemptHistory.toList()
                )
            )

            val report = executeAndDiagnosePlan(planResult.plan)
            val record = ResearchAttemptRecord(
                attemptNumber = attemptNum,
                researchNotes = findings.summaryText,
                searchQueries = findings.searchQueries,
                citations = findings.citations,
                plan = report.updatedPlan,
                succeeded = report.succeeded,
                failureReason = report.failureReason
            )
            attemptHistory += record

            if (report.succeeded) {
                val finalState = TaskResearchState(
                    taskPrompt = cleanTask,
                    isRunning = false,
                    phase = ResearchPhase.SUCCEEDED,
                    currentAttempt = attemptNum,
                    maxAttempts = endAttemptNum,
                    statusDetail = "Succeeded on Attempt #$attemptNum (${report.updatedPlan.steps.size} steps verified).",
                    latestResearchSummary = findings.summaryText,
                    searchQueries = allQueries.toList(),
                    citations = allCitations.values.toList(),
                    activePlan = report.updatedPlan,
                    attempts = attemptHistory.toList()
                )
                onStateUpdate(finalState)
                return finalState
            }

            lastFailedPlan = report.updatedPlan
            lastFailureReason = report.failureReason ?: "Unknown step execution failure"

            if (attemptNum < endAttemptNum) {
                delay(250L)
            }
        }

        val failedState = TaskResearchState(
            taskPrompt = cleanTask,
            isRunning = false,
            phase = ResearchPhase.FAILED,
            currentAttempt = endAttemptNum,
            maxAttempts = endAttemptNum,
            statusDetail = "Completed $endAttemptNum attempts. Latest issue: ${lastFailureReason ?: "Step failed"}",
            latestResearchSummary = lastFindings?.summaryText.orEmpty(),
            searchQueries = allQueries.toList(),
            citations = allCitations.values.toList(),
            activePlan = lastFailedPlan,
            attempts = attemptHistory.toList()
        )
        onStateUpdate(failedState)
        return failedState
    }

    fun executeAndDiagnosePlan(plan: PilotPlan): AttemptExecutionReport {
        var prevOutput: String? = null
        val updatedSteps = mutableListOf<PilotActionStep>()
        var failureReason: String? = null

        for ((index, step) in plan.steps.withIndex()) {
            if (!step.isEnabled) {
                updatedSteps += step.copy(status = StepExecutionStatus.SKIPPED)
                continue
            }

            if (failureReason != null) {
                updatedSteps += step.copy(status = StepExecutionStatus.PENDING)
                continue
            }

            val preflightError = validateStepBeforeExecution(step)
            if (preflightError != null) {
                failureReason = "Step ${index + 1} (${step.title}): $preflightError"
                updatedSteps += step.copy(
                    status = StepExecutionStatus.FAILED,
                    executionMessage = preflightError
                )
                continue
            }

            val result = actionExecutor.execute(step, prevOutput)
            if (result.success) {
                if (!result.outputText.isNullOrBlank()) {
                    prevOutput = result.outputText
                }
                updatedSteps += step.copy(
                    status = StepExecutionStatus.EXECUTED,
                    executionMessage = result.message
                )
            } else {
                failureReason = "Step ${index + 1} (${step.title}): ${result.message}"
                updatedSteps += step.copy(
                    status = StepExecutionStatus.FAILED,
                    executionMessage = result.message
                )
            }
        }

        return AttemptExecutionReport(
            succeeded = failureReason == null,
            updatedPlan = plan.copy(steps = updatedSteps),
            failureReason = failureReason
        )
    }

    private fun validateStepBeforeExecution(step: PilotActionStep): String? {
        return when (step.actionType) {
            PilotActionType.OPEN_URL -> {
                val url = step.primaryParam.trim()
                if (url.isBlank() || (!url.startsWith("http://") && !url.startsWith("https://") && !url.contains('.'))) {
                    "Invalid or missing web URL ('${step.primaryParam}')."
                } else {
                    null
                }
            }
            PilotActionType.LAUNCH_APP -> {
                val resolved = CuratedAppRegistry.resolvePackage(step.primaryParam)
                    ?: CuratedAppRegistry.resolvePackage(step.secondaryParam)
                val pkg = resolved?.packageName ?: step.primaryParam.trim()
                if (pkg.isBlank()) {
                    "No Android package specified for LAUNCH_APP."
                } else {
                    val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg)
                    if (launchIntent == null) {
                        "Target app '$pkg' is not installed on this device; needs web URL or alternative."
                    } else {
                        null
                    }
                }
            }
            PilotActionType.DRAFT_EMAIL -> {
                if (step.primaryParam.isBlank() && step.validationHint.isNotBlank()) {
                    step.validationHint
                } else {
                    null
                }
            }
            PilotActionType.DIAL_NUMBER, PilotActionType.DRAFT_SMS -> {
                if (step.primaryParam.isBlank() && step.validationHint.isNotBlank()) {
                    step.validationHint
                } else {
                    null
                }
            }
            else -> null
        }
    }
}
