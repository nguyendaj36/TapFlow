package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.example.data.ActionType
import com.example.data.AppLanguage
import com.example.data.AutomationProfileWithSteps
import com.example.data.AutomationRepository
import com.example.data.AutomationStepEntity
import com.example.data.RepeatMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.math.hypot
import kotlin.random.Random

class AutoTapAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var repository: AutomationRepository
    private var overlayManager: AutoTapOverlayManager? = null
    private var executionJob: Job? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        repository = AutomationRepository.getInstance(applicationContext)
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        overlayManager = AutoTapOverlayManager(
            context = this,
            windowManager = wm,
            repository = repository,
            scope = serviceScope,
            dispatchGestureThrough = { gesture, durationMs ->
                dispatchBuiltGesture(gesture, durationMs)
            },
            dispatchGlobalAction = { actionId ->
                performGlobalAction(actionId)
            },
        )
        AutomationBridge.setServiceConnected(true)

        serviceScope.launch {
            AutomationBridge.commands.collect { command ->
                when (command) {
                    ServiceCommand.ShowOverlay -> overlayManager?.showOverlay()
                    ServiceCommand.HideOverlay -> {
                        stopAutomation()
                        overlayManager?.hideOverlay()
                    }
                    ServiceCommand.StartExecution -> startAutomation()
                    ServiceCommand.StopExecution -> stopAutomation()
                    ServiceCommand.ToggleExecution -> {
                        if (AutomationBridge.isRunning.value) stopAutomation() else startAutomation()
                    }
                    ServiceCommand.RefreshOverlayMarkers -> overlayManager?.refreshMarkers()
                    ServiceCommand.StartRecording -> {
                        stopAutomation()
                        overlayManager?.startRecording()
                    }
                    ServiceCommand.StopRecording -> {
                        overlayManager?.stopRecording()
                    }
                    ServiceCommand.ToggleRecording -> {
                        if (AutomationBridge.isRecording.value) {
                            overlayManager?.stopRecording()
                        } else {
                            stopAutomation()
                            overlayManager?.startRecording()
                        }
                    }
                }
            }
        }

        serviceScope.launch {
            AutomationBridge.isRunning.collectLatest { running ->
                overlayManager?.updateRunningState(
                    isRunning = running,
                    activeStepIndex = AutomationBridge.activeStepIndex.value,
                )
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // No screen content inspection needed; gestures are triggered solely by user configuration.
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlayManager?.onConfigurationChanged()
    }

    override fun onInterrupt() {
        stopAutomation()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        stopAutomation()
        overlayManager?.hideOverlay()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        stopAutomation()
        overlayManager?.hideOverlay()
        AutomationBridge.setServiceConnected(false)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        stopAutomation()
        overlayManager?.hideOverlay()
        AutomationBridge.setServiceConnected(false)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startAutomation() {
        if (AutomationBridge.isRecording.value) return
        if (executionJob?.isActive == true) return
        val profileWithSteps = AutomationBridge.activeProfile.value ?: return
        if (profileWithSteps.steps.isEmpty()) return

        AutomationBridge.setRunning(true)
        val overlayTouchabilityChanged = overlayManager?.updateRunningState(
            isRunning = true,
            activeStepIndex = -1,
        ) ?: false

        executionJob = serviceScope.launch {
            try {
                // Wait for WindowManager/InputDispatcher to commit FLAG_NOT_TOUCHABLE on overlay
                // windows and clear the physical touch transition from pressing Play.
                delay(initialExecutionSettleMs(overlayTouchabilityChanged))
                if (isActive && AutomationBridge.isRunning.value) {
                    runProfileLoop(profileWithSteps)
                }
            } finally {
                AutomationBridge.setRunning(false)
                overlayManager?.updateRunningState(
                    isRunning = false,
                    activeStepIndex = -1,
                )
            }
        }
    }

    private fun stopAutomation() {
        executionJob?.cancel()
        executionJob = null
        AutomationBridge.setRunning(false)
        overlayManager?.updateRunningState(
            isRunning = false,
            activeStepIndex = -1,
        )
    }

    private suspend fun CoroutineScope.runProfileLoop(profileWithSteps: AutomationProfileWithSteps) {
        val startTimeMs = System.currentTimeMillis()
        var cycle = 0

        while (isActive && AutomationBridge.isRunning.value) {
            val latest = AutomationBridge.activeProfile.value ?: profileWithSteps
            val profile = latest.profile
            val steps = latest.steps
            if (steps.isEmpty()) break

            when (profile.repeatMode) {
                RepeatMode.COUNT -> if (cycle >= profile.repeatCount.coerceAtLeast(1)) break
                RepeatMode.DURATION_SECONDS -> {
                    val elapsedMs = System.currentTimeMillis() - startTimeMs
                    if (elapsedMs >= profile.durationSeconds.coerceAtLeast(1) * 1000L) break
                }
                RepeatMode.INFINITE -> Unit
            }

            cycle++

            for ((index, step) in steps.withIndex()) {
                if (!isActive || !AutomationBridge.isRunning.value) break

                val currentProfile = AutomationBridge.activeProfile.value?.profile ?: profile
                if (currentProfile.repeatMode == RepeatMode.DURATION_SECONDS) {
                    val elapsedMs = System.currentTimeMillis() - startTimeMs
                    if (elapsedMs >= currentProfile.durationSeconds.coerceAtLeast(1) * 1000L) break
                }

                AutomationBridge.setActiveStepIndex(index)
                overlayManager?.updateRunningState(
                    isRunning = true,
                    activeStepIndex = index,
                )

                var outcome = executeSingleStep(step, currentProfile.randomOffsetPx)
                if (outcome == StepOutcome.FAILED && isActive && AutomationBridge.isRunning.value) {
                    // Retry once after a brief settle if InputDispatcher cancelled/rejected the gesture
                    // (common on early steps right after overlay flag updates on Android 12-15).
                    delay(GESTURE_RETRY_DELAY_MS)
                    if (isActive && AutomationBridge.isRunning.value) {
                        outcome = executeSingleStep(step, currentProfile.randomOffsetPx)
                    }
                }
                if (outcome == StepOutcome.HIT_CONTROL_BAR) {
                    handleControlBarCollision(index)
                    return
                }

                if (outcome == StepOutcome.SUCCESS && AutomationBridge.hapticEnabled.value) {
                    pulseHaptic()
                }

                val extraDelay = if (currentProfile.randomDelayMaxMs > 0) {
                    Random.nextLong(0L, currentProfile.randomDelayMaxMs.toLong() + 1L)
                } else {
                    0L
                }
                val waitMs = (step.delayAfterMs + extraDelay).coerceAtLeast(30L)
                delay(waitMs)
            }
        }
    }

    private enum class StepOutcome {
        SUCCESS,
        FAILED,
        HIT_CONTROL_BAR,
    }

    private fun handleControlBarCollision(stepIndex: Int) {
        val lang = AutomationBridge.language.value
        val warningMsg = if (lang == AppLanguage.EN) {
            "Step #${stepIndex + 1} hit the floating bar — automation force-stopped."
        } else {
            "Cảnh báo: Điểm #${stepIndex + 1} chạm vào thanh nổi — đã cưỡng ép dừng."
        }
        overlayManager?.showCollisionWarning(stepIndex)
        AutomationBridge.emitWarning(warningMsg)
        pulseWarningHaptic()
        AutomationBridge.setRunning(false)
        executionJob = null
    }

    private fun hitsControlBar(x: Float, y: Float): Boolean {
        val bounds = overlayManager?.getControlBarScreenBounds() ?: return false
        return bounds.contains(x, y)
    }

    private fun swipeHitsControlBar(sx: Float, sy: Float, ex: Float, ey: Float): Boolean {
        val bounds: RectF = overlayManager?.getControlBarScreenBounds() ?: return false
        val samples = 20
        for (i in 0..samples) {
            val t = i / samples.toFloat()
            val px = sx + (ex - sx) * t
            val py = sy + (ey - sy) * t
            if (bounds.contains(px, py)) return true
        }
        return false
    }

    private fun polylineHitsControlBar(points: List<Pair<Float, Float>>): Boolean {
        val bounds: RectF = overlayManager?.getControlBarScreenBounds() ?: return false
        for (i in 0 until points.lastIndex) {
            val (sx, sy) = points[i]
            val (ex, ey) = points[i + 1]
            val dist = hypot(ex - sx, ey - sy)
            val subSamples = (dist / 24f).toInt().coerceIn(6, 32)
            for (k in 0..subSamples) {
                val t = k / subSamples.toFloat()
                val px = sx + (ex - sx) * t
                val py = sy + (ey - sy) * t
                if (bounds.contains(px, py)) return true
            }
        }
        return false
    }

    private suspend fun executeSingleStep(
        step: AutomationStepEntity,
        randomOffsetPx: Int,
    ): StepOutcome {
        return when (step.actionType) {
            ActionType.TAP -> {
                val (tx, ty) = jitterPoint(step.x, step.y, randomOffsetPx)
                if (hitsControlBar(tx, ty)) return StepOutcome.HIT_CONTROL_BAR
                val path = Path().apply { moveTo(tx, ty) }
                val duration = step.holdDurationMs.coerceIn(20L, 1000L)
                if (dispatchPathGesture(path, duration)) StepOutcome.SUCCESS else StepOutcome.FAILED
            }

            ActionType.LONG_PRESS -> {
                val (tx, ty) = jitterPoint(step.x, step.y, randomOffsetPx)
                if (hitsControlBar(tx, ty)) return StepOutcome.HIT_CONTROL_BAR
                val path = Path().apply { moveTo(tx, ty) }
                val duration = step.holdDurationMs.coerceIn(100L, 60000L)
                if (dispatchPathGesture(path, duration)) StepOutcome.SUCCESS else StepOutcome.FAILED
            }

            ActionType.SWIPE -> {
                val poly = step.decodePathPoints()
                if (poly.size >= 2) {
                    val (dx, dy) = if (randomOffsetPx > 0) {
                        Random.nextInt(-randomOffsetPx, randomOffsetPx + 1).toFloat() to
                            Random.nextInt(-randomOffsetPx, randomOffsetPx + 1).toFloat()
                    } else {
                        0f to 0f
                    }
                    val shifted = poly.map { (px, py) ->
                        (px + dx).coerceAtLeast(1f) to (py + dy).coerceAtLeast(1f)
                    }
                    if (polylineHitsControlBar(shifted)) return StepOutcome.HIT_CONTROL_BAR
                    val path = Path().apply {
                        var lastX = shifted[0].first
                        var lastY = shifted[0].second
                        moveTo(lastX, lastY)
                        for (i in 1 until shifted.size) {
                            val nx = shifted[i].first
                            val ny = shifted[i].second
                            if (nx != lastX || ny != lastY) {
                                lineTo(nx, ny)
                                lastX = nx
                                lastY = ny
                            }
                        }
                    }
                    val duration = step.holdDurationMs.coerceIn(40L, 60000L)
                    if (dispatchPathGesture(path, duration)) StepOutcome.SUCCESS else StepOutcome.FAILED
                } else {
                    val (sx, sy) = jitterPoint(step.x, step.y, randomOffsetPx)
                    val (ex, ey) = jitterPoint(step.endX, step.endY, randomOffsetPx)
                    if (swipeHitsControlBar(sx, sy, ex, ey)) return StepOutcome.HIT_CONTROL_BAR
                    val path = Path().apply {
                        moveTo(sx, sy)
                        lineTo(ex, ey)
                    }
                    val duration = step.holdDurationMs.coerceIn(40L, 60000L)
                    if (dispatchPathGesture(path, duration)) StepOutcome.SUCCESS else StepOutcome.FAILED
                }
            }

            ActionType.MULTI_TOUCH -> {
                val strokes = step.decodeMultiStrokes()
                if (strokes.isEmpty()) {
                    val (tx, ty) = jitterPoint(step.x, step.y, randomOffsetPx)
                    if (hitsControlBar(tx, ty)) return StepOutcome.HIT_CONTROL_BAR
                    val path = Path().apply { moveTo(tx, ty) }
                    if (dispatchPathGesture(path, step.holdDurationMs.coerceIn(25L, 60000L))) {
                        StepOutcome.SUCCESS
                    } else {
                        StepOutcome.FAILED
                    }
                } else {
                    val (dx, dy) = if (randomOffsetPx > 0) {
                        Random.nextInt(-randomOffsetPx, randomOffsetPx + 1).toFloat() to
                            Random.nextInt(-randomOffsetPx, randomOffsetPx + 1).toFloat()
                    } else {
                        0f to 0f
                    }
                    val maxStrokes = GestureDescription.getMaxStrokeCount().coerceIn(2, 10)
                    val builder = GestureDescription.Builder()
                    var added = 0
                    var maxEndMs = 25L
                    for (stroke in strokes.take(maxStrokes)) {
                        val shifted = stroke.points.map { (px, py) ->
                            (px + dx).coerceAtLeast(1f) to (py + dy).coerceAtLeast(1f)
                        }
                        if (shifted.isEmpty()) continue
                        if (shifted.size == 1) {
                            if (hitsControlBar(shifted[0].first, shifted[0].second)) {
                                return StepOutcome.HIT_CONTROL_BAR
                            }
                        } else if (polylineHitsControlBar(shifted)) {
                            return StepOutcome.HIT_CONTROL_BAR
                        }
                        val path = Path().apply {
                            moveTo(shifted[0].first, shifted[0].second)
                            var lastX = shifted[0].first
                            var lastY = shifted[0].second
                            for (i in 1 until shifted.size) {
                                val nx = shifted[i].first
                                val ny = shifted[i].second
                                if (nx != lastX || ny != lastY) {
                                    lineTo(nx, ny)
                                    lastX = nx
                                    lastY = ny
                                }
                            }
                        }
                        val startMs = stroke.startOffsetMs.coerceIn(0L, 59900L)
                        val durMs = stroke.durationMs.coerceIn(25L, (60000L - startMs).coerceAtLeast(25L))
                        if (startMs + durMs > maxEndMs) maxEndMs = startMs + durMs
                        builder.addStroke(GestureDescription.StrokeDescription(path, startMs, durMs))
                        added++
                    }
                    if (added == 0) {
                        StepOutcome.FAILED
                    } else if (dispatchBuiltGesture(builder.build(), maxEndMs)) {
                        StepOutcome.SUCCESS
                    } else {
                        StepOutcome.FAILED
                    }
                }
            }

            ActionType.KEY_BACK ->
                if (performGlobalAction(GLOBAL_ACTION_BACK)) StepOutcome.SUCCESS else StepOutcome.FAILED
            ActionType.KEY_HOME ->
                if (performGlobalAction(GLOBAL_ACTION_HOME)) StepOutcome.SUCCESS else StepOutcome.FAILED
            ActionType.KEY_RECENTS ->
                if (performGlobalAction(GLOBAL_ACTION_RECENTS)) StepOutcome.SUCCESS else StepOutcome.FAILED
            ActionType.KEY_NOTIFICATIONS ->
                if (performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)) StepOutcome.SUCCESS else StepOutcome.FAILED
        }
    }

    private fun jitterPoint(x: Float, y: Float, maxOffset: Int): Pair<Float, Float> {
        if (maxOffset <= 0) return x.coerceAtLeast(1f) to y.coerceAtLeast(1f)
        val dx = Random.nextInt(-maxOffset, maxOffset + 1).toFloat()
        val dy = Random.nextInt(-maxOffset, maxOffset + 1).toFloat()
        return (x + dx).coerceAtLeast(1f) to (y + dy).coerceAtLeast(1f)
    }

    private suspend fun dispatchPathGesture(path: Path, durationMs: Long): Boolean {
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchBuiltGesture(gesture, durationMs)
    }

    private suspend fun dispatchBuiltGesture(
        gesture: GestureDescription,
        expectedDurationMs: Long = 1000L,
    ): Boolean {
        val timeoutMs = (expectedDurationMs.coerceAtLeast(50L) + 2500L).coerceAtMost(65000L)
        return withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val dispatched = dispatchGesture(
                    gesture,
                    object : GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            if (cont.isActive) cont.resume(true)
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            if (cont.isActive) cont.resume(false)
                        }
                    },
                    null,
                )
                if (!dispatched && cont.isActive) {
                    cont.resume(false)
                }
            }
        } ?: false
    }

    private fun pulseHaptic() {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() == true) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(12L, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(12L)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun pulseWarningHaptic() {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() == true) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(
                        VibrationEffect.createWaveform(longArrayOf(0L, 70L, 60L, 90L), -1)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(140L)
                }
            }
        } catch (_: Exception) {
        }
    }

    companion object {
        internal const val OVERLAY_COMMIT_SETTLE_MS = 120L
        internal const val PLAY_TRANSITION_SETTLE_MS = 60L
        internal const val GESTURE_RETRY_DELAY_MS = 60L

        internal fun initialExecutionSettleMs(overlayTouchabilityChanged: Boolean): Long {
            return if (overlayTouchabilityChanged) OVERLAY_COMMIT_SETTLE_MS else PLAY_TRANSITION_SETTLE_MS
        }
    }
}
