package com.example.actions

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import com.example.model.CuratedAppRegistry
import com.example.model.PilotActionStep
import com.example.model.PilotActionType
import java.net.URLEncoder

data class ActionExecutionResult(
    val success: Boolean,
    val message: String,
    val outputText: String? = null
)

class DeviceActionExecutor(private val context: Context) {

    fun execute(step: PilotActionStep, previousOutput: String? = null): ActionExecutionResult {
        val resolvedStep = applyChainedVariables(step, previousOutput)
        return try {
            when (resolvedStep.actionType) {
                PilotActionType.SET_ALARM -> launchAlarm(resolvedStep)
                PilotActionType.SET_TIMER -> launchTimer(resolvedStep)
                PilotActionType.OPEN_MAP -> launchMaps(resolvedStep)
                PilotActionType.WEB_SEARCH -> launchWebSearch(resolvedStep)
                PilotActionType.OPEN_URL -> launchUrl(resolvedStep)
                PilotActionType.DRAFT_EMAIL -> launchEmail(resolvedStep)
                PilotActionType.DRAFT_SMS -> launchSms(resolvedStep)
                PilotActionType.DIAL_NUMBER -> launchDialer(resolvedStep)
                PilotActionType.CREATE_CALENDAR_EVENT -> launchCalendar(resolvedStep)
                PilotActionType.OPEN_SETTINGS -> launchSettings(resolvedStep)
                PilotActionType.OPEN_CAMERA -> launchCamera(resolvedStep)
                PilotActionType.SHARE_TEXT -> launchShare(resolvedStep)
                PilotActionType.COPY_TO_CLIPBOARD -> copyToClipboard(resolvedStep)
                PilotActionType.LAUNCH_APP -> launchApp(resolvedStep)
                PilotActionType.ANSWER_ONLY -> {
                    val content = resolvedStep.primaryParam.ifBlank { resolvedStep.detail }
                    ActionExecutionResult(
                        success = true,
                        message = "Briefing reviewed",
                        outputText = content
                    )
                }
            }
        } catch (_: ActivityNotFoundException) {
            ActionExecutionResult(
                success = false,
                message = "No Android app available to handle ${resolvedStep.actionType.label}."
            )
        } catch (e: Exception) {
            ActionExecutionResult(
                success = false,
                message = e.localizedMessage ?: "Unable to launch ${resolvedStep.actionType.label}."
            )
        }
    }

    fun applyChainedVariables(step: PilotActionStep, previousOutput: String?): PilotActionStep {
        if (previousOutput.isNullOrBlank()) return step
        return step.copy(
            primaryParam = step.primaryParam.replace("{{prev_output}}", previousOutput),
            secondaryParam = step.secondaryParam.replace("{{prev_output}}", previousOutput),
            tertiaryParam = step.tertiaryParam.replace("{{prev_output}}", previousOutput)
        )
    }

    fun countInstalledCuratedApps(): Int {
        return CuratedAppRegistry.entries.count { entry ->
            context.packageManager.getLaunchIntentForPackage(entry.packageName) != null
        }
    }

