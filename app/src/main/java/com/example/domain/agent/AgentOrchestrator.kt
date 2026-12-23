package com.example.domain.agent

import com.example.data.model.AttachedFileSummary
import com.example.data.model.AuditDecision
import com.example.data.model.AuditOperation
import com.example.data.model.CapabilitiesCardSummary
import com.example.data.model.ChatInlineAction
import com.example.data.model.ConnectorType
import com.example.data.model.CustomToolDefinition
import com.example.data.model.ExecutionMode
import com.example.data.model.HarvestProgressSummary
import com.example.data.model.InlineActionType
import com.example.data.model.IntentType
import com.example.data.model.KnowledgeArticleUi
import com.example.data.model.LearnedCardSummary
import com.example.data.model.LocalUtilityCardSummary
import com.example.data.model.PendingCustomToolProposal
import com.example.data.model.PendingEvolutionSearch
import com.example.data.model.PendingPermissionChange
import com.example.data.model.PendingPhoneAction
import com.example.data.model.PendingWriteAction
import com.example.data.model.PermissionMode
import com.example.data.model.PlanStep
import com.example.data.model.PlanStepStatus
import com.example.data.model.EpisodicMemoryUi
import com.example.data.model.QueryEngineMode
import com.example.data.model.RagTelemetry
import com.example.domain.ai.CircuitState
import com.example.domain.ai.EngineCircuitBreaker
import com.example.domain.ai.GeminiEngine
import com.example.domain.ai.GeminiErrorDiagnostics
import com.example.domain.connectors.ConnectorsManager
import com.example.domain.device.DeviceActionKind
import com.example.domain.device.DeviceActionRequest
import com.example.domain.device.DeviceControlBridge
import com.example.domain.device.PhoneActionExecutionResult
import com.example.domain.device.PhoneActionRequest
import com.example.domain.knowledge.CompressionUtil
import com.example.domain.memory.EpisodicCommandRequest
import com.example.domain.memory.EpisodicMemoryEngine
import com.example.domain.security.SafetyEngine
import com.example.domain.tools.LocalToolRequest
import com.example.domain.tools.ToolForgeEngine
import com.example.domain.vector.HudTelemetryTracker
import com.example.domain.vector.SemanticResponseCache
import com.example.domain.web.PublicKnowledgeClient
import com.example.domain.web.WebKnowledgeResult
import java.util.UUID
import kotlin.math.roundToInt

data class AgentResponseEnvelope(
    val content: String,
    val engineBadge: String,
    val planSteps: List<PlanStep> = emptyList(),
    val sourcesCited: List<String> = emptyList(),
    val pendingAction: PendingWriteAction? = null,
    val safetyFlags: List<String> = emptyList(),
    val isSecurityBlocked: Boolean = false,
    val showEngineBadge: Boolean = true,
    val defaultPlanExpanded: Boolean = false,
    val compactSocial: Boolean = false,
    val inlineAction: ChatInlineAction? = null,
    val secondaryActions: List<ChatInlineAction> = emptyList(),
    val learnedCard: LearnedCardSummary? = null,
    val attachedFile: AttachedFileSummary? = null,
    val capabilitiesCard: CapabilitiesCardSummary? = null,
    val utilityCard: LocalUtilityCardSummary? = null,
    val pendingPermissionChange: PendingPermissionChange? = null,
    val harvestProgress: HarvestProgressSummary? = null,
    val pendingToolProposal: PendingCustomToolProposal? = null,
    val pendingEvolutionSearch: PendingEvolutionSearch? = null,
    val pendingPhoneAction: PendingPhoneAction? = null,
    val ragTelemetry: RagTelemetry? = null,
    val openLiveModeRequested: Boolean = false,
    val alreadyInsertedInChat: Boolean = false
)

