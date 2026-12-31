package com.example.service

import com.example.data.ActionType
import com.example.data.AppLanguage
import com.example.data.AutomationProfileEntity
import com.example.data.AutomationProfileWithSteps
import com.example.data.AutomationStepEntity
import com.example.data.ProfileMode
import com.example.data.RepeatMode
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface ServiceCommand {
    data object ShowOverlay : ServiceCommand
    data object HideOverlay : ServiceCommand
    data object StartExecution : ServiceCommand
    data object StopExecution : ServiceCommand
    data object ToggleExecution : ServiceCommand
    data object RefreshOverlayMarkers : ServiceCommand
    data object StartRecording : ServiceCommand
    data object StopRecording : ServiceCommand
    data object ToggleRecording : ServiceCommand
}

object AutomationBridge {
    private val _isServiceConnected = MutableStateFlow(false)
    val isServiceConnected: StateFlow<Boolean> = _isServiceConnected.asStateFlow()

    private val _isOverlayVisible = MutableStateFlow(false)
    val isOverlayVisible: StateFlow<Boolean> = _isOverlayVisible.asStateFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _recordedStepCount = MutableStateFlow(0)
    val recordedStepCount: StateFlow<Int> = _recordedStepCount.asStateFlow()

    private val _recordingElapsedMs = MutableStateFlow(0L)
    val recordingElapsedMs: StateFlow<Long> = _recordingElapsedMs.asStateFlow()

    private val _activeProfile = MutableStateFlow<AutomationProfileWithSteps?>(null)
    val activeProfile: StateFlow<AutomationProfileWithSteps?> = _activeProfile.asStateFlow()

    private val _activeStepIndex = MutableStateFlow(-1)
    val activeStepIndex: StateFlow<Int> = _activeStepIndex.asStateFlow()

    private val _hapticEnabled = MutableStateFlow(true)
    val hapticEnabled: StateFlow<Boolean> = _hapticEnabled.asStateFlow()

    private val _language = MutableStateFlow(AppLanguage.VI)
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    private val _commands = MutableSharedFlow<ServiceCommand>(extraBufferCapacity = 16)
    val commands: SharedFlow<ServiceCommand> = _commands.asSharedFlow()

    private val _warningEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val warningEvents: SharedFlow<String> = _warningEvents.asSharedFlow()

    fun setServiceConnected(connected: Boolean) {
        _isServiceConnected.value = connected
        if (!connected) {
            _isRunning.value = false
            _isRecording.value = false
            _recordedStepCount.value = 0
            _recordingElapsedMs.value = 0L
            _isOverlayVisible.value = false
            _activeStepIndex.value = -1
        }
    }

    fun setOverlayVisible(visible: Boolean) {
        _isOverlayVisible.value = visible
    }

    fun setRunning(running: Boolean) {
        _isRunning.value = running
        if (!running) {
            _activeStepIndex.value = -1
        }
    }

    fun setRecording(recording: Boolean, stepCount: Int = 0) {
        _isRecording.value = recording
        _recordedStepCount.value = stepCount
        if (!recording) {
            _recordingElapsedMs.value = 0L
        }
    }

    fun setRecordedStepCount(count: Int) {
        _recordedStepCount.value = count
    }

    fun setRecordingElapsedMs(elapsedMs: Long) {
        _recordingElapsedMs.value = elapsedMs.coerceAtLeast(0L)
    }

    fun setHapticEnabled(enabled: Boolean) {
        _hapticEnabled.value = enabled
    }

    fun setLanguage(language: AppLanguage) {
        _language.value = language
    }

    fun setActiveProfile(profile: AutomationProfileWithSteps?, refreshOverlay: Boolean = true) {
        _activeProfile.value = profile
        if (refreshOverlay && _isOverlayVisible.value) {
            _commands.tryEmit(ServiceCommand.RefreshOverlayMarkers)
        }
    }

    fun updateActiveProfileConfig(
        repeatMode: RepeatMode? = null,
        repeatCount: Int? = null,
        durationSeconds: Int? = null,
    ) {
        val current = _activeProfile.value ?: return
        val updatedProfile = current.profile.copy(
            repeatMode = repeatMode ?: current.profile.repeatMode,
            repeatCount = repeatCount ?: current.profile.repeatCount,
            durationSeconds = durationSeconds ?: current.profile.durationSeconds,
            updatedAt = System.currentTimeMillis(),
        )
        _activeProfile.value = current.copy(profile = updatedProfile)
    }

    fun ensureDefaultProfileIfEmpty(centerX: Float, centerY: Float): AutomationProfileWithSteps {
        val existing = _activeProfile.value
        if (existing != null) return existing
        val defaultProfile = AutomationProfileWithSteps(
            profile = AutomationProfileEntity(
                id = 0L,
                name = if (_language.value == AppLanguage.EN) "Quick Script" else "Kịch bản nhanh",
                mode = ProfileMode.MULTI_SEQUENCE,
            ),
            rawSteps = listOf(
                AutomationStepEntity(
                    id = 0L,
                    profileId = 0L,
                    orderIndex = 0,
                    actionType = ActionType.TAP,
                    label = "1",
                    x = centerX,
                    y = centerY,
                    holdDurationMs = 50L,
                    delayAfterMs = 300L,
                )
            ),
        )
        _activeProfile.value = defaultProfile
        return defaultProfile
    }

    fun updateActiveSteps(transform: (List<AutomationStepEntity>) -> List<AutomationStepEntity>) {
        val current = _activeProfile.value ?: return
        val newSteps = transform(current.steps).mapIndexed { index, step ->
            step.copy(orderIndex = index, profileId = current.profile.id)
        }
        _activeProfile.value = current.copy(rawSteps = newSteps)
        if (_isOverlayVisible.value) {
            _commands.tryEmit(ServiceCommand.RefreshOverlayMarkers)
        }
    }

    fun setActiveStepIndex(index: Int) {
        _activeStepIndex.value = index
    }

    fun sendCommand(command: ServiceCommand) {
        _commands.tryEmit(command)
    }

    fun emitWarning(message: String) {
        _warningEvents.tryEmit(message)
    }
}
