package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AppTab
import com.example.data.model.AttachedFileSummary
import com.example.data.model.ChatInlineAction
import com.example.data.model.ChatMessageUi
import com.example.data.model.ExecutionMode
import com.example.data.model.InlineActionType
import com.example.data.model.LearnedCardSummary
import com.example.data.model.MacroDefinitionUi
import com.example.data.model.MessageSender
import com.example.data.model.QueryEngineMode
import com.example.data.model.ResourceProfile
import com.example.data.local.AegisDatabase
import com.example.data.local.KnowledgeArticleEntity
import com.example.data.local.PreferencesManager
import com.example.domain.ai.CircuitState
import com.example.domain.knowledge.CompressionUtil
import com.example.domain.ocr.OcrExtractionResult
import com.example.domain.ocr.OcrIngestionEngine
import com.example.domain.perf.ThermalGuard
import com.example.domain.vector.HudTelemetryTracker
import com.example.domain.voice.AegisVoiceSynthesizer
import com.example.domain.voice.VoiceSilenceMonitor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.ui.components.AegisOrbView
import com.example.ui.components.AgentState
import com.example.ui.components.CapabilitiesHudCard
import com.example.ui.components.DeltaSyncBanner
import com.example.ui.components.ExecutionPlanCard
import com.example.ui.components.HarvestProgressHudCard
import com.example.ui.components.HitlApprovalCard
import com.example.ui.components.HudTelemetryBar
import com.example.ui.components.LocalUtilityHudCard
import com.example.ui.components.MacrosModalBottomSheet
import com.example.service.FloatingBubbleService
import com.example.ui.components.OrbState
import com.example.ui.components.PermissionEscalationCard
import com.example.ui.components.PhoneActionConfirmationCard
import com.example.ui.components.RagCitationTelemetryBar
import com.example.ui.components.StatusPill
import com.example.ui.components.EvolutionSearchConfirmationCard
import com.example.ui.components.ToolProposalPreviewCard
import com.example.ui.components.hudCornerBrackets
import com.example.ui.components.parseBoldMarkdown
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.DriveBlue
import com.example.ui.theme.GraphiteElevated
import com.example.ui.theme.GuardAmber
import com.example.ui.theme.NeuralEmerald
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.StructuralBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThreatCrimson
import com.example.ui.theme.VoidBlack
import java.util.Locale

private data class QuickChipItem(
    val label: String,
    val isAccent: Boolean = false,
    val onClick: () -> Unit
)

