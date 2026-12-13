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
import com.example.watch.AccessibilityWatchBridge
import com.example.watch.AccessibilityWatchSerializer
import com.example.watch.AccessibilityWatchStep
import com.example.watch.ObservedUiActionType
import com.example.watch.WatchEventKind
import com.example.watch.WatchObservedEvent
import com.example.watch.WatchSessionRecorder
import com.example.data.SavedWorkflowEntity
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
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
        AccessibilityWatchBridge.stopWatching()
        AccessibilityWatchBridge.clearSteps()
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
        AccessibilityWatchBridge.stopWatching()
        AccessibilityWatchBridge.clearSteps()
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
            screenshotCount = 1,
            accessibilitySteps = listOf(
                AccessibilityWatchStep(
                    id = "acc1",
                    actionType = ObservedUiActionType.CLICK,
                    packageName = "com.enflick.android.TextNow",
                    appLabel = "TextNow",
                    nodeText = "Claim"
                )
            )
        )
        assertTrue(tracePrompt.contains("WATCH & LEARN DEMONSTRATION TRACE"))
        assertTrue(tracePrompt.contains("Repeat every morning"))
        assertTrue(tracePrompt.contains("18s"))
        assertTrue(tracePrompt.contains("Attached demonstration screenshots: 1"))
        assertTrue(tracePrompt.contains("ACCESSIBILITY_CLICK"))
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
            goalNote = "Daily Focus",
            accessibilitySteps = listOf(
                AccessibilityWatchStep(
                    id = "s1",
                    actionType = ObservedUiActionType.APP_SWITCH,
                    packageName = "com.enflick.android.TextNow",
                    appLabel = "TextNow"
                ),
                AccessibilityWatchStep(
                    id = "s2",
                    actionType = ObservedUiActionType.INPUT_TEXT,
                    packageName = "com.enflick.android.TextNow",
                    appLabel = "TextNow",
                    inputText = "Hello team"
                )
            )
        )
        assertEquals("Daily Focus", plan.planTitle)
        assertEquals(4, plan.steps.size)
        assertEquals(PilotActionType.SET_TIMER, plan.steps[0].actionType)
        assertEquals(PilotActionType.COPY_TO_CLIPBOARD, plan.steps[1].actionType)
        assertEquals(PilotActionType.LAUNCH_APP, plan.steps[2].actionType)
        assertEquals(PilotActionType.COPY_TO_CLIPBOARD, plan.steps[3].actionType)
    }

    @Test
    fun `accessibility watch bridge coalesces typing, debounces app switches, and serializes JSON`() {
        AccessibilityWatchBridge.startWatching(clearExisting = true)
        assertTrue(AccessibilityWatchBridge.isWatching.value)

        val t0 = 10_000L
        AccessibilityWatchBridge.appendOrCoalesceStep(
            AccessibilityWatchStep(
                id = "a1",
                actionType = ObservedUiActionType.APP_SWITCH,
                packageName = "com.example.notes",
                appLabel = "Notes",
                timestampMillis = t0
            )
        )
        // Duplicate rapid app switch should be debounced
        AccessibilityWatchBridge.appendOrCoalesceStep(
            AccessibilityWatchStep(
                id = "a2",
                actionType = ObservedUiActionType.APP_SWITCH,
                packageName = "com.example.notes",
                appLabel = "Notes",
                timestampMillis = t0 + 500L
            )
        )
        // Typing in same field should coalesce
        AccessibilityWatchBridge.appendOrCoalesceStep(
            AccessibilityWatchStep(
                id = "t1",
                actionType = ObservedUiActionType.INPUT_TEXT,
                packageName = "com.example.notes",
                appLabel = "Notes",
                viewId = "com.example.notes:id/title",
                inputText = "Hi",
                centerX = 200,
                centerY = 300,
                timestampMillis = t0 + 1000L
            )
        )
        AccessibilityWatchBridge.appendOrCoalesceStep(
            AccessibilityWatchStep(
                id = "t2",
                actionType = ObservedUiActionType.INPUT_TEXT,
                packageName = "com.example.notes",
                appLabel = "Notes",
                viewId = "com.example.notes:id/title",
                inputText = "Hi team",
                centerX = 200,
                centerY = 300,
                timestampMillis = t0 + 1200L
            )
        )

        val steps = AccessibilityWatchBridge.capturedSteps.value
        assertEquals(2, steps.size)
        assertEquals(ObservedUiActionType.APP_SWITCH, steps[0].actionType)
        assertEquals("Hi team", steps[1].inputText)

        val json = AccessibilityWatchSerializer.toJson(steps)
        val decoded = AccessibilityWatchSerializer.fromJson(json)
        assertEquals(2, decoded.size)
        assertEquals("Hi team", decoded[1].inputText)
        assertEquals("com.example.notes:id/title", decoded[1].viewId)

        AccessibilityWatchBridge.removeStep(steps[0].id)
        assertEquals(1, AccessibilityWatchBridge.capturedSteps.value.size)

        AccessibilityWatchBridge.clearSteps()
        assertTrue(AccessibilityWatchBridge.capturedSteps.value.isEmpty())
    }

    @Test
    fun `viewmodel records executed step, syncs accessibility watch, and saves UI macro`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = PocketPilotViewModel(app)

        vm.startWatchMode()
        assertTrue(vm.watchState.value.isRecording)
        assertTrue(AccessibilityWatchBridge.isWatching.value)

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

        AccessibilityWatchBridge.appendOrCoalesceStep(
            AccessibilityWatchStep(
                id = "acc_click",
                actionType = ObservedUiActionType.CLICK,
                packageName = "com.enflick.android.TextNow",
                appLabel = "TextNow",
                nodeText = "Check In",
                centerX = 540,
                centerY = 980
            )
        )
        assertEquals(1, vm.accessibilitySteps.value.size)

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

        assertTrue(vm.saveAccessibilityMacro("Daily Check-In Macro"))
        val accJson = "ACC:" + AccessibilityWatchSerializer.toJson(vm.accessibilitySteps.value)
        val msg = vm.runSavedWorkflow(
            SavedWorkflowEntity(
                id = "m1",
                title = "Daily Check-In Macro",
                category = "UI Macro",
                iconName = "VISIBILITY",
                promptTemplate = "Replay",
                stepsJson = accJson,
                variablesCsv = "",
                createdAtMillis = System.currentTimeMillis()
            ),
            variableValues = emptyMap(),
            replanWithGemini = false
        )
        assertNotNull(msg)
        assertTrue(msg!!.contains("Accessibility", ignoreCase = true))

        vm.stopWatchMode()
        assertFalse(vm.watchState.value.isRecording)
        assertFalse(AccessibilityWatchBridge.isWatching.value)
    }
}
