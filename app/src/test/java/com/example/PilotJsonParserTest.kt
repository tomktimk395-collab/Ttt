package com.example

import com.example.ai.GeminiPilotRepository
import com.example.model.CuratedAppRegistry
import com.example.model.PilotActionStep
import com.example.model.PilotActionType
import com.example.model.PilotStepSerializer
import com.example.model.PlannerSource
import com.example.model.StepExecutionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PilotJsonParserTest {

    @Test
    fun `parses Gemini structured JSON plan with validationHint`() {
        val json = """
            {
              "planTitle": "Morning Launch",
              "summary": "Sets an alarm and drafts a check-in email.",
              "safetyNote": "Verify recipient before sending.",
              "steps": [
                {
                  "actionType": "SET_ALARM",
                  "title": "Wake Alarm",
                  "detail": "7:30 AM",
                  "primaryParam": "Morning Focus",
                  "numericParam": 730
                },
                {
                  "actionType": "DRAFT_EMAIL",
                  "title": "Draft Status Email",
                  "detail": "Send update",
                  "primaryParam": "",
                  "secondaryParam": "Daily Update",
                  "tertiaryParam": "On track for launch.",
                  "validationHint": "Add recipient email"
                }
              ]
            }
        """.trimIndent()

        val plan = GeminiPilotRepository.parsePlanJson(
            rawJson = json,
            userPrompt = "Set alarm and draft email",
            source = PlannerSource.GEMINI_PRIMARY,
            latencyMs = 420L,
            ttftMs = 150L
        )

        assertEquals("Morning Launch", plan.planTitle)
        assertEquals(PlannerSource.GEMINI_PRIMARY, plan.source)
        assertEquals(2, plan.steps.size)
        assertEquals(730, plan.steps[0].numericParam)
        assertEquals("Add recipient email", plan.steps[1].validationHint)
    }

    @Test
    fun `serializes and deserializes steps cleanly`() {
        val original = listOf(
            PilotActionStep(
                id = "s1",
                actionType = PilotActionType.SET_TIMER,
                title = "Sprint",
                detail = "10 min",
                primaryParam = "Sprint",
                numericParam = 600,
                validationHint = "",
                isEnabled = false,
                status = StepExecutionStatus.SKIPPED,
                executionMessage = "Skipped"
            )
        )
        val raw = PilotStepSerializer.stepsToJson(original)
        val restored = PilotStepSerializer.stepsFromJson(raw)
        assertEquals(1, restored.size)
        assertEquals(PilotActionType.SET_TIMER, restored[0].actionType)
        assertEquals(600, restored[0].numericParam)
        assertEquals(false, restored[0].isEnabled)
        assertEquals(StepExecutionStatus.SKIPPED, restored[0].status)
    }

    @Test
    fun `extracts placeholders ignoring prev_output and resolves curated apps`() {
        val vars = PilotStepSerializer.extractPlaceholders(
            "Navigate to {destination} in {minutes} min and copy {{prev_output}}"
        )
        assertEquals(listOf("destination", "minutes"), vars)

        val textNow = CuratedAppRegistry.resolvePackage("TextNow")
        assertNotNull(textNow)
        assertEquals("com.enflick.android.TextNow", textNow?.packageName)
        assertEquals("com.whatsapp", CuratedAppRegistry.resolvePackage("com.whatsapp")?.packageName)
    }
}
