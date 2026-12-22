package com.example.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.AppTab
import com.example.data.model.AttachedFileSummary
import com.example.data.model.AuditLogUi
import com.example.data.model.ChatInlineAction
import com.example.data.model.ChatMessageUi
import com.example.data.model.ConnectorStateUi
import com.example.data.model.ConnectorType
import com.example.data.model.CustomToolDefinition
import com.example.data.model.DeviceDiagnostics
import com.example.data.model.DevicePermissionsState
import com.example.data.model.ExecutionMode
import com.example.data.model.InlineActionType
import com.example.data.model.KnowledgeArticleUi
import com.example.data.model.KnowledgeCategory
import com.example.data.model.KnowledgeLearnUiState
import com.example.data.model.KnowledgeStats
import com.example.data.model.PermissionMode
import com.example.data.model.SafetyEvaluation
import com.example.data.repository.AegisRepository
import com.example.domain.knowledge.CompressionUtil
import com.example.ui.components.OrbState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AegisViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = AegisRepository(application.applicationContext)

    private val _selectedTab = MutableStateFlow(AppTab.AGENT)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _isAgentBusy = MutableStateFlow(false)
    val isAgentBusy: StateFlow<Boolean> = _isAgentBusy.asStateFlow()

    private val _orbState = MutableStateFlow(OrbState.IDLE)
    val orbState: StateFlow<OrbState> = _orbState.asStateFlow()

    private val _isLiveModeOpen = MutableStateFlow(false)
    val isLiveModeOpen: StateFlow<Boolean> = _isLiveModeOpen.asStateFlow()

    private val _liveUserSubtitle = MutableStateFlow("")
    val liveUserSubtitle: StateFlow<String> = _liveUserSubtitle.asStateFlow()

    private val _liveAgentSubtitle = MutableStateFlow("Di «Oye Aegis» o pulsa el micrófono para hablar.")
    val liveAgentSubtitle: StateFlow<String> = _liveAgentSubtitle.asStateFlow()

    private val _liveSpokenSequence = MutableStateFlow(0L to "")
    val liveSpokenSequence: StateFlow<Pair<Long, String>> = _liveSpokenSequence.asStateFlow()

    private val _isCameraHudActive = MutableStateFlow(false)
    val isCameraHudActive: StateFlow<Boolean> = _isCameraHudActive.asStateFlow()

    private val _isScreenHudActive = MutableStateFlow(false)
    val isScreenHudActive: StateFlow<Boolean> = _isScreenHudActive.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow<KnowledgeCategory?>(null)
    val selectedCategory: StateFlow<KnowledgeCategory?> = _selectedCategory.asStateFlow()

    private val _learnState = MutableStateFlow<KnowledgeLearnUiState>(KnowledgeLearnUiState.Idle)
    val learnState: StateFlow<KnowledgeLearnUiState> = _learnState.asStateFlow()

    private val _lastSafetyTest = MutableStateFlow<SafetyEvaluation?>(null)
    val lastSafetyTest: StateFlow<SafetyEvaluation?> = _lastSafetyTest.asStateFlow()

    private val _statusToast = MutableStateFlow<String?>(null)
    val statusToast: StateFlow<String?> = _statusToast.asStateFlow()

    private val _isNetworkConnected = MutableStateFlow(repo.isNetworkAvailable())
    val isNetworkConnected: StateFlow<Boolean> = _isNetworkConnected.asStateFlow()

    val airGappedMode: StateFlow<Boolean> = repo.prefs.airGappedMode
    val preferOnlineGemini: StateFlow<Boolean> = repo.prefs.preferOnlineGemini
    val strictPromptShield: StateFlow<Boolean> = repo.prefs.strictPromptShield
    val piiRedactionEnabled: StateFlow<Boolean> = repo.prefs.piiRedactionEnabled
    val autoCacheOnlineAnswers: StateFlow<Boolean> = repo.prefs.autoCacheOnlineAnswers

    val devicePermissions: StateFlow<DevicePermissionsState> = combine(
        combine(
            repo.prefs.cameraAccessEnabled,
            repo.prefs.screenReadEnabled,
            repo.prefs.accessibilityControlEnabled
        ) { cam, screen, acc -> Triple(cam, screen, acc) },
        combine(
            repo.prefs.backgroundWakeWordEnabled,
            repo.prefs.toolForgeEnabled,
            repo.prefs.wakeWord
        ) { bgVoice, toolForge, wake -> Triple(bgVoice, toolForge, wake) }
    ) { (cam, screen, acc), (bgVoice, toolForge, wake) ->
        DevicePermissionsState(
            cameraAccess = cam,
            screenRead = screen,
            accessibilityControl = acc,
            backgroundWakeWord = bgVoice,
            toolForgeEnabled = toolForge,
            wakeWord = wake
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = DevicePermissionsState()
    )

    val customTools: StateFlow<List<CustomToolDefinition>> = repo.customToolsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _highlightCustomTools = MutableStateFlow(false)
    val highlightCustomTools: StateFlow<Boolean> = _highlightCustomTools.asStateFlow()

    fun consumeHighlightCustomTools() {
        _highlightCustomTools.value = false
    }

    val executionMode: StateFlow<ExecutionMode> = combine(
        airGappedMode,
        preferOnlineGemini,
        _isNetworkConnected
    ) { airGapped, preferOnline, connected ->
        when {
            airGapped -> ExecutionMode.AIR_GAPPED
            preferOnline && connected -> ExecutionMode.ONLINE_GEMINI
            preferOnline && !connected -> ExecutionMode.ONLINE_NO_NETWORK
            else -> ExecutionMode.OFFLINE_LOCAL
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = repo.currentExecutionMode()
    )

    val deviceDiagnostics: DeviceDiagnostics = repo.getDeviceDiagnostics()

    val messages: StateFlow<List<ChatMessageUi>> = repo.messagesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val knowledgeStats: StateFlow<KnowledgeStats> = repo.knowledgeStatsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = KnowledgeStats()
    )

    val filteredArticles: StateFlow<List<KnowledgeArticleUi>> = combine(
        repo.articlesFlow,
        _searchQuery,
        _selectedCategory
    ) { all, query, cat ->
        val categoryFiltered = if (cat == null) all else all.filter { it.category == cat }
        if (query.isBlank()) {
            categoryFiltered
        } else {
            val qTokens = CompressionUtil.tokenize(query).distinct()
            if (qTokens.isEmpty()) {
                emptyList()
            } else {
                categoryFiltered.mapNotNull { art ->
                    val haystack = CompressionUtil.normalizeText(
                        "${art.title} ${art.summary} ${art.tags.joinToString(" ")} ${art.fullText}"
                    )
                    val titleNorm = CompressionUtil.normalizeText(art.title)
                    val titleHits = qTokens.count { Regex("\\b${Regex.escape(it)}\\b").containsMatchIn(titleNorm) }
                    val bodyHits = qTokens.count { Regex("\\b${Regex.escape(it)}\\b").containsMatchIn(haystack) }
                    val score = (titleHits * 3.5) + (bodyHits * 1.4)
                    if (bodyHits > 0 || titleHits > 0) art.copy(relevanceScore = score) else null
                }.sortedByDescending { it.relevanceScore }
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val connectors: StateFlow<List<ConnectorStateUi>> = repo.connectorsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val auditLogs: StateFlow<List<AuditLogUi>> = repo.auditLogsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    init {
        viewModelScope.launch {
            repo.initializeIfNeeded()
        }
    }

    fun selectTab(tab: AppTab) {
        _selectedTab.value = tab
        _isNetworkConnected.value = repo.isNetworkAvailable()
    }

    fun setOrbState(state: OrbState) {
        _orbState.value = state
    }

    fun openLiveMode() {
        _isLiveModeOpen.value = true
        _orbState.value = OrbState.IDLE
    }

    fun closeLiveMode() {
        _isLiveModeOpen.value = false
        _isCameraHudActive.value = false
        _isScreenHudActive.value = false
        _orbState.value = OrbState.IDLE
    }

    fun sendMessage(text: String, speakInLive: Boolean = false) {
        if (text.isBlank() || _isAgentBusy.value) return
        _isNetworkConnected.value = repo.isNetworkAvailable()
        if (speakInLive) _liveUserSubtitle.value = text
        viewModelScope.launch {
            _isAgentBusy.value = true
            _orbState.value = OrbState.THINKING
            try {
                val (replyText, openLive) = repo.sendAgentPrompt(
                    rawText = text,
                    onModeMayHaveChanged = {
                        _isNetworkConnected.value = repo.isNetworkAvailable()
                    }
                )
                if (openLive) {
                    _isLiveModeOpen.value = true
                }
                val cleanReply = replyText
                    .replace("**", "")
                    .replace("_", "")
                    .trim()
                if (speakInLive || _isLiveModeOpen.value) {
                    _liveAgentSubtitle.value = cleanReply
                    _liveSpokenSequence.value = System.currentTimeMillis() to cleanReply
                    _orbState.value = if (cleanReply.contains("bloquead", ignoreCase = true)) {
                        OrbState.ERROR
                    } else {
                        OrbState.SPEAKING
                    }
                } else {
                    _orbState.value = OrbState.IDLE
                }
            } finally {
                _isAgentBusy.value = false
            }
        }
    }

    fun attachOfflineFile(uri: Uri) {
        viewModelScope.launch {
            _isAgentBusy.value = true
            _orbState.value = OrbState.EXECUTING
            try {
                val res = repo.attachAndAnalyzeOfflineFile(uri)
                res.onSuccess {
                    _statusToast.value = "Archivo leído offline: ${it.fileName}"
                    _orbState.value = OrbState.IDLE
                }.onFailure {
                    _statusToast.value = it.localizedMessage ?: "Error al leer archivo."
                    _orbState.value = OrbState.ERROR
                }
            } finally {
                _isAgentBusy.value = false
            }
        }
    }

    fun saveFileToBrain(file: AttachedFileSummary) {
        viewModelScope.launch {
            val saved = repo.saveAttachedFileToBrain(file)
            _statusToast.value = "Guardado en Cerebro: ${saved.articleTitle} (${saved.ratioPercent}% ahorro)"
        }
    }

    fun handleInlineAction(action: ChatInlineAction, attachedFile: AttachedFileSummary? = null) {
        when (action.type) {
            InlineActionType.OPEN_TAB_CONNECTORS -> selectTab(AppTab.CONNECTORS)
            InlineActionType.OPEN_TAB_KNOWLEDGE -> selectTab(AppTab.KNOWLEDGE)
            InlineActionType.OPEN_TAB_SECURITY -> selectTab(AppTab.SECURITY)
            InlineActionType.OPEN_LIVE_MODE -> openLiveMode()
            InlineActionType.SAVE_FILE_TO_BRAIN -> {
                if (attachedFile != null) {
                    saveFileToBrain(attachedFile)
                } else {
                    _statusToast.value = "No hay texto extraído para guardar."
                }
            }
            InlineActionType.EXPORT_BRAIN -> {
                viewModelScope.launch {
                    val json = repo.exportLocalMemoryJson()
                    val cm = getApplication<Application>().getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("Aegis Core Cerebro JSON", json))
                    _statusToast.value = "Cerebro Offline exportado al portapapeles (${json.length} chars)."
                }
            }
            InlineActionType.OPEN_NOTES -> {
                sendMessage("Mis notas")
            }
            InlineActionType.ENABLE_ONLINE_AND_LEARN -> {
                if (airGappedMode.value) {
                    _statusToast.value = "Desactiva primero el modo Air-Gapped en Seguridad."
                    selectTab(AppTab.SECURITY)
                    return
                }
                _isNetworkConnected.value = repo.isNetworkAvailable()
                repo.prefs.setPreferOnlineGemini(true)
                if (action.payload.isNotBlank()) {
                    sendMessage("Activa el modo online y aprende sobre ${action.payload}")
                }
            }
            InlineActionType.ENABLE_ONLINE_AND_HARVEST -> {
                if (airGappedMode.value) {
                    _statusToast.value = "Desactiva primero el modo Air-Gapped en Seguridad."
                    selectTab(AppTab.SECURITY)
                    return
                }
                _isNetworkConnected.value = repo.isNetworkAvailable()
                repo.prefs.setPreferOnlineGemini(true)
                if (action.payload.isNotBlank()) {
                    sendMessage("Activa el modo online y busca y aprende lo esencial sobre ${action.payload} y guárdalo comprimido")
                }
            }
            InlineActionType.ENABLE_TOOL_FORGE -> {
                repo.prefs.setToolForgeEnabled(true)
                _statusToast.value = "Permiso «Auto-generar herramientas» activado."
                if (action.payload.isNotBlank()) {
                    sendMessage(action.payload)
                }
            }
            InlineActionType.ENABLE_ONLINE_AND_CREATE_TOOL -> {
                if (airGappedMode.value) {
                    _statusToast.value = "Desactiva primero el modo Air-Gapped en Seguridad."
                    selectTab(AppTab.SECURITY)
                    return
                }
                _isNetworkConnected.value = repo.isNetworkAvailable()
                repo.prefs.setPreferOnlineGemini(true)
                if (action.payload.isNotBlank()) {
                    sendMessage(action.payload)
                }
            }
            InlineActionType.OPEN_CUSTOM_TOOLS -> {
                _highlightCustomTools.value = true
                selectTab(AppTab.KNOWLEDGE)
            }
            InlineActionType.ENABLE_ONLINE_AND_QUERY -> {
                if (airGappedMode.value) {
                    _statusToast.value = "Desactiva primero el modo Air-Gapped en Seguridad."
                    selectTab(AppTab.SECURITY)
                    return
                }
                _isNetworkConnected.value = repo.isNetworkAvailable()
                repo.prefs.setPreferOnlineGemini(true)
                if (action.payload.isNotBlank()) {
                    sendMessage(action.payload)
                }
            }
        }
    }

    fun toggleCameraHud(onAuthorizedLaunch: () -> Unit) {
        if (_isCameraHudActive.value) {
            _isCameraHudActive.value = false
            _statusToast.value = "Cámara HUD detenida."
            return
        }
        viewModelScope.launch {
            val (allowed, msg) = repo.deviceControlBridge.verifyCameraAccess(repo.prefs.cameraAccessEnabled.value)
            if (allowed) {
                _isCameraHudActive.value = true
                onAuthorizedLaunch()
            } else {
                _orbState.value = OrbState.ERROR
                _statusToast.value = msg.replace("**", "")
            }
        }
    }

    fun onCameraBitmapCaptured(width: Int, height: Int) {
        _isCameraHudActive.value = false
        viewModelScope.launch {
            repo.recordCameraSnapshotSummary(width, height)
            _statusToast.value = "Captura registrada (${width}×${height} px)."
        }
    }

    fun stopCameraHud() {
        _isCameraHudActive.value = false
    }

    fun toggleScreenReadHud() {
        if (_isScreenHudActive.value) {
            _isScreenHudActive.value = false
            _statusToast.value = "Lectura de pantalla detenida."
            return
        }
        viewModelScope.launch {
            val (allowed, msg) = repo.deviceControlBridge.verifyScreenReadAccess(repo.prefs.screenReadEnabled.value)
            if (allowed) {
                _isScreenHudActive.value = true
                _statusToast.value = msg
            } else {
                _orbState.value = OrbState.ERROR
                _statusToast.value = msg.replace("**", "")
            }
        }
    }

    fun setCameraPermission(enabled: Boolean) {
        repo.prefs.setCameraAccessEnabled(enabled)
        if (!enabled) _isCameraHudActive.value = false
        _statusToast.value = if (enabled) "Permiso Cámara activado." else "Cámara bloqueada."
    }

    fun setScreenReadPermission(enabled: Boolean) {
        repo.prefs.setScreenReadEnabled(enabled)
        if (!enabled) _isScreenHudActive.value = false
        _statusToast.value = if (enabled) "Lectura de pantalla activada (simulador)." else "Lectura de pantalla bloqueada."
    }

    fun setAccessibilityPermission(enabled: Boolean) {
        repo.prefs.setAccessibilityControlEnabled(enabled)
        _statusToast.value = if (enabled) "Control de apps y botones activado (simulador)." else "Control de dispositivo bloqueado."
    }

    fun setBackgroundWakeWordPermission(enabled: Boolean) {
        repo.prefs.setBackgroundWakeWordEnabled(enabled)
        _statusToast.value = if (enabled) "Wake word «${repo.prefs.wakeWord.value}» habilitado." else "Escucha en segundo plano desactivada."
    }

    fun setToolForgePermission(enabled: Boolean) {
        repo.prefs.setToolForgeEnabled(enabled)
        _statusToast.value = if (enabled) {
            "Auto-generar herramientas activado (validación segura sin eval)."
        } else {
            "Auto-generar herramientas desactivado."
        }
    }

    fun resolveToolProposal(message: ChatMessageUi, approve: Boolean) {
        viewModelScope.launch {
            val res = repo.resolveToolProposal(message, approve)
            res.onSuccess { msg ->
                _statusToast.value = msg
            }.onFailure { err ->
                _statusToast.value = err.localizedMessage ?: "No se pudo guardar la herramienta."
            }
        }
    }

    fun deleteCustomTool(id: String) {
        viewModelScope.launch {
            repo.deleteCustomTool(id)
            _statusToast.value = "Herramienta propia eliminada."
        }
    }

    fun recordCustomToolUsage(id: String) {
        viewModelScope.launch {
            repo.recordCustomToolUsage(id)
        }
    }

    fun setWakeWord(word: String) {
        repo.prefs.setWakeWord(word)
    }

    fun resolveHitl(message: ChatMessageUi, approve: Boolean) {
        viewModelScope.launch {
            repo.resolveHitlAction(message, approve)
        }
    }

    fun resolvePermissionChange(message: ChatMessageUi, approve: Boolean) {
        viewModelScope.launch {
            repo.resolvePermissionChange(message, approve)
            if (approve) {
                _statusToast.value = "Permiso actualizado por confirmación explícita."
            } else {
                _statusToast.value = "Cambio de permiso cancelado."
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectCategory(category: KnowledgeCategory?) {
        _selectedCategory.value = category
    }

    fun learnFromSource(source: String, category: KnowledgeCategory?) {
        _isNetworkConnected.value = repo.isNetworkAvailable()
        viewModelScope.launch {
            _learnState.value = KnowledgeLearnUiState.Processing("Validando seguridad e inspeccionando fuente...")
            val result = repo.learnFromSource(source, category)
            _learnState.value = result.fold(
                onSuccess = {
                    KnowledgeLearnUiState.Success(
                        articleTitle = it.articleTitle,
                        ratioPercent = it.ratioPercent,
                        engineUsed = it.engineUsed
                    )
                },
                onFailure = {
                    KnowledgeLearnUiState.Error(it.localizedMessage ?: "No se pudo procesar la fuente.")
                }
            )
        }
    }

    fun resetLearnState() {
        _learnState.value = KnowledgeLearnUiState.Idle
    }

    fun deleteArticle(id: Long) {
        viewModelScope.launch {
            repo.deleteArticle(id)
            _statusToast.value = "Ficha eliminada del índice local."
        }
    }

    fun setConnectorConnected(type: ConnectorType, connected: Boolean) {
        viewModelScope.launch {
            repo.connectorsManager.setConnected(type, connected)
        }
    }

    fun setConnectorPermission(type: ConnectorType, mode: PermissionMode) {
        viewModelScope.launch {
            repo.connectorsManager.setPermissionMode(type, mode)
            _statusToast.value = "${type.displayName}: ${mode.displayName}"
        }
    }

    fun testConnectorRead(type: ConnectorType) {
        viewModelScope.launch {
            val res = repo.connectorsManager.executeRead(type, "Verificación rápida de lectura")
            _statusToast.value = res.message
        }
    }

    fun testConnectorWriteBlockedOrHitl(type: ConnectorType) {
        viewModelScope.launch {
            val res = repo.connectorsManager.executeWrite(
                type = type,
                target = "Prueba de auditoría",
                payload = "Mensaje de verificación de permisos",
                userApprovedHitl = false
            )
            _statusToast.value = res.message
        }
    }

    fun setAirGapped(enabled: Boolean) {
        repo.prefs.setAirGappedMode(enabled)
        _isNetworkConnected.value = repo.isNetworkAvailable()
        _statusToast.value = if (enabled) {
            "Modo Air-Gapped activado: tráfico externo bloqueado."
        } else {
            "Modo Air-Gapped desactivado: modo Online disponible."
        }
    }

    fun setPreferOnline(enabled: Boolean) {
        _isNetworkConnected.value = repo.isNetworkAvailable()
        if (enabled && airGappedMode.value) {
            _statusToast.value = "Desactiva primero el modo Air-Gapped en Seguridad."
            return
        }
        repo.prefs.setPreferOnlineGemini(enabled)
        _statusToast.value = when {
            enabled && _isNetworkConnected.value -> "Modo ONLINE · GEMINI activado."
            enabled && !_isNetworkConnected.value -> "Online activado (sin red detectada ahora)."
            else -> "Modo OFFLINE LOCAL activo."
        }
    }

    fun setStrictShield(enabled: Boolean) {
        repo.prefs.setStrictPromptShield(enabled)
    }

    fun setPiiRedaction(enabled: Boolean) {
        repo.prefs.setPiiRedactionEnabled(enabled)
    }

    fun setAutoCacheOnline(enabled: Boolean) {
        repo.prefs.setAutoCacheOnlineAnswers(enabled)
        _statusToast.value = if (enabled) {
            "Auto-guardado Online → Offline activado."
        } else {
            "Auto-guardado Online → Offline desactivado."
        }
    }

    fun runSafetyTest(sample: String) {
        viewModelScope.launch {
            _lastSafetyTest.value = repo.runSafetySandboxTest(sample)
        }
    }

    suspend fun exportMemoryJson(): String = repo.exportLocalMemoryJson()

    fun importMemoryJson(rawJson: String) {
        viewModelScope.launch {
            val res = repo.importLocalMemoryJson(rawJson)
            res.onSuccess { (added, merged, tools) ->
                val toolMsg = if (tools > 0) ", +$tools herramientas" else ""
                _statusToast.value = "Respaldo importado: +$added fichas, $merged fusionadas$toolMsg."
            }.onFailure { err ->
                _statusToast.value = "Error al importar JSON: ${err.localizedMessage ?: "formato inválido"}"
            }
        }
    }

    fun wipeMemory() {
        viewModelScope.launch {
            repo.wipeAndReseedMemory()
            _statusToast.value = "Memoria local reinicializada con el núcleo semilla."
        }
    }

    fun showNotice(message: String) {
        _statusToast.value = message
    }

    fun clearToast() {
        _statusToast.value = null
    }
}
