package com.example.ui

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.TextUtils
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ActionType
import com.example.data.AppLanguage
import com.example.data.AutomationProfileEntity
import com.example.data.AutomationProfileWithSteps
import com.example.data.AutomationRepository
import com.example.data.AutomationStepEntity
import com.example.data.ProfileMode
import com.example.data.ScriptImportResult
import com.example.data.ScriptJsonCodec
import com.example.data.UserSettings
import com.example.service.AutoTapAccessibilityService
import com.example.service.AutomationBridge
import com.example.service.ServiceCommand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class MainUiState(
    val profiles: List<AutomationProfileWithSteps> = emptyList(),
    val activeProfile: AutomationProfileWithSteps? = null,
    val settings: UserSettings = UserSettings(),
    val isServiceConnected: Boolean = false,
    val isOverlayVisible: Boolean = false,
    val isRunning: Boolean = false,
    val activeStepIndex: Int = -1,
)

data class SandboxState(
    val mainTargetHits: Int = 0,
    val buttonAHits: Int = 0,
    val buttonBHits: Int = 0,
    val cps: Double = 0.0,
    val lastHitLabel: String = "Chưa có thao tác",
    val isSimulating: Boolean = false,
    val simulatedStepIndex: Int = -1,
    val simulatedCycle: Int = 0,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = AutomationRepository.getInstance(application)

    private val _sandboxState = MutableStateFlow(SandboxState())
    val sandboxState: StateFlow<SandboxState> = _sandboxState.asStateFlow()

    private val tapTimestamps = ArrayDeque<Long>()
    private var simulationJob: Job? = null

    val uiState: StateFlow<MainUiState> = combine(
        repository.allProfiles,
        repository.userSettings,
        AutomationBridge.isServiceConnected,
        AutomationBridge.isOverlayVisible,
        AutomationBridge.isRunning,
        AutomationBridge.activeStepIndex,
        AutomationBridge.activeProfile,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val profiles = values[0] as List<AutomationProfileWithSteps>
        val settings = values[1] as UserSettings
        val connected = values[2] as Boolean
        val overlayVisible = values[3] as Boolean
        val running = values[4] as Boolean
        val activeIdx = values[5] as Int
        val bridgeProfile = values[6] as AutomationProfileWithSteps?

        val selectedFromDb = profiles.firstOrNull { it.profile.id == settings.activeProfileId }
            ?: profiles.firstOrNull()

        val resolvedActive = if (overlayVisible && bridgeProfile != null) {
            bridgeProfile
        } else {
            selectedFromDb ?: bridgeProfile
        }

        MainUiState(
            profiles = profiles,
            activeProfile = resolvedActive,
            settings = settings,
            isServiceConnected = connected,
            isOverlayVisible = overlayVisible,
            isRunning = running,
            activeStepIndex = activeIdx,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MainUiState(),
    )

    init {
        viewModelScope.launch {
            repository.userSettings.collect { settings ->
                AutomationBridge.setHapticEnabled(settings.hapticFeedback)
                AutomationBridge.setLanguage(settings.language)
            }
        }
        viewModelScope.launch {
            combine(repository.allProfiles, repository.userSettings) { profiles, settings ->
                profiles.firstOrNull { it.profile.id == settings.activeProfileId }
                    ?: profiles.firstOrNull()
            }.collect { selected ->
                if (!AutomationBridge.isRunning.value && !AutomationBridge.isOverlayVisible.value) {
                    AutomationBridge.setActiveProfile(selected, refreshOverlay = false)
                }
            }
        }
    }

    fun refreshAccessibilityConnectionStatus() {
        val context = getApplication<Application>()
        val isEnabled = isAccessibilityServiceEnabledInSettings(context)
        if (!isEnabled && AutomationBridge.isServiceConnected.value) {
            AutomationBridge.setServiceConnected(false)
        }
    }

    fun openAccessibilitySettingsIntent(): Intent {
        return Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun openAppInfoSettingsIntent(): Intent {
        val packageName = getApplication<Application>().packageName
        return Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null),
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun selectProfile(profile: AutomationProfileWithSteps) {
        viewModelScope.launch {
            repository.setActiveProfileId(profile.profile.id)
            AutomationBridge.setActiveProfile(profile, refreshOverlay = true)
        }
    }

    fun createNewProfile(
        name: String,
        mode: ProfileMode,
        screenWidth: Float,
        screenHeight: Float,
        onCreated: (Long) -> Unit,
    ) {
        viewModelScope.launch {
            val id = repository.createQuickProfile(
                name = name.ifBlank { "Kịch bản ${System.currentTimeMillis() % 1000}" },
                mode = mode,
                centerX = (screenWidth / 2f).coerceAtLeast(300f),
                centerY = (screenHeight / 2f).coerceAtLeast(500f),
            )
            val created = repository.getProfileOnce(id)
            AutomationBridge.setActiveProfile(created, refreshOverlay = true)
            onCreated(id)
        }
    }

    fun saveProfile(
        profile: AutomationProfileEntity,
        steps: List<AutomationStepEntity>,
        onSaved: (Long) -> Unit = {},
    ) {
        viewModelScope.launch {
            val id = repository.saveProfile(profile, steps)
            val fresh = repository.getProfileOnce(id)
            AutomationBridge.setActiveProfile(fresh, refreshOverlay = true)
            onSaved(id)
        }
    }

    fun saveAndLoadToOverlay(
        profile: AutomationProfileEntity,
        steps: List<AutomationStepEntity>,
    ) {
        viewModelScope.launch {
            val id = repository.saveProfile(profile, steps)
            val fresh = repository.getProfileOnce(id)
            val alreadyVisible = AutomationBridge.isOverlayVisible.value
            AutomationBridge.setActiveProfile(fresh, refreshOverlay = alreadyVisible)
            if (!alreadyVisible && AutomationBridge.isServiceConnected.value) {
                AutomationBridge.sendCommand(ServiceCommand.ShowOverlay)
            }
        }
    }

    fun duplicateProfile(profile: AutomationProfileWithSteps) {
        viewModelScope.launch {
            repository.duplicateProfile(profile)
        }
    }

    fun deleteProfile(profileId: Long) {
        viewModelScope.launch {
            val wasActive = AutomationBridge.activeProfile.value?.profile?.id == profileId
            repository.deleteProfile(profileId)
            if (wasActive) {
                val remaining = repository.allProfiles.first().firstOrNull()
                if (remaining != null) {
                    repository.setActiveProfileId(remaining.profile.id)
                }
                AutomationBridge.setActiveProfile(remaining, refreshOverlay = true)
            }
        }
    }

    fun importScriptFromUri(
        uri: Uri,
        onResult: (ScriptImportResult) -> Unit,
    ) {
        val lang = uiState.value.settings.language
        val isEn = lang == AppLanguage.EN
        viewModelScope.launch {
            val rawTextResult = withContext(Dispatchers.IO) {
                try {
                    val resolver = getApplication<Application>().contentResolver
                    val bytes = resolver.openInputStream(uri)?.use { input ->
                        val maxBytes = ScriptJsonCodec.MAX_IMPORT_BYTES + 1
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        var total = 0
                        while (total < maxBytes) {
                            val read = input.read(buffer, 0, minOf(buffer.size, maxBytes - total))
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                            total += read
                        }
                        out.toByteArray()
                    } ?: return@withContext Result.failure<String>(
                        IllegalStateException(
                            if (isEn) "Could not open the selected file." else "Không thể mở tệp đã chọn."
                        )
                    )
                    if (bytes.size > ScriptJsonCodec.MAX_IMPORT_BYTES) {
                        return@withContext Result.failure<String>(
                            IllegalArgumentException(
                                if (isEn) "File is too large (maximum 2 MB)." else "Tệp quá lớn (tối đa 2 MB)."
                            )
                        )
                    }
                    Result.success(bytes.toString(Charsets.UTF_8))
                } catch (e: Exception) {
                    Result.failure<String>(e)
                }
            }

            val rawJson = rawTextResult.getOrElse { err ->
                val msg = err.message?.takeIf { it.isNotBlank() }
                    ?: if (isEn) "Could not read the selected file." else "Không thể đọc tệp đã chọn."
                onResult(ScriptImportResult.Error(msg))
                return@launch
            }

            when (val parsed = ScriptJsonCodec.decodeAndValidate(rawJson, lang)) {
                is ScriptImportResult.Error -> onResult(parsed)
                is ScriptImportResult.Success -> {
                    val savedId = repository.saveProfile(parsed.profile, parsed.steps)
                    val fresh = repository.getProfileOnce(savedId)
                    if (fresh != null) {
                        AutomationBridge.setActiveProfile(fresh, refreshOverlay = true)
                    }
                    onResult(parsed)
                }
            }
        }
    }

    fun writeJsonToUri(
        uri: Uri,
        jsonContent: String,
        onComplete: (Boolean) -> Unit,
    ) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    val resolver = getApplication<Application>().contentResolver
                    resolver.openOutputStream(uri, "wt")?.use { output ->
                        output.write(jsonContent.toByteArray(Charsets.UTF_8))
                        output.flush()
                        true
                    } ?: false
                } catch (_: Exception) {
                    false
                }
            }
            onComplete(ok)
        }
    }

    fun buildTemplateJson(screenWidth: Float, screenHeight: Float): String {
        return ScriptJsonCodec.buildTemplateJson(
            language = uiState.value.settings.language,
            screenWidth = screenWidth,
            screenHeight = screenHeight,
        )
    }

    fun exportProfileJson(item: AutomationProfileWithSteps): String {
        return ScriptJsonCodec.encodeProfile(item)
    }

    fun suggestedExportFileName(rawName: String): String {
        return ScriptJsonCodec.suggestedFileName(rawName)
    }

    fun launchQuickMode(mode: ProfileMode, screenWidth: Float, screenHeight: Float) {
        viewModelScope.launch {
            val existing = uiState.value.profiles.firstOrNull { it.profile.mode == mode }
            val targetProfile = if (existing != null) {
                repository.setActiveProfileId(existing.profile.id)
                existing
            } else {
                val isEn = uiState.value.settings.language == AppLanguage.EN
                val label = when (mode) {
                    ProfileMode.SINGLE_POINT ->
                        if (isEn) "Quick Single Tap" else "Chạm nhanh 1 điểm"
                    ProfileMode.MULTI_SEQUENCE ->
                        if (isEn) "Multi-Point Preset" else "Chuỗi đa điểm mẫu"
                    ProfileMode.ACTION_SIMULATION ->
                        if (isEn) "Action Simulation" else "Mô phỏng hành động"
                }
                val newId = repository.createQuickProfile(
                    name = label,
                    mode = mode,
                    centerX = (screenWidth / 2f).coerceAtLeast(300f),
                    centerY = (screenHeight / 2f).coerceAtLeast(500f),
                )
                repository.getProfileOnce(newId)
            }
            AutomationBridge.setActiveProfile(targetProfile, refreshOverlay = false)
            if (AutomationBridge.isServiceConnected.value) {
                AutomationBridge.sendCommand(ServiceCommand.ShowOverlay)
            }
        }
    }

    fun toggleOverlay(screenWidth: Float, screenHeight: Float) {
        if (!AutomationBridge.isServiceConnected.value) return
        if (AutomationBridge.isOverlayVisible.value) {
            AutomationBridge.sendCommand(ServiceCommand.HideOverlay)
        } else {
            viewModelScope.launch {
                if (AutomationBridge.activeProfile.value == null) {
                    val existing = repository.allProfiles.first().firstOrNull()
                    if (existing != null) {
                        AutomationBridge.setActiveProfile(existing, refreshOverlay = false)
                    } else {
                        val id = repository.createQuickProfile(
                            name = "Kịch bản nhanh",
                            mode = ProfileMode.MULTI_SEQUENCE,
                            centerX = (screenWidth / 2f).coerceAtLeast(300f),
                            centerY = (screenHeight / 2f).coerceAtLeast(500f),
                        )
                        AutomationBridge.setActiveProfile(
                            repository.getProfileOnce(id),
                            refreshOverlay = false,
                        )
                    }
                }
                AutomationBridge.sendCommand(ServiceCommand.ShowOverlay)
            }
        }
    }

    fun loadProfileToOverlay(profile: AutomationProfileWithSteps) {
        viewModelScope.launch {
            repository.setActiveProfileId(profile.profile.id)
            val alreadyVisible = AutomationBridge.isOverlayVisible.value
            AutomationBridge.setActiveProfile(profile, refreshOverlay = alreadyVisible)
            if (!alreadyVisible && AutomationBridge.isServiceConnected.value) {
                AutomationBridge.sendCommand(ServiceCommand.ShowOverlay)
            }
        }
    }

    fun toggleExecution() {
        AutomationBridge.sendCommand(ServiceCommand.ToggleExecution)
    }

    fun toggleDarkTheme(enabled: Boolean) {
        viewModelScope.launch { repository.setDarkTheme(enabled) }
    }

    fun toggleHapticFeedback(enabled: Boolean) {
        viewModelScope.launch { repository.setHapticFeedback(enabled) }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            repository.setLanguage(language)
            AutomationBridge.setLanguage(language)
        }
    }

    fun observeProfile(profileId: Long) = repository.observeProfile(profileId)

    fun onSandboxHit(target: String) {
        val now = System.currentTimeMillis()
        tapTimestamps.addLast(now)
        while (tapTimestamps.isNotEmpty() && now - tapTimestamps.first() > 2000L) {
            tapTimestamps.removeFirst()
        }
        val cpsValue = if (tapTimestamps.size <= 1) {
            if (tapTimestamps.size == 1) 1.0 else 0.0
        } else {
            val windowSec = ((now - tapTimestamps.first()).coerceAtLeast(250L)) / 1000.0
            tapTimestamps.size / windowSec
        }

        val isEn = uiState.value.settings.language == AppLanguage.EN
        _sandboxState.update { cur ->
            when (target) {
                "MAIN" -> cur.copy(
                    mainTargetHits = cur.mainTargetHits + 1,
                    cps = cpsValue,
                    lastHitLabel = if (isEn) {
                        "Main target hit (#${cur.mainTargetHits + 1})"
                    } else {
                        "Chạm mục tiêu chính (#${cur.mainTargetHits + 1})"
                    },
                )
                "A" -> cur.copy(
                    buttonAHits = cur.buttonAHits + 1,
                    cps = cpsValue,
                    lastHitLabel = if (isEn) {
                        "Key A pressed (#${cur.buttonAHits + 1})"
                    } else {
                        "Nhấn Phím A (#${cur.buttonAHits + 1})"
                    },
                )
                "B" -> cur.copy(
                    buttonBHits = cur.buttonBHits + 1,
                    cps = cpsValue,
                    lastHitLabel = if (isEn) {
                        "Key B pressed (#${cur.buttonBHits + 1})"
                    } else {
                        "Nhấn Phím B (#${cur.buttonBHits + 1})"
                    },
                )
                else -> cur.copy(cps = cpsValue, lastHitLabel = target)
            }
        }
    }

    fun resetSandboxStats() {
        tapTimestamps.clear()
        val isEn = uiState.value.settings.language == AppLanguage.EN
        _sandboxState.update {
            it.copy(
                mainTargetHits = 0,
                buttonAHits = 0,
                buttonBHits = 0,
                cps = 0.0,
                lastHitLabel = if (isEn) "Counters reset" else "Đã đặt lại bộ đếm",
            )
        }
    }

    fun toggleInAppSimulation() {
        if (simulationJob?.isActive == true) {
            stopInAppSimulation()
            return
        }
        val steps = uiState.value.activeProfile?.steps.orEmpty()
        if (steps.isEmpty()) return
        val lang = uiState.value.settings.language
        val isEn = lang == AppLanguage.EN

        _sandboxState.update {
            it.copy(isSimulating = true, simulatedCycle = 0, simulatedStepIndex = -1)
        }

        simulationJob = viewModelScope.launch {
            try {
                var cycle = 0
                while (isActive) {
                    cycle++
                    for ((index, step) in steps.withIndex()) {
                        if (!isActive) break
                        _sandboxState.update {
                            it.copy(
                                simulatedCycle = cycle,
                                simulatedStepIndex = index,
                                lastHitLabel = if (isEn) {
                                    "Simulating: Step ${index + 1} (${step.actionType.localizedName(lang)})"
                                } else {
                                    "Giả lập: Bước ${index + 1} (${step.actionType.localizedName(lang)})"
                                },
                            )
                        }
                        if (step.actionType == ActionType.TAP || step.actionType == ActionType.LONG_PRESS) {
                            onSandboxHit(if (index % 2 == 0) "MAIN" else "A")
                        }
                        if (step.actionType.isCoordinateAction) {
                            delay(step.holdDurationMs.coerceIn(20L, 60000L))
                        }
                        delay(step.delayAfterMs.coerceIn(30L, 60000L))
                    }
                }
            } finally {
                _sandboxState.update {
                    it.copy(isSimulating = false, simulatedStepIndex = -1)
                }
            }
        }
    }

    private fun stopInAppSimulation() {
        simulationJob?.cancel()
        simulationJob = null
        _sandboxState.update { it.copy(isSimulating = false, simulatedStepIndex = -1) }
    }

    private fun isAccessibilityServiceEnabledInSettings(context: Context): Boolean {
        val expected = ComponentName(context, AutoTapAccessibilityService::class.java)
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        while (splitter.hasNext()) {
            val componentName = ComponentName.unflattenFromString(splitter.next())
            if (componentName == expected) return true
        }
        return false
    }
}
