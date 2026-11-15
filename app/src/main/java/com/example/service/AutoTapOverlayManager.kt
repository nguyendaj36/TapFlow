package com.example.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.example.data.ActionType
import com.example.data.AppLanguage
import com.example.data.AutomationRepository
import com.example.data.AutomationStepEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
) {
    private val density = context.resources.displayMetrics.density
    private fun dp(value: Float): Int = (value * density).roundToInt()

    private val markerSizePx = dp(46f)
    private val markerHalfPx = markerSizePx / 2

    private var controlBarView: View? = null
    private var controlBarParams: WindowManager.LayoutParams? = null
    private var isCollapsed = false

    private var swipeConnectorView: SwipeConnectorOverlayView? = null
    private var stepPopupView: View? = null
    private var saveToastView: View? = null
    private var saveToastJob: Job? = null
    private var warningBannerView: View? = null
    private var warningBannerJob: Job? = null
    private var barFlashJob: Job? = null

    private var playPauseBtn: TextView? = null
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
        addControlBarView()
        refreshMarkers()
        AutomationBridge.setOverlayVisible(true)
    }

    fun hideOverlay() {
        isCollapsed = false
        dismissStepPopup()
        dismissSaveToast()
        dismissWarningBanner()
        barFlashJob?.cancel()
        barFlashJob = null
        removeAllMarkers()
        swipeConnectorView?.let { safeRemoveView(it) }
        swipeConnectorView = null
        controlBarView?.let { safeRemoveView(it) }
        controlBarView = null
        controlBarParams = null
        playPauseBtn = null
        keySummaryRow = null
        AutomationBridge.setOverlayVisible(false)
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

    fun updateRunningState(isRunning: Boolean, activeStepIndex: Int) {
        applyMarkersState(isRunning = isRunning, activeStepIndex = activeStepIndex)

        if (isRunning) {
            dismissStepPopup()
        }

        playPauseBtn?.apply {
            text = if (isRunning) "⏸" else "▶"
            background = pillDrawable(
                fillColor = if (isRunning) Color.parseColor("#FFB300") else Color.parseColor("#00E676"),
                cornerRadiusPx = dp(16f).toFloat(),
            )
            setTextColor(Color.parseColor("#081018"))
        }
    }

    fun refreshMarkers() {
        if (controlBarView == null) return
        removeAllMarkers()

        val steps = AutomationBridge.activeProfile.value?.steps.orEmpty()
        val isRunning = AutomationBridge.isRunning.value
        val activeIdx = AutomationBridge.activeStepIndex.value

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

        updateKeySummaryChips(steps)
        swipeConnectorView?.updateSteps(steps)
        applyMarkersState(isRunning = isRunning, activeStepIndex = activeIdx)
    }

    private fun applyMarkersState(isRunning: Boolean, activeStepIndex: Int) {
        val shouldHide = isCollapsed
        val makeUntouchable = isRunning || shouldHide
        val markerFlags = baseOverlayFlags() or if (makeUntouchable) {
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            0
        }

        swipeConnectorView?.visibility = if (shouldHide) View.GONE else View.VISIBLE

        markerEntries.forEach { entry ->
            val targetVisibility = if (shouldHide) View.GONE else View.VISIBLE
            if (entry.view.visibility != targetVisibility) {
                entry.view.visibility = targetVisibility
            }
            if (entry.params.flags != markerFlags) {
                entry.params.flags = markerFlags
                safeUpdateView(entry.view, entry.params)
            }
            val isActive = isRunning && entry.stepIndex == activeStepIndex
            styleMarkerView(entry.view, entry.stepIndex, entry.isSwipeEnd, isActive)
        }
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    private fun addSwipeConnectorView() {
        val (w, h) = screenDimensions()
        val connector = SwipeConnectorOverlayView(context, density)
        val params = createOverlayParams(
            width = w,
            height = h,
            x = 0,
            y = 0,
            extraFlags = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
        )
        windowManager.addView(connector, params)
        swipeConnectorView = connector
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
            AutomationBridge.sendCommand(ServiceCommand.ToggleExecution)
        }
        playPauseBtn = playBtn
        barContainer.addView(playBtn, buttonLayoutParams())

        val collapsibleGroup = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        collapsibleGroup.addView(
            createBarButton(
                label = "+",
                bgColor = Color.parseColor("#1E293B"),
                textColor = Color.parseColor("#00E5FF"),
                bold = true,
            ) {
                addStepToActiveProfile(ActionType.TAP)
            },
            buttonLayoutParams(),
        )

        collapsibleGroup.addView(
            createBarButton(
                label = "↗",
                bgColor = Color.parseColor("#1E293B"),
                textColor = Color.parseColor("#38BDF8"),
                bold = true,
            ) {
                addStepToActiveProfile(ActionType.SWIPE)
            },
            buttonLayoutParams(),
        )

        collapsibleGroup.addView(
            createBarButton(
                label = "−",
                bgColor = Color.parseColor("#1E293B"),
                textColor = Color.parseColor("#F87171"),
                bold = true,
            ) {
                removeLastStepFromActiveProfile()
            },
            buttonLayoutParams(),
        )

        val keyChips = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        keySummaryRow = keyChips
        collapsibleGroup.addView(keyChips)

        collapsibleGroup.addView(
            createBarButton(
                label = "💾",
                bgColor = Color.parseColor("#17253B"),
                textColor = Color.parseColor("#E2E8F0"),
                bold = false,
            ) {
                persistActiveProfile(showConfirmation = true)
            },
            buttonLayoutParams(),
        )

        barContainer.addView(collapsibleGroup)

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
            collapsibleGroup.visibility = if (isCollapsed) View.GONE else View.VISIBLE
            if (isCollapsed) {
                dismissStepPopup()
            }
            applyMarkersState(
                isRunning = AutomationBridge.isRunning.value,
                activeStepIndex = AutomationBridge.activeStepIndex.value,
            )
        }
        barContainer.addView(collapseBtn, buttonLayoutParams())

        val closeBtn = createBarButton(
            label = "✕",
            bgColor = Color.parseColor("#3D1216"),
            textColor = Color.parseColor("#FF5252"),
            bold = true,
        ) {
            AutomationBridge.sendCommand(ServiceCommand.StopExecution)
            hideOverlay()
        }
        barContainer.addView(closeBtn, buttonLayoutParams())

        val params = createOverlayParams(
            width = WindowManager.LayoutParams.WRAP_CONTENT,
            height = WindowManager.LayoutParams.WRAP_CONTENT,
            x = dp(12f),
            y = (screenH * 0.22f).roundToInt(),
        )

        attachDragBehavior(dragHandle, barContainer, params) { _, _ -> }

        windowManager.addView(barContainer, params)
        controlBarView = barContainer
        controlBarParams = params
    }

    private fun buttonLayoutParams(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(dp(38f), dp(36f)).apply {
            topMargin = dp(4f)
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

        val container = FrameLayout(context).apply {
            layoutParams = FrameLayout.LayoutParams(markerSizePx, markerSizePx)
            visibility = if (isCollapsed) View.GONE else View.VISIBLE
        }
        val labelView = TextView(context).apply {
            text = when {
                step.actionType.isSwipeAction && !isSwipeEnd -> "${stepIndex + 1}A"
                step.actionType.isSwipeAction && isSwipeEnd -> "${stepIndex + 1}B"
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
            extraFlags = if (isRunning || isCollapsed) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0,
        )

        var downRawX = 0f
        var downRawY = 0f
        var startParamX = 0
        var startParamY = 0
        var moved = false

        container.setOnTouchListener { view, event ->
            if (AutomationBridge.isRunning.value || isCollapsed) return@setOnTouchListener false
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

                    val loc = IntArray(2)
                    view.getLocationOnScreen(loc)
                    val cx = loc[0] + markerHalfPx.toFloat()
                    val cy = loc[1] + markerHalfPx.toFloat()
                    updateStepCoordinate(stepIndex, isSwipeEnd, cx, cy, persist = false)
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        showStepPopup(stepIndex)
                    } else {
                        val loc = IntArray(2)
                        view.getLocationOnScreen(loc)
                        val cx = loc[0] + markerHalfPx.toFloat()
                        val cy = loc[1] + markerHalfPx.toFloat()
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
        val strokeColor = when {
            isActive -> Color.parseColor("#00E676")
            isSwipeEnd -> Color.parseColor("#38BDF8")
            else -> Color.parseColor("#00E5FF")
        }
        val fillColor = when {
            isActive -> Color.parseColor("#8800E676")
            isSwipeEnd -> Color.parseColor("#660284C7")
            else -> Color.parseColor("#730B1425")
        }
        view.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fillColor)
            setStroke(dp(if (isActive) 3f else 2f), strokeColor)
        }
        val tv = (view as? FrameLayout)?.getChildAt(0) as? TextView
        val steps = AutomationBridge.activeProfile.value?.steps.orEmpty()
        val step = steps.getOrNull(stepIndex)
        if (tv != null && step != null) {
            tv.text = when {
                step.actionType.isSwipeAction && !isSwipeEnd -> "${stepIndex + 1}A"
                step.actionType.isSwipeAction && isSwipeEnd -> "${stepIndex + 1}B"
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
            if (idx != stepIndex) step
            else if (isSwipeEnd) step.copy(endX = cx, endY = cy)
            else step.copy(x = cx, y = cy)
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
            delay(1800L)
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
        listOf(-100L to "-100", -25L to "-25", 25L to "+25", 100L to "+100").forEach { (delta, lbl) ->
            val btn = TextView(context).apply {
                text = lbl
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                gravity = Gravity.CENTER
                setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
                background = pillDrawable(Color.parseColor("#1E293B"), cornerRadiusPx = dp(10f).toFloat())
                setOnClickListener {
                    val updated = (step.delayAfterMs + delta).coerceIn(30L, 60000L)
                    step = step.copy(delayAfterMs = updated)
                    delayLabel.text = "$delayPrefix: ${updated} ms"
                    applyEditedStep(stepIndex, step)
                }
            }
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(4f)
            }
            delayRow.addView(btn, lp)
        }
        card.addView(delayRow)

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
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(10f) }
            card.addView(modeToggle, lp)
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

        val params = createOverlayParams(
            width = dp(260f),
            height = WindowManager.LayoutParams.WRAP_CONTENT,
            x = (w - dp(260f)) / 2,
            y = (h / 3),
        )
        windowManager.addView(card, params)
        stepPopupView = card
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
            if (view.isAttachedToWindow) {
                windowManager.removeView(view)
            }
        } catch (_: Exception) {
        }
    }

    private fun safeUpdateView(view: View, params: WindowManager.LayoutParams) {
        try {
            if (view.isAttachedToWindow) {
                windowManager.updateViewLayout(view, params)
            }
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
        pathEffect = DashPathEffect(floatArrayOf(10f * density, 6f * density), 0f)
    }

    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF00E5FF")
        strokeWidth = 3f * density
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    fun updateSteps(steps: List<AutomationStepEntity>) {
        swipes = steps.filter { it.actionType.isSwipeAction }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        swipes.forEach { s ->
            canvas.drawLine(s.x, s.y, s.endX, s.endY, linePaint)
            val angle = atan2((s.endY - s.y).toDouble(), (s.endX - s.x).toDouble())
            val headLen = 14f * density
            val x1 = s.endX - (headLen * cos(angle - Math.PI / 6)).toFloat()
            val y1 = s.endY - (headLen * sin(angle - Math.PI / 6)).toFloat()
            val x2 = s.endX - (headLen * cos(angle + Math.PI / 6)).toFloat()
            val y2 = s.endY - (headLen * sin(angle + Math.PI / 6)).toFloat()
            canvas.drawLine(s.endX, s.endY, x1, y1, arrowPaint)
            canvas.drawLine(s.endX, s.endY, x2, y2, arrowPaint)
        }
    }
}
