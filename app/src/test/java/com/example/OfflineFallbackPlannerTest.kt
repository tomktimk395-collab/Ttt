package com.example

import com.example.ai.OfflineFallbackPlanner
import com.example.model.PilotActionType
import com.example.model.PlannerSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineFallbackPlannerTest {

    private val planner = OfflineFallbackPlanner()

    @Test
    fun `parses alarm time into 24-hour HHMM`() {
        val plan = planner.buildFallbackPlan("Set a 7:15 AM wake alarm")
        assertEquals(PlannerSource.OFFLINE_FALLBACK, plan.source)
        val alarm = plan.steps.first { it.actionType == PilotActionType.SET_ALARM }
        assertEquals(715, alarm.numericParam)
    }

    @Test
    fun `parses timer minutes into seconds`() {
        val plan = planner.buildFallbackPlan("Start a 25 minute focus timer")
        val timer = plan.steps.first { it.actionType == PilotActionType.SET_TIMER }
        assertEquals(1500, timer.numericParam)
    }

    @Test
    fun `parses navigation and curated app launch`() {
        val mapPlan = planner.buildFallbackPlan("Navigate to Trader Joe's")
        val mapStep = mapPlan.steps.first { it.actionType == PilotActionType.OPEN_MAP }
        assertEquals("navigate", mapStep.secondaryParam)

        val appPlan = planner.buildFallbackPlan("Open TextNow now")
        val launchStep = appPlan.steps.first { it.actionType == PilotActionType.LAUNCH_APP }
        assertEquals("com.enflick.android.TextNow", launchStep.primaryParam)
    }

    @Test
    fun `falls back to web search for unrecognized request`() {
        val plan = planner.buildFallbackPlan("Quantum photosynthesis papers")
        assertEquals(1, plan.steps.size)
        assertEquals(PilotActionType.WEB_SEARCH, plan.steps.first().actionType)
        assertTrue(plan.steps.first().primaryParam.contains("Quantum"))
    }
}
