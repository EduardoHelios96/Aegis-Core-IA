package com.example.domain.ai

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Estado del disyuntor (Circuit Breaker) para Gemini Online.
 *
 * - [CLOSED]: operación normal, se permiten peticiones a la nube.
 * - [OPEN]: abierto tras [failureThreshold] fallos consecutivos; las peticiones se
 *   redirigen inmediatamente a local (FTS5/ONNX) o motores públicos gratuitos durante
 *   [openDurationMs].
 * - [HALF_OPEN]: ventana expirada; se permite una única petición de prueba para confirmar
 *   recuperación de la nube.
 */
enum class CircuitState {
    CLOSED,
    OPEN,
    HALF_OPEN
}

data class CircuitBreakerSnapshot(
    val state: CircuitState,
    val consecutiveFailures: Int,
    val remainingOpenSeconds: Long,
    val lastFailureReason: String?
)

/**
 * Disyuntor thread-safe para proteger al usuario contra esperas, errores HTTP 429,
 * timeouts o caídas de red de Gemini Online.
 *
 * Regla por defecto: tras 3 fallos consecutivos, el circuito permanece OPEN durante 60 s
 * y realiza fallback escalonado sin bloquear la UI.
 */
class EngineCircuitBreaker(
    val failureThreshold: Int = DEFAULT_FAILURE_THRESHOLD,
    val openDurationMs: Long = DEFAULT_OPEN_DURATION_MS
) {
    private val stateRef = AtomicReference(CircuitState.CLOSED)
    private val consecutiveFailures = AtomicInteger(0)
    private val openedAtMs = AtomicLong(0L)
    private val lastFailureReason = AtomicReference<String?>(null)
    private val halfOpenProbeInFlight = AtomicReference(false)

    @Synchronized
    fun allowRequest(nowMs: Long = System.currentTimeMillis()): Boolean {
        return when (stateRef.get()) {
            CircuitState.CLOSED -> true
            CircuitState.OPEN -> {
                val elapsed = nowMs - openedAtMs.get()
                if (elapsed >= openDurationMs) {
                    stateRef.set(CircuitState.HALF_OPEN)
                    halfOpenProbeInFlight.set(true)
                    true
                } else {
                    false
                }
            }
            CircuitState.HALF_OPEN -> {
                if (halfOpenProbeInFlight.compareAndSet(false, true)) {
                    true
                } else {
                    false
                }
            }
        }
    }

    @Synchronized
    fun recordSuccess() {
        consecutiveFailures.set(0)
        openedAtMs.set(0L)
        lastFailureReason.set(null)
        halfOpenProbeInFlight.set(false)
        stateRef.set(CircuitState.CLOSED)
    }

    @Synchronized
    fun recordFailure(
        reason: String? = null,
        nowMs: Long = System.currentTimeMillis()
    ): CircuitState {
        halfOpenProbeInFlight.set(false)
        lastFailureReason.set(reason?.take(120))
        val failures = consecutiveFailures.incrementAndGet()
        return if (stateRef.get() == CircuitState.HALF_OPEN || failures >= failureThreshold) {
            openedAtMs.set(nowMs)
            stateRef.set(CircuitState.OPEN)
            CircuitState.OPEN
        } else {
            stateRef.get()
        }
    }

    @Synchronized
    fun currentState(nowMs: Long = System.currentTimeMillis()): CircuitState {
        val current = stateRef.get()
        if (current == CircuitState.OPEN && (nowMs - openedAtMs.get()) >= openDurationMs) {
            stateRef.set(CircuitState.HALF_OPEN)
            halfOpenProbeInFlight.set(false)
            return CircuitState.HALF_OPEN
        }
        return current
    }

    @Synchronized
    fun remainingOpenSeconds(nowMs: Long = System.currentTimeMillis()): Long {
        if (currentState(nowMs) != CircuitState.OPEN) return 0L
        val remainingMs = (openDurationMs - (nowMs - openedAtMs.get())).coerceAtLeast(0L)
        return ((remainingMs + 999L) / 1000L)
    }

    @Synchronized
    fun snapshot(nowMs: Long = System.currentTimeMillis()): CircuitBreakerSnapshot {
        val st = currentState(nowMs)
        return CircuitBreakerSnapshot(
            state = st,
            consecutiveFailures = consecutiveFailures.get(),
            remainingOpenSeconds = if (st == CircuitState.OPEN) remainingOpenSeconds(nowMs) else 0L,
            lastFailureReason = lastFailureReason.get()
        )
    }

    @Synchronized
    fun reset() {
        consecutiveFailures.set(0)
        openedAtMs.set(0L)
        lastFailureReason.set(null)
        halfOpenProbeInFlight.set(false)
        stateRef.set(CircuitState.CLOSED)
    }

    companion object {
        const val DEFAULT_FAILURE_THRESHOLD = 3
        const val DEFAULT_OPEN_DURATION_MS = 60_000L

        /**
         * Detecta errores elegibles para abrir el circuito (429, cuota, timeout, red).
         */
        fun isTripWorthyError(message: String?): Boolean {
            if (message.isNullOrBlank()) return true
            val lower = message.lowercase()
            // Palabras/códigos completos: «rate» dentro de «generated» o un
            // «500» dentro de un conteo de tokens no deben abrir el circuito.
            return Regex("\\b(?:429|500|503)\\b").containsMatchIn(lower) ||
                lower.contains("quota") ||
                lower.contains("rate limit") ||
                lower.contains("too many requests") ||
                lower.contains("timeout") ||
                lower.contains("timed out") ||
                lower.contains("connection") ||
                lower.contains("network") ||
                lower.contains("unable to resolve host") ||
                lower.contains("unknownhost") ||
                lower.contains("ioexception") ||
                lower.contains("unavailable") ||
                lower.contains("no está configurado") ||
                lower.contains("sin conexión") ||
                lower.contains("error de red")
        }
    }
}
