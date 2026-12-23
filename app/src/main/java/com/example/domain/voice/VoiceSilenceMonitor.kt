package com.example.domain.voice

import android.os.SystemClock

/**
 * Detector básico de silencio (VAD por energía/RMS) para voz.
 *
 * - Normaliza el valor `rmsdB` de `SpeechRecognizer.RecognitionListener.onRmsChanged`
 *   a un nivel `0f..1f` apto para animar `AegisOrbView`.
 * - Tras detectar voz por encima de [speechThreshold], cuando la energía cae por debajo
 *   de [silenceThreshold] durante [silenceDurationMs] (~1.5 s por defecto),
 *   [shouldAutoSubmit] devuelve `true` para enviar el turno automáticamente sin pulsar nada.
 */
class VoiceSilenceMonitor(
    val speechThreshold: Float = DEFAULT_SPEECH_THRESHOLD,
    val silenceThreshold: Float = DEFAULT_SILENCE_THRESHOLD,
    val silenceDurationMs: Long = DEFAULT_SILENCE_DURATION_MS
) {
    private var speechDetected = false
    private var silenceStartMs: Long = 0L
    private var hasTriggered = false

    @Volatile
    var currentMicLevel: Float = 0f
        private set

    /**
     * Procesa una muestra de energía RMS (en dB típicos de Android: ~-2f a 10f).
     * @return nivel de micrófono normalizado en `[0f, 1f]`.
     */
    fun onRmsDb(rmsDb: Float, nowMs: Long = SystemClock.elapsedRealtime()): Float {
        val normalized = normalizeRmsDb(rmsDb)
        return onNormalizedLevel(normalized, nowMs)
    }

    /**
     * Procesa un nivel ya normalizado en `[0f, 1f]`.
     */
    fun onNormalizedLevel(level: Float, nowMs: Long = SystemClock.elapsedRealtime()): Float {
        val clamped = level.coerceIn(0f, 1f)
        currentMicLevel = clamped

        if (clamped >= speechThreshold) {
            speechDetected = true
            silenceStartMs = 0L
        } else if (speechDetected && clamped <= silenceThreshold) {
            if (silenceStartMs == 0L) {
                silenceStartMs = nowMs
            }
        } else if (clamped > silenceThreshold) {
            // Energía intermedia: ya no hay silencio continuo.
            silenceStartMs = 0L
        }
        return clamped
    }

    /**
     * Marca explícitamente que ya se recibió texto parcial de voz (útil cuando algunos
     * motores de Android no reportan picos de RMS altos).
     */
    fun onSpeechTextReceived(nowMs: Long = SystemClock.elapsedRealtime()) {
        speechDetected = true
        silenceStartMs = nowMs
    }

    /**
     * Devuelve `true` una única vez cuando se detectó voz previa y ha transcurrido
     * al menos [silenceDurationMs] en silencio continuo.
     */
    fun shouldAutoSubmit(nowMs: Long = SystemClock.elapsedRealtime()): Boolean {
        if (hasTriggered || !speechDetected || silenceStartMs == 0L) return false
        val silentFor = nowMs - silenceStartMs
        if (silentFor >= silenceDurationMs) {
            hasTriggered = true
            return true
        }
        return false
    }

    fun isSpeechActive(): Boolean = speechDetected

    fun remainingSilenceMs(nowMs: Long = SystemClock.elapsedRealtime()): Long {
        if (!speechDetected || silenceStartMs == 0L) return silenceDurationMs
        return (silenceDurationMs - (nowMs - silenceStartMs)).coerceAtLeast(0L)
    }

    fun reset() {
        speechDetected = false
        silenceStartMs = 0L
        hasTriggered = false
        currentMicLevel = 0f
    }

    companion object {
        const val DEFAULT_SPEECH_THRESHOLD = 0.28f
        const val DEFAULT_SILENCE_THRESHOLD = 0.16f
        const val DEFAULT_SILENCE_DURATION_MS = 1_500L

        /**
         * Mapea el rango típico de `onRmsChanged` en Android (-2 dB .. 10 dB) a [0f, 1f].
         */
        fun normalizeRmsDb(rmsDb: Float): Float {
            if (rmsDb.isNaN() || rmsDb.isInfinite()) return 0f
            return ((rmsDb + 2f) / 12f).coerceIn(0f, 1f)
        }
    }
}
