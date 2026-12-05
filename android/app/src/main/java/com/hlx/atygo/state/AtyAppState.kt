package com.hlx.atygo.state

import com.hlx.atygo.control.AppControlPolicy
import com.hlx.atygo.control.AppRulesStore
import com.hlx.atygo.control.SensitiveActionGuard
import com.hlx.atygo.model.AuditEntry
import com.hlx.atygo.model.ConnectionStatus
import com.hlx.atygo.model.DesktopModelOption
import com.hlx.atygo.model.HostConfig
import com.hlx.atygo.model.QuotaSnapshot
import com.hlx.atygo.model.TranscriptStep
import com.hlx.atygo.store.AtyPrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class BackgroundDisplayUiState(
    val active: Boolean = false,
    val displayId: Int = -1,
    val previewVisible: Boolean = false,
)

object AtyAppState {
    private val _hostConfig = MutableStateFlow(HostConfig())
    val hostConfig: StateFlow<HostConfig> = _hostConfig.asStateFlow()

    private val _connection = MutableStateFlow(ConnectionStatus())
    val connection: StateFlow<ConnectionStatus> = _connection.asStateFlow()

    private val _remoteControlEnabled = MutableStateFlow(true)
    val remoteControlEnabled: StateFlow<Boolean> = _remoteControlEnabled.asStateFlow()

    private val _emergencyStopped = MutableStateFlow(false)
    val emergencyStopped: StateFlow<Boolean> = _emergencyStopped.asStateFlow()

    private val _sensitiveGuardEnabled = MutableStateFlow(true)
    val sensitiveGuardEnabled: StateFlow<Boolean> = _sensitiveGuardEnabled.asStateFlow()

    private val _shizukuEnabled = MutableStateFlow(false)
    val shizukuEnabled: StateFlow<Boolean> = _shizukuEnabled.asStateFlow()

    private val _floatingOverlayEnabled = MutableStateFlow(true)
    val floatingOverlayEnabled: StateFlow<Boolean> = _floatingOverlayEnabled.asStateFlow()

    private val _screenGlowEnabled = MutableStateFlow(true)
    val screenGlowEnabled: StateFlow<Boolean> = _screenGlowEnabled.asStateFlow()

    private val _localOcrEnabled = MutableStateFlow(true)
    val localOcrEnabled: StateFlow<Boolean> = _localOcrEnabled.asStateFlow()

    private val _aiOperatingForeground = MutableStateFlow(false)
    val aiOperatingForeground: StateFlow<Boolean> = _aiOperatingForeground.asStateFlow()

    private val _appInForeground = MutableStateFlow(false)
    val appInForeground: StateFlow<Boolean> = _appInForeground.asStateFlow()

    private val _appRuleOverrides = MutableStateFlow<Map<String, AppControlPolicy>>(emptyMap())
    val appRuleOverrides: StateFlow<Map<String, AppControlPolicy>> = _appRuleOverrides.asStateFlow()

    private val _backgroundDisplay = MutableStateFlow(BackgroundDisplayUiState())
    val backgroundDisplay: StateFlow<BackgroundDisplayUiState> = _backgroundDisplay.asStateFlow()

    private val _currentActionLabel = MutableStateFlow("待命中")
    val currentActionLabel: StateFlow<String> = _currentActionLabel.asStateFlow()

    private val _auditLogs = MutableStateFlow<List<AuditEntry>>(emptyList())
    val auditLogs: StateFlow<List<AuditEntry>> = _auditLogs.asStateFlow()

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    private val _activeRunState = MutableStateFlow("")
    val activeRunState: StateFlow<String> = _activeRunState.asStateFlow()

    private val _transcriptSteps = MutableStateFlow<List<TranscriptStep>>(emptyList())
    val transcriptSteps: StateFlow<List<TranscriptStep>> = _transcriptSteps.asStateFlow()

    private val _availableModels = MutableStateFlow<List<DesktopModelOption>>(defaultModelOptions())
    val availableModels: StateFlow<List<DesktopModelOption>> = _availableModels.asStateFlow()

    private val _preferredModel = MutableStateFlow("")
    val preferredModel: StateFlow<String> = _preferredModel.asStateFlow()

    private val _availableCodexModels = MutableStateFlow<List<DesktopModelOption>>(defaultCodexModelOptions())
    val availableCodexModels: StateFlow<List<DesktopModelOption>> = _availableCodexModels.asStateFlow()

    private val _preferredCodexModel = MutableStateFlow("")
    val preferredCodexModel: StateFlow<String> = _preferredCodexModel.asStateFlow()

