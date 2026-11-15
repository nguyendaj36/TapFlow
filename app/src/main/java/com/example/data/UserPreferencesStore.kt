package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.tapFlowDataStore by preferencesDataStore(name = "tapflow_preferences")

data class UserSettings(
    val isDarkTheme: Boolean = true,
    val hapticFeedback: Boolean = true,
    val activeProfileId: Long = -1L,
    val language: AppLanguage = AppLanguage.VI,
)

class UserPreferencesStore(private val context: Context) {
    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback")
        val ACTIVE_PROFILE_ID = longPreferencesKey("active_profile_id")
        val LANGUAGE = stringPreferencesKey("app_language")
    }

    val settingsFlow: Flow<UserSettings> = context.tapFlowDataStore.data.map { prefs ->
        val langCode = prefs[Keys.LANGUAGE] ?: AppLanguage.VI.code
        val language = AppLanguage.entries.firstOrNull { it.code == langCode } ?: AppLanguage.VI
        UserSettings(
            isDarkTheme = prefs[Keys.DARK_THEME] ?: true,
            hapticFeedback = prefs[Keys.HAPTIC_FEEDBACK] ?: true,
            activeProfileId = prefs[Keys.ACTIVE_PROFILE_ID] ?: -1L,
            language = language,
        )
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.tapFlowDataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setHapticFeedback(enabled: Boolean) {
        context.tapFlowDataStore.edit { it[Keys.HAPTIC_FEEDBACK] = enabled }
    }

    suspend fun setActiveProfileId(profileId: Long) {
        context.tapFlowDataStore.edit { it[Keys.ACTIVE_PROFILE_ID] = profileId }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.tapFlowDataStore.edit { it[Keys.LANGUAGE] = language.code }
    }
}
