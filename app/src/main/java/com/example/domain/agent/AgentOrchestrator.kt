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
import com.example.data.model.PendingPermissionChange
import com.example.data.model.PendingWriteAction
import com.example.data.model.PermissionMode
import com.example.data.model.PlanStep
import com.example.data.model.PlanStepStatus
import com.example.domain.ai.GeminiEngine
import com.example.domain.connectors.ConnectorsManager
import com.example.domain.device.DeviceActionKind
import com.example.domain.device.DeviceActionRequest
import com.example.domain.device.DeviceControlBridge
import com.example.domain.knowledge.CompressionUtil
import com.example.domain.security.SafetyEngine
import com.example.domain.tools.LocalToolRequest
import com.example.domain.tools.ToolForgeEngine
import java.util.UUID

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
        executeLocalTool: suspend (LocalToolRequest) -> AgentResponseEnvelope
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
                engineBadge = "Guardrail",
                planSteps = listOf(
                    PlanStep(
                        index = 1,
                        title = "Inspección de Guardrails y Anti-Injection",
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
                    content = "Esto es todo lo que puedo hacer ahora mismo (estado real en vivo, **100% offline**):",
                    engineBadge = "CAPACIDADES · OFFLINE",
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
                            label = "Activar en Seguridad"
                        )
                        openLive -> ChatInlineAction(
                            type = InlineActionType.OPEN_LIVE_MODE,
                            label = "Abrir Modo Live"
                        )
                        else -> null
                    }
                )
            }

            IntentType.LEARN_KNOWLEDGE -> handleLearnKnowledge(
                topic = routed.learnTopic.orEmpty().ifBlank { safety.sanitizedText },
                autoSwitchOnline = routed.autoSwitchOnlineBeforeLearn,
                safetyFlags = safety.flags,
                getCurrentMode = getCurrentMode,
                applyModeCommand = applyModeCommand,
                learnFromSource = learnFromSource
            )

            IntentType.HARVEST_KNOWLEDGE -> handleHarvestKnowledge(
                topic = routed.learnTopic.orEmpty().ifBlank { safety.sanitizedText },
                autoSwitchOnline = routed.autoSwitchOnlineBeforeLearn,
                safetyFlags = safety.flags,
                getCurrentMode = getCurrentMode,
                applyModeCommand = applyModeCommand,
                harvestTopicLive = harvestTopicLive
            )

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
                val matchedCustomTool = findCustomToolByQuery(routed.cleanQuery.ifBlank { rawInput })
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
                    handleEncyclopediaQuery(
                        query = routed.cleanQuery.ifBlank { safety.sanitizedText },
                        sanitizedText = safety.sanitizedText,
                        asksForRelated = routed.asksForRelated,
                        currentMode = initialMode,
                        autoCacheOnlineAnswers = autoCacheOnlineAnswers,
                        safetyFlags = safety.flags,
                        searchOfflineKnowledge = searchOfflineKnowledge,
                        autoCacheAnswer = autoCacheAnswer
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
                detail = requestText.take(90)
            )
            return AgentResponseEnvelope(
                content = "La creación de herramientas propias está bloqueada porque el permiso **Auto-generar herramientas** está en **OFF**.\nActívalo primero para diseñar utilidades seguras (sin `eval()` ni código arbitrario).",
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
                content = "El modo **Air-Gapped** está activo. Desactívalo en Seguridad para que Gemini pueda diseñar la estructura declarativa de esta herramienta.",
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
                    reason = "Propuesta de herramienta validada (esperando HITL)",
                    detail = "${tool.name} (${tool.kind.displayName})"
                )
                AgentResponseEnvelope(
                    content = "Diseñé **${tool.name}** usando un esquema declarativo seguro (cero `eval()` ni código ejecutable). Revísala y confirma si deseas guardarla offline:",
                    engineBadge = "${tool.engineUsed} · HITL",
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
                    content = "No pude crear la herramienta de forma segura: ${err.localizedMessage ?: "error de validación"}.",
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
                content = "El modo **Air-Gapped** está activo y bloquea la cosecha online sobre «$topic».",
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
                } else null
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
        autoSwitchOnline: Boolean,
        safetyFlags: List<String>,
        getCurrentMode: () -> ExecutionMode,
        applyModeCommand: (ModeCommand) -> Pair<Boolean, String>,
        learnFromSource: suspend (String) -> Result<LearnedCardSummary>
    ): AgentResponseEnvelope {
        val steps = mutableListOf<PlanStep>()
        var mode = getCurrentMode()

        if (mode == ExecutionMode.AIR_GAPPED) {
            return AgentResponseEnvelope(
                content = "El modo **Air-Gapped** está activo, así que tengo bloqueado salir a internet para aprender «$topic».\nDesactívalo en Seguridad si deseas autorizar la adquisición online.",
                engineBadge = ExecutionMode.AIR_GAPPED.badgeLabel,
                planSteps = listOf(
                    PlanStep(1, "Verificar aislamiento Air-Gapped", "Mode Controller", PlanStepStatus.BLOCKED, "Salida online denegada")
                ),
                safetyFlags = safetyFlags,
                inlineAction = ChatInlineAction(
                    type = InlineActionType.OPEN_TAB_SECURITY,
                    label = "Abrir Seguridad"
                )
            )
        }

        if (autoSwitchOnline && mode != ExecutionMode.ONLINE_GEMINI) {
            val (switched, msg) = applyModeCommand(ModeCommand.ENABLE_ONLINE)
            mode = getCurrentMode()
            steps.add(
                PlanStep(
                    index = 1,
                    title = "Activar modo Online (Gemini)",
                    toolUsed = "Mode Controller",
                    status = if (switched) PlanStepStatus.COMPLETED else PlanStepStatus.BLOCKED,
                    detail = msg
                )
            )
        }

        if (!mode.canUseCloud()) {
            if (mode == ExecutionMode.ONLINE_NO_NETWORK) {
                return AgentResponseEnvelope(
                    content = "El modo Online está activo, pero el dispositivo no tiene conexión a internet en este momento para aprender «$topic».",
                    engineBadge = mode.badgeLabel,
                    planSteps = steps,
                    safetyFlags = safetyFlags
                )
            }
            return AgentResponseEnvelope(
                content = "Para aprender e indexar «$topic» necesito consultar Gemini Online.\n¿Me autorizas a activar el modo Online ahora?",
                engineBadge = mode.badgeLabel,
                planSteps = emptyList(),
                safetyFlags = safetyFlags,
                inlineAction = ChatInlineAction(
                    type = InlineActionType.ENABLE_ONLINE_AND_LEARN,
                    label = "Activar Online y Aprender",
                    payload = topic
                )
            )
        }

        // Execute real online learning + Deflater compression + Room indexing
        val result = learnFromSource(topic)
        return result.fold(
            onSuccess = { card ->
                steps.add(
                    PlanStep(
                        index = steps.size + 1,
                        title = "Extraer y sintetizar conocimiento con Gemini",
                        toolUsed = card.engineUsed,
                        status = PlanStepStatus.COMPLETED,
                        detail = card.title
                    )
                )
                steps.add(
                    PlanStep(
                        index = steps.size + 1,
                        title = "Comprimir e indexar en Room local",
                        toolUsed = "Deflater + BM25",
                        status = PlanStepStatus.COMPLETED,
                        detail = "${card.originalBytes} B → ${card.compressedBytes} B (${card.ratioPercent}%)"
                    )
                )
                AgentResponseEnvelope(
                    content = "Listo. He aprendido, comprimido y guardado **${card.title}** en tu Cerebro Offline.",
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
                val reason = err.localizedMessage ?: "Error al sintetizar la fuente."
                steps.add(
                    PlanStep(
                        index = steps.size + 1,
                        title = "Adquisición de fuente fallida",
                        toolUsed = "GeminiEngine",
                        status = PlanStepStatus.BLOCKED,
                        detail = reason.take(80)
                    )
                )
                AgentResponseEnvelope(
                    content = "No pude completar el aprendizaje de «$topic».\nMotivo: $reason",
                    engineBadge = mode.badgeLabel,
                    planSteps = steps,
                    safetyFlags = safetyFlags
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
                    PlanStep(1, "Verificar permiso en ${connector.displayName}", "ConnectorsManager", PlanStepStatus.BLOCKED, reason)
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
                content = "**${connector.displayName}** está conectado con permiso **${perm.displayName}** (L:${config.readCount} · E:${config.writeCount} · Bloq:${config.blockedCount}).",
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
                        PlanStep(1, "Validar política de menor privilegio", "ConnectorsManager", PlanStepStatus.BLOCKED, reason)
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
                target = when (connector) {
                    ConnectorType.WHATSAPP -> "Chat seleccionado (simulador)"
                    ConnectorType.GMAIL -> "Destinatario en borrador (simulador)"
                    ConnectorType.DRIVE -> "/AegisCore/nota_generada.md"
                },
                summary = "Escritura solicitada en ${connector.displayName}",
                payloadPreview = rawInput,
                sanitizedPayload = sanitizedText,
                piiRedactedCount = piiCount
            )
            return AgentResponseEnvelope(
                content = "Permiso válido (**${perm.displayName}**). Revisa y confirma antes de ejecutar esta escritura en **${connector.displayName}**.",
                engineBadge = "HITL Requerido",
                planSteps = listOf(
                    PlanStep(1, "Validar permiso ${perm.displayName}", "ConnectorsManager", PlanStepStatus.COMPLETED, "Autorizado para solicitar HITL"),
                    PlanStep(2, "Confirmación Human-in-the-Loop", "HITL Gate", PlanStepStatus.AWAITING_APPROVAL, "Pendiente de tu aprobación")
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
                    PlanStep(1, "Lectura en ${connector.displayName}", "ConnectorsManager", PlanStepStatus.BLOCKED, readResult.auditReason)
                ),
                safetyFlags = safetyFlags,
                inlineAction = ChatInlineAction(
                    type = InlineActionType.OPEN_TAB_CONNECTORS,
                    label = "Ir a Conectores"
                )
            )
        }

        val bullets = readResult.itemsRead.joinToString("\n• ", prefix = "• ")
        return AgentResponseEnvelope(
            content = "Lectura completada en **${connector.displayName}** (simulador local):\n\n$bullets",
            engineBadge = "${connector.displayName} · Lectura",
            planSteps = listOf(
                PlanStep(1, "Validar permiso ${perm.displayName}", "ConnectorsManager", PlanStepStatus.COMPLETED, "Lectura autorizada"),
                PlanStep(2, "Leer elementos en sandbox local", connector.displayName, PlanStepStatus.COMPLETED, "${readResult.itemsRead.size} elemento(s)")
            ),
            safetyFlags = safetyFlags,
            defaultPlanExpanded = false
        )
    }

    private suspend fun handleEncyclopediaQuery(
        query: String,
        sanitizedText: String,
        asksForRelated: Boolean,
        currentMode: ExecutionMode,
        autoCacheOnlineAnswers: Boolean,
        safetyFlags: List<String>,
        searchOfflineKnowledge: suspend (String) -> List<KnowledgeArticleUi>,
        autoCacheAnswer: suspend (String, String, String) -> Boolean
    ): AgentResponseEnvelope {
        val rawMatches = searchOfflineKnowledge(query)
        val top = rawMatches.firstOrNull()
        val hasStrongMatch = top != null && top.relevanceScore >= CompressionUtil.MIN_RELEVANCE_THRESHOLD

        // Scope Lock: ONLY include secondary articles if user asked OR relevance >= 75% of top match!
        val scopedMatches = if (hasStrongMatch && top != null) {
            val secondary = rawMatches.drop(1).filter { candidate ->
                asksForRelated ||
                    (candidate.relevanceScore >= 4.0 && candidate.relevanceScore >= top.relevanceScore * 0.75)
            }.take(2)
            listOf(top) + secondary
        } else {
            emptyList()
        }

        // If ONLINE · GEMINI is active, ALWAYS use Gemini so UI badge and execution engine never desync!
        if (currentMode.canUseCloud()) {
            val localContext = scopedMatches.joinToString("\n") { art ->
                "- ${art.title} (${art.category.displayName}): ${art.fullText}"
            }
            return try {
                val (reply, engineLabel) = geminiEngine.answerWithContext(
                    sanitizedPrompt = sanitizedText,
                    localRagContext = localContext
                )
                val cachedOffline = if (autoCacheOnlineAnswers && reply.length >= 40) {
                    autoCacheAnswer(query, reply, engineLabel)
                } else false
                val finalFlags = if (cachedOffline) safetyFlags + "Auto-guardado offline" else safetyFlags
                AgentResponseEnvelope(
                    content = reply,
                    engineBadge = engineLabel,
                    planSteps = if (scopedMatches.isNotEmpty()) {
                        listOf(
                            PlanStep(1, "Búsqueda local BM25", "Room RAG", PlanStepStatus.COMPLETED, "${scopedMatches.size} coincidencia(s) relevante(s)"),
                            PlanStep(2, "Síntesis con modelo online", engineLabel, PlanStepStatus.COMPLETED, "Sincronizado con modo Online")
                        )
                    } else emptyList(),
                    sourcesCited = scopedMatches.map { it.title },
                    safetyFlags = finalFlags,
                    compactSocial = scopedMatches.isEmpty() && !cachedOffline,
                    defaultPlanExpanded = false
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val errorText = e.localizedMessage ?: "Error temporal de red o App Check"
                if (hasStrongMatch && top != null) {
                    AgentResponseEnvelope(
                        content = "No pude contactar a Gemini ($errorText), pero encontré esta coincidencia exacta en tu índice offline:\n\n**${top.title}**\n${top.fullText}",
                        engineBadge = "Offline (Respaldo)",
                        sourcesCited = listOf(top.title),
                        safetyFlags = safetyFlags
                    )
                } else {
                    AgentResponseEnvelope(
                        content = "No pude conectar con Gemini Online ($errorText) y no hay una coincidencia exacta en tu índice offline para esta consulta.",
                        engineBadge = ExecutionMode.ONLINE_NO_NETWORK.badgeLabel,
                        safetyFlags = safetyFlags,
                        compactSocial = true
                    )
                }
            }
        }

        // Offline / Air-Gapped strict Scope Lock answer
        if (hasStrongMatch && top != null) {
            val body = buildString {
                append("**${top.title}** (${top.category.displayName})\n")
                append(top.fullText)
                if (scopedMatches.size > 1) {
                    append("\n\nRelacionado:\n")
                    scopedMatches.drop(1).forEach { rel ->
                        append("• ${rel.title}\n")
                    }
                }
            }.trim()

            return AgentResponseEnvelope(
                content = body,
                engineBadge = currentMode.badgeLabel,
                planSteps = listOf(
                    PlanStep(
                        index = 1,
                        title = "Búsqueda BM25 en índice local",
                        toolUsed = "Room + Deflater",
                        status = PlanStepStatus.COMPLETED,
                        detail = "Relevancia ${String.format("%.1f", top.relevanceScore)} · ${top.compressionRatioPercent}% compresión"
                    )
                ),
                sourcesCited = scopedMatches.map { it.title },
                safetyFlags = safetyFlags,
                defaultPlanExpanded = false
            )
        }

        // Honest miss — zero fabricated or unrelated articles!
        val offerOnline = currentMode != ExecutionMode.AIR_GAPPED
        val missText = when (currentMode) {
            ExecutionMode.AIR_GAPPED -> "No tengo información exacta sobre eso en mi índice local y el modo **Air-Gapped** bloquea salir a internet."
            ExecutionMode.ONLINE_NO_NETWORK -> "No hay coincidencia exacta en tu índice local y ahora mismo el dispositivo no tiene conexión a internet."
            else -> "No encontré una coincidencia exacta en tu índice offline para eso."
        }
        return AgentResponseEnvelope(
            content = missText,
            engineBadge = currentMode.badgeLabel,
            planSteps = emptyList(),
            safetyFlags = safetyFlags,
            compactSocial = true,
            inlineAction = when {
                offerOnline && currentMode == ExecutionMode.OFFLINE_LOCAL -> ChatInlineAction(
                    type = InlineActionType.ENABLE_ONLINE_AND_QUERY,
                    label = "Activar Online y Buscar",
                    payload = query
                )
                currentMode == ExecutionMode.AIR_GAPPED -> ChatInlineAction(
                    type = InlineActionType.OPEN_TAB_SECURITY,
                    label = "Ir a Seguridad"
                )
                else -> null
            }
        )
    }
}
