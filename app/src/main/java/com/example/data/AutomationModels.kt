package com.example.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

enum class AppLanguage(val code: String, val nativeName: String) {
    VI("vi", "Tiếng Việt"),
    EN("en", "English"),
}

enum class ActionType(
    val displayName: String,
    val displayNameEn: String,
    val shortCode: String,
    val shortCodeEn: String,
    val isCoordinateAction: Boolean,
    val isSwipeAction: Boolean = false,
) {
    TAP("Chạm", "Tap", "CHẠM", "TAP", isCoordinateAction = true),
    LONG_PRESS("Nhấn giữ", "Long press", "GIỮ", "HOLD", isCoordinateAction = true),
    SWIPE("Vuốt màn hình", "Swipe", "VUỐT", "SWIPE", isCoordinateAction = true, isSwipeAction = true),
    MULTI_TOUCH("Đa ngón / Thu phóng", "Multi-Touch / Zoom", "ĐA NGÓN", "MULTI", isCoordinateAction = true),
    KEY_BACK("Phím Quay lại (Back)", "Back Key", "BACK", "BACK", isCoordinateAction = false),
    KEY_HOME("Phím Trang chủ (Home)", "Home Key", "HOME", "HOME", isCoordinateAction = false),
    KEY_RECENTS("Phím Đa nhiệm", "Recents Key", "ĐA NHIỆM", "RECENTS", isCoordinateAction = false),
    KEY_NOTIFICATIONS("Mở Thông báo", "Notifications", "THÔNG BÁO", "NOTIF", isCoordinateAction = false);

    fun localizedName(lang: AppLanguage): String = if (lang == AppLanguage.EN) displayNameEn else displayName
    fun localizedShortCode(lang: AppLanguage): String = if (lang == AppLanguage.EN) shortCodeEn else shortCode
}

data class RecordedStroke(
    val startOffsetMs: Long,
    val durationMs: Long,
    val points: List<Pair<Float, Float>>,
)

enum class ProfileMode(val displayName: String, val displayNameEn: String) {
    SINGLE_POINT("Chạm 1 điểm", "Single Point"),
    MULTI_SEQUENCE("Chuỗi đa điểm & phím", "Multi-Point & Keys"),
    ACTION_SIMULATION("Mô phỏng hành động", "Action Simulation");

    fun localizedName(lang: AppLanguage): String = if (lang == AppLanguage.EN) displayNameEn else displayName
}

enum class RepeatMode(val displayName: String, val displayNameEn: String) {
    INFINITE("Lặp vô hạn", "Infinite"),
    COUNT("Theo số vòng", "Loop Count"),
    DURATION_SECONDS("Theo thời gian", "Duration");

    fun localizedName(lang: AppLanguage): String = if (lang == AppLanguage.EN) displayNameEn else displayName
}

