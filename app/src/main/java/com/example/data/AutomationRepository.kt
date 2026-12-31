package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.Flow

class AutomationRepository(
    private val dao: AutomationDao,
    private val prefs: UserPreferencesStore,
) {
    val allProfiles: Flow<List<AutomationProfileWithSteps>> = dao.observeAllProfiles()
    val userSettings: Flow<UserSettings> = prefs.settingsFlow

    fun observeProfile(profileId: Long): Flow<AutomationProfileWithSteps?> =
        dao.observeProfile(profileId)

    suspend fun getProfileOnce(profileId: Long): AutomationProfileWithSteps? =
        dao.getProfileOnce(profileId)

    suspend fun saveProfile(
        profile: AutomationProfileEntity,
        steps: List<AutomationStepEntity>,
    ): Long {
        val savedId = dao.saveProfileWithSteps(profile, steps)
        prefs.setActiveProfileId(savedId)
        return savedId
    }

    suspend fun createQuickProfile(
        name: String,
        mode: ProfileMode,
        centerX: Float,
        centerY: Float,
    ): Long {
        val profile = AutomationProfileEntity(
            name = name,
            mode = mode,
            repeatMode = RepeatMode.INFINITE,
            repeatCount = 50,
            durationSeconds = 60,
            randomDelayMaxMs = if (mode == ProfileMode.ACTION_SIMULATION) 0 else 20,
            randomOffsetPx = if (mode == ProfileMode.ACTION_SIMULATION) 0 else 4,
        )
        val initialSteps = when (mode) {
            ProfileMode.SINGLE_POINT -> listOf(
                AutomationStepEntity(
                    profileId = 0L,
                    orderIndex = 0,
                    actionType = ActionType.TAP,
                    label = "Điểm chạm chính",
                    x = centerX,
                    y = centerY,
                    holdDurationMs = 50L,
                    delayAfterMs = 200L,
                )
            )

            ProfileMode.MULTI_SEQUENCE -> listOf(
                AutomationStepEntity(
                    profileId = 0L,
                    orderIndex = 0,
                    actionType = ActionType.TAP,
                    label = "Bước 1",
                    x = centerX,
                    y = (centerY - 140f).coerceAtLeast(180f),
                    holdDurationMs = 55L,
                    delayAfterMs = 400L,
                ),
                AutomationStepEntity(
                    profileId = 0L,
                    orderIndex = 1,
                    actionType = ActionType.TAP,
                    label = "Bước 2",
                    x = centerX,
                    y = centerY + 140f,
                    holdDurationMs = 55L,
                    delayAfterMs = 450L,
                ),
            )

            ProfileMode.ACTION_SIMULATION -> emptyList()
        }
        return saveProfile(profile, initialSteps)
    }

    suspend fun duplicateProfile(source: AutomationProfileWithSteps): Long {
        val copyProfile = source.profile.copy(
            id = 0L,
            name = "${source.profile.name} (Bản sao)",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
        )
        return saveProfile(copyProfile, source.steps)
    }

    suspend fun deleteProfile(profileId: Long) {
        dao.deleteProfileById(profileId)
    }

    suspend fun setActiveProfileId(profileId: Long) {
        prefs.setActiveProfileId(profileId)
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        prefs.setDarkTheme(enabled)
    }

    suspend fun setHapticFeedback(enabled: Boolean) {
        prefs.setHapticFeedback(enabled)
    }

    suspend fun setLanguage(language: AppLanguage) {
        prefs.setLanguage(language)
    }

    companion object {
        @Volatile
        private var INSTANCE: AutomationRepository? = null

        fun getInstance(context: Context): AutomationRepository {
            return INSTANCE ?: synchronized(this) {
                val appContext = context.applicationContext
                INSTANCE ?: AutomationRepository(
                    dao = AppDatabase.getInstance(appContext).automationDao(),
                    prefs = UserPreferencesStore(appContext),
                ).also { INSTANCE = it }
            }
        }
    }
}
