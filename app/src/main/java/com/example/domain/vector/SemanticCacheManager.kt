package com.example.domain.vector

import com.example.domain.ai.CircuitState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicInteger

/**
 * Alias público para unificar la nomenclatura `SemanticCacheManager` con
 * la implementación existente [SemanticResponseCache] (Room v10 + LRU + coseno >= 0.88).
 */
typealias SemanticCacheManager = SemanticResponseCache

/**
 * Snapshot ligero de telemetría para la mini-barra del HUD.
 */
data class HudTelemetryState(
    val lastLatencyMs: Long = 0L,
    val lastEngineLabel: String = "Local",
    val cacheLookups: Int = 0,
    val cacheHits: Int = 0,
    val circuitState: CircuitState = CircuitState.CLOSED,
    val circuitRemainingSec: Long = 0L,
    val circuitNotice: String? = null,
    val lastCacheHitTimestampMs: Long = 0L
) {
    val cacheHitPercent: Int
        get() = if (cacheLookups <= 0) 0 else ((cacheHits * 100) / cacheLookups).coerceIn(0, 100)
}

/**
 * Rastreador central en memoria (sin allocations pesadas ni I/O) para alimentar
 * la mini-barra de telemetría del HUD desde cualquier capa de la app.
 */
object HudTelemetryTracker {
    private val lookupsCounter = AtomicInteger(0)
    private val hitsCounter = AtomicInteger(0)

    private val _state = MutableStateFlow(HudTelemetryState())
    val state: StateFlow<HudTelemetryState> = _state.asStateFlow()

    private val _showTelemetryBar = MutableStateFlow(true)
    val showTelemetryBar: StateFlow<Boolean> = _showTelemetryBar.asStateFlow()

    fun setShowTelemetryBar(enabled: Boolean) {
        _showTelemetryBar.value = enabled
    }

    fun recordCacheLookup(isHit: Boolean, nowMs: Long = System.currentTimeMillis()) {
        val total = lookupsCounter.incrementAndGet()
        val hits = if (isHit) hitsCounter.incrementAndGet() else hitsCounter.get()
        _state.update {
            it.copy(
                cacheLookups = total,
                cacheHits = hits,
                lastCacheHitTimestampMs = if (isHit) nowMs else it.lastCacheHitTimestampMs
            )
        }
    }

    fun recordEngineExecution(
        latencyMs: Long,
        engineLabel: String
    ) {
        _state.update {
            it.copy(
                lastLatencyMs = latencyMs.coerceAtLeast(0L),
                lastEngineLabel = engineLabel.take(18)
            )
        }
    }

    fun recordCircuitState(
        state: CircuitState,
        remainingSec: Long,
        notice: String? = null
    ) {
        _state.update {
            it.copy(
                circuitState = state,
                circuitRemainingSec = remainingSec.coerceAtLeast(0L),
                circuitNotice = notice
            )
        }
    }

    /**
     * Memoria aproximada del heap Java usada por la app (MB), sin bloquear GC.
     */
    fun approxUsedRamMb(): Int {
        val rt = Runtime.getRuntime()
        val usedBytes = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
        return (usedBytes / (1024L * 1024L)).toInt()
    }

    fun resetForTest() {
        lookupsCounter.set(0)
        hitsCounter.set(0)
        _state.value = HudTelemetryState()
    }
}
