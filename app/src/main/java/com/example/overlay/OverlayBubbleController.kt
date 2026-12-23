package com.example.overlay

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.InputFilter
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.data.model.QueryEngineMode
import com.example.data.repository.AegisRepository
import com.example.domain.voice.VoiceSilenceMonitor
import com.example.widget.AegisWidgetProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

/**
 * Manages the interactive Gemini-style floating HUD bubble over other apps.
 * - Collapsed: draggable turquoise orb with FLAG_NOT_FOCUSABLE so touches pass through underneath.
 * - Expanded: dark/turquoise mini-panel with FLAG_NOT_FOCUSABLE removed so EditText opens the soft keyboard.
 */
class OverlayBubbleController(
    private val context: Context,
    private val onCloseRequested: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val repo by lazy { AegisRepository(context.applicationContext) }
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private fun ensureScope(): CoroutineScope {
        if (!scope.isActive) {
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        }
        return scope
    }

    private var collapsedView: View? = null
    private var expandedView: View? = null
    private var responseTextView: TextView? = null
    private var modeLabelView: TextView? = null
    private var inputEditText: EditText? = null
    private var isExpanded = false
    private var isBusy = false
    private var isListening = false
    private var speechRecognizer: SpeechRecognizer? = null
    private var silenceWatchJob: Job? = null
    private var lastPartialTranscript: String = ""
    private val silenceMonitor = VoiceSilenceMonitor(silenceDurationMs = 1_500L)

    private var collapsedParams: WindowManager.LayoutParams? = null
    private var expandedParams: WindowManager.LayoutParams? = null

    private fun overlayType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    /** @return true si la burbuja quedó visible (o ya lo estaba). */
    fun show(): Boolean {
        if (collapsedView != null || expandedView != null) return true
        ensureScope()
        return showCollapsed()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showCollapsed(): Boolean {
        stopBubbleVoice()
        removeViewSafe(expandedView)
        expandedView = null
        isExpanded = false

        val orbSize = dp(58)
        val container = FrameLayout(context).apply {
            contentDescription = "Abrir panel flotante Aegis Core"
            isClickable = true
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#E6061014"))
                setStroke(dp(2), Color.parseColor("#00F5D4"))
            }
            elevation = dp(10).toFloat()
        }

        val innerRing = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#2900F5D4"))
                setStroke(dp(1), Color.parseColor("#9900D4C8"))
            }
        }
        container.addView(
            innerRing,
            FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER)
        )

        val glyph = TextView(context).apply {
            text = "A"
            setTextColor(Color.parseColor("#00F5D4"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            contentDescription = "Abrir panel flotante Aegis Core"
        }
        container.addView(
            glyph,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )

        val params = collapsedParams ?: WindowManager.LayoutParams(
            orbSize,
            orbSize,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(180)
        }
        collapsedParams = params

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false
        val touchSlop = dp(8)

        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        moved = true
                    }
                    val metrics = context.resources.displayMetrics
                    params.x = (initialX + dx).coerceIn(-orbSize / 2, metrics.widthPixels - orbSize / 2)
                    params.y = (initialY + dy).coerceIn(0, (metrics.heightPixels - orbSize).coerceAtLeast(0))
                    updateViewSafe(container, params)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!moved && event.action == MotionEvent.ACTION_UP) {
                        container.performClick()
                        expand()
                    } else {
                        val metrics = context.resources.displayMetrics
                        params.x = if (params.x + orbSize / 2 < metrics.widthPixels / 2) {
                            dp(8)
                        } else {
                            (metrics.widthPixels - orbSize - dp(8)).coerceAtLeast(dp(8))
                        }
                        params.y = params.y.coerceIn(dp(48), (metrics.heightPixels - orbSize - dp(80)).coerceAtLeast(dp(48)))
                        updateViewSafe(container, params)
                    }
                    true
                }
                else -> false
            }
        }

        collapsedView = container
        if (!addViewSafe(container, params)) {
            // Permiso de overlay revocado: no dejar una vista fantasma ni el
            // servicio creyendo que la burbuja sigue visible.
            collapsedView = null
            onCloseRequested()
            return false
        }
        return true
    }

    private fun expand() {
        if (isExpanded) return
        removeViewSafe(collapsedView)
        collapsedView = null
        isExpanded = true

        val metrics = context.resources.displayMetrics
        val panelWidth = (metrics.widthPixels - dp(24)).coerceIn(dp(200), dp(360))

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#F2071116"))
                setStroke(dp(1), Color.parseColor("#B300F5D4"))
            }
            elevation = dp(16).toFloat()
        }

        // Header
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val title = TextView(context).apply {
            text = "AEGIS CORE"
            setTextColor(Color.parseColor("#E6F7F5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val modeTv = TextView(context).apply {
            text = currentModeLabel()
            setTextColor(Color.parseColor("#00F5D4"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        }
        modeLabelView = modeTv
        titleCol.addView(title)
        titleCol.addView(modeTv)
        header.addView(titleCol)

        header.addView(makeHeaderButton("—", "Minimizar burbuja") {
            hideKeyboard()
            showCollapsed()
        })
        header.addView(makeHeaderButton("×", "Cerrar burbuja") {
            hideKeyboard()
            onCloseRequested()
        })
        root.addView(header)

        // Compact scrollable answer box
        val answerScroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(120)
            ).apply {
                topMargin = dp(8)
                bottomMargin = dp(8)
            }
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#0D1C22"))
                setStroke(dp(1), Color.parseColor("#3300F5D4"))
            }
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        val answerTv = TextView(context).apply {
            text = "Escribe una orden rápida o toca un chip. Se sincroniza con tu historial de Aegis Core."
            setTextColor(Color.parseColor("#C7DBD8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        }
        responseTextView = answerTv
        answerScroll.addView(answerTv)
        root.addView(answerScroll)

        // Quick chips row: Offline | Live | Evolucionar | Abrir App
        val chipsScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        val chipsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        chipsRow.addView(makeQuickChip("Sin conexión") {
            runCatching {
                repo.prefs.setQueryEngineMode(QueryEngineMode.OFFLINE)
                AegisWidgetProvider.refreshAll(context)
                modeLabelView?.text = currentModeLabel()
                responseTextView?.text = "Motor cambiado a modo sin conexión."
            }.onFailure {
                responseTextView?.text = "No pude cambiar el modo ahora mismo."
            }
        })
        chipsRow.addView(makeQuickChip("En vivo") {
            openMainActivity(widgetAction = MainActivity.WIDGET_ACTION_LIVE)
        })
        chipsRow.addView(makeQuickChip("Evolucionar") {
            submitPrompt("evoluciona")
        })
        chipsRow.addView(makeQuickChip("Abrir App") {
            openMainActivity(widgetAction = MainActivity.WIDGET_ACTION_ASK)
        })
        chipsScroll.addView(chipsRow)
        root.addView(chipsScroll)

        // Input row: EditText + Mic + Send
        val inputRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val editText = EditText(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
            hint = "Pregunta o ejecuta una orden..."
            setHintTextColor(Color.parseColor("#6E8B8A"))
            setTextColor(Color.parseColor("#E6F7F5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_SEND
            maxLines = 2
            filters = arrayOf(InputFilter.LengthFilter(4_000))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor("#11232B"))
                setStroke(dp(1), Color.parseColor("#6600F5D4"))
            }
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    val q = text.toString().trim()
                    if (q.isNotEmpty()) {
                        setText("")
                        submitPrompt(q)
                    }
                    true
                } else {
                    false
                }
            }
        }
        inputEditText = editText
        inputRow.addView(editText)

        // Mic button uses inline SpeechRecognizer + 1.5s VAD auto-send if available & permitted
        val micBtn = makeActionPill("🎙", primary = false, desc = "Dictar por voz") {
            toggleBubbleVoice()
        }
        inputRow.addView(micBtn)

        val sendBtn = makeActionPill("➤", primary = true, desc = "Enviar consulta") {
            val q = editText.text.toString().trim()
            if (q.isNotEmpty()) {
                editText.setText("")
                submitPrompt(q)
            }
        }
        inputRow.addView(sendBtn)
        root.addView(inputRow)

        // IMPORTANT: FLAG_NOT_FOCUSABLE is REMOVED while expanded so EditText can focus and open the soft keyboard!
        val params = WindowManager.LayoutParams(
            panelWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(76)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
        }
        root.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_OUTSIDE) {
                hideKeyboard()
                showCollapsed()
                true
            } else {
                false
            }
        }
        expandedParams = params
        expandedView = root
        if (!addViewSafe(root, params)) {
            expandedView = null
            isExpanded = false
            onCloseRequested()
            return
        }

        editText.requestFocus()
        editText.postDelayed({
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(editText, InputMethodManager.SHOW_IMPLICIT)
        }, 120L)
    }

    private fun submitPrompt(rawText: String) {
        if (isBusy) return
        isBusy = true
        responseTextView?.text = "Procesando…"
        ensureScope().launch {
            try {
                val (reply, openLive) = repo.sendAgentPrompt(
                    rawText = rawText,
                    onModeMayHaveChanged = {
                        modeLabelView?.post { modeLabelView?.text = currentModeLabel() }
                        AegisWidgetProvider.refreshAll(context)
                    }
                )
                val clean = reply.replace("**", "").trim()
                responseTextView?.text = clean.ifBlank { "Listo." }
                modeLabelView?.text = currentModeLabel()
                if (openLive) {
                    openMainActivity(widgetAction = MainActivity.WIDGET_ACTION_LIVE)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                responseTextView?.text = "No pude completar eso. Inténtalo otra vez."
            } finally {
                isBusy = false
            }
        }
    }

    private fun currentModeLabel(): String = runCatching {
        val mode = repo.currentExecutionMode()
        val engine = repo.prefs.queryEngineMode.value
        "${mode.badgeLabel} · ${engine.label}"
    }.getOrDefault("Aegis Core")

    private fun toggleBubbleVoice() {
        val hasMicPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val recognizerAvailable = runCatching {
            SpeechRecognizer.isRecognitionAvailable(context)
        }.getOrDefault(false)

        if (!hasMicPerm || !recognizerAvailable) {
            openMainActivity(widgetAction = MainActivity.WIDGET_ACTION_VOICE)
            return
        }

        if (isListening) {
            stopBubbleVoice()
            return
        }

        try {
            val sr = speechRecognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also {
                speechRecognizer = it
            }
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListening = true
                    silenceMonitor.reset()
                    responseTextView?.text = "Escuchando… (auto-envío tras 1.5s de silencio)"
                }
                override fun onBeginningOfSpeech() {
                    isListening = true
                }
                override fun onRmsChanged(rmsdB: Float) {
                    silenceMonitor.onRmsDb(rmsdB)
                }
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    val pending = lastPartialTranscript.trim()
                    stopBubbleVoice()
                    if (pending.isNotEmpty() &&
                        (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                    ) {
                        inputEditText?.setText("")
                        submitPrompt(pending)
                    } else {
                        responseTextView?.text = when (error) {
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                                "Sin permiso de micrófono. Actívalo en Ajustes para dictar."
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                "El reconocimiento de voz necesita conexión y ahora no hay. Escribe tu orden."
                            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                                "No te escuché bien. Toca el micrófono e inténtalo otra vez."
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                                "El micrófono está ocupado. Espera un momento e inténtalo otra vez."
                            else -> "Voz cancelada. Toca el micrófono para reintentar."
                        }
                    }
                }
                override fun onResults(results: Bundle?) {
                    val finalStr = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                        .ifBlank { lastPartialTranscript.trim() }
                    stopBubbleVoice()
                    if (finalStr.isNotEmpty()) {
                        inputEditText?.setText("")
                        submitPrompt(finalStr)
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (partial.isNotEmpty()) {
                        lastPartialTranscript = partial
                        inputEditText?.setText(partial)
                        silenceMonitor.onSpeechTextReceived()
                    }
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            lastPartialTranscript = ""
            silenceMonitor.reset()
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale("es", "ES").toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            }
            sr.startListening(intent)
            isListening = true
            silenceWatchJob?.cancel()
            silenceWatchJob = ensureScope().launch {
                while (isListening) {
                    delay(180L)
                    if (silenceMonitor.shouldAutoSubmit()) {
                        val pending = lastPartialTranscript.trim()
                        stopBubbleVoice()
                        if (pending.isNotEmpty()) {
                            inputEditText?.setText("")
                            submitPrompt(pending)
                        }
                    }
                }
            }
        } catch (_: Exception) {
            stopBubbleVoice()
            openMainActivity(widgetAction = MainActivity.WIDGET_ACTION_VOICE)
        }
    }

    private fun stopBubbleVoice() {
        isListening = false
        silenceWatchJob?.cancel()
        silenceWatchJob = null
        // NO borrar lastPartialTranscript aquí: stopListening() entrega el
        // resultado de forma asíncrona y onResults/onError lo usan de
        // respaldo. Se limpia al empezar cada escucha.
        runCatching { speechRecognizer?.stopListening() }
    }

    private fun openMainActivity(widgetAction: String) {
        stopBubbleVoice()
        hideKeyboard()
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(MainActivity.EXTRA_WIDGET_ACTION, widgetAction)
        }
        val opened = runCatching { context.startActivity(intent) }.isSuccess
        if (opened) {
            showCollapsed()
        } else {
            // Arranque en segundo plano denegado: no minimizar en silencio
            // fingiendo que la app se abrió.
            responseTextView?.text = "No pude abrir la app desde la burbuja. Ábrela desde el icono de Aegis Core."
        }
    }

    private fun hideKeyboard() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        inputEditText?.windowToken?.let { token ->
            imm?.hideSoftInputFromWindow(token, 0)
        }
    }

    private fun makeHeaderButton(symbol: String, desc: String, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = symbol
            contentDescription = desc
            setTextColor(Color.parseColor("#00F5D4"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply {
                marginStart = dp(4)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#1A00F5D4"))
            }
            setOnClickListener { onClick() }
        }
    }

    private fun makeQuickChip(label: String, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = label
            setTextColor(Color.parseColor("#00F5D4"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(6) }
            background = GradientDrawable().apply {
                cornerRadius = dp(50).toFloat()
                setColor(Color.parseColor("#1A00F5D4"))
                setStroke(dp(1), Color.parseColor("#6600F5D4"))
            }
            setOnClickListener { onClick() }
        }
    }

    private fun makeActionPill(label: String, primary: Boolean, desc: String, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = label
            contentDescription = desc
            setTextColor(if (primary) Color.parseColor("#03090C") else Color.parseColor("#00F5D4"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply {
                marginStart = dp(4)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (primary) Color.parseColor("#00F5D4") else Color.parseColor("#172C34"))
                if (!primary) setStroke(dp(1), Color.parseColor("#5500F5D4"))
            }
            setOnClickListener { onClick() }
        }
    }

    private fun addViewSafe(view: View, params: WindowManager.LayoutParams): Boolean {
        return try {
            windowManager.addView(view, params)
            true
        } catch (_: Exception) {
            // Permission revoked or invalid window token
            false
        }
    }

    private fun updateViewSafe(view: View, params: WindowManager.LayoutParams) {
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: Exception) {
            // Ignored if detached
        }
    }

    private fun removeViewSafe(view: View?) {
        if (view == null) return
        try {
            windowManager.removeView(view)
        } catch (_: Exception) {
            // Already removed
        }
    }

    fun dismiss() {
        stopBubbleVoice()
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
        hideKeyboard()
        removeViewSafe(collapsedView)
        removeViewSafe(expandedView)
        collapsedView = null
        expandedView = null
        responseTextView = null
        modeLabelView = null
        inputEditText = null
        isExpanded = false
        scope.cancel()
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()
    }
}