    private fun startSafeActivity(intent: Intent): Boolean {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    private fun launchAlarm(step: PilotActionStep): ActionExecutionResult {
        val raw = step.numericParam.takeIf { it in 0..2359 } ?: 800
        val hour = (raw / 100).coerceIn(0, 23)
        val minute = (raw % 100).coerceIn(0, 59)
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            if (step.primaryParam.isNotBlank()) {
                putExtra(AlarmClock.EXTRA_MESSAGE, step.primaryParam)
            }
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return if (startSafeActivity(intent)) {
            ActionExecutionResult(true, String.format("Clock opened for %02d:%02d", hour, minute))
        } else {
            ActionExecutionResult(false, "Clock app not available on this device.")
        }
    }

    private fun launchTimer(step: PilotActionStep): ActionExecutionResult {
        val seconds = step.numericParam.coerceAtLeast(10)
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            if (step.primaryParam.isNotBlank()) {
                putExtra(AlarmClock.EXTRA_MESSAGE, step.primaryParam)
            }
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return if (startSafeActivity(intent)) {
            ActionExecutionResult(true, "Timer opened for ${seconds}s")
        } else {
            ActionExecutionResult(false, "Timer app not available on this device.")
        }
    }

    private fun launchMaps(step: PilotActionStep): ActionExecutionResult {
        val query = step.primaryParam.ifBlank { "coffee" }
        val encoded = URLEncoder.encode(query, "UTF-8")
        val uri = if (step.secondaryParam.equals("navigate", ignoreCase = true)) {
            Uri.parse("google.navigation:q=$encoded")
        } else {
            Uri.parse("geo:0,0?q=$encoded")
        }
        if (startSafeActivity(Intent(Intent.ACTION_VIEW, uri))) {
            return ActionExecutionResult(true, "Opened Maps for \"$query\"")
        }
        val webFallback = Uri.parse("https://www.google.com/maps/search/?api=1&query=$encoded")
        return if (startSafeActivity(Intent(Intent.ACTION_VIEW, webFallback))) {
            ActionExecutionResult(true, "Opened Google Maps in browser")
        } else {
            ActionExecutionResult(false, "No Maps or Browser app available.")
        }
    }

    private fun launchWebSearch(step: PilotActionStep): ActionExecutionResult {
        val query = step.primaryParam.ifBlank { step.detail }
        val searchIntent = Intent(Intent.ACTION_WEB_SEARCH).apply {
            putExtra("query", query)
        }
        if (startSafeActivity(searchIntent)) {
            return ActionExecutionResult(true, "Launched search for \"$query\"")
        }
        val encoded = URLEncoder.encode(query, "UTF-8")
        val browserIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.google.com/search?q=$encoded")
        )
        return if (startSafeActivity(browserIntent)) {
            ActionExecutionResult(true, "Opened web search in browser")
        } else {
            ActionExecutionResult(false, "No search or browser app available.")
        }
    }

    private fun launchUrl(step: PilotActionStep): ActionExecutionResult {
        val raw = step.primaryParam.trim()
        val normalized = if (raw.startsWith("http://") || raw.startsWith("https://")) {
            raw
        } else {
            "https://$raw"
        }
        return if (startSafeActivity(Intent(Intent.ACTION_VIEW, Uri.parse(normalized)))) {
            ActionExecutionResult(true, "Opened $normalized")
        } else {
            ActionExecutionResult(false, "No browser available to open URL.")
        }
    }

