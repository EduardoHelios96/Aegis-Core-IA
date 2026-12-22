package com.example.data.repository

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import com.example.data.local.AegisDatabase
import com.example.data.local.ChatMessageEntity
import com.example.data.local.CustomToolEntity
import com.example.data.local.InfiniteBrainStore
import com.example.data.local.KnowledgeArticleEntity
import com.example.data.local.LocalNoteEntity
import com.example.data.local.PreferencesManager
import com.example.data.local.SeedKnowledge
import com.example.data.model.AttachedFileSummary
import com.example.data.model.AuditDecision
import com.example.data.model.AuditLogUi
import com.example.data.model.AuditOperation
import com.example.data.model.CapabilitiesCardSummary
import com.example.data.model.CapabilitiesSection
import com.example.data.model.ChatInlineAction
import com.example.data.model.ChatMessageUi
import com.example.data.model.ConnectorStateUi
import com.example.data.model.ConnectorType
import com.example.data.model.CustomToolDefinition
import com.example.data.model.DeviceDiagnostics
import com.example.data.model.ExecutionMode
import com.example.data.model.HarvestProgressSummary
import com.example.data.model.InlineActionType
import com.example.data.model.KnowledgeArticleUi
import com.example.data.model.KnowledgeCategory
import com.example.data.model.KnowledgeStats
import com.example.data.model.LearnedCardSummary
import com.example.data.model.LocalUtilityCardSummary
import com.example.data.model.MessageSender
import com.example.data.model.PendingCustomToolProposal
import com.example.data.model.PendingPermissionChange
import com.example.data.model.PendingWriteAction
import com.example.data.model.PermissionMode
import com.example.data.model.PermissionTargetKind
import com.example.data.model.PlanStep
import com.example.data.model.PlanStepStatus
import com.example.domain.agent.AgentOrchestrator
import com.example.domain.agent.ModeCommand
import com.example.domain.ai.GeminiEngine
import com.example.domain.ai.SynthesizedKnowledge
import com.example.domain.connectors.ConnectorsManager
import com.example.domain.device.DeviceControlBridge
import com.example.domain.files.FileReaderEngine
import com.example.domain.knowledge.CompressionUtil
import com.example.domain.knowledge.KnowledgeHarvester
import com.example.domain.security.SafetyEngine
import com.example.domain.tools.LocalToolsCoordinator
import com.example.domain.tools.ToolForgeEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class LearnResult(
    val articleTitle: String,
    val category: String,
    val originalBytes: Int,
    val compressedBytes: Int,
    val ratioPercent: Int,
    val engineUsed: String
)

class AegisRepository(private val context: Context) {
    private val db = AegisDatabase.getInstance(context)
    private val knowledgeDao = db.knowledgeDao()
    private val connectorDao = db.connectorDao()
    private val auditLogDao = db.auditLogDao()
    private val chatDao = db.chatDao()
    private val localNoteDao = db.localNoteDao()
    private val customToolDao = db.customToolDao()

    val infiniteBrainStore = InfiniteBrainStore(
        context = context,
        knowledgeDao = knowledgeDao,
        customToolDao = customToolDao,
        localNoteDao = localNoteDao,
        auditLogDao = auditLogDao
    )

    val prefs = PreferencesManager(context)
    val safetyEngine = SafetyEngine()
    val geminiEngine = GeminiEngine()
    val connectorsManager = ConnectorsManager(connectorDao, auditLogDao, safetyEngine)
    val deviceControlBridge = DeviceControlBridge(connectorsManager)
    val fileReaderEngine = FileReaderEngine(context, safetyEngine)
    val knowledgeHarvester = KnowledgeHarvester(
        knowledgeDao = knowledgeDao,
        geminiEngine = geminiEngine,
        safetyEngine = safetyEngine,
        connectorsManager = connectorsManager,
        deviceFreeBytesProvider = { infiniteBrainStore.getRealDeviceStorageTelemetry().freeDeviceBytes }
    )
    val localToolsCoordinator = LocalToolsCoordinator(
        localNoteDao = localNoteDao,
        knowledgeDao = knowledgeDao,
        connectorsManager = connectorsManager,
        prefs = prefs,
        customToolsCountProvider = { infiniteBrainStore.getAllCustomToolsOnce().size }
    )
    private val agentOrchestrator = AgentOrchestrator(safetyEngine, connectorsManager, geminiEngine, deviceControlBridge)

    val articlesFlow: Flow<List<KnowledgeArticleUi>> = infiniteBrainStore.observeKnowledgeEntries().map { rows ->
        rows.map { it.toUi() }
    }

    val customToolsFlow: Flow<List<CustomToolDefinition>> = infiniteBrainStore.observeCustomTools().map { rows ->
        rows.mapNotNull { entity ->
            ToolForgeEngine.fromJson(entity.definitionJson)?.copy(
                usageCount = entity.usageCount,
                createdAtMs = entity.createdAtMs
            )
        }
    }

    val knowledgeStatsFlow: Flow<KnowledgeStats> = combine(articlesFlow, customToolsFlow) { list, tools ->
        val orig = list.sumOf { it.originalBytes.toLong() }
        val comp = list.sumOf { it.compressedBytes.toLong() }
        val avg = if (orig > 0L) (((orig - comp).toDouble() / orig.toDouble()) * 100.0).toInt().coerceIn(0, 95) else 0
        val storage = infiniteBrainStore.getRealDeviceStorageTelemetry()
        KnowledgeStats(
            articleCount = list.size,
            totalOriginalBytes = orig,
            totalCompressedBytes = comp,
            averageRatioPercent = avg,
            seedCount = list.count { it.isSeed },
            learnedCount = list.count { !it.isSeed },
            customToolsCount = tools.size,
            deviceFreeBytes = storage.freeDeviceBytes,
            deviceTotalBytes = storage.totalDeviceBytes,
            dbFileBytes = storage.dbFileBytes,
            usingInMemoryFallback = storage.usingInMemoryFallback
        )
    }

    val connectorsFlow: Flow<List<ConnectorStateUi>> = connectorDao.observeAll().map { rows ->
        val order = listOf(ConnectorType.WHATSAPP, ConnectorType.GMAIL, ConnectorType.DRIVE)
        order.mapNotNull { type ->
            val entity = rows.firstOrNull { it.connectorKey == type.name } ?: return@mapNotNull null
            ConnectorStateUi(
                type = type,
                isConnected = entity.isConnected,
                permissionMode = PermissionMode.fromString(entity.permissionMode),
                lastSyncMs = entity.lastSyncMs,
                readCount = entity.readCount,
                writeCount = entity.writeCount,
                blockedCount = entity.blockedCount
            )
        }
    }

    val auditLogsFlow: Flow<List<AuditLogUi>> = auditLogDao.observeRecent().map { rows ->
        rows.map { row ->
            AuditLogUi(
                id = row.id,
                timestampMs = row.timestampMs,
                service = row.service,
                operation = runCatching { AuditOperation.valueOf(row.operation) }.getOrDefault(AuditOperation.SECURITY),
                decision = runCatching { AuditDecision.valueOf(row.decision) }.getOrDefault(AuditDecision.ALLOWED),
                reason = row.reason,
                detail = row.detail
            )
        }
    }

    val messagesFlow: Flow<List<ChatMessageUi>> = chatDao.observeMessages().map { rows ->
        rows.map { it.toUi() }
    }

    fun currentExecutionMode(): ExecutionMode {
        val airGapped = prefs.airGappedMode.value
        val onlinePref = prefs.preferOnlineGemini.value
        val hasNet = isNetworkAvailable()
        return when {
            airGapped -> ExecutionMode.AIR_GAPPED
            onlinePref && hasNet -> ExecutionMode.ONLINE_GEMINI
            onlinePref && !hasNet -> ExecutionMode.ONLINE_NO_NETWORK
            else -> ExecutionMode.OFFLINE_LOCAL
        }
    }

