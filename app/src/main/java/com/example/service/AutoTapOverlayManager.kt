package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.data.ActionType
import com.example.data.AppLanguage
import com.example.data.AutomationProfileEntity
import com.example.data.AutomationProfileWithSteps
import com.example.data.AutomationRepository
import com.example.data.AutomationStepEntity
import com.example.data.ProfileMode
import com.example.data.RepeatMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

class AutoTapOverlayManager(
    private val context: Context,
    private val windowManager: WindowManager,
    private val repository: AutomationRepository,
    private val scope: CoroutineScope,
    private val dispatchGestureThrough: suspend (GestureDescription, Long) -> Boolean,
    private val dispatchGlobalAction: (Int) -> Boolean,
) {
    private val density = context.resources.displayMetrics.density
    private fun dp(value: Float): Int = (value * density).roundToInt()

    private val markerSizePx = dp(46f)
    private val markerHalfPx = markerSizePx / 2

    private var controlBarView: View? = null
    private var controlBarParams: WindowManager.LayoutParams? = null
    private var isCollapsed = false

    private var swipeConnectorView: SwipeConnectorOverlayView? = null
    private var swipeConnectorParams: WindowManager.LayoutParams? = null
    private var recorderOverlay: ActionRecorderOverlay? = null
    private var stepPopupView: View? = null
    private var loopPopupView: View? = null
    private var saveToastView: View? = null
    private var saveToastJob: Job? = null
    private var warningBannerView: View? = null
    private var warningBannerJob: Job? = null
    private var barFlashJob: Job? = null
    private var recordingTimerJob: Job? = null
    private var recordingStartUptimeMs: Long = 0L

    private var buttonsHost: LinearLayout? = null
    private var lastBarLandscape: Boolean? = null
    private var lastBarRunning: Boolean? = null
    private var lastStyledRunning: Boolean? = null
    private var lastStyledActiveStepIndex: Int? = null

    private var playPauseBtn: TextView? = null
    private var recordBtn: TextView? = null
    private var recordTimerBadge: TextView? = null
    private var passThroughBtn: TextView? = null
    private var recBackBtn: TextView? = null
    private var recHomeBtn: TextView? = null
    private var recRecentsBtn: TextView? = null
    private var addTapBtn: TextView? = null
    private var addSwipeBtn: TextView? = null
    private var removeStepBtn: TextView? = null
    private var loopBtn: TextView? = null
    private var saveBtn: TextView? = null
    private var collapseBtnView: TextView? = null
    private var closeBtnView: TextView? = null
    private var keySummaryRow: LinearLayout? = null

    private data class MarkerEntry(
        val stepIndex: Int,
        val isSwipeEnd: Boolean,
        val view: View,
        val params: WindowManager.LayoutParams,
    )

    private val markerEntries = mutableListOf<MarkerEntry>()

    private fun screenDimensions(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels to dm.heightPixels
        }
    }

    fun showOverlay() {
        if (controlBarView != null) {
            refreshMarkers()
            return
        }
        isCollapsed = false
        val (w, h) = screenDimensions()
        AutomationBridge.ensureDefaultProfileIfEmpty(w / 2f, h / 2f)

        addSwipeConnectorView()
        recorderOverlay = ActionRecorderOverlay(
            context = context,
            windowManager = windowManager,
            scope = scope,
            dispatchGestureThrough = dispatchGestureThrough,
            onStepCountChanged = { count ->
                AutomationBridge.setRecordedStepCount(count)
            },
        ).also { it.attach(w, h) }
        addControlBarView()
        refreshMarkers()
        AutomationBridge.setOverlayVisible(true)
    }

    fun hideOverlay() {
        recordingTimerJob?.cancel()
        recordingTimerJob = null
        recordingStartUptimeMs = 0L
        if (recorderOverlay?.isRecording == true) {
            recorderOverlay?.stopRecording()
        }
        AutomationBridge.setRecording(false, 0)
        recorderOverlay?.detach()
        recorderOverlay = null

        isCollapsed = false
        dismissStepPopup()
        dismissLoopPopup()
        dismissSaveToast()
        dismissWarningBanner()
        barFlashJob?.cancel()
        barFlashJob = null
        removeAllMarkers()
        swipeConnectorView?.let { safeRemoveView(it) }
        swipeConnectorView = null
        swipeConnectorParams = null
        controlBarView?.let { safeRemoveView(it) }
        controlBarView = null
        controlBarParams = null
        buttonsHost = null
        lastBarLandscape = null
        lastBarRunning = null
        lastStyledRunning = null
        lastStyledActiveStepIndex = null
        playPauseBtn = null
        recordBtn = null
        recordTimerBadge = null
        passThroughBtn = null
        recBackBtn = null
        recHomeBtn = null
        recRecentsBtn = null
        addTapBtn = null
        addSwipeBtn = null
        removeStepBtn = null
        loopBtn = null
        saveBtn = null
        collapseBtnView = null
        closeBtnView = null
        keySummaryRow = null
        AutomationBridge.setOverlayVisible(false)
    }

    fun onConfigurationChanged() {
        val (w, h) = screenDimensions()
        recorderOverlay?.resize(w, h)
        val connector = swipeConnectorView
        val connParams = swipeConnectorParams
        if (connector != null && connParams != null && connector.visibility == View.VISIBLE &&
            (connParams.width != w || connParams.height != h)
        ) {
            connParams.width = w
            connParams.height = h
            connParams.x = 0
            connParams.y = 0
            safeUpdateView(connector, connParams)
            connector.requestLayout()
            connector.invalidate()
        }
        val isLandscape = w > h
        if (controlBarView != null && lastBarLandscape != isLandscape) {
            relayoutControlBar(force = true)
        }
        val bar = controlBarView
        val barParams = controlBarParams
        if (bar != null && barParams != null) {
            val estWidth = if (isLandscape) dp(96f) else dp(52f)
            val maxX = (w - bar.width.coerceAtLeast(estWidth)).coerceAtLeast(0)
            val maxY = (h - bar.height.coerceAtLeast(dp(120f))).coerceAtLeast(0)
            val clampedX = barParams.x.coerceIn(0, maxX)
            val clampedY = barParams.y.coerceIn(0, maxY)
            if (clampedX != barParams.x || clampedY != barParams.y) {
                barParams.x = clampedX
                barParams.y = clampedY
                safeUpdateView(bar, barParams)
            }
        }
        markerEntries.forEach { entry ->
            val maxMarkerX = (w - markerHalfPx).coerceAtLeast(0)
            val maxMarkerY = (h - markerHalfPx).coerceAtLeast(0)
            val mx = entry.params.x.coerceIn(-markerHalfPx / 2, maxMarkerX)
            val my = entry.params.y.coerceIn(0, maxMarkerY)
            if (mx != entry.params.x || my != entry.params.y) {
                entry.params.x = mx
                entry.params.y = my
                safeUpdateView(entry.view, entry.params)
            }
        }
    }

    fun startRecording() {
        if (controlBarView == null) {
            showOverlay()
        }
        onConfigurationChanged()
        val recorder = recorderOverlay ?: return
        if (recorder.isRecording) return

        dismissStepPopup()
        dismissLoopPopup()
        dismissSaveToast()
        dismissWarningBanner()

        isCollapsed = false
        collapseBtnView?.text = "▴"
        AutomationBridge.setRecording(true, 0)
        applyRecordingBarState(recording = true)
        applyMarkersState(isRunning = false, activeStepIndex = -1)
        recorder.startRecording()

        recordingStartUptimeMs = SystemClock.uptimeMillis()
        recordTimerBadge?.text = "00:00"
        recordingTimerJob?.cancel()
        recordingTimerJob = scope.launch {
            var lastSec = -1L
            while (isActive && recorder.isRecording) {
                val elapsedMs = (SystemClock.uptimeMillis() - recordingStartUptimeMs).coerceAtLeast(0L)
                val sec = elapsedMs / 1000L
                if (sec != lastSec) {
                    lastSec = sec
                    recordTimerBadge?.text = formatRecordingClock(elapsedMs)
                    AutomationBridge.setRecordingElapsedMs(elapsedMs)
                }
                delay(250L)
            }
        }
    }

    fun stopRecording() {
        val recorder = recorderOverlay ?: return
        if (!recorder.isRecording) return

        recordingTimerJob?.cancel()
        recordingTimerJob = null
        recordingStartUptimeMs = 0L

        val (recordedSteps, totalElapsedMs) = recorder.stopRecording()
        AutomationBridge.setRecording(false, 0)
        applyRecordingBarState(recording = false)

        if (recordedSteps.isNotEmpty()) {
            val (w, h) = screenDimensions()
            val current = AutomationBridge.activeProfile.value ?: AutomationBridge.ensureDefaultProfileIfEmpty(w / 2f, h / 2f)
            val profileId = current.profile.id
            val normalizedSteps = recordedSteps.mapIndexed { idx, s ->
                s.copy(orderIndex = idx, profileId = profileId)
            }
            val cleanProfile = if (current.profile.mode == ProfileMode.ACTION_SIMULATION) {
                current.profile.copy(randomDelayMaxMs = 0, randomOffsetPx = 0)
            } else {
                current.profile
            }
            val updated = current.copy(profile = cleanProfile, rawSteps = normalizedSteps)
            AutomationBridge.setActiveProfile(updated, refreshOverlay = false)
            persistActiveProfile(showConfirmation = false)

            val lang = AutomationBridge.language.value
            val durationText = formatDurationSeconds(totalElapsedMs, lang == AppLanguage.EN)
            val msg = if (lang == AppLanguage.EN) {
                "✓ Recorded $durationText! Press ▶ to replay."
            } else {
                "✓ Đã ghi bản ghi $durationText! Nhấn ▶ để phát lại."
            }
            showSaveToast(msg)
        } else {
            val lang = AutomationBridge.language.value
            val msg = if (lang == AppLanguage.EN) {
                "Recording cancelled (no actions captured)"
            } else {
                "Đã dừng ghi (chưa có hành động nào)"
            }
            showSaveToast(msg)
        }

        refreshMarkers()
    }

    private fun formatRecordingClock(elapsedMs: Long): String {
        val totalSec = (elapsedMs / 1000L).coerceAtLeast(0L)
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return String.format(Locale.US, "%02d:%02d", mins, secs)
    }

    private fun formatDurationSeconds(durationMs: Long, isEn: Boolean): String {
        val secStr = String.format(Locale.US, "%.1f", (durationMs.coerceAtLeast(100L) / 1000.0))
        return if (isEn) "${secStr}s" else "$secStr giây"
    }

    private fun applyRecordingBarState(recording: Boolean) {
        recordBtn?.apply {
            text = if (recording) "■" else "●"
            background = pillDrawable(
                fillColor = if (recording) Color.parseColor("#FF5252") else Color.parseColor("#3B1020"),
                strokeColor = if (recording) Color.parseColor("#FFFFD6DE") else Color.parseColor("#FFFF4D6D"),
                strokeWidthPx = dp(1f),
                cornerRadiusPx = dp(14f).toFloat(),
            )
            setTextColor(if (recording) Color.WHITE else Color.parseColor("#FFFF4D6D"))
        }
        recordTimerBadge?.text = "00:00"
        updatePassThroughButtonUi(paused = false)
        relayoutControlBar(force = true)
    }

    private fun updatePassThroughButtonUi(paused: Boolean) {
        passThroughBtn?.apply {
            text = if (paused) "👆" else "✋"
            background = pillDrawable(
                fillColor = if (paused) Color.parseColor("#0284C7") else Color.parseColor("#1E293B"),
                strokeColor = if (paused) Color.parseColor("#7DD3FC") else Color.parseColor("#475569"),
                strokeWidthPx = dp(1f),
                cornerRadiusPx = dp(14f).toFloat(),
            )
            setTextColor(if (paused) Color.WHITE else Color.parseColor("#E2E8F0"))
        }
    }

    fun getControlBarScreenBounds(): RectF? {
        val bar = controlBarView ?: return null
        if (!bar.isAttachedToWindow || bar.width <= 0 || bar.height <= 0) return null
        val loc = IntArray(2)
        bar.getLocationOnScreen(loc)
        return RectF(
            loc[0].toFloat(),
            loc[1].toFloat(),
            (loc[0] + bar.width).toFloat(),
            (loc[1] + bar.height).toFloat(),
        )
    }

    fun showCollisionWarning(stepIndex: Int) {
        dismissSaveToast()
        dismissWarningBanner()

        val lang = AutomationBridge.language.value
        val msg = if (lang == AppLanguage.EN) {
            "⚠ Warning: Step #${stepIndex + 1} hit the floating bar!\nAutomation was force-stopped."
        } else {
            "⚠ Cảnh báo: Điểm #${stepIndex + 1} chạm vào thanh nổi!\nĐã cưỡng ép dừng quá trình tự động."
        }

        flashControlBarAlert()

        val (w, _) = screenDimensions()
        val banner = TextView(context).apply {
            text = msg
            setTextColor(Color.parseColor("#FFFFD6D6"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(16f), dp(12f), dp(16f), dp(12f))
            background = pillDrawable(
                fillColor = Color.parseColor("#F53D1216"),
                strokeColor = Color.parseColor("#FFFF5252"),
                strokeWidthPx = dp(2f),
                cornerRadiusPx = dp(20f).toFloat(),
            )
            elevation = dp(14f).toFloat()
            setOnClickListener { dismissWarningBanner() }
        }

        banner.measure(
            View.MeasureSpec.makeMeasureSpec(w - dp(40f), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(dp(180f), View.MeasureSpec.AT_MOST),
        )
        val bannerW = banner.measuredWidth.coerceIn(dp(220f), w - dp(32f))

        val params = createOverlayParams(
            width = bannerW,
            height = WindowManager.LayoutParams.WRAP_CONTENT,
            x = (w - bannerW) / 2,
            y = dp(64f),
        )

        try {
            windowManager.addView(banner, params)
            warningBannerView = banner
        } catch (_: Exception) {
            return
        }

        warningBannerJob = scope.launch {
            delay(3500L)
            dismissWarningBanner()
        }
    }

    private fun flashControlBarAlert() {
        val bar = controlBarView ?: return
        barFlashJob?.cancel()
        bar.background = pillDrawable(
            fillColor = Color.parseColor("#E62A0F14"),
            strokeColor = Color.parseColor("#FFFF5252"),
            strokeWidthPx = dp(2.5f),
            cornerRadiusPx = dp(24f).toFloat(),
        )
        barFlashJob = scope.launch {
            delay(2500L)
            controlBarView?.background = pillDrawable(
                fillColor = Color.parseColor("#E6101827"),
                strokeColor = Color.parseColor("#6600E5FF"),
                strokeWidthPx = dp(1.5f),
                cornerRadiusPx = dp(24f).toFloat(),
            )
        }
    }

    private fun dismissWarningBanner() {
        warningBannerJob?.cancel()
        warningBannerJob = null
        warningBannerView?.let { safeRemoveView(it) }
        warningBannerView = null
    }

    fun updateRunningState(isRunning: Boolean, activeStepIndex: Int): Boolean {
        var overlayTouchabilityChanged = false
        if (isRunning) {
            if (stepPopupView != null) {
                dismissStepPopup()
                overlayTouchabilityChanged = true
            }
            if (loopPopupView != null) {
                dismissLoopPopup()
                overlayTouchabilityChanged = true
            }
            if (warningBannerView != null) {
                dismissWarningBanner()
                overlayTouchabilityChanged = true
            }
        }

        if (applyMarkersState(isRunning = isRunning, activeStepIndex = activeStepIndex)) {
            overlayTouchabilityChanged = true
        }

        if (lastBarRunning == isRunning) return overlayTouchabilityChanged
        lastBarRunning = isRunning

        playPauseBtn?.apply {
            text = if (isRunning) "⏸" else "▶"
            background = pillDrawable(
                fillColor = if (isRunning) Color.parseColor("#FFB300") else Color.parseColor("#00E676"),
                cornerRadiusPx = dp(16f).toFloat(),
            )
            setTextColor(Color.parseColor("#081018"))
        }
        return overlayTouchabilityChanged
    }

    fun refreshMarkers() {
        if (controlBarView == null) return
        onConfigurationChanged()
        removeAllMarkers()
        lastStyledRunning = null
        lastStyledActiveStepIndex = null

        val active = AutomationBridge.activeProfile.value
        val steps = active?.steps.orEmpty()
        val isActionSim = active?.profile?.mode == ProfileMode.ACTION_SIMULATION
        val isRunning = AutomationBridge.isRunning.value
        val activeIdx = AutomationBridge.activeStepIndex.value

        if (!isActionSim) {
            steps.forEachIndexed { index, step ->
                if (step.actionType.isCoordinateAction) {
                    addMarkerWindow(
                        stepIndex = index,
                        step = step,
                        isSwipeEnd = false,
                        isRunning = isRunning,
                        isActive = isRunning && index == activeIdx,
                    )
                    if (step.actionType.isSwipeAction) {
                        addMarkerWindow(
                            stepIndex = index,
                            step = step,
                            isSwipeEnd = true,
                            isRunning = isRunning,
                            isActive = isRunning && index == activeIdx,
                        )
                    }
                }
            }
            swipeConnectorView?.updateSteps(steps)
        } else {
            swipeConnectorView?.updateSteps(emptyList())
        }

        updateKeySummaryChips(steps)
        relayoutControlBar(force = true)
        applyMarkersState(isRunning = isRunning, activeStepIndex = activeIdx)
    }

    private fun applyMarkersState(isRunning: Boolean, activeStepIndex: Int): Boolean {
        val isRecording = recorderOverlay?.isRecording == true
        val isActionSim = AutomationBridge.activeProfile.value?.profile?.mode == ProfileMode.ACTION_SIMULATION
        val shouldHide = isCollapsed || isRecording || isActionSim
        val makeUntouchable = isRunning || shouldHide
        val markerFlags = baseOverlayFlags() or if (makeUntouchable) {
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            0
        }

        val hasConnectors = swipeConnectorView?.hasSteps() == true
        val showConnectors = !shouldHide && hasConnectors
        val connector = swipeConnectorView
        val connParams = swipeConnectorParams
        if (connector != null && connParams != null) {
            val targetVis = if (showConnectors) View.VISIBLE else View.GONE
            if (connector.visibility != targetVis) {
                connector.visibility = targetVis
            }
            if (showConnectors) {
                val (w, h) = screenDimensions()
                if (connParams.width != w || connParams.height != h) {
                    connParams.width = w
                    connParams.height = h
                    safeUpdateView(connector, connParams)
                }
            } else if (connParams.width != 1 || connParams.height != 1) {
                connParams.width = 1
                connParams.height = 1
                safeUpdateView(connector, connParams)
            }
        }

        var becameUntouchable = false
        val previousStyledActive = lastStyledActiveStepIndex
        val needsFullRestyle = lastStyledRunning != isRunning || previousStyledActive == null

        markerEntries.forEach { entry ->
            val targetVisibility = if (shouldHide) View.GONE else View.VISIBLE
            if (entry.view.visibility != targetVisibility) {
                entry.view.visibility = targetVisibility
            }
            if (entry.params.flags != markerFlags) {
                val wasTouchable = (entry.params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) == 0
                if (wasTouchable && makeUntouchable) {
                    becameUntouchable = true
                }
                entry.params.flags = markerFlags
                safeUpdateView(entry.view, entry.params)
            }
            if (!shouldHide && (needsFullRestyle ||
                    entry.stepIndex == activeStepIndex ||
                    entry.stepIndex == previousStyledActive)
            ) {
                val isActive = isRunning && entry.stepIndex == activeStepIndex
                styleMarkerView(entry.view, entry.stepIndex, entry.isSwipeEnd, isActive)
            }
        }

        lastStyledRunning = isRunning
        lastStyledActiveStepIndex = activeStepIndex
        return becameUntouchable
    }

    private fun baseOverlayFlags(): Int {
        return WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
    }

    private fun createOverlayParams(
        width: Int,
        height: Int,
        x: Int,
        y: Int,
        extraFlags: Int = 0,
    ): WindowManager.LayoutParams {
        return WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            baseOverlayFlags() or extraFlags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    private fun addSwipeConnectorView() {
        val connector = SwipeConnectorOverlayView(context, density).apply {
            visibility = View.GONE
        }
        val params = createOverlayParams(
            width = 1,
            height = 1,
            x = 0,
            y = 0,
            extraFlags = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
        )
        windowManager.addView(connector, params)
        swipeConnectorView = connector
        swipeConnectorParams = params
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addControlBarView() {
        val (_, screenH) = screenDimensions()
        val barContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(6f), dp(8f), dp(6f), dp(8f))
            background = pillDrawable(
                fillColor = Color.parseColor("#E6101827"),
                strokeColor = Color.parseColor("#6600E5FF"),
                strokeWidthPx = dp(1.5f),
                cornerRadiusPx = dp(24f).toFloat(),
            )
            elevation = dp(10f).toFloat()
        }

        val dragHandle = TextView(context).apply {
            text = "⠿"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            gravity = Gravity.CENTER
            setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
        }
        barContainer.addView(dragHandle)

        val playBtn = createBarButton(
            label = "▶",
            bgColor = Color.parseColor("#00E676"),
            textColor = Color.parseColor("#081018"),
            bold = true,
        ) {
            if (!AutomationBridge.isRunning.value &&
                AutomationBridge.activeProfile.value?.steps.isNullOrEmpty()
            ) {
                val isEn = AutomationBridge.language.value == AppLanguage.EN
                showSaveToast(
                    if (isEn) {
                        "No actions yet — press ● to record first"
                    } else {
                        "Chưa có thao tác — nhấn ● để ghi trước"
                    }
                )
            } else {
                AutomationBridge.sendCommand(ServiceCommand.ToggleExecution)
            }
        }
        playPauseBtn = playBtn

        val recBtn = createBarButton(
            label = "●",
            bgColor = Color.parseColor("#3B1020"),
            textColor = Color.parseColor("#FFFF4D6D"),
            bold = true,
        ) {
            AutomationBridge.sendCommand(ServiceCommand.ToggleRecording)
        }.apply {
            background = pillDrawable(
                fillColor = Color.parseColor("#3B1020"),
                strokeColor = Color.parseColor("#FFFF4D6D"),
                strokeWidthPx = dp(1f),
                cornerRadiusPx = dp(14f).toFloat(),
            )
        }
        recordBtn = recBtn

        val recBadge = TextView(context).apply {
            text = "00:00"
            setTextColor(Color.parseColor("#FFFF8FA3"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.MONOSPACE
            maxLines = 1
            gravity = Gravity.CENTER
            setPadding(dp(2f), 0, dp(2f), 0)
            background = pillDrawable(Color.parseColor("#2A0B14"), cornerRadiusPx = dp(14f).toFloat())
        }
        recordTimerBadge = recBadge

        passThroughBtn = createBarButton(
            label = "✋",
            bgColor = Color.parseColor("#1E293B"),
            textColor = Color.parseColor("#E2E8F0"),
            bold = false,
        ) {
            val recorder = recorderOverlay ?: return@createBarButton
            if (!recorder.isRecording) return@createBarButton
            val nextPaused = !recorder.isPassThroughPaused
            recorder.setPassThroughPaused(nextPaused)
            updatePassThroughButtonUi(nextPaused)
            val isEn = AutomationBridge.language.value == AppLanguage.EN
            val msg = if (nextPaused) {
                if (isEn) "Direct touch mode (pausing capture)" else "Chạm trực tiếp xuống app (tạm ngưng ghi)"
            } else {
                if (isEn) "Capturing & forwarding touches" else "Đang ghi & truyền chạm xuống app"
            }
            showSaveToast(msg)
        }

        recBackBtn = createBarButton(
            label = "◀",
            bgColor = Color.parseColor("#1E293B"),
            textColor = Color.parseColor("#FBBF24"),
            bold = true,
        ) {
            recorderOverlay?.recordSystemKey(ActionType.KEY_BACK)
            dispatchGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        }

        recHomeBtn = createBarButton(
            label = "⌂",
            bgColor = Color.parseColor("#1E293B"),
            textColor = Color.parseColor("#FBBF24"),
            bold = true,
        ) {
            recorderOverlay?.recordSystemKey(ActionType.KEY_HOME)
            dispatchGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        }

        recRecentsBtn = createBarButton(
            label = "▢",
            bgColor = Color.parseColor("#1E293B"),
            textColor = Color.parseColor("#FBBF24"),
            bold = true,
        ) {
            recorderOverlay?.recordSystemKey(ActionType.KEY_RECENTS)
            dispatchGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
        }

        addTapBtn = createBarButton(
            label = "+",
            bgColor = Color.parseColor("#1E293B"),
            textColor = Color.parseColor("#00E5FF"),
            bold = true,
        ) {
            addStepToActiveProfile(ActionType.TAP)
        }

        addSwipeBtn = createBarButton(
            label = "↗",
            bgColor = Color.parseColor("#1E293B"),
            textColor = Color.parseColor("#38BDF8"),
            bold = true,
        ) {
            addStepToActiveProfile(ActionType.SWIPE)
        }

        removeStepBtn = createBarButton(
            label = "−",
            bgColor = Color.parseColor("#1E293B"),
            textColor = Color.parseColor("#F87171"),
            bold = true,
        ) {
            removeLastStepFromActiveProfile()
        }

        loopBtn = createBarButton(
            label = "⏱",
            bgColor = Color.parseColor("#17253B"),
            textColor = Color.parseColor("#38BDF8"),
            bold = true,
        ) {
            showLoopSettingsPopup()
        }

        saveBtn = createBarButton(
            label = "💾",
            bgColor = Color.parseColor("#17253B"),
            textColor = Color.parseColor("#E2E8F0"),
            bold = false,
        ) {
            persistActiveProfile(showConfirmation = true)
        }

        // Expanded -> arrow points UP ("▴"); Collapsed -> arrow points DOWN ("▾")
        lateinit var collapseBtn: TextView
        collapseBtn = createBarButton(
            label = "▴",
            bgColor = Color.parseColor("#162032"),
            textColor = Color.parseColor("#94A3B8"),
            bold = true,
        ) {
            isCollapsed = !isCollapsed
            collapseBtn.text = if (isCollapsed) "▾" else "▴"
            if (isCollapsed) {
                dismissStepPopup()
                dismissLoopPopup()
            }
            relayoutControlBar(force = true)
            applyMarkersState(
                isRunning = AutomationBridge.isRunning.value,
                activeStepIndex = AutomationBridge.activeStepIndex.value,
            )
        }
        collapseBtnView = collapseBtn

        closeBtnView = createBarButton(
            label = "✕",
            bgColor = Color.parseColor("#3D1216"),
            textColor = Color.parseColor("#FF5252"),
            bold = true,
        ) {
            AutomationBridge.sendCommand(ServiceCommand.StopExecution)
            hideOverlay()
        }

        val host = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        buttonsHost = host
        barContainer.addView(host)

        val keyChips = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        keySummaryRow = keyChips
        barContainer.addView(keyChips)

        val params = createOverlayParams(
            width = WindowManager.LayoutParams.WRAP_CONTENT,
            height = WindowManager.LayoutParams.WRAP_CONTENT,
            x = dp(12f),
            y = (screenH * 0.22f).roundToInt(),
        )

        attachDragBehavior(dragHandle, barContainer, params) { _, _ -> }

        controlBarView = barContainer
        controlBarParams = params
        relayoutControlBar(force = true)
        windowManager.addView(barContainer, params)
    }

    private fun relayoutControlBar(force: Boolean = false) {
        val host = buttonsHost ?: return
        val (w, h) = screenDimensions()
        val isLandscape = w > h
        if (!force && lastBarLandscape == isLandscape) return
        lastBarLandscape = isLandscape

        val isRecording = AutomationBridge.isRecording.value
        val isActionSim = AutomationBridge.activeProfile.value?.profile?.mode == ProfileMode.ACTION_SIMULATION
        val activeViews: List<View> = when {
            isRecording -> listOfNotNull(
                recordBtn,
                recordTimerBadge,
                passThroughBtn,
                recBackBtn,
                recHomeBtn,
                recRecentsBtn,
                closeBtnView,
            )
            isCollapsed -> listOfNotNull(
                playPauseBtn,
                recordBtn,
                collapseBtnView,
                closeBtnView,
            )
            isActionSim -> listOfNotNull(
                playPauseBtn,
                recordBtn,
                loopBtn,
                saveBtn,
                collapseBtnView,
                closeBtnView,
            )
            else -> listOfNotNull(
                playPauseBtn,
                recordBtn,
                addTapBtn,
                addSwipeBtn,
                removeStepBtn,
                loopBtn,
                saveBtn,
                collapseBtnView,
                closeBtnView,
            )
        }

        activeViews.forEach { v ->
            (v.parent as? android.view.ViewGroup)?.removeView(v)
        }
        host.removeAllViews()

        val cols = if (isLandscape) 2 else 1
        activeViews.chunked(cols).forEach { rowItems ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            rowItems.forEachIndexed { idx, btn ->
                val btnWidth = if (btn === recordTimerBadge) dp(44f) else dp(40f)
                val lp = LinearLayout.LayoutParams(btnWidth, dp(36f)).apply {
                    topMargin = dp(4f)
                    if (cols == 2) {
                        marginStart = if (idx == 0) 0 else dp(2f)
                        marginEnd = if (idx == rowItems.lastIndex) 0 else dp(2f)
                    }
                }
                row.addView(btn, lp)
            }
            host.addView(row)
        }

        val chips = keySummaryRow
        if (chips != null) {
            chips.visibility = if (isRecording || isCollapsed || chips.childCount == 0) {
                View.GONE
            } else {
                View.VISIBLE
            }
        }

        val bar = controlBarView
        val barParams = controlBarParams
        if (bar != null && barParams != null && bar.isAttachedToWindow) {
            safeUpdateView(bar, barParams)
        }
    }

    private fun createBarButton(
        label: String,
        bgColor: Int,
        textColor: Int,
        bold: Boolean,
        onClick: () -> Unit,
    ): TextView {
        return TextView(context).apply {
            text = label
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            gravity = Gravity.CENTER
            background = pillDrawable(bgColor, cornerRadiusPx = dp(14f).toFloat())
            setOnClickListener { onClick() }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addMarkerWindow(
        stepIndex: Int,
        step: AutomationStepEntity,
        isSwipeEnd: Boolean,
        isRunning: Boolean,
        isActive: Boolean,
    ) {
        val targetX = if (isSwipeEnd) step.endX else step.x
        val targetY = if (isSwipeEnd) step.endY else step.y
        val isHidden = isCollapsed || (recorderOverlay?.isRecording == true)

        val container = FrameLayout(context).apply {
            layoutParams = FrameLayout.LayoutParams(markerSizePx, markerSizePx)
            visibility = if (isHidden) View.GONE else View.VISIBLE
        }
        val labelView = TextView(context).apply {
            text = when {
                step.actionType.isSwipeAction && !isSwipeEnd -> "${stepIndex + 1}A"
                step.actionType.isSwipeAction && isSwipeEnd -> "${stepIndex + 1}B"
                step.actionType == ActionType.MULTI_TOUCH -> "${stepIndex + 1}M"
                step.actionType == ActionType.LONG_PRESS -> "${stepIndex + 1}G"
                else -> "${stepIndex + 1}"
            }
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
        }
        container.addView(
            labelView,
            FrameLayout.LayoutParams(markerSizePx, markerSizePx, Gravity.CENTER),
        )
        styleMarkerView(container, stepIndex, isSwipeEnd, isActive)

        val params = createOverlayParams(
            width = markerSizePx,
            height = markerSizePx,
            x = (targetX - markerHalfPx).roundToInt(),
            y = (targetY - markerHalfPx).roundToInt(),
            extraFlags = if (isRunning || isHidden) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0,
        )

        var downRawX = 0f
        var downRawY = 0f
        var startParamX = 0
        var startParamY = 0
        var moved = false

        container.setOnTouchListener { view, event ->
            if (AutomationBridge.isRunning.value || isCollapsed || recorderOverlay?.isRecording == true) {
                return@setOnTouchListener false
            }
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startParamX = params.x
                    startParamY = params.y
                    moved = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (abs(dx) > dp(4f) || abs(dy) > dp(4f)) {
                        moved = true
                    }
                    val (screenW, screenH) = screenDimensions()
                    params.x = (startParamX + dx)
                        .roundToInt()
                        .coerceIn(-markerHalfPx / 2, screenW - markerHalfPx)
                    params.y = (startParamY + dy)
                        .roundToInt()
                        .coerceIn(0, screenH - markerHalfPx)
                    safeUpdateView(view, params)

                    val cx = (params.x + markerHalfPx).toFloat()
                    val cy = (params.y + markerHalfPx).toFloat()
                    updateStepCoordinate(stepIndex, isSwipeEnd, cx, cy, persist = false)
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        showStepPopup(stepIndex)
                    } else {
                        val cx = (params.x + markerHalfPx).toFloat()
                        val cy = (params.y + markerHalfPx).toFloat()
                        updateStepCoordinate(stepIndex, isSwipeEnd, cx, cy, persist = true)
                    }
                    true
                }

                else -> false
            }
        }

        windowManager.addView(container, params)
        markerEntries.add(MarkerEntry(stepIndex, isSwipeEnd, container, params))
    }

    private fun styleMarkerView(view: View, stepIndex: Int, isSwipeEnd: Boolean, isActive: Boolean) {
        val steps = AutomationBridge.activeProfile.value?.steps.orEmpty()
        val step = steps.getOrNull(stepIndex)
        val isMulti = step?.actionType == ActionType.MULTI_TOUCH
        val strokeColor = when {
            isActive -> Color.parseColor("#00E676")
            isMulti -> Color.parseColor("#C084FC")
            isSwipeEnd -> Color.parseColor("#38BDF8")
            else -> Color.parseColor("#00E5FF")
        }
        val fillColor = when {
            isActive -> Color.parseColor("#8800E676")
            isMulti -> Color.parseColor("#732E1065")
            isSwipeEnd -> Color.parseColor("#660284C7")
            else -> Color.parseColor("#730B1425")
        }
        view.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fillColor)
            setStroke(dp(if (isActive) 3f else 2f), strokeColor)
        }
        val tv = (view as? FrameLayout)?.getChildAt(0) as? TextView
        if (tv != null && step != null) {
            tv.text = when {
                step.actionType.isSwipeAction && !isSwipeEnd -> "${stepIndex + 1}A"
                step.actionType.isSwipeAction && isSwipeEnd -> "${stepIndex + 1}B"
                step.actionType == ActionType.MULTI_TOUCH -> "${stepIndex + 1}M"
                step.actionType == ActionType.LONG_PRESS -> "${stepIndex + 1}G"
                else -> "${stepIndex + 1}"
            }
        }
    }

    private fun updateKeySummaryChips(steps: List<AutomationStepEntity>) {
        val container = keySummaryRow ?: return
        val lang = AutomationBridge.language.value
        container.removeAllViews()
        steps.forEachIndexed { idx, step ->
            if (!step.actionType.isCoordinateAction) {
                val chip = TextView(context).apply {
                    text = "${idx + 1}:${step.actionType.localizedShortCode(lang)}"
                    setTextColor(Color.parseColor("#FBBF24"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                    typeface = Typeface.MONOSPACE
                    gravity = Gravity.CENTER
                    setPadding(dp(4f), dp(2f), dp(4f), dp(2f))
                    background = pillDrawable(
                        fillColor = Color.parseColor("#33FBBF24"),
                        cornerRadiusPx = dp(8f).toFloat(),
                    )
                    setOnClickListener {
                        if (!AutomationBridge.isRunning.value) showStepPopup(idx)
                    }
                }
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(3f) }
                container.addView(chip, lp)
            }
        }
        val isRecording = AutomationBridge.isRecording.value
        val isActionSim = AutomationBridge.activeProfile.value?.profile?.mode == ProfileMode.ACTION_SIMULATION
        container.visibility = if (isRecording || isCollapsed || isActionSim || container.childCount == 0) {
            View.GONE
        } else {
            View.VISIBLE
        }
    }

    private fun addStepToActiveProfile(type: ActionType) {
        if (AutomationBridge.isRunning.value) return
        val (w, h) = screenDimensions()
        val existingCount = AutomationBridge.activeProfile.value?.steps?.size ?: 0
        val offset = ((existingCount % 4) - 1.5f) * dp(36f)
        val cx = (w / 2f + offset).coerceIn(dp(48f).toFloat(), (w - dp(48f)).toFloat())
        val cy = (h / 2f + offset).coerceIn(dp(120f).toFloat(), (h - dp(120f)).toFloat())

        val newStep = when (type) {
            ActionType.SWIPE -> AutomationStepEntity(
                profileId = 0L,
                orderIndex = existingCount,
                actionType = ActionType.SWIPE,
                label = "Swipe ${existingCount + 1}",
                x = cx,
                y = (cy + dp(70f)).coerceAtMost(h - dp(120f).toFloat()),
                endX = cx,
                endY = (cy - dp(90f)).coerceAtLeast(dp(120f).toFloat()),
                holdDurationMs = 350L,
                delayAfterMs = 450L,
            )

            ActionType.LONG_PRESS -> AutomationStepEntity(
                profileId = 0L,
                orderIndex = existingCount,
                actionType = ActionType.LONG_PRESS,
                label = "Hold ${existingCount + 1}",
                x = cx,
                y = cy,
                holdDurationMs = 700L,
                delayAfterMs = 400L,
            )

            ActionType.TAP -> AutomationStepEntity(
                profileId = 0L,
                orderIndex = existingCount,
                actionType = ActionType.TAP,
                label = "Tap ${existingCount + 1}",
                x = cx,
                y = cy,
                holdDurationMs = 50L,
                delayAfterMs = 350L,
            )

            else -> AutomationStepEntity(
                profileId = 0L,
                orderIndex = existingCount,
                actionType = type,
                label = type.displayName,
                holdDurationMs = 50L,
                delayAfterMs = 500L,
            )
        }

        AutomationBridge.updateActiveSteps { it + newStep }
        persistActiveProfile(showConfirmation = false)
    }

    private fun removeLastStepFromActiveProfile() {
        if (AutomationBridge.isRunning.value) return
        val current = AutomationBridge.activeProfile.value?.steps.orEmpty()
        if (current.isEmpty()) return
        AutomationBridge.updateActiveSteps { steps ->
            if (steps.size <= 1) emptyList() else steps.dropLast(1)
        }
        persistActiveProfile(showConfirmation = false)
    }

    private fun updateStepCoordinate(
        stepIndex: Int,
        isSwipeEnd: Boolean,
        cx: Float,
        cy: Float,
        persist: Boolean,
    ) {
        val current = AutomationBridge.activeProfile.value ?: return
        val updatedSteps = current.steps.mapIndexed { idx, step ->
            if (idx != stepIndex) {
                step
            } else if (isSwipeEnd) {
                step.copy(endX = cx.coerceAtLeast(1f), endY = cy.coerceAtLeast(1f), pathPoints = "")
            } else {
                step.shiftedTo(cx, cy)
            }
        }
        AutomationBridge.setActiveProfile(
            current.copy(rawSteps = updatedSteps),
            refreshOverlay = false,
        )
        swipeConnectorView?.updateSteps(updatedSteps)
        if (persist) {
            persistActiveProfile(showConfirmation = false)
        }
    }

    private fun persistActiveProfile(showConfirmation: Boolean) {
        val profileWithSteps = AutomationBridge.activeProfile.value ?: return
        scope.launch {
            val savedId = repository.saveProfile(
                profile = profileWithSteps.profile,
                steps = profileWithSteps.steps,
            )
            if (profileWithSteps.profile.id == 0L) {
                AutomationBridge.setActiveProfile(
                    profileWithSteps.copy(
                        profile = profileWithSteps.profile.copy(id = savedId),
                    ),
                    refreshOverlay = false,
                )
            }
            if (showConfirmation) {
                val lang = AutomationBridge.language.value
                val msg = if (lang == AppLanguage.EN) {
                    "✓ Saved \"${profileWithSteps.profile.name}\" (${profileWithSteps.steps.size} steps)"
                } else {
                    "✓ Đã lưu \"${profileWithSteps.profile.name}\" (${profileWithSteps.steps.size} bước)"
                }
                showSaveToast(msg)
            }
        }
    }

    private fun showLoopSettingsPopup() {
        dismissStepPopup()
        dismissLoopPopup()
        val active = AutomationBridge.activeProfile.value ?: return
        val lang = AutomationBridge.language.value
        val isEn = lang == AppLanguage.EN

        var selectedMode = active.profile.repeatMode
        var loopCount = active.profile.repeatCount.coerceAtLeast(1)
        var durationSec = active.profile.durationSeconds.coerceAtLeast(5)

        val (w, h) = screenDimensions()
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(16f), dp(16f), dp(16f))
            background = pillDrawable(
                fillColor = Color.parseColor("#F2111827"),
                strokeColor = Color.parseColor("#8038BDF8"),
                strokeWidthPx = dp(1.5f),
                cornerRadiusPx = dp(20f).toFloat(),
            )
        }

        val title = TextView(context).apply {
            text = if (isEn) "Repeat & Duration" else "Vòng lặp & Thời gian chạy"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
        }
        card.addView(title)

        val valueLabel = TextView(context).apply {
            setTextColor(Color.parseColor("#00E5FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(10f), 0, dp(6f))
        }

        val adjustRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val modeChips = mutableMapOf<RepeatMode, TextView>()

        fun refreshLoopUi() {
            modeChips.forEach { (mode, tv) ->
                val selected = mode == selectedMode
                tv.background = pillDrawable(
                    fillColor = if (selected) Color.parseColor("#00E5FF") else Color.parseColor("#1E293B"),
                    cornerRadiusPx = dp(10f).toFloat(),
                )
                tv.setTextColor(if (selected) Color.parseColor("#081018") else Color.WHITE)
            }
            when (selectedMode) {
                RepeatMode.INFINITE -> {
                    valueLabel.text = if (isEn) "Mode: Infinite loop (until paused)" else "Chế độ: Lặp vô hạn (đến khi dừng)"
                    adjustRow.visibility = View.GONE
                }
                RepeatMode.COUNT -> {
                    valueLabel.text = if (isEn) "Loop count: $loopCount cycles" else "Số vòng lặp: $loopCount vòng"
                    adjustRow.visibility = View.VISIBLE
                }
                RepeatMode.DURATION_SECONDS -> {
                    valueLabel.text = if (isEn) "Run duration: ${durationSec}s" else "Thời gian chạy: ${durationSec} giây"
                    adjustRow.visibility = View.VISIBLE
                }
            }
        }

        val modeRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val modeOptions = listOf(
            RepeatMode.INFINITE to (if (isEn) "∞" else "Vô hạn"),
            RepeatMode.COUNT to (if (isEn) "Loops" else "Số vòng"),
            RepeatMode.DURATION_SECONDS to (if (isEn) "Time" else "Thời gian"),
        )
        modeOptions.forEachIndexed { idx, (mode, label) ->
            val chip = TextView(context).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dp(6f), dp(9f), dp(6f), dp(9f))
                setOnClickListener {
                    selectedMode = mode
                    refreshLoopUi()
                }
            }
            modeChips[mode] = chip
            modeRow.addView(
                chip,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < modeOptions.lastIndex) marginEnd = dp(4f)
                },
            )
        }
        card.addView(
            modeRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(10f) },
        )

        card.addView(valueLabel)

        listOf(-15 to "-15", -5 to "-5", 5 to "+5", 15 to "+15").forEachIndexed { idx, (delta, lbl) ->
            val btn = TextView(context).apply {
                text = lbl
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                gravity = Gravity.CENTER
                setPadding(dp(6f), dp(8f), dp(6f), dp(8f))
                background = pillDrawable(Color.parseColor("#1E293B"), cornerRadiusPx = dp(10f).toFloat())
                setOnClickListener {
                    if (selectedMode == RepeatMode.COUNT) {
                        loopCount = (loopCount + delta).coerceIn(1, 10000)
                    } else if (selectedMode == RepeatMode.DURATION_SECONDS) {
                        durationSec = (durationSec + delta).coerceIn(5, 36000)
                    }
                    refreshLoopUi()
                }
            }
            adjustRow.addView(
                btn,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < 3) marginEnd = dp(4f)
                },
            )
        }
        card.addView(adjustRow)

        refreshLoopUi()

        val actionRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val cancelBtn = TextView(context).apply {
            text = if (isEn) "Close" else "Đóng"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
            background = pillDrawable(Color.parseColor("#1E293B"), cornerRadiusPx = dp(12f).toFloat())
            setOnClickListener { dismissLoopPopup() }
        }
        val applyBtn = TextView(context).apply {
            text = if (isEn) "Apply & Save" else "Áp dụng"
            setTextColor(Color.parseColor("#081018"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
            background = pillDrawable(Color.parseColor("#00E5FF"), cornerRadiusPx = dp(12f).toFloat())
            setOnClickListener {
                AutomationBridge.updateActiveProfileConfig(
                    repeatMode = selectedMode,
                    repeatCount = loopCount,
                    durationSeconds = durationSec,
                )
                persistActiveProfile(showConfirmation = true)
                dismissLoopPopup()
            }
        }
        actionRow.addView(
            cancelBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6f)
            },
        )
        actionRow.addView(
            applyBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        card.addView(
            actionRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(12f) },
        )

        val popupW = dp(270f).coerceAtMost(w - dp(24f))
        card.measure(
            View.MeasureSpec.makeMeasureSpec(popupW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((h - dp(32f)).coerceAtLeast(dp(200f)), View.MeasureSpec.AT_MOST),
        )
        val popupY = ((h - card.measuredHeight) / 2).coerceAtLeast(dp(16f))
        val params = createOverlayParams(
            width = popupW,
            height = WindowManager.LayoutParams.WRAP_CONTENT,
            x = (w - popupW) / 2,
            y = popupY,
        )
        windowManager.addView(card, params)
        loopPopupView = card
    }

    private fun dismissLoopPopup() {
        loopPopupView?.let { safeRemoveView(it) }
        loopPopupView = null
    }

    private fun showSaveToast(message: String) {
        dismissSaveToast()
        val (w, _) = screenDimensions()

        val banner = TextView(context).apply {
            text = message
            setTextColor(Color.parseColor("#9DF8C3"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(16f), dp(10f), dp(16f), dp(10f))
            background = pillDrawable(
                fillColor = Color.parseColor("#F008251B"),
                strokeColor = Color.parseColor("#FF00E676"),
                strokeWidthPx = dp(1.5f),
                cornerRadiusPx = dp(20f).toFloat(),
            )
            elevation = dp(12f).toFloat()
        }

        banner.measure(
            View.MeasureSpec.makeMeasureSpec(w - dp(48f), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(dp(100f), View.MeasureSpec.AT_MOST),
        )
        val bannerW = banner.measuredWidth.coerceAtLeast(dp(180f))

        val params = createOverlayParams(
            width = bannerW,
            height = WindowManager.LayoutParams.WRAP_CONTENT,
            x = (w - bannerW) / 2,
            y = dp(64f),
            extraFlags = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
        )

        try {
            windowManager.addView(banner, params)
            saveToastView = banner
        } catch (_: Exception) {
            return
        }

        saveToastJob = scope.launch {
            delay(2000L)
            dismissSaveToast()
        }
    }

    private fun dismissSaveToast() {
        saveToastJob?.cancel()
        saveToastJob = null
        saveToastView?.let { safeRemoveView(it) }
        saveToastView = null
    }

    private fun showStepPopup(stepIndex: Int) {
        dismissLoopPopup()
        dismissStepPopup()
        val steps = AutomationBridge.activeProfile.value?.steps ?: return
        var step = steps.getOrNull(stepIndex) ?: return
        val lang = AutomationBridge.language.value
        val isEn = lang == AppLanguage.EN

        val (w, h) = screenDimensions()
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(16f), dp(16f), dp(16f))
            background = pillDrawable(
                fillColor = Color.parseColor("#F2111827"),
                strokeColor = Color.parseColor("#8000E5FF"),
                strokeWidthPx = dp(1.5f),
                cornerRadiusPx = dp(20f).toFloat(),
            )
        }

        val header = TextView(context).apply {
            text = if (isEn) {
                "Edit Step #${stepIndex + 1} (${step.actionType.localizedName(lang)})"
            } else {
                "Chỉnh bước #${stepIndex + 1} (${step.actionType.localizedName(lang)})"
            }
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
        }
        card.addView(header)

        val delayPrefix = if (isEn) "Delay after" else "Trễ sau bước"
        val delayLabel = TextView(context).apply {
            text = "$delayPrefix: ${step.delayAfterMs} ms"
            setTextColor(Color.parseColor("#00E5FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(10f), 0, dp(6f))
        }
        card.addView(delayLabel)

        val delayRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        listOf(-200L to "-200", -50L to "-50", 50L to "+50", 200L to "+200").forEachIndexed { idx, (delta, lbl) ->
            val btn = TextView(context).apply {
                text = lbl
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                gravity = Gravity.CENTER
                setPadding(dp(6f), dp(8f), dp(6f), dp(8f))
                background = pillDrawable(Color.parseColor("#1E293B"), cornerRadiusPx = dp(10f).toFloat())
                setOnClickListener {
                    val updated = (step.delayAfterMs + delta).coerceIn(30L, 60000L)
                    step = step.copy(delayAfterMs = updated)
                    delayLabel.text = "$delayPrefix: $updated ms"
                    applyEditedStep(stepIndex, step)
                }
            }
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (idx < 3) marginEnd = dp(4f)
            }
            delayRow.addView(btn, lp)
        }
        card.addView(delayRow)

        var modeToggleBtn: TextView? = null

        if (step.actionType.isCoordinateAction) {
            val holdPrefix = when (step.actionType) {
                ActionType.SWIPE -> if (isEn) "Swipe/drag time" else "Thời gian vuốt/kéo"
                ActionType.MULTI_TOUCH -> if (isEn) "Multi-touch time" else "Thời gian đa ngón"
                else -> if (isEn) "Press/hold time" else "Thời gian nhấn/giữ"
            }
            val holdLabel = TextView(context).apply {
                text = "$holdPrefix: ${step.holdDurationMs} ms"
                setTextColor(Color.parseColor("#38BDF8"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.MONOSPACE
                setPadding(0, dp(10f), 0, dp(6f))
            }
            card.addView(holdLabel)

            val holdRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            listOf(-200L to "-200", -50L to "-50", 50L to "+50", 200L to "+200").forEachIndexed { idx, (delta, lbl) ->
                val btn = TextView(context).apply {
                    text = lbl
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    gravity = Gravity.CENTER
                    setPadding(dp(6f), dp(8f), dp(6f), dp(8f))
                    background = pillDrawable(Color.parseColor("#1E293B"), cornerRadiusPx = dp(10f).toFloat())
                    setOnClickListener {
                        val minDur = when (step.actionType) {
                            ActionType.TAP -> 20L
                            ActionType.LONG_PRESS -> 100L
                            ActionType.SWIPE -> 40L
                            ActionType.MULTI_TOUCH -> 25L
                            else -> 20L
                        }
                        val targetDur = (step.holdDurationMs + delta).coerceIn(minDur, 60000L)
                        var updatedStep = step.withHoldDuration(targetDur)
                        var typeChanged = false
                        if (step.actionType == ActionType.TAP && updatedStep.holdDurationMs >= 380L) {
                            updatedStep = updatedStep.copy(actionType = ActionType.LONG_PRESS)
                            typeChanged = true
                        } else if (step.actionType == ActionType.LONG_PRESS && updatedStep.holdDurationMs < 380L) {
                            updatedStep = updatedStep.copy(actionType = ActionType.TAP)
                            typeChanged = true
                        }
                        step = updatedStep
                        holdLabel.text = "$holdPrefix: ${step.holdDurationMs} ms"
                        modeToggleBtn?.text = if (step.actionType == ActionType.TAP) {
                            if (isEn) "Switch to Long Press (600ms)" else "Đổi sang Nhấn giữ (600ms)"
                        } else {
                            if (isEn) "Switch to Quick Tap (50ms)" else "Đổi sang Chạm nhanh (50ms)"
                        }
                        applyEditedStep(stepIndex, step)
                        if (typeChanged) {
                            markerEntries
                                .filter { it.stepIndex == stepIndex }
                                .forEach { entry ->
                                    styleMarkerView(
                                        entry.view,
                                        entry.stepIndex,
                                        entry.isSwipeEnd,
                                        AutomationBridge.isRunning.value && entry.stepIndex == AutomationBridge.activeStepIndex.value,
                                    )
                                }
                        }
                    }
                }
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < 3) marginEnd = dp(4f)
                }
                holdRow.addView(btn, lp)
            }
            card.addView(holdRow)

            if (step.actionType == ActionType.TAP || step.actionType == ActionType.LONG_PRESS) {
                val modeToggle = TextView(context).apply {
                    text = if (step.actionType == ActionType.TAP) {
                        if (isEn) "Switch to Long Press (600ms)" else "Đổi sang Nhấn giữ (600ms)"
                    } else {
                        if (isEn) "Switch to Quick Tap (50ms)" else "Đổi sang Chạm nhanh (50ms)"
                    }
                    setTextColor(Color.parseColor("#38BDF8"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    gravity = Gravity.CENTER
                    setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
                    background = pillDrawable(Color.parseColor("#162338"), cornerRadiusPx = dp(12f).toFloat())
                    setOnClickListener {
                        step = if (step.actionType == ActionType.TAP) {
                            step.copy(actionType = ActionType.LONG_PRESS, holdDurationMs = 600L)
                        } else {
                            step.copy(actionType = ActionType.TAP, holdDurationMs = 50L)
                        }
                        applyEditedStep(stepIndex, step)
                        dismissStepPopup()
                        refreshMarkers()
                    }
                }
                modeToggleBtn = modeToggle
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(10f) }
                card.addView(modeToggle, lp)
            }
        }

        val actionRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val deleteBtn = TextView(context).apply {
            text = if (isEn) "Delete" else "Xoá bước"
            setTextColor(Color.parseColor("#FF5252"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
            background = pillDrawable(Color.parseColor("#3D1216"), cornerRadiusPx = dp(12f).toFloat())
            setOnClickListener {
                AutomationBridge.updateActiveSteps { list ->
                    list.filterIndexed { idx, _ -> idx != stepIndex }
                }
                persistActiveProfile(showConfirmation = false)
                dismissStepPopup()
            }
        }
        val doneBtn = TextView(context).apply {
            text = if (isEn) "Done" else "Xong"
            setTextColor(Color.parseColor("#081018"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
            background = pillDrawable(Color.parseColor("#00E5FF"), cornerRadiusPx = dp(12f).toFloat())
            setOnClickListener {
                persistActiveProfile(showConfirmation = true)
                dismissStepPopup()
            }
        }
        actionRow.addView(
            deleteBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6f)
            },
        )
        actionRow.addView(
            doneBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        card.addView(
            actionRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(12f) },
        )

        val popupW = dp(276f).coerceAtMost(w - dp(24f))
        val maxPopupH = (h - dp(24f)).coerceAtLeast(dp(180f))
        val scrollContainer = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(
                card,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
        scrollContainer.measure(
            View.MeasureSpec.makeMeasureSpec(popupW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(maxPopupH, View.MeasureSpec.AT_MOST),
        )
        val measuredH = scrollContainer.measuredHeight.coerceAtMost(maxPopupH)
        val popupY = ((h - measuredH) / 2).coerceAtLeast(dp(12f))
        val params = createOverlayParams(
            width = popupW,
            height = measuredH,
            x = (w - popupW) / 2,
            y = popupY,
        )
        windowManager.addView(scrollContainer, params)
        stepPopupView = scrollContainer
    }

    private fun applyEditedStep(stepIndex: Int, edited: AutomationStepEntity) {
        val current = AutomationBridge.activeProfile.value ?: return
        val newList = current.steps.mapIndexed { idx, s -> if (idx == stepIndex) edited else s }
        AutomationBridge.setActiveProfile(
            current.copy(rawSteps = newList),
            refreshOverlay = false,
        )
    }

    private fun dismissStepPopup() {
        stepPopupView?.let { safeRemoveView(it) }
        stepPopupView = null
    }

    private fun removeAllMarkers() {
        markerEntries.forEach { safeRemoveView(it.view) }
        markerEntries.clear()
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

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragBehavior(
        handle: View,
        targetWindow: View,
        params: WindowManager.LayoutParams,
        onMoved: (Int, Int) -> Unit,
    ) {
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        handle.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val (w, h) = screenDimensions()
                    params.x = (startX + (event.rawX - downRawX)).roundToInt()
                        .coerceIn(0, (w - targetWindow.width).coerceAtLeast(0))
                    params.y = (startY + (event.rawY - downRawY)).roundToInt()
                        .coerceIn(0, (h - targetWindow.height).coerceAtLeast(0))
                    safeUpdateView(targetWindow, params)
                    onMoved(params.x, params.y)
                    true
                }

                else -> false
            }
        }
    }

    private fun pillDrawable(
        fillColor: Int,
        strokeColor: Int = Color.TRANSPARENT,
        strokeWidthPx: Int = 0,
        cornerRadiusPx: Float,
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fillColor)
            cornerRadius = cornerRadiusPx
            if (strokeWidthPx > 0) {
                setStroke(strokeWidthPx, strokeColor)
            }
        }
    }
}

private class SwipeConnectorOverlayView(
    context: Context,
    private val density: Float,
) : View(context) {
    private var swipes: List<AutomationStepEntity> = emptyList()

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CC38BDF8")
        strokeWidth = 3f * density
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        pathEffect = DashPathEffect(floatArrayOf(10f * density, 6f * density), 0f)
    }

    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF00E5FF")
        strokeWidth = 3f * density
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val multiLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CCC084FC")
        strokeWidth = 3f * density
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        pathEffect = DashPathEffect(floatArrayOf(10f * density, 6f * density), 0f)
    }

    private val multiArrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFE879F9")
        strokeWidth = 3f * density
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val reusablePath = Path()

    fun hasSteps(): Boolean = swipes.isNotEmpty()

    fun updateSteps(steps: List<AutomationStepEntity>) {
        swipes = steps.filter { it.actionType.isSwipeAction || it.actionType == ActionType.MULTI_TOUCH }
        invalidate()
    }

    private fun drawArrowHead(
        canvas: Canvas,
        prevX: Float,
        prevY: Float,
        endX: Float,
        endY: Float,
        paint: Paint,
    ) {
        val angle = atan2((endY - prevY).toDouble(), (endX - prevX).toDouble())
        val headLen = 14f * density
        val x1 = endX - (headLen * cos(angle - Math.PI / 6)).toFloat()
        val y1 = endY - (headLen * sin(angle - Math.PI / 6)).toFloat()
        val x2 = endX - (headLen * cos(angle + Math.PI / 6)).toFloat()
        val y2 = endY - (headLen * sin(angle + Math.PI / 6)).toFloat()
        canvas.drawLine(endX, endY, x1, y1, paint)
        canvas.drawLine(endX, endY, x2, y2, paint)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        swipes.forEach { s ->
            if (s.actionType == ActionType.MULTI_TOUCH) {
                s.decodeMultiStrokes().forEach { stroke ->
                    val pts = stroke.points
                    if (pts.size == 1) {
                        canvas.drawCircle(pts[0].first, pts[0].second, 12f * density, multiArrowPaint)
                    } else if (pts.size >= 2) {
                        reusablePath.reset()
                        reusablePath.moveTo(pts[0].first, pts[0].second)
                        for (i in 1 until pts.size) {
                            reusablePath.lineTo(pts[i].first, pts[i].second)
                        }
                        canvas.drawPath(reusablePath, multiLinePaint)
                        val prev = pts[pts.lastIndex - 1]
                        val end = pts.last()
                        drawArrowHead(canvas, prev.first, prev.second, end.first, end.second, multiArrowPaint)
                    }
                }
            } else {
                val poly = s.decodePathPoints()
                val prevX: Float
                val prevY: Float
                if (poly.size >= 2) {
                    reusablePath.reset()
                    reusablePath.moveTo(poly[0].first, poly[0].second)
                    for (i in 1 until poly.size) {
                        reusablePath.lineTo(poly[i].first, poly[i].second)
                    }
                    canvas.drawPath(reusablePath, linePaint)
                    prevX = poly[poly.lastIndex - 1].first
                    prevY = poly[poly.lastIndex - 1].second
                } else {
                    canvas.drawLine(s.x, s.y, s.endX, s.endY, linePaint)
                    prevX = s.x
                    prevY = s.y
                }
                val endX = poly.lastOrNull()?.first ?: s.endX
                val endY = poly.lastOrNull()?.second ?: s.endY
                drawArrowHead(canvas, prevX, prevY, endX, endY, arrowPaint)
            }
        }
    }
}
