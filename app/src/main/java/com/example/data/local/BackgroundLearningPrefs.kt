package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

data class BackgroundLearningConfig(
    // Interruptor maestro de auto-aprendizaje (interacción, borradores online
    // y segundo plano). Apagarlo no borra lo ya aprendido ni bloquea guardar
    // un recuerdo que Eduardo pide explícitamente con «recuerda que…».
    val selfLearningEnabled: Boolean = true,
    val backgroundLearningEnabled: Boolean = false,
    val onlyOnWifi: Boolean = true,
    val pauseOnLowBattery: Boolean = true,
    val intervalHours: Long = DEFAULT_INTERVAL_HOURS,
    val notificationsEnabled: Boolean = true,
    val autoFocusTopics: List<String> = emptyList(),
    val lastRunMs: Long = 0L,
    val lastSummary: String = "",
    val lastLearnedCount: Int = 0,
    val lastXpGained: Int = 0,
    // Último ajuste automático aplicado (👍/👎, estilo) para que sea visible.
    val lastAdjustmentSummary: String = "",
    val lastAdjustmentMs: Long = 0L
) {
    companion object {
        const val DEFAULT_INTERVAL_HOURS = 12L
        val SUPPORTED_INTERVALS = listOf(12L, 24L)
    }
}

/**
 * Persistent preferences for controlled background autonomous evolution (WorkManager).
 * Strictly OFF by default to protect battery, mobile data, and user privacy.
 */
class BackgroundLearningPrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(readConfig())
    val config: StateFlow<BackgroundLearningConfig> = _config.asStateFlow()

    val current: BackgroundLearningConfig
        get() = readConfig().also { fresh -> _config.value = fresh }

    fun setSelfLearningEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SELF_LEARNING_ENABLED, enabled).apply()
        if (!enabled) {
            // Sin auto-aprendizaje no hay ciclo en segundo plano que valga.
            prefs.edit().putBoolean(KEY_ENABLED, false).apply()
        }
        refresh()
    }

    fun recordAdjustment(summary: String) {
        prefs.edit()
            .putString(KEY_LAST_ADJUSTMENT, summary.take(280))
            .putLong(KEY_LAST_ADJUSTMENT_MS, System.currentTimeMillis())
            .apply()
        refresh()
    }

    fun setEnabled(enabled: Boolean) {
        // Con el interruptor maestro apagado no se puede reactivar el
        // segundo plano por la puerta de atrás.
        val effective = enabled && prefs.getBoolean(KEY_SELF_LEARNING_ENABLED, true)
        prefs.edit().putBoolean(KEY_ENABLED, effective).apply()
        refresh()
    }

    fun setOnlyOnWifi(onlyWifi: Boolean) {
        prefs.edit().putBoolean(KEY_ONLY_WIFI, onlyWifi).apply()
        refresh()
    }

    fun setPauseOnLowBattery(pause: Boolean) {
        prefs.edit().putBoolean(KEY_PAUSE_LOW_BATTERY, pause).apply()
        refresh()
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIFICATIONS_ENABLED, enabled).apply()
        refresh()
    }

    fun setIntervalHours(hours: Long) {
        val safe = if (hours in BackgroundLearningConfig.SUPPORTED_INTERVALS) {
            hours
        } else {
            BackgroundLearningConfig.DEFAULT_INTERVAL_HOURS
        }
        prefs.edit().putLong(KEY_INTERVAL_HOURS, safe).apply()
        refresh()
    }

    fun addFocusTopic(rawTopic: String): Boolean {
        val clean = rawTopic.trim().take(120)
        if (clean.length < 2) return false
        val existing = readFocusTopics()
        if (existing.any { it.equals(clean, ignoreCase = true) }) return false
        val updated = (existing + clean).takeLast(MAX_FOCUS_TOPICS)
        saveFocusTopics(updated)
        refresh()
        return true
    }

    fun removeFocusTopic(topic: String) {
        val updated = readFocusTopics().filterNot { it.equals(topic.trim(), ignoreCase = true) }
        saveFocusTopics(updated)
        refresh()
    }

    fun setFocusTopics(topics: List<String>) {
        val cleaned = topics.map { it.trim().take(120) }
            .filter { it.length >= 2 }
            .distinctBy { it.lowercase() }
            .take(MAX_FOCUS_TOPICS)
        saveFocusTopics(cleaned)
        refresh()
    }

    fun recordRunResult(
        timestampMs: Long,
        summary: String,
        learnedCount: Int,
        xpGained: Int
    ) {
        prefs.edit()
            .putLong(KEY_LAST_RUN_MS, timestampMs)
            .putString(KEY_LAST_SUMMARY, summary.take(280))
            .putInt(KEY_LAST_LEARNED_COUNT, learnedCount.coerceAtLeast(0))
            .putInt(KEY_LAST_XP_GAINED, xpGained.coerceAtLeast(0))
            .apply()
        refresh()
    }

    fun forceDisableForAirGap() {
        prefs.edit().putBoolean(KEY_ENABLED, false).apply()
        refresh()
    }

    fun refresh(): BackgroundLearningConfig {
        val snap = readConfig()
        _config.value = snap
        return snap
    }

    private fun readConfig(): BackgroundLearningConfig {
        val interval = prefs.getLong(KEY_INTERVAL_HOURS, BackgroundLearningConfig.DEFAULT_INTERVAL_HOURS)
        val safeInterval = if (interval in BackgroundLearningConfig.SUPPORTED_INTERVALS) {
            interval
        } else {
            BackgroundLearningConfig.DEFAULT_INTERVAL_HOURS
        }
        return BackgroundLearningConfig(
            selfLearningEnabled = prefs.getBoolean(KEY_SELF_LEARNING_ENABLED, true),
            backgroundLearningEnabled = prefs.getBoolean(KEY_ENABLED, false) &&
                prefs.getBoolean(KEY_SELF_LEARNING_ENABLED, true),
            onlyOnWifi = prefs.getBoolean(KEY_ONLY_WIFI, true),
            pauseOnLowBattery = prefs.getBoolean(KEY_PAUSE_LOW_BATTERY, true),
            intervalHours = safeInterval,
            notificationsEnabled = prefs.getBoolean(KEY_NOTIFICATIONS_ENABLED, true),
            autoFocusTopics = readFocusTopics(),
            lastRunMs = prefs.getLong(KEY_LAST_RUN_MS, 0L),
            lastSummary = prefs.getString(KEY_LAST_SUMMARY, "").orEmpty().take(280),
            lastLearnedCount = prefs.getInt(KEY_LAST_LEARNED_COUNT, 0),
            lastXpGained = prefs.getInt(KEY_LAST_XP_GAINED, 0),
            lastAdjustmentSummary = prefs.getString(KEY_LAST_ADJUSTMENT, "").orEmpty().take(280),
            lastAdjustmentMs = prefs.getLong(KEY_LAST_ADJUSTMENT_MS, 0L)
        )
    }

    private fun readFocusTopics(): List<String> {
        val raw = prefs.getString(KEY_FOCUS_TOPICS, "[]").orEmpty()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optString(i).trim().take(120).takeIf { it.length >= 2 }
            }.distinctBy { it.lowercase() }.take(MAX_FOCUS_TOPICS)
        }.getOrDefault(emptyList())
    }

    private fun saveFocusTopics(topics: List<String>) {
        val arr = JSONArray()
        topics.forEach { arr.put(it) }
        prefs.edit().putString(KEY_FOCUS_TOPICS, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "aegis_background_learning_prefs"
        private const val KEY_SELF_LEARNING_ENABLED = "self_learning_enabled"
        private const val KEY_LAST_ADJUSTMENT = "last_adjustment_summary"
        private const val KEY_LAST_ADJUSTMENT_MS = "last_adjustment_ms"
        private const val KEY_ENABLED = "background_learning_enabled"
        private const val KEY_ONLY_WIFI = "only_on_wifi"
        private const val KEY_PAUSE_LOW_BATTERY = "pause_on_low_battery"
        private const val KEY_INTERVAL_HOURS = "interval_hours"
        private const val KEY_NOTIFICATIONS_ENABLED = "notifications_enabled"
        private const val KEY_FOCUS_TOPICS = "auto_focus_topics_json"
        private const val KEY_LAST_RUN_MS = "last_run_ms"
        private const val KEY_LAST_SUMMARY = "last_summary"
        private const val KEY_LAST_LEARNED_COUNT = "last_learned_count"
        private const val KEY_LAST_XP_GAINED = "last_xp_gained"
        const val MAX_FOCUS_TOPICS = 12
    }
}