    private fun launchEmail(step: PilotActionStep): ActionExecutionResult {
        val recipient = step.primaryParam.trim()
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:$recipient")
            if (recipient.isNotBlank()) {
                putExtra(Intent.EXTRA_EMAIL, arrayOf(recipient))
            }
            if (step.secondaryParam.isNotBlank()) {
                putExtra(Intent.EXTRA_SUBJECT, step.secondaryParam)
            }
            if (step.tertiaryParam.isNotBlank()) {
                putExtra(Intent.EXTRA_TEXT, step.tertiaryParam)
            }
        }
        return if (startSafeActivity(intent)) {
            ActionExecutionResult(true, "Email composer opened")
        } else {
            ActionExecutionResult(false, "No email app configured on this device.")
        }
    }

    private fun launchSms(step: PilotActionStep): ActionExecutionResult {
        val number = step.primaryParam.trim()
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("smsto:${Uri.encode(number)}")
            putExtra("sms_body", step.secondaryParam.ifBlank { step.tertiaryParam })
        }
        return if (startSafeActivity(intent)) {
            ActionExecutionResult(true, "SMS composer opened")
        } else {
            ActionExecutionResult(false, "No messaging app available.")
        }
    }

    private fun launchDialer(step: PilotActionStep): ActionExecutionResult {
        val number = step.primaryParam.trim()
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(number)}"))
        return if (startSafeActivity(intent)) {
            ActionExecutionResult(true, "Dialer opened")
        } else {
            ActionExecutionResult(false, "No phone dialer app available.")
        }
    }

    private fun launchCalendar(step: PilotActionStep): ActionExecutionResult {
        val now = System.currentTimeMillis()
        val offsetMins = step.extraNumericParam.coerceAtLeast(0)
        val durationMins = step.numericParam.coerceAtLeast(15)
        val beginMillis = now + offsetMins * 60_000L
        val endMillis = beginMillis + durationMins * 60_000L

        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, step.primaryParam.ifBlank { step.title })
            if (step.secondaryParam.isNotBlank()) {
                putExtra(CalendarContract.Events.DESCRIPTION, step.secondaryParam)
            }
            if (step.tertiaryParam.isNotBlank()) {
                putExtra(CalendarContract.Events.EVENT_LOCATION, step.tertiaryParam)
            }
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, beginMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
        }
        return if (startSafeActivity(intent)) {
            ActionExecutionResult(true, "Calendar event composer opened")
        } else {
            ActionExecutionResult(false, "No calendar app available.")
        }
    }

    private fun launchSettings(step: PilotActionStep): ActionExecutionResult {
        val action = when (step.primaryParam.trim().lowercase()) {
            "wifi", "wi-fi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound", "audio" -> Settings.ACTION_SOUND_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "apps" -> Settings.ACTION_APPLICATION_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        return if (startSafeActivity(Intent(action))) {
            ActionExecutionResult(true, "Opened ${step.primaryParam.ifBlank { "system" }} settings")
        } else {
            startSafeActivity(Intent(Settings.ACTION_SETTINGS))
            ActionExecutionResult(true, "Opened main Settings")
        }
    }

    private fun launchCamera(step: PilotActionStep): ActionExecutionResult {
        val action = if (step.primaryParam.equals("video", ignoreCase = true)) {
            MediaStore.INTENT_ACTION_VIDEO_CAMERA
        } else {
            MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
        }
        return if (startSafeActivity(Intent(action))) {
            ActionExecutionResult(true, "Camera launched")
        } else {
            ActionExecutionResult(false, "No camera app available.")
        }
    }

    private fun launchShare(step: PilotActionStep): ActionExecutionResult {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, step.primaryParam)
            if (step.secondaryParam.isNotBlank()) {
                putExtra(Intent.EXTRA_SUBJECT, step.secondaryParam)
            }
        }
        val chooser = Intent.createChooser(sendIntent, step.secondaryParam.ifBlank { "Share via Pocket Pilot" })
        return if (startSafeActivity(chooser)) {
            ActionExecutionResult(true, "Share sheet opened", outputText = step.primaryParam)
        } else {
            ActionExecutionResult(false, "Unable to open share sheet.")
        }
    }

    private fun copyToClipboard(step: PilotActionStep): ActionExecutionResult {
        val text = step.primaryParam.ifBlank { step.detail }
        val label = step.secondaryParam.ifBlank { "Pocket Pilot" }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        return ActionExecutionResult(
            success = true,
            message = "Copied to clipboard (${text.length} chars)",
            outputText = text
        )
    }

    private fun launchApp(step: PilotActionStep): ActionExecutionResult {
        val resolvedEntry = CuratedAppRegistry.resolvePackage(step.primaryParam)
            ?: CuratedAppRegistry.resolvePackage(step.secondaryParam)
        val packageName = resolvedEntry?.packageName ?: step.primaryParam.trim()
        val appLabel = resolvedEntry?.displayName ?: step.secondaryParam.ifBlank { packageName.ifBlank { "App" } }
        if (packageName.isNotBlank()) {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
            if (launchIntent != null && startSafeActivity(launchIntent)) {
                return ActionExecutionResult(true, "Launched $appLabel")
            }
            val storeUrl = Uri.parse("https://play.google.com/store/apps/details?id=${Uri.encode(packageName)}")
            if (startSafeActivity(Intent(Intent.ACTION_VIEW, storeUrl))) {
                return ActionExecutionResult(true, "$appLabel not installed — opened Play Store listing")
            }
        }
        return ActionExecutionResult(false, "Unable to launch $appLabel.")
    }
}
