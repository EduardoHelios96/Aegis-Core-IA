package com.example.domain.evolution

import com.example.data.local.EvolutionProposalDao
import com.example.data.local.EvolutionProposalEntity
import com.example.data.local.KnowledgeArticleEntity
import com.example.data.local.KnowledgeDao
import com.example.data.local.KnowledgeSynapseEntity
import com.example.data.local.SynapseDao
import com.example.data.model.ChatMessageUi
import com.example.data.model.EvolutionProposalUi
import com.example.data.model.MessageSender
import com.example.data.model.ProposalKind
import com.example.data.model.ProposalStatus
import com.example.data.model.ReflectionReportUi
import com.example.data.model.ResponseStylePref
import com.example.data.model.TechnicalTonePref
import com.example.domain.ai.GeminiEngine
import com.example.domain.knowledge.CompressionUtil
import com.example.domain.perf.ResourceGovernor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Sleep / Consolidation & Controlled Self-Reflection Engine.
 * Runs strictly on ResourceGovernor.ioDispatcher():
 * - Builds knowledge synapses (related article links) from shared tags/tokens & categories
 * - Audits low-confidence articles, unmatched queries, and recent 👍/👎 feedback
 * - Optionally calls Gemini Online for a concise cognitive synthesis when allowed (never in Air-Gap!)
 * - Creates PENDING EvolutionProposals — NEVER auto-applies behavior changes and NEVER touches Aegis Constitution
 * - Stores previousSnapshotJson on approval so the user can always rollback
 */
