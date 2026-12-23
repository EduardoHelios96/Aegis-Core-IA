package com.example.viewmodel

import android.app.Application
import android.net.Uri
import android.util.Log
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
import com.example.data.model.EpisodicCategory
import com.example.data.model.EpisodicMemoryUi
import com.example.data.model.ExecutionMode
import com.example.data.model.InlineActionType
import com.example.data.model.KnowledgeArticleUi
import com.example.data.model.KnowledgeCategory
import com.example.data.model.KnowledgeLearnUiState
import com.example.data.model.KnowledgeSourceFilter
import com.example.data.model.KnowledgeStats
import com.example.data.model.MacroDefinitionUi
import com.example.data.model.PendingSyncTaskUi
import com.example.data.model.PermissionMode
import com.example.data.model.QueryEngineMode
import com.example.data.model.ResourceConfig
import com.example.data.model.ResourceProfile
import com.example.data.model.ResourceTelemetry
import com.example.data.model.SafetyEvaluation
import com.example.data.model.SyncTaskKind
import com.example.data.model.ConstitutionRuleUi
import com.example.data.model.EvolutionProposalUi
import com.example.data.model.EvolutionStateUi
import com.example.data.model.KnowledgeSynapseUi
import com.example.data.model.ReflectionReportUi
import com.example.data.model.UserTwinProfileUi
import com.example.data.local.BackgroundLearningConfig
import com.example.data.repository.AegisRepository
import com.example.domain.evolution.BackgroundEvolutionScheduler
import com.example.domain.knowledge.CompressionUtil
import com.example.domain.knowledge.KnowledgeEvolutionEngine
import com.example.service.FloatingBubbleService
import com.example.ui.components.OrbState
import com.example.widget.AegisWidgetProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AegisViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = AegisRepository(application.applicationContext)

    /**
     * Todo trabajo en segundo plano pasa por aquí: una excepción en un
     * launch sin captura cierra la app aunque viewModelScope sea supervisor.
     * La cancelación se relanza; el resto se registra y se avisa en español
     * llano, sin detalle técnico crudo.
     */
    private fun launchSafe(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("AegisViewModel", "Error en tarea en segundo plano", e)
                _orbState.value = OrbState.ERROR
                _statusToast.value = "Uy, algo falló. Inténtalo de nuevo en un momento."
            }
        }
    }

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

    private val _selectedSourceFilter = MutableStateFlow(KnowledgeSourceFilter.ALL)
    val selectedSourceFilter: StateFlow<KnowledgeSourceFilter> = _selectedSourceFilter.asStateFlow()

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
    val queryEngineMode: StateFlow<QueryEngineMode> = repo.prefs.queryEngineMode
    val strictPromptShield: StateFlow<Boolean> = repo.prefs.strictPromptShield
    val piiRedactionEnabled: StateFlow<Boolean> = repo.prefs.piiRedactionEnabled
    val autoCacheOnlineAnswers: StateFlow<Boolean> = repo.prefs.autoCacheOnlineAnswers

    val savedResourceConfig: StateFlow<ResourceConfig> = repo.resourceGovernor.savedConfig
    val effectiveResourceConfig: StateFlow<ResourceConfig> = repo.resourceGovernor.effectiveConfig
    val resourceTelemetry: StateFlow<ResourceTelemetry> = repo.resourceGovernor.telemetry

    val devicePermissions: StateFlow<DevicePermissionsState> = combine(
        combine(
            repo.prefs.cameraAccessEnabled,
            repo.prefs.screenReadEnabled,
            repo.prefs.accessibilityControlEnabled
        ) { cam, screen, acc -> Triple(cam, screen, acc) },
        combine(
            repo.prefs.backgroundWakeWordEnabled,
            repo.prefs.toolForgeEnabled,
            repo.prefs.phoneActionsEnabled,
            repo.prefs.wakeWord
        ) { bgVoice, toolForge, phoneActions, wake ->
            listOf<Any>(bgVoice, toolForge, phoneActions, wake)
        }
    ) { (cam, screen, acc), extras ->
        DevicePermissionsState(
            cameraAccess = cam,
            screenRead = screen,
            accessibilityControl = acc,
            backgroundWakeWord = extras[0] as Boolean,
            toolForgeEnabled = extras[1] as Boolean,
            phoneActionsEnabled = extras[2] as Boolean,
            wakeWord = extras[3] as String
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

    val episodicMemories: StateFlow<List<EpisodicMemoryUi>> = repo.episodicMemoriesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val pendingSyncTasks: StateFlow<List<PendingSyncTaskUi>> = repo.pendingSyncTasksFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val macros: StateFlow<List<MacroDefinitionUi>> = repo.macrosFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _isDeltaSyncing = MutableStateFlow(false)
    val isDeltaSyncing: StateFlow<Boolean> = _isDeltaSyncing.asStateFlow()

    private val _deltaBannerDismissed = MutableStateFlow(false)
    val deltaBannerDismissed: StateFlow<Boolean> = _deltaBannerDismissed.asStateFlow()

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
        _selectedCategory,
        _selectedSourceFilter
    ) { all, query, cat, sourceFilter ->
        val categoryFiltered = if (cat == null) all else all.filter { it.category == cat }
        val sourceFiltered = when (sourceFilter) {
            KnowledgeSourceFilter.ALL -> categoryFiltered
            KnowledgeSourceFilter.SEED -> categoryFiltered.filter { it.sourceType == "SEED" && it.version == 1 }
            KnowledgeSourceFilter.LEARNED -> categoryFiltered.filter { it.sourceType != "SEED" }
            KnowledgeSourceFilter.MERGED -> categoryFiltered.filter { it.version > 1 }
        }
        if (query.isBlank()) {
            sourceFiltered
        } else {
            val sanitized = KnowledgeEvolutionEngine.sanitizeSearchQuery(query)
            val qTokens = CompressionUtil.tokenize(sanitized).distinct().take(12)
            if (qTokens.isEmpty()) {
                emptyList()
            } else {
                val tokenRegexes = qTokens.map { Regex("\\b${Regex.escape(it)}\\b") }
                sourceFiltered.mapNotNull { art ->
                    val haystack = CompressionUtil.normalizeText(
                        "${art.title} ${art.summary} ${art.tags.joinToString(" ")} ${art.fullText}"
                    )
                    val titleNorm = CompressionUtil.normalizeText(art.title)
                    val titleHits = tokenRegexes.count { it.containsMatchIn(titleNorm) }
                    val bodyHits = tokenRegexes.count { it.containsMatchIn(haystack) }
                    val score = (titleHits * 3.5) + (bodyHits * 1.4)
                    if (bodyHits > 0 || titleHits > 0) art.copy(relevanceScore = score) else null
                }.sortedByDescending { it.relevanceScore }
            }
        }
    }.flowOn(Dispatchers.Default).stateIn(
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

    val evolutionState: StateFlow<EvolutionStateUi> = repo.evolutionStateFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = EvolutionStateUi()
    )

    val userTwin: StateFlow<UserTwinProfileUi> = repo.userTwinFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = UserTwinProfileUi()
    )

    val constitutionRules: StateFlow<List<ConstitutionRuleUi>> = repo.constitutionRulesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val knowledgeSynapses: StateFlow<List<KnowledgeSynapseUi>> = repo.synapsesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val evolutionProposals: StateFlow<List<EvolutionProposalUi>> = repo.proposalsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val lastReflectionReport: StateFlow<ReflectionReportUi?> = repo.lastReflectionReportFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null
    )

    private val _isConsolidating = MutableStateFlow(false)
    val isConsolidating: StateFlow<Boolean> = _isConsolidating.asStateFlow()

    val backgroundLearningConfig: StateFlow<BackgroundLearningConfig> = repo.backgroundLearningPrefs.config

    val isBackgroundEvolutionRunning: StateFlow<Boolean> =
        BackgroundEvolutionScheduler.observeActiveState(application.applicationContext)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = false
            )

    private val _isForegroundEvolving = MutableStateFlow(false)
    val isForegroundEvolving: StateFlow<Boolean> = _isForegroundEvolving.asStateFlow()

    init {
        launchSafe {
            try {
                repo.levelUpEvents.collect { evt ->
                    _statusToast.value = "EVOLUCIÓN: ¡Aegis alcanzó ${evt.newStageName}! (${evt.xpTotal} XP)"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("AegisViewModel", "Error observando eventos de evolución", e)
            }
        }
        launchSafe {
            try {
                isBackgroundEvolutionRunning.collect { running ->
                    if (!running) repo.backgroundLearningPrefs.refresh()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("AegisViewModel", "Error observando la evolución en segundo plano", e)
            }
        }
        launchSafe {
            try {
                repo.initializeIfNeeded()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("AegisViewModel", "Error al inicializar Aegis", e)
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _selectedTab.value = tab
        _isNetworkConnected.value = repo.isNetworkAvailable()
        if (tab == AppTab.SECURITY) {
            repo.resourceGovernor.refreshTelemetry()
        }
    }

    // --- Resource Governor Controls ---
    fun setResourceProfile(profile: ResourceProfile) {
        repo.resourceGovernor.setProfile(profile)
        val eff = repo.resourceGovernor.effectiveConfig.value
        val msg = if (repo.resourceGovernor.isLowBatteryEcoTriggered() && profile != ResourceProfile.ECO) {
            "Perfil ${profile.label} guardado (auto-ECO activo por batería ≤ 20%)."
        } else {
            "Perfil de recursos: ${eff.profile.label} (${eff.maxWorkerThreads} hilo(s) · ${eff.orbQuality.label})."
        }
        _statusToast.value = msg
    }

    fun updateCustomResourceConfig(transform: (ResourceConfig) -> ResourceConfig) {
        repo.resourceGovernor.updateCustomConfig(transform)
    }

    fun refreshResourceTelemetry() {
        repo.resourceGovernor.refreshTelemetry()
    }

    fun setInPipOrBackground(active: Boolean) {
        repo.resourceGovernor.setInPipOrBackground(active)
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
        if (text.isBlank()) return
        if (text.length > 8000) {
            _statusToast.value = "Ese mensaje es demasiado largo. Adjúntalo como archivo o divídelo en partes."
            return
        }
        if (_isAgentBusy.value) {
            _statusToast.value = "Espera a que termine la respuesta anterior."
            return
        }
        // Marcar ocupado ya, no dentro de la corrutina: dos toques rápidos
        // lanzaban dos turnos a la vez con acciones duplicadas.
        _isAgentBusy.value = true
        if (speakInLive) _liveUserSubtitle.value = text
        launchSafe {
            _orbState.value = OrbState.THINKING
            try {
                _isNetworkConnected.value = repo.isNetworkAvailable()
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
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Nunca propagar: un fallo al responder no debe tumbar la app.
                Log.e("AegisViewModel", "Error al enviar el mensaje", e)
                _orbState.value = OrbState.ERROR
                _statusToast.value =
                    "Uy, algo falló al responderte. Inténtalo de nuevo en un momento."
            } finally {
                _isAgentBusy.value = false
            }
        }
    }

    fun attachOfflineFile(uri: Uri) {
        if (_isAgentBusy.value) {
            _statusToast.value = "Espera a que termine lo que estoy haciendo."
            return
        }
        _isAgentBusy.value = true
        launchSafe {
            _orbState.value = OrbState.EXECUTING
            try {
                val res = repo.attachAndAnalyzeOfflineFile(uri)
                res.onSuccess {
                    _statusToast.value = "Archivo leído offline: ${it.fileName}"
                    _orbState.value = OrbState.IDLE
                }.onFailure {
                    _statusToast.value = "No pude leer ese archivo. Prueba con otro formato."
                    _orbState.value = OrbState.ERROR
                }
            } finally {
                _isAgentBusy.value = false
            }
        }
    }

    fun saveFileToBrain(file: AttachedFileSummary) {
        launchSafe {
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
                launchSafe {
                    val json = repo.exportLocalMemoryJson()
                    val cm = getApplication<Application>().getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("Aegis Core Cerebro JSON", json))
                    _statusToast.value = "Respaldo copiado al portapapeles (${json.length} caracteres). Pégalo solo donde confíes: lleva tus notas y recuerdos."
                }
            }
            InlineActionType.OPEN_NOTES -> {
                sendMessage("Mis notas")
            }
            InlineActionType.OPEN_GLOSSARY -> {
                sendMessage("Glosario")
            }
            InlineActionType.QUEUE_FOR_ONLINE -> {
                val raw = action.payload
                val parts = raw.split("|", limit = 3)
                val kind = SyncTaskKind.fromString(parts.getOrNull(0).orEmpty())
                val prompt = parts.getOrNull(1).orEmpty().ifBlank { raw }
                val ctx = parts.getOrNull(2).orEmpty()
                enqueueSyncTask(prompt, kind, ctx)
            }
            InlineActionType.OPEN_MACROS -> {
                selectTab(AppTab.AGENT)
            }
            InlineActionType.ENABLE_ONLINE_AND_LEARN -> {
                if (airGappedMode.value) {
                    _statusToast.value = "Desactiva primero el aislamiento total en Seguridad."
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
                    _statusToast.value = "Desactiva primero el aislamiento total en Seguridad."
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
                    _statusToast.value = "Desactiva primero el aislamiento total en Seguridad."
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
                    _statusToast.value = "Desactiva primero el aislamiento total en Seguridad."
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
        launchSafe {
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
        launchSafe {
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
        launchSafe {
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

    fun setPhoneActionsPermission(enabled: Boolean) {
        if (enabled && airGappedMode.value) {
            _statusToast.value = "Desactiva primero el aislamiento total en Seguridad."
            return
        }
        repo.prefs.setPhoneActionsEnabled(enabled)
        _statusToast.value = if (enabled) {
            "Acciones del teléfono activadas (llamadas/SMS/correo piden confirmación)."
        } else {
            "Acciones del teléfono desactivadas."
        }
    }

    fun resolvePhoneAction(message: ChatMessageUi, approve: Boolean) {
        launchSafe {
            val res = repo.resolvePhoneAction(message, approve)
            res.onSuccess { msg ->
                _statusToast.value = msg
            }.onFailure { err ->
                _statusToast.value = err.localizedMessage ?: "No se pudo ejecutar la acción."
            }
        }
    }

    fun resolveToolProposal(message: ChatMessageUi, approve: Boolean) {
        launchSafe {
            val res = repo.resolveToolProposal(message, approve)
            res.onSuccess { msg ->
                _statusToast.value = msg
            }.onFailure { err ->
                _statusToast.value = err.localizedMessage ?: "No se pudo guardar la herramienta."
            }
        }
    }

    fun resolveEvolutionSearch(message: ChatMessageUi, approve: Boolean) {
        launchSafe {
            val res = repo.resolveEvolutionSearch(message, approve)
            res.onSuccess { msg ->
                _statusToast.value = msg
            }.onFailure { err ->
                _statusToast.value = err.localizedMessage ?: "No se pudo resolver la búsqueda."
            }
            repo.backgroundLearningPrefs.refresh()
        }
    }

    fun deleteCustomTool(id: String) {
        launchSafe {
            repo.deleteCustomTool(id)
            _statusToast.value = "Herramienta propia eliminada."
        }
    }

    fun recordCustomToolUsage(id: String) {
        launchSafe {
            repo.recordCustomToolUsage(id)
        }
    }

    fun setWakeWord(word: String) {
        repo.prefs.setWakeWord(word)
    }

    fun resolveHitl(message: ChatMessageUi, approve: Boolean) {
        launchSafe {
            repo.resolveHitlAction(message, approve)
        }
    }

    fun resolvePermissionChange(message: ChatMessageUi, approve: Boolean) {
        launchSafe {
            repo.resolvePermissionChange(message, approve)
            _statusToast.value = "Decisión registrada; el resultado quedó en el chat."
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectCategory(category: KnowledgeCategory?) {
        _selectedCategory.value = category
    }

    fun selectSourceFilter(filter: KnowledgeSourceFilter) {
        _selectedSourceFilter.value = filter
    }

    fun learnFromSource(source: String, category: KnowledgeCategory?) {
        if (source.isBlank()) {
            _statusToast.value = "Escribe un tema o pega un enlace primero."
            return
        }
        if (_learnState.value is KnowledgeLearnUiState.Processing) {
            _statusToast.value = "Ya estoy aprendiendo una fuente; espera a que termine."
            return
        }
        _isNetworkConnected.value = repo.isNetworkAvailable()
        launchSafe {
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
                    KnowledgeLearnUiState.Error(
                        it.localizedMessage?.takeIf { msg -> msg.isNotBlank() && !msg.startsWith("[") }
                            ?: "No se pudo procesar la fuente."
                    )
                }
            )
        }
    }

    fun resetLearnState() {
        _learnState.value = KnowledgeLearnUiState.Idle
    }

    fun deleteArticle(id: Long) {
        launchSafe {
            repo.deleteArticle(id)
            _statusToast.value = "Ficha eliminada del índice local."
        }
    }

    fun setConnectorConnected(type: ConnectorType, connected: Boolean) {
        launchSafe {
            repo.connectorsManager.setConnected(type, connected)
        }
    }

    fun setConnectorPermission(type: ConnectorType, mode: PermissionMode) {
        launchSafe {
            repo.connectorsManager.setPermissionMode(type, mode)
            _statusToast.value = "${type.displayName}: ${mode.displayName}"
        }
    }

    fun testConnectorRead(type: ConnectorType) {
        launchSafe {
            val res = repo.connectorsManager.executeRead(type, "Verificación rápida de lectura")
            _statusToast.value = res.message
        }
    }

    fun testConnectorWriteBlockedOrHitl(type: ConnectorType) {
        launchSafe {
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
        if (enabled) {
            repo.backgroundLearningPrefs.forceDisableForAirGap()
            FloatingBubbleService.stop(getApplication())
        }
        repo.syncBackgroundEvolutionSchedule()
        AegisWidgetProvider.syncModeAndRefresh(
            context = getApplication(),
            engineLabel = if (enabled) "AIR-GAP" else repo.prefs.queryEngineMode.value.label,
            isAirGap = enabled
        )
        _isNetworkConnected.value = repo.isNetworkAvailable()
        _statusToast.value = if (enabled) {
            "Aislamiento total activado: red, burbuja y acciones bloqueadas."
        } else {
            "Aislamiento total desactivado: el modo en línea vuelve a estar disponible."
        }
    }

    fun setQueryEngineMode(mode: QueryEngineMode) {
        _isNetworkConnected.value = repo.isNetworkAvailable()
        if (airGappedMode.value && mode != QueryEngineMode.OFFLINE) {
            _statusToast.value = "Aislamiento total activo. Desactívalo en Seguridad para salir a la red."
            return
        }
        repo.prefs.setQueryEngineMode(mode)
        AegisWidgetProvider.syncModeAndRefresh(
            context = getApplication(),
            engineLabel = mode.label,
            isAirGap = airGappedMode.value
        )
        if (mode == QueryEngineMode.AUTO || mode == QueryEngineMode.GEMINI) {
            _deltaBannerDismissed.value = false
        }
        _statusToast.value = when (mode) {
            QueryEngineMode.AUTO -> "Motor AUTO activo: Local → Gemini → Wikipedia → DuckDuckGo."
            QueryEngineMode.GEMINI -> if (_isNetworkConnected.value) "Motor GEMINI activo." else "GEMINI seleccionado (sin red detectada)."
            QueryEngineMode.WIKIPEDIA -> "Motor WIKIPEDIA activo (sin cuota Gemini)."
            QueryEngineMode.DUCKDUCKGO -> "Motor DUCKDUCKGO activo (sin cuota Gemini)."
            QueryEngineMode.ARXIV -> "Motor arXiv activo (artículos científicos)."
            QueryEngineMode.OFFLINE -> "Motor sin conexión activo (solo tu teléfono)."
        }
    }

    fun setPreferOnline(enabled: Boolean) {
        _isNetworkConnected.value = repo.isNetworkAvailable()
        if (enabled && airGappedMode.value) {
            _statusToast.value = "Desactiva primero el aislamiento total en Seguridad."
            return
        }
        repo.prefs.setPreferOnlineGemini(enabled)
        if (enabled) {
            if (repo.prefs.queryEngineMode.value == QueryEngineMode.OFFLINE) {
                repo.prefs.setQueryEngineMode(QueryEngineMode.AUTO)
            }
            _deltaBannerDismissed.value = false
        } else {
            repo.prefs.setQueryEngineMode(QueryEngineMode.OFFLINE)
        }
        AegisWidgetProvider.syncModeAndRefresh(
            context = getApplication(),
            engineLabel = repo.prefs.queryEngineMode.value.label,
            isAirGap = airGappedMode.value
        )
        _statusToast.value = when {
            enabled && _isNetworkConnected.value -> "Modo ONLINE · ${repo.prefs.queryEngineMode.value.label} activo."
            enabled && !_isNetworkConnected.value -> "Online activado (sin red detectada ahora)."
            else -> "Modo sin conexión activo."
        }
    }

    // --- Episodic Memory actions ---
    fun addEpisodicMemory(factText: String, category: EpisodicCategory, keyLabel: String = "") {
        if (factText.isBlank()) return
        launchSafe {
            repo.saveEpisodicMemory(factText, category, keyLabel.ifBlank { null })
            _statusToast.value = "Recuerdo guardado en memoria episódica."
        }
    }

    fun updateEpisodicMemory(memory: EpisodicMemoryUi) {
        if (memory.factText.isBlank()) return
        launchSafe {
            repo.updateEpisodicMemory(memory)
            _statusToast.value = "Recuerdo actualizado."
        }
    }

    fun deleteEpisodicMemory(id: Long) {
        launchSafe {
            repo.deleteEpisodicMemory(id)
            _statusToast.value = "Recuerdo eliminado."
        }
    }

    // --- Delta Sync Queue actions ---
    fun enqueueSyncTask(prompt: String, kind: SyncTaskKind, contextText: String = "") {
        if (prompt.isBlank()) return
        launchSafe {
            repo.enqueuePendingSync(prompt, kind, contextText)
            _deltaBannerDismissed.value = false
            _statusToast.value = "Guardado en cola para cuando estés Online."
        }
    }

    fun deleteSyncTask(id: Long) {
        launchSafe {
            repo.deleteSyncTask(id)
            _statusToast.value = "Tarea quitada de la cola."
        }
    }

    fun dismissDeltaBanner() {
        _deltaBannerDismissed.value = true
    }

    fun processPendingSyncQueue() {
        if (_isDeltaSyncing.value) return
        _isDeltaSyncing.value = true
        _isNetworkConnected.value = repo.isNetworkAvailable()
        launchSafe {
            _orbState.value = OrbState.EXECUTING
            try {
                val res = repo.processPendingSyncQueue()
                res.onSuccess { (ok, fail) ->
                    _statusToast.value = if (ok == 0 && fail == 0) {
                        "No hay tareas pendientes en la cola."
                    } else {
                        "Cola en línea: $ok completada(s)${if (fail > 0) ", $fail con error" else ""}."
                    }
                    _orbState.value = OrbState.IDLE
                }.onFailure { err ->
                    _statusToast.value = err.localizedMessage ?: "No se pudo procesar la cola."
                    _orbState.value = OrbState.ERROR
                }
            } finally {
                _isDeltaSyncing.value = false
            }
        }
    }

    // --- One-Tap Macros actions ---
    fun saveMacro(macro: MacroDefinitionUi) {
        if (macro.name.isBlank()) return
        launchSafe {
            repo.saveMacro(macro)
            _statusToast.value = "Macro «${macro.name}» guardada."
        }
    }

    fun deleteMacro(id: String) {
        launchSafe {
            repo.deleteMacro(id)
            _statusToast.value = "Macro eliminada."
        }
    }

    fun executeMacro(macro: MacroDefinitionUi) {
        launchSafe {
            _orbState.value = OrbState.EXECUTING
            try {
                val summary = repo.executeMacro(macro) {
                    _isNetworkConnected.value = repo.isNetworkAvailable()
                }
                _statusToast.value = summary
                selectTab(AppTab.AGENT)
            } finally {
                _orbState.value = OrbState.IDLE
            }
        }
    }

    // --- One-Tap Panic Button: AIR-GAP TOTAL ---
    fun activateAirGapTotal() {
        _isCameraHudActive.value = false
        _isScreenHudActive.value = false
        _orbState.value = OrbState.IDLE
        launchSafe {
            repo.activateAirGapTotal()
            repo.backgroundLearningPrefs.refresh()
            _isNetworkConnected.value = repo.isNetworkAvailable()
            _statusToast.value = "AIR-GAP TOTAL activado: todo aislado y bloqueado."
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
        launchSafe {
            _lastSafetyTest.value = repo.runSafetySandboxTest(sample)
        }
    }

    suspend fun exportMemoryJson(): String = repo.exportLocalMemoryJson()

    fun importMemoryJson(rawJson: String) {
        launchSafe {
            val res = repo.importLocalMemoryJson(rawJson)
            res.onSuccess { (added, merged, tools) ->
                val toolMsg = if (tools > 0) ", +$tools herramientas" else ""
                _statusToast.value = "Respaldo importado: +$added fichas, $merged fusionadas$toolMsg."
            }.onFailure { err ->
                _statusToast.value = "No pude importar ese respaldo. Revisa que sea el archivo correcto."
            }
        }
    }

    fun wipeMemory() {
        launchSafe {
            repo.wipeAndReseedMemory()
            _statusToast.value = "Memoria local reinicializada con el núcleo semilla."
        }
    }

    // --- Evolutionary Companion Actions ---
    fun submitMessageFeedback(message: ChatMessageUi, feedback: Int) {
        if (feedback.coerceIn(-1, 1) == message.userFeedback) return
        launchSafe {
            repo.submitMessageFeedback(message, feedback)
            _statusToast.value = when {
                feedback > 0 -> "👍 Gracias, lo tengo en cuenta."
                feedback < 0 -> "👎 Registrado; intentaré hacerlo mejor."
                else -> "Valoración retirada."
            }
        }
    }

    fun saveUserTwin(profile: UserTwinProfileUi) {
        launchSafe {
            repo.saveUserTwinProfile(profile)
            _statusToast.value = "Tu perfil quedó actualizado en tu teléfono."
        }
    }

    fun resetUserTwin() {
        launchSafe {
            repo.resetUserTwinProfile()
            _statusToast.value = "Tu perfil volvió a los valores base."
        }
    }

    fun addConstitutionRule(text: String) {
        launchSafe {
            repo.addConstitutionRule(text)
                .onSuccess { _statusToast.value = "Regla constitucional añadida con prioridad máxima." }
                .onFailure { err -> _statusToast.value = err.localizedMessage ?: "No se pudo añadir la regla." }
        }
    }

    fun updateConstitutionRule(rule: ConstitutionRuleUi, newText: String) {
        launchSafe {
            repo.updateConstitutionRule(rule, newText)
                .onSuccess { _statusToast.value = "Regla constitucional actualizada." }
                .onFailure { err -> _statusToast.value = err.localizedMessage ?: "No se pudo actualizar." }
        }
    }

    fun toggleConstitutionRule(rule: ConstitutionRuleUi, enabled: Boolean) {
        launchSafe {
            if (rule.isCore && !enabled) {
                _statusToast.value = "Las reglas base de la Constitución Aegis están protegidas."
                return@launchSafe
            }
            repo.toggleConstitutionRule(rule, enabled)
        }
    }

    fun deleteCustomConstitutionRule(ruleId: String) {
        launchSafe {
            repo.deleteCustomConstitutionRule(ruleId)
            _statusToast.value = "Regla personalizada eliminada."
        }
    }

    fun consolidateMind() {
        if (_isConsolidating.value) return
        _isConsolidating.value = true
        launchSafe {
            try {
                val report = repo.runMindConsolidation(messages.value)
                _statusToast.value = "Mente consolidada (+40 XP): ${report.synapsesCreated} sinapsis · ${report.proposalsCreated} propuestas."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("AegisViewModel", "Error en auto-reflexión", e)
                _statusToast.value = "No pude completar la revisión interna ahora mismo."
            } finally {
                _isConsolidating.value = false
            }
        }
    }

    fun approveProposal(proposalId: String) {
        launchSafe {
            repo.approveEvolutionProposal(proposalId)
                .onSuccess { msg -> _statusToast.value = msg }
                .onFailure { err -> _statusToast.value = err.localizedMessage ?: "No se pudo aprobar la propuesta." }
        }
    }

    fun rejectProposal(proposalId: String) {
        launchSafe {
            repo.rejectEvolutionProposal(proposalId)
            _statusToast.value = "Propuesta rechazada."
        }
    }

    fun rollbackProposal(proposalId: String) {
        launchSafe {
            repo.rollbackEvolutionProposal(proposalId)
                .onSuccess { msg -> _statusToast.value = msg }
                .onFailure { err -> _statusToast.value = err.localizedMessage ?: "No se pudo revertir." }
        }
    }

    // --- Autonomous Background Evolution (WorkManager) ---
    fun setBackgroundLearningEnabled(enabled: Boolean) {
        if (enabled && airGappedMode.value) {
            _statusToast.value = "Desactiva primero el aislamiento total en Seguridad."
            return
        }
        repo.backgroundLearningPrefs.setEnabled(enabled)
        repo.syncBackgroundEvolutionSchedule()
        _statusToast.value = if (enabled) {
            "Auto-Evolución en segundo plano activada (cada ${repo.backgroundLearningPrefs.current.intervalHours}h)."
        } else {
            "Auto-Evolución en segundo plano cancelada."
        }
    }

    fun setSelfLearningEnabled(enabled: Boolean) {
        repo.backgroundLearningPrefs.setSelfLearningEnabled(enabled)
        repo.syncBackgroundEvolutionSchedule()
        _statusToast.value = if (enabled) {
            "Auto-aprendizaje activado. Online solo buscaré con tu permiso o si activas el segundo plano."
        } else {
            "Auto-aprendizaje apagado: no aprendo ni busco fuera."
        }
    }

    fun setBackgroundOnlyOnWifi(onlyWifi: Boolean) {
        repo.backgroundLearningPrefs.setOnlyOnWifi(onlyWifi)
        repo.syncBackgroundEvolutionSchedule()
    }

    fun setBackgroundPauseOnLowBattery(pause: Boolean) {
        repo.backgroundLearningPrefs.setPauseOnLowBattery(pause)
        repo.syncBackgroundEvolutionSchedule()
    }

    fun setBackgroundNotificationsEnabled(enabled: Boolean) {
        repo.backgroundLearningPrefs.setNotificationsEnabled(enabled)
    }

    fun setBackgroundIntervalHours(hours: Long) {
        repo.backgroundLearningPrefs.setIntervalHours(hours)
        repo.syncBackgroundEvolutionSchedule()
        _statusToast.value = "Intervalo de aprendizaje en segundo plano: cada ${repo.backgroundLearningPrefs.current.intervalHours} h."
    }

    fun addBackgroundFocusTopic(topic: String) {
        val added = repo.backgroundLearningPrefs.addFocusTopic(topic)
        if (added) {
            _statusToast.value = "Tema prioritario añadido: ${topic.trim()}"
        } else {
            _statusToast.value = "Tema vacío o ya existente."
        }
    }

    fun removeBackgroundFocusTopic(topic: String) {
        repo.backgroundLearningPrefs.removeFocusTopic(topic)
    }

    fun triggerAutonomousEvolutionNow() {
        if (_isForegroundEvolving.value) return
        if (!backgroundLearningConfig.value.selfLearningEnabled) {
            _statusToast.value = "Auto-aprendizaje apagado: enciéndelo para aprender."
            return
        }
        if (airGappedMode.value) {
            _statusToast.value = "Bloqueado por el aislamiento total."
            return
        }
        if (queryEngineMode.value == QueryEngineMode.OFFLINE) {
            _statusToast.value = "Cambia el motor superior (Auto/Wikipedia/arXiv/DuckDuckGo)."
            return
        }
        if (effectiveResourceConfig.value.profile == ResourceProfile.ECO) {
            _statusToast.value = "Perfil ECO activo: cambia a BALANCEADO o TURBO para evolucionar."
            return
        }
        if (backgroundLearningConfig.value.backgroundLearningEnabled) {
            repo.enqueueBackgroundEvolutionNow()
            _statusToast.value = "Ciclo de Auto-Evolución encolado en WorkManager."
            return
        }
        _isForegroundEvolving.value = true
        launchSafe {
            try {
                val outcome = com.example.domain.evolution.AutonomousEvolutionRunner.runCycle(
                    context = getApplication<Application>().applicationContext,
                    triggerSource = "manual",
                    isManualOverride = true
                )
                repo.backgroundLearningPrefs.refresh()
                _statusToast.value = if (outcome.executed) {
                    "Auto-Evolución: ${outcome.summary}"
                } else {
                    outcome.skippedReason
                }
            } finally {
                _isForegroundEvolving.value = false
            }
        }
    }

    fun showNotice(message: String) {
        _statusToast.value = message
    }

    fun clearToast() {
        _statusToast.value = null
    }
}