    private fun applyModeCommand(command: ModeCommand): Pair<Boolean, String> {
        return when (command) {
            ModeCommand.ENABLE_AIR_GAPPED -> {
                prefs.setAirGappedMode(true)
                true to "Modo **Air-Gapped** activado. Todo tráfico online queda bloqueado."
            }
            ModeCommand.DISABLE_AIR_GAPPED -> {
                prefs.setAirGappedMode(false)
                true to "Modo **Air-Gapped** desactivado. Sigues en **OFFLINE LOCAL** hasta que actives Online."
            }
            ModeCommand.ENABLE_ONLINE -> {
                if (prefs.airGappedMode.value) {
                    false to "No puedo activar el modo Online mientras **Air-Gapped** esté encendido en Seguridad."
                } else {
                    prefs.setPreferOnlineGemini(true)
                    if (isNetworkAvailable()) {
                        true to "Listo, modo **ONLINE · GEMINI** activado."
                    } else {
                        true to "Preferencia **Online** activada, aunque ahora no detecto conexión a internet."
                    }
                }
            }
            ModeCommand.ENABLE_OFFLINE -> {
                prefs.setPreferOnlineGemini(false)
                true to "Listo, volvimos a **OFFLINE LOCAL**."
            }
        }
    }

    suspend fun initializeIfNeeded() = withContext(Dispatchers.IO) {
        // Additive seed sync: upgrades existing 18-doc installs to 66+ docs WITHOUT deleting notes, files, or learned entries!
        seedKnowledgeInternal()
        connectorsManager.ensureSeeded()
        if (chatDao.count() == 0) {
            insertWelcomeMessage()
        }
    }

    private suspend fun seedKnowledgeInternal() {
        val existingTitlesNorm = knowledgeDao.getAllArticlesOnce()
            .map { CompressionUtil.normalizeText(it.title) }
            .toSet()
        val now = System.currentTimeMillis()
        val missingSpecs = SeedKnowledge.articles.filter {
            CompressionUtil.normalizeText(it.title) !in existingTitlesNorm
        }
        if (missingSpecs.isEmpty()) return

        val entities = missingSpecs.mapIndexed { idx, spec ->
            val bundle = CompressionUtil.compress(spec.body)
            KnowledgeArticleEntity(
                title = spec.title,
                category = spec.category.name,
                summary = spec.summary,
                compressedPayloadBase64 = bundle.base64Data,
                searchTokens = CompressionUtil.buildIndexString(spec.title, spec.summary, spec.body, spec.tags),
                tagsCsv = spec.tags.joinToString(","),
                sourceLabel = spec.sourceLabel,
                sourceUrl = "local://seed/${spec.category.name.lowercase()}",
                originalBytes = bundle.originalBytes,
                compressedBytes = bundle.compressedBytes,
                compressionRatioPercent = bundle.ratioPercent,
                createdAtMs = now - (idx * 10_000L),
                isSeed = true
            )
        }
        knowledgeDao.insertAll(entities)
    }

