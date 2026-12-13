package com.example

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.ai.OfflineFallbackPlanner
import com.example.data.MissionHistoryEntity
import com.example.model.PilotActionStep
import com.example.model.PilotActionType
import com.example.viewmodel.PocketPilotViewModel
import com.example.watch.WatchEventKind
import com.example.watch.WatchObservedEvent
import com.example.watch.WatchSessionRecorder
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class WatchAndLearnTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        val app = ApplicationProvider.getApplicationContext<Application>()
        if (FirebaseApp.getApps(app).isEmpty()) {
            FirebaseApp.initializeApp(app)
        }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `detects repeated mission patterns and formats demonstration prompt`() {
        val recorder = WatchSessionRecorder()
        val missions = listOf(
            MissionHistoryEntity("1", "Check TextNow bonus", "Daily Bonus", "s", "", "Gemini", 2, "[]", 200L, 100L),
            MissionHistoryEntity("2", "  check   textnow bonus ", "Daily Bonus", "s", "", "Gemini", 2, "[]", 180L, 200L),
            MissionHistoryEntity("3", "Set 6am alarm", "Alarm", "s", "", "Gemini", 1, "[]", 150L, 300L)
        )

        val patterns = recorder.detectRepeatedPatterns(missions)
        assertEquals(1, patterns.size)
        assertEquals(2, patterns[0].repeatCount)
        assertEquals("Daily Bonus", patterns[0].displayTitle)

        val tracePrompt = recorder.formatDemonstrationPrompt(
            events = listOf(
                WatchObservedEvent(
                    kind = WatchEventKind.ACTION_EXECUTED,
                    actionType = PilotActionType.SET_ALARM,
                    title = "Wake Alarm",
                    summary = "7:00 AM",
                    numericParam = 700
                ),
                WatchObservedEvent(
                    kind = WatchEventKind.EXTERNAL_APP_RETURN,
                    title = "Returned from TextNow",
                    summary = "Completed check-in",
                    dwellSeconds = 18
                )
            ),
            goalNote = "Repeat every morning",
            screenshotCount = 1
        )
        assertTrue(tracePrompt.contains("WATCH & LEARN DEMONSTRATION TRACE"))
        assertTrue(tracePrompt.contains("Repeat every morning"))
        assertTrue(tracePrompt.contains("18s"))
        assertTrue(tracePrompt.contains("Attached demonstration screenshots: 1"))
    }

    @Test
    fun `offline watch fallback converts observed actions and clipboard into steps`() {
        val planner = OfflineFallbackPlanner()
        val plan = planner.buildPlanFromObservedEvents(
            events = listOf(
                WatchObservedEvent(
                    kind = WatchEventKind.ACTION_EXECUTED,
                    actionType = PilotActionType.SET_TIMER,
                    title = "10m Focus",
                    summary = "600s",
                    numericParam = 600
                ),
                WatchObservedEvent(
                    kind = WatchEventKind.CLIPBOARD_COPIED,
                    actionType = PilotActionType.COPY_TO_CLIPBOARD,
                    title = "Copied Clipboard Text",
                    summary = "Standup complete",
                    primaryParam = "Standup complete"
                )
            ),
            goalNote = "Daily Focus"
        )
        assertEquals("Daily Focus", plan.planTitle)
        assertEquals(2, plan.steps.size)
        assertEquals(PilotActionType.SET_TIMER, plan.steps[0].actionType)
        assertEquals(PilotActionType.COPY_TO_CLIPBOARD, plan.steps[1].actionType)
    }

    @Test
    fun `viewmodel records executed step, return dwell time, and foreground clipboard diff`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = PocketPilotViewModel(app)

        vm.startWatchMode()
        assertTrue(vm.watchState.value.isRecording)

        vm.performAndRecordWatchStep(
            PilotActionStep(
                id = "w1",
                actionType = PilotActionType.SET_ALARM,
                title = "Morning Clock",
                detail = "7:30 AM",
                numericParam = 730
            )
        )
        assertEquals(1, vm.watchState.value.events.size)

        // Simulate copying text while away in external app, then returning to Pocket Pilot
        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("test", "Copied promo code XYZ"))

        vm.onAppResumed()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val events = vm.watchState.value.events
        assertEquals(3, events.size)
        assertEquals(WatchEventKind.EXTERNAL_APP_RETURN, events[1].kind)
        assertEquals(WatchEventKind.CLIPBOARD_COPIED, events[2].kind)
        assertEquals("Copied promo code XYZ", events[2].primaryParam)

        vm.addWatchNote("Claim step", "Tapped claim reward")
        assertEquals(4, vm.watchState.value.events.size)

        vm.stopWatchMode()
        assertFalse(vm.watchState.value.isRecording)
    }
}
