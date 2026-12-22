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
import kotlinx.coroutines.flow.map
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
        val synapsesToSave = computeSynapses(articles, now)
        if (synapsesToSave.isNotEmpty()) {
            synapseDao.upsertAll(synapsesToSave)
        }

        val lowConfidence = articles.filter { it.confidenceScore < 0.72f }
        val agentMessages = recentMessages.filter { it.sender == MessageSender.AGENT }
        val positiveFeedback = agentMessages.count { it.userFeedback > 0 }
        val negativeFeedback = agentMessages.count { it.userFeedback < 0 }
        val unmatchedQueries = agentMessages.count {
            it.content.contains("No encontré una coincidencia", ignoreCase = true) ||
                it.content.contains("sin coincidencias", ignoreCase = true)
        }
        val duplicateCandidates = findMergeCandidates(articles)
        val existingPendingTitles = proposalDao.getAllOnce()
            .filter { it.status == ProposalStatus.PENDING.name }
            .map { it.title.lowercase() }
            .toSet()

        val createdProposals = mutableListOf<EvolutionProposalEntity>()

        // Proposal 1: Style adaptation based on feedback
        if (negativeFeedback >= 2 && "modo conciso" !in existingPendingTitles.joinToString(" ")) {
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

        // Proposal 2: Near-duplicate knowledge merge opportunity
        if (duplicateCandidates.isNotEmpty() && existingPendingTitles.none { it.contains("consolidar") }) {
            val samplePair = duplicateCandidates.first()
            val payload = JSONObject()
                .put("target", "MERGE_HINT")
                .put("articleA", samplePair.first.id)
                .put("articleB", samplePair.second.id)
            createdProposals.add(
                EvolutionProposalEntity(
                    id = "prop_merge_${now}_3",
                    title = "Consolidar ${duplicateCandidates.size} pares de fichas similares",
                    rationale = "Ejemplo detectado: «${samplePair.first.title}» y «${samplePair.second.title}» comparten alta similitud léxica. Al aprobar se elevará su vínculo sináptico y se marcará revisión.",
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
                    rationale = "Hay fichas por debajo del 72% de confianza local. Se sugiere recalibrar su prioridad de recuperación tras revisarlas.",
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
            val geminiRes = runCatching {
                geminiEngine.reflectWithContext(
                    constitutionHeader = header,
                    metricsSummary = localSummary,
                    maxOutputTokens = resourceGovernor.effectiveConfig.value.outputBudget.maxOutputTokens.coerceAtMost(512)
                )
            }.getOrNull()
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
    suspend fun approveProposal(proposalId: String): Result<String> = withContext(resourceGovernor.ioDispatcher()) {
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

        var snapshotJson = ""
        val now = System.currentTimeMillis()
        when (target) {
            "USER_TWIN" -> {
                snapshotJson = JSONObject()
                    .put("target", "USER_TWIN")
                    .put("twin", JSONObject(userTwinManager.snapshotJson()))
                    .toString()
                val current = userTwinManager.getProfileOnce()
                val newStyle = payload.optString("stylePreference").takeIf { it.isNotBlank() }
                    ?.let { ResponseStylePref.fromString(it) } ?: current.stylePreference
                val newTone = payload.optString("tonePreference").takeIf { it.isNotBlank() }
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
                if (idA > 0 && idB > 0 && idA != idB) {
                    val synId = synapseId(idA, idB)
                    val prev = synapseDao.getForArticle(idA).firstOrNull { it.id == synId }
                    snapshotJson = JSONObject()
                        .put("target", "SYNAPSE")
                        .put("id", synId)
                        .put("hadPrevious", prev != null)
                        .put("strength", prev?.strength?.toDouble() ?: 0.0)
                        .toString()
                    synapseDao.upsertAll(
                        listOf(
                            KnowledgeSynapseEntity(
                                id = synId,
                                sourceArticleId = minOf(idA, idB),
                                targetArticleId = maxOf(idA, idB),
                                strength = 0.96f,
                                reasonLabel = "Vínculo aprobado",
                                updatedAtMs = now
                            )
                        )
                    )
                }
            }
            "CONFIDENCE_REVIEW" -> {
                val idsArr = payload.optJSONArray("articleIds") ?: JSONArray()
                val prevArr = JSONArray()
                for (i in 0 until idsArr.length()) {
                    val artId = idsArr.optLong(i, -1L)
                    if (artId <= 0) continue
                    val art = knowledgeDao.getById(artId) ?: continue
                    prevArr.put(JSONObject().put("id", art.id).put("conf", art.confidenceScore.toDouble()))
                    val tuned = (art.confidenceScore + 0.12f).coerceAtMost(0.86f)
                    knowledgeDao.update(art.copy(confidenceScore = tuned, updatedAtMs = now))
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

    suspend fun rejectProposal(proposalId: String) = withContext(resourceGovernor.ioDispatcher()) {
        val entity = proposalDao.getById(proposalId) ?: return@withContext
        proposalDao.upsert(
            entity.copy(
                status = ProposalStatus.REJECTED.name,
                resolvedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun rollbackProposal(proposalId: String): Result<String> = withContext(resourceGovernor.ioDispatcher()) {
        val entity = proposalDao.getById(proposalId)
            ?: return@withContext Result.failure(IllegalArgumentException("Propuesta no encontrada."))
        if (entity.status != ProposalStatus.APPROVED.name || entity.previousSnapshotJson.isBlank()) {
            return@withContext Result.failure(IllegalStateException("No hay snapshot previo para revertir."))
        }

        val snap = runCatching { JSONObject(entity.previousSnapshotJson) }.getOrNull()
            ?: return@withContext Result.failure(IllegalStateException("Snapshot corrupto."))

        when (snap.optString("target")) {
            "USER_TWIN" -> {
                val twinObj = snap.optJSONObject("twin")
                if (twinObj != null) userTwinManager.restoreFromSnapshot(twinObj.toString())
            }
            "CONFIDENCE" -> {
                val arr = snap.optJSONArray("articles") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optLong("id", -1L)
                    val prevConf = o.optDouble("conf", 0.7).toFloat()
                    val art = knowledgeDao.getById(id) ?: continue
                    knowledgeDao.update(art.copy(confidenceScore = prevConf, updatedAtMs = System.currentTimeMillis()))
                }
            }
            "SYNAPSE" -> {
                val synId = snap.optString("id")
                val hadPrev = snap.optBoolean("hadPrevious", false)
                val prevStrength = snap.optDouble("strength", 0.5).toFloat()
                if (hadPrev && synId.isNotBlank()) {
                    val existing = synapseDao.getAllOnce().firstOrNull { it.id == synId }
                    if (existing != null) {
                        synapseDao.upsertAll(listOf(existing.copy(strength = prevStrength)))
                    }
                }
            }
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
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id").trim()
            val s = o.optLong("sourceArticleId", -1L)
            val t = o.optLong("targetArticleId", -1L)
            if (id.isBlank() || s <= 0 || t <= 0 || s == t) continue
            list.add(
                KnowledgeSynapseEntity(
                    id = id,
                    sourceArticleId = minOf(s, t),
                    targetArticleId = maxOf(s, t),
                    strength = o.optDouble("strength", 0.5).toFloat().coerceIn(0.1f, 1.0f),
                    reasonLabel = o.optString("reasonLabel", "Sinapsis importada"),
                    updatedAtMs = o.optLong("updatedAtMs", System.currentTimeMillis())
                )
            )
        }
        if (list.isNotEmpty()) synapseDao.upsertAll(list)
    }

    suspend fun importProposalsJson(arr: JSONArray) = withContext(resourceGovernor.ioDispatcher()) {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id").trim()
            val title = o.optString("title").trim()
            if (id.isBlank() || title.isBlank()) continue
            proposalDao.upsert(
                EvolutionProposalEntity(
                    id = id,
                    title = title,
                    rationale = o.optString("rationale"),
                    kind = o.optString("kind", ProposalKind.SYSTEM_HINT.name),
                    payloadJson = o.optString("payloadJson", "{}"),
                    previousSnapshotJson = o.optString("previousSnapshotJson", ""),
                    status = o.optString("status", ProposalStatus.PENDING.name),
                    createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                    resolvedAtMs = o.optLong("resolvedAtMs", 0L)
                )
            )
        }
    }

    companion object {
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
            if (articles.size < 2) return emptyList()
            val tokenSets = articles.associate { art ->
                val tagTokens = art.tagsCsv.split(",")
                    .flatMap { CompressionUtil.tokenize(it) }
                    .toSet()
                val titleTokens = CompressionUtil.tokenize(art.title).toSet()
                art.id to (tagTokens + titleTokens).filter { it.length >= 3 }.toSet()
            }

            val bestByPair = mutableMapOf<String, KnowledgeSynapseEntity>()
            val linksCount = mutableMapOf<Long, Int>()

            // Bound O(n^2) sweep safely on very large knowledge bases
            val sample = if (articles.size > 160) articles.sortedByDescending { it.updatedAtMs }.take(160) else articles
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
                    if (ca < maxLinksPerArticle && cb < maxLinksPerArticle) {
                        linksCount[syn.sourceArticleId] = ca + 1
                        linksCount[syn.targetArticleId] = cb + 1
                        true
                    } else {
                        false
                    }
                }
        }

        fun findMergeCandidates(
            articles: List<KnowledgeArticleEntity>
        ): List<Pair<KnowledgeArticleEntity, KnowledgeArticleEntity>> {
            val out = mutableListOf<Pair<KnowledgeArticleEntity, KnowledgeArticleEntity>>()
            val sample = articles.take(100)
            for (i in 0 until sample.size) {
                val tA = CompressionUtil.tokenize(sample[i].title).toSet()
                if (tA.size < 2) continue
                for (j in i + 1 until sample.size) {
                    val tB = CompressionUtil.tokenize(sample[j].title).toSet()
                    if (tB.size < 2) continue
                    val inter = tA.intersect(tB).size.toDouble()
                    val union = tA.union(tB).size.toDouble()
                    if (union > 0.0 && inter / union >= 0.55) {
                        out.add(sample[i] to sample[j])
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