    private val _activeEngine = MutableStateFlow("antigravity")
    val activeEngine: StateFlow<String> = _activeEngine.asStateFlow()

    private val _quotaSnapshot = MutableStateFlow(QuotaSnapshot())
    val quotaSnapshot: StateFlow<QuotaSnapshot> = _quotaSnapshot.asStateFlow()

    private fun defaultCodexModelOptions(): List<DesktopModelOption> = listOf(
        DesktopModelOption("", "跟随 Codex 默认", "默认", "使用 Codex config.toml 当前默认模型"),
        DesktopModelOption("gpt-6.2-sol", "GPT-6.2-Sol", "Codex 模型", "旗舰编码与推理"),
        DesktopModelOption("gpt-6.2-astra", "GPT-6.2-Astra", "Codex 模型", "深度推理分析"),
        DesktopModelOption("gpt-6.1-sol", "GPT-6.1-Sol", "Codex 模型", "主力编码模型"),
        DesktopModelOption("gpt-6.1-terra", "GPT-6.1 Terra", "Codex 模型", "均衡高效"),
    )

    private fun defaultModelOptions(): List<DesktopModelOption> = listOf(
        DesktopModelOption("", "跟随桌面默认", "默认", "使用电脑端当前默认模型"),
        DesktopModelOption("gemini-4-neon-high", "Gemini 4 Neon (High)", "桌面模型", "深度推理 · 高精度"),
        DesktopModelOption("gemini-4-neon-medium", "Gemini 4 Neon (Medium)", "桌面模型", "均衡推理 · 默认主力"),
        DesktopModelOption("gemini-4-hydrogen-tiered-high", "Gemini 4 Hydrogen (High)", "桌面模型", "强推理 · 复杂任务"),
        DesktopModelOption("gemini-4-carbon-high", "Gemini 4 Carbon (High)", "桌面模型", "高质量代码与分析"),
        DesktopModelOption("claude-opus-5-5-medium", "Claude Opus 5.5 (Medium)", "桌面模型", "强编程与写作"),
        DesktopModelOption("pro", "Pro 档位", "模型档位", "官方高质量档位"),
        DesktopModelOption("flash", "Flash 档位", "模型档位", "官方均衡快速档位"),
        DesktopModelOption("flash_lite", "Flash Lite 档位", "模型档位", "官方极速轻量档位"),
    )

    fun reloadFromPrefs() {
        _hostConfig.value = AtyPrefs.getHostConfig()
        _remoteControlEnabled.value = AtyPrefs.remoteControlEnabled
        _sensitiveGuardEnabled.value = AtyPrefs.sensitiveGuardEnabled
        _shizukuEnabled.value = AtyPrefs.shizukuEnabled
        _floatingOverlayEnabled.value = AtyPrefs.floatingOverlayEnabled
        _screenGlowEnabled.value = AtyPrefs.screenGlowEnabled
        _localOcrEnabled.value = AtyPrefs.localOcrEnabled
        _appRuleOverrides.value = AppRulesStore.parseOverrides(AtyPrefs.appRulesJson)
        _preferredModel.value = AtyPrefs.preferredModel
        _preferredCodexModel.value = AtyPrefs.preferredCodexModel
        _activeEngine.value = AtyPrefs.activeEngine
    }

    fun setAvailableModels(models: List<DesktopModelOption>) {
        if (models.isNotEmpty()) {
            _availableModels.value = models
        }
    }

    fun setPreferredModel(modelId: String) {
        val clean = modelId.trim()
        AtyPrefs.preferredModel = clean
        _preferredModel.value = clean
    }

    fun setAvailableCodexModels(models: List<DesktopModelOption>) {
        if (models.isNotEmpty()) {
            _availableCodexModels.value = models
        }
    }

    fun setPreferredCodexModel(modelId: String) {
        val clean = modelId.trim()
        AtyPrefs.preferredCodexModel = clean
        _preferredCodexModel.value = clean
    }

    fun setActiveEngine(engine: String) {
        val norm = if (engine.equals("codex", ignoreCase = true)) "codex" else "antigravity"
        AtyPrefs.activeEngine = norm
        _activeEngine.value = norm
    }

    fun setQuotaSnapshot(snapshot: QuotaSnapshot) {
        if (snapshot.ok || snapshot.groups.isNotEmpty() || snapshot.primary5hPct >= 0.0) {
            _quotaSnapshot.value = snapshot
        }
    }

    fun setHostConfig(cfg: HostConfig) {
        AtyPrefs.saveHostConfig(cfg)
        _hostConfig.value = cfg
    }

