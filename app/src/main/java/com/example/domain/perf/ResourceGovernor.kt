package com.example.domain.perf

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.example.data.local.ResourcePreferences
import com.example.data.model.ResourceConfig
import com.example.data.model.ResourceProfile
import com.example.data.model.ResourceTelemetry
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * Runtime Resource Governor for Aegis Core.
 * Controls:
 * - Bounded IO CoroutineDispatcher via Dispatchers.IO.limitedParallelism(n) (stable in kotlinx-coroutines 1.10.2)
 * - Real-time RAM telemetry (app JVM heap vs system available RAM)
 * - Real-time battery status with optional auto-ECO downgrade at <= 20%
 * - Background/PiP task gating for ECO mode and user policy
 */
class ResourceGovernor(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = ResourcePreferences(appContext)
    val availableCpuCores: Int = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

    // Cached bounded dispatchers keyed by concurrency level (1..4) — zero repeated allocations or leaks
    private val boundedDispatchers = ConcurrentHashMap<Int, CoroutineDispatcher>()

    private val _isInPipOrBackground = MutableStateFlow(false)
    val isInPipOrBackground: StateFlow<Boolean> = _isInPipOrBackground.asStateFlow()

    val savedConfig: StateFlow<ResourceConfig> = preferences.config

    private val _effectiveConfig = MutableStateFlow(computeEffectiveConfig(preferences.config.value, readBatteryStatus()))
    val effectiveConfig: StateFlow<ResourceConfig> = _effectiveConfig.asStateFlow()

    private val _telemetry = MutableStateFlow(buildTelemetrySnapshot())
    val telemetry: StateFlow<ResourceTelemetry> = _telemetry.asStateFlow()

    fun setProfile(profile: ResourceProfile) {
        preferences.applyProfile(profile)
        refreshTelemetry()
    }

    fun updateCustomConfig(transform: (ResourceConfig) -> ResourceConfig) {
        preferences.updateCustom(transform)
        refreshTelemetry()
    }

    fun setInPipOrBackground(active: Boolean) {
        _isInPipOrBackground.value = active
        refreshTelemetry()
    }

    fun refreshTelemetry(): ResourceTelemetry {
        val battery = readBatteryStatus()
        val eff = computeEffectiveConfig(preferences.config.value, battery)
        _effectiveConfig.value = eff
        val snap = buildTelemetrySnapshot(eff, battery)
        _telemetry.value = snap
        return snap
    }

    /**
     * Returns a bounded IO dispatcher honoring the active resource profile's maxWorkerThreads.
     * Cached safely so switching profiles never leaks threads.
     */
    fun ioDispatcher(): CoroutineDispatcher {
        val limit = effectiveConfig.value.maxWorkerThreads
            .coerceIn(ResourceConfig.MIN_THREADS, minOf(ResourceConfig.MAX_THREADS, availableCpuCores))
        return boundedDispatchers.getOrPut(limit) {
            Dispatchers.IO.limitedParallelism(limit)
        }
    }

    /**
     * Determines whether non-critical background distillation / auto-caching should pause.
     */
    fun shouldPauseBackgroundTasks(): Boolean {
        val eff = effectiveConfig.value
        if (eff.profile == ResourceProfile.ECO) return true
        if (_isInPipOrBackground.value && !eff.allowBackgroundTasksInPip) return true
        return false
    }

    fun isLowBatteryEcoTriggered(): Boolean {
        val (level, charging) = readBatteryStatus()
        return preferences.config.value.lowBatteryAutoEco &&
            !charging &&
            level in 0..ResourceConfig.LOW_BATTERY_THRESHOLD_PERCENT
    }

    fun computeEffectiveConfig(
        saved: ResourceConfig,
        battery: Pair<Int, Boolean> = readBatteryStatus()
    ): ResourceConfig {
        val (level, charging) = battery
        val lowBattery = saved.lowBatteryAutoEco &&
            !charging &&
            level in 0..ResourceConfig.LOW_BATTERY_THRESHOLD_PERCENT
        return if (lowBattery && saved.profile != ResourceProfile.ECO) {
            ResourceConfig.presetFor(ResourceProfile.ECO, availableCpuCores)
                .copy(lowBatteryAutoEco = true)
        } else {
            saved.copy(
                maxWorkerThreads = saved.maxWorkerThreads
                    .coerceIn(ResourceConfig.MIN_THREADS, minOf(ResourceConfig.MAX_THREADS, availableCpuCores))
            )
        }
    }

    private fun buildTelemetrySnapshot(
        eff: ResourceConfig = _effectiveConfig.value,
        battery: Pair<Int, Boolean> = readBatteryStatus()
    ): ResourceTelemetry {
        val rt = Runtime.getRuntime()
        val usedAppMb = ((rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)) / MB_DIVISOR
        val maxAppMb = (rt.maxMemory().coerceAtLeast(1L)) / MB_DIVISOR

        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val sysFreeMb = (memInfo.availMem.coerceAtLeast(0L)) / MB_DIVISOR
        val sysTotalMb = (memInfo.totalMem.coerceAtLeast(0L)) / MB_DIVISOR

        val lowBatActive = preferences.config.value.lowBatteryAutoEco &&
            !battery.second &&
            battery.first in 0..ResourceConfig.LOW_BATTERY_THRESHOLD_PERCENT

        return ResourceTelemetry(
            appUsedRamMb = usedAppMb,
            appMaxRamMb = maxAppMb,
            systemFreeRamMb = sysFreeMb,
            systemTotalRamMb = sysTotalMb,
            batteryPercent = battery.first,
            isCharging = battery.second,
            activeWorkerLimit = eff.maxWorkerThreads,
            availableCpuCores = availableCpuCores,
            effectiveProfile = eff.profile,
            lowBatteryEcoActive = lowBatActive,
            orbQuality = eff.orbQuality,
            backgroundPaused = eff.profile == ResourceProfile.ECO ||
                (_isInPipOrBackground.value && !eff.allowBackgroundTasksInPip)
        )
    }

    private fun readBatteryStatus(): Pair<Int, Boolean> {
        return try {
            val bm = appContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val intent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val levelFromBm = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            val level = if (levelFromBm in 0..100) {
                levelFromBm
            } else {
                val rawLevel = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                if (rawLevel >= 0 && scale > 0) ((rawLevel * 100) / scale).coerceIn(0, 100) else 100
            }
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL ||
                (bm?.isCharging == true)
            level to isCharging
        } catch (_: Exception) {
            100 to false
        }
    }

    companion object {
        private const val MB_DIVISOR = 1024L * 1024L
    }
}
