package com.example.surfaces

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.MainActivity
import com.example.R
import java.util.Calendar
import java.util.concurrent.TimeUnit

const val EXTRA_WORKFLOW_PROMPT = "extra_workflow_prompt"
const val EXTRA_START_VOICE = "extra_start_voice"

private const val CHANNEL_ID = "pocket_pilot_routines"
private const val CHANNEL_NAME = "Scheduled Workflows"

class RoutineReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val title = inputData.getString(KEY_TITLE) ?: "Pocket Pilot Routine"
        val prompt = inputData.getString(KEY_PROMPT) ?: return Result.success()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return Result.success()
        }

        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Daily reminders to launch Pocket Pilot workflows"
            }
            manager.createNotificationChannel(channel)
        }

        val launchIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_WORKFLOW_PROMPT, prompt)
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            title.hashCode(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText("Tap to launch workflow in Pocket Pilot")
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .addAction(0, "Launch Workflow", pendingIntent)
            .build()

        manager.notify(title.hashCode(), notification)
        return Result.success()
    }

    companion object {
        const val KEY_TITLE = "workflow_title"
        const val KEY_PROMPT = "workflow_prompt"
    }
}

object RoutineReminderScheduler {
    fun scheduleDailyReminder(
        context: Context,
        workflowId: String,
        title: String,
        prompt: String,
        hourOfDay: Int,
        minute: Int
    ) {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hourOfDay.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            if (before(now)) add(Calendar.DAY_OF_YEAR, 1)
        }
        val initialDelayMs = (target.timeInMillis - now.timeInMillis).coerceAtLeast(60_000L)

        val request = PeriodicWorkRequestBuilder<RoutineReminderWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(initialDelayMs, TimeUnit.MILLISECONDS)
            .setInputData(
                workDataOf(
                    RoutineReminderWorker.KEY_TITLE to title,
                    RoutineReminderWorker.KEY_PROMPT to prompt
                )
            )
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            "routine_reminder_$workflowId",
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun cancelReminder(context: Context, workflowId: String) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork("routine_reminder_$workflowId")
    }
}
