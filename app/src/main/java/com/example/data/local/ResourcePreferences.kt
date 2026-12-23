package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import com.example.data.model.GeminiOutputBudget
import com.example.data.model.OrbQuality
import com.example.data.model.ResourceConfig
import com.example.data.model.ResourceProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persists user resource & AI power profile preferences using lightweight SharedPreferences
 * for instant, non-blocking startup initialization (zero Main Thread stalls).
 */
class ResourcePreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val availableCores: Int = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

    private val _config = MutableStateFlow(loadFromPrefs())
    val config: StateFlow<ResourceConfig> = _config.asStateFlow()

    private fun loadFromPrefs(): ResourceConfig {
        val profile = ResourceProfile.fromString(
            prefs.getString(KEY_PROFILE, ResourceProfile.BALANCED.name) ?: ResourceProfile.BALANCED.name
        )
        val defaults = ResourceConfig.presetFor(profile, availableCores)
        if (!prefs.contains(KEY_THREADS)) {
            return defaults
        }
        return ResourceConfig(
            profile = profile,
            maxWorkerThreads = prefs.getInt(KEY_THREADS, defaults.maxWorkerThreads)
                .coerceIn(ResourceConfig.MIN_THREADS, minOf(ResourceConfig.MAX_THREADS, availableCores)),
            maxHistoryMessages = prefs.getInt(KEY_HISTORY, defaults.maxHistoryMessages)
                .coerceIn(ResourceConfig.MIN_HISTORY, ResourceConfig.MAX_HISTORY),
            maxRagChunks = prefs.getInt(KEY_RAG_CHUNKS, defaults.maxRagChunks)
                .coerceIn(ResourceConfig.MIN_RAG_CHUNKS, ResourceConfig.MAX_RAG_CHUNKS),
            orbQuality = OrbQuality.fromString(
                prefs.getString(KEY_ORB_QUALITY, defaults.orbQuality.name) ?: defaults.orbQuality.name
            ),
            outputBudget = GeminiOutputBudget.fromString(
                prefs.getString(KEY_OUTPUT_BUDGET, defaults.outputBudget.name) ?: defaults.outputBudget.name
            ),
            allowBackgroundTasksInPip = prefs.getBoolean(KEY_ALLOW_BG_PIP, defaults.allowBackgroundTasksInPip),
            lowBatteryAutoEco = prefs.getBoolean(KEY_LOW_BATTERY_ECO, defaults.lowBatteryAutoEco)
        )
    }

    fun applyProfile(profile: ResourceProfile) {
        val target = if (profile == ResourceProfile.CUSTOM) {
            _config.value.copy(profile = ResourceProfile.CUSTOM)
        } else {
            ResourceConfig.presetFor(profile, availableCores)
                .copy(lowBatteryAutoEco = _config.value.lowBatteryAutoEco)
        }
        save(target)
    }

    fun updateCustom(transform: (ResourceConfig) -> ResourceConfig) {
        val current = _config.value
        val updated = transform(current).let { cfg ->
            cfg.copy(
                profile = ResourceProfile.CUSTOM,
                maxWorkerThreads = cfg.maxWorkerThreads
                    .coerceIn(ResourceConfig.MIN_THREADS, minOf(ResourceConfig.MAX_THREADS, availableCores)),
                maxHistoryMessages = cfg.maxHistoryMessages
                    .coerceIn(ResourceConfig.MIN_HISTORY, ResourceConfig.MAX_HISTORY),
                maxRagChunks = cfg.maxRagChunks
                    .coerceIn(ResourceConfig.MIN_RAG_CHUNKS, ResourceConfig.MAX_RAG_CHUNKS)
            )
        }
        save(updated)
    }

    fun save(config: ResourceConfig) {
        // Tope central: ningún llamador puede persistir hilos/historial/RAG
        // fuera de rango aunque no pase por updateCustom().
        val safe = config.copy(
            maxWorkerThreads = config.maxWorkerThreads
                .coerceIn(ResourceConfig.MIN_THREADS, minOf(ResourceConfig.MAX_THREADS, availableCores)),
            maxHistoryMessages = config.maxHistoryMessages
                .coerceIn(ResourceConfig.MIN_HISTORY, ResourceConfig.MAX_HISTORY),
            maxRagChunks = config.maxRagChunks
                .coerceIn(ResourceConfig.MIN_RAG_CHUNKS, ResourceConfig.MAX_RAG_CHUNKS)
        )
        prefs.edit()
            .putString(KEY_PROFILE, safe.profile.name)
            .putInt(KEY_THREADS, safe.maxWorkerThreads)
            .putInt(KEY_HISTORY, safe.maxHistoryMessages)
            .putInt(KEY_RAG_CHUNKS, safe.maxRagChunks)
            .putString(KEY_ORB_QUALITY, safe.orbQuality.name)
            .putString(KEY_OUTPUT_BUDGET, safe.outputBudget.name)
            .putBoolean(KEY_ALLOW_BG_PIP, safe.allowBackgroundTasksInPip)
            .putBoolean(KEY_LOW_BATTERY_ECO, safe.lowBatteryAutoEco)
            .apply()
        _config.value = safe
    }

    companion object {
        private const val PREFS_NAME = "aegis_resource_prefs"
        private const val KEY_PROFILE = "resource_profile"
        private const val KEY_THREADS = "max_worker_threads"
        private const val KEY_HISTORY = "max_history_messages"
        private const val KEY_RAG_CHUNKS = "max_rag_chunks"
        private const val KEY_ORB_QUALITY = "orb_quality"
        private const val KEY_OUTPUT_BUDGET = "gemini_output_budget"
        private const val KEY_ALLOW_BG_PIP = "allow_bg_tasks_pip"
        private const val KEY_LOW_BATTERY_ECO = "low_battery_auto_eco"
    }
}