    fun clearHostConfig() {
        AtyPrefs.clearHostConfig()
        _hostConfig.value = AtyPrefs.getHostConfig()
        _connection.value = ConnectionStatus()
    }

    fun updateConnection(status: ConnectionStatus) {
        _connection.value = status
    }

    fun setRemoteControlEnabled(enabled: Boolean) {
        AtyPrefs.remoteControlEnabled = enabled
        _remoteControlEnabled.value = enabled
        if (!enabled) SensitiveActionGuard.clearTurnGrants()
        addAudit("remote_control_toggle", if (enabled) "enabled" else "disabled", "用户切换受控总开关")
    }

    fun setEmergencyStopped(stopped: Boolean) {
        _emergencyStopped.value = stopped
        if (stopped) {
            _aiOperatingForeground.value = false
            SensitiveActionGuard.clearTurnGrants()
        }
        _currentActionLabel.value = if (stopped) "已急停" else "待命中"
        addAudit("emergency_stop", if (stopped) "stopped" else "resumed", if (stopped) "已触发急停，拒绝所有操控" else "已解除急停")
    }

    fun toggleEmergencyStop(): Boolean {
        val next = !_emergencyStopped.value
        setEmergencyStopped(next)
        return next
    }

    fun setSensitiveGuardEnabled(enabled: Boolean) {
        AtyPrefs.sensitiveGuardEnabled = enabled
        _sensitiveGuardEnabled.value = enabled
    }

    fun setShizukuEnabled(enabled: Boolean) {
        AtyPrefs.shizukuEnabled = enabled
        _shizukuEnabled.value = enabled
    }

    fun setFloatingOverlayEnabled(enabled: Boolean) {
        AtyPrefs.floatingOverlayEnabled = enabled
        _floatingOverlayEnabled.value = enabled
    }

    fun setScreenGlowEnabled(enabled: Boolean) {
        AtyPrefs.screenGlowEnabled = enabled
        _screenGlowEnabled.value = enabled
    }

    fun setLocalOcrEnabled(enabled: Boolean) {
        AtyPrefs.localOcrEnabled = enabled
        _localOcrEnabled.value = enabled
    }

    fun setAiOperatingForeground(active: Boolean) {
        _aiOperatingForeground.value = active && !_emergencyStopped.value
    }

    fun setAppInForeground(inForeground: Boolean) {
        _appInForeground.value = inForeground
    }

    fun setAppRule(packageName: String, policy: AppControlPolicy) {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return
        val next = LinkedHashMap(_appRuleOverrides.value)
        next[pkg] = policy
        _appRuleOverrides.value = next
        AtyPrefs.appRulesJson = AppRulesStore.serializeOverrides(next)
        addAudit("app_rule_set", policy.code, "$pkg -> ${policy.labelZh}")
    }

    fun removeAppRuleOverride(packageName: String) {
        val next = LinkedHashMap(_appRuleOverrides.value)
        next.remove(packageName)
        _appRuleOverrides.value = next
        AtyPrefs.appRulesJson = AppRulesStore.serializeOverrides(next)
    }

    fun setBackgroundDisplayState(active: Boolean, displayId: Int, preview: Boolean) {
        _backgroundDisplay.value = BackgroundDisplayUiState(active, displayId, preview)
    }

    fun setCurrentActionLabel(label: String) {
        if (_emergencyStopped.value) {
            _currentActionLabel.value = "已急停"
        } else {
            _currentActionLabel.value = label
        }
    }

    fun addAudit(action: String, status: String, detail: String) {
        val entry = AuditEntry(System.currentTimeMillis(), action, status, detail)
        _auditLogs.update { prev -> (listOf(entry) + prev).take(80) }
    }

    fun setTranscript(conversationId: String?, steps: List<TranscriptStep>, runState: String) {
        _activeConversationId.value = conversationId
        _transcriptSteps.value = steps
            .associateBy { it.stepIndex }
            .values
            .sortedBy { it.stepIndex }
        _activeRunState.value = runState
    }

    fun mergeTranscriptDelta(conversationId: String, delta: List<TranscriptStep>, runState: String) {
        if (_activeConversationId.value != conversationId) return
        if (runState.isNotBlank()) _activeRunState.value = runState
        if (delta.isEmpty()) return
        _transcriptSteps.update { existing ->
            val map = existing.associateBy { it.stepIndex }.toMutableMap()
            for (s in delta) {
                map[s.stepIndex] = s
            }
            map.values.sortedBy { it.stepIndex }
        }
    }
}
