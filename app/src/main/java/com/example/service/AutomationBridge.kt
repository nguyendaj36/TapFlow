package com.example.service

import com.example.data.AppLanguage
import com.example.data.AutomationProfileEntity
import com.example.data.AutomationProfileWithSteps
import com.example.data.AutomationStepEntity
import com.example.data.ProfileMode
import com.example.data.ActionType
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
}

object AutomationBridge {
    private val _isServiceConnected = MutableStateFlow(false)
    val isServiceConnected: StateFlow<Boolean> = _isServiceConnected.asStateFlow()

    private val _isOverlayVisible = MutableStateFlow(false)
    val isOverlayVisible: StateFlow<Boolean> = _isOverlayVisible.asStateFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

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
