package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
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

    private val _wakeWord = MutableStateFlow(prefs.getString(KEY_WAKE_WORD, "Oye Aegis") ?: "Oye Aegis")
    val wakeWord: StateFlow<String> = _wakeWord.asStateFlow()

    private val _autoCacheOnlineAnswers = MutableStateFlow(prefs.getBoolean(KEY_AUTO_CACHE_ONLINE, false))
    val autoCacheOnlineAnswers: StateFlow<Boolean> = _autoCacheOnlineAnswers.asStateFlow()

    // ToolForge dynamic custom tool synthesis permission (STRICTLY OFF by default!)
    private val _toolForgeEnabled = MutableStateFlow(prefs.getBoolean(KEY_TOOL_FORGE, false))
    val toolForgeEnabled: StateFlow<Boolean> = _toolForgeEnabled.asStateFlow()

    fun setAirGappedMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AIR_GAPPED, enabled).apply()
        _airGappedMode.value = enabled
        if (enabled) {
            setPreferOnlineGemini(false)
        }
    }

    fun setPreferOnlineGemini(enabled: Boolean) {
        val effective = if (_airGappedMode.value) false else enabled
        prefs.edit().putBoolean(KEY_PREFER_ONLINE, effective).apply()
        _preferOnlineGemini.value = effective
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
        val clean = word.trim().ifBlank { "Oye Aegis" }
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

    companion object {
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
    }
}
