package com.example.service

import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.example.data.ActionType
import com.example.data.AutomationStepEntity
import com.example.data.RecordedStroke
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.hypot

class ActionRecorderOverlay(
    private val context: Context,
    private val windowManager: WindowManager,
    private val scope: CoroutineScope,
    private val dispatchGestureThrough: suspend (GestureDescription, Long) -> Boolean,
    private val onStepCountChanged: (Int) -> Unit,
) {
    private val density = context.resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    private var overlayView: RecorderCanvasView? = null
    private var overlayParams: WindowManager.LayoutParams? = null

    var isRecording: Boolean = false
        private set

    var isPassThroughPaused: Boolean = false
        private set

    private var isForwardingGesture: Boolean = false
    private var forwardJob: Job? = null
    private var recordingSessionId: Long = 0L

    private val recordedSteps = mutableListOf<AutomationStepEntity>()
    private var recordingStartUptimeMs: Long = 0L
    private var lastActionEndUptimeMs: Long = 0L

    private class MutableStroke(
        val pointerId: Int,
        val startTimeMs: Long,
        val startRawX: Float,
        val startRawY: Float,
    ) {
        var endTimeMs: Long = startTimeMs
        var maxDisp: Float = 0f
        val rawPoints = mutableListOf(startRawX to startRawY)
    }

    private var screenWidth: Int = 1
    private var screenHeight: Int = 1

    fun attach(screenW: Int, screenH: Int) {
        screenWidth = screenW.coerceAtLeast(1)
        screenHeight = screenH.coerceAtLeast(1)
        if (overlayView != null) {
            resize(screenWidth, screenHeight)
            return
        }
        val view = RecorderCanvasView(context).apply {
            visibility = View.GONE
        }
        val params = WindowManager.LayoutParams(
            1,
            1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            baseFlags() or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        setupTouchListener(view)
        windowManager.addView(view, params)
        overlayView = view
        overlayParams = params
    }

    fun resize(screenW: Int, screenH: Int) {
        screenWidth = screenW.coerceAtLeast(1)
        screenHeight = screenH.coerceAtLeast(1)
        val view = overlayView ?: return
        val params = overlayParams ?: return
        if (!isRecording) return
        val targetW = if (isPassThroughPaused) 1 else screenWidth
        val targetH = if (isPassThroughPaused) 1 else screenHeight
        if (params.width != targetW || params.height != targetH || params.x != 0 || params.y != 0) {
            params.width = targetW
            params.height = targetH
            params.x = 0
            params.y = 0
            safeUpdateView(view, params)
        }
    }

    fun detach() {
        recordingSessionId++
        isRecording = false
        isPassThroughPaused = false
        isForwardingGesture = false
        forwardJob?.cancel()
        forwardJob = null
        recordedSteps.clear()
        recordingStartUptimeMs = 0L
        lastActionEndUptimeMs = 0L
        overlayView?.let { v ->
            safeRemoveView(v)
        }
        overlayView = null
        overlayParams = null
    }

    fun startRecording() {
        val view = overlayView ?: return
        val params = overlayParams ?: return
        recordingSessionId++
        forwardJob?.cancel()
        forwardJob = null
        isForwardingGesture = false
        isPassThroughPaused = false
        recordedSteps.clear()
        recordingStartUptimeMs = SystemClock.uptimeMillis()
        lastActionEndUptimeMs = 0L
        isRecording = true
        onStepCountChanged(0)

        view.visibility = View.VISIBLE
        params.width = screenWidth
        params.height = screenHeight
        params.flags = baseFlags()
        safeUpdateView(view, params)
    }

    fun setPassThroughPaused(paused: Boolean) {
        if (!isRecording) return
        isPassThroughPaused = paused
        val view = overlayView ?: return
        val params = overlayParams ?: return
        val shouldUntouchable = paused || isForwardingGesture
        params.width = if (paused) 1 else screenWidth
        params.height = if (paused) 1 else screenHeight
        params.flags = baseFlags() or if (shouldUntouchable) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0
        safeUpdateView(view, params)
    }

    fun recordSystemKey(actionType: ActionType) {
        if (!isRecording) return
        val now = SystemClock.uptimeMillis()
        updatePreviousStepDelay(now)
        val newIndex = recordedSteps.size
        recordedSteps.add(
            AutomationStepEntity(
                profileId = 0L,
                orderIndex = newIndex,
                actionType = actionType,
                label = actionType.displayName,
                holdDurationMs = 50L,
                delayAfterMs = 300L,
            )
        )
        lastActionEndUptimeMs = now
        onStepCountChanged(recordedSteps.size)
    }

    fun stopRecording(): Pair<List<AutomationStepEntity>, Long> {
        val stopUptimeMs = SystemClock.uptimeMillis()
        val totalElapsedMs = if (recordingStartUptimeMs > 0L) {
            (stopUptimeMs - recordingStartUptimeMs).coerceAtLeast(0L)
        } else {
            0L
        }
        recordingSessionId++
        isRecording = false
        isPassThroughPaused = false
        isForwardingGesture = false
        forwardJob?.cancel()
        forwardJob = null

        val view = overlayView
        val params = overlayParams
        if (view != null && params != null) {
            view.visibility = View.GONE
            params.width = 1
            params.height = 1
            params.flags = baseFlags() or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            safeUpdateView(view, params)
        }

        if (recordedSteps.isNotEmpty() && lastActionEndUptimeMs > 0L) {
            val tailGap = (stopUptimeMs - lastActionEndUptimeMs).coerceIn(80L, 60000L)
            val lastIdx = recordedSteps.lastIndex
            recordedSteps[lastIdx] = recordedSteps[lastIdx].copy(delayAfterMs = tailGap)
        }

        val result = recordedSteps.mapIndexed { idx, step ->
            step.copy(orderIndex = idx)
        }
        recordedSteps.clear()
        recordingStartUptimeMs = 0L
        lastActionEndUptimeMs = 0L
        onStepCountChanged(0)
        return result to totalElapsedMs
    }

    private fun updatePreviousStepDelay(nextStartUptimeMs: Long) {
        if (recordedSteps.isNotEmpty() && lastActionEndUptimeMs > 0L) {
            val gap = (nextStartUptimeMs - lastActionEndUptimeMs).coerceIn(30L, 60000L)
            val lastIdx = recordedSteps.lastIndex
            recordedSteps[lastIdx] = recordedSteps[lastIdx].copy(delayAfterMs = gap)
        }
    }

    private fun deduplicatePoints(points: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        if (points.size <= 1) return points
        val out = mutableListOf(points[0])
        for (i in 1 until points.size) {
            val prev = out.last()
            val cur = points[i]
            if (hypot(cur.first - prev.first, cur.second - prev.second) >= 0.5f) {
                out.add(cur)
            }
        }
        return out
    }

    private fun buildForwardGesture(step: AutomationStepEntity): Pair<GestureDescription, Long>? {
        val builder = GestureDescription.Builder()
        return when (step.actionType) {
            ActionType.TAP -> {
                val dur = step.holdDurationMs.coerceIn(30L, 55L)
                val path = Path().apply {
                    moveTo(step.x.coerceAtLeast(1f), step.y.coerceAtLeast(1f))
                }
                builder.addStroke(GestureDescription.StrokeDescription(path, 0L, dur))
                builder.build() to dur
            }

            ActionType.LONG_PRESS -> {
                val dur = step.holdDurationMs.coerceIn(100L, 60000L)
                val path = Path().apply {
                    moveTo(step.x.coerceAtLeast(1f), step.y.coerceAtLeast(1f))
                }
                builder.addStroke(GestureDescription.StrokeDescription(path, 0L, dur))
                builder.build() to dur
            }

            ActionType.SWIPE -> {
                val dur = step.holdDurationMs.coerceIn(40L, 60000L)
                val poly = step.decodePathPoints()
                val path = Path()
                if (poly.size >= 2) {
                    var lx = poly[0].first.coerceAtLeast(1f)
                    var ly = poly[0].second.coerceAtLeast(1f)
                    path.moveTo(lx, ly)
                    for (i in 1 until poly.size) {
                        val nx = poly[i].first.coerceAtLeast(1f)
                        val ny = poly[i].second.coerceAtLeast(1f)
                        if (nx != lx || ny != ly) {
                            path.lineTo(nx, ny)
                            lx = nx
                            ly = ny
                        }
                    }
                } else {
                    path.moveTo(step.x.coerceAtLeast(1f), step.y.coerceAtLeast(1f))
                    path.lineTo(step.endX.coerceAtLeast(1f), step.endY.coerceAtLeast(1f))
                }
                builder.addStroke(GestureDescription.StrokeDescription(path, 0L, dur))
                builder.build() to dur
            }

            ActionType.MULTI_TOUCH -> {
                val strokes = step.decodeMultiStrokes()
                if (strokes.isEmpty()) return null
                val maxStrokes = GestureDescription.getMaxStrokeCount().coerceIn(2, 10)
                var added = 0
                var maxEndMs = 25L
                for (stroke in strokes.take(maxStrokes)) {
                    if (stroke.points.isEmpty()) continue
                    val path = Path().apply {
                        moveTo(stroke.points[0].first.coerceAtLeast(1f), stroke.points[0].second.coerceAtLeast(1f))
                        var lx = stroke.points[0].first
                        var ly = stroke.points[0].second
                        for (i in 1 until stroke.points.size) {
                            val nx = stroke.points[i].first.coerceAtLeast(1f)
                            val ny = stroke.points[i].second.coerceAtLeast(1f)
                            if (nx != lx || ny != ly) {
                                lineTo(nx, ny)
                                lx = nx
                                ly = ny
                            }
                        }
                    }
                    val startMs = stroke.startOffsetMs.coerceIn(0L, 59900L)
                    val durMs = stroke.durationMs.coerceIn(25L, (60000L - startMs).coerceAtLeast(25L))
                    if (startMs + durMs > maxEndMs) maxEndMs = startMs + durMs
                    builder.addStroke(GestureDescription.StrokeDescription(path, startMs, durMs))
                    added++
                }
                if (added == 0) null else (builder.build() to maxEndMs)
            }

            else -> null
        }
    }

    private fun forwardGestureToUnderlyingApp(step: AutomationStepEntity) {
        val built = buildForwardGesture(step) ?: return
        val (gesture, durationMs) = built
        val view = overlayView ?: return
        val params = overlayParams ?: return
        val mySession = recordingSessionId

        forwardJob?.cancel()
        isForwardingGesture = true
        params.flags = baseFlags() or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        safeUpdateView(view, params)

        forwardJob = scope.launch {
            try {
                // Allow InputDispatcher 2+ frames to commit FLAG_NOT_TOUCHABLE before dispatching
                delay(40L)
                if (recordingSessionId == mySession && isRecording) {
                    val forwarded = withTimeoutOrNull(durationMs + 800L) {
                        dispatchGestureThrough(gesture, durationMs)
                    } ?: false
                    if (!forwarded && recordingSessionId == mySession && isRecording) {
                        delay(45L)
                        if (recordingSessionId == mySession && isRecording) {
                            withTimeoutOrNull(durationMs + 800L) {
                                dispatchGestureThrough(gesture, durationMs)
                            }
                        }
                    }
                }
            } finally {
                if (recordingSessionId == mySession) {
                    isForwardingGesture = false
                    if (isRecording) {
                        lastActionEndUptimeMs = SystemClock.uptimeMillis()
                        if (!isPassThroughPaused) {
                            params.flags = baseFlags()
                            safeUpdateView(view, params)
                        }
                    }
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupTouchListener(view: RecorderCanvasView) {
        val touchSlopPx = dp(16f)
        val stationaryFingerPx = dp(6f)
        val minSampleDistPx = dp(8f)

        var gestureStartUptimeMs = 0L
        val activeStrokes = linkedMapOf<Int, MutableStroke>()
        val completedStrokes = mutableListOf<MutableStroke>()

        view.setOnTouchListener { _, event ->
            if (!isRecording || isPassThroughPaused || isForwardingGesture || event.pointerCount <= 0) {
                return@setOnTouchListener false
            }
            val rawOffsetX = event.rawX - event.getX(0)
            val rawOffsetY = event.rawY - event.getY(0)

            fun rawCoordsAt(pointerIndex: Int): Pair<Float, Float> {
                val rx: Float
                val ry: Float
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    rx = event.getRawX(pointerIndex).coerceAtLeast(1f)
                    ry = event.getRawY(pointerIndex).coerceAtLeast(1f)
                } else {
                    rx = (event.getX(pointerIndex) + rawOffsetX).coerceAtLeast(1f)
                    ry = (event.getY(pointerIndex) + rawOffsetY).coerceAtLeast(1f)
                }
                return rx to ry
            }

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val now = SystemClock.uptimeMillis()
                    gestureStartUptimeMs = now
                    activeStrokes.clear()
                    completedStrokes.clear()

                    val pid = event.getPointerId(0)
                    val raw = rawCoordsAt(0)
                    activeStrokes[pid] = MutableStroke(
                        pointerId = pid,
                        startTimeMs = now,
                        startRawX = raw.first,
                        startRawY = raw.second,
                    )
                    true
                }

                MotionEvent.ACTION_POINTER_DOWN -> {
                    val now = SystemClock.uptimeMillis()
                    val idx = event.actionIndex
                    val pid = event.getPointerId(idx)
                    val raw = rawCoordsAt(idx)
                    activeStrokes[pid] = MutableStroke(
                        pointerId = pid,
                        startTimeMs = now,
                        startRawX = raw.first,
                        startRawY = raw.second,
                    )
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val now = SystemClock.uptimeMillis()
                    for (i in 0 until event.pointerCount) {
                        val pid = event.getPointerId(i)
                        val stroke = activeStrokes[pid] ?: continue
                        val raw = rawCoordsAt(i)
                        stroke.endTimeMs = now
                        val disp = hypot(raw.first - stroke.startRawX, raw.second - stroke.startRawY)
                        if (disp > stroke.maxDisp) stroke.maxDisp = disp

                        val lastRaw = stroke.rawPoints.lastOrNull()
                        val stepDist = if (lastRaw != null) {
                            hypot(raw.first - lastRaw.first, raw.second - lastRaw.second)
                        } else {
                            minSampleDistPx
                        }
                        if (stepDist >= minSampleDistPx && stroke.rawPoints.size < 64) {
                            stroke.rawPoints.add(raw)
                        }
                    }
                    true
                }

                MotionEvent.ACTION_POINTER_UP -> {
                    val now = SystemClock.uptimeMillis()
                    val idx = event.actionIndex
                    val pid = event.getPointerId(idx)
                    val stroke = activeStrokes.remove(pid)
                    if (stroke != null) {
                        val raw = rawCoordsAt(idx)
                        stroke.endTimeMs = now
                        val disp = hypot(raw.first - stroke.startRawX, raw.second - stroke.startRawY)
                        if (disp > stroke.maxDisp) stroke.maxDisp = disp
                        if (stroke.rawPoints.lastOrNull() != raw) {
                            stroke.rawPoints.add(raw)
                        }
                        completedStrokes.add(stroke)
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val upUptimeMs = SystemClock.uptimeMillis()
                    activeStrokes.values.forEach { stroke ->
                        val idx = event.findPointerIndex(stroke.pointerId)
                        if (idx >= 0) {
                            val raw = rawCoordsAt(idx)
                            val disp = hypot(raw.first - stroke.startRawX, raw.second - stroke.startRawY)
                            if (disp > stroke.maxDisp) stroke.maxDisp = disp
                            if (stroke.rawPoints.lastOrNull() != raw) {
                                stroke.rawPoints.add(raw)
                            }
                        }
                        stroke.endTimeMs = upUptimeMs
                        completedStrokes.add(stroke)
                    }
                    activeStrokes.clear()

                    if (completedStrokes.isEmpty()) {
                        return@setOnTouchListener true
                    }

                    updatePreviousStepDelay(gestureStartUptimeMs)
                    val stepIndex = recordedSteps.size
                    val recordedStep: AutomationStepEntity

                    if (completedStrokes.size == 1) {
                        val s = completedStrokes.first()
                        val holdDurationMs = (s.endTimeMs - s.startTimeMs).coerceAtLeast(25L)

                        if (s.maxDisp < touchSlopPx) {
                            val isHold = holdDurationMs >= 380L
                            val clampedHold = if (isHold) {
                                holdDurationMs.coerceIn(380L, 60000L)
                            } else {
                                holdDurationMs.coerceIn(25L, 379L)
                            }
                            recordedStep = AutomationStepEntity(
                                profileId = 0L,
                                orderIndex = stepIndex,
                                actionType = if (isHold) ActionType.LONG_PRESS else ActionType.TAP,
                                label = if (isHold) "Hold ${stepIndex + 1}" else "Tap ${stepIndex + 1}",
                                x = s.startRawX,
                                y = s.startRawY,
                                holdDurationMs = clampedHold,
                                delayAfterMs = 200L,
                            )
                        } else {
                            val ptsCopy = deduplicatePoints(s.rawPoints)
                            val clampedSwipe = holdDurationMs.coerceIn(40L, 60000L)
                            recordedStep = AutomationStepEntity(
                                profileId = 0L,
                                orderIndex = stepIndex,
                                actionType = ActionType.SWIPE,
                                label = "Swipe ${stepIndex + 1}",
                                x = ptsCopy.first().first,
                                y = ptsCopy.first().second,
                                endX = ptsCopy.last().first,
                                endY = ptsCopy.last().second,
                                holdDurationMs = clampedSwipe,
                                delayAfterMs = 200L,
                                pathPoints = AutomationStepEntity.encodePathPoints(ptsCopy),
                            )
                        }
                    } else {
                        val maxStrokes = GestureDescription.getMaxStrokeCount().coerceIn(2, 10)
                        val selectedStrokes = completedStrokes.take(maxStrokes)
                        val recordedStrokes = selectedStrokes.map { s ->
                            val startOff = (s.startTimeMs - gestureStartUptimeMs).coerceIn(0L, 59900L)
                            val dur = (s.endTimeMs - s.startTimeMs).coerceIn(25L, (60000L - startOff).coerceAtLeast(25L))
                            val pts = if (s.maxDisp < stationaryFingerPx) {
                                listOf(s.startRawX to s.startRawY)
                            } else {
                                deduplicatePoints(s.rawPoints)
                            }
                            RecordedStroke(
                                startOffsetMs = startOff,
                                durationMs = dur,
                                points = pts,
                            )
                        }
                        val totalDurationMs = recordedStrokes
                            .maxOf { it.startOffsetMs + it.durationMs }
                            .coerceIn(40L, 60000L)

                        val firstStart = recordedStrokes.first().points.first()
                        val secondStart = recordedStrokes[1].points.first()
                        recordedStep = AutomationStepEntity(
                            profileId = 0L,
                            orderIndex = stepIndex,
                            actionType = ActionType.MULTI_TOUCH,
                            label = "${recordedStrokes.size}F ${stepIndex + 1}",
                            x = firstStart.first,
                            y = firstStart.second,
                            endX = secondStart.first,
                            endY = secondStart.second,
                            holdDurationMs = totalDurationMs,
                            delayAfterMs = 200L,
                            pathPoints = AutomationStepEntity.encodeMultiStrokes(recordedStrokes),
                        )
                    }

                    recordedSteps.add(recordedStep)
                    lastActionEndUptimeMs = upUptimeMs
                    onStepCountChanged(recordedSteps.size)
                    completedStrokes.clear()
                    forwardGestureToUnderlyingApp(recordedStep)
                    true
                }

                else -> false
            }
        }
    }

    private fun baseFlags(): Int {
        return WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
    }

    private fun safeRemoveView(view: View) {
        try {
            windowManager.removeViewImmediate(view)
        } catch (_: Exception) {
            try {
                windowManager.removeView(view)
            } catch (_: Exception) {
            }
        }
    }

    private fun safeUpdateView(view: View, params: WindowManager.LayoutParams) {
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: Exception) {
        }
    }
}

private class RecorderCanvasView(
    context: Context,
) : View(context) {
    init {
        setWillNotDraw(true)
    }
}
