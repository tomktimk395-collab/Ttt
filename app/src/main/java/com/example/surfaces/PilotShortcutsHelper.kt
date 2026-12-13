package com.example.surfaces

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import com.example.R
import com.example.model.TEXTNOW_POINT_WORKFLOWS

object PilotShortcutsHelper {
    fun publishDynamicShortcuts(context: Context) {
        runCatching {
            val appContext = context.applicationContext
            val icon = IconCompat.createWithResource(appContext, R.mipmap.ic_launcher)

            val voiceIntent = Intent(appContext, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                putExtra(EXTRA_START_VOICE, true)
            }
            val voiceShortcut = ShortcutInfoCompat.Builder(appContext, "shortcut_voice_pilot")
                .setShortLabel("Voice Pilot")
                .setLongLabel("Speak a Pocket Pilot command")
                .setIcon(icon)
                .setIntent(voiceIntent)
                .build()

            val checkIn = TEXTNOW_POINT_WORKFLOWS.first()
            val checkInIntent = Intent(appContext, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                putExtra(EXTRA_WORKFLOW_PROMPT, checkIn.geminiPrompt)
            }
            val checkInShortcut = ShortcutInfoCompat.Builder(appContext, "shortcut_textnow_checkin")
                .setShortLabel("TextNow Check-In")
                .setLongLabel("Daily TextNow Check-In Workflow")
                .setIcon(icon)
                .setIntent(checkInIntent)
                .build()

            val pomodoroIntent = Intent(appContext, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                putExtra(EXTRA_WORKFLOW_PROMPT, "Start a 25 minute deep work timer and open Display settings")
            }
            val pomodoroShortcut = ShortcutInfoCompat.Builder(appContext, "shortcut_pomodoro")
                .setShortLabel("Pomodoro 25m")
                .setLongLabel("Start 25m Focus Workflow")
                .setIcon(icon)
                .setIntent(pomodoroIntent)
                .build()

            ShortcutManagerCompat.setDynamicShortcuts(
                appContext,
                listOf(voiceShortcut, checkInShortcut, pomodoroShortcut)
            )
        }
    }
}
