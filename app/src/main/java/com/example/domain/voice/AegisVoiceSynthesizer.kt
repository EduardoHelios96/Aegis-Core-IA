package com.example.domain.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID
import kotlin.math.sin

/**
 * Sintetizador de voz local basado en Android `TextToSpeech` con:
 * - Perfil ajustable de velocidad (`speechRate`) y tono (`pitch`).
 * - Soporte de **barge-in** inmediato (`bargeInStop()` -> `tts.stop()`).
 * - Estado `isSpeaking` y `speechAmplitude` (0f..1f) sincronizados con `AgentState.SPEAKING`.
 */
class AegisVoiceSynthesizer(
    context: Context,
    initialRate: Float = 1.0f,
    initialPitch: Float = 1.0f
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var tts: TextToSpeech? = null

    @Volatile
    private var isReady = false

    // Utterances en curso: con QUEUE_ADD, el onDone de la primera no debe
    // apagar isSpeaking mientras la segunda sigue sonando.
    private val activeUtterances = mutableSetOf<String>()

    // Texto pedido antes de que TTS termine de inicializar: se dice al estar listo
    // en vez de perderse en silencio.
    @Volatile
    private var pendingSpeech: String? = null
    private var pulseJob: Job? = null

    private var speechRate: Float = sanitizeRate(initialRate)
    private var pitch: Float = sanitizePitch(initialPitch)

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _speechAmplitude = MutableStateFlow(0f)
    val speechAmplitude: StateFlow<Float> = _speechAmplitude.asStateFlow()

    init {
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val instance = tts ?: return@TextToSpeech
                    val es = Locale("es", "ES")
                    val res = instance.setLanguage(es)
                    if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                        instance.language = Locale.getDefault()
                    }
                    instance.setSpeechRate(speechRate)
                    instance.setPitch(pitch)
                    instance.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            utteranceId?.let { synchronized(activeUtterances) { activeUtterances.add(it) } }
                            _isSpeaking.value = true
                            startAmplitudePulse()
                        }

                        override fun onDone(utteranceId: String?) = onUtteranceFinished(utteranceId)

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) = onUtteranceFinished(utteranceId)

                        override fun onStop(utteranceId: String?, interrupted: Boolean) =
                            onUtteranceFinished(utteranceId)
                    })
                    isReady = true
                    pendingSpeech?.let { queued ->
                        pendingSpeech = null
                        speak(queued)
                    }
                } else {
                    // Sin motor TTS no retener texto pendiente para siempre.
                    pendingSpeech = null
                    isReady = false
                }
            }
        }
    }

    fun updateVoiceProfile(rate: Float, pitch: Float) {
        this.speechRate = sanitizeRate(rate)
        this.pitch = sanitizePitch(pitch)
        runCatching {
            tts?.setSpeechRate(this.speechRate)
            tts?.setPitch(this.pitch)
        }
    }

    private fun onUtteranceFinished(utteranceId: String?) {
        val remaining = synchronized(activeUtterances) {
            utteranceId?.let { activeUtterances.remove(it) }
            activeUtterances.size
        }
        if (remaining == 0) {
            stopAmplitudePulse()
            _isSpeaking.value = false
        }
    }

    fun speak(rawText: String, flush: Boolean = true) {
        val clean = sanitizeForSpeech(rawText)
        if (clean.isBlank()) return
        val instance = tts ?: return
        if (!isReady) {
            pendingSpeech = clean
            return
        }
        val mode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val utteranceId = "aegis_${UUID.randomUUID()}"
        runCatching {
            instance.setSpeechRate(speechRate)
            instance.setPitch(pitch)
            if (flush) synchronized(activeUtterances) { activeUtterances.clear() }
            val result = instance.speak(clean, mode, null, utteranceId)
            if (result == TextToSpeech.SUCCESS) {
                _isSpeaking.value = true
                startAmplitudePulse()
            } else if (synchronized(activeUtterances) { activeUtterances.isEmpty() }) {
                // speak() rechazado: no dejar isSpeaking/pulso encendidos sin voz.
                stopAmplitudePulse()
                _isSpeaking.value = false
            }
        }
    }

    /**
     * Barge-in instantáneo: corta la reproducción de inmediato sin latencia
     * cuando el usuario toca el orbe o activa el micrófono.
     */
    fun bargeInStop() {
        pendingSpeech = null
        synchronized(activeUtterances) { activeUtterances.clear() }
        stopAmplitudePulse()
        _isSpeaking.value = false
        runCatching { tts?.stop() }
    }

    fun release() {
        bargeInStop()
        runCatching { tts?.shutdown() }
        tts = null
        isReady = false
        scope.cancel()
    }

    private fun startAmplitudePulse() {
        pulseJob?.cancel()
        pulseJob = scope.launch {
            var tick = 0f
            while (_isSpeaking.value) {
                val wave = 0.42f + (sin(tick * 2.1f) * 0.25f) + (sin(tick * 4.7f) * 0.18f)
                _speechAmplitude.value = wave.coerceIn(0.18f, 0.95f)
                tick += 0.35f
                delay(100L)
            }
            _speechAmplitude.value = 0f
        }
    }

    private fun stopAmplitudePulse() {
        pulseJob?.cancel()
        pulseJob = null
        _speechAmplitude.value = 0f
    }

    companion object {
        // NaN/Infinity en coerceIn se propagan y TTS los rechaza en silencio.
        private fun sanitizeRate(rate: Float): Float =
            if (rate.isFinite()) rate.coerceIn(0.6f, 1.8f) else 1.0f

        private fun sanitizePitch(pitch: Float): Float =
            if (pitch.isFinite()) pitch.coerceIn(0.6f, 1.6f) else 1.0f

        fun sanitizeForSpeech(text: String): String {
            return text
                .replace(Regex("\\[([^\\]]+)\\]\\([^)]*\\)"), "$1")
                .replace(Regex("(?m)^#{1,6}\\s+"), "")
                .replace("**", "")
                .replace("__", "")
                .replace("`", "")
                .replace(Regex("https?://\\S+"), "enlace web")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(1200)
        }
    }
}
