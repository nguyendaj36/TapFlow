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
    KEY_BACK("Phím Quay lại (Back)", "Back Key", "BACK", "BACK", isCoordinateAction = false),
    KEY_HOME("Phím Trang chủ (Home)", "Home Key", "HOME", "HOME", isCoordinateAction = false),
    KEY_RECENTS("Phím Đa nhiệm", "Recents Key", "ĐA NHIỆM", "RECENTS", isCoordinateAction = false),
    KEY_NOTIFICATIONS("Mở Thông báo", "Notifications", "THÔNG BÁO", "NOTIF", isCoordinateAction = false);

    fun localizedName(lang: AppLanguage): String = if (lang == AppLanguage.EN) displayNameEn else displayName
    fun localizedShortCode(lang: AppLanguage): String = if (lang == AppLanguage.EN) shortCodeEn else shortCode
}

enum class ProfileMode(val displayName: String, val displayNameEn: String) {
    SINGLE_POINT("Chạm 1 điểm", "Single Point"),
    MULTI_SEQUENCE("Chuỗi đa điểm & phím", "Multi-Point & Keys");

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
)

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
                ActionType.TAP -> step.holdDurationMs.coerceAtLeast(35L)
                ActionType.LONG_PRESS -> step.holdDurationMs.coerceAtLeast(300L)
                ActionType.SWIPE -> step.holdDurationMs.coerceAtLeast(200L)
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