class AgentOrchestrator(
    private val safetyEngine: SafetyEngine,
    private val connectorsManager: ConnectorsManager,
    private val geminiEngine: GeminiEngine,
    private val deviceControlBridge: DeviceControlBridge
) {
    suspend fun processUserGoal(
        rawInput: String,
        strictShield: Boolean,
        redactPii: Boolean,
        accessibilityPermissionEnabled: Boolean,
        toolForgeEnabled: Boolean,
        autoCacheOnlineAnswers: Boolean,
        getCurrentMode: () -> ExecutionMode,
        applyModeCommand: (ModeCommand) -> Pair<Boolean, String>,
        searchOfflineKnowledge: suspend (String) -> List<KnowledgeArticleUi>,
        learnFromSource: suspend (String) -> Result<LearnedCardSummary>,
        harvestTopicLive: suspend (String) -> HarvestProgressSummary,
        synthesizeCustomTool: suspend (String) -> Result<CustomToolDefinition>,
        findCustomToolByQuery: suspend (String) -> CustomToolDefinition?,
        autoCacheAnswer: suspend (String, String, String) -> Boolean,
        buildCapabilitiesSnapshot: suspend () -> CapabilitiesCardSummary,
        executeLocalTool: suspend (LocalToolRequest) -> AgentResponseEnvelope,
        getEpisodicMemories: suspend () -> List<EpisodicMemoryUi> = { emptyList() },
        executeEpisodicCommand: suspend (EpisodicCommandRequest) -> AgentResponseEnvelope = {
            AgentResponseEnvelope("Memoria episódica no disponible.", "Memoria")
        },
        maxRagChunks: Int = 5,
        maxOutputTokens: Int = 2048,
        maxContextChars: Int = 6000,
        pauseBackgroundLearning: Boolean = false,
        queryEngineMode: QueryEngineMode = QueryEngineMode.AUTO,
        hasNetworkConnection: Boolean = false,
        publicKnowledgeClient: PublicKnowledgeClient? = null,
        saveWebKnowledge: suspend (WebKnowledgeResult) -> Boolean = { false },
        runAutonomousEvolution: suspend () -> AgentResponseEnvelope = {
            AgentResponseEnvelope("Auto-evolución no configurada.", "Auto-Evolución", compactSocial = true)
        },
        executePhoneAction: suspend (PhoneActionRequest) -> PhoneActionExecutionResult = {
            PhoneActionExecutionResult(
                allowed = false,
                executed = false,
                message = "Ejecutor de acciones del teléfono no configurado.",
                badge = "No disponible"
            )
        },
        getRecentConversationHistory: suspend () -> String = { "" },
        semanticCache: SemanticResponseCache? = null,
        circuitBreaker: EngineCircuitBreaker? = null
    ): AgentResponseEnvelope {
        // 1) Guardrails check runs BEFORE any routing or external execution
        val safety = safetyEngine.evaluateInput(
            rawText = rawInput,
            strictShield = strictShield,
            redactPii = redactPii
        )
        if (!safety.isAllowed) {
            connectorsManager.logAudit(
                service = "SafetyEngine",
                operation = AuditOperation.SECURITY,
                decision = AuditDecision.BLOCKED,
                reason = if (safety.promptInjectionDetected) "Prompt Injection bloqueado" else "Contenido dañino bloqueado",
                detail = safety.reason
            )
            return AgentResponseEnvelope(
                content = "Solicitud bloqueada por seguridad local.\n${safety.reason}",
                engineBadge = "Seguridad",
                planSteps = listOf(
                    PlanStep(
                        index = 1,
                        title = "Revisión de seguridad del mensaje",
                        toolUsed = "SafetyEngine",
                        status = PlanStepStatus.BLOCKED,
                        detail = safety.reason
                    )
                ),
                safetyFlags = safety.flags,
                isSecurityBlocked = true,
                showEngineBadge = true,
                defaultPlanExpanded = false
            )
        }

        if (safety.piiCount > 0) {
            connectorsManager.logAudit(
                service = "SafetyEngine",
                operation = AuditOperation.SECURITY,
                decision = AuditDecision.SANITIZED,
                reason = "${safety.piiCount} dato(s) sensible(s) enmascarados",
                detail = "PII redactada antes de procesar o enviar contexto."
            )
        }

        // 2) Pre-RAG Intent Routing (Zero robotic database lookups on greetings or commands!)
        val routed = IntentRouter.route(rawInput)
        val initialMode = getCurrentMode()

        return when (routed.type) {
            IntentType.GREETING_SOCIAL -> AgentResponseEnvelope(
                content = routed.socialReply ?: "¡Hola! ¿En qué te ayudo?",
                engineBadge = "",
                planSteps = emptyList(),
                safetyFlags = safety.flags,
                showEngineBadge = false,
                compactSocial = true
            )

            IntentType.HELP_CAPABILITIES -> {
                val snapshot = buildCapabilitiesSnapshot()
                AgentResponseEnvelope(
                    content = "Esto es lo que puedo hacer ahora mismo, según tus ajustes actuales:",
                    engineBadge = "CAPACIDADES",
                    planSteps = emptyList(),
                    safetyFlags = safety.flags,
                    showEngineBadge = true,
                    capabilitiesCard = snapshot,
                    inlineAction = ChatInlineAction(
                        type = InlineActionType.OPEN_TAB_SECURITY,
                        label = "Ver permisos"
                    ),
                    secondaryActions = listOf(
                        ChatInlineAction(
                            type = InlineActionType.OPEN_LIVE_MODE,
                            label = "Abrir Modo Live"
                        ),
                        ChatInlineAction(
                            type = InlineActionType.EXPORT_BRAIN,
                            label = "Exportar Cerebro"
                        )
                    )
                )
            }

            IntentType.EPISODIC_MEMORY -> {
                val cmd = routed.episodicCommand
                if (cmd == null) {
                    AgentResponseEnvelope(
                        content = "No pude interpretar la orden de memoria episódica.",
                        engineBadge = "Memoria Episódica",
                        compactSocial = true
                    )
                } else {
                    executeEpisodicCommand(cmd)
                }
            }

            IntentType.LOCAL_TOOL -> {
                val req = routed.localTool
                if (req == null) {
                    AgentResponseEnvelope(
                        content = "No pude interpretar la utilidad local solicitada.",
                        engineBadge = "Utilidad Local",
                        compactSocial = true
                    )
                } else {
                    executeLocalTool(req)
                }
            }

            IntentType.MODE_CONTROL -> {
                val cmd = routed.modeCommand ?: ModeCommand.ENABLE_OFFLINE
                val (ok, reply) = applyModeCommand(cmd)
                val updatedMode = getCurrentMode()
                connectorsManager.logAudit(
                    service = "Control de Modo",
                    operation = AuditOperation.SECURITY,
                    decision = if (ok) AuditDecision.ALLOWED else AuditDecision.BLOCKED,
                    reason = "Cambio de modo solicitado por chat",
                    detail = reply
                )
                AgentResponseEnvelope(
                    content = reply,
                    engineBadge = updatedMode.badgeLabel,
                    planSteps = emptyList(),
                    showEngineBadge = true,
                    compactSocial = true,
                    inlineAction = if (!ok && updatedMode == ExecutionMode.AIR_GAPPED) {
                        ChatInlineAction(
                            type = InlineActionType.OPEN_TAB_SECURITY,
                            label = "Ir a Seguridad"
                        )
                    } else null
                )
            }

            IntentType.DEVICE_CONTROL -> {
                val req = routed.deviceAction ?: DeviceActionRequest(
                    kind = DeviceActionKind.OPEN_LIVE_MODE,
                    target = "Live Mode",
                    rawCommand = rawInput
                )
                val phoneReq = req.phoneAction
                if (phoneReq != null) {
                    val exec = executePhoneAction(phoneReq)
                    AgentResponseEnvelope(
                        content = exec.message,
                        engineBadge = exec.badge,
                        planSteps = listOf(
                            PlanStep(
                                index = 1,
                                title = "Validar permiso «Permitir acciones del teléfono» y Constitución",
                                toolUsed = "PhoneActionExecutor",
                                status = when {
                                    !exec.allowed -> PlanStepStatus.BLOCKED
                                    exec.pendingConfirmation != null -> PlanStepStatus.AWAITING_APPROVAL
                                    exec.executed -> PlanStepStatus.COMPLETED
                                    else -> PlanStepStatus.BLOCKED
                                },
                                detail = exec.badge
                            )
                        ),
                        safetyFlags = safety.flags,
                        isSecurityBlocked = !exec.allowed,
                        pendingPhoneAction = exec.pendingConfirmation,
                        compactSocial = exec.executed && exec.pendingConfirmation == null,
                        inlineAction = if (!exec.allowed) {
                            ChatInlineAction(
                                type = InlineActionType.OPEN_TAB_SECURITY,
                                label = "Activar en Seguridad"
                            )
                        } else null
                    )
                } else {
                    val res = deviceControlBridge.execute(
                        request = req,
                        accessibilityPermissionEnabled = accessibilityPermissionEnabled
                    )
                    val openLive = req.kind == DeviceActionKind.OPEN_LIVE_MODE && res.allowed
                    AgentResponseEnvelope(
                        content = res.message,
                        engineBadge = if (res.allowed) res.simulatedNotice else "Permiso Bloqueado",
                        planSteps = if (req.kind == DeviceActionKind.OPEN_LIVE_MODE) emptyList() else listOf(
                            PlanStep(
                                index = 1,
                                title = "Verificar permiso de Accesibilidad",
                                toolUsed = "DeviceControlBridge",
                                status = if (res.allowed) PlanStepStatus.COMPLETED else PlanStepStatus.BLOCKED,
                                detail = res.simulatedNotice
                            )
                        ),
                        safetyFlags = safety.flags,
                        isSecurityBlocked = !res.allowed,
                        compactSocial = openLive,
                        openLiveModeRequested = openLive,
                        inlineAction = when {
                            !res.allowed -> ChatInlineAction(
                                type = InlineActionType.OPEN_TAB_SECURITY,
                                label = "Ver en Seguridad"
                            )
                            openLive -> ChatInlineAction(
                                type = InlineActionType.OPEN_LIVE_MODE,
                                label = "Abrir Modo Live"
                            )
                            else -> null
                        }
                    )
                }
            }

            IntentType.LEARN_KNOWLEDGE -> handleLearnKnowledge(
                topic = routed.learnTopic.orEmpty().ifBlank { safety.sanitizedText },
                isUrl = routed.isUrl,
                sourceUrl = routed.sourceUrl,
                autoSwitchOnline = routed.autoSwitchOnlineBeforeLearn,
                safetyFlags = safety.flags,
                queryEngineMode = queryEngineMode,
                hasNetworkConnection = hasNetworkConnection,
                pauseBackgroundLearning = pauseBackgroundLearning,
                getCurrentMode = getCurrentMode,
                applyModeCommand = applyModeCommand,
                learnFromSource = learnFromSource,
                publicKnowledgeClient = publicKnowledgeClient,
                saveWebKnowledge = saveWebKnowledge,
                circuitBreaker = circuitBreaker
            )

            IntentType.HARVEST_KNOWLEDGE -> handleHarvestKnowledge(
                topic = routed.learnTopic.orEmpty().ifBlank { safety.sanitizedText },
                autoSwitchOnline = routed.autoSwitchOnlineBeforeLearn,
                safetyFlags = safety.flags,
                getCurrentMode = getCurrentMode,
                applyModeCommand = applyModeCommand,
                harvestTopicLive = harvestTopicLive
            )

            IntentType.AUTONOMOUS_EVOLVE -> runAutonomousEvolution()

            IntentType.CREATE_TOOL -> handleCreateTool(
                requestText = routed.cleanQuery.ifBlank { safety.sanitizedText },
                autoSwitchOnline = routed.autoSwitchOnlineBeforeLearn,
                toolForgeEnabled = toolForgeEnabled,
                safetyFlags = safety.flags,
                getCurrentMode = getCurrentMode,
                applyModeCommand = applyModeCommand,
                synthesizeCustomTool = synthesizeCustomTool
            )

            IntentType.RUN_CUSTOM_TOOL -> {
                val matched = findCustomToolByQuery(routed.cleanQuery.ifBlank { rawInput })
                if (matched != null) {
                    val previewCard = ToolForgeEngine.execute(matched, emptyMap())
                    AgentResponseEnvelope(
                        content = "Herramienta propia **${matched.name}** lista (ejecutada con valores por defecto). Puedes editar los valores en **Cerebro → Herramientas Propias**.",
                        engineBadge = "ToolForge · Offline",
                        utilityCard = previewCard,
                        inlineAction = ChatInlineAction(InlineActionType.OPEN_CUSTOM_TOOLS, "Abrir Herramientas Propias"),
                        compactSocial = true
                    )
                } else {
                    AgentResponseEnvelope(
                        content = "No encontré esa herramienta propia todavía. Puedes ver o crear herramientas en **Cerebro → Herramientas Propias**.",
                        engineBadge = "ToolForge · Offline",
                        inlineAction = ChatInlineAction(InlineActionType.OPEN_CUSTOM_TOOLS, "Ver Herramientas Propias"),
                        compactSocial = true
                    )
                }
            }

            IntentType.CONNECTOR_ACTION -> handleConnectorAction(
                connector = routed.connectorType ?: ConnectorType.GMAIL,
                op = routed.connectorOp ?: ConnectorOpType.STATUS,
                rawInput = rawInput,
                sanitizedText = safety.sanitizedText,
                piiCount = safety.piiCount,
                safetyFlags = safety.flags
            )

            IntentType.ENCYCLOPEDIA_QUERY -> {
                val matchedCustomTool = if (routed.needsConversationMemory) {
                    null
                } else {
                    findCustomToolByQuery(routed.cleanQuery.ifBlank { rawInput })
                }
                if (matchedCustomTool != null && !routed.asksForRelated) {
                    val resultCard = ToolForgeEngine.execute(matchedCustomTool, emptyMap())
                    AgentResponseEnvelope(
                        content = "Encontré tu herramienta propia **${matchedCustomTool.name}** y la ejecuté offline con sus valores base:",
                        engineBadge = "ToolForge · Offline",
                        utilityCard = resultCard,
                        inlineAction = ChatInlineAction(InlineActionType.OPEN_CUSTOM_TOOLS, "Abrir en Herramientas Propias"),
                        compactSocial = true
                    )
                } else {
                    val memories = getEpisodicMemories()
                    val recentHistory = getRecentConversationHistory()
                    handleEncyclopediaQuery(
                        query = routed.cleanQuery.ifBlank { safety.sanitizedText },
                        sanitizedText = safety.sanitizedText,
                        asksForRelated = routed.asksForRelated,
                        needsConversationMemory = routed.needsConversationMemory,
                        conversationHistoryContext = recentHistory,
                        currentMode = initialMode,
                        queryEngineMode = queryEngineMode,
                        hasNetworkConnection = hasNetworkConnection,
                        autoCacheOnlineAnswers = autoCacheOnlineAnswers,
                        pauseBackgroundLearning = pauseBackgroundLearning,
                        maxRagChunks = maxRagChunks,
                        maxOutputTokens = maxOutputTokens,
                        maxContextChars = maxContextChars,
                        safetyFlags = safety.flags,
                        episodicMemories = memories,
                        searchOfflineKnowledge = searchOfflineKnowledge,
                        autoCacheAnswer = autoCacheAnswer,
                        publicKnowledgeClient = publicKnowledgeClient,
                        saveWebKnowledge = saveWebKnowledge,
                        semanticCache = semanticCache,
                        circuitBreaker = circuitBreaker
                    )
                }
            }
        }
    }

    private suspend fun handleCreateTool(
        requestText: String,
        autoSwitchOnline: Boolean,
        toolForgeEnabled: Boolean,
        safetyFlags: List<String>,
        getCurrentMode: () -> ExecutionMode,
        applyModeCommand: (ModeCommand) -> Pair<Boolean, String>,
        synthesizeCustomTool: suspend (String) -> Result<CustomToolDefinition>
    ): AgentResponseEnvelope {
        // Step 1: Strictly enforce explicit `Auto-generar herramientas` permission (OFF by default)
        if (!toolForgeEnabled) {
            connectorsManager.logAudit(
                service = "ToolForge",
                operation = AuditOperation.SECURITY,
                decision = AuditDecision.BLOCKED,
                reason = "Permiso Auto-generar herramientas en OFF",
                detail = "Creación solicitada desde el chat (texto omitido en auditoría)."
            )
            return AgentResponseEnvelope(
                content = "La creación de herramientas propias está bloqueada porque el permiso **Auto-generar herramientas** está desactivado.\nActívalo primero en Seguridad si quieres diseñar una.",
                engineBadge = "ToolForge · Bloqueado",
                safetyFlags = safetyFlags,
                isSecurityBlocked = true,
                inlineAction = ChatInlineAction(
                    type = InlineActionType.ENABLE_TOOL_FORGE,
                    label = "Activar permiso",
                    payload = requestText
                ),
                secondaryActions = listOf(
                    ChatInlineAction(InlineActionType.OPEN_TAB_SECURITY, "Ir a Seguridad")
                )
            )
        }

        // Step 2: Check Air-Gapped & Online status
        var mode = getCurrentMode()
        if (mode == ExecutionMode.AIR_GAPPED) {
            return AgentResponseEnvelope(
                content = "El **aislamiento total** está activo. Desactívalo en Seguridad para que pueda diseñar esta herramienta en línea.",
                engineBadge = ExecutionMode.AIR_GAPPED.badgeLabel,
                safetyFlags = safetyFlags,
                inlineAction = ChatInlineAction(InlineActionType.OPEN_TAB_SECURITY, "Abrir Seguridad")
            )
        }
        if (autoSwitchOnline && mode != ExecutionMode.ONLINE_GEMINI) {
            applyModeCommand(ModeCommand.ENABLE_ONLINE)
            mode = getCurrentMode()
        }
        if (!mode.canUseCloud()) {
            return AgentResponseEnvelope(
                content = if (mode == ExecutionMode.ONLINE_NO_NETWORK) {
                    "No detecto red para diseñar la nueva herramienta con Gemini en este momento."
                } else {
                    "Para diseñar una herramienta personalizada necesito activar **Gemini Online** una sola vez. Después funcionará **100% offline**."
                },
                engineBadge = mode.badgeLabel,
                safetyFlags = safetyFlags,
                inlineAction = if (mode == ExecutionMode.OFFLINE_LOCAL) {
                    ChatInlineAction(
                        type = InlineActionType.ENABLE_ONLINE_AND_CREATE_TOOL,
                        label = "Activar Online y Diseñar",
                        payload = requestText
                    )
                } else null
            )
        }

        // Step 3: Synthesize validated declarative JSON tool (NEVER auto-saves without HITL approval!)
        val result = synthesizeCustomTool(requestText)
        return result.fold(
            onSuccess = { tool ->
                connectorsManager.logAudit(
                    service = "ToolForge",
                    operation = AuditOperation.SECURITY,
                    decision = AuditDecision.PENDING_HITL,
                    reason = "Propuesta de herramienta validada (esperando confirmación)",
                    detail = "${tool.name} (${tool.kind.displayName})"
                )
                AgentResponseEnvelope(
                    content = "Diseñé **${tool.name}**. Revísala y confirma si deseas guardarla en tu teléfono:",
                    engineBadge = "${tool.engineUsed} · Confirmación",
                    safetyFlags = safetyFlags,
                    pendingToolProposal = PendingCustomToolProposal(
                        proposalId = UUID.randomUUID().toString(),
                        tool = tool
                    )
                )
            },
            onFailure = { err ->
                connectorsManager.logAudit(
                    service = "ToolForge",
                    operation = AuditOperation.SECURITY,
                    decision = AuditDecision.BLOCKED,
                    reason = "Error o validación fallida en ToolForge",
                    detail = err.localizedMessage ?: "Esquema inválido"
                )
                AgentResponseEnvelope(
                    content = "No pude crear la herramienta de forma segura. " +
                        (err.localizedMessage?.takeIf {
                            it.isNotBlank() && !it.contains("HTTP") && !it.startsWith("[")
                        } ?: "Prueba a describirla de otra forma."),
                    engineBadge = "ToolForge · Error",
                    safetyFlags = safetyFlags,
                    isSecurityBlocked = true
                )
            }
        )
    }

    private suspend fun handleHarvestKnowledge(
        topic: String,
        autoSwitchOnline: Boolean,
        safetyFlags: List<String>,
        getCurrentMode: () -> ExecutionMode,
        applyModeCommand: (ModeCommand) -> Pair<Boolean, String>,
        harvestTopicLive: suspend (String) -> HarvestProgressSummary
    ): AgentResponseEnvelope {
        var mode = getCurrentMode()
        if (mode == ExecutionMode.AIR_GAPPED) {
            return AgentResponseEnvelope(
                content = "El **aislamiento total** está activo y bloquea buscar en internet sobre «$topic».",
                engineBadge = ExecutionMode.AIR_GAPPED.badgeLabel,
                safetyFlags = safetyFlags,
                inlineAction = ChatInlineAction(InlineActionType.OPEN_TAB_SECURITY, "Abrir Seguridad")
            )
        }
        if (autoSwitchOnline && mode != ExecutionMode.ONLINE_GEMINI) {
            applyModeCommand(ModeCommand.ENABLE_ONLINE)
            mode = getCurrentMode()
        }
        if (!mode.canUseCloud()) {
            return AgentResponseEnvelope(
                content = if (mode == ExecutionMode.ONLINE_NO_NETWORK) {
                    "No detecto conexión a internet para cosechar y comprimir «$topic»."
                } else {
                    "Para buscar, sintetizar y comprimir un lote de fichas sobre «$topic» necesito activar **Gemini Online**."
                },
                engineBadge = mode.badgeLabel,
                safetyFlags = safetyFlags,
                inlineAction = if (mode == ExecutionMode.OFFLINE_LOCAL) {
                    ChatInlineAction(
                        type = InlineActionType.ENABLE_ONLINE_AND_HARVEST,
                        label = "Activar Online y Cosechar",
                        payload = topic
                    )
                } else null,
                secondaryActions = listOf(
                    ChatInlineAction(
                        type = InlineActionType.QUEUE_FOR_ONLINE,
                        label = "Guardar en cola Online",
                        payload = "LEARN|$topic"
                    )
                )
            )
        }
        val summary = harvestTopicLive(topic)
        return AgentResponseEnvelope(
            content = "Cosecha finalizada sobre «$topic».",
            engineBadge = "KnowledgeHarvester",
            harvestProgress = summary,
            alreadyInsertedInChat = true
        )
    }

    private suspend fun handleLearnKnowledge(
        topic: String,
        isUrl: Boolean,
        sourceUrl: String?,
        autoSwitchOnline: Boolean,
        safetyFlags: List<String>,
        queryEngineMode: QueryEngineMode,
        hasNetworkConnection: Boolean,
        pauseBackgroundLearning: Boolean,
        getCurrentMode: () -> ExecutionMode,
        applyModeCommand: (ModeCommand) -> Pair<Boolean, String>,
        learnFromSource: suspend (String) -> Result<LearnedCardSummary>,
        publicKnowledgeClient: PublicKnowledgeClient?,
        saveWebKnowledge: suspend (WebKnowledgeResult) -> Boolean,
        circuitBreaker: EngineCircuitBreaker? = null
    ): AgentResponseEnvelope {
        val steps = mutableListOf<PlanStep>()
        var mode = getCurrentMode()
        val target = if (isUrl && !sourceUrl.isNullOrBlank()) sourceUrl else topic
        val flowLabel = if (isUrl) "Enlace externo" else "Tema en texto"
        val startNanos = System.nanoTime()

        if (mode == ExecutionMode.AIR_GAPPED) {
            return AgentResponseEnvelope(
                content = "El **aislamiento total** está activo, así que tengo bloqueado salir a internet para aprender «$target».\nDesactívalo en Seguridad si quieres autorizarlo.",
                engineBadge = ExecutionMode.AIR_GAPPED.badgeLabel,
                planSteps = listOf(
                    PlanStep(1, "Verificar aislamiento total", "Seguridad", PlanStepStatus.BLOCKED, "Salida a internet denegada")
                ),
                safetyFlags = safetyFlags,
                inlineAction = ChatInlineAction(
                    type = InlineActionType.OPEN_TAB_SECURITY,
                    label = "Abrir Seguridad"
                )
            )
        }

        // Zero-key public web learning when user selects Wikipedia / DuckDuckGo / arXiv (or pastes a URL)
        if (queryEngineMode.isPublicWeb && hasNetworkConnection && publicKnowledgeClient != null) {
            val webRes = when {
                isUrl -> publicKnowledgeClient.fetchCleanUrlText(target)
                queryEngineMode == QueryEngineMode.WIKIPEDIA -> publicKnowledgeClient.fetchWikipediaSummary(target)
                queryEngineMode == QueryEngineMode.DUCKDUCKGO -> publicKnowledgeClient.fetchDuckDuckGoAnswer(target)
                queryEngineMode == QueryEngineMode.ARXIV -> publicKnowledgeClient.fetchArxivSummaries(target, maxResults = 1).firstOrNull()
                else -> null
            }
            val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
            return if (webRes != null) {
                val saved = if (!pauseBackgroundLearning) saveWebKnowledge(webRes) else false
                buildWebEnvelope(
                    result = webRes,
                    badgeOverride = if (isUrl) "WEB · URL" else queryEngineMode.badgeLabel,
                    latencyMs = latencyMs,
                    savedOffline = saved,
                    safetyFlags = safetyFlags,
                    extraSteps = listOf(
                        PlanStep(1, "Consulta a fuente pública", webRes.sourceLabel, PlanStepStatus.COMPLETED, "Contenido obtenido")
                    )
                )
            } else {
                AgentResponseEnvelope(
                    content = "No pude obtener contenido de **${if (isUrl) "URL" else queryEngineMode.label}** para aprender «$target».",
                    engineBadge = if (isUrl) "WEB · URL" else queryEngineMode.badgeLabel,
                    safetyFlags = safetyFlags,
                    compactSocial = true
                )
            }
        }

        steps.add(
            PlanStep(
                index = steps.size + 1,
                title = "Clasificar solicitud de aprendizaje",
                toolUsed = "IntentRouter",
                status = PlanStepStatus.COMPLETED,
                detail = flowLabel
            )
        )

        if (autoSwitchOnline && mode != ExecutionMode.ONLINE_GEMINI) {
            val (switched, msg) = applyModeCommand(ModeCommand.ENABLE_ONLINE)
            mode = getCurrentMode()
            steps.add(
                PlanStep(
                    index = steps.size + 1,
                    title = "Activar modo en línea",
                    toolUsed = "Ajustes",
                    status = if (switched) PlanStepStatus.COMPLETED else PlanStepStatus.BLOCKED,
                    detail = msg
                )
            )
        }

        if (!mode.canUseCloud()) {
            if (mode == ExecutionMode.ONLINE_NO_NETWORK) {
                return AgentResponseEnvelope(
                    content = "El modo Online está activo, pero el dispositivo no tiene conexión a internet en este momento para aprender «$target».",
                    engineBadge = mode.badgeLabel,
                    planSteps = steps,
                    safetyFlags = safetyFlags,
                    secondaryActions = listOf(
                        ChatInlineAction(
                            type = InlineActionType.QUEUE_FOR_ONLINE,
                            label = "Guardar en cola para cuando esté Online",
                            payload = "LEARN|$target"
                        )
                    )
                )
            }
            return AgentResponseEnvelope(
                content = "Para aprender e indexar «$target» necesito consultar Gemini Online.\n¿Me autorizas a activar el modo Online ahora?",
                engineBadge = mode.badgeLabel,
                planSteps = emptyList(),
                safetyFlags = safetyFlags,
                inlineAction = ChatInlineAction(
                    type = InlineActionType.ENABLE_ONLINE_AND_LEARN,
                    label = "Activar Online y Aprender",
                    payload = target
                ),
                secondaryActions = listOf(
                    ChatInlineAction(
                        type = InlineActionType.QUEUE_FOR_ONLINE,
                        label = "Guardar en cola Online",
                        payload = "LEARN|$target"
                    )
                )
            )
        }

        // Circuit Breaker check before dispatching online learning to Gemini
        if (circuitBreaker != null && !circuitBreaker.allowRequest()) {
            val snap = circuitBreaker.snapshot()
            HudTelemetryTracker.recordCircuitState(
                state = snap.state,
                remainingSec = snap.remainingOpenSeconds,
                notice = "Gemini en pausa (${snap.remainingOpenSeconds}s) → respaldo automático"
            )
            if (!isUrl && hasNetworkConnection && publicKnowledgeClient != null) {
                val wiki = publicKnowledgeClient.fetchWikipediaSummary(target)
                if (wiki != null) {
                    val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
                    val saved = if (!pauseBackgroundLearning) saveWebKnowledge(wiki) else false
                    return buildWebEnvelope(
                        result = wiki,
                        badgeOverride = "RESPALDO · WIKIPEDIA",
                        latencyMs = latencyMs,
                        savedOffline = saved,
                        safetyFlags = safetyFlags + "Circuito abierto (${snap.remainingOpenSeconds}s)",
                        extraSteps = listOf(
                            PlanStep(1, "Disyuntor Gemini abierto (${snap.remainingOpenSeconds}s)", "EngineCircuitBreaker", PlanStepStatus.BLOCKED, "Fallback automático"),
                            PlanStep(2, "Respaldo Wikipedia REST", "PublicKnowledgeClient", PlanStepStatus.COMPLETED, wiki.sourceLabel)
                        )
                    )
                }
            }
            return AgentResponseEnvelope(
                content = "Gemini Online está en pausa tras fallos repetidos (**${snap.remainingOpenSeconds}s** restantes). Puedes guardar «$target» en la cola Online o cambiar a Wikipedia/DuckDuckGo.",
                engineBadge = "RESPALDO · CIRCUITO ABIERTO",
                safetyFlags = safetyFlags + "Disyuntor abierto (${snap.remainingOpenSeconds}s)",
                secondaryActions = listOf(
                    ChatInlineAction(InlineActionType.QUEUE_FOR_ONLINE, "Guardar en cola Online", "LEARN|$target")
                )
            )
        }

        // Execute real online learning:
        // - URL -> FileReaderEngine.fetchUrlContent() -> GeminiEngine summary -> Deflater + Room v5
        // - Plain text -> direct GeminiEngine summary (skips URL reader) -> Deflater + Room v5
        val result = learnFromSource(target)
        val learnLatencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
        return result.fold(
            onSuccess = { card ->
                circuitBreaker?.recordSuccess()
                HudTelemetryTracker.recordCircuitState(CircuitState.CLOSED, 0L, null)
                HudTelemetryTracker.recordEngineExecution(learnLatencyMs, card.engineUsed)
                steps.add(
                    PlanStep(
                        index = steps.size + 1,
                        title = if (isUrl) "Descargar y extraer texto de URL" else "Generar resumen estructurado con Gemini",
                        toolUsed = if (isUrl) "FileReaderEngine + ${card.engineUsed}" else card.engineUsed,
                        status = PlanStepStatus.COMPLETED,
                        detail = card.title
                    )
                )
                steps.add(
                    PlanStep(
                        index = steps.size + 1,
                        title = "Guardar en tu teléfono",
                        toolUsed = "Cerebro local",
                        status = PlanStepStatus.COMPLETED,
                        detail = "${card.originalBytes} B → ${card.compressedBytes} B (${card.ratioPercent}%)"
                    )
                )
                AgentResponseEnvelope(
                    content = "Listo. He aprendido y guardado **${card.title}** en tu teléfono (${if (isUrl) "desde el enlace" else "resumen en línea"}).",
                    engineBadge = card.engineUsed,
                    planSteps = steps,
                    sourcesCited = listOf(card.title),
                    safetyFlags = safetyFlags,
                    learnedCard = card,
                    defaultPlanExpanded = false,
                    inlineAction = ChatInlineAction(
                        type = InlineActionType.OPEN_TAB_KNOWLEDGE,
                        label = "Ver en Cerebro"
                    )
                )
            },
            onFailure = { err ->
                val reason = GeminiErrorDiagnostics.format(err)
                val friendlyReason = GeminiErrorDiagnostics.friendlyMessage(err)
                if (circuitBreaker != null && EngineCircuitBreaker.isTripWorthyError(reason)) {
                    circuitBreaker.recordFailure(reason)
                    val snap = circuitBreaker.snapshot()
                    HudTelemetryTracker.recordCircuitState(
                        state = snap.state,
                        remainingSec = snap.remainingOpenSeconds,
                        notice = if (snap.state == CircuitState.OPEN) {
                            "Gemini en pausa (${snap.remainingOpenSeconds}s) → respaldo automático"
                        } else null
                    )
                }
                steps.add(
                    PlanStep(
                        index = steps.size + 1,
                        title = if (isUrl) "No se pudo leer el enlace" else "No se pudo generar el resumen",
                        toolUsed = "Servicio en línea",
                        status = PlanStepStatus.BLOCKED,
                        detail = friendlyReason
                    )
                )
                AgentResponseEnvelope(
                    content = "No pude completar el aprendizaje de «$target» ahora mismo. Prueba de nuevo en unos minutos o guárdalo en la cola Online.",
                    engineBadge = mode.badgeLabel,
                    planSteps = steps,
                    safetyFlags = safetyFlags,
                    defaultPlanExpanded = false,
                    secondaryActions = listOf(
                        ChatInlineAction(
                            type = InlineActionType.QUEUE_FOR_ONLINE,
                            label = "Guardar en cola para reintentar en línea",
                            payload = "LEARN|$target"
                        )
                    )
                )
            }
        )
    }

    private suspend fun handleConnectorAction(
        connector: ConnectorType,
        op: ConnectorOpType,
        rawInput: String,
        sanitizedText: String,
        piiCount: Int,
        safetyFlags: List<String>
    ): AgentResponseEnvelope {
        val config = connectorsManager.getConfig(connector)
        val perm = PermissionMode.fromString(config.permissionMode)

        // Check connection & NONE first
        if (!config.isConnected || perm == PermissionMode.NONE) {
            connectorsManager.logAudit(
                service = connector.displayName,
                operation = if (op == ConnectorOpType.WRITE) AuditOperation.WRITE else AuditOperation.READ,
                decision = AuditDecision.BLOCKED,
                reason = if (!config.isConnected) "Conector desconectado" else "Permiso Ninguno",
                detail = "Solicitud desde chat rechazada antes de ejecutarse."
            )
            val reason = if (!config.isConnected) {
                "**${connector.displayName}** está desconectado."
            } else {
                "**${connector.displayName}** tiene permiso **Ninguno**."
            }
            return AgentResponseEnvelope(
                content = "$reason No tengo autorización para acceder a este servicio.",
                engineBadge = "Permiso Bloqueado",
                planSteps = listOf(
                    PlanStep(1, "Verificar permiso en ${connector.displayName}", "Conectores", PlanStepStatus.BLOCKED, reason)
                ),
                safetyFlags = safetyFlags,
                inlineAction = ChatInlineAction(
                    type = InlineActionType.OPEN_TAB_CONNECTORS,
                    label = "Ir a Conectores"
                )
            )
        }

        if (op == ConnectorOpType.STATUS) {
            return AgentResponseEnvelope(
                content = "**${connector.displayName}** figura activado en tus ajustes locales con permiso **${perm.displayName}**. " +
                    "Eso no significa que haya una cuenta real vinculada: sin conexión real no leo ni envío nada.",
                engineBadge = "Estado Local",
                compactSocial = true,
                showEngineBadge = false,
                inlineAction = ChatInlineAction(
                    type = InlineActionType.OPEN_TAB_CONNECTORS,
                    label = "Gestionar permisos"
                )
            )
        }

        if (op == ConnectorOpType.WRITE) {
            val (canWrite, reason) = connectorsManager.canWriteNow(connector)
            if (!canWrite) {
                // Actually record the blocked attempt through ConnectorsManager
                connectorsManager.executeWrite(
                    type = connector,
                    target = "Destino solicitado desde chat",
                    payload = sanitizedText,
                    userApprovedHitl = false
                )
                return AgentResponseEnvelope(
                    content = "Acción bloqueada por código: **${connector.displayName}** está en modo **${perm.displayName}**, por lo que no puede enviar ni modificar datos.",
                    engineBadge = "Bloqueado (${perm.shortLabel})",
                    planSteps = listOf(
                        PlanStep(1, "Validar permiso", "Conectores", PlanStepStatus.BLOCKED, reason)
                    ),
                    safetyFlags = safetyFlags,
                    inlineAction = ChatInlineAction(
                        type = InlineActionType.OPEN_TAB_CONNECTORS,
                        label = "Ir a Conectores"
                    )
                )
            }

            // Allowed permission -> mandatory Human-in-the-Loop approval card
            val pending = PendingWriteAction(
                actionId = UUID.randomUUID().toString(),
                connector = connector,
                // Sin destino real identificado no se inventa uno: la tarjeta
                // debe decirlo y mostrar el texto ya saneado, no el original.
                target = "Sin destino real identificado",
                summary = "Escritura solicitada en ${connector.displayName} (sin conexión real: no se enviará nada)",
                payloadPreview = sanitizedText,
                sanitizedPayload = sanitizedText,
                piiRedactedCount = piiCount
            )
            return AgentResponseEnvelope(
                content = "Revisa y confirma antes de cualquier escritura en **${connector.displayName}**. " +
                    "Ojo: no hay una cuenta real vinculada, así que aunque apruebes no se enviará ni guardará nada fuera.",
                engineBadge = "Confirmación requerida",
                planSteps = listOf(
                    PlanStep(1, "Validar permiso ${perm.displayName}", "Conectores", PlanStepStatus.COMPLETED, "Permiso comprobado"),
                    PlanStep(2, "Tu confirmación", "Seguridad", PlanStepStatus.AWAITING_APPROVAL, "Pendiente de tu aprobación")
                ),
                pendingAction = pending,
                safetyFlags = safetyFlags,
                defaultPlanExpanded = false
            )
        }

        // READ operation
        val readResult = connectorsManager.executeRead(connector, sanitizedText)
        if (!readResult.allowed) {
            return AgentResponseEnvelope(
                content = "Lectura bloqueada en **${connector.displayName}**: ${readResult.auditReason}.",
                engineBadge = "Permiso Bloqueado",
                planSteps = listOf(
                    PlanStep(1, "Lectura en ${connector.displayName}", "Conectores", PlanStepStatus.BLOCKED, readResult.auditReason)
                ),
                safetyFlags = safetyFlags,
                inlineAction = ChatInlineAction(
                    type = InlineActionType.OPEN_TAB_CONNECTORS,
                    label = "Ir a Conectores"
                )
            )
        }

        val modeTag = if (readResult.isRealData) "local real" else "sin conexión real"
        val bodyContent = if (readResult.itemsRead.isEmpty()) {
            readResult.message
        } else {
            val bullets = readResult.itemsRead.joinToString("\n• ", prefix = "• ")
            "${readResult.message}\n\n$bullets"
        }
        return AgentResponseEnvelope(
            content = bodyContent,
            engineBadge = if (readResult.isRealData) "${connector.displayName} · Real Local" else "${connector.displayName} · Lectura",
            planSteps = listOf(
                PlanStep(1, "Validar permiso ${perm.displayName}", "Conectores", PlanStepStatus.COMPLETED, "Lectura autorizada"),
                PlanStep(2, "Leer elementos ($modeTag)", connector.displayName, PlanStepStatus.COMPLETED, "${readResult.itemsRead.size} elemento(s)")
            ),
            safetyFlags = safetyFlags,
            defaultPlanExpanded = false,
            inlineAction = if (!readResult.isRealData && connector == ConnectorType.WHATSAPP) {
                ChatInlineAction(InlineActionType.OPEN_TAB_CONNECTORS, "Activar lectura real")
            } else null
        )
    }

    private suspend fun handleEncyclopediaQuery(
        query: String,
        sanitizedText: String,
        asksForRelated: Boolean,
        needsConversationMemory: Boolean = false,
        conversationHistoryContext: String = "",
        currentMode: ExecutionMode,
        queryEngineMode: QueryEngineMode,
        hasNetworkConnection: Boolean,
        autoCacheOnlineAnswers: Boolean,
        pauseBackgroundLearning: Boolean,
        maxRagChunks: Int,
        maxOutputTokens: Int,
        maxContextChars: Int,
        safetyFlags: List<String>,
        episodicMemories: List<EpisodicMemoryUi>,
        searchOfflineKnowledge: suspend (String) -> List<KnowledgeArticleUi>,
        autoCacheAnswer: suspend (String, String, String) -> Boolean,
        publicKnowledgeClient: PublicKnowledgeClient?,
        saveWebKnowledge: suspend (WebKnowledgeResult) -> Boolean,
        semanticCache: SemanticResponseCache? = null,
        circuitBreaker: EngineCircuitBreaker? = null
    ): AgentResponseEnvelope {
        val startNanos = System.nanoTime()
        val isAirGapped = currentMode == ExecutionMode.AIR_GAPPED
        // Incoherencia posible (macro antigua): motor Auto/Gemini con modo
        // sin conexión. Manda el modo: no sale nada a internet. Los motores
        // web públicos sí son elección explícita aunque el modo diga local.
        val effectiveEngine = when {
            isAirGapped -> QueryEngineMode.OFFLINE
            currentMode == ExecutionMode.OFFLINE_LOCAL &&
                (queryEngineMode == QueryEngineMode.AUTO ||
                    queryEngineMode == QueryEngineMode.GEMINI) -> QueryEngineMode.OFFLINE
            else -> queryEngineMode
        }
        // Guardar resultados web en el Cerebro es auto-aprendizaje: solo con
        // el interruptor de auto-guardado. Aprender explícito no pasa por aquí.
        val mayAutoSaveWeb = autoCacheOnlineAnswers && !pauseBackgroundLearning
        val trimmedQuery = query.trim()

        // 0) Direct pasted URL (http/https) works via lightweight PublicKnowledgeClient without requiring Gemini
        val isBareUrl = trimmedQuery.startsWith("http://", ignoreCase = true) ||
            trimmedQuery.startsWith("https://", ignoreCase = true)
        if (isBareUrl && effectiveEngine.allowsOutboundNetwork() && hasNetworkConnection && publicKnowledgeClient != null) {
            val cleanUrl = trimmedQuery.split(Regex("\\s+")).first()
            val urlResult = publicKnowledgeClient.fetchCleanUrlText(cleanUrl)
            val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
            return if (urlResult != null) {
                val saved = if (mayAutoSaveWeb) saveWebKnowledge(urlResult) else false
                buildWebEnvelope(
                    result = urlResult,
                    badgeOverride = "WEB · URL",
                    latencyMs = latencyMs,
                    savedOffline = saved,
                    safetyFlags = safetyFlags,
                    extraSteps = listOf(
                        PlanStep(1, "Descarga y limpieza HTML", "PublicKnowledgeClient", PlanStepStatus.COMPLETED, urlResult.sourceUrl)
                    )
                )
            } else {
                AgentResponseEnvelope(
                    content = "No pude extraer texto legible o seguro desde `$cleanUrl` (verifica la URL o que no sea una dirección privada).",
                    engineBadge = "WEB · URL",
                    safetyFlags = safetyFlags,
                    compactSocial = true
                )
            }
        }

        val rawMatches = if (needsConversationMemory) emptyList() else searchOfflineKnowledge(query)
        val top = rawMatches.firstOrNull()
        val hasStrongMatch = !needsConversationMemory &&
            top != null &&
            top.relevanceScore >= CompressionUtil.MIN_RELEVANCE_THRESHOLD
        val twinTags = episodicMemories
            .firstOrNull { it.id == -1L }
            ?.factText
            ?.let { CompressionUtil.tokenize(it).toSet() }
            .orEmpty()
        val episodicContext = EpisodicMemoryEngine.formatRelevantContext(
            memories = episodicMemories,
            prompt = query,
            userTwinTags = twinTags,
            maxChars = (maxContextChars / 6).coerceIn(360, 820)
        )
        val wantsShort = EpisodicMemoryEngine.prefersShortAnswers(episodicMemories)
        val safeChunkLimit = maxRagChunks.coerceIn(1, 10)

        // Scope Lock + ResourceGovernor RAG chunk limit
        val scopedMatches = if (hasStrongMatch && top != null) {
            val secondaryCap = (safeChunkLimit - 1).coerceAtLeast(0)
            val secondary = if (secondaryCap > 0) {
                rawMatches.drop(1).filter { candidate ->
                    asksForRelated ||
                        (candidate.relevanceScore >= 4.0 && candidate.relevanceScore >= top.relevanceScore * 0.75)
                }.take(secondaryCap)
            } else emptyList()
            listOf(top) + secondary
        } else {
            // No strong match: still pass up to 3 best candidates as context for Gemini
            // synthesis (marked low-confidence in localContext below). They are never
            // shown as a literal local hit: buildLocalHitEnvelope() requires a strong match.
            rawMatches.take(minOf(3, safeChunkLimit))
        }

        // Helper to build local Room v5 response
        fun buildLocalHitEnvelope(): AgentResponseEnvelope? {
            if (!hasStrongMatch || top == null) return null
            val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
            HudTelemetryTracker.recordEngineExecution(latencyMs, "Local FTS5")
            val answerText = if (wantsShort && top.summary.isNotBlank()) top.summary else top.fullText
            val body = buildString {
                append("**${top.title}** (${top.category.displayName})\n")
                append(answerText)
                if (scopedMatches.size > 1 && !wantsShort) {
                    append("\n\nRelacionado:\n")
                    scopedMatches.drop(1).forEach { rel ->
                        append("• ${rel.title}\n")
                    }
                }
            }.trim()
            val conf = (48 + (top.relevanceScore * 8.0)).roundToInt().coerceIn(45, 97)
            return AgentResponseEnvelope(
                content = body,
                engineBadge = if (effectiveEngine == QueryEngineMode.AUTO) "LOCAL · ROOM FTS5" else currentMode.badgeLabel,
                planSteps = listOf(
                    PlanStep(
                        index = 1,
                        title = "Búsqueda en tu teléfono",
                        toolUsed = "Cerebro local",
                        status = PlanStepStatus.COMPLETED,
                        detail = "Coincidencia local encontrada"
                    )
                ),
                sourcesCited = scopedMatches.map { it.title },
                safetyFlags = if (wantsShort) safetyFlags + "Modo breve (episódico)" else safetyFlags,
                defaultPlanExpanded = false,
                ragTelemetry = RagTelemetry(
                    confidencePercent = conf,
                    sourceLabel = "${top.category.displayName} · ${top.title}",
                    engineTag = "LOCAL BM25",
                    latencyMs = latencyMs,
                    snippet = top.fullText.take(240),
                    indexedAtMs = top.createdAtMs
                )
            )
        }

        // 0.5) Referential conversational follow-up when offline/Air-Gapped/no network
        if (needsConversationMemory &&
            (effectiveEngine == QueryEngineMode.OFFLINE || isAirGapped || !hasNetworkConnection)
        ) {
            val localSummary = if (conversationHistoryContext.isBlank()) {
                "Aún no tengo mensajes previos en esta conversación para resumir o ampliar. Dime sobre qué tema quieres trabajar."
            } else {
                "Aquí tienes el contexto reciente de nuestra conversación:\n\n$conversationHistoryContext"
            }
            return AgentResponseEnvelope(
                content = localSummary,
                engineBadge = "MEMORIA DE CHAT",
                safetyFlags = safetyFlags + "Contexto reciente (3–5 turnos)",
                compactSocial = true
            )
        }

        // 1) Explicit OFFLINE or AIR-GAPPED mode -> strict local Room v5 only
        if (effectiveEngine == QueryEngineMode.OFFLINE || isAirGapped) {
            return buildLocalHitEnvelope() ?: AgentResponseEnvelope(
                content = if (isAirGapped) {
                    "No tengo información exacta sobre eso en tu teléfono y el **aislamiento total** bloquea salir a internet."
                } else {
                    "No encontré una coincidencia exacta en tu índice offline para eso."
                },
                engineBadge = if (isAirGapped) ExecutionMode.AIR_GAPPED.badgeLabel else QueryEngineMode.OFFLINE.badgeLabel,
                planSteps = emptyList(),
                safetyFlags = safetyFlags,
                compactSocial = true,
                inlineAction = if (isAirGapped) {
                    ChatInlineAction(InlineActionType.OPEN_TAB_SECURITY, "Ir a Seguridad")
                } else {
                    ChatInlineAction(InlineActionType.ENABLE_ONLINE_AND_QUERY, "Activar Online y Buscar", query)
                },
                secondaryActions = listOf(
                    ChatInlineAction(InlineActionType.QUEUE_FOR_ONLINE, "Guardar en cola Online", "QUERY|$query")
                )
            )
        }

        // 2) Direct Public Web Modes (zero Gemini quota spent!)
        if (effectiveEngine.isPublicWeb) {
            if (!hasNetworkConnection || publicKnowledgeClient == null) {
                return buildLocalHitEnvelope() ?: AgentResponseEnvelope(
                    content = "No detecto conexión a internet para consultar **${effectiveEngine.label}** ahora mismo.",
                    engineBadge = ExecutionMode.ONLINE_NO_NETWORK.badgeLabel,
                    safetyFlags = safetyFlags,
                    compactSocial = true,
                    secondaryActions = listOf(
                        ChatInlineAction(InlineActionType.QUEUE_FOR_ONLINE, "Guardar en cola Online", "QUERY|$query")
                    )
                )
            }
            return handleDirectPublicWebQuery(
                engine = effectiveEngine,
                // Fuera del teléfono solo va el texto saneado (PII enmascarada).
                query = sanitizedText.trim().ifBlank { trimmedQuery },
                startNanos = startNanos,
                pauseBackgroundLearning = !mayAutoSaveWeb,
                safetyFlags = safetyFlags,
                publicKnowledgeClient = publicKnowledgeClient,
                saveWebKnowledge = saveWebKnowledge
            )
        }

        // 3) AUTO mode: literal local ficha only for short/direct queries with a strong
        // match (saves data/battery); elaborate queries go to Gemini synthesis with the
        // fichas as context. Without network, behaviour is unchanged (literal or notice).
        if (effectiveEngine == QueryEngineMode.AUTO) {
            val queryTokenCount = trimmedQuery.split(Regex("\\s+")).count { it.isNotBlank() }
            if (!hasNetworkConnection || (hasStrongMatch && queryTokenCount <= 6)) {
                buildLocalHitEnvelope()?.let { return it }
            }
            if (!hasNetworkConnection) {
                return AgentResponseEnvelope(
                    content = "No hay coincidencia exacta en tu índice local y ahora mismo el dispositivo no tiene conexión a internet.",
                    engineBadge = ExecutionMode.ONLINE_NO_NETWORK.badgeLabel,
                    safetyFlags = safetyFlags,
                    compactSocial = true,
                    secondaryActions = listOf(
                        ChatInlineAction(InlineActionType.QUEUE_FOR_ONLINE, "Guardar en cola Online", "QUERY|$query")
                    )
                )
            }
        }

        // 4) GEMINI mode (or AUTO after local miss)
        if (effectiveEngine == QueryEngineMode.GEMINI && !hasNetworkConnection) {
            return buildLocalHitEnvelope() ?: AgentResponseEnvelope(
                content = "No detecto conexión a internet para consultar **Gemini Online** y no hay coincidencia exacta en tu índice local.",
                engineBadge = ExecutionMode.ONLINE_NO_NETWORK.badgeLabel,
                safetyFlags = safetyFlags,
                compactSocial = true,
                secondaryActions = listOf(
                    ChatInlineAction(InlineActionType.QUEUE_FOR_ONLINE, "Guardar en cola Online", "QUERY|$query")
                )
            )
        }

        // Temporal/personal queries must never be served from (or stored in) the semantic
        // cache: their correct answer changes with the day, the shift or the message.
        val temporalOrPersonalRegex = Regex(
            "(?i)(?<!\\p{L})(hoy|mañana|manana|ayer|ahora|actual|actualmente|ultimo|último|ultima|última|" +
                "trabajo|turno|mensaje|mensajes|correo|whatsapp|hora|fecha|semana|precio|clima|tiempo hace|" +
                "mi nombre|mi direccion|mi dirección|mi telefono|mi teléfono|cumpleaños|cumpleanos|" +
                "envia|envía|quien gano|quién ganó|resultado)(?!\\p{L})"
        )
        val isTemporalOrPersonalQuery = temporalOrPersonalRegex.containsMatchIn(query) ||
            temporalOrPersonalRegex.containsMatchIn(sanitizedText)

        // 3.5) Vector Retrieval & Semantic Cache check (cosine >= 0.88) BEFORE dispatching to Gemini Online
        if (!needsConversationMemory && !isTemporalOrPersonalQuery && semanticCache != null) {
            val cacheHit = runCatching { semanticCache.lookup(sanitizedText) }.getOrNull()
            if (cacheHit != null) {
                val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
                HudTelemetryTracker.recordEngineExecution(latencyMs, "Caché Semántica")
                val simPct = (cacheHit.similarity * 100f).roundToInt().coerceIn(88, 100)
                return AgentResponseEnvelope(
                    content = cacheHit.responseText,
                    engineBadge = "CACHÉ SEMÁNTICA · $simPct%",
                    planSteps = listOf(
                        PlanStep(
                            index = 1,
                            title = "Lookup en caché vectorial local",
                            toolUsed = "SemanticResponseCache",
                            status = PlanStepStatus.COMPLETED,
                            detail = "Consulta muy parecida a una anterior"
                        )
                    ),
                    safetyFlags = safetyFlags + "Caché semántica (cuota/batería ahorradas)",
                    defaultPlanExpanded = false,
                    ragTelemetry = RagTelemetry(
                        confidencePercent = simPct,
                        sourceLabel = "Caché Semántica (${cacheHit.engineBadge})",
                        engineTag = "VECTOR CACHE",
                        latencyMs = latencyMs,
                        snippet = cacheHit.responseText.take(220),
                        indexedAtMs = System.currentTimeMillis()
                    )
                )
            }
        }

        // 3.75) Circuit Breaker check: if Gemini failed 3 times consecutively, bypass cloud for 60s
        if (circuitBreaker != null && !circuitBreaker.allowRequest()) {
            val snap = circuitBreaker.snapshot()
            HudTelemetryTracker.recordCircuitState(
                state = snap.state,
                remainingSec = snap.remainingOpenSeconds,
                notice = "Gemini en pausa (${snap.remainingOpenSeconds}s) → respaldo automático"
            )
            // Try local exact hit first
            buildLocalHitEnvelope()?.let { localEnv ->
                return localEnv.copy(
                    engineBadge = "RESPALDO LOCAL (CIRCUITO)",
                    safetyFlags = localEnv.safetyFlags + "Disyuntor abierto (${snap.remainingOpenSeconds}s)"
                )
            }
            // Then try free public engines without blocking UI on a dead Gemini endpoint
            if (publicKnowledgeClient != null && hasNetworkConnection) {
                val wiki = publicKnowledgeClient.fetchWikipediaSummary(sanitizedText.trim().ifBlank { trimmedQuery })
                if (wiki != null) {
                    val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
                    HudTelemetryTracker.recordEngineExecution(latencyMs, "Wikipedia (CB)")
                    val saved = if (mayAutoSaveWeb) saveWebKnowledge(wiki) else false
                    return buildWebEnvelope(
                        result = wiki,
                        badgeOverride = "RESPALDO · WIKIPEDIA",
                        latencyMs = latencyMs,
                        savedOffline = saved,
                        safetyFlags = safetyFlags + "Circuito abierto (${snap.remainingOpenSeconds}s)",
                        extraSteps = listOf(
                            PlanStep(1, "Disyuntor Gemini abierto (${snap.remainingOpenSeconds}s)", "EngineCircuitBreaker", PlanStepStatus.BLOCKED, "Fallback automático sin espera"),
                            PlanStep(2, "Respaldo Wikipedia REST", "PublicKnowledgeClient", PlanStepStatus.COMPLETED, wiki.sourceLabel)
                        )
                    )
                }
                val ddg = publicKnowledgeClient.fetchDuckDuckGoAnswer(sanitizedText.trim().ifBlank { trimmedQuery })
                if (ddg != null) {
                    val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
                    HudTelemetryTracker.recordEngineExecution(latencyMs, "DuckDuckGo (CB)")
                    val saved = if (mayAutoSaveWeb) saveWebKnowledge(ddg) else false
                    return buildWebEnvelope(
                        result = ddg,
                        badgeOverride = "RESPALDO · DUCKDUCKGO",
                        latencyMs = latencyMs,
                        savedOffline = saved,
                        safetyFlags = safetyFlags + "Circuito abierto (${snap.remainingOpenSeconds}s)",
                        extraSteps = listOf(
                            PlanStep(1, "Disyuntor Gemini abierto (${snap.remainingOpenSeconds}s)", "EngineCircuitBreaker", PlanStepStatus.BLOCKED, "Fallback automático sin espera"),
                            PlanStep(2, "Respaldo DuckDuckGo API", "PublicKnowledgeClient", PlanStepStatus.COMPLETED, ddg.sourceLabel)
                        )
                    )
                }
            }
            val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
            HudTelemetryTracker.recordEngineExecution(latencyMs, "Circuito OPEN")
            return AgentResponseEnvelope(
                content = "Gemini Online está temporalmente en pausa tras fallos repetidos (**${snap.remainingOpenSeconds}s** restantes). No encontré coincidencia exacta en local ni en Wikipedia/DuckDuckGo para «$trimmedQuery».",
                engineBadge = "RESPALDO · CIRCUITO ABIERTO",
                safetyFlags = safetyFlags + "Disyuntor abierto (${snap.remainingOpenSeconds}s)",
                compactSocial = false,
                secondaryActions = listOf(
                    ChatInlineAction(InlineActionType.QUEUE_FOR_ONLINE, "Guardar en cola Online", "QUERY|$query")
                )
            )
        }

        val localContext = scopedMatches.joinToString("\n") { art ->
            if (art.relevanceScore >= CompressionUtil.MIN_RELEVANCE_THRESHOLD) {
                "- ${art.title} (${art.category.displayName}): ${art.fullText.take(1800)}"
            } else {
                // Weak candidate: summary only, explicitly flagged so Gemini verifies it.
                val excerpt = art.summary.ifBlank { art.fullText }.take(450)
                "- ${art.title} (${art.category.displayName}) [confianza baja, verificar]: $excerpt"
            }
        }
        return try {
            val (reply, engineLabel) = geminiEngine.answerWithContext(
                sanitizedPrompt = sanitizedText,
                localRagContext = localContext,
                episodicMemoryContext = episodicContext,
                conversationHistoryContext = conversationHistoryContext,
                maxOutputTokens = maxOutputTokens,
                maxContextChars = maxContextChars
            )
            val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
            circuitBreaker?.recordSuccess()
            HudTelemetryTracker.recordCircuitState(CircuitState.CLOSED, 0L, null)
            HudTelemetryTracker.recordEngineExecution(latencyMs, engineLabel)
            if (!needsConversationMemory && !isTemporalOrPersonalQuery && semanticCache != null && reply.length >= 30) {
                runCatching { semanticCache.store(sanitizedText, reply, engineLabel) }
            }
            val cachedOffline = if (autoCacheOnlineAnswers && !pauseBackgroundLearning && !needsConversationMemory && reply.length >= 40) {
                autoCacheAnswer(sanitizedText, reply, engineLabel)
            } else false
            val finalFlags = when {
                cachedOffline -> safetyFlags + "Auto-guardado offline"
                autoCacheOnlineAnswers && pauseBackgroundLearning && reply.length >= 40 ->
                    safetyFlags + "Auto-guardado en pausa (ECO/PiP)"
                else -> safetyFlags
            }
            val confidence = if (hasStrongMatch && top != null) (68 + (top.relevanceScore * 4.5)).roundToInt().coerceIn(72, 98) else 68
            AgentResponseEnvelope(
                content = reply,
                engineBadge = engineLabel,
                planSteps = if (scopedMatches.isNotEmpty()) {
                    listOf(
                        PlanStep(1, "Búsqueda en tu teléfono", "Cerebro local", PlanStepStatus.COMPLETED, if (hasStrongMatch) "${scopedMatches.size} coincidencia(s) relevante(s)" else "${scopedMatches.size} candidata(s) de confianza baja como contexto"),
                        PlanStep(2, "Síntesis con modelo online", engineLabel, PlanStepStatus.COMPLETED, "Motor activo: ${effectiveEngine.label}")
                    )
                } else if (effectiveEngine == QueryEngineMode.AUTO) {
                    listOf(
                        PlanStep(1, "Búsqueda en tu teléfono", "Cerebro local", PlanStepStatus.COMPLETED, "Sin coincidencia exacta local"),
                        PlanStep(2, "Síntesis con Gemini Online", engineLabel, PlanStepStatus.COMPLETED, "Resuelto por Gemini")
                    )
                } else emptyList(),
                // Only strong matches count as cited sources; weak candidates are
                // unverified context and must not be presented as sources.
                sourcesCited = scopedMatches
                    .filter { it.relevanceScore >= CompressionUtil.MIN_RELEVANCE_THRESHOLD }
                    .map { it.title },
                safetyFlags = finalFlags,
                compactSocial = scopedMatches.isEmpty() && !cachedOffline,
                defaultPlanExpanded = false,
                ragTelemetry = RagTelemetry(
                    confidencePercent = confidence,
                    sourceLabel = if (hasStrongMatch) top?.let { "${it.category.displayName} · ${it.title}" } ?: "Síntesis en vivo" else "Síntesis en vivo (contexto de confianza baja)",
                    engineTag = "GEMINI ONLINE",
                    latencyMs = latencyMs,
                    snippet = if (hasStrongMatch) top?.summary?.ifBlank { top.fullText.take(220) } ?: reply.take(200) else reply.take(200),
                    indexedAtMs = top?.createdAtMs ?: System.currentTimeMillis()
                )
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val errorText = GeminiErrorDiagnostics.format(e)
            if (circuitBreaker != null && EngineCircuitBreaker.isTripWorthyError(errorText)) {
                circuitBreaker.recordFailure(errorText)
                val snap = circuitBreaker.snapshot()
                HudTelemetryTracker.recordCircuitState(
                    state = snap.state,
                    remainingSec = snap.remainingOpenSeconds,
                    notice = if (snap.state == CircuitState.OPEN) {
                        "Gemini en pausa (${snap.remainingOpenSeconds}s) → respaldo automático"
                    } else null
                )
            }

            // AUTO mode graceful zero-key fallback chain: Wikipedia -> DuckDuckGo
            if (effectiveEngine == QueryEngineMode.AUTO && publicKnowledgeClient != null) {
                val wiki = publicKnowledgeClient.fetchWikipediaSummary(sanitizedText.trim().ifBlank { trimmedQuery })
                if (wiki != null) {
                    val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
                    HudTelemetryTracker.recordEngineExecution(latencyMs, "Wikipedia (FB)")
                    val saved = if (mayAutoSaveWeb) saveWebKnowledge(wiki) else false
                    return buildWebEnvelope(
                        result = wiki,
                        badgeOverride = "AUTO · WIKIPEDIA",
                        latencyMs = latencyMs,
                        savedOffline = saved,
                        safetyFlags = safetyFlags + "Respaldo automático (Gemini no disponible)",
                        extraSteps = listOf(
                            PlanStep(1, "Servicio en línea no disponible", "En línea", PlanStepStatus.BLOCKED, GeminiErrorDiagnostics.friendlyMessage(e)),
                            PlanStep(2, "Respaldo Wikipedia REST", "PublicKnowledgeClient", PlanStepStatus.COMPLETED, wiki.sourceLabel)
                        )
                    )
                }
                val ddg = publicKnowledgeClient.fetchDuckDuckGoAnswer(sanitizedText.trim().ifBlank { trimmedQuery })
                if (ddg != null) {
                    val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
                    val saved = if (mayAutoSaveWeb) saveWebKnowledge(ddg) else false
                    return buildWebEnvelope(
                        result = ddg,
                        badgeOverride = "AUTO · DUCKDUCKGO",
                        latencyMs = latencyMs,
                        savedOffline = saved,
                        safetyFlags = safetyFlags + "Respaldo automático (Gemini no disponible)",
                        extraSteps = listOf(
                            PlanStep(1, "Servicio en línea no disponible", "En línea", PlanStepStatus.BLOCKED, GeminiErrorDiagnostics.friendlyMessage(e)),
                            PlanStep(2, "Respaldo Wikipedia REST", "PublicKnowledgeClient", PlanStepStatus.COMPLETED, "Sin entrada exacta"),
                            PlanStep(3, "Respaldo DuckDuckGo API", "PublicKnowledgeClient", PlanStepStatus.COMPLETED, ddg.sourceLabel)
                        )
                    )
                }
            }

            // Explicit GEMINI mode (or AUTO where Gemini + Wikipedia + DuckDuckGo all missed)
            val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
            if (hasStrongMatch && top != null) {
                val conf = (48 + (top.relevanceScore * 8.0)).roundToInt().coerceIn(50, 96)
                AgentResponseEnvelope(
                    content = "No pude contactar con Gemini ahora mismo, pero encontré esto en tu índice offline:\n\n**${top.title}**\n${top.fullText}",
                    engineBadge = "Offline (Respaldo)",
                    planSteps = listOf(
                        PlanStep(1, "Servicio en línea no disponible", "En línea", PlanStepStatus.BLOCKED, GeminiErrorDiagnostics.friendlyMessage(e))
                    ),
                    sourcesCited = listOf(top.title),
                    safetyFlags = safetyFlags,
                    ragTelemetry = RagTelemetry(
                        confidencePercent = conf,
                        sourceLabel = "${top.category.displayName} · ${top.title}",
                        engineTag = "LOCAL BM25",
                        latencyMs = latencyMs,
                        snippet = top.fullText.take(240),
                        indexedAtMs = top.createdAtMs
                    )
                )
            } else {
                AgentResponseEnvelope(
                    content = if (effectiveEngine == QueryEngineMode.AUTO) {
                        "No pude obtener respuesta ahora mismo para «$trimmedQuery». Prueba de nuevo en unos minutos."
                    } else {
                        "No pude contactar con Gemini ahora mismo. Prueba de nuevo en unos minutos."
                    },
                    engineBadge = ExecutionMode.ONLINE_NO_NETWORK.badgeLabel,
                    planSteps = listOf(
                        PlanStep(1, "Servicio en línea no disponible", "En línea", PlanStepStatus.BLOCKED, GeminiErrorDiagnostics.friendlyMessage(e))
                    ),
                    safetyFlags = safetyFlags,
                    compactSocial = false,
                    secondaryActions = listOf(
                        ChatInlineAction(InlineActionType.QUEUE_FOR_ONLINE, "Guardar en cola Online", "QUERY|$query")
                    )
                )
            }
        }
    }

    private suspend fun handleDirectPublicWebQuery(
        engine: QueryEngineMode,
        query: String,
        startNanos: Long,
        pauseBackgroundLearning: Boolean,
        safetyFlags: List<String>,
        publicKnowledgeClient: PublicKnowledgeClient,
        saveWebKnowledge: suspend (WebKnowledgeResult) -> Boolean
    ): AgentResponseEnvelope {
        return when (engine) {
            QueryEngineMode.WIKIPEDIA -> {
                val wiki = publicKnowledgeClient.fetchWikipediaSummary(query)
                val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
                if (wiki != null) {
                    val saved = if (!pauseBackgroundLearning) saveWebKnowledge(wiki) else false
                    buildWebEnvelope(
                        result = wiki,
                        badgeOverride = "WEB · WIKIPEDIA",
                        latencyMs = latencyMs,
                        savedOffline = saved,
                        safetyFlags = safetyFlags,
                        extraSteps = listOf(
                            PlanStep(1, "Consulta directa Wikipedia REST", "PublicKnowledgeClient", PlanStepStatus.COMPLETED, wiki.sourceLabel)
                        )
                    )
                } else {
                    AgentResponseEnvelope(
                        content = "No encontré un resumen en **Wikipedia** (ES/EN) para «$query». Prueba con un término más concreto o cambia a **DuckDuckGo**.",
                        engineBadge = "WEB · WIKIPEDIA",
                        safetyFlags = safetyFlags,
                        compactSocial = true
                    )
                }
            }

            QueryEngineMode.DUCKDUCKGO -> {
                val ddg = publicKnowledgeClient.fetchDuckDuckGoAnswer(query)
                val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
                if (ddg != null) {
                    val saved = if (!pauseBackgroundLearning) saveWebKnowledge(ddg) else false
                    buildWebEnvelope(
                        result = ddg,
                        badgeOverride = "WEB · DUCKDUCKGO",
                        latencyMs = latencyMs,
                        savedOffline = saved,
                        safetyFlags = safetyFlags,
                        extraSteps = listOf(
                            PlanStep(1, "Consulta Instant Answer API", "PublicKnowledgeClient", PlanStepStatus.COMPLETED, ddg.sourceLabel)
                        )
                    )
                } else {
                    AgentResponseEnvelope(
                        content = "**DuckDuckGo** no devolvió una respuesta instantánea para «$query». Intenta con **Wikipedia** o **Auto**.",
                        engineBadge = "WEB · DUCKDUCKGO",
                        safetyFlags = safetyFlags,
                        compactSocial = true
                    )
                }
            }

            QueryEngineMode.ARXIV -> {
                val papers = publicKnowledgeClient.fetchArxivSummaries(query, maxResults = 3)
                val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
                if (papers.isNotEmpty()) {
                    var savedCount = 0
                    if (!pauseBackgroundLearning) {
                        papers.forEach { if (saveWebKnowledge(it)) savedCount++ }
                    }
                    val body = buildString {
                        appendLine("Encontré **${papers.size}** artículo(s) científico(s) en **arXiv** sobre «$query»:")
                        papers.forEachIndexed { idx, paper ->
                            appendLine()
                            appendLine("**${idx + 1}. ${paper.title}**")
                            appendLine(paper.summary)
                            appendLine("Fuente: ${paper.sourceUrl}")
                        }
                    }.trim()
                    val flags = if (savedCount > 0) safetyFlags + "$savedCount paper(s) indexados offline" else safetyFlags
                    AgentResponseEnvelope(
                        content = body,
                        engineBadge = "WEB · ARXIV",
                        planSteps = listOf(
                            PlanStep(1, "Consulta Atom XML en arXiv", "PublicKnowledgeClient", PlanStepStatus.COMPLETED, "${papers.size} resultado(s)"),
                            PlanStep(
                                2,
                                "Guardado en Room (Deflater + dedup)",
                                "KnowledgeHarvester",
                                if (savedCount > 0) PlanStepStatus.COMPLETED else PlanStepStatus.PENDING,
                                if (pauseBackgroundLearning) "En pausa (ECO/PiP)" else "$savedCount ficha(s) guardada(s)"
                            )
                        ),
                        sourcesCited = papers.map { it.title },
                        safetyFlags = flags,
                        inlineAction = if (savedCount > 0) ChatInlineAction(InlineActionType.OPEN_TAB_KNOWLEDGE, "Ver en Cerebro") else null,
                        ragTelemetry = RagTelemetry(
                            confidencePercent = 88,
                            sourceLabel = "arXiv · ${papers.first().title.take(36)}",
                            engineTag = "WEB · ARXIV",
                            latencyMs = latencyMs,
                            snippet = papers.first().summary.take(220),
                            indexedAtMs = System.currentTimeMillis()
                        )
                    )
                } else {
                    AgentResponseEnvelope(
                        content = "No encontré artículos en **arXiv** para «$query». Usa términos científicos en inglés para mejores resultados.",
                        engineBadge = "WEB · ARXIV",
                        safetyFlags = safetyFlags,
                        compactSocial = true
                    )
                }
            }

            else -> AgentResponseEnvelope(
                content = "Motor web no compatible.",
                engineBadge = engine.badgeLabel,
                compactSocial = true
            )
        }
    }

    private fun buildWebEnvelope(
        result: WebKnowledgeResult,
        badgeOverride: String,
        latencyMs: Long,
        savedOffline: Boolean,
        safetyFlags: List<String>,
        extraSteps: List<PlanStep>
    ): AgentResponseEnvelope {
        HudTelemetryTracker.recordEngineExecution(latencyMs, badgeOverride)
        val steps = extraSteps + PlanStep(
            index = extraSteps.size + 1,
            title = "Guardado en tu teléfono",
            toolUsed = "Cerebro local",
            status = if (savedOffline) PlanStepStatus.COMPLETED else PlanStepStatus.PENDING,
            detail = if (savedOffline) "Guardado en tu teléfono" else "No guardado en tu teléfono"
        )
        val content = buildString {
            appendLine("**${result.title}** (${result.sourceLabel})")
            appendLine()
            appendLine(result.body)
            if (result.sourceUrl.isNotBlank()) {
                appendLine()
                append("Fuente: ${result.sourceUrl}")
            }
        }.trim()
        val finalFlags = if (savedOffline) safetyFlags + "Indexado offline" else safetyFlags
        return AgentResponseEnvelope(
            content = content,
            engineBadge = badgeOverride,
            planSteps = steps,
            sourcesCited = listOf(result.title),
            safetyFlags = finalFlags,
            defaultPlanExpanded = false,
            inlineAction = if (savedOffline) ChatInlineAction(InlineActionType.OPEN_TAB_KNOWLEDGE, "Ver en Cerebro") else null,
            ragTelemetry = RagTelemetry(
                confidencePercent = 86,
                sourceLabel = "${result.sourceLabel} · ${result.title.take(36)}",
                engineTag = badgeOverride,
                latencyMs = latencyMs,
                snippet = result.summary.take(220),
                indexedAtMs = System.currentTimeMillis()
            )
        )
    }
}
