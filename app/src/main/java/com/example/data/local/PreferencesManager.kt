package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import com.example.data.model.QueryEngineMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class PreferencesManager(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("aegis_core_prefs", Context.MODE_PRIVATE)

    private val _airGappedMode = MutableStateFlow(prefs.getBoolean(KEY_AIR_GAPPED, false))
    val airGappedMode: StateFlow<Boolean> = _airGappedMode.asStateFlow()

    private val _preferOnlineGemini = MutableStateFlow(prefs.getBoolean(KEY_PREFER_ONLINE, false))
    val preferOnlineGemini: StateFlow<Boolean> = _preferOnlineGemini.asStateFlow()

    private val _queryEngineMode = MutableStateFlow(
        if (_airGappedMode.value) {
            QueryEngineMode.OFFLINE
        } else {
            QueryEngineMode.fromString(
                prefs.getString(KEY_QUERY_ENGINE_MODE, QueryEngineMode.AUTO.name) ?: QueryEngineMode.AUTO.name
            )
        }
    )
    val queryEngineMode: StateFlow<QueryEngineMode> = _queryEngineMode.asStateFlow()

    private val _strictPromptShield = MutableStateFlow(prefs.getBoolean(KEY_STRICT_SHIELD, true))
    val strictPromptShield: StateFlow<Boolean> = _strictPromptShield.asStateFlow()

    private val _piiRedactionEnabled = MutableStateFlow(prefs.getBoolean(KEY_PII_REDACTION, true))
    val piiRedactionEnabled: StateFlow<Boolean> = _piiRedactionEnabled.asStateFlow()

    // Sensitive hardware & device permissions (STRICTLY OFF by default!)
    private val _cameraAccessEnabled = MutableStateFlow(prefs.getBoolean(KEY_CAMERA_ACCESS, false))
    val cameraAccessEnabled: StateFlow<Boolean> = _cameraAccessEnabled.asStateFlow()

    private val _screenReadEnabled = MutableStateFlow(prefs.getBoolean(KEY_SCREEN_READ, false))
    val screenReadEnabled: StateFlow<Boolean> = _screenReadEnabled.asStateFlow()

    private val _accessibilityControlEnabled = MutableStateFlow(prefs.getBoolean(KEY_ACCESSIBILITY_CTRL, false))
    val accessibilityControlEnabled: StateFlow<Boolean> = _accessibilityControlEnabled.asStateFlow()

    private val _backgroundWakeWordEnabled = MutableStateFlow(prefs.getBoolean(KEY_BG_WAKE_WORD, false))
    val backgroundWakeWordEnabled: StateFlow<Boolean> = _backgroundWakeWordEnabled.asStateFlow()

    private val _wakeWord = MutableStateFlow(
        (prefs.getString(KEY_WAKE_WORD, "Oye Aegis") ?: "Oye Aegis").trim().take(60).ifBlank { "Oye Aegis" }
    )
    val wakeWord: StateFlow<String> = _wakeWord.asStateFlow()

    private val _autoCacheOnlineAnswers = MutableStateFlow(prefs.getBoolean(KEY_AUTO_CACHE_ONLINE, false))
    val autoCacheOnlineAnswers: StateFlow<Boolean> = _autoCacheOnlineAnswers.asStateFlow()

    // ToolForge dynamic custom tool synthesis permission (STRICTLY OFF by default!)
    private val _toolForgeEnabled = MutableStateFlow(prefs.getBoolean(KEY_TOOL_FORGE, false))
    val toolForgeEnabled: StateFlow<Boolean> = _toolForgeEnabled.asStateFlow()

    // Explicit safe device actions permission (apps, torch, alarms, settings, dial/SMS prep) — STRICTLY OFF by default!
    private val _phoneActionsEnabled = MutableStateFlow(prefs.getBoolean(KEY_PHONE_ACTIONS, false))
    val phoneActionsEnabled: StateFlow<Boolean> = _phoneActionsEnabled.asStateFlow()

    private val _seedKnowledgeVersion = MutableStateFlow(prefs.getInt(KEY_SEED_VERSION, 0))
    val seedKnowledgeVersion: StateFlow<Int> = _seedKnowledgeVersion.asStateFlow()

    private val _showTelemetryBar = MutableStateFlow(prefs.getBoolean(KEY_SHOW_TELEMETRY_BAR, true))
    val showTelemetryBar: StateFlow<Boolean> = _showTelemetryBar.asStateFlow()

    private val _ttsEnabled = MutableStateFlow(prefs.getBoolean(KEY_TTS_ENABLED, true))
    val ttsEnabled: StateFlow<Boolean> = _ttsEnabled.asStateFlow()

    private val _ttsSpeechRate = MutableStateFlow(safeFloat(prefs.getFloat(KEY_TTS_RATE, 1.0f), 0.6f, 1.8f))
    val ttsSpeechRate: StateFlow<Float> = _ttsSpeechRate.asStateFlow()

    private val _ttsPitch = MutableStateFlow(safeFloat(prefs.getFloat(KEY_TTS_PITCH, 1.0f), 0.6f, 1.6f))
    val ttsPitch: StateFlow<Float> = _ttsPitch.asStateFlow()

    fun setAirGappedMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AIR_GAPPED, enabled).apply()
        _airGappedMode.value = enabled
        if (enabled) {
            setPreferOnlineGemini(false)
            setPhoneActionsEnabled(false)
            prefs.edit().putString(KEY_QUERY_ENGINE_MODE, QueryEngineMode.OFFLINE.name).apply()
            _queryEngineMode.value = QueryEngineMode.OFFLINE
        }
    }

    fun setPreferOnlineGemini(enabled: Boolean) {
        val effective = if (_airGappedMode.value) false else enabled
        prefs.edit().putBoolean(KEY_PREFER_ONLINE, effective).apply()
        _preferOnlineGemini.value = effective
    }

    fun setQueryEngineMode(mode: QueryEngineMode) {
        val effective = if (_airGappedMode.value) QueryEngineMode.OFFLINE else mode
        prefs.edit().putString(KEY_QUERY_ENGINE_MODE, effective.name).apply()
        _queryEngineMode.value = effective
        when (effective) {
            QueryEngineMode.OFFLINE -> setPreferOnlineGemini(false)
            QueryEngineMode.GEMINI, QueryEngineMode.AUTO -> setPreferOnlineGemini(!_airGappedMode.value)
            QueryEngineMode.WIKIPEDIA, QueryEngineMode.DUCKDUCKGO, QueryEngineMode.ARXIV -> setPreferOnlineGemini(false)
        }
    }

    fun setStrictPromptShield(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_STRICT_SHIELD, enabled).apply()
        _strictPromptShield.value = enabled
    }

    fun setPiiRedactionEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PII_REDACTION, enabled).apply()
        _piiRedactionEnabled.value = enabled
    }

    fun setCameraAccessEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CAMERA_ACCESS, enabled).apply()
        _cameraAccessEnabled.value = enabled
    }

    fun setScreenReadEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SCREEN_READ, enabled).apply()
        _screenReadEnabled.value = enabled
    }

    fun setAccessibilityControlEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ACCESSIBILITY_CTRL, enabled).apply()
        _accessibilityControlEnabled.value = enabled
    }

    fun setBackgroundWakeWordEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BG_WAKE_WORD, enabled).apply()
        _backgroundWakeWordEnabled.value = enabled
    }

    fun setWakeWord(word: String) {
        val clean = word.trim().take(60).ifBlank { "Oye Aegis" }
        prefs.edit().putString(KEY_WAKE_WORD, clean).apply()
        _wakeWord.value = clean
    }

    fun setAutoCacheOnlineAnswers(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_CACHE_ONLINE, enabled).apply()
        _autoCacheOnlineAnswers.value = enabled
    }

    fun setToolForgeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TOOL_FORGE, enabled).apply()
        _toolForgeEnabled.value = enabled
    }

    fun setPhoneActionsEnabled(enabled: Boolean) {
        val effective = if (_airGappedMode.value) false else enabled
        prefs.edit().putBoolean(KEY_PHONE_ACTIONS, effective).apply()
        _phoneActionsEnabled.value = effective
    }

    fun setSeedKnowledgeVersion(version: Int) {
        prefs.edit().putInt(KEY_SEED_VERSION, version).apply()
        _seedKnowledgeVersion.value = version
    }

    fun setShowTelemetryBar(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_TELEMETRY_BAR, enabled).apply()
        _showTelemetryBar.value = enabled
    }

    fun setTtsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TTS_ENABLED, enabled).apply()
        _ttsEnabled.value = enabled
    }

    fun setTtsSpeechRate(rate: Float) {
        val clamped = safeFloat(rate, 0.6f, 1.8f)
        prefs.edit().putFloat(KEY_TTS_RATE, clamped).apply()
        _ttsSpeechRate.value = clamped
    }

    fun setTtsPitch(pitch: Float) {
        val clamped = safeFloat(pitch, 0.6f, 1.6f)
        prefs.edit().putFloat(KEY_TTS_PITCH, clamped).apply()
        _ttsPitch.value = clamped
    }

    companion object {
        // coerceIn no sanea NaN: un float corrupto en prefs llegaba tal
        // cual al TTS. Sin valor finito se vuelve a 1.0.
        private fun safeFloat(value: Float, min: Float, max: Float): Float =
            if (value.isFinite()) value.coerceIn(min, max) else 1.0f

        private const val KEY_AIR_GAPPED = "air_gapped_mode"
        private const val KEY_PREFER_ONLINE = "prefer_online_gemini"
        private const val KEY_STRICT_SHIELD = "strict_prompt_shield"
        private const val KEY_PII_REDACTION = "pii_redaction_enabled"
        private const val KEY_CAMERA_ACCESS = "perm_camera_access"
        private const val KEY_SCREEN_READ = "perm_screen_read"
        private const val KEY_ACCESSIBILITY_CTRL = "perm_accessibility_control"
        private const val KEY_BG_WAKE_WORD = "perm_bg_wake_word"
        private const val KEY_WAKE_WORD = "custom_wake_word"
        private const val KEY_AUTO_CACHE_ONLINE = "auto_cache_online_answers"
        private const val KEY_TOOL_FORGE = "perm_tool_forge_enabled"
        private const val KEY_PHONE_ACTIONS = "perm_phone_actions_enabled"
        private const val KEY_SEED_VERSION = "seed_knowledge_version"
        private const val KEY_QUERY_ENGINE_MODE = "query_engine_mode"
        private const val KEY_SHOW_TELEMETRY_BAR = "show_hud_telemetry_bar"
        private const val KEY_TTS_ENABLED = "tts_enabled"
        private const val KEY_TTS_RATE = "tts_speech_rate"
        private const val KEY_TTS_PITCH = "tts_pitch"
    }
}