    private suspend fun insertWelcomeMessage() {
        chatDao.insert(
            ChatMessageEntity(
                sender = MessageSender.AGENT.name,
                content = "¡Hola! Soy **Aegis Core**, tu agente personal offline-first. Escríbeme con naturalidad, pregúntame de tu base local o pídeme activar el modo Online para aprender nuevos temas.",
                engineBadge = currentExecutionMode().badgeLabel,
                timestampMs = System.currentTimeMillis(),
                planStepsJson = "",
                sourcesCitedCsv = "",
                pendingActionJson = "",
                safetyFlagsCsv = "",
                uiMetaJson = encodeUiMeta(
                    showBadge = false,
                    defaultPlanExpanded = false,
                    compactSocial = true,
                    inlineAction = null,
                    learnedCard = null
                )
            )
        )
    }

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun getDeviceDiagnostics(): DeviceDiagnostics {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalGb = if (memInfo.totalMem > 0) String.format("%.1f GB", memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)) else "N/D"
        val availGb = if (memInfo.availMem > 0) String.format("%.1f GB", memInfo.availMem / (1024.0 * 1024.0 * 1024.0)) else "N/D"
        return DeviceDiagnostics(
            modelName = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}",
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            cpuCores = Runtime.getRuntime().availableProcessors(),
            totalRamGb = totalGb,
            availableRamGb = availGb,
            edgeRuntimeTarget = "Listo para MediaPipe LLM / Gemma 4 / LiteRT-LM"
        )
    }

    suspend fun searchOffline(query: String, allOverride: List<KnowledgeArticleEntity>? = null): List<KnowledgeArticleUi> =
        withContext(Dispatchers.IO) {
            val all = allOverride ?: knowledgeDao.getAllArticlesOnce()
            if (query.isBlank()) return@withContext all.map { it.toUi() }

            val queryTokens = CompressionUtil.tokenize(query).distinct()
            if (queryTokens.isEmpty()) return@withContext emptyList()

            val dfCache = queryTokens.associateWith { qt ->
                all.count { entity ->
                    val haystack = "${entity.searchTokens} ${CompressionUtil.normalizeText(entity.title)} ${CompressionUtil.normalizeText(entity.tagsCsv)}"
                    Regex("\\b${Regex.escape(qt)}\\b").containsMatchIn(haystack)
                }
            }

            all.map { entity ->
                val score = CompressionUtil.scoreBm25(
                    query = query,
                    title = entity.title,
                    tagsCsv = entity.tagsCsv,
                    indexTokens = entity.searchTokens,
                    summary = entity.summary,
                    totalDocs = all.size.coerceAtLeast(1),
                    docFrequencyProvider = { token -> dfCache[token] ?: 1 }
                )
                entity.toUi(relevanceScore = score)
            }.filter { it.relevanceScore >= CompressionUtil.MIN_RELEVANCE_THRESHOLD }
                .sortedByDescending { it.relevanceScore }
        }

    suspend fun sendAgentPrompt(
        rawText: String,
        onModeMayHaveChanged: () -> Unit = {}
    ): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        chatDao.insert(
            ChatMessageEntity(
                sender = MessageSender.USER.name,
                content = rawText.trim(),
                engineBadge = "",
                timestampMs = now,
                planStepsJson = "",
                sourcesCitedCsv = "",
                pendingActionJson = "",
                safetyFlagsCsv = "",
                uiMetaJson = ""
            )
        )

        val response = agentOrchestrator.processUserGoal(
            rawInput = rawText.trim(),
            strictShield = prefs.strictPromptShield.value,
            redactPii = prefs.piiRedactionEnabled.value,
            accessibilityPermissionEnabled = prefs.accessibilityControlEnabled.value,
            toolForgeEnabled = prefs.toolForgeEnabled.value,
            autoCacheOnlineAnswers = prefs.autoCacheOnlineAnswers.value,
            getCurrentMode = { currentExecutionMode() },
            applyModeCommand = { cmd ->
                val res = applyModeCommand(cmd)
                onModeMayHaveChanged()
                res
            },
            searchOfflineKnowledge = { q -> searchOffline(q) },
            learnFromSource = { topic ->
                learnFromSource(topic, null).map { lr ->
                    LearnedCardSummary(
                        title = lr.articleTitle,
                        category = lr.category,
                        originalBytes = lr.originalBytes,
                        compressedBytes = lr.compressedBytes,
                        ratioPercent = lr.ratioPercent,
                        engineUsed = lr.engineUsed
                    )
                }
            },
            harvestTopicLive = { topic -> harvestTopicIntoLiveChatMessage(topic) },
            synthesizeCustomTool = { reqText -> runCatching { geminiEngine.synthesizeCustomTool(reqText) } },
            findCustomToolByQuery = { q ->
                val saved = infiniteBrainStore.getAllCustomToolsOnce()
                    .mapNotNull { ToolForgeEngine.fromJson(it.definitionJson)?.copy(usageCount = it.usageCount, createdAtMs = it.createdAtMs) }
                ToolForgeEngine.matchCustomToolByPrompt(q, saved)
            },
            autoCacheAnswer = { query, answer, engineLabel -> autoCacheOnlineAnswer(query, answer, engineLabel) },
            buildCapabilitiesSnapshot = { localToolsCoordinator.buildCapabilitiesSnapshot() },
            executeLocalTool = { toolReq -> localToolsCoordinator.execute(toolReq) }
        )

        if (!response.alreadyInsertedInChat) {
            chatDao.insert(
                ChatMessageEntity(
                    sender = if (response.isSecurityBlocked) MessageSender.SYSTEM_SECURITY.name else MessageSender.AGENT.name,
                    content = response.content,
                    engineBadge = response.engineBadge,
                    timestampMs = System.currentTimeMillis(),
                    planStepsJson = encodePlanSteps(response.planSteps),
                    sourcesCitedCsv = response.sourcesCited.joinToString("|"),
                    pendingActionJson = response.pendingAction?.let { encodePendingAction(it) }.orEmpty(),
                    safetyFlagsCsv = response.safetyFlags.joinToString("|"),
                    uiMetaJson = encodeUiMeta(
                        showBadge = response.showEngineBadge,
                        defaultPlanExpanded = response.defaultPlanExpanded,
                        compactSocial = response.compactSocial,
                        inlineAction = response.inlineAction,
                        learnedCard = response.learnedCard,
                        attachedFile = response.attachedFile,
                        secondaryActions = response.secondaryActions,
                        capabilitiesCard = response.capabilitiesCard,
                        utilityCard = response.utilityCard,
                        pendingPermissionChange = response.pendingPermissionChange,
                        harvestProgress = response.harvestProgress,
                        pendingToolProposal = response.pendingToolProposal
                    )
                )
            )
        }
        response.content to response.openLiveModeRequested
    }

    private suspend fun harvestTopicIntoLiveChatMessage(topic: String): HarvestProgressSummary {
        val initialProg = HarvestProgressSummary(
            topic = topic,
            totalSteps = 5,
            completedSteps = 0,
            currentLabel = "Iniciando motor de cosecha y compresión..."
        )
        val msgId = chatDao.insert(
            ChatMessageEntity(
                sender = MessageSender.AGENT.name,
                content = "Cosechando y comprimiendo conocimiento real sobre **$topic** para tu Cerebro Offline:",
                engineBadge = "KnowledgeHarvester",
                timestampMs = System.currentTimeMillis(),
                planStepsJson = "",
                sourcesCitedCsv = "",
                pendingActionJson = "",
                safetyFlagsCsv = "",
                uiMetaJson = encodeUiMeta(
                    showBadge = true,
                    defaultPlanExpanded = false,
                    compactSocial = false,
                    inlineAction = ChatInlineAction(InlineActionType.OPEN_TAB_KNOWLEDGE, "Ver en Cerebro"),
                    learnedCard = null,
                    harvestProgress = initialProg
                )
            )
        )

        return knowledgeHarvester.harvestTopic(
            topicOrUrl = topic,
            preferredCategory = null,
            strictShield = prefs.strictPromptShield.value,
            maxSubtopics = 5,
            onProgress = { progress ->
                chatDao.updateUiMetaJson(
                    messageId = msgId,
                    uiMetaJson = encodeUiMeta(
                        showBadge = true,
                        defaultPlanExpanded = false,
                        compactSocial = false,
                        inlineAction = ChatInlineAction(InlineActionType.OPEN_TAB_KNOWLEDGE, "Ver en Cerebro"),
                        learnedCard = null,
                        harvestProgress = progress
                    )
                )
            }
        )
    }

    private suspend fun autoCacheOnlineAnswer(query: String, answer: String, engineLabel: String): Boolean {
        val cleanTitle = query.trim().trim('¿', '?', '¡', '!', ' ').replaceFirstChar { it.uppercase() }.take(72)
        if (cleanTitle.length < 4) return false
        val postSafety = safetyEngine.evaluateInput(answer, strictShield = prefs.strictPromptShield.value, redactPii = true)
        if (!postSafety.isAllowed) return false
        val tags = CompressionUtil.tokenize("$cleanTitle ${postSafety.sanitizedText}").distinct().take(6)
        val synth = SynthesizedKnowledge(
            title = cleanTitle,
            category = inferCategoryFromText("$cleanTitle ${postSafety.sanitizedText}"),
            summary = postSafety.sanitizedText.replace('\n', ' ').take(150).trim(),
            body = postSafety.sanitizedText.take(2500).trim(),
            tags = tags.ifEmpty { listOf("cache", "online") },
            engineUsed = engineLabel
        )
        val result = knowledgeHarvester.upsertDeduplicated(
            synthesized = synth,
            sourceLabel = "Caché Online · Auto",
            sourceUrl = "cache://online/${System.currentTimeMillis()}"
        )
        return result.isSuccess
    }

    private fun inferCategoryFromText(text: String): KnowledgeCategory {
        val norm = CompressionUtil.normalizeText(text)
        return when {
            Regex("\\b(salud|medico|sintoma|primeros auxilios|sueno|ejercicio|nutricion|agua|fisiologia)\\b").containsMatchIn(norm) -> KnowledgeCategory.SALUD
            Regex("\\b(ley|contrato|rgpd|derecho|impuesto|negocio|finanza|patente|licencia)\\b").containsMatchIn(norm) -> KnowledgeCategory.DERECHO
            Regex("\\b(historia|guerra|imperio|siglo|revolucion|cultura|mitologia|grecia|roma)\\b").containsMatchIn(norm) -> KnowledgeCategory.HISTORIA
            Regex("\\b(idioma|ingles|frances|italiano|ruso|japones|traduccion|gramatica|fonetica)\\b").containsMatchIn(norm) -> KnowledgeCategory.IDIOMAS
            Regex("\\b(fisica|quimica|biologia|adn|cuantica|celula|planeta|estrella|neurona|ciencia)\\b").containsMatchIn(norm) -> KnowledgeCategory.CIENCIA
            else -> KnowledgeCategory.TECNOLOGIA
        }
    }

    suspend fun attachAndAnalyzeOfflineFile(uri: android.net.Uri): Result<AttachedFileSummary> =
        withContext(Dispatchers.IO) {
            val res = fileReaderEngine.readUriOffline(uri, strictShield = prefs.strictPromptShield.value)
            res.onSuccess { summary ->
                connectorsManager.logAudit(
                    service = "Lector Offline",
                    operation = AuditOperation.READ,
                    decision = if (summary.injectionBlocked) AuditDecision.SANITIZED else AuditDecision.ALLOWED,
                    reason = "${summary.statusLabel} (${summary.extension})",
                    detail = "${summary.fileName} · ${summary.detailsLine}"
                )
                chatDao.insert(
                    ChatMessageEntity(
                        sender = MessageSender.AGENT.name,
                        content = "Archivo **${summary.fileName}** procesado 100% offline. Puedes guardarlo comprimido en tu Cerebro Offline.",
                        engineBadge = summary.statusLabel,
                        timestampMs = System.currentTimeMillis(),
                        planStepsJson = "",
                        sourcesCitedCsv = "",
                        pendingActionJson = "",
                        safetyFlagsCsv = if (summary.injectionBlocked) "Prompt Injection neutralizado" else "",
                        uiMetaJson = encodeUiMeta(
                            showBadge = true,
                            defaultPlanExpanded = false,
                            compactSocial = false,
                            inlineAction = ChatInlineAction(
                                type = InlineActionType.SAVE_FILE_TO_BRAIN,
                                label = "Guardar en Cerebro Offline",
                                payload = summary.fileName
                            ),
                            learnedCard = null,
                            attachedFile = summary
                        )
                    )
                )
            }.onFailure { err ->
                connectorsManager.logAudit(
                    service = "Lector Offline",
                    operation = AuditOperation.READ,
                    decision = AuditDecision.BLOCKED,
                    reason = "Error al leer archivo local",
                    detail = err.localizedMessage ?: "URI inválida"
                )
            }
            res
        }

    suspend fun saveAttachedFileToBrain(file: AttachedFileSummary): LearnResult = withContext(Dispatchers.IO) {
        val bundle = CompressionUtil.compress(file.extractedText.ifBlank { file.summary })
        val category = when (file.extension.lowercase()) {
            "csv", "xlsx", "json", "html", "htm" -> KnowledgeCategory.TECNOLOGIA
            "pdf", "docx" -> KnowledgeCategory.DERECHO
            else -> KnowledgeCategory.CIENCIA
        }
        val title = file.fileName.substringBeforeLast('.').ifBlank { file.fileName }
        val tags = listOf("archivo", file.extension.lowercase(), "offline")
        knowledgeDao.insert(
            KnowledgeArticleEntity(
                title = title,
                category = category.name,
                summary = file.summary,
                compressedPayloadBase64 = bundle.base64Data,
                searchTokens = CompressionUtil.buildIndexString(title, file.summary, file.extractedText, tags),
                tagsCsv = tags.joinToString(","),
                sourceLabel = "Archivo Local · ${file.extension}",
                sourceUrl = "local://file/${file.fileName}",
                originalBytes = bundle.originalBytes,
                compressedBytes = bundle.compressedBytes,
                compressionRatioPercent = bundle.ratioPercent,
                createdAtMs = System.currentTimeMillis(),
                isSeed = false
            )
        )
        connectorsManager.logAudit(
            service = "Cerebro Offline",
            operation = AuditOperation.KNOWLEDGE,
            decision = AuditDecision.ALLOWED,
            reason = "Archivo indexado (${bundle.ratioPercent}% ahorro)",
            detail = file.fileName
        )
        LearnResult(
            articleTitle = title,
            category = category.displayName,
            originalBytes = bundle.originalBytes,
            compressedBytes = bundle.compressedBytes,
            ratioPercent = bundle.ratioPercent,
            engineUsed = "Lector Offline"
        )
    }

    suspend fun recordCameraSnapshotSummary(width: Int, height: Int) = withContext(Dispatchers.IO) {
        val msg = "Captura de cámara recibida localmente (${width}×${height} px). Lista para inspección visual o consulta OCR."
        chatDao.insert(
            ChatMessageEntity(
                sender = MessageSender.AGENT.name,
                content = msg,
                engineBadge = "Cámara · HUD Local",
                timestampMs = System.currentTimeMillis(),
                planStepsJson = "",
                sourcesCitedCsv = "",
                pendingActionJson = "",
                safetyFlagsCsv = "",
                uiMetaJson = encodeUiMeta(
                    showBadge = true,
                    defaultPlanExpanded = false,
                    compactSocial = true,
                    inlineAction = null,
                    learnedCard = null,
                    attachedFile = null
                )
            )
        )
    }

    suspend fun resolveHitlAction(message: ChatMessageUi, approve: Boolean) = withContext(Dispatchers.IO) {
        val action = message.pendingAction ?: return@withContext
        val updatedAction = action.copy(resolved = true, approved = approve)
        val updatedPlan = message.planSteps.map { step ->
            if (step.status == PlanStepStatus.AWAITING_APPROVAL) {
                step.copy(
                    status = if (approve) PlanStepStatus.COMPLETED else PlanStepStatus.BLOCKED,
                    detail = if (approve) "Aprobado por el usuario (HITL)" else "Cancelado por el usuario"
                )
            } else {
                step
            }
        }
        chatDao.updateActionAndPlan(
            messageId = message.id,
            pendingJson = encodePendingAction(updatedAction),
            planJson = encodePlanSteps(updatedPlan)
        )

        if (approve) {
            val result = connectorsManager.executeWrite(
                type = action.connector,
                target = action.target,
                payload = action.sanitizedPayload,
                userApprovedHitl = true
            )
            chatDao.insert(
                ChatMessageEntity(
                    sender = if (result.allowed) MessageSender.AGENT.name else MessageSender.SYSTEM_SECURITY.name,
                    content = if (result.allowed) {
                        "Acción ejecutada en entorno seguro:\n${result.message}"
                    } else {
                        result.message
                    },
                    engineBadge = if (result.allowed) "HITL Ejecutado" else "HITL Bloqueado",
                    timestampMs = System.currentTimeMillis(),
                    planStepsJson = "",
                    sourcesCitedCsv = "",
                    pendingActionJson = "",
                    safetyFlagsCsv = "",
                    uiMetaJson = encodeUiMeta(
                        showBadge = true,
                        defaultPlanExpanded = false,
                        compactSocial = true,
                        inlineAction = null,
                        learnedCard = null
                    )
                )
            )
        } else {
            connectorsManager.logAudit(
                service = action.connector.displayName,
                operation = AuditOperation.WRITE,
                decision = AuditDecision.BLOCKED,
                reason = "Rechazado manualmente por el usuario (HITL)",
                detail = "La acción propuesta no fue ejecutada."
            )
            chatDao.insert(
                ChatMessageEntity(
                    sender = MessageSender.SYSTEM_SECURITY.name,
                    content = "Escritura en **${action.connector.displayName}** cancelada. No se realizó ningún cambio.",
                    engineBadge = "HITL Cancelado",
                    timestampMs = System.currentTimeMillis(),
                    planStepsJson = "",
                    sourcesCitedCsv = "",
                    pendingActionJson = "",
                    safetyFlagsCsv = "",
                    uiMetaJson = encodeUiMeta(
                        showBadge = true,
                        defaultPlanExpanded = false,
                        compactSocial = true,
                        inlineAction = null,
                        learnedCard = null
                    )
                )
            )
        }
    }

    suspend fun resolvePermissionChange(message: ChatMessageUi, approve: Boolean) = withContext(Dispatchers.IO) {
        val pending = message.pendingPermissionChange ?: return@withContext
        val updatedPending = pending.copy(resolved = true, approved = approve)
        val updatedMeta = encodeUiMeta(
            showBadge = message.showEngineBadge,
            defaultPlanExpanded = message.defaultPlanExpanded,
            compactSocial = message.compactSocial,
            inlineAction = message.inlineAction,
            learnedCard = message.learnedCard,
            attachedFile = message.attachedFile,
            secondaryActions = message.secondaryActions,
            capabilitiesCard = message.capabilitiesCard,
            utilityCard = message.utilityCard,
            pendingPermissionChange = updatedPending
        )
        chatDao.updateUiMetaJson(message.id, updatedMeta)

        if (approve) {
            localToolsCoordinator.applyApprovedPermissionChange(pending)
            chatDao.insert(
                ChatMessageEntity(
                    sender = MessageSender.AGENT.name,
                    content = "Permiso confirmado: **${pending.summary}**.",
                    engineBadge = "Permiso Actualizado",
                    timestampMs = System.currentTimeMillis(),
                    planStepsJson = "",
                    sourcesCitedCsv = "",
                    pendingActionJson = "",
                    safetyFlagsCsv = "",
                    uiMetaJson = encodeUiMeta(
                        showBadge = true,
                        defaultPlanExpanded = false,
                        compactSocial = true,
                        inlineAction = null,
                        learnedCard = null
                    )
                )
            )
        } else {
            connectorsManager.logAudit(
                service = pending.targetName,
                operation = AuditOperation.SECURITY,
                decision = AuditDecision.BLOCKED,
                reason = "Ampliación de permiso rechazada (HITL)",
                detail = pending.summary
            )
            chatDao.insert(
                ChatMessageEntity(
                    sender = MessageSender.SYSTEM_SECURITY.name,
                    content = "Cambio de permiso cancelado (**${pending.targetName}**). Tu configuración sigue protegida.",
                    engineBadge = "HITL Cancelado",
                    timestampMs = System.currentTimeMillis(),
                    planStepsJson = "",
                    sourcesCitedCsv = "",
                    pendingActionJson = "",
                    safetyFlagsCsv = "",
                    uiMetaJson = encodeUiMeta(
                        showBadge = true,
                        defaultPlanExpanded = false,
                        compactSocial = true,
                        inlineAction = null,
                        learnedCard = null
                    )
                )
            )
        }
    }

    suspend fun resolveToolProposal(message: ChatMessageUi, approve: Boolean): Result<String> = withContext(Dispatchers.IO) {
        val proposal = message.pendingToolProposal ?: return@withContext Result.failure(IllegalStateException("Propuesta no encontrada."))
        val updatedProposal = proposal.copy(resolved = true, approved = approve)
        val updatedMeta = encodeUiMeta(
            showBadge = message.showEngineBadge,
            defaultPlanExpanded = message.defaultPlanExpanded,
            compactSocial = message.compactSocial,
            inlineAction = message.inlineAction,
            learnedCard = message.learnedCard,
            attachedFile = message.attachedFile,
            secondaryActions = message.secondaryActions,
            capabilitiesCard = message.capabilitiesCard,
            utilityCard = message.utilityCard,
            pendingPermissionChange = message.pendingPermissionChange,
            harvestProgress = message.harvestProgress,
            pendingToolProposal = updatedProposal
        )
        chatDao.updateUiMetaJson(message.id, updatedMeta)

        if (!approve) {
            connectorsManager.logAudit(
                service = "ToolForge",
                operation = AuditOperation.SECURITY,
                decision = AuditDecision.BLOCKED,
                reason = "Propuesta de herramienta rechazada (HITL)",
                detail = proposal.tool.name
            )
            chatDao.insert(
                ChatMessageEntity(
                    sender = MessageSender.SYSTEM_SECURITY.name,
                    content = "Herramienta **${proposal.tool.name}** cancelada. No se guardó nada.",
                    engineBadge = "ToolForge · Cancelado",
                    timestampMs = System.currentTimeMillis(),
                    planStepsJson = "",
                    sourcesCitedCsv = "",
                    pendingActionJson = "",
                    safetyFlagsCsv = "",
                    uiMetaJson = encodeUiMeta(showBadge = true, defaultPlanExpanded = false, compactSocial = true, inlineAction = null, learnedCard = null)
                )
            )
            return@withContext Result.success("Herramienta cancelada.")
        }

        val validation = ToolForgeEngine.validate(proposal.tool)
        if (!validation.isValid) {
            return@withContext Result.failure(IllegalStateException(validation.error ?: "Herramienta inválida."))
        }
        val entity = CustomToolEntity(
            id = proposal.tool.id,
            name = proposal.tool.name,
            description = proposal.tool.description,
            kind = proposal.tool.kind.name,
            triggerKeywordsCsv = proposal.tool.triggerKeywords.joinToString(","),
            definitionJson = ToolForgeEngine.toJson(proposal.tool),
            usageCount = 0,
            createdAtMs = System.currentTimeMillis()
        )
        infiniteBrainStore.upsertCustomTool(entity)
        connectorsManager.logAudit(
            service = "ToolForge",
            operation = AuditOperation.KNOWLEDGE,
            decision = AuditDecision.ALLOWED,
            reason = "Herramienta propia guardada offline (HITL aprobado)",
            detail = "${proposal.tool.name} (${proposal.tool.kind.displayName})"
        )
        chatDao.insert(
            ChatMessageEntity(
                sender = MessageSender.AGENT.name,
                content = "✅ **${proposal.tool.name}** guardada en **Cerebro → Herramientas Propias**. Ya puedes usarla **100% offline**.",
                engineBadge = "ToolForge · Guardado",
                timestampMs = System.currentTimeMillis(),
                planStepsJson = "",
                sourcesCitedCsv = "",
                pendingActionJson = "",
                safetyFlagsCsv = "",
                uiMetaJson = encodeUiMeta(
                    showBadge = true,
                    defaultPlanExpanded = false,
                    compactSocial = true,
                    inlineAction = ChatInlineAction(InlineActionType.OPEN_CUSTOM_TOOLS, "Abrir Herramientas Propias"),
                    learnedCard = null
                )
            )
        )
        Result.success("Herramienta «${proposal.tool.name}» guardada offline.")
    }

    suspend fun deleteCustomTool(id: String) = withContext(Dispatchers.IO) {
        infiniteBrainStore.deleteCustomTool(id)
        connectorsManager.logAudit(
            service = "ToolForge",
            operation = AuditOperation.KNOWLEDGE,
            decision = AuditDecision.ALLOWED,
            reason = "Herramienta propia eliminada",
            detail = id
        )
    }

    suspend fun recordCustomToolUsage(id: String) = withContext(Dispatchers.IO) {
        infiniteBrainStore.incrementToolUsage(id)
    }

    suspend fun learnFromSource(
        sourceOrUrl: String,
        preferredCategory: KnowledgeCategory?
    ): Result<LearnResult> = withContext(Dispatchers.IO) {
        val safety = safetyEngine.evaluateExternalSource(
            sourceOrUrl = sourceOrUrl,
            strictShield = prefs.strictPromptShield.value
        )
        if (!safety.isAllowed) {
            connectorsManager.logAudit(
                service = "Adquisición Online",
                operation = AuditOperation.KNOWLEDGE,
                decision = AuditDecision.BLOCKED,
                reason = "Fuente rechazada por SafetyEngine",
                detail = safety.reason
            )
            return@withContext Result.failure(IllegalArgumentException(safety.reason))
        }

        if (prefs.airGappedMode.value) {
            connectorsManager.logAudit(
                service = "Adquisición Online",
                operation = AuditOperation.KNOWLEDGE,
                decision = AuditDecision.BLOCKED,
                reason = "Modo Air-Gapped activo",
                detail = "Las conexiones externas están bloqueadas físicamente por configuración."
            )
            return@withContext Result.failure(
                IllegalStateException("Modo Air-Gapped activo. Desactívalo en Seguridad para adquirir fuentes online.")
            )
        }

        if (!isNetworkAvailable()) {
            return@withContext Result.failure(
                IllegalStateException("Sin conexión a internet. Conéctate para aprender de nuevas fuentes online.")
            )
        }

        return@withContext try {
            val synthesized = geminiEngine.synthesizeKnowledgeEntry(
                sourceOrTopic = safety.sanitizedText,
                preferredCategory = preferredCategory
            )
            val postSafety = safetyEngine.evaluateInput(
                rawText = "${synthesized.title}\n${synthesized.body}",
                strictShield = prefs.strictPromptShield.value,
                redactPii = true
            )
            if (!postSafety.isAllowed) {
                connectorsManager.logAudit(
                    service = "Adquisición Online",
                    operation = AuditOperation.KNOWLEDGE,
                    decision = AuditDecision.BLOCKED,
                    reason = "Contenido adquirido bloqueado post-análisis",
                    detail = postSafety.reason
                )
                return@withContext Result.failure(IllegalStateException(postSafety.reason))
            }

            val bundle = CompressionUtil.compress(synthesized.body)
            val entity = KnowledgeArticleEntity(
                title = synthesized.title,
                category = synthesized.category.name,
                summary = synthesized.summary,
                compressedPayloadBase64 = bundle.base64Data,
                searchTokens = CompressionUtil.buildIndexString(
                    synthesized.title,
                    synthesized.summary,
                    synthesized.body,
                    synthesized.tags
                ),
                tagsCsv = synthesized.tags.joinToString(","),
                sourceLabel = "Aprendido Online · ${synthesized.engineUsed}",
                sourceUrl = if (sourceOrUrl.trim().startsWith("http")) sourceOrUrl.trim() else "topic://${sourceOrUrl.trim()}",
                originalBytes = bundle.originalBytes,
                compressedBytes = bundle.compressedBytes,
                compressionRatioPercent = bundle.ratioPercent,
                createdAtMs = System.currentTimeMillis(),
                isSeed = false
            )
            knowledgeDao.insert(entity)
            connectorsManager.logAudit(
                service = "Adquisición Online",
                operation = AuditOperation.KNOWLEDGE,
                decision = AuditDecision.ALLOWED,
                reason = "Fuente comprimida e indexada (${bundle.ratioPercent}%)",
                detail = synthesized.title
            )
            Result.success(
                LearnResult(
                    articleTitle = synthesized.title,
                    category = synthesized.category.displayName,
                    originalBytes = bundle.originalBytes,
                    compressedBytes = bundle.compressedBytes,
                    ratioPercent = bundle.ratioPercent,
                    engineUsed = synthesized.engineUsed
                )
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            connectorsManager.logAudit(
                service = "Adquisición Online",
                operation = AuditOperation.KNOWLEDGE,
                decision = AuditDecision.BLOCKED,
                reason = "Fallo de adquisición online",
                detail = e.localizedMessage ?: "Error desconocido"
            )
            Result.failure(e)
        }
    }

    suspend fun deleteArticle(id: Long) = withContext(Dispatchers.IO) {
        knowledgeDao.deleteById(id)
        connectorsManager.logAudit(
            service = "Cerebro Offline",
            operation = AuditOperation.KNOWLEDGE,
            decision = AuditDecision.ALLOWED,
            reason = "Ficha eliminada del índice local",
            detail = "ID #$id"
        )
    }

    suspend fun runSafetySandboxTest(input: String) = withContext(Dispatchers.IO) {
        val result = safetyEngine.evaluateInput(
            rawText = input,
            strictShield = prefs.strictPromptShield.value,
            redactPii = prefs.piiRedactionEnabled.value
        )
        connectorsManager.logAudit(
            service = "Test Guardrail",
            operation = AuditOperation.SECURITY,
            decision = when {
                !result.isAllowed -> AuditDecision.BLOCKED
                result.piiCount > 0 -> AuditDecision.SANITIZED
                else -> AuditDecision.ALLOWED
            },
            reason = result.reason,
            detail = input.take(70)
        )
        result
    }

    suspend fun exportLocalMemoryJson(): String = withContext(Dispatchers.IO) {
        val articles = knowledgeDao.getAllArticlesOnce()
        val tools = infiniteBrainStore.getAllCustomToolsOnce()
        val notes = infiniteBrainStore.getAllNotesOnce()
        val logs = auditLogDao.getAllOnce()
        val root = JSONObject()
        root.put("app", "Aegis Core")
        root.put("version", 4)
        root.put("storageBackend", if (infiniteBrainStore.isUsingFallback) "memory-fallback" else "room-sqlite-unlimited")
        root.put("exportedAtMs", System.currentTimeMillis())
        root.put("airGapped", prefs.airGappedMode.value)
        root.put("articlesCount", articles.size)
        val arr = JSONArray()
        for (a in articles) {
            arr.put(
                JSONObject()
                    .put("title", a.title)
                    .put("category", a.category)
                    .put("summary", a.summary)
                    .put("body", CompressionUtil.decompress(a.compressedPayloadBase64))
                    .put("tags", a.tagsCsv)
                    .put("originalBytes", a.originalBytes)
                    .put("compressedBytes", a.compressedBytes)
                    .put("ratioPercent", a.compressionRatioPercent)
                    .put("sourceLabel", a.sourceLabel)
                    .put("sourceUrl", a.sourceUrl)
            )
        }
        root.put("knowledgeIndex", arr)

        val toolsArr = JSONArray()
        for (t in tools) {
            runCatching { JSONObject(t.definitionJson) }.onSuccess { toolsArr.put(it) }
        }
        root.put("customToolsCount", toolsArr.length())
        root.put("customTools", toolsArr)

        val notesArr = JSONArray()
        for (n in notes) {
            notesArr.put(
                JSONObject()
                    .put("content", n.content)
                    .put("isTask", n.isTask)
                    .put("isDone", n.isDone)
                    .put("createdAtMs", n.createdAtMs)
            )
        }
        root.put("userNotes", notesArr)
        root.put("auditEventsCount", logs.size)
        root.toString(2)
    }

    suspend fun importLocalMemoryJson(rawJson: String): Result<Triple<Int, Int, Int>> = withContext(Dispatchers.IO) {
        runCatching {
            val root = JSONObject(rawJson)
            val arr = root.optJSONArray("knowledgeIndex") ?: JSONArray()
            var added = 0
            var merged = 0
            var importedTools = 0
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title").trim()
                val summary = obj.optString("summary").trim()
                val body = obj.optString("body").ifBlank { summary }.trim()
                if (title.isBlank() || body.isBlank()) continue
                val safety = safetyEngine.evaluateInput("$title\n$body", strictShield = prefs.strictPromptShield.value, redactPii = true)
                if (!safety.isAllowed) continue
                val tags = obj.optString("tags").split(",").map { it.trim() }.filter { it.isNotBlank() }
                val res = knowledgeHarvester.upsertDeduplicated(
                    synthesized = SynthesizedKnowledge(
                        title = title,
                        category = KnowledgeCategory.fromString(obj.optString("category", "TECNOLOGIA")),
                        summary = summary.ifBlank { body.take(140) },
                        body = safety.sanitizedText,
                        tags = tags.ifEmpty { listOf("respaldo", "json") },
                        engineUsed = "Respaldo JSON"
                    ),
                    sourceLabel = obj.optString("sourceLabel").ifBlank { "Respaldo JSON" },
                    sourceUrl = obj.optString("sourceUrl").ifBlank { "local://backup" }
                )
                res.onSuccess { if (it.merged) merged++ else added++ }
            }

            // Restore validated declarative custom tools
            val toolsArr = root.optJSONArray("customTools")
            if (toolsArr != null) {
                for (i in 0 until toolsArr.length()) {
                    val toolObj = toolsArr.optJSONObject(i) ?: continue
                    val def = ToolForgeEngine.fromJson(toolObj.toString()) ?: continue
                    if (ToolForgeEngine.validate(def).isValid) {
                        infiniteBrainStore.upsertCustomTool(
                            CustomToolEntity(
                                id = def.id,
                                name = def.name,
                                description = def.description,
                                kind = def.kind.name,
                                triggerKeywordsCsv = def.triggerKeywords.joinToString(","),
                                definitionJson = ToolForgeEngine.toJson(def),
                                usageCount = def.usageCount,
                                createdAtMs = def.createdAtMs
                            )
                        )
                        importedTools++
                    }
                }
            }

            // Restore user notes non-destructively (skip exact duplicate text)
            val notesArr = root.optJSONArray("userNotes")
            if (notesArr != null) {
                val existingTexts = infiniteBrainStore.getAllNotesOnce().map { it.content.trim().lowercase() }.toMutableSet()
                for (i in 0 until notesArr.length()) {
                    val nObj = notesArr.optJSONObject(i) ?: continue
                    val content = nObj.optString("content").trim()
                    if (content.isNotBlank() && existingTexts.add(content.lowercase())) {
                        infiniteBrainStore.insertNote(
                            LocalNoteEntity(
                                content = content,
                                isTask = nObj.optBoolean("isTask", false),
                                isDone = nObj.optBoolean("isDone", false),
                                createdAtMs = nObj.optLong("createdAtMs", System.currentTimeMillis())
                            )
                        )
                    }
                }
            }

            connectorsManager.logAudit(
                service = "Cerebro Offline",
                operation = AuditOperation.KNOWLEDGE,
                decision = AuditDecision.ALLOWED,
                reason = "Respaldo JSON completo importado",
                detail = "+$added fichas · $merged fusionadas · +$importedTools herramientas"
            )
            Triple(added, merged, importedTools)
        }
    }

    suspend fun wipeAndReseedMemory() = withContext(Dispatchers.IO) {
        knowledgeDao.clearAll()
        infiniteBrainStore.clearCustomTools()
        chatDao.clearAll()
        auditLogDao.clearAll()
        seedKnowledgeInternal()
        insertWelcomeMessage()
        connectorsManager.logAudit(
            service = "Sistema Local",
            operation = AuditOperation.SECURITY,
            decision = AuditDecision.ALLOWED,
            reason = "Memoria local purgada y reinicializada",
            detail = "Paquete enciclopédico semilla restaurado."
        )
    }

    private fun KnowledgeArticleEntity.toUi(relevanceScore: Double = 0.0): KnowledgeArticleUi {
        return KnowledgeArticleUi(
            id = id,
            title = title,
            category = KnowledgeCategory.fromString(category),
            summary = summary,
            fullText = CompressionUtil.decompress(compressedPayloadBase64),
            sourceLabel = sourceLabel,
            sourceUrl = sourceUrl,
            tags = tagsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() },
            originalBytes = originalBytes,
            compressedBytes = compressedBytes,
            compressionRatioPercent = compressionRatioPercent,
            createdAtMs = createdAtMs,
            isSeed = isSeed,
            relevanceScore = relevanceScore
        )
    }

    private fun ChatMessageEntity.toUi(): ChatMessageUi {
        val meta = decodeUiMeta(uiMetaJson)
        return ChatMessageUi(
            id = id,
            sender = runCatching { MessageSender.valueOf(sender) }.getOrDefault(MessageSender.AGENT),
            content = content,
            engineBadge = engineBadge,
            timestampMs = timestampMs,
            planSteps = decodePlanSteps(planStepsJson),
            sourcesCited = sourcesCitedCsv.split("|").filter { it.isNotBlank() },
            pendingAction = decodePendingAction(pendingActionJson),
            safetyFlags = safetyFlagsCsv.split("|").filter { it.isNotBlank() },
            showEngineBadge = meta.showBadge,
            defaultPlanExpanded = meta.defaultPlanExpanded,
            compactSocial = meta.compactSocial,
            inlineAction = meta.inlineAction,
            secondaryActions = meta.secondaryActions,
            learnedCard = meta.learnedCard,
            attachedFile = meta.attachedFile,
            capabilitiesCard = meta.capabilitiesCard,
            utilityCard = meta.utilityCard,
            pendingPermissionChange = meta.pendingPermissionChange,
            harvestProgress = meta.harvestProgress,
            pendingToolProposal = meta.pendingToolProposal
        )
    }

    private data class UiMeta(
        val showBadge: Boolean = true,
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
        val pendingToolProposal: PendingCustomToolProposal? = null
    )

    private fun encodeUiMeta(
        showBadge: Boolean,
        defaultPlanExpanded: Boolean,
        compactSocial: Boolean,
        inlineAction: ChatInlineAction?,
        learnedCard: LearnedCardSummary?,
        attachedFile: AttachedFileSummary? = null,
        secondaryActions: List<ChatInlineAction> = emptyList(),
        capabilitiesCard: CapabilitiesCardSummary? = null,
        utilityCard: LocalUtilityCardSummary? = null,
        pendingPermissionChange: PendingPermissionChange? = null,
        harvestProgress: HarvestProgressSummary? = null,
        pendingToolProposal: PendingCustomToolProposal? = null
    ): String {
        val o = JSONObject()
            .put("sb", showBadge)
            .put("dp", defaultPlanExpanded)
            .put("cs", compactSocial)
        if (inlineAction != null) {
            o.put(
                "ia",
                JSONObject()
                    .put("t", inlineAction.type.name)
                    .put("l", inlineAction.label)
                    .put("p", inlineAction.payload)
            )
        }
        if (secondaryActions.isNotEmpty()) {
            val arr = JSONArray()
            secondaryActions.forEach { act ->
                arr.put(JSONObject().put("t", act.type.name).put("l", act.label).put("p", act.payload))
            }
            o.put("sa", arr)
        }
        if (learnedCard != null) {
            o.put(
                "lc",
                JSONObject()
                    .put("ti", learnedCard.title)
                    .put("ca", learnedCard.category)
                    .put("ob", learnedCard.originalBytes)
                    .put("cb", learnedCard.compressedBytes)
                    .put("rp", learnedCard.ratioPercent)
                    .put("en", learnedCard.engineUsed)
            )
        }
        if (attachedFile != null) {
            o.put(
                "af",
                JSONObject()
                    .put("fn", attachedFile.fileName)
                    .put("ex", attachedFile.extension)
                    .put("sz", attachedFile.sizeBytes)
                    .put("sm", attachedFile.summary)
                    .put("tx", attachedFile.extractedText.take(3500))
                    .put("st", attachedFile.statusLabel)
                    .put("dt", attachedFile.detailsLine)
                    .put("pii", attachedFile.piiRedactedCount)
                    .put("inj", attachedFile.injectionBlocked)
            )
        }
        if (capabilitiesCard != null) {
            val sArr = JSONArray()
            capabilitiesCard.sections.forEach { sec ->
                sArr.put(
                    JSONObject()
                        .put("ik", sec.iconKey)
                        .put("ti", sec.title)
                        .put("dt", sec.detail)
                        .put("sb", sec.statusBadge)
                        .put("ac", sec.isActive)
                )
            }
            o.put("cc", JSONObject().put("hs", capabilitiesCard.headerSubtitle).put("sc", sArr))
        }
        if (utilityCard != null) {
            val bArr = JSONArray()
            utilityCard.bullets.forEach { bArr.put(it) }
            o.put(
                "uc",
                JSONObject()
                    .put("tk", utilityCard.toolKind)
                    .put("ti", utilityCard.title)
                    .put("pv", utilityCard.primaryValue)
                    .put("su", utilityCard.subtitle)
                    .put("bl", bArr)
                    .put("dc", utilityCard.disclaimer)
            )
        }
        if (pendingPermissionChange != null) {
            o.put(
                "pp",
                JSONObject()
                    .put("id", pendingPermissionChange.requestId)
                    .put("tk", pendingPermissionChange.targetKind.name)
                    .put("tn", pendingPermissionChange.targetName)
                    .put("ct", pendingPermissionChange.connectorType?.name.orEmpty())
                    .put("cm", pendingPermissionChange.requestedConnectorMode?.name.orEmpty())
                    .put("re", pendingPermissionChange.requestedEnabled)
                    .put("su", pendingPermissionChange.summary)
                    .put("wa", pendingPermissionChange.warning)
                    .put("rs", pendingPermissionChange.resolved)
                    .put("ap", pendingPermissionChange.approved)
            )
        }
        if (harvestProgress != null) {
            val tArr = JSONArray()
            harvestProgress.completedTitles.forEach { tArr.put(it) }
            o.put(
                "hp",
                JSONObject()
                    .put("tp", harvestProgress.topic)
                    .put("ts", harvestProgress.totalSteps)
                    .put("cs", harvestProgress.completedSteps)
                    .put("cl", harvestProgress.currentLabel)
                    .put("ad", harvestProgress.addedCount)
                    .put("mg", harvestProgress.mergedCount)
                    .put("ob", harvestProgress.totalOriginalBytes)
                    .put("cb", harvestProgress.totalCompressedBytes)
                    .put("rp", harvestProgress.ratioPercent)
                    .put("fn", harvestProgress.isFinished)
                    .put("er", harvestProgress.hasError)
                    .put("ct", tArr)
            )
        }
        if (pendingToolProposal != null) {
            o.put(
                "tp",
                JSONObject()
                    .put("id", pendingToolProposal.proposalId)
                    .put("rs", pendingToolProposal.resolved)
                    .put("ap", pendingToolProposal.approved)
                    .put("def", ToolForgeEngine.toJson(pendingToolProposal.tool))
            )
        }
        return o.toString()
    }

    private fun decodeUiMeta(json: String): UiMeta {
        if (json.isBlank()) return UiMeta()
        return runCatching {
            val o = JSONObject(json)
            val iaObj = o.optJSONObject("ia")
            val inline = if (iaObj != null) {
                ChatInlineAction(
                    type = runCatching { InlineActionType.valueOf(iaObj.getString("t")) }.getOrNull()
                        ?: InlineActionType.OPEN_TAB_CONNECTORS,
                    label = iaObj.optString("l"),
                    payload = iaObj.optString("p")
                )
            } else null
            val saArr = o.optJSONArray("sa")
            val secondary = if (saArr != null) {
                (0 until saArr.length()).mapNotNull { idx ->
                    val actObj = saArr.optJSONObject(idx) ?: return@mapNotNull null
                    ChatInlineAction(
                        type = runCatching { InlineActionType.valueOf(actObj.getString("t")) }.getOrNull()
                            ?: return@mapNotNull null,
                        label = actObj.optString("l"),
                        payload = actObj.optString("p")
                    )
                }
            } else emptyList()
            val lcObj = o.optJSONObject("lc")
            val learned = if (lcObj != null) {
                LearnedCardSummary(
                    title = lcObj.optString("ti"),
                    category = lcObj.optString("ca"),
                    originalBytes = lcObj.optInt("ob"),
                    compressedBytes = lcObj.optInt("cb"),
                    ratioPercent = lcObj.optInt("rp"),
                    engineUsed = lcObj.optString("en")
                )
            } else null
            val afObj = o.optJSONObject("af")
            val attached = if (afObj != null) {
                AttachedFileSummary(
                    fileName = afObj.optString("fn"),
                    extension = afObj.optString("ex"),
                    sizeBytes = afObj.optLong("sz"),
                    summary = afObj.optString("sm"),
                    extractedText = afObj.optString("tx"),
                    statusLabel = afObj.optString("st", "LEÍDO OFFLINE"),
                    detailsLine = afObj.optString("dt"),
                    piiRedactedCount = afObj.optInt("pii", 0),
                    injectionBlocked = afObj.optBoolean("inj", false)
                )
            } else null
            val ccObj = o.optJSONObject("cc")
            val capabilities = if (ccObj != null) {
                val scArr = ccObj.optJSONArray("sc") ?: JSONArray()
                val sections = (0 until scArr.length()).mapNotNull { idx ->
                    val s = scArr.optJSONObject(idx) ?: return@mapNotNull null
                    CapabilitiesSection(
                        iconKey = s.optString("ik"),
                        title = s.optString("ti"),
                        detail = s.optString("dt"),
                        statusBadge = s.optString("sb"),
                        isActive = s.optBoolean("ac", true)
                    )
                }
                CapabilitiesCardSummary(
                    headerSubtitle = ccObj.optString("hs"),
                    sections = sections
                )
            } else null
            val ucObj = o.optJSONObject("uc")
            val utility = if (ucObj != null) {
                val bArr = ucObj.optJSONArray("bl") ?: JSONArray()
                val bullets = (0 until bArr.length()).map { bArr.optString(it) }.filter { it.isNotBlank() }
                LocalUtilityCardSummary(
                    toolKind = ucObj.optString("tk"),
                    title = ucObj.optString("ti"),
                    primaryValue = ucObj.optString("pv"),
                    subtitle = ucObj.optString("su"),
                    bullets = bullets,
                    disclaimer = ucObj.optString("dc")
                )
            } else null
            val ppObj = o.optJSONObject("pp")
            val pendingPerm = if (ppObj != null) {
                val connRaw = ppObj.optString("ct")
                val modeRaw = ppObj.optString("cm")
                PendingPermissionChange(
                    requestId = ppObj.optString("id"),
                    targetKind = runCatching { PermissionTargetKind.valueOf(ppObj.optString("tk")) }
                        .getOrDefault(PermissionTargetKind.CONNECTOR),
                    targetName = ppObj.optString("tn"),
                    connectorType = if (connRaw.isNotBlank()) ConnectorType.fromString(connRaw) else null,
                    requestedConnectorMode = if (modeRaw.isNotBlank()) PermissionMode.fromString(modeRaw) else null,
                    requestedEnabled = ppObj.optBoolean("re", true),
                    summary = ppObj.optString("su"),
                    warning = ppObj.optString("wa"),
                    resolved = ppObj.optBoolean("rs", false),
                    approved = ppObj.optBoolean("ap", false)
                )
            } else null
            val hpObj = o.optJSONObject("hp")
            val harvestProg = if (hpObj != null) {
                val tArr = hpObj.optJSONArray("ct") ?: JSONArray()
                val titles = (0 until tArr.length()).map { tArr.optString(it) }.filter { it.isNotBlank() }
                HarvestProgressSummary(
                    topic = hpObj.optString("tp"),
                    totalSteps = hpObj.optInt("ts", 5),
                    completedSteps = hpObj.optInt("cs", 0),
                    currentLabel = hpObj.optString("cl"),
                    addedCount = hpObj.optInt("ad", 0),
                    mergedCount = hpObj.optInt("mg", 0),
                    totalOriginalBytes = hpObj.optLong("ob", 0L),
                    totalCompressedBytes = hpObj.optLong("cb", 0L),
                    ratioPercent = hpObj.optInt("rp", 0),
                    isFinished = hpObj.optBoolean("fn", false),
                    hasError = hpObj.optBoolean("er", false),
                    completedTitles = titles
                )
            } else null
            val tpObj = o.optJSONObject("tp")
            val toolProposal = if (tpObj != null) {
                val def = ToolForgeEngine.fromJson(tpObj.optString("def"))
                if (def != null) {
                    PendingCustomToolProposal(
                        proposalId = tpObj.optString("id"),
                        tool = def,
                        resolved = tpObj.optBoolean("rs", false),
                        approved = tpObj.optBoolean("ap", false)
                    )
                } else null
            } else null
            UiMeta(
                showBadge = o.optBoolean("sb", true),
                defaultPlanExpanded = o.optBoolean("dp", false),
                compactSocial = o.optBoolean("cs", false),
                inlineAction = inline,
                secondaryActions = secondary,
                learnedCard = learned,
                attachedFile = attached,
                capabilitiesCard = capabilities,
                utilityCard = utility,
                pendingPermissionChange = pendingPerm,
                harvestProgress = harvestProg,
                pendingToolProposal = toolProposal
            )
        }.getOrDefault(UiMeta())
    }

    private fun encodePlanSteps(steps: List<PlanStep>): String {
        if (steps.isEmpty()) return ""
        val arr = JSONArray()
        for (s in steps) {
            arr.put(
                JSONObject()
                    .put("i", s.index)
                    .put("t", s.title)
                    .put("tool", s.toolUsed)
                    .put("st", s.status.name)
                    .put("d", s.detail)
            )
        }
        return arr.toString()
    }

    private fun decodePlanSteps(json: String): List<PlanStep> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).map { idx ->
                val o = arr.getJSONObject(idx)
                PlanStep(
                    index = o.optInt("i", idx + 1),
                    title = o.optString("t"),
                    toolUsed = o.optString("tool"),
                    status = runCatching { PlanStepStatus.valueOf(o.optString("st")) }
                        .getOrDefault(PlanStepStatus.COMPLETED),
                    detail = o.optString("d")
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun encodePendingAction(action: PendingWriteAction): String {
        return JSONObject()
            .put("id", action.actionId)
            .put("conn", action.connector.name)
            .put("target", action.target)
            .put("sum", action.summary)
            .put("preview", action.payloadPreview)
            .put("sanitized", action.sanitizedPayload)
            .put("pii", action.piiRedactedCount)
            .put("resolved", action.resolved)
            .put("approved", action.approved)
            .toString()
    }

    private fun decodePendingAction(json: String): PendingWriteAction? {
        if (json.isBlank()) return null
        return runCatching {
            val o = JSONObject(json)
            PendingWriteAction(
                actionId = o.getString("id"),
                connector = ConnectorType.fromString(o.getString("conn")),
                target = o.getString("target"),
                summary = o.getString("sum"),
                payloadPreview = o.getString("preview"),
                sanitizedPayload = o.getString("sanitized"),
                piiRedactedCount = o.optInt("pii", 0),
                resolved = o.optBoolean("resolved", false),
                approved = o.optBoolean("approved", false)
            )
        }.getOrNull()
    }
}
