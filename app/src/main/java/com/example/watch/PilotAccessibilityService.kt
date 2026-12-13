package com.example.watch

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val ACC_TAG = "PilotAccService"

class PilotAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var replayJob: Job? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        AccessibilityWatchBridge.setServiceConnected(this, true)
        Log.i(ACC_TAG, "Pocket Pilot Accessibility Service connected")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cancelReplay()
        AccessibilityWatchBridge.setServiceConnected(null, false)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cancelReplay()
        serviceScope.cancel()
        AccessibilityWatchBridge.setServiceConnected(null, false)
        super.onDestroy()
    }

    override fun onInterrupt() {
        cancelReplay()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !AccessibilityWatchBridge.isWatching.value) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isBlank() || pkg == packageName || pkg == "com.android.systemui") return

        // Privacy safety: never record password fields
        if (event.isPassword) return
        val source = event.source
        if (source?.isPassword == true) {
            return
        }

        val appLabel = resolveAppLabel(pkg)
        val rect = Rect()
        source?.getBoundsInScreen(rect)
        val viewId = source?.viewIdResourceName.orEmpty()
        val nodeText = (source?.text?.toString()
            ?: event.text.firstOrNull()?.toString()).orEmpty().trim().take(120)
        val contentDesc = (source?.contentDescription?.toString()
            ?: event.contentDescription?.toString()).orEmpty().trim().take(120)

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                AccessibilityWatchBridge.appendOrCoalesceStep(
                    AccessibilityWatchStep(
                        actionType = ObservedUiActionType.APP_SWITCH,
                        packageName = pkg,
                        appLabel = appLabel
                    )
                )
            }
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                AccessibilityWatchBridge.appendOrCoalesceStep(
                    AccessibilityWatchStep(
                        actionType = ObservedUiActionType.CLICK,
                        packageName = pkg,
                        appLabel = appLabel,
                        viewId = viewId,
                        nodeText = nodeText,
                        contentDesc = contentDesc,
                        centerX = rect.centerX(),
                        centerY = rect.centerY()
                    )
                )
            }
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                val typed = event.text.joinToString(" ").trim().take(180)
                if (typed.isNotEmpty()) {
                    val hintText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        source?.hintText?.toString().orEmpty().take(60)
                    } else {
                        ""
                    }
                    AccessibilityWatchBridge.appendOrCoalesceStep(
                        AccessibilityWatchStep(
                            actionType = ObservedUiActionType.INPUT_TEXT,
                            packageName = pkg,
                            appLabel = appLabel,
                            viewId = viewId,
                            nodeText = hintText,
                            inputText = typed,
                            centerX = rect.centerX(),
                            centerY = rect.centerY()
                        )
                    )
                }
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                AccessibilityWatchBridge.appendOrCoalesceStep(
                    AccessibilityWatchStep(
                        actionType = ObservedUiActionType.SCROLL,
                        packageName = pkg,
                        appLabel = appLabel,
                        viewId = viewId,
                        centerX = rect.centerX(),
                        centerY = rect.centerY()
                    )
                )
            }
        }
    }

    fun replaySteps(steps: List<AccessibilityWatchStep>) {
        cancelReplay()
        if (steps.isEmpty()) return

        replayJob = serviceScope.launch {
            val total = steps.size
            try {
                steps.forEachIndexed { idx, step ->
                    AccessibilityWatchBridge.updateReplayState(
                        ReplayStatusState(
                            isReplaying = true,
                            currentStep = idx + 1,
                            totalSteps = total,
                            statusMessage = "Running step ${idx + 1}/$total: ${step.displayTitle()}"
                        )
                    )
                    delay(step.delaySincePrevMs.coerceIn(500L, 3500L))

                    when (step.actionType) {
                        ObservedUiActionType.APP_SWITCH -> {
                            launchTargetApp(step.packageName)
                            delay(1400L)
                        }
                        ObservedUiActionType.CLICK -> {
                            ensureForegroundApp(step.packageName)
                            val clicked = performSemanticClick(step)
                            if (!clicked && step.centerX > 0 && step.centerY > 0) {
                                dispatchTap(step.centerX.toFloat(), step.centerY.toFloat())
                            }
                            delay(500L)
                        }
                        ObservedUiActionType.INPUT_TEXT -> {
                            ensureForegroundApp(step.packageName)
                            performSemanticTextInput(step)
                            delay(400L)
                        }
                        ObservedUiActionType.SCROLL -> {
                            ensureForegroundApp(step.packageName)
                            if (!performSemanticScroll()) {
                                dispatchScrollSwipe()
                            }
                            delay(500L)
                        }
                    }
                }
                AccessibilityWatchBridge.updateReplayState(
                    ReplayStatusState(
                        isReplaying = false,
                        currentStep = total,
                        totalSteps = total,
                        statusMessage = "Replayed $total step(s) successfully"
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(ACC_TAG, "Replay failed", e)
                AccessibilityWatchBridge.updateReplayState(
                    ReplayStatusState(
                        isReplaying = false,
                        statusMessage = e.localizedMessage ?: "Replay interrupted"
                    )
                )
            }
        }
    }

    fun cancelReplay() {
        replayJob?.cancel()
        replayJob = null
    }

    private fun resolveAppLabel(pkg: String): String {
        return runCatching {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        }.getOrElse { pkg.substringAfterLast('.') }
    }

    private fun launchTargetApp(pkg: String) {
        if (pkg.isBlank()) return
        val launchIntent = packageManager.getLaunchIntentForPackage(pkg) ?: return
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(launchIntent) }
    }

    private suspend fun ensureForegroundApp(targetPkg: String) {
        if (targetPkg.isBlank()) return
        val activePkg = rootInActiveWindow?.packageName?.toString()
        if (activePkg != targetPkg) {
            launchTargetApp(targetPkg)
            delay(1200L)
        }
    }

    private fun performSemanticClick(step: AccessibilityWatchStep): Boolean {
        val root = rootInActiveWindow ?: return false
        val candidates = mutableListOf<AccessibilityNodeInfo>()

        if (step.viewId.isNotBlank()) {
            candidates += root.findAccessibilityNodeInfosByViewId(step.viewId)
        }
        if (candidates.isEmpty() && step.nodeText.isNotBlank()) {
            candidates += root.findAccessibilityNodeInfosByText(step.nodeText)
        }

        for (node in candidates) {
            var current: AccessibilityNodeInfo? = node
            while (current != null) {
                if (current.isClickable) {
                    if (current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        return true
                    }
                }
                current = current.parent
            }
        }
        if (step.contentDesc.isNotBlank()) {
            val byDesc = findNodeByContentDescription(root, step.contentDesc)
            var current: AccessibilityNodeInfo? = byDesc
            while (current != null) {
                if (current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
                current = current.parent
            }
        }
        return false
    }

    private fun performSemanticTextInput(step: AccessibilityWatchStep): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = (if (step.viewId.isNotBlank()) {
            root.findAccessibilityNodeInfosByViewId(step.viewId).firstOrNull { it.isEditable }
        } else null) ?: findFocusedOrEditableNode(root) ?: return false

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, step.inputText)
        }
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun performSemanticScroll(): Boolean {
        val root = rootInActiveWindow ?: return false
        val scrollable = findScrollableNode(root) ?: return false
        return scrollable.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
    }

    private fun findNodeByContentDescription(root: AccessibilityNodeInfo, desc: String): AccessibilityNodeInfo? {
        if (root.contentDescription?.toString()?.equals(desc, ignoreCase = true) == true) {
            return root
        }
        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            val match = findNodeByContentDescription(child, desc)
            if (match != null) return match
        }
        return null
    }

    private fun findFocusedOrEditableNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (root.isEditable && root.isFocused) return root
        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            val match = findFocusedOrEditableNode(child)
            if (match != null) return match
        }
        if (root.isEditable) return root
        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            if (child.isEditable) return child
        }
        return null
    }

    private fun findScrollableNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (root.isScrollable) return root
        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            val match = findScrollableNode(child)
            if (match != null) return match
        }
        return null
    }

    private fun dispatchTap(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 80L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    private fun dispatchScrollSwipe() {
        val dm = resources.displayMetrics
        val startX = dm.widthPixels * 0.5f
        val startY = dm.heightPixels * 0.7f
        val endY = dm.heightPixels * 0.3f
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(startX, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 280L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }
}