@Composable
fun AgentScreen(
    messages: List<ChatMessageUi>,
    isBusy: Boolean,
    orbState: OrbState,
    executionMode: ExecutionMode,
    queryEngineMode: QueryEngineMode = QueryEngineMode.AUTO,
    activeProfile: ResourceProfile = ResourceProfile.BALANCED,
    maxHistoryMessages: Int = 15,
    onSelectQueryEngineMode: (QueryEngineMode) -> Unit = {},
    isCameraHudActive: Boolean,
    isScreenHudActive: Boolean,
    pendingSyncCount: Int,
    isDeltaSyncing: Boolean,
    deltaBannerDismissed: Boolean,
    macros: List<MacroDefinitionUi>,
    onProcessDeltaSync: () -> Unit,
    onDismissDeltaBanner: () -> Unit,
    onExecuteMacro: (MacroDefinitionUi) -> Unit,
    onSaveMacro: (MacroDefinitionUi) -> Unit,
    onDeleteMacro: (String) -> Unit,
    onActivateAirGapTotal: () -> Unit,
    onStopSensors: () -> Unit,
    onOpenLiveMode: () -> Unit,
    onToggleOnline: (Boolean) -> Unit,
    onAttachFile: (Uri) -> Unit,
    onSendMessage: (String) -> Unit,
    onResolveHitl: (ChatMessageUi, Boolean) -> Unit,
    onResolvePermissionChange: (ChatMessageUi, Boolean) -> Unit,
    onResolveToolProposal: (ChatMessageUi, Boolean) -> Unit,
    onResolveEvolutionSearch: (ChatMessageUi, Boolean) -> Unit = { _, _ -> },
    onResolvePhoneAction: (ChatMessageUi, Boolean) -> Unit = { _, _ -> },
    onInlineAction: (ChatInlineAction, AttachedFileSummary?) -> Unit,
    onNavigateTab: (AppTab) -> Unit,
    onNotify: (String) -> Unit,
    evolutionLevel: Int = 1,
    isBubbleActive: Boolean = false,
    onMessageFeedback: (ChatMessageUi, Int) -> Unit = { _, _ -> },
    sharedImageUri: Pair<Long, Uri>? = null,
    onConsumeSharedImage: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val telemetry by HudTelemetryTracker.state.collectAsStateWithLifecycle()
    val showTelemetryBar by HudTelemetryTracker.showTelemetryBar.collectAsStateWithLifecycle()
    val localPrefs = remember(context) { PreferencesManager(context) }
    val ttsEnabled by localPrefs.ttsEnabled.collectAsStateWithLifecycle()
    val ttsRate by localPrefs.ttsSpeechRate.collectAsStateWithLifecycle()
    val ttsPitch by localPrefs.ttsPitch.collectAsStateWithLifecycle()
    val thermalStatus = remember(context, isBusy) { ThermalGuard.evaluate(context) }

    val ocrEngine = remember(context) { OcrIngestionEngine(context) }
    DisposableEffect(ocrEngine) {
        onDispose { ocrEngine.close() }
    }
    var pendingOcrResult by remember { mutableStateOf<OcrExtractionResult?>(null) }
    var isOcrProcessing by remember { mutableStateOf(false) }

    val voiceSynth = remember(context) {
        AegisVoiceSynthesizer(
            context = context,
            initialRate = ttsRate,
            initialPitch = ttsPitch
        )
    }
    val isTtsSpeaking by voiceSynth.isSpeaking.collectAsStateWithLifecycle()
    val ttsAmplitude by voiceSynth.speechAmplitude.collectAsStateWithLifecycle()
    LaunchedEffect(ttsRate, ttsPitch) {
        voiceSynth.updateVoiceProfile(ttsRate, ttsPitch)
    }
    DisposableEffect(voiceSynth) {
        onDispose { voiceSynth.release() }
    }

    val runOfflineOcr: (Uri) -> Unit = { uri ->
        isOcrProcessing = true
        onNotify("Leyendo el texto de la imagen en tu teléfono…")
        scope.launch {
            val res = ocrEngine.extractTextFromImage(
                uri = uri,
                strictShield = localPrefs.strictPromptShield.value
            )
            isOcrProcessing = false
            res.onSuccess { extraction ->
                if (extraction.injectionBlocked) {
                    onNotify("No leí esa imagen: el filtro de seguridad la bloqueó.")
                } else {
                    pendingOcrResult = extraction
                }
            }.onFailure {
                onNotify("No pude leer texto en esa imagen. Prueba con una foto más nítida.")
            }
        }
    }

    LaunchedEffect(sharedImageUri) {
        val pair = sharedImageUri ?: return@LaunchedEffect
        onConsumeSharedImage()
        runOfflineOcr(pair.second)
    }

    LaunchedEffect(Unit) {
        HudTelemetryTracker.setShowTelemetryBar(localPrefs.showTelemetryBar.value)
    }

    // Subtle haptic pulse when semantic cache delivers an instant hit
    LaunchedEffect(telemetry.lastCacheHitTimestampMs) {
        if (telemetry.lastCacheHitTimestampMs > 0L) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    var inputText by rememberSaveable { mutableStateOf("") }
    var showOrbMenu by remember { mutableStateOf(false) }
    var showMacrosSheet by remember { mutableStateOf(false) }
    var showOverlayPermDialog by remember { mutableStateOf(false) }
    var isVoiceListening by remember { mutableStateOf(false) }
    var liveMicLevel by remember { mutableFloatStateOf(0f) }
    var liveVoiceTranscript by remember { mutableStateOf("") }
    val silenceMonitor = remember { VoiceSilenceMonitor(silenceDurationMs = 1_500L) }
    val toggleBubbleMode = {
        if (executionMode == ExecutionMode.AIR_GAPPED && !isBubbleActive) {
            onNotify("Desactiva el modo aislado en Seguridad para activar la burbuja.")
        } else if (isBubbleActive) {
            FloatingBubbleService.stop(context)
            onNotify("Burbuja flotante cerrada.")
        } else if (!Settings.canDrawOverlays(context)) {
            showOverlayPermDialog = true
        } else {
            val ok = FloatingBubbleService.start(context)
            onNotify(if (ok) "Burbuja flotante activada." else "No se pudo iniciar la burbuja flotante.")
        }
    }
    val listState = rememberLazyListState()
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val displayedMessages = remember(messages, maxHistoryMessages) {
        messages.takeLast(maxHistoryMessages.coerceAtLeast(1))
    }
    val hiddenHistoryCount = (messages.size - displayedMessages.size).coerceAtLeast(0)

    // Zero-permission Android SAF file picker (images route to offline ML Kit OCR; docs go to offline extractor)
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            if (ocrEngine.isImageUri(uri)) {
                runOfflineOcr(uri)
            } else {
                onAttachFile(uri)
            }
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            inputText = ""
            onSendMessage(spoken)
        }
    }

    val launchLegacyVoice = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale("es", "ES").toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Habla con Aegis Core...")
        }
        try {
            speechLauncher.launch(intent)
        } catch (_: Exception) {
            onNotify("Dictado por voz no disponible en este emulador/dispositivo; usa el teclado.")
        }
    }

    val speechRecognizer = remember(context) {
        if (runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)) {
            runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
        } else null
    }

    DisposableEffect(speechRecognizer) {
        if (speechRecognizer != null) {
            speechRecognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isVoiceListening = true
                    silenceMonitor.reset()
                }
                override fun onBeginningOfSpeech() {
                    isVoiceListening = true
                }
                override fun onRmsChanged(rmsdB: Float) {
                    val level = silenceMonitor.onRmsDb(rmsdB)
                    liveMicLevel = level
                }
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    liveMicLevel = 0f
                }
                override fun onError(error: Int) {
                    isVoiceListening = false
                    liveMicLevel = 0f
                    if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        val pending = liveVoiceTranscript.trim()
                        if (pending.isNotEmpty()) {
                            liveVoiceTranscript = ""
                            inputText = ""
                            onSendMessage(pending)
                        }
                    } else {
                        onNotify("Voz cancelada o no disponible; puedes usar el teclado.")
                    }
                }
                override fun onResults(results: Bundle?) {
                    isVoiceListening = false
                    liveMicLevel = 0f
                    val text = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                        .ifBlank { liveVoiceTranscript.trim() }
                    liveVoiceTranscript = ""
                    if (text.isNotEmpty()) {
                        inputText = ""
                        onSendMessage(text)
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (partial.isNotEmpty()) {
                        liveVoiceTranscript = partial
                        inputText = partial
                        silenceMonitor.onSpeechTextReceived()
                    }
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
        onDispose {
            runCatching { speechRecognizer?.cancel() }
            runCatching { speechRecognizer?.destroy() }
        }
    }

    // Auto-submit timer when ~1.5s of silence passes after detected speech (VAD)
    LaunchedEffect(isVoiceListening) {
        while (isVoiceListening) {
            kotlinx.coroutines.delay(180L)
            if (silenceMonitor.shouldAutoSubmit()) {
                runCatching { speechRecognizer?.stopListening() }
                val pending = liveVoiceTranscript.trim()
                isVoiceListening = false
                liveMicLevel = 0f
                if (pending.isNotEmpty()) {
                    liveVoiceTranscript = ""
                    inputText = ""
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSendMessage(pending)
                }
            }
        }
    }

    val launchVoice = {
        if (speechRecognizer != null) {
            if (isVoiceListening) {
                runCatching { speechRecognizer.stopListening() }
                isVoiceListening = false
                liveMicLevel = 0f
            } else {
                liveVoiceTranscript = ""
                silenceMonitor.reset()
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale("es", "ES").toLanguageTag())
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
                }
                val started = runCatching {
                    speechRecognizer.startListening(intent)
                    isVoiceListening = true
                    true
                }.getOrDefault(false)
                if (!started) launchLegacyVoice()
            }
        } else {
            launchLegacyVoice()
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchVoice()
        else onNotify("Permiso de micrófono denegado. Puedes escribir tu orden directamente.")
    }

    val reactiveAgentState = when {
        isVoiceListening || orbState == OrbState.LISTENING -> AgentState.LISTENING
        isTtsSpeaking -> AgentState.SPEAKING
        isBusy && executionMode == ExecutionMode.ONLINE_GEMINI && telemetry.circuitState != CircuitState.OPEN -> AgentState.THINKING_CLOUD
        isBusy -> AgentState.THINKING_LOCAL
        telemetry.circuitState == CircuitState.OPEN -> AgentState.ERROR_DEGRADED
        else -> AgentState.IDLE
    }
    val orbLevel = if (isTtsSpeaking) ttsAmplitude else liveMicLevel

    LaunchedEffect(displayedMessages.size, hiddenHistoryCount, imeBottomPx) {
        if (displayedMessages.isNotEmpty()) {
            // Esperar un frame para que layoutInfo ya incluya el mensaje nuevo;
            // sin esto totalItemsCount puede venir atrasado y acotar de menos.
            withFrameNanos { }
            val totalItems = listState.layoutInfo.totalItemsCount
            if (totalItems > 0) {
                val offset = if (hiddenHistoryCount > 0) 1 else 0
                val targetIndex = (displayedMessages.size - 1 + offset)
                    .coerceIn(0, totalItems - 1)
                runCatching { listState.animateScrollToItem(targetIndex) }
                    .onFailure { if (it is CancellationException) throw it }
            }
        }
    }

    val targetAccent = when (executionMode) {
        ExecutionMode.AIR_GAPPED -> GuardAmber
        ExecutionMode.ONLINE_GEMINI -> AegisCyan
        ExecutionMode.ONLINE_NO_NETWORK -> DriveBlue
        ExecutionMode.OFFLINE_LOCAL -> NeuralEmerald
    }
    val modeColor by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = tween(durationMillis = 320),
        label = "mode_accent"
    )
    val modeIcon = when (executionMode) {
        ExecutionMode.AIR_GAPPED -> Icons.Rounded.AirplanemodeActive
        ExecutionMode.ONLINE_GEMINI -> Icons.Rounded.CloudQueue
        ExecutionMode.ONLINE_NO_NETWORK -> Icons.Rounded.CloudOff
        ExecutionMode.OFFLINE_LOCAL -> Icons.Rounded.Shield
    }

    val quickChips = remember(executionMode) {
        when (executionMode) {
            ExecutionMode.OFFLINE_LOCAL -> listOf(
                QuickChipItem("Macros", isAccent = true) { showMacrosSheet = true },
                QuickChipItem("Modo Live", isAccent = true) { onOpenLiveMode() },
                QuickChipItem("¿Qué puedes hacer?") { onSendMessage("¿Qué puedes hacer?") },
                QuickChipItem("Mis notas") { onSendMessage("Mis notas") },
                QuickChipItem("Recuerdos") { onSendMessage("¿Qué recuerdas de mí?") },
                QuickChipItem("Usar Gemini") { onToggleOnline(true) },
                QuickChipItem("Adjuntar archivo") {
                    filePickerLauncher.launch(arrayOf("*/*"))
                },
                QuickChipItem("Buscar en Cerebro") { onNavigateTab(AppTab.KNOWLEDGE) }
            )
            ExecutionMode.ONLINE_GEMINI -> listOf(
                QuickChipItem("Macros", isAccent = true) { showMacrosSheet = true },
                QuickChipItem("Modo Live", isAccent = true) { onOpenLiveMode() },
                QuickChipItem("¿Qué puedes hacer?") { onSendMessage("¿Qué puedes hacer?") },
                QuickChipItem("Mis notas") { onSendMessage("Mis notas") },
                QuickChipItem("Recuerdos") { onSendMessage("¿Qué recuerdas de mí?") },
                QuickChipItem("Aprender tema") { inputText = "Aprende sobre " },
                QuickChipItem("Solo en el teléfono") { onToggleOnline(false) },
                QuickChipItem("Conectores") { onNavigateTab(AppTab.CONNECTORS) },
                QuickChipItem("Adjuntar archivo") {
                    filePickerLauncher.launch(arrayOf("*/*"))
                }
            )
            ExecutionMode.ONLINE_NO_NETWORK -> listOf(
                QuickChipItem("Macros", isAccent = true) { showMacrosSheet = true },
                QuickChipItem("Modo Live", isAccent = true) { onOpenLiveMode() },
                QuickChipItem("¿Qué puedes hacer?") { onSendMessage("¿Qué puedes hacer?") },
                QuickChipItem("Mis notas") { onSendMessage("Mis notas") },
                QuickChipItem("Solo en el teléfono") { onToggleOnline(false) },
                QuickChipItem("Buscar en Cerebro") { onNavigateTab(AppTab.KNOWLEDGE) }
            )
            ExecutionMode.AIR_GAPPED -> listOf(
                QuickChipItem("Macros", isAccent = true) { showMacrosSheet = true },
                QuickChipItem("Modo Live", isAccent = true) { onOpenLiveMode() },
                QuickChipItem("¿Qué puedes hacer?") { onSendMessage("¿Qué puedes hacer?") },
                QuickChipItem("Mis notas") { onSendMessage("Mis notas") },
                QuickChipItem("Abrir Seguridad") { onNavigateTab(AppTab.SECURITY) },
                QuickChipItem("Buscar en Cerebro") { onNavigateTab(AppTab.KNOWLEDGE) }
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        DeepTeal.copy(alpha = 0.20f),
                        VoidBlack,
                        VoidBlack
                    ),
                    endY = 460f
                )
            )
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // J.A.R.V.I.S. Turquesa HUD Header with live Orb + Mode toggle + Live button
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = ObsidianSurface.copy(alpha = 0.88f),
                border = BorderStroke(0.8.dp, modeColor.copy(alpha = 0.30f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable(role = Role.Button) {
                                        if (isTtsSpeaking) {
                                            voiceSynth.bargeInStop()
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        showOrbMenu = true
                                    }
                                    .semantics(mergeDescendants = true) {
                                        contentDescription = "Abrir menú rápido de Aegis"
                                    }
                                    .testTag("orb_quick_menu_trigger"),
                                contentAlignment = Alignment.Center
                            ) {
                                AegisOrbView(
                                    state = reactiveAgentState,
                                    micLevel = orbLevel,
                                    size = 42.dp,
                                    animationsEnabled = activeProfile != ResourceProfile.ECO && !thermalStatus.shouldReduceAnimations,
                                    evolutionLevel = evolutionLevel,
                                    modifier = Modifier.testTag("aegis_reactive_orb")
                                )
                            }
                            DropdownMenu(
                                expanded = showOrbMenu,
                                onDismissRequest = { showOrbMenu = false },
                                containerColor = ObsidianSurface
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            "AISLAMIENTO TOTAL (pánico)",
                                            color = ThreatCrimson,
                                            fontWeight = FontWeight.Bold
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.AirplanemodeActive, contentDescription = null, tint = ThreatCrimson)
                                    },
                                    onClick = {
                                        showOrbMenu = false
                                        onActivateAirGapTotal()
                                    },
                                    modifier = Modifier.testTag("orb_menu_air_gap_total")
                                )
                                HorizontalDivider(color = StructuralBorder)
                                DropdownMenuItem(
                                    text = { Text("Macros Rápidas", color = TextPrimary) },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Bolt, contentDescription = null, tint = AegisCyan)
                                    },
                                    onClick = {
                                        showOrbMenu = false
                                        showMacrosSheet = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Abrir Modo Live", color = TextPrimary) },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = NeuralEmerald)
                                    },
                                    onClick = {
                                        showOrbMenu = false
                                        onOpenLiveMode()
                                    }
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (isBubbleActive) "Cerrar Burbuja" else "Modo Burbuja",
                                            color = TextPrimary
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.BubbleChart, contentDescription = null, tint = AegisCyan)
                                    },
                                    onClick = {
                                        showOrbMenu = false
                                        toggleBubbleMode()
                                    },
                                    modifier = Modifier.testTag("orb_menu_bubble_mode")
                                )
                                DropdownMenuItem(
                                    text = { Text("Ver Seguridad", color = TextPrimary) },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Security, contentDescription = null, tint = TextSecondary)
                                    },
                                    onClick = {
                                        showOrbMenu = false
                                        onNavigateTab(AppTab.SECURITY)
                                    }
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "AEGIS CORE",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Text(
                                text = if (executionMode == ExecutionMode.AIR_GAPPED) {
                                    "Aislado · ${activeProfile.shortTag}"
                                } else {
                                    "${queryEngineMode.headerSubtitle} · ${activeProfile.shortTag}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Floating Bubble Overlay Trigger (Modo Burbuja)
                        IconButton(
                            onClick = toggleBubbleMode,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (isBubbleActive) AegisCyan.copy(alpha = 0.28f)
                                    else AegisCyan.copy(alpha = 0.12f)
                                )
                                .testTag("toggle_bubble_mode_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BubbleChart,
                                contentDescription = if (isBubbleActive) "Cerrar Modo Burbuja" else "Activar Modo Burbuja",
                                tint = if (isBubbleActive) NeuralEmerald else AegisCyan,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // Dedicated Live Mode HUD Trigger
                        IconButton(
                            onClick = onOpenLiveMode,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(AegisCyan.copy(alpha = 0.14f))
                                .testTag("open_live_mode_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = "Abrir Modo Live",
                                tint = AegisCyan,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable(role = Role.Button) {
                                    when (executionMode) {
                                        ExecutionMode.AIR_GAPPED -> {
                                            onNotify("Modo aislado activo. Desactívalo en Seguridad para cambiar.")
                                            onNavigateTab(AppTab.SECURITY)
                                        }
                                        ExecutionMode.ONLINE_GEMINI, ExecutionMode.ONLINE_NO_NETWORK -> onToggleOnline(false)
                                        ExecutionMode.OFFLINE_LOCAL -> onToggleOnline(true)
                                    }
                                }
                                .testTag("mode_toggle_pill"),
                            shape = RoundedCornerShape(50),
                            color = modeColor.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, modeColor.copy(alpha = 0.55f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = modeIcon,
                                    contentDescription = null,
                                    tint = modeColor,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = when (executionMode) {
                                        ExecutionMode.AIR_GAPPED -> "AISLADO"
                                        ExecutionMode.ONLINE_GEMINI -> "EN LÍNEA"
                                        ExecutionMode.ONLINE_NO_NETWORK -> "SIN RED"
                                        ExecutionMode.OFFLINE_LOCAL -> "LOCAL"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = modeColor,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Compact HUD Query Engine Selector Strip (Auto | Gemini | Wikipedia | DuckDuckGo | arXiv | Offline)
            val effectiveChipEngine = if (executionMode == ExecutionMode.AIR_GAPPED) {
                QueryEngineMode.OFFLINE
            } else {
                queryEngineMode
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = VoidBlack.copy(alpha = 0.92f),
                border = BorderStroke(0.5.dp, StructuralBorder.copy(alpha = 0.65f))
            ) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("engine_selector_strip"),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(QueryEngineMode.entries, key = { it.name }) { mode ->
                        val isSelected = effectiveChipEngine == mode
                        val chipAccent = when (mode) {
                            QueryEngineMode.AUTO -> AegisCyan
                            QueryEngineMode.GEMINI -> AegisCyan
                            QueryEngineMode.WIKIPEDIA,
                            QueryEngineMode.DUCKDUCKGO,
                            QueryEngineMode.ARXIV -> NeuralEmerald
                            QueryEngineMode.OFFLINE -> GuardAmber
                        }
                        val chipIcon = when (mode) {
                            QueryEngineMode.AUTO -> Icons.Rounded.AutoAwesome
                            QueryEngineMode.GEMINI -> Icons.Rounded.CloudQueue
                            QueryEngineMode.WIKIPEDIA -> Icons.Rounded.Public
                            QueryEngineMode.DUCKDUCKGO -> Icons.Rounded.TravelExplore
                            QueryEngineMode.ARXIV -> Icons.Rounded.Science
                            QueryEngineMode.OFFLINE -> Icons.Rounded.CloudOff
                        }
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable(role = Role.RadioButton) { onSelectQueryEngineMode(mode) }
                                .semantics { selected = isSelected }
                                .testTag("engine_chip_${mode.name.lowercase()}"),
                            shape = RoundedCornerShape(50),
                            color = if (isSelected) chipAccent.copy(alpha = 0.18f) else ObsidianSurface,
                            border = BorderStroke(
                                width = if (isSelected) 1.25.dp else 0.7.dp,
                                color = if (isSelected) chipAccent.copy(alpha = 0.92f) else StructuralBorder
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = chipIcon,
                                    contentDescription = null,
                                    tint = if (isSelected) chipAccent else TextSecondary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSelected) chipAccent else TextSecondary,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Optional compact HUD Telemetry strip (toggleable from Seguridad)
            HudTelemetryBar(
                telemetry = telemetry,
                visible = showTelemetryBar,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )

            // Delta Sync Queue Banner (visible when Online + queued tasks pending or syncing)
            if ((executionMode == ExecutionMode.ONLINE_GEMINI && pendingSyncCount > 0 && !deltaBannerDismissed) || isDeltaSyncing) {
                DeltaSyncBanner(
                    pendingCount = pendingSyncCount,
                    isSyncing = isDeltaSyncing,
                    onProcessNow = onProcessDeltaSync,
                    onDismiss = onDismissDeltaBanner
                )
            }

            // Active Camera/Screen HUD indicator strip
            if (isCameraHudActive || isScreenHudActive) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clickable(role = Role.Button) { onStopSensors() },
                    color = AegisCyan.copy(alpha = 0.12f),
                    border = BorderStroke(0.5.dp, AegisCyan.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = buildString {
                                if (isCameraHudActive) append("● Cámara activa  ")
                                if (isScreenHudActive) append("● Pantalla activa")
                            }.trim(),
                            style = MaterialTheme.typography.labelSmall,
                            color = AegisCyan,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Detener",
                            style = MaterialTheme.typography.labelSmall,
                            color = ThreatCrimson,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Chat list
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (hiddenHistoryCount > 0) {
                    item(key = "history_cap_notice") {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onNavigateTab(AppTab.SECURITY) }
                                .testTag("history_cap_notice"),
                            shape = RoundedCornerShape(10.dp),
                            color = DeepTeal.copy(alpha = 0.22f),
                            border = BorderStroke(0.6.dp, AegisCyan.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = "Mostrando los últimos ${displayedMessages.size} mensajes para ahorrar memoria. Hay $hiddenHistoryCount más guardado(s). Toca para ajustar.",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
                if (displayedMessages.isEmpty() && !isBusy) {
                    item(key = "empty_chat_state") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp, horizontal = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Hola, soy Aegis",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Escríbeme o toca el micrófono. Puedo ayudarte con tus notas, recuerdos y tareas del teléfono; antes de enviar o llamar siempre te pediré confirmación.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                }
                val latestAgentMsgId = displayedMessages.lastOrNull { it.sender == MessageSender.AGENT }?.id
                items(displayedMessages, key = { it.id }) { msg ->
                    val canSpeakThis = ttsEnabled && msg.sender == MessageSender.AGENT && msg.id == latestAgentMsgId
                    ChatMessageBubble(
                        message = msg,
                        onResolveHitl = onResolveHitl,
                        onResolvePermissionChange = onResolvePermissionChange,
                        onResolveToolProposal = onResolveToolProposal,
                        onResolveEvolutionSearch = onResolveEvolutionSearch,
                        onResolvePhoneAction = onResolvePhoneAction,
                        onInlineAction = { action ->
                            if (action.type == InlineActionType.OPEN_MACROS) {
                                showMacrosSheet = true
                            } else {
                                onInlineAction(action, msg.attachedFile)
                            }
                        },
                        onFeedback = { fb -> onMessageFeedback(msg, fb) },
                        showSpeakButton = canSpeakThis,
                        isSpeaking = isTtsSpeaking && canSpeakThis,
                        onToggleSpeak = {
                            if (isTtsSpeaking) voiceSynth.bargeInStop()
                            else voiceSynth.speak(msg.content)
                        }
                    )
                }
                if (isBusy) {
                    item(key = "busy_indicator") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = modeColor.copy(alpha = 0.08f),
                            border = BorderStroke(0.8.dp, modeColor.copy(alpha = 0.3f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp,
                                    color = modeColor
                                )
                                Text(
                                    text = when {
                                        executionMode == ExecutionMode.AIR_GAPPED -> "Pensando en tu teléfono…"
                                        queryEngineMode == QueryEngineMode.WIKIPEDIA -> "Consultando Wikipedia…"
                                        queryEngineMode == QueryEngineMode.DUCKDUCKGO -> "Buscando en la web…"
                                        queryEngineMode == QueryEngineMode.ARXIV -> "Consultando arXiv…"
                                        queryEngineMode == QueryEngineMode.OFFLINE -> "Pensando en tu teléfono…"
                                        queryEngineMode == QueryEngineMode.AUTO -> "Pensando…"
                                        executionMode.canUseCloud() -> "Consultando a Gemini…"
                                        else -> "Pensando en tu teléfono…"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = modeColor
                                )
                            }
                        }
                    }
                }
            }

            // Smooth horizontal context chips with soft left/right fade edges
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 5.dp)
            ) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_chips_carousel"),
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(quickChips, key = { it.label }) { chip ->
                        val chipAccent = if (chip.isAccent) AegisCyan else StructuralBorder
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable(role = Role.Button) {
                                    if (!isBusy) chip.onClick()
                                }
                                .testTag("chip_${chip.label.lowercase().replace(" ", "_")}"),
                            shape = RoundedCornerShape(50),
                            color = if (chip.isAccent) AegisCyan.copy(alpha = 0.14f) else GraphiteElevated,
                            border = BorderStroke(1.dp, chipAccent.copy(alpha = if (chip.isAccent) 0.65f else 1f))
                        ) {
                            Text(
                                text = chip.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (chip.isAccent) AegisCyan else TextSecondary,
                                fontWeight = if (chip.isAccent) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                maxLines = 1
                            )
                        }
                    }
                }
                // Left edge soft fade gradient
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .width(24.dp)
                        .height(38.dp)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(VoidBlack, Color.Transparent)
                            )
                        )
                )
                // Right edge soft fade gradient
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(28.dp)
                        .height(38.dp)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, VoidBlack)
                            )
                        )
                )
            }

            // Ergonomic non-overlapping composer: Attach + Mic + Input + Send
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = ObsidianSurface,
                border = BorderStroke(0.8.dp, StructuralBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                        enabled = !isBusy,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(GraphiteElevated)
                            .testTag("attach_file_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AttachFile,
                            contentDescription = "Adjuntar archivo o imagen",
                            tint = AegisCyan,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            // Barge-in inmediato: detiene TTS al instante si el usuario activa el micrófono
                            if (isTtsSpeaking) {
                                voiceSynth.bargeInStop()
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) launchVoice()
                            else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (isVoiceListening) NeuralEmerald.copy(alpha = 0.28f) else GraphiteElevated)
                            .testTag("voice_input_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = if (isVoiceListening) "Detener escucha" else "Dictado por voz",
                            tint = if (isVoiceListening) NeuralEmerald else modeColor,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("agent_prompt_input"),
                        placeholder = {
                            Text(
                                text = "Orden o pregunta...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                maxLines = 1
                            )
                        },
                        singleLine = false,
                        maxLines = 3,
                        shape = RoundedCornerShape(22.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AegisCyan,
                            unfocusedBorderColor = StructuralBorder,
                            focusedContainerColor = GraphiteElevated,
                            unfocusedContainerColor = GraphiteElevated,
                            cursorColor = AegisCyan,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )

                    IconButton(
                        onClick = {
                            val toSend = inputText.trim()
                            if (toSend.isNotEmpty()) {
                                inputText = ""
                                onSendMessage(toSend)
                            }
                        },
                        enabled = inputText.isNotBlank() && !isBusy,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (inputText.isNotBlank() && !isBusy) AegisCyan
                                else GraphiteElevated
                            )
                            .testTag("send_prompt_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Enviar mensaje",
                            tint = if (inputText.isNotBlank() && !isBusy) VoidBlack else TextSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }
    }

    if (showMacrosSheet) {
        MacrosModalBottomSheet(
            macros = macros,
            onExecuteMacro = { macro ->
                showMacrosSheet = false
                onExecuteMacro(macro)
            },
            onSaveMacro = onSaveMacro,
            onDeleteMacro = onDeleteMacro,
            onDismiss = { showMacrosSheet = false }
        )
    }

    if (showOverlayPermDialog) {
        AlertDialog(
            onDismissRequest = { showOverlayPermDialog = false },
            containerColor = ObsidianSurface,
            title = { Text("Permiso de Burbuja Flotante", color = TextPrimary) },
            text = {
                Text(
                    "Para mostrar la burbuja interactiva de Aegis Core sobre otras apps (como WhatsApp o el navegador), habilita «Mostrar sobre otras aplicaciones» en los ajustes del sistema.",
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showOverlayPermDialog = false
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                        runCatching { context.startActivity(intent) }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AegisCyan, contentColor = VoidBlack)
                ) {
                    Text("Abrir Ajustes")
                }
            },
            dismissButton = {
                TextButton(onClick = { showOverlayPermDialog = false }) {
                    Text("Cancelar", color = TextSecondary)
                }
            }
        )
    }

    if (isOcrProcessing) {
        AlertDialog(
            onDismissRequest = {},
            containerColor = ObsidianSurface,
            title = { Text("Leyendo la imagen…", color = TextPrimary) },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), color = AegisCyan, strokeWidth = 2.dp)
                    Text("Lo hago en tu teléfono, sin enviar la imagen a internet.", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {}
        )
    }

    pendingOcrResult?.let { ocr ->
        AlertDialog(
            onDismissRequest = { pendingOcrResult = null },
            containerColor = ObsidianSurface,
            title = { Text("Texto leído de ${ocr.fileName}", color = AegisCyan, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Texto encontrado en la imagen${if (ocr.piiRedactedCount > 0) " · oculté ${ocr.piiRedactedCount} dato(s) personal(es)" else ""}",
                        style = MaterialTheme.typography.labelSmall,
                        color = NeuralEmerald
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = GraphiteElevated,
                        border = BorderStroke(0.6.dp, StructuralBorder)
                    ) {
                        Text(
                            text = ocr.extractedText.take(600),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                            maxLines = 9,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val prompt = "Resume y analiza el siguiente texto leído de la imagen «${ocr.fileName}»:\n\n${ocr.extractedText.take(2_500)}"
                        pendingOcrResult = null
                        onSendMessage(prompt)
                    },
                    modifier = Modifier.testTag("ocr_summarize_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = AegisCyan, contentColor = VoidBlack)
                ) {
                    Text("Resumir / preguntar")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            val title = "Texto de imagen: ${ocr.fileName.substringBeforeLast('.').ifBlank { "Captura" }.take(60)}"
                            val body = ocr.extractedText
                            val summary = body.replace(Regex("\\s+"), " ").take(220)
                            pendingOcrResult = null
                            scope.launch {
                                val ok = runCatching {
                                    withContext(Dispatchers.IO) {
                                        val bundle = CompressionUtil.compress(body)
                                        val tokens = CompressionUtil.buildIndexString(
                                            title = title,
                                            summary = summary,
                                            body = body,
                                            tags = listOf("ocr", "captura", "mlkit")
                                        )
                                        val db = AegisDatabase.getInstance(context)
                                        db.knowledgeDao().insert(
                                            KnowledgeArticleEntity(
                                                title = title,
                                                category = "TECNOLOGIA",
                                                summary = summary,
                                                compressedPayloadBase64 = bundle.base64Data,
                                                searchTokens = tokens,
                                                tagsCsv = "ocr,captura,mlkit",
                                                sourceLabel = "Texto de imagen (sin conexión)",
                                                sourceUrl = "local://ocr/${System.currentTimeMillis()}",
                                                originalBytes = bundle.originalBytes,
                                                compressedBytes = bundle.compressedBytes,
                                                compressionRatioPercent = bundle.ratioPercent,
                                                createdAtMs = System.currentTimeMillis(),
                                                isSeed = false,
                                                sourceType = "OCR_LOCAL",
                                                confidenceScore = 0.88f
                                            )
                                        )
                                    }
                                }.isSuccess
                                onNotify(
                                    if (ok) "Texto guardado en tu Cerebro."
                                    else "No se pudo guardar el texto. Inténtalo de nuevo."
                                )
                            }
                        },
                        modifier = Modifier.testTag("ocr_save_fts5_button")
                    ) {
                        Text("Guardar en Cerebro", color = NeuralEmerald)
                    }
                    TextButton(onClick = { pendingOcrResult = null }) {
                        Text("Cerrar", color = TextSecondary)
                    }
                }
            }
        )
    }
}

