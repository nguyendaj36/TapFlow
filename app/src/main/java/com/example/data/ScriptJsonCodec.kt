package com.example.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.Normalizer
import java.util.Locale

@Serializable
data class ScriptExportPoint(
    val x: Float,
    val y: Float,
)

@Serializable
data class ScriptExportStroke(
    val startOffsetMs: Long = 0L,
    val durationMs: Long = 200L,
    val points: List<ScriptExportPoint> = emptyList(),
)

@Serializable
data class ScriptExportStep(
    val actionType: String,
    val label: String = "",
    val x: Float = 540f,
    val y: Float = 960f,
    val endX: Float? = null,
    val endY: Float? = null,
    val holdDurationMs: Long = 60L,
    val delayAfterMs: Long = 350L,
    val pathPoints: List<ScriptExportPoint> = emptyList(),
    val strokes: List<ScriptExportStroke> = emptyList(),
)

@Serializable
data class ScriptExportPayload(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val name: String,
    val mode: String = ProfileMode.MULTI_SEQUENCE.name,
    val repeatMode: String = RepeatMode.INFINITE.name,
    val repeatCount: Int = 50,
    val durationSeconds: Int = 60,
    val randomDelayMaxMs: Int = 0,
    val randomOffsetPx: Int = 0,
    val steps: List<ScriptExportStep> = emptyList(),
)

const val CURRENT_SCHEMA_VERSION = 1

sealed interface ScriptImportResult {
    data class Success(
        val profile: AutomationProfileEntity,
        val steps: List<AutomationStepEntity>,
    ) : ScriptImportResult

    data class Error(
        val message: String,
    ) : ScriptImportResult
}

