package com.example.domain.perf

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

data class ThermalGuardStatus(
    val batteryPercent: Int,
    val isCharging: Boolean,
    val thermalStatusCode: Int,
    val thermalLabel: String,
    val shouldThrottleBackground: Boolean,
    val shouldReduceAnimations: Boolean,
    val reason: String
)

/**
 * Guardia térmica y energética para Snapdragon / Redmagic.
 *
 * Regla de protección:
 * - Si la batería es `<= 20%` (sin cargar) O el estado térmico es `THERMAL_STATUS_MODERATE` o superior:
 *   pospone automáticamente `AutonomousLearningWorker`, limita vectorización en segundo plano
 *   y reduce animaciones del HUD.
 */
object ThermalGuard {

    const val LOW_BATTERY_THRESHOLD_PCT = 20

    fun evaluate(context: Context): ThermalGuardStatus {
        val appContext = context.applicationContext
        val (batteryPct, isCharging) = readBattery(appContext)
        val thermalCode = readThermalStatus(appContext)
        return evaluateValues(
            batteryPercent = batteryPct,
            isCharging = isCharging,
            thermalStatusCode = thermalCode
        )
    }

    /**
     * Función pura para pruebas unitarias en JVM.
     */
    fun evaluateValues(
        batteryPercent: Int,
        isCharging: Boolean,
        thermalStatusCode: Int
    ): ThermalGuardStatus {
        val thermalLabel = when (thermalStatusCode) {
            PowerManager.THERMAL_STATUS_NONE -> "Óptimo"
            PowerManager.THERMAL_STATUS_LIGHT -> "Ligero"
            PowerManager.THERMAL_STATUS_MODERATE -> "Moderado"
            PowerManager.THERMAL_STATUS_SEVERE -> "Severo"
            PowerManager.THERMAL_STATUS_CRITICAL -> "Crítico"
            PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergencia"
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "Apagado térmico"
            else -> "Desconocido"
        }

        // <= umbral y también al 0%: antes `1 until 20` dejaba sin freno
        // justo la batería agotada y discrepaba del ResourceGovernor (<=20).
        val lowBatteryUnplugged = batteryPercent in 0..LOW_BATTERY_THRESHOLD_PCT && !isCharging
        val hotDevice = thermalStatusCode >= PowerManager.THERMAL_STATUS_MODERATE
        val shouldThrottle = lowBatteryUnplugged || hotDevice

        val reason = when {
            hotDevice && lowBatteryUnplugged ->
                "Temperatura $thermalLabel y batería baja ($batteryPercent%)."
            hotDevice ->
                "Temperatura $thermalLabel: ahorro térmico activo."
            lowBatteryUnplugged ->
                "Batería baja ($batteryPercent% sin cargar): tareas diferidas."
            else ->
                "Condición térmica y energética normal."
        }

        return ThermalGuardStatus(
            batteryPercent = batteryPercent,
            isCharging = isCharging,
            thermalStatusCode = thermalStatusCode,
            thermalLabel = thermalLabel,
            shouldThrottleBackground = shouldThrottle,
            shouldReduceAnimations = shouldThrottle,
            reason = reason
        )
    }

    private fun readBattery(context: Context): Pair<Int, Boolean> {
        return runCatching {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val pct = if (level >= 0 && scale > 0) {
                ((level * 100) / scale).coerceIn(0, 100)
            } else {
                bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                    ?.takeIf { it in 0..100 } ?: 100
            }
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL ||
                (bm?.isCharging == true)
            pct to charging
        }.getOrDefault(100 to false)
    }

    private fun readThermalStatus(context: Context): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return PowerManager.THERMAL_STATUS_NONE
        return runCatching {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
        }.getOrDefault(PowerManager.THERMAL_STATUS_NONE)
    }
}
