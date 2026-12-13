package com.example

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.provider.CalendarContract
import androidx.test.core.app.ApplicationProvider
import com.example.actions.DeviceActionExecutor
import com.example.model.PilotActionStep
import com.example.model.PilotActionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DeviceActionExecutorTest {

    @Test
    fun `executes alarm, timer, email, and calendar intents`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val executor = DeviceActionExecutor(app)
        val shadowApp = Shadows.shadowOf(app)

        val alarmRes = executor.execute(
            PilotActionStep(
                id = "1",
                actionType = PilotActionType.SET_ALARM,
                title = "Wake",
                detail = "7:15 AM",
                primaryParam = "Morning",
                numericParam = 715
            )
        )
        assertTrue(alarmRes.success)
        val alarmIntent = shadowApp.nextStartedActivity
        assertNotNull(alarmIntent)
        assertEquals(AlarmClock.ACTION_SET_ALARM, alarmIntent.action)
        assertEquals(7, alarmIntent.getIntExtra(AlarmClock.EXTRA_HOUR, -1))
        assertEquals(15, alarmIntent.getIntExtra(AlarmClock.EXTRA_MINUTES, -1))

        val timerRes = executor.execute(
            PilotActionStep(
                id = "2",
                actionType = PilotActionType.SET_TIMER,
                title = "Focus",
                detail = "25m",
                primaryParam = "Pomodoro",
                numericParam = 1500
            )
        )
        assertTrue(timerRes.success)
        val timerIntent = shadowApp.nextStartedActivity
        assertEquals(AlarmClock.ACTION_SET_TIMER, timerIntent.action)
        assertEquals(1500, timerIntent.getIntExtra(AlarmClock.EXTRA_LENGTH, -1))

        val emailRes = executor.execute(
            PilotActionStep(
                id = "3",
                actionType = PilotActionType.DRAFT_EMAIL,
                title = "Email",
                detail = "Send",
                primaryParam = "pilot@example.com",
                secondaryParam = "Hello",
                tertiaryParam = "Body text"
            )
        )
        assertTrue(emailRes.success)
        val emailIntent = shadowApp.nextStartedActivity
        assertEquals(Intent.ACTION_SENDTO, emailIntent.action)
        assertEquals("mailto:pilot@example.com", emailIntent.dataString)
        assertEquals("Hello", emailIntent.getStringExtra(Intent.EXTRA_SUBJECT))

        val calRes = executor.execute(
            PilotActionStep(
                id = "4",
                actionType = PilotActionType.CREATE_CALENDAR_EVENT,
                title = "Standup",
                detail = "30m",
                primaryParam = "Team Sync",
                numericParam = 30
            )
        )
        assertTrue(calRes.success)
        val calIntent = shadowApp.nextStartedActivity
        assertEquals(Intent.ACTION_INSERT, calIntent.action)
        assertEquals(CalendarContract.Events.CONTENT_URI, calIntent.data)
    }

    @Test
    fun `chains prev_output from ANSWER_ONLY into COPY_TO_CLIPBOARD`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val executor = DeviceActionExecutor(app)

        val step1 = executor.execute(
            PilotActionStep(
                id = "a1",
                actionType = PilotActionType.ANSWER_ONLY,
                title = "Draft Referral",
                detail = "Invite note",
                primaryParam = "Join me on TextNow for free calls!"
            )
        )
        assertTrue(step1.success)
        assertEquals("Join me on TextNow for free calls!", step1.outputText)

        val step2 = executor.execute(
            step = PilotActionStep(
                id = "a2",
                actionType = PilotActionType.COPY_TO_CLIPBOARD,
                title = "Copy Invite",
                detail = "Clipboard",
                primaryParam = "{{prev_output}}",
                secondaryParam = "Referral"
            ),
            previousOutput = step1.outputText
        )
        assertTrue(step2.success)
        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copied = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
        assertEquals("Join me on TextNow for free calls!", copied)
    }
}
