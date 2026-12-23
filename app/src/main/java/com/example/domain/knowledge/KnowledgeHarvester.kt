package com.example.domain.knowledge

import com.example.data.local.KnowledgeArticleEntity
import com.example.data.local.KnowledgeDao
import com.example.data.model.AuditDecision
import com.example.data.model.AuditOperation
import com.example.data.model.HarvestProgressSummary
import com.example.data.model.KnowledgeCategory
import com.example.data.model.KnowledgeSourceType
import com.example.domain.ai.GeminiEngine
import com.example.domain.ai.GeminiErrorDiagnostics
import com.example.domain.ai.SynthesizedKnowledge
import com.example.domain.connectors.ConnectorsManager
import com.example.domain.security.SafetyEngine
import kotlinx.coroutines.CancellationException

/**
 * Batch Knowledge Harvester & Smart Deduplication Engine (Online -> Offline).
 * - Plans 5 essential subtopics for a topic/category (or synthesizes a URL entry)
 * - Validates every input and synthesized ficha through SafetyEngine
 * - Compresses payloads with Deflater (zlib) with NO artificial document or 5/25 MB cap
 * - Deduplicates & merges against existing encyclopedia articles (NEVER modifies user files or notes!)
 */
class KnowledgeHarvester(
    private val knowledgeDao: KnowledgeDao,
    private val geminiEngine: GeminiEngine,
    private val safetyEngine: SafetyEngine,
    private val connectorsManager: ConnectorsManager,
    private val deviceFreeBytesProvider: () -> Long = { Long.MAX_VALUE },
    private val onKnowledgeUpserted: (suspend (UpsertResult) -> Unit)? = null
) {
    companion object {
        const val MIN_OS_FREE_SAFETY_BYTES = 20L * 1024L * 1024L // OS safety cushion only, NOT an app cap
        const val DEDUP_JACCARD_THRESHOLD = 0.62
        const val FILE_SOURCE_PREFIX = "Archivo Local"
    }

    data class UpsertResult(
        val title: String,
        val merged: Boolean,
        val originalBytes: Int,
        val compressedBytes: Int,
        val ratioPercent: Int
    )

    /**
     * Con [asUnverifiedDraft] lo aprendido online entra como borrador:
     * confianza baja, etiqueta de no verificado y JAMÁS fusionado sobre una
     * ficha seed, revisada, de confianza alta o nota del usuario (esas no se
     * sobrescriben; el borrador convive como ficha aparte).
     */
    suspend fun upsertDeduplicated(
        synthesized: SynthesizedKnowledge,
        sourceLabel: String,
        sourceUrl: String,
        sourceType: KnowledgeSourceType = KnowledgeSourceType.GEMINI_ONLINE,
        confidenceScore: Float = 0.88f,
        asUnverifiedDraft: Boolean = false
    ): Result<UpsertResult> {
        val preBundle = CompressionUtil.compress(synthesized.body)
        val freeBytes = deviceFreeBytesProvider()
        if (freeBytes < MIN_OS_FREE_SAFETY_BYTES + preBundle.compressedBytes) {
            return Result.failure(
                IllegalStateException("Espacio físico insuficiente en el dispositivo (${CompressionUtil.formatBytes(freeBytes)} libres). Libera almacenamiento del teléfono.")
            )
        }

        val allExisting = knowledgeDao.getAllArticlesOnce()
        if (asUnverifiedDraft) {
            val duplicate = KnowledgeEvolutionEngine.findBestDuplicateCandidate(
                title = synthesized.title,
                keywords = synthesized.tags,
                existing = allExisting
            )
            val protectedExisting = duplicate != null && (
                duplicate.isSeed || duplicate.reviewed ||
                    duplicate.confidenceScore >= 0.72f ||
                    duplicate.sourceType == KnowledgeSourceType.USER_NOTE.name
                )
            if (protectedExisting) {
                val draftTitle = "${synthesized.title.take(100)} (borrador sin verificar)"
                val alreadyDraft = allExisting.firstOrNull {
                    CompressionUtil.normalizeText(it.title) == CompressionUtil.normalizeText(draftTitle)
                }
                val bundle = CompressionUtil.compress(synthesized.body)
                val now = System.currentTimeMillis()
                val tags = (synthesized.tags + listOf("borrador-sin-verificar", "no-verificado"))
                    .map { it.trim().lowercase() }.filter { it.isNotBlank() }.distinct().take(12)
                val entity = KnowledgeArticleEntity(
                    id = alreadyDraft?.id ?: 0L,
                    title = draftTitle,
                    category = synthesized.category.name,
                    summary = synthesized.summary,
                    compressedPayloadBase64 = bundle.base64Data,
                    searchTokens = CompressionUtil.buildIndexString(
                        draftTitle, synthesized.summary, synthesized.body, tags
                    ),
                    tagsCsv = tags.joinToString(","),
                    sourceLabel = sourceLabel,
                    sourceUrl = sourceUrl,
                    originalBytes = bundle.originalBytes,
                    compressedBytes = bundle.compressedBytes,
                    compressionRatioPercent = bundle.ratioPercent,
                    createdAtMs = alreadyDraft?.createdAtMs ?: now,
                    isSeed = false,
                    sourceType = sourceType.name,
                    confidenceScore = confidenceScore.coerceIn(0.1f, 0.55f),
                    accessCount = alreadyDraft?.accessCount ?: 0,
                    version = (alreadyDraft?.version ?: 0) + 1,
                    updatedAtMs = now,
                    reviewed = false
                )
                if (alreadyDraft != null) knowledgeDao.update(entity) else knowledgeDao.insert(entity)
                val result = UpsertResult(
                    title = draftTitle,
                    merged = alreadyDraft != null,
                    originalBytes = bundle.originalBytes,
                    compressedBytes = bundle.compressedBytes,
                    ratioPercent = bundle.ratioPercent
                )
                runCatching { onKnowledgeUpserted?.invoke(result) }
                return Result.success(result)
            }
        }
        val outcome = KnowledgeEvolutionEngine.evolve(
            incoming = KnowledgeEvolutionEngine.EvolutionCandidateInput(
                title = synthesized.title,
                category = synthesized.category,
                summary = synthesized.summary,
                body = synthesized.body,
                keywords = synthesized.tags,
                sourceType = sourceType,
                sourceLabel = sourceLabel,
                sourceUrl = sourceUrl,
                confidenceScore = confidenceScore
            ),
            existingArticles = allExisting
        )

        val entityToSave = if (asUnverifiedDraft) {
            // Fusionar un borrador nunca sube la confianza ni marca revisado.
            outcome.entity.copy(
                confidenceScore = minOf(outcome.entity.confidenceScore, 0.55f),
                reviewed = false,
                tagsCsv = (outcome.entity.tagsCsv.split(",") +
                    listOf("borrador-sin-verificar", "no-verificado"))
                    .map { it.trim().lowercase() }.filter { it.isNotBlank() }
                    .distinct().take(14).joinToString(",")
            )
        } else {
            outcome.entity
        }
        if (outcome.merged) {
            knowledgeDao.update(entityToSave)
        } else {
            knowledgeDao.insert(entityToSave)
        }
        val upsertResult = UpsertResult(
            title = outcome.entity.title,
            merged = outcome.merged,
            originalBytes = outcome.originalBytes,
            compressedBytes = outcome.compressedBytes,
            ratioPercent = outcome.ratioPercent
        )
        runCatching { onKnowledgeUpserted?.invoke(upsertResult) }
        return Result.success(upsertResult)
    }

    /**
     * Runs batch harvesting with live progress callbacks.
     */
    suspend fun harvestTopic(
        topicOrUrl: String,
        preferredCategory: KnowledgeCategory?,
        strictShield: Boolean,
        maxSubtopics: Int = 5,
        onProgress: suspend (HarvestProgressSummary) -> Unit
    ): HarvestProgressSummary {
        val preSafety = safetyEngine.evaluateExternalSource(topicOrUrl, strictShield)
        if (!preSafety.isAllowed) {
            connectorsManager.logAudit(
                service = "KnowledgeHarvester",
                operation = AuditOperation.KNOWLEDGE,
                decision = AuditDecision.BLOCKED,
                reason = "Tema/URL rechazado por seguridad",
                detail = preSafety.reason
            )
            val errSummary = HarvestProgressSummary(
                topic = topicOrUrl,
                totalSteps = 1,
                completedSteps = 1,
                currentLabel = "Bloqueado por SafetyEngine: ${preSafety.reason}",
                isFinished = true,
                hasError = true
            )
            onProgress(errSummary)
            return errSummary
        }

        val cleanTarget = preSafety.sanitizedText.trim()
        onProgress(
            HarvestProgressSummary(
                topic = cleanTarget,
                totalSteps = maxSubtopics,
                completedSteps = 0,
                currentLabel = "Planificando subtemas esenciales con Gemini..."
            )
        )

        val (resolvedCategory, subtopics) = try {
            if (cleanTarget.startsWith("http://", true) || cleanTarget.startsWith("https://", true)) {
                (preferredCategory ?: KnowledgeCategory.TECNOLOGIA) to listOf(cleanTarget)
            } else {
                val (cat, planned) = geminiEngine.planHarvestSubtopics(cleanTarget, maxSubtopics)
                (preferredCategory ?: cat) to planned
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            (preferredCategory ?: KnowledgeCategory.TECNOLOGIA) to listOf(cleanTarget)
        }

        var added = 0
        var merged = 0
        var totalOrig = 0L
        var totalComp = 0L
        val completedTitles = mutableListOf<String>()

        for ((index, subtopic) in subtopics.withIndex()) {
            val stepNum = index + 1
            onProgress(
                HarvestProgressSummary(
                    topic = cleanTarget,
                    totalSteps = subtopics.size,
                    completedSteps = index,
                    currentLabel = "Aprendiendo $stepNum/${subtopics.size}: $subtopic...",
                    addedCount = added,
                    mergedCount = merged,
                    totalOriginalBytes = totalOrig,
                    totalCompressedBytes = totalComp,
                    ratioPercent = computeRatio(totalOrig, totalComp),
                    completedTitles = completedTitles.toList()
                )
            )
            try {
                val synthesized = geminiEngine.synthesizeKnowledgeEntry(
                    sourceOrTopic = "$cleanTarget — $subtopic",
                    preferredCategory = resolvedCategory
                )
                val postSafety = safetyEngine.evaluateInput(
                    rawText = "${synthesized.title}\n${synthesized.summary}\n${synthesized.body}",
                    strictShield = strictShield,
                    redactPii = true
                )
                if (!postSafety.isAllowed) {
                    connectorsManager.logAudit(
                        service = "KnowledgeHarvester",
                        operation = AuditOperation.SECURITY,
                        decision = AuditDecision.BLOCKED,
                        reason = "Subtema descartado post-análisis",
                        detail = subtopic
                    )
                    continue
                }
                val isSourceUrl = cleanTarget.startsWith("http", true)
                val upsert = upsertDeduplicated(
                    synthesized = synthesized,
                    sourceLabel = "Cosecha Online · ${synthesized.engineUsed}",
                    sourceUrl = if (isSourceUrl) cleanTarget else "harvest://${CompressionUtil.normalizeText(cleanTarget).replace(" ", "-")}",
                    sourceType = if (isSourceUrl) KnowledgeSourceType.URL else KnowledgeSourceType.GEMINI_ONLINE,
                    confidenceScore = if (isSourceUrl) 0.90f else 0.87f
                )
                upsert.onSuccess { res ->
                    if (res.merged) merged++ else added++
                    totalOrig += res.originalBytes
                    totalComp += res.compressedBytes
                    completedTitles.add(if (res.merged) "${res.title} (fusionada)" else res.title)
                }.onFailure { err ->
                    val quotaFail = HarvestProgressSummary(
                        topic = cleanTarget,
                        totalSteps = subtopics.size,
                        completedSteps = stepNum,
                        currentLabel = err.localizedMessage ?: "Cuota local alcanzada.",
                        addedCount = added,
                        mergedCount = merged,
                        totalOriginalBytes = totalOrig,
                        totalCompressedBytes = totalComp,
                        ratioPercent = computeRatio(totalOrig, totalComp),
                        isFinished = true,
                        hasError = true,
                        completedTitles = completedTitles.toList()
                    )
                    onProgress(quotaFail)
                    return quotaFail
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val diag = GeminiErrorDiagnostics.format(e)
                connectorsManager.logAudit(
                    service = "KnowledgeHarvester",
                    operation = AuditOperation.KNOWLEDGE,
                    decision = AuditDecision.BLOCKED,
                    reason = "Subtema fallido",
                    detail = "$subtopic: $diag"
                )
            }
        }

        val ratio = computeRatio(totalOrig, totalComp)
        connectorsManager.logAudit(
            service = "KnowledgeHarvester",
            operation = AuditOperation.KNOWLEDGE,
            decision = if (added + merged > 0) AuditDecision.ALLOWED else AuditDecision.BLOCKED,
            reason = "Cosecha: +$added nuevas, $merged fusionadas ($ratio% ahorro)",
            detail = cleanTarget
        )

        val finalSummary = HarvestProgressSummary(
            topic = cleanTarget,
            totalSteps = subtopics.size,
            completedSteps = subtopics.size,
            currentLabel = if (added + merged > 0) {
                "Listo. Tus fichas ya están comprimidas e indexadas para uso 100% offline."
            } else {
                "No se pudieron guardar fichas nuevas (verifica conexión o App Check)."
            },
            addedCount = added,
            mergedCount = merged,
            totalOriginalBytes = totalOrig,
            totalCompressedBytes = totalComp,
            ratioPercent = ratio,
            isFinished = true,
            hasError = added + merged == 0,
            completedTitles = completedTitles.toList()
        )
        onProgress(finalSummary)
        return finalSummary
    }

    private fun computeRatio(orig: Long, comp: Long): Int {
        return if (orig > 0L) (((orig - comp).toDouble() / orig.toDouble()) * 100.0).toInt().coerceIn(0, 95) else 0
    }

    internal fun findSimilarEncyclopediaArticle(
        title: String,
        tags: List<String>,
        existing: List<KnowledgeArticleEntity>
    ): KnowledgeArticleEntity? {
        val normTitle = CompressionUtil.normalizeText(title)
        val titleTokens = CompressionUtil.tokenize(title).toSet()
        return existing.firstOrNull { art ->
            val existingTitleNorm = CompressionUtil.normalizeText(art.title)
            if (existingTitleNorm == normTitle) return@firstOrNull true
            val existingTokens = CompressionUtil.tokenize(art.title).toSet()
            if (titleTokens.isEmpty() || existingTokens.isEmpty()) return@firstOrNull false
            val intersection = titleTokens.intersect(existingTokens).size.toDouble()
            val union = titleTokens.union(existingTokens).size.toDouble()
            val jaccard = if (union > 0.0) intersection / union else 0.0
            jaccard >= DEDUP_JACCARD_THRESHOLD
        }
    }
}
