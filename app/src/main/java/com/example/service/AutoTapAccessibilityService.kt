package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.example.data.ActionType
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
import kotlin.coroutines.resume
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

    override fun onInterrupt() {
        stopAutomation()
    }

    override fun onDestroy() {
        stopAutomation()
        overlayManager?.hideOverlay()
        AutomationBridge.setServiceConnected(false)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startAutomation() {
        if (executionJob?.isActive == true) return
        val profileWithSteps = AutomationBridge.activeProfile.value ?: return
        if (profileWithSteps.steps.isEmpty()) return

        AutomationBridge.setRunning(true)

        executionJob = serviceScope.launch {
            try {
                runProfileLoop(profileWithSteps)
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
        val profile = profileWithSteps.profile
        val startTimeMs = System.currentTimeMillis()
        var cycle = 0

        while (isActive && AutomationBridge.isRunning.value) {
            val steps = AutomationBridge.activeProfile.value?.steps ?: profileWithSteps.steps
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

                if (profile.repeatMode == RepeatMode.DURATION_SECONDS) {
                    val elapsedMs = System.currentTimeMillis() - startTimeMs
                    if (elapsedMs >= profile.durationSeconds.coerceAtLeast(1) * 1000L) break
                }

                AutomationBridge.setActiveStepIndex(index)
                overlayManager?.updateRunningState(
                    isRunning = true,
                    activeStepIndex = index,
                )

                val outcome = executeSingleStep(step, profile.randomOffsetPx)
                if (outcome == StepOutcome.HIT_CONTROL_BAR) {
                    handleControlBarCollision(index)
                    return
                }

                if (outcome == StepOutcome.SUCCESS && AutomationBridge.hapticEnabled.value) {
                    pulseHaptic()
                }

                val extraDelay = if (profile.randomDelayMaxMs > 0) {
                    Random.nextLong(0L, profile.randomDelayMaxMs.toLong() + 1L)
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
        val warningMsg = if (lang == com.example.data.AppLanguage.EN) {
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

    private suspend fun executeSingleStep(
        step: AutomationStepEntity,
        randomOffsetPx: Int,
    ): StepOutcome {
        return when (step.actionType) {
            ActionType.TAP -> {
                val (tx, ty) = jitterPoint(step.x, step.y, randomOffsetPx)
                if (hitsControlBar(tx, ty)) return StepOutcome.HIT_CONTROL_BAR
                val path = Path().apply { moveTo(tx, ty) }
                val duration = step.holdDurationMs.coerceIn(30L, 400L)
                if (dispatchPathGesture(path, duration)) StepOutcome.SUCCESS else StepOutcome.FAILED
            }

            ActionType.LONG_PRESS -> {
                val (tx, ty) = jitterPoint(step.x, step.y, randomOffsetPx)
                if (hitsControlBar(tx, ty)) return StepOutcome.HIT_CONTROL_BAR
                val path = Path().apply { moveTo(tx, ty) }
                val duration = step.holdDurationMs.coerceIn(300L, 5000L)
                if (dispatchPathGesture(path, duration)) StepOutcome.SUCCESS else StepOutcome.FAILED
            }

            ActionType.SWIPE -> {
                val (sx, sy) = jitterPoint(step.x, step.y, randomOffsetPx)
                val (ex, ey) = jitterPoint(step.endX, step.endY, randomOffsetPx)
                if (swipeHitsControlBar(sx, sy, ex, ey)) return StepOutcome.HIT_CONTROL_BAR
                val path = Path().apply {
                    moveTo(sx, sy)
                    lineTo(ex, ey)
                }
                val duration = step.holdDurationMs.coerceIn(150L, 3000L)
                if (dispatchPathGesture(path, duration)) StepOutcome.SUCCESS else StepOutcome.FAILED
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
        return suspendCancellableCoroutine { cont ->
            val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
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
}