@Composable
private fun ChatMessageBubble(
    message: ChatMessageUi,
    onResolveHitl: (ChatMessageUi, Boolean) -> Unit,
    onResolvePermissionChange: (ChatMessageUi, Boolean) -> Unit,
    onResolveToolProposal: (ChatMessageUi, Boolean) -> Unit,
    onResolveEvolutionSearch: (ChatMessageUi, Boolean) -> Unit = { _, _ -> },
    onResolvePhoneAction: (ChatMessageUi, Boolean) -> Unit = { _, _ -> },
    onInlineAction: (ChatInlineAction) -> Unit,
    onFeedback: (Int) -> Unit = {},
    showSpeakButton: Boolean = false,
    isSpeaking: Boolean = false,
    onToggleSpeak: () -> Unit = {}
) {
    val isUser = message.sender == MessageSender.USER
    val isSecurity = message.sender == MessageSender.SYSTEM_SECURITY

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        val bubbleColor = when {
            isUser -> AegisCyan.copy(alpha = 0.14f)
            isSecurity -> ThreatCrimson.copy(alpha = 0.10f)
            else -> ObsidianSurface.copy(alpha = 0.90f)
        }
        val borderColor = when {
            isUser -> AegisCyan.copy(alpha = 0.45f)
            isSecurity -> ThreatCrimson.copy(alpha = 0.50f)
            else -> StructuralBorder
        }

        val showHeader = !isUser && message.showEngineBadge && message.engineBadge.isNotBlank()
        val hasExtras = message.planSteps.isNotEmpty() ||
            message.sourcesCited.isNotEmpty() ||
            message.learnedCard != null ||
            message.attachedFile != null ||
            message.capabilitiesCard != null ||
            message.utilityCard != null ||
            message.harvestProgress != null ||
            message.pendingToolProposal != null ||
            message.pendingEvolutionSearch != null ||
            message.pendingPhoneAction != null ||
            message.pendingAction != null ||
            message.pendingPermissionChange != null ||
            message.inlineAction != null ||
            message.secondaryActions.isNotEmpty() ||
            message.safetyFlags.isNotEmpty() ||
            message.ragTelemetry != null

        Surface(
            modifier = Modifier
                .widthIn(max = if (message.compactSocial && !hasExtras) 304.dp else 334.dp)
                .then(
                    if (!isUser && hasExtras && !isSecurity) {
                        Modifier.hudCornerBrackets(color = AegisCyan.copy(alpha = 0.35f), cornerLength = 8.dp, strokeWidth = 1.dp)
                    } else Modifier
                ),
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp
            ),
            color = bubbleColor,
            border = BorderStroke(1.dp, borderColor)
        ) {
            Column(
                modifier = Modifier.padding(
                    horizontal = 13.dp,
                    vertical = if (message.compactSocial && !showHeader) 10.dp else 12.dp
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (showHeader) {
                    val badgeAccent = when {
                        isSecurity || message.engineBadge.contains("Bloqueado") -> ThreatCrimson
                        message.engineBadge.contains("ONLINE", ignoreCase = true) ||
                            message.engineBadge.contains("Gemini", ignoreCase = true) -> AegisCyan
                        message.engineBadge.contains("HITL") ||
                            message.engineBadge.contains("AIR-GAPPED") -> GuardAmber
                        else -> NeuralEmerald
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (isSecurity) Icons.Rounded.Shield else Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = badgeAccent,
                                modifier = Modifier.size(13.dp)
                            )
                            StatusPill(
                                label = message.engineBadge
                                    .replace("HITL", "CONFIRMACIÓN")
                                    .replace("AIR-GAPPED", "AISLADO")
                                    .replace("ONLINE", "EN LÍNEA")
                                    .replace("OFFLINE", "LOCAL"),
                                accent = badgeAccent,
                                showDot = false
                            )
                        }
                        if (showSpeakButton) {
                            IconButton(
                                onClick = onToggleSpeak,
                                modifier = Modifier.testTag("tts_speak_latest_button")
                            ) {
                                Icon(
                                    imageVector = if (isSpeaking) Icons.Rounded.Stop else Icons.Rounded.VolumeUp,
                                    contentDescription = if (isSpeaking) "Detener voz" else "Leer respuesta",
                                    tint = if (isSpeaking) GuardAmber else AegisCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                Text(
                    text = remember(message.content) { parseBoldMarkdown(message.content) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )

                message.capabilitiesCard?.let { cap ->
                    CapabilitiesHudCard(cap)
                }

                message.utilityCard?.let { util ->
                    LocalUtilityHudCard(util)
                }

                message.attachedFile?.let { file ->
                    AttachedFileHudCard(file)
                }

                message.learnedCard?.let { card ->
                    LearnedKnowledgeInlineCard(card)
                }

                if (message.planSteps.isNotEmpty()) {
                    ExecutionPlanCard(
                        steps = message.planSteps,
                        defaultExpanded = message.defaultPlanExpanded
                    )
                }

                if (message.sourcesCited.isNotEmpty() && message.learnedCard == null) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MenuBook,
                            contentDescription = null,
                            tint = NeuralEmerald,
                            modifier = Modifier.size(13.dp)
                        )
                        message.sourcesCited.forEach { src ->
                            StatusPill(
                                label = src.take(26),
                                accent = NeuralEmerald,
                                showDot = false
                            )
                        }
                    }
                }

                if (message.safetyFlags.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        message.safetyFlags.forEach { flag ->
                            StatusPill(
                                label = flag,
                                accent = if (isSecurity) ThreatCrimson else GuardAmber,
                                showDot = false
                            )
                        }
                    }
                }

                message.harvestProgress?.let { prog ->
                    HarvestProgressHudCard(prog)
                }

                message.pendingPermissionChange?.let { permReq ->
                    PermissionEscalationCard(
                        pending = permReq,
                        onApprove = { onResolvePermissionChange(message, true) },
                        onReject = { onResolvePermissionChange(message, false) }
                    )
                }

                message.pendingToolProposal?.let { proposal ->
                    ToolProposalPreviewCard(
                        proposal = proposal,
                        onApprove = { onResolveToolProposal(message, true) },
                        onReject = { onResolveToolProposal(message, false) }
                    )
                }

                message.pendingEvolutionSearch?.let { evolutionSearch ->
                    EvolutionSearchConfirmationCard(
                        pending = evolutionSearch,
                        onApprove = { onResolveEvolutionSearch(message, true) },
                        onReject = { onResolveEvolutionSearch(message, false) }
                    )
                }

                message.pendingPhoneAction?.let { phonePending ->
                    val cardHaptic = LocalHapticFeedback.current
                    PhoneActionConfirmationCard(
                        action = phonePending,
                        onConfirm = {
                            cardHaptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onResolvePhoneAction(message, true)
                        },
                        onCancel = { onResolvePhoneAction(message, false) }
                    )
                }

                message.pendingAction?.let { pending ->
                    HitlApprovalCard(
                        action = pending,
                        onApprove = { onResolveHitl(message, true) },
                        onReject = { onResolveHitl(message, false) }
                    )
                }

                val allActions = listOfNotNull(message.inlineAction) + message.secondaryActions
                if (allActions.isNotEmpty()) {
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        allActions.forEachIndexed { idx, action ->
                            val isPrimary = idx == 0
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(role = Role.Button) { onInlineAction(action) }
                                    .testTag("inline_action_${action.type.name.lowercase()}"),
                                shape = RoundedCornerShape(12.dp),
                                color = if (isPrimary) AegisCyan.copy(alpha = 0.16f) else GraphiteElevated,
                                border = BorderStroke(
                                    1.dp,
                                    if (isPrimary) AegisCyan.copy(alpha = 0.6f) else StructuralBorder
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = action.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isPrimary) AegisCyan else TextPrimary,
                                        fontWeight = if (isPrimary) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = null,
                                        tint = if (isPrimary) AegisCyan else TextSecondary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                message.ragTelemetry?.let { telemetry ->
                    RagCitationTelemetryBar(
                        telemetry = telemetry,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                if (!isUser && !isSecurity && message.id > 0L) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val upSelected = message.userFeedback > 0
                        val downSelected = message.userFeedback < 0
                        Text(
                            text = when {
                                upSelected -> "Útil (+10 XP)"
                                downSelected -> "Registrado"
                                else -> "¿Te sirvió?"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                upSelected -> NeuralEmerald
                                downSelected -> GuardAmber
                                else -> TextSecondary
                            }
                        )
                        IconButton(
                            onClick = { onFeedback(if (upSelected) 0 else 1) },
                            modifier = Modifier
                                .semantics { selected = upSelected }
                                .testTag("feedback_up_${message.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ThumbUp,
                                contentDescription = "Respuesta útil",
                                tint = if (upSelected) NeuralEmerald else TextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        IconButton(
                            onClick = { onFeedback(if (downSelected) 0 else -1) },
                            modifier = Modifier
                                .semantics { selected = downSelected }
                                .testTag("feedback_down_${message.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ThumbDown,
                                contentDescription = "Respuesta mejorable",
                                tint = if (downSelected) GuardAmber else TextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachedFileHudCard(file: AttachedFileSummary) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = DeepTeal.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, AegisCyan.copy(alpha = 0.48f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Description,
                    contentDescription = null,
                    tint = AegisCyan,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = file.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${file.extension} · ${CompressionUtil.formatBytes(file.sizeBytes)}${if (file.detailsLine.isNotBlank()) " · ${file.detailsLine}" else ""}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusPill(
                    label = file.statusLabel,
                    accent = if (file.injectionBlocked) GuardAmber else AegisCyan,
                    showDot = false
                )
                if (file.piiRedactedCount > 0) {
                    StatusPill(
                        label = "${file.piiRedactedCount} dato(s) personal(es) oculto(s)",
                        accent = NeuralEmerald,
                        showDot = false
                    )
                }
            }
            Text(
                text = file.summary,
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary
            )
        }
    }
}

@Composable
private fun LearnedKnowledgeInlineCard(card: LearnedCardSummary) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = NeuralEmerald.copy(alpha = 0.09f),
        border = BorderStroke(1.dp, NeuralEmerald.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Compress,
                    contentDescription = null,
                    tint = NeuralEmerald,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "GUARDADO EN TU CEREBRO (SIN CONEXIÓN)",
                    style = MaterialTheme.typography.labelSmall,
                    color = NeuralEmerald,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = card.title,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(label = card.category, accent = AegisCyan, showDot = false)
                StatusPill(label = "${card.ratioPercent}% ahorro", accent = NeuralEmerald, showDot = false)
                Text(
                    text = "${CompressionUtil.formatBytes(card.originalBytes.toLong())} → ${CompressionUtil.formatBytes(card.compressedBytes.toLong())}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
        }
    }
}