object ScriptJsonCodec {
    const val MAX_IMPORT_BYTES = 2 * 1024 * 1024

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
        isLenient = false
    }

    fun encodeProfile(profileWithSteps: AutomationProfileWithSteps): String {
        val profile = profileWithSteps.profile
        val exportSteps = profileWithSteps.steps.map { step ->
            when (step.actionType) {
                ActionType.MULTI_TOUCH -> {
                    val strokes = step.decodeMultiStrokes().map { stroke ->
                        ScriptExportStroke(
                            startOffsetMs = stroke.startOffsetMs,
                            durationMs = stroke.durationMs,
                            points = stroke.points.map { (px, py) -> ScriptExportPoint(px, py) },
                        )
                    }
                    ScriptExportStep(
                        actionType = step.actionType.name,
                        label = step.label,
                        x = step.x,
                        y = step.y,
                        endX = step.endX,
                        endY = step.endY,
                        holdDurationMs = step.holdDurationMs,
                        delayAfterMs = step.delayAfterMs,
                        strokes = strokes,
                    )
                }

                ActionType.SWIPE -> {
                    val poly = step.decodePathPoints().map { (px, py) ->
                        ScriptExportPoint(px, py)
                    }
                    ScriptExportStep(
                        actionType = step.actionType.name,
                        label = step.label,
                        x = step.x,
                        y = step.y,
                        endX = step.endX,
                        endY = step.endY,
                        holdDurationMs = step.holdDurationMs,
                        delayAfterMs = step.delayAfterMs,
                        pathPoints = poly,
                    )
                }

                ActionType.TAP, ActionType.LONG_PRESS -> ScriptExportStep(
                    actionType = step.actionType.name,
                    label = step.label,
                    x = step.x,
                    y = step.y,
                    holdDurationMs = step.holdDurationMs,
                    delayAfterMs = step.delayAfterMs,
                )

                else -> ScriptExportStep(
                    actionType = step.actionType.name,
                    label = step.label,
                    holdDurationMs = step.holdDurationMs,
                    delayAfterMs = step.delayAfterMs,
                )
            }
        }

        val payload = ScriptExportPayload(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            name = profile.name,
            mode = profile.mode.name,
            repeatMode = profile.repeatMode.name,
            repeatCount = profile.repeatCount,
            durationSeconds = profile.durationSeconds,
            randomDelayMaxMs = profile.randomDelayMaxMs,
            randomOffsetPx = profile.randomOffsetPx,
            steps = exportSteps,
        )
        return json.encodeToString(payload)
    }

    fun buildTemplateJson(
        language: AppLanguage,
        screenWidth: Float = 1080f,
        screenHeight: Float = 2400f,
    ): String {
        val w = screenWidth.coerceAtLeast(360f)
        val h = screenHeight.coerceAtLeast(640f)
        val isEn = language == AppLanguage.EN

        val cx = (w * 0.5f).toInt().toFloat()
        val cy = (h * 0.5f).toInt().toFloat()

        val payload = ScriptExportPayload(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            name = if (isEn) "TapFlow Sample Script" else "Kịch bản mẫu TapFlow",
            mode = ProfileMode.ACTION_SIMULATION.name,
            repeatMode = RepeatMode.COUNT.name,
            repeatCount = 3,
            durationSeconds = 60,
            randomDelayMaxMs = 0,
            randomOffsetPx = 0,
            steps = listOf(
                ScriptExportStep(
                    actionType = ActionType.TAP.name,
                    label = if (isEn) "Sample Tap" else "Chạm mẫu",
                    x = cx,
                    y = (h * 0.42f).toInt().toFloat(),
                    holdDurationMs = 50L,
                    delayAfterMs = 1000L,
                ),
                ScriptExportStep(
                    actionType = ActionType.LONG_PRESS.name,
                    label = if (isEn) "Sample Long Press" else "Nhấn giữ mẫu",
                    x = cx,
                    y = cy,
                    holdDurationMs = 800L,
                    delayAfterMs = 1200L,
                ),
                ScriptExportStep(
                    actionType = ActionType.SWIPE.name,
                    label = if (isEn) "Sample Swipe Up" else "Vuốt lên mẫu",
                    x = cx,
                    y = (h * 0.68f).toInt().toFloat(),
                    endX = cx,
                    endY = (h * 0.34f).toInt().toFloat(),
                    holdDurationMs = 350L,
                    delayAfterMs = 1500L,
                    pathPoints = listOf(
                        ScriptExportPoint(cx, (h * 0.68f).toInt().toFloat()),
                        ScriptExportPoint((w * 0.53f).toInt().toFloat(), (h * 0.51f).toInt().toFloat()),
                        ScriptExportPoint(cx, (h * 0.34f).toInt().toFloat()),
                    ),
                ),
                ScriptExportStep(
                    actionType = ActionType.MULTI_TOUCH.name,
                    label = if (isEn) "Sample 2-Finger Zoom" else "Thu phóng 2 ngón mẫu",
                    x = (w * 0.38f).toInt().toFloat(),
                    y = (h * 0.48f).toInt().toFloat(),
                    endX = (w * 0.62f).toInt().toFloat(),
                    endY = (h * 0.52f).toInt().toFloat(),
                    holdDurationMs = 420L,
                    delayAfterMs = 1000L,
                    strokes = listOf(
                        ScriptExportStroke(
                            startOffsetMs = 0L,
                            durationMs = 420L,
                            points = listOf(
                                ScriptExportPoint((w * 0.38f).toInt().toFloat(), (h * 0.48f).toInt().toFloat()),
                                ScriptExportPoint((w * 0.22f).toInt().toFloat(), (h * 0.42f).toInt().toFloat()),
                            ),
                        ),
                        ScriptExportStroke(
                            startOffsetMs = 10L,
                            durationMs = 410L,
                            points = listOf(
                                ScriptExportPoint((w * 0.62f).toInt().toFloat(), (h * 0.52f).toInt().toFloat()),
                                ScriptExportPoint((w * 0.78f).toInt().toFloat(), (h * 0.58f).toInt().toFloat()),
                            ),
                        ),
                    ),
                ),
                ScriptExportStep(
                    actionType = ActionType.KEY_BACK.name,
                    label = if (isEn) "Sample Back Key" else "Phím Back mẫu",
                    holdDurationMs = 50L,
                    delayAfterMs = 500L,
                ),
            ),
        )
        return json.encodeToString(payload)
    }

    fun decodeAndValidate(
        rawJson: String,
        language: AppLanguage = AppLanguage.VI,
    ): ScriptImportResult {
        val isEn = language == AppLanguage.EN
        val trimmed = rawJson.removePrefix("\uFEFF").trim()
        if (trimmed.isEmpty()) {
            return ScriptImportResult.Error(
                if (isEn) "The selected file is empty." else "Tệp đã chọn đang trống."
            )
        }
        if (trimmed.toByteArray(Charsets.UTF_8).size > MAX_IMPORT_BYTES) {
            return ScriptImportResult.Error(
                if (isEn) "File is too large (maximum 2 MB)." else "Tệp quá lớn (tối đa 2 MB)."
            )
        }

        val payload = try {
            json.decodeFromString<ScriptExportPayload>(trimmed)
        } catch (e: SerializationException) {
            val detail = e.message?.lineSequence()?.firstOrNull()?.take(180).orEmpty()
            return ScriptImportResult.Error(
                if (isEn) {
                    "Invalid JSON format. Please check syntax, commas, and field types.\n$detail"
                } else {
                    "Định dạng JSON không hợp lệ. Vui lòng kiểm tra dấu phẩy, ngoặc và kiểu dữ liệu.\n$detail"
                }
            )
        } catch (e: IllegalArgumentException) {
            val detail = e.message?.lineSequence()?.firstOrNull()?.take(180).orEmpty()
            return ScriptImportResult.Error(
                if (isEn) {
                    "Could not read script data.\n$detail"
                } else {
                    "Không thể đọc dữ liệu kịch bản.\n$detail"
                }
            )
        }

        if (payload.schemaVersion != CURRENT_SCHEMA_VERSION) {
            return ScriptImportResult.Error(
                if (isEn) {
                    "Unsupported schemaVersion: ${payload.schemaVersion}. Expected $CURRENT_SCHEMA_VERSION."
                } else {
                    "Phiên bản định dạng (schemaVersion) không được hỗ trợ: ${payload.schemaVersion}. Cần giá trị $CURRENT_SCHEMA_VERSION."
                }
            )
        }

        val scriptName = payload.name.trim()
        if (scriptName.isEmpty()) {
            return ScriptImportResult.Error(
                if (isEn) "Script name (\"name\") cannot be empty." else "Tên kịch bản (\"name\") không được để trống."
            )
        }

        val profileMode = parseEnum<ProfileMode>(payload.mode) ?: return ScriptImportResult.Error(
            if (isEn) {
                "Invalid \"mode\": \"${payload.mode}\". Allowed: ${ProfileMode.entries.joinToString { it.name }}."
            } else {
                "Giá trị \"mode\" không hợp lệ: \"${payload.mode}\". Hợp lệ: ${ProfileMode.entries.joinToString { it.name }}."
            }
        )

        val repeatMode = parseEnum<RepeatMode>(payload.repeatMode) ?: return ScriptImportResult.Error(
            if (isEn) {
                "Invalid \"repeatMode\": \"${payload.repeatMode}\". Allowed: ${RepeatMode.entries.joinToString { it.name }}."
            } else {
                "Giá trị \"repeatMode\" không hợp lệ: \"${payload.repeatMode}\". Hợp lệ: ${RepeatMode.entries.joinToString { it.name }}."
            }
        )

        if (payload.repeatCount <= 0) {
            return ScriptImportResult.Error(
                if (isEn) "\"repeatCount\" must be greater than 0." else "\"repeatCount\" phải lớn hơn 0."
            )
        }
        if (payload.durationSeconds <= 0) {
            return ScriptImportResult.Error(
                if (isEn) "\"durationSeconds\" must be greater than 0." else "\"durationSeconds\" phải lớn hơn 0."
            )
        }
        if (payload.randomDelayMaxMs < 0 || payload.randomOffsetPx < 0) {
            return ScriptImportResult.Error(
                if (isEn) {
                    "\"randomDelayMaxMs\" and \"randomOffsetPx\" cannot be negative."
                } else {
                    "\"randomDelayMaxMs\" và \"randomOffsetPx\" không được âm."
                }
            )
        }
        if (payload.steps.isEmpty()) {
            return ScriptImportResult.Error(
                if (isEn) {
                    "The script must contain at least 1 action in \"steps\"."
                } else {
                    "Kịch bản phải có ít nhất 1 hành động trong \"steps\"."
                }
            )
        }

        val validatedSteps = mutableListOf<AutomationStepEntity>()
        payload.steps.forEachIndexed { index, rawStep ->
            val stepNum = index + 1
            val actionType = parseEnum<ActionType>(rawStep.actionType)
                ?: return ScriptImportResult.Error(
                    if (isEn) {
                        "Step #$stepNum: invalid \"actionType\" (\"${rawStep.actionType}\"). Allowed: ${ActionType.entries.joinToString { it.name }}."
                    } else {
                        "Bước #$stepNum: \"actionType\" không hợp lệ (\"${rawStep.actionType}\"). Hợp lệ: ${ActionType.entries.joinToString { it.name }}."
                    }
                )

            if (rawStep.holdDurationMs < 0L) {
                return ScriptImportResult.Error(
                    if (isEn) {
                        "Step #$stepNum: \"holdDurationMs\" cannot be negative."
                    } else {
                        "Bước #$stepNum: \"holdDurationMs\" không được âm."
                    }
                )
            }
            if (rawStep.delayAfterMs < 0L) {
                return ScriptImportResult.Error(
                    if (isEn) {
                        "Step #$stepNum: \"delayAfterMs\" cannot be negative."
                    } else {
                        "Bước #$stepNum: \"delayAfterMs\" không được âm."
                    }
                )
            }

            val delayAfterMs = rawStep.delayAfterMs.coerceIn(30L, 60000L)
            val label = rawStep.label.trim().ifEmpty { "${actionType.localizedName(language)} $stepNum" }

            when (actionType) {
                ActionType.TAP, ActionType.LONG_PRESS -> {
                    if (!isValidCoord(rawStep.x) || !isValidCoord(rawStep.y)) {
                        return ScriptImportResult.Error(
                            if (isEn) {
                                "Step #$stepNum (${actionType.name}): coordinates x, y must be finite and >= 0."
                            } else {
                                "Bước #$stepNum (${actionType.name}): tọa độ x, y phải là số hợp lệ và >= 0."
                            }
                        )
                    }
                    val holdMs = if (actionType == ActionType.TAP) {
                        rawStep.holdDurationMs.coerceIn(20L, 1000L)
                    } else {
                        rawStep.holdDurationMs.coerceIn(100L, 60000L)
                    }
                    validatedSteps.add(
                        AutomationStepEntity(
                            profileId = 0L,
                            orderIndex = index,
                            actionType = actionType,
                            label = label,
                            x = rawStep.x.coerceAtLeast(1f),
                            y = rawStep.y.coerceAtLeast(1f),
                            holdDurationMs = holdMs,
                            delayAfterMs = delayAfterMs,
                        )
                    )
                }

                ActionType.SWIPE -> {
                    val pathErr = validatePoints(rawStep.pathPoints, stepNum, isEn, "pathPoints")
                    if (pathErr != null) return ScriptImportResult.Error(pathErr)

                    val poly = rawStep.pathPoints.map { it.x.coerceAtLeast(1f) to it.y.coerceAtLeast(1f) }
                    val sx: Float
                    val sy: Float
                    val ex: Float
                    val ey: Float

                    if (poly.size >= 2) {
                        sx = poly.first().first
                        sy = poly.first().second
                        ex = poly.last().first
                        ey = poly.last().second
                    } else {
                        val rawEndX = rawStep.endX
                        val rawEndY = rawStep.endY
                        if (rawEndX == null || rawEndY == null) {
                            return ScriptImportResult.Error(
                                if (isEn) {
                                    "Step #$stepNum (SWIPE): requires endX and endY (or at least 2 points in pathPoints)."
                                } else {
                                    "Bước #$stepNum (SWIPE): cần có endX và endY (hoặc ít nhất 2 điểm trong pathPoints)."
                                }
                            )
                        }
                        if (!isValidCoord(rawStep.x) || !isValidCoord(rawStep.y) ||
                            !isValidCoord(rawEndX) || !isValidCoord(rawEndY)
                        ) {
                            return ScriptImportResult.Error(
                                if (isEn) {
                                    "Step #$stepNum (SWIPE): coordinates x, y, endX, endY must be finite and >= 0."
                                } else {
                                    "Bước #$stepNum (SWIPE): tọa độ x, y, endX, endY phải là số hợp lệ và >= 0."
                                }
                            )
                        }
                        sx = rawStep.x.coerceAtLeast(1f)
                        sy = rawStep.y.coerceAtLeast(1f)
                        ex = rawEndX.coerceAtLeast(1f)
                        ey = rawEndY.coerceAtLeast(1f)
                    }

                    validatedSteps.add(
                        AutomationStepEntity(
                            profileId = 0L,
                            orderIndex = index,
                            actionType = ActionType.SWIPE,
                            label = label,
                            x = sx,
                            y = sy,
                            endX = ex,
                            endY = ey,
                            holdDurationMs = rawStep.holdDurationMs.coerceIn(40L, 60000L),
                            delayAfterMs = delayAfterMs,
                            pathPoints = if (poly.size >= 2) AutomationStepEntity.encodePathPoints(poly) else "",
                        )
                    )
                }

                ActionType.MULTI_TOUCH -> {
                    if (rawStep.strokes.isEmpty()) {
                        return ScriptImportResult.Error(
                            if (isEn) {
                                "Step #$stepNum (MULTI_TOUCH): \"strokes\" cannot be empty."
                            } else {
                                "Bước #$stepNum (MULTI_TOUCH): danh sách \"strokes\" không được để trống."
                            }
                        )
                    }
                    val convertedStrokes = mutableListOf<RecordedStroke>()
                    rawStep.strokes.forEachIndexed { sIdx, stroke ->
                        val fingerNum = sIdx + 1
                        if (stroke.startOffsetMs < 0L || stroke.durationMs <= 0L) {
                            return ScriptImportResult.Error(
                                if (isEn) {
                                    "Step #$stepNum, stroke #$fingerNum: startOffsetMs must be >= 0 and durationMs must be > 0."
                                } else {
                                    "Bước #$stepNum, ngón #$fingerNum: startOffsetMs phải >= 0 và durationMs phải > 0."
                                }
                            )
                        }
                        if (stroke.points.isEmpty()) {
                            return ScriptImportResult.Error(
                                if (isEn) {
                                    "Step #$stepNum, stroke #$fingerNum: \"points\" cannot be empty."
                                } else {
                                    "Bước #$stepNum, ngón #$fingerNum: danh sách \"points\" không được để trống."
                                }
                            )
                        }
                        val ptsErr = validatePoints(stroke.points, stepNum, isEn, "strokes[$sIdx].points")
                        if (ptsErr != null) return ScriptImportResult.Error(ptsErr)
                        val startOff = stroke.startOffsetMs.coerceIn(0L, 59900L)
                        val dur = stroke.durationMs.coerceIn(25L, (60000L - startOff).coerceAtLeast(25L))
                        convertedStrokes.add(
                            RecordedStroke(
                                startOffsetMs = startOff,
                                durationMs = dur,
                                points = stroke.points.map { it.x.coerceAtLeast(1f) to it.y.coerceAtLeast(1f) },
                            )
                        )
                    }
                    val firstStart = convertedStrokes.first().points.first()
                    val secondStart = convertedStrokes.getOrNull(1)?.points?.first() ?: firstStart
                    val maxStrokeEnd = convertedStrokes.maxOf { it.startOffsetMs + it.durationMs }
                    validatedSteps.add(
                        AutomationStepEntity(
                            profileId = 0L,
                            orderIndex = index,
                            actionType = ActionType.MULTI_TOUCH,
                            label = label,
                            x = firstStart.first,
                            y = firstStart.second,
                            endX = secondStart.first,
                            endY = secondStart.second,
                            holdDurationMs = maxStrokeEnd.coerceIn(40L, 60000L),
                            delayAfterMs = delayAfterMs,
                            pathPoints = AutomationStepEntity.encodeMultiStrokes(convertedStrokes),
                        )
                    )
                }

                ActionType.KEY_BACK,
                ActionType.KEY_HOME,
                ActionType.KEY_RECENTS,
                ActionType.KEY_NOTIFICATIONS,
                -> validatedSteps.add(
                    AutomationStepEntity(
                        profileId = 0L,
                        orderIndex = index,
                        actionType = actionType,
                        label = label,
                        holdDurationMs = rawStep.holdDurationMs.coerceIn(20L, 1000L),
                        delayAfterMs = delayAfterMs,
                    )
                )
            }
        }

        val now = System.currentTimeMillis()
        val profile = AutomationProfileEntity(
            id = 0L,
            name = scriptName,
            mode = profileMode,
            repeatMode = repeatMode,
            repeatCount = payload.repeatCount.coerceIn(1, 10000),
            durationSeconds = payload.durationSeconds.coerceIn(5, 36000),
            randomDelayMaxMs = payload.randomDelayMaxMs.coerceIn(0, 300),
            randomOffsetPx = payload.randomOffsetPx.coerceIn(0, 20),
            createdAt = now,
            updatedAt = now,
        )
        return ScriptImportResult.Success(profile = profile, steps = validatedSteps)
    }

    fun suggestedFileName(rawName: String): String {
        val normalized = Normalizer.normalize(rawName, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace('đ', 'd')
            .replace('Đ', 'D')
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(40)
        val base = normalized.ifEmpty { "tapflow_script" }
        return "$base.json"
    }

    private inline fun <reified T : Enum<T>> parseEnum(raw: String): T? {
        val target = raw.trim().uppercase(Locale.US)
        return enumValues<T>().firstOrNull { it.name == target }
    }

    private fun isValidCoord(value: Float): Boolean = value.isFinite() && value >= 0f

    private fun validatePoints(
        points: List<ScriptExportPoint>,
        stepNum: Int,
        isEn: Boolean,
        fieldName: String,
    ): String? {
        points.forEachIndexed { idx, p ->
            if (!isValidCoord(p.x) || !isValidCoord(p.y)) {
                return if (isEn) {
                    "Step #$stepNum: $fieldName[${idx}] has invalid coordinates (must be finite and >= 0)."
                } else {
                    "Bước #$stepNum: $fieldName[${idx}] có tọa độ không hợp lệ (phải là số hợp lệ và >= 0)."
                }
            }
        }
        return null
    }
}