@Entity(tableName = "automation_profiles")
data class AutomationProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val mode: ProfileMode = ProfileMode.MULTI_SEQUENCE,
    val repeatMode: RepeatMode = RepeatMode.INFINITE,
    val repeatCount: Int = 50,
    val durationSeconds: Int = 60,
    val randomDelayMaxMs: Int = 25,
    val randomOffsetPx: Int = 6,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "automation_steps",
    foreignKeys = [
        ForeignKey(
            entity = AutomationProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index(value = ["profileId"])],
)
data class AutomationStepEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val profileId: Long,
    val orderIndex: Int,
    val actionType: ActionType = ActionType.TAP,
    val label: String = "",
    val x: Float = 540f,
    val y: Float = 960f,
    val endX: Float = 540f,
    val endY: Float = 520f,
    val holdDurationMs: Long = 60L,
    val delayAfterMs: Long = 350L,
    val pathPoints: String = "",
) {
    fun decodePathPoints(): List<Pair<Float, Float>> {
        if (pathPoints.isBlank() || pathPoints.startsWith(MULTI_PREFIX)) return emptyList()
        return parsePointList(pathPoints)
    }

    fun decodeMultiStrokes(): List<RecordedStroke> {
        if (pathPoints.startsWith(MULTI_PREFIX)) {
            val payload = pathPoints.removePrefix(MULTI_PREFIX)
            if (payload.isBlank()) return emptyList()
            return payload.split('|').mapNotNull { token ->
                val colonIdx = token.indexOf(':')
                if (colonIdx <= 0) return@mapNotNull null
                val timingParts = token.substring(0, colonIdx).split(',')
                if (timingParts.size != 2) return@mapNotNull null
                val startOffset = timingParts[0].toLongOrNull()?.coerceIn(0L, 60000L) ?: 0L
                val duration = timingParts[1].toLongOrNull()?.coerceIn(25L, 60000L) ?: 200L
                val pts = parsePointList(token.substring(colonIdx + 1))
                if (pts.isEmpty()) return@mapNotNull null
                RecordedStroke(
                    startOffsetMs = startOffset,
                    durationMs = duration,
                    points = pts,
                )
            }
        }
        val singlePts = decodePathPoints()
        if (singlePts.size >= 2) {
            return listOf(
                RecordedStroke(
                    startOffsetMs = 0L,
                    durationMs = holdDurationMs.coerceIn(25L, 60000L),
                    points = singlePts,
                )
            )
        }
        return emptyList()
    }

    fun shiftedTo(newX: Float, newY: Float): AutomationStepEntity {
        val clampedX = newX.coerceAtLeast(1f)
        val clampedY = newY.coerceAtLeast(1f)
        val dx = clampedX - x
        val dy = clampedY - y
        return when {
            actionType == ActionType.MULTI_TOUCH -> {
                val strokes = decodeMultiStrokes()
                if (strokes.isNotEmpty()) {
                    val shifted = strokes.map { stroke ->
                        stroke.copy(
                            points = stroke.points.map { (px, py) ->
                                (px + dx).coerceAtLeast(1f) to (py + dy).coerceAtLeast(1f)
                            },
                        )
                    }
                    copy(
                        x = clampedX,
                        y = clampedY,
                        endX = (endX + dx).coerceAtLeast(1f),
                        endY = (endY + dy).coerceAtLeast(1f),
                        pathPoints = encodeMultiStrokes(shifted),
                    )
                } else {
                    copy(x = clampedX, y = clampedY)
                }
            }
            actionType.isSwipeAction -> {
                val poly = decodePathPoints()
                if (poly.size >= 2) {
                    val shifted = poly.map { (px, py) ->
                        (px + dx).coerceAtLeast(1f) to (py + dy).coerceAtLeast(1f)
                    }
                    copy(
                        x = clampedX,
                        y = clampedY,
                        endX = (endX + dx).coerceAtLeast(1f),
                        endY = (endY + dy).coerceAtLeast(1f),
                        pathPoints = encodePathPoints(shifted),
                    )
                } else {
                    copy(
                        x = clampedX,
                        y = clampedY,
                        endX = (endX + dx).coerceAtLeast(1f),
                        endY = (endY + dy).coerceAtLeast(1f),
                    )
                }
            }
            else -> copy(x = clampedX, y = clampedY)
        }
    }

    fun withHoldDuration(newDurationMs: Long): AutomationStepEntity {
        val clamped = when (actionType) {
            ActionType.TAP -> newDurationMs.coerceIn(20L, 1000L)
            ActionType.LONG_PRESS -> newDurationMs.coerceIn(100L, 60000L)
            ActionType.SWIPE -> newDurationMs.coerceIn(40L, 60000L)
            ActionType.MULTI_TOUCH -> newDurationMs.coerceIn(25L, 60000L)
            else -> newDurationMs.coerceIn(20L, 60000L)
        }
        if (actionType == ActionType.MULTI_TOUCH) {
            val strokes = decodeMultiStrokes()
            if (strokes.isNotEmpty()) {
                val oldTotal = strokes.maxOf { it.startOffsetMs + it.durationMs }.coerceAtLeast(1L)
                val scale = clamped.toDouble() / oldTotal.toDouble()
                val scaledStrokes = strokes.map { stroke ->
                    val newStart = (stroke.startOffsetMs * scale).toLong().coerceIn(0L, (clamped - 25L).coerceAtLeast(0L))
                    val maxDur = (clamped - newStart).coerceAtLeast(25L)
                    val newDur = (stroke.durationMs * scale).toLong().coerceIn(25L, maxDur)
                    stroke.copy(startOffsetMs = newStart, durationMs = newDur)
                }
                val actualTotal = scaledStrokes.maxOf { it.startOffsetMs + it.durationMs }.coerceAtLeast(clamped)
                return copy(
                    holdDurationMs = actualTotal,
                    pathPoints = encodeMultiStrokes(scaledStrokes),
                )
            }
        }
        return copy(holdDurationMs = clamped)
    }

    companion object {
        private const val MULTI_PREFIX = "M:"

        private fun parsePointList(raw: String): List<Pair<Float, Float>> {
            if (raw.isBlank()) return emptyList()
            return raw.split(';').mapNotNull { token ->
                val parts = token.split(',')
                if (parts.size != 2) return@mapNotNull null
                val px = parts[0].toFloatOrNull() ?: return@mapNotNull null
                val py = parts[1].toFloatOrNull() ?: return@mapNotNull null
                px to py
            }
        }

        fun encodePathPoints(points: List<Pair<Float, Float>>): String {
            if (points.size < 2) return ""
            return points.joinToString(";") { (px, py) ->
                "${px.toInt()},${py.toInt()}"
            }
        }

        fun encodeMultiStrokes(strokes: List<RecordedStroke>): String {
            if (strokes.isEmpty()) return ""
            val encoded = strokes.mapNotNull { stroke ->
                if (stroke.points.isEmpty()) return@mapNotNull null
                val ptsStr = stroke.points.joinToString(";") { (px, py) ->
                    "${px.toInt()},${py.toInt()}"
                }
                "${stroke.startOffsetMs.coerceIn(0L, 60000L)},${stroke.durationMs.coerceIn(25L, 60000L)}:$ptsStr"
            }
            if (encoded.isEmpty()) return ""
            return MULTI_PREFIX + encoded.joinToString("|")
        }
    }
}

data class AutomationProfileWithSteps(
    @Embedded val profile: AutomationProfileEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "profileId",
    )
    val rawSteps: List<AutomationStepEntity>,
) {
    val steps: List<AutomationStepEntity>
        get() = rawSteps.sortedBy { it.orderIndex }

    val estimatedCycleMs: Long
        get() = steps.sumOf { step ->
            val gestureMs = when (step.actionType) {
                ActionType.TAP -> step.holdDurationMs.coerceAtLeast(20L)
                ActionType.LONG_PRESS -> step.holdDurationMs.coerceAtLeast(100L)
                ActionType.SWIPE, ActionType.MULTI_TOUCH -> step.holdDurationMs.coerceAtLeast(40L)
                else -> 60L
            }
            gestureMs + step.delayAfterMs.coerceAtLeast(30L)
        }
}

data class TapLogEntry(
    val id: Long,
    val timestampMs: Long,
    val actionType: ActionType,
    val description: String,
    val success: Boolean,
)