class SelfReflectionEngine(
    private val knowledgeDao: KnowledgeDao,
    private val synapseDao: SynapseDao,
    private val proposalDao: EvolutionProposalDao,
    private val userTwinManager: UserTwinManager,
    private val geminiEngine: GeminiEngine,
    private val constitution: AegisConstitution,
    private val resourceGovernor: ResourceGovernor
) {
    private val _lastReport = MutableStateFlow<ReflectionReportUi?>(null)
    val lastReport: StateFlow<ReflectionReportUi?> = _lastReport.asStateFlow()

    val synapsesFlow: Flow<List<KnowledgeSynapseEntity>> = synapseDao.observeAll()

    val proposalsFlow: Flow<List<EvolutionProposalUi>> = proposalDao.observeAll().map { rows ->
        rows.map { it.toUi() }
    }

    suspend fun getAllSynapsesOnce(): List<KnowledgeSynapseEntity> =
        withContext(resourceGovernor.ioDispatcher()) { synapseDao.getAllOnce() }

    /**
     * Runs a full consolidation cycle ("Consolidar mente").
     */
    suspend fun runConsolidation(
        recentMessages: List<ChatMessageUi>,
        allowOnlineGemini: Boolean
    ): ReflectionReportUi = withContext(resourceGovernor.ioDispatcher()) {
        val now = System.currentTimeMillis()
        val articles = knowledgeDao.getAllArticlesOnce()
        // No pisar sinapsis de fusión aprobada ni revertidas: recalcularlas
        // deshacía el rollback y recreaba propuestas ya resueltas.
        val protectedSynapseIds = synapseDao.getAllOnce()
            .filter {
                it.reasonLabel.contains("Fusión aprobada", ignoreCase = true) ||
                    it.reasonLabel.contains("Revertida", ignoreCase = true) ||
                    (it.strength.isFinite() && it.strength >= 0.85f)
            }
            .map { it.id }
            .toSet()
        val synapsesToSave = computeSynapses(articles, now)
            .filter { it.id !in protectedSynapseIds }
        if (synapsesToSave.isNotEmpty()) {
            synapseDao.upsertAll(synapsesToSave)
        }

        val lowConfidence = articles.filter {
            it.confidenceScore.isFinite() && it.confidenceScore < 0.72f
        }
        val agentMessages = recentMessages.filter { it.sender == MessageSender.AGENT }
        val positiveFeedback = agentMessages.count { it.userFeedback > 0 }
        val negativeFeedback = agentMessages.count { it.userFeedback < 0 }
        val unmatchedQueries = agentMessages.count {
            it.content.contains("No encontré una coincidencia", ignoreCase = true) ||
                it.content.contains("sin coincidencias", ignoreCase = true)
        }
        val allProposals = proposalDao.getAllOnce()
        // Todos los títulos, no solo pendientes: si el usuario rechazó (o ya
        // aprobó) una propuesta, no volver a crearla en cada ciclo.
        val existingPendingTitles = allProposals
            .filter { it.status == ProposalStatus.PENDING.name }
            .map { it.title.lowercase() }
            .toSet()
        val allExistingTitles = allProposals.map { it.title.lowercase() }.toSet()
        val excludedMergePairs = extractExcludedMergePairs(allProposals, synapseDao.getAllOnce())
        val duplicateCandidates = findMergeCandidates(articles, excludedPairs = excludedMergePairs)

        val createdProposals = mutableListOf<EvolutionProposalEntity>()

        // Proposal 1: Style adaptation based on feedback
        if (negativeFeedback >= 2 && allExistingTitles.none { it.contains("modo conciso") }) {
            val currentTwin = userTwinManager.getProfileOnce()
            if (currentTwin.stylePreference != ResponseStylePref.CONCISO) {
                val payload = JSONObject()
                    .put("target", "USER_TWIN")
                    .put("stylePreference", ResponseStylePref.CONCISO.name)
                    .put("preferredCodeBlocks", currentTwin.preferredCodeBlocks || positiveFeedback > 0)
                createdProposals.add(
                    EvolutionProposalEntity(
                        id = "prop_style_${now}_1",
                        title = "Activar modo conciso y directo",
                        rationale = "Detecté $negativeFeedback valoraciones negativas recientes. Responder con mayor brevedad puede mejorar la utilidad diaria.",
                        kind = ProposalKind.STYLE_ADAPTATION.name,
                        payloadJson = payload.toString(),
                        status = ProposalStatus.PENDING.name,
                        createdAtMs = now
                    )
                )
            }
        } else if (positiveFeedback >= 2 && agentMessages.any { it.userFeedback > 0 && it.content.contains("```") }) {
            val currentTwin = userTwinManager.getProfileOnce()
            if (!currentTwin.preferredCodeBlocks) {
                val payload = JSONObject()
                    .put("target", "USER_TWIN")
                    .put("preferredCodeBlocks", true)
                createdProposals.add(
                    EvolutionProposalEntity(
                        id = "prop_code_${now}_2",
                        title = "Priorizar respuestas en bloques de código",
                        rationale = "Las respuestas con bloques estructurados recibieron valoración positiva (👍).",
                        kind = ProposalKind.STYLE_ADAPTATION.name,
                        payloadJson = payload.toString(),
                        status = ProposalStatus.PENDING.name,
                        createdAtMs = now
                    )
                )
            }
        }

        // Proposal 2: Near-duplicate knowledge merge opportunity (strictly idempotent per pair)
        if (duplicateCandidates.isNotEmpty() && existingPendingTitles.none { it.contains("consolidar") }) {
            // Solo una pendiente bloquea: rechazar un par no debe impedir
            // proponer fusiones de otros pares para siempre (el par
            // rechazado ya queda excluido por extractExcludedMergePairs).
            val samplePair = duplicateCandidates.first()
            val pairKey = synapseId(samplePair.first.id, samplePair.second.id)
            val payload = JSONObject()
                .put("target", "MERGE_HINT")
                .put("articleA", samplePair.first.id)
                .put("articleB", samplePair.second.id)
                .put("pairKey", pairKey)
            createdProposals.add(
                EvolutionProposalEntity(
                    id = "prop_merge_${pairKey}_$now",
                    title = "Consolidar «${samplePair.first.title.take(36)}»",
                    rationale = "Fusión real entre «${samplePair.first.title.replace(Regex("\\s+"), " ").take(80)}» y «${samplePair.second.title.replace(Regex("\\s+"), " ").take(80)}» (${duplicateCandidates.size} par(es) pendiente(s)). Al aprobar se combinará el texto único, se archivará la copia secundaria y se incrementará el contador de fusiones.",
                    kind = ProposalKind.MERGE_KNOWLEDGE.name,
                    payloadJson = payload.toString(),
                    status = ProposalStatus.PENDING.name,
                    createdAtMs = now
                )
            )
        }

        // Proposal 3: Low confidence tuning hint
        if (lowConfidence.isNotEmpty() && existingPendingTitles.none { it.contains("reforzar") }) {
            val ids = JSONArray(lowConfidence.take(5).map { it.id })
            val payload = JSONObject()
                .put("target", "CONFIDENCE_REVIEW")
                .put("articleIds", ids)
            createdProposals.add(
                EvolutionProposalEntity(
                    id = "prop_conf_${now}_4",
                    title = "Reforzar ${lowConfidence.size} fichas de baja confianza",
                    rationale = "Hay fichas por debajo del 72% de confianza local. Al aprobar solo se marcan revisadas las que no sean borrador sin verificar; ninguna sube de confianza sin verificación.",
                    kind = ProposalKind.CONFIDENCE_TUNING.name,
                    payloadJson = payload.toString(),
                    status = ProposalStatus.PENDING.name,
                    createdAtMs = now
                )
            )
        }

        createdProposals.forEach { proposalDao.upsert(it) }

        val localSummary = buildString {
            append("Analicé ${articles.size} fichas, ")
            append("${synapsesToSave.size} sinapsis calculadas, ")
            append("${lowConfidence.size} de baja confianza, ")
            append("$positiveFeedback 👍 / $negativeFeedback 👎")
            if (unmatchedQueries > 0) append(", $unmatchedQueries consultas sin coincidencia")
            if (createdProposals.isNotEmpty()) append(". Propuestas creadas: ${createdProposals.size}.")
            else append(". El núcleo está equilibrado.")
        }

        var modeLabel = "Heurística local (Offline)"
        var finalSummary = localSummary

        if (allowOnlineGemini && !resourceGovernor.shouldPauseBackgroundTasks()) {
            val header = constitution.getActiveHeaderText()
            val geminiRes = try {
                geminiEngine.reflectWithContext(
                    constitutionHeader = header,
                    metricsSummary = localSummary,
                    maxOutputTokens = resourceGovernor.effectiveConfig.value.outputBudget.maxOutputTokens.coerceAtMost(512)
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                null
            }
            if (!geminiRes.isNullOrBlank()) {
                finalSummary = "$localSummary\n\nSíntesis cognitiva: ${geminiRes.take(520)}"
                modeLabel = "Reflexión Híbrida · Gemini"
            }
        }

        val report = ReflectionReportUi(
            timestampMs = now,
            modeLabel = modeLabel,
            analyzedArticles = articles.size,
            lowConfidenceCount = lowConfidence.size,
            synapsesCreated = synapsesToSave.size,
            feedbackAnalyzed = positiveFeedback + negativeFeedback,
            summary = finalSummary,
            proposalsCreated = createdProposals.size
        )
        _lastReport.value = report
        report
    }

    /**
     * Applies a pending proposal ONLY after explicit user approval.
     * Saves previousSnapshotJson so the user can rollback safely.
     * Strictly rejects any proposal attempting to touch aegis_constitution.
     */
    // Serializa aprobar/rechazar/revertir: sin esto, dos aprobaciones
    // concurrentes de la misma propuesta podían aplicar el cambio dos veces
    // (la comprobación de estado PENDING no era atómica).
    suspend fun approveProposal(proposalId: String): Result<String> =
        PROPOSAL_MUTEX.withLock { approveProposalLocked(proposalId) }

    private suspend fun approveProposalLocked(proposalId: String): Result<String> =
        withContext(resourceGovernor.ioDispatcher()) {
        val entity = proposalDao.getById(proposalId)
            ?: return@withContext Result.failure(IllegalArgumentException("Propuesta no encontrada."))
        if (entity.status != ProposalStatus.PENDING.name) {
            return@withContext Result.failure(IllegalStateException("La propuesta ya fue procesada."))
        }

        val payload = runCatching { JSONObject(entity.payloadJson) }.getOrDefault(JSONObject())
        val target = payload.optString("target", "").uppercase()
        // Hard invariant: self-improvement can NEVER modify Aegis Constitution
        if (target.contains("CONSTITUTION") || entity.title.contains("constitución", ignoreCase = true)) {
            proposalDao.upsert(
                entity.copy(
                    status = ProposalStatus.REJECTED.name,
                    resolvedAtMs = System.currentTimeMillis()
                )
            )
            return@withContext Result.failure(SecurityException("Bloqueado: ninguna auto-mejora puede modificar la Constitución Aegis."))
        }

        if (target !in setOf("USER_TWIN", "MERGE_HINT", "CONFIDENCE_REVIEW")) {
            return@withContext Result.failure(
                IllegalArgumentException("Propuesta con destino no reconocido; no se aplicó ningún cambio.")
            )
        }

        var snapshotJson = ""
        val now = System.currentTimeMillis()
        when (target) {
            "USER_TWIN" -> {
                snapshotJson = JSONObject()
                    .put("target", "USER_TWIN")
                    .put("twin", JSONObject(userTwinManager.snapshotJson()))
                    .toString()
                val current = userTwinManager.getProfileOnce()
                // Valor desconocido en el payload = se conserva el actual,
                // no se cae al valor por defecto cambiando el perfil.
                val newStyle = payload.optString("stylePreference")
                    .takeIf { raw -> ResponseStylePref.entries.any { it.name == raw } }
                    ?.let { ResponseStylePref.fromString(it) } ?: current.stylePreference
                val newTone = payload.optString("tonePreference")
                    .takeIf { raw -> TechnicalTonePref.entries.any { it.name == raw } }
                    ?.let { TechnicalTonePref.fromString(it) } ?: current.tonePreference
                val newCode = if (payload.has("preferredCodeBlocks")) {
                    payload.optBoolean("preferredCodeBlocks", current.preferredCodeBlocks)
                } else {
                    current.preferredCodeBlocks
                }
                userTwinManager.saveProfile(
                    current.copy(
                        stylePreference = newStyle,
                        tonePreference = newTone,
                        preferredCodeBlocks = newCode
                    )
                )
            }
            "MERGE_HINT" -> {
                val idA = payload.optLong("articleA", -1L)
                val idB = payload.optLong("articleB", -1L)
                if (idA <= 0 || idB <= 0 || idA == idB) {
                    return@withContext Result.failure(
                        IllegalArgumentException("Propuesta de fusión sin fichas válidas; no se aplicó ningún cambio.")
                    )
                }
                run {
                    val synId = synapseId(idA, idB)
                    val prevSyn = synapseDao.getForArticle(idA).firstOrNull { it.id == synId }
                    val artA = knowledgeDao.getById(idA)
                    val artB = knowledgeDao.getById(idB)

                    val eitherDraft = listOfNotNull(artA, artB).any { art ->
                        art.tagsCsv.split(",")
                            .any { it.trim() == SelfImprovementEngine.DRAFT_TAG }
                    }
                    val eitherProtected = listOfNotNull(artA, artB).any {
                        it.isSeed || it.reviewed
                    }
                    if (eitherDraft && eitherProtected) {
                        return@withContext Result.failure(
                            IllegalStateException(
                                "No fusiono un borrador sin verificar sobre una ficha base o revisada."
                            )
                        )
                    }
                    if (artA != null && artB != null && artA.mergedIntoId == 0L && artB.mergedIntoId == 0L) {
                        val primary = if (artA.originalBytes >= artB.originalBytes || artA.isSeed) artA else artB
                        val secondary = if (primary.id == artA.id) artB else artA

                        val snapObj = JSONObject()
                            .put("target", "MERGE_ARTICLES")
                            .put("synId", synId)
                            .put("hadPreviousSyn", prevSyn != null)
                            .put("prevStrength", prevSyn?.strength?.toDouble() ?: 0.0)
                            .put("primaryId", primary.id)
                            .put("primaryCompressed", primary.compressedPayloadBase64)
                            .put("primarySummary", primary.summary)
                            .put("primaryTags", primary.tagsCsv)
                            .put("primaryTokens", primary.searchTokens)
                            .put("primaryOrigBytes", primary.originalBytes)
                            .put("primaryCompBytes", primary.compressedBytes)
                            .put("primaryRatio", primary.compressionRatioPercent)
                            .put("primaryVersion", primary.version)
                            .put("primaryReviewed", primary.reviewed)
                            .put("primaryConfidence", primary.confidenceScore.toDouble())
                            .put("secondaryId", secondary.id)
                            .put("secondaryMergedInto", secondary.mergedIntoId)
                            .put("secondaryReviewed", secondary.reviewed)
                        snapshotJson = snapObj.toString()

                        val primaryBody = CompressionUtil.decompress(primary.compressedPayloadBase64).trim()
                        val secondaryBody = CompressionUtil.decompress(secondary.compressedPayloadBase64).trim()
                        val mergedBody = mergeUniqueParagraphs(primaryBody, secondaryBody, secondary.title)
                        val bundle = CompressionUtil.compress(mergedBody)
                        val mergedTags = (primary.tagsCsv.split(",") + secondary.tagsCsv.split(",") + listOf("fusionada"))
                            .map { it.trim().lowercase() }
                            .filter { it.isNotBlank() }
                            .distinct()
                            .take(12)
                        val mergedTokens = CompressionUtil.buildIndexString(primary.title, primary.summary, mergedBody, mergedTags)
                        knowledgeDao.update(
                            primary.copy(
                                compressedPayloadBase64 = bundle.base64Data,
                                originalBytes = bundle.originalBytes,
                                compressedBytes = bundle.compressedBytes,
                                compressionRatioPercent = bundle.ratioPercent,
                                tagsCsv = mergedTags.joinToString(","),
                                searchTokens = mergedTokens,
                                version = primary.version.coerceIn(1, 1_000_000) + 1,
                                confidenceScore = if (
                                    listOf(primary, secondary).any { art ->
                                        art.tagsCsv.split(",")
                                            .any { it.trim() == SelfImprovementEngine.DRAFT_TAG }
                                    }
                                ) {
                                    // Fusionar un borrador no lo verifica.
                                    minOf(
                                        maxOf(primary.confidenceScore, secondary.confidenceScore),
                                        0.55f
                                    )
                                } else {
                                    // Aprobar la fusión no verifica el
                                    // contenido: sin suelo artificial de 0,88.
                                    maxOf(
                                        primary.confidenceScore.takeIf { it.isFinite() } ?: 0.5f,
                                        secondary.confidenceScore.takeIf { it.isFinite() } ?: 0.5f
                                    ).coerceIn(0f, 0.99f)
                                },
                                reviewed = listOf(primary, secondary).none { art ->
                                    art.tagsCsv.split(",")
                                        .any { it.trim() == SelfImprovementEngine.DRAFT_TAG }
                                },
                                updatedAtMs = now
                            )
                        )
                        knowledgeDao.update(
                            secondary.copy(
                                mergedIntoId = primary.id,
                                reviewed = true,
                                updatedAtMs = now
                            )
                        )
                    } else {
                        return@withContext Result.failure(
                            IllegalStateException("Las fichas a fusionar ya no existen o ya están fusionadas.")
                        )
                    }
                    synapseDao.upsertAll(
                        listOf(
                            KnowledgeSynapseEntity(
                                id = synId,
                                sourceArticleId = minOf(idA, idB),
                                targetArticleId = maxOf(idA, idB),
                                strength = 0.96f,
                                reasonLabel = "Fusión aprobada",
                                updatedAtMs = now
                            )
                        )
                    )
                }
            }
            "CONFIDENCE_REVIEW" -> {
                val idsArr = payload.optJSONArray("articleIds") ?: JSONArray()
                val prevArr = JSONArray()
                val seenIds = mutableSetOf<Long>()
                for (i in 0 until minOf(idsArr.length(), 20)) {
                    val artId = idsArr.optLong(i, -1L)
                    if (artId <= 0 || !seenIds.add(artId)) continue
                    val art = knowledgeDao.getById(artId) ?: continue
                    if (art.mergedIntoId != 0L) continue
                    prevArr.put(
                        JSONObject().put("id", art.id)
                            .put("conf", art.confidenceScore.toDouble())
                            .put("reviewed", art.reviewed)
                    )
                    // Aprobar no verifica nada: la confianza no sube. Solo se
                    // marca revisada una ficha que no sea borrador sin verificar.
                    val isDraft = art.tagsCsv.split(",")
                        .any { it.trim() == SelfImprovementEngine.DRAFT_TAG }
                    if (!isDraft) {
                        knowledgeDao.update(art.copy(reviewed = true, updatedAtMs = now))
                    }
                }
                if (prevArr.length() == 0) {
                    return@withContext Result.failure(
                        IllegalStateException("No quedan fichas válidas para recalibrar.")
                    )
                }
                snapshotJson = JSONObject()
                    .put("target", "CONFIDENCE")
                    .put("articles", prevArr)
                    .toString()
            }
        }

        proposalDao.upsert(
            entity.copy(
                previousSnapshotJson = snapshotJson,
                status = ProposalStatus.APPROVED.name,
                resolvedAtMs = now
            )
        )
        Result.success("Evolución aprobada: ${entity.title}")
    }

    suspend fun rejectProposal(proposalId: String) =
        PROPOSAL_MUTEX.withLock { rejectProposalLocked(proposalId) }

    private suspend fun rejectProposalLocked(proposalId: String) =
        withContext(resourceGovernor.ioDispatcher()) {
        val entity = proposalDao.getById(proposalId) ?: return@withContext
        // Solo pendientes: rechazar una aprobada borraría su estado/snapshot
        // de rollback sin deshacer el cambio.
        if (entity.status != ProposalStatus.PENDING.name) return@withContext
        proposalDao.upsert(
            entity.copy(
                status = ProposalStatus.REJECTED.name,
                resolvedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun rollbackProposal(proposalId: String): Result<String> =
        PROPOSAL_MUTEX.withLock { rollbackProposalLocked(proposalId) }

    private suspend fun rollbackProposalLocked(proposalId: String): Result<String> =
        withContext(resourceGovernor.ioDispatcher()) {
        val entity = proposalDao.getById(proposalId)
            ?: return@withContext Result.failure(IllegalArgumentException("Propuesta no encontrada."))
        if (entity.status != ProposalStatus.APPROVED.name || entity.previousSnapshotJson.isBlank()) {
            return@withContext Result.failure(IllegalStateException("No hay snapshot previo para revertir."))
        }

        val snap = runCatching { JSONObject(entity.previousSnapshotJson) }.getOrNull()
            ?: return@withContext Result.failure(IllegalStateException("Snapshot corrupto."))

        var restored = false
        when (snap.optString("target")) {
            "USER_TWIN" -> {
                val twinObj = snap.optJSONObject("twin")
                if (twinObj != null) {
                    userTwinManager.restoreFromSnapshot(twinObj.toString())
                    restored = true
                }
            }
            "CONFIDENCE" -> {
                val arr = snap.optJSONArray("articles") ?: JSONArray()
                for (i in 0 until minOf(arr.length(), 20)) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optLong("id", -1L)
                    val prevConf = o.optDouble("conf", 0.7)
                        .takeIf { it.isFinite() }?.toFloat()?.coerceIn(0f, 1f) ?: 0.7f
                    val art = knowledgeDao.getById(id) ?: continue
                    knowledgeDao.update(
                        art.copy(
                            confidenceScore = prevConf,
                            reviewed = o.optBoolean("reviewed", art.reviewed),
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                    restored = true
                }
            }
            "MERGE_ARTICLES" -> {
                val primaryId = snap.optLong("primaryId", -1L)
                val secondaryId = snap.optLong("secondaryId", -1L)
                if (primaryId > 0) {
                    knowledgeDao.getById(primaryId)?.let { art ->
                        knowledgeDao.update(
                            art.copy(
                                compressedPayloadBase64 = snap.optString(
                                    "primaryCompressed", art.compressedPayloadBase64
                                ).take(2_000_000),
                                summary = snap.optString("primarySummary", art.summary).take(600),
                                tagsCsv = snap.optString("primaryTags", art.tagsCsv).take(2_000),
                                searchTokens = snap.optString("primaryTokens", art.searchTokens)
                                    .take(20_000),
                                originalBytes = snap.optInt("primaryOrigBytes", art.originalBytes)
                                    .coerceIn(0, 10_000_000),
                                compressedBytes = snap.optInt("primaryCompBytes", art.compressedBytes)
                                    .coerceIn(0, 10_000_000),
                                compressionRatioPercent = snap.optInt(
                                    "primaryRatio", art.compressionRatioPercent
                                ).coerceIn(0, 10_000),
                                version = snap.optInt("primaryVersion", art.version)
                                    .coerceIn(1, 1_000_000),
                                confidenceScore = snap.optDouble("primaryConfidence", Double.NaN)
                                    .takeIf { it.isFinite() }?.toFloat()?.coerceIn(0f, 1f)
                                    ?: art.confidenceScore,
                                reviewed = snap.optBoolean("primaryReviewed", false),
                                updatedAtMs = System.currentTimeMillis()
                            )
                        )
                        restored = true
                    }
                }
                if (secondaryId > 0) {
                    knowledgeDao.getById(secondaryId)?.let { art ->
                        knowledgeDao.update(
                            art.copy(
                                mergedIntoId = snap.optLong("secondaryMergedInto", 0L),
                                reviewed = snap.optBoolean("secondaryReviewed", false),
                                updatedAtMs = System.currentTimeMillis()
                            )
                        )
                    }
                }
                val synId = snap.optString("synId")
                if (synId.isNotBlank()) {
                    val existing = synapseDao.getAllOnce().firstOrNull { it.id == synId }
                    if (existing != null) {
                        // Sin borrado por id en el DAO: si la fusión creó la
                        // sinapsis, se neutraliza (antes quedaba a 0.96 tras
                        // el rollback, como si la fusión siguiera vigente).
                        val restoredStrength = if (snap.optBoolean("hadPreviousSyn", false)) {
                            snap.optDouble("prevStrength", 0.5)
                                .takeIf { it.isFinite() }?.toFloat()?.coerceIn(0f, 1f) ?: 0.5f
                        } else {
                            0.1f
                        }
                        synapseDao.upsertAll(
                            listOf(
                                existing.copy(
                                    strength = restoredStrength,
                                    reasonLabel = "Revertida",
                                    updatedAtMs = System.currentTimeMillis()
                                )
                            )
                        )
                    }
                }
            }
            "SYNAPSE" -> {
                val synId = snap.optString("id")
                val hadPrev = snap.optBoolean("hadPrevious", false)
                val prevStrength = snap.optDouble("strength", 0.5)
                    .takeIf { it.isFinite() }?.toFloat()?.coerceIn(0f, 1f) ?: 0.5f
                if (hadPrev && synId.isNotBlank()) {
                    val existing = synapseDao.getAllOnce().firstOrNull { it.id == synId }
                    if (existing != null) {
                        synapseDao.upsertAll(listOf(existing.copy(strength = prevStrength)))
                        restored = true
                    }
                }
            }
            else -> {
                return@withContext Result.failure(
                    IllegalStateException("No reconozco el tipo de cambio; no se ha revertido nada.")
                )
            }
        }
        if (!restored) {
            return@withContext Result.failure(
                IllegalStateException("No había datos que restaurar; no se ha revertido nada.")
            )
        }

        proposalDao.upsert(
            entity.copy(
                status = ProposalStatus.ROLLED_BACK.name,
                resolvedAtMs = System.currentTimeMillis()
            )
        )
        Result.success("Cambio revertido: ${entity.title}")
    }

    suspend fun exportSynapsesJson(): JSONArray = withContext(resourceGovernor.ioDispatcher()) {
        val arr = JSONArray()
        synapseDao.getAllOnce().forEach { s ->
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("sourceArticleId", s.sourceArticleId)
                    .put("targetArticleId", s.targetArticleId)
                    .put("strength", s.strength.toDouble())
                    .put("reasonLabel", s.reasonLabel)
                    .put("updatedAtMs", s.updatedAtMs)
            )
        }
        arr
    }

    suspend fun exportProposalsJson(): JSONArray = withContext(resourceGovernor.ioDispatcher()) {
        val arr = JSONArray()
        proposalDao.getAllOnce().forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("title", p.title)
                    .put("rationale", p.rationale)
                    .put("kind", p.kind)
                    .put("payloadJson", p.payloadJson)
                    .put("previousSnapshotJson", p.previousSnapshotJson)
                    .put("status", p.status)
                    .put("createdAtMs", p.createdAtMs)
                    .put("resolvedAtMs", p.resolvedAtMs)
            )
        }
        arr
    }

    suspend fun importSynapsesJson(arr: JSONArray) = withContext(resourceGovernor.ioDispatcher()) {
        val list = mutableListOf<KnowledgeSynapseEntity>()
        for (i in 0 until minOf(arr.length(), 2_000)) {
            val o = arr.optJSONObject(i) ?: continue
            val s = o.optLong("sourceArticleId", -1L)
            val t = o.optLong("targetArticleId", -1L)
            if (s <= 0 || t <= 0 || s == t) continue
            list.add(
                KnowledgeSynapseEntity(
                    // Id canónico: un id importado arbitrario duplicaba pares.
                    id = synapseId(s, t),
                    sourceArticleId = minOf(s, t),
                    targetArticleId = maxOf(s, t),
                    strength = o.optDouble("strength", 0.5)
                        .takeIf { it.isFinite() }?.toFloat()?.coerceIn(0.1f, 1.0f) ?: 0.5f,
                    reasonLabel = o.optString("reasonLabel", "Sinapsis importada").take(64),
                    updatedAtMs = o.optLong("updatedAtMs", System.currentTimeMillis())
                        .coerceIn(0L, System.currentTimeMillis())
                )
            )
        }
        if (list.isNotEmpty()) synapseDao.upsertAll(list.distinctBy { it.id })
    }

    suspend fun importProposalsJson(arr: JSONArray) = withContext(resourceGovernor.ioDispatcher()) {
        for (i in 0 until minOf(arr.length(), 200)) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id").trim().take(120)
            val title = o.optString("title").trim().take(160)
            if (id.isBlank() || title.isBlank()) continue
            // Restaurar no resucita ni reescribe propuestas ya existentes
            // (una aprobada no debe volver a pendiente y reaplicarse).
            if (proposalDao.getById(id) != null) continue
            proposalDao.upsert(
                EvolutionProposalEntity(
                    id = id,
                    title = title,
                    rationale = o.optString("rationale").take(600),
                    kind = ProposalKind.fromString(
                        o.optString("kind", ProposalKind.SYSTEM_HINT.name)
                    ).name,
                    payloadJson = o.optString("payloadJson", "{}").take(4_000),
                    previousSnapshotJson = o.optString("previousSnapshotJson", "").take(20_000),
                    status = ProposalStatus.fromString(
                        o.optString("status", ProposalStatus.PENDING.name)
                    ).name,
                    createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis())
                        .coerceIn(0L, System.currentTimeMillis()),
                    resolvedAtMs = o.optLong("resolvedAtMs", 0L)
                        .coerceIn(0L, System.currentTimeMillis())
                )
            )
        }
    }

    companion object {
        private val PROPOSAL_MUTEX = Mutex()

        fun synapseId(a: Long, b: Long): String {
            val low = minOf(a, b)
            val high = maxOf(a, b)
            return "${low}_${high}"
        }

        /**
         * Pure function computing bounded knowledge synapses from tag/token overlap and category affinity.
         * Capped per article (top 4 links) to keep local storage crisp and RAG expansion fast.
         */
        fun computeSynapses(
            articles: List<KnowledgeArticleEntity>,
            nowMs: Long = System.currentTimeMillis(),
            maxLinksPerArticle: Int = 4
        ): List<KnowledgeSynapseEntity> {
            if (articles.size < 2 || maxLinksPerArticle <= 0) return emptyList()
            val cappedLinks = maxLinksPerArticle.coerceAtMost(8)
            // Muestra ANTES de tokenizar: antes se tokenizaba toda la base
            // aunque el barrido O(n^2) ya estaba acotado a 160.
            val usable = articles
                .filter { it.id > 0 && it.mergedIntoId == 0L }
                .distinctBy { it.id }
            if (usable.size < 2) return emptyList()
            val sample = if (usable.size > 160) {
                usable.sortedByDescending { it.updatedAtMs }.take(160)
            } else {
                usable
            }
            val tokenSets = sample.associate { art ->
                val tagTokens = art.tagsCsv.split(",")
                    .flatMap { CompressionUtil.tokenize(it) }
                    .toSet()
                val titleTokens = CompressionUtil.tokenize(art.title).toSet()
                art.id to (tagTokens + titleTokens).filter { it.length >= 3 }.toSet()
            }

            val bestByPair = mutableMapOf<String, KnowledgeSynapseEntity>()
            val linksCount = mutableMapOf<Long, Int>()

            // Bound O(n^2) sweep safely on very large knowledge bases
            for (i in 0 until sample.size) {
                val a = sample[i]
                val tokensA = tokenSets[a.id].orEmpty()
                if (tokensA.isEmpty()) continue
                for (j in i + 1 until sample.size) {
                    val b = sample[j]
                    val tokensB = tokenSets[b.id].orEmpty()
                    if (tokensB.isEmpty()) continue
                    val shared = tokensA.intersect(tokensB)
                    if (shared.isEmpty()) continue
                    val unionSize = (tokensA.size + tokensB.size - shared.size).coerceAtLeast(1)
                    val jaccard = shared.size.toFloat() / unionSize.toFloat()
                    val categoryBonus = if (a.category == b.category) 0.12f else 0f
                    val strength = (jaccard * 1.4f + categoryBonus).coerceIn(0f, 1f)
                    if (strength >= 0.22f || shared.size >= 2) {
                        val id = synapseId(a.id, b.id)
                        val reason = if (shared.isNotEmpty()) {
                            "Temas: ${shared.take(2).joinToString(", ")}"
                        } else {
                            "Categoría ${a.category}"
                        }
                        val existing = bestByPair[id]
                        if (existing == null || strength > existing.strength) {
                            bestByPair[id] = KnowledgeSynapseEntity(
                                id = id,
                                sourceArticleId = minOf(a.id, b.id),
                                targetArticleId = maxOf(a.id, b.id),
                                strength = strength,
                                reasonLabel = reason.take(64),
                                updatedAtMs = nowMs
                            )
                        }
                    }
                }
            }

            return bestByPair.values
                .sortedByDescending { it.strength }
                .filter { syn ->
                    val ca = linksCount.getOrDefault(syn.sourceArticleId, 0)
                    val cb = linksCount.getOrDefault(syn.targetArticleId, 0)
                    if (ca < cappedLinks && cb < cappedLinks) {
                        linksCount[syn.sourceArticleId] = ca + 1
                        linksCount[syn.targetArticleId] = cb + 1
                        true
                    } else {
                        false
                    }
                }
        }

        fun extractExcludedMergePairs(
            proposals: List<EvolutionProposalEntity>,
            synapses: List<KnowledgeSynapseEntity>,
            strongSynapseThreshold: Float = 0.85f
        ): Set<String> {
            val excluded = mutableSetOf<String>()
            proposals.forEach { prop ->
                if (prop.kind == ProposalKind.MERGE_KNOWLEDGE.name &&
                    (prop.status == ProposalStatus.APPROVED.name ||
                        prop.status == ProposalStatus.REJECTED.name ||
                        prop.status == ProposalStatus.PENDING.name)
                ) {
                    val (a, b) = runCatching {
                        val obj = JSONObject(prop.payloadJson)
                        obj.optLong("articleA", -1L) to obj.optLong("articleB", -1L)
                    }.getOrElse {
                        val aMatch = Regex("\"articleA\"\\s*:\\s*(\\d+)").find(prop.payloadJson)
                        val bMatch = Regex("\"articleB\"\\s*:\\s*(\\d+)").find(prop.payloadJson)
                        (aMatch?.groupValues?.get(1)?.toLongOrNull() ?: -1L) to
                            (bMatch?.groupValues?.get(1)?.toLongOrNull() ?: -1L)
                    }
                    if (a > 0 && b > 0 && a != b) {
                        excluded.add(synapseId(a, b))
                    }
                }
            }
            synapses.forEach { syn ->
                if (syn.strength >= strongSynapseThreshold ||
                    syn.reasonLabel.contains("aprobado", ignoreCase = true) ||
                    syn.reasonLabel.contains("fusión", ignoreCase = true)
                ) {
                    excluded.add(synapseId(syn.sourceArticleId, syn.targetArticleId))
                }
            }
            return excluded
        }

        fun mergeUniqueParagraphs(primaryBody: String, secondaryBody: String, secondaryTitle: String): String {
            val primaryLines = primaryBody.lines().map { it.trim() }.filter { it.isNotBlank() }
            val existingNorm = primaryLines.map { CompressionUtil.normalizeText(it) }.toSet()
            val seenExtra = mutableSetOf<String>()
            val extra = secondaryBody.lines()
                .map { it.trim().take(4_000) }
                .filter { line ->
                    if (line.length < 16) return@filter false
                    val norm = CompressionUtil.normalizeText(line)
                    norm !in existingNorm && seenExtra.add(norm)
                }
            val safeTitle = secondaryTitle.replace(Regex("\\s+"), " ").trim().take(120)
            return if (extra.isEmpty()) {
                primaryBody.take(60_000)
            } else {
                buildString {
                    append(primaryBody.trim())
                    appendLine()
                    appendLine()
                    appendLine("— Fusionado desde «$safeTitle»:")
                    extra.forEach { appendLine(it) }
                }.trim().take(60_000)
            }
        }

        fun findMergeCandidates(
            articles: List<KnowledgeArticleEntity>,
            excludedPairs: Set<String> = emptySet()
        ): List<Pair<KnowledgeArticleEntity, KnowledgeArticleEntity>> {
            val out = mutableListOf<Pair<KnowledgeArticleEntity, KnowledgeArticleEntity>>()
            val active = articles
                .filter { art ->
                    art.id > 0 && art.mergedIntoId == 0L && !art.reviewed &&
                        art.sourceType != com.example.data.model.KnowledgeSourceType.USER_NOTE.name &&
                        art.sourceType != com.example.data.model.KnowledgeSourceType.CONVERSATION.name &&
                        !art.sourceLabel.startsWith("Archivo Local") &&
                        art.tagsCsv.split(",").none {
                            it.trim() == SelfImprovementEngine.DRAFT_TAG
                        }
                }
                .distinctBy { it.id }
                .sortedByDescending { it.updatedAtMs }
                .take(100)
            val titleTokens = active.map { CompressionUtil.tokenize(it.title).toSet() }
            for (i in 0 until active.size) {
                val tA = titleTokens[i]
                if (tA.size < 2) continue
                for (j in i + 1 until active.size) {
                    val pairKey = synapseId(active[i].id, active[j].id)
                    if (pairKey in excludedPairs) continue
                    val tB = titleTokens[j]
                    if (tB.size < 2) continue
                    val inter = tA.intersect(tB).size.toDouble()
                    val union = tA.union(tB).size.toDouble()
                    if (union > 0.0 && inter / union >= 0.55) {
                        out.add(active[i] to active[j])
                        if (out.size >= 5) return out
                    }
                }
            }
            return out
        }

        private fun EvolutionProposalEntity.toUi() = EvolutionProposalUi(
            id = id,
            title = title,
            rationale = rationale,
            kind = ProposalKind.fromString(kind),
            payloadJson = payloadJson,
            previousSnapshotJson = previousSnapshotJson,
            status = ProposalStatus.fromString(status),
            createdAtMs = createdAtMs,
            resolvedAtMs = resolvedAtMs
        )
    }
}
