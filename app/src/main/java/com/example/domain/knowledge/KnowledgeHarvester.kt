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
        // Saneado central: ningún llamador puede guardar fichas vacías,
        // gigantes, con confianza NaN (NULL en SQLite) o etiquetas con
        // comas que rompan el CSV.
        val cleanSynth = synthesized.copy(
            title = synthesized.title.trim().take(200),
            summary = synthesized.summary.trim().take(600),
            body = synthesized.body.trim().take(30_000),
            tags = synthesized.tags
                .map { it.trim().lowercase().replace(",", " ").take(60) }
                .filter { it.isNotBlank() }.distinct().take(12)
        )
        if (cleanSynth.title.isBlank() || cleanSynth.body.isBlank()) {
            return Result.failure(
                IllegalArgumentException("La ficha aprendida llegó vacía y no se guardó.")
            )
        }
        val cleanConfidence = confidenceScore
            .takeIf { it.isFinite() }?.coerceIn(0.1f, 1.0f) ?: 0.5f
        val cleanSourceLabel = sourceLabel.trim().take(120).ifBlank { "Aprendido online" }
        val cleanSourceUrl = sourceUrl.trim().take(2_048)
        val preBundle = CompressionUtil.compress(cleanSynth.body)
        val freeBytes = deviceFreeBytesProvider()
        if (freeBytes < MIN_OS_FREE_SAFETY_BYTES + preBundle.compressedBytes) {
            return Result.failure(
                IllegalStateException("Espacio físico insuficiente en el dispositivo (${CompressionUtil.formatBytes(freeBytes)} libres). Libera almacenamiento del teléfono.")
            )
        }

        val allExisting = knowledgeDao.getAllArticlesOnce()
        if (asUnverifiedDraft) {
            val duplicate = KnowledgeEvolutionEngine.findBestDuplicateCandidate(
                title = cleanSynth.title,
                keywords = cleanSynth.tags,
                existing = allExisting
            )
            val protectedExisting = duplicate != null && (
                duplicate.isSeed || duplicate.reviewed ||
                    duplicate.confidenceScore >= 0.72f ||
                    duplicate.sourceType == KnowledgeSourceType.USER_NOTE.name
                )
            if (protectedExisting) {
                val draftTitle = "${cleanSynth.title.take(100)} (borrador sin verificar)"
                val alreadyDraft = allExisting.firstOrNull {
                    CompressionUtil.normalizeText(it.title) == CompressionUtil.normalizeText(draftTitle)
                }
                val bundle = CompressionUtil.compress(cleanSynth.body)
                val now = System.currentTimeMillis()
                val tags = (cleanSynth.tags + listOf("borrador-sin-verificar", "no-verificado"))
                    .map { it.trim().lowercase() }.filter { it.isNotBlank() }.distinct().take(12)
                val entity = KnowledgeArticleEntity(
                    id = alreadyDraft?.id ?: 0L,
                    title = draftTitle,
                    category = cleanSynth.category.name,
                    summary = cleanSynth.summary,
                    compressedPayloadBase64 = bundle.base64Data,
                    searchTokens = CompressionUtil.buildIndexString(
                        draftTitle, cleanSynth.summary, cleanSynth.body, tags
                    ),
                    tagsCsv = tags.joinToString(","),
                    sourceLabel = cleanSourceLabel,
                    sourceUrl = cleanSourceUrl,
                    originalBytes = bundle.originalBytes,
                    compressedBytes = bundle.compressedBytes,
                    compressionRatioPercent = bundle.ratioPercent,
                    createdAtMs = alreadyDraft?.createdAtMs ?: now,
                    isSeed = false,
                    sourceType = sourceType.name,
                    confidenceScore = cleanConfidence.coerceIn(0.1f, 0.55f),
                    accessCount = alreadyDraft?.accessCount ?: 0,
                    version = (alreadyDraft?.version ?: 0) + 1,
                    updatedAtMs = now,
                    reviewed = false
                )
                if (alreadyDraft != null && alreadyDraft.reviewed) {
                    // Eduardo ya revisó ese borrador: no se sobrescribe.
                    return Result.success(
                        UpsertResult(
                            title = draftTitle,
                            merged = true,
                            originalBytes = alreadyDraft.originalBytes,
                            compressedBytes = alreadyDraft.compressedBytes,
                            ratioPercent = alreadyDraft.compressionRatioPercent
                        )
                    )
                }
                if (alreadyDraft != null) knowledgeDao.update(entity) else knowledgeDao.insert(entity)
                val result = UpsertResult(
                    title = draftTitle,
                    merged = alreadyDraft != null,
                    originalBytes = bundle.originalBytes,
                    compressedBytes = bundle.compressedBytes,
                    ratioPercent = bundle.ratioPercent
                )
                try {
                    onKnowledgeUpserted?.invoke(result)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    // El aviso posterior no invalida la ficha guardada.
                }
                return Result.success(result)
            }
        }
        val outcome = KnowledgeEvolutionEngine.evolve(
            incoming = KnowledgeEvolutionEngine.EvolutionCandidateInput(
                title = cleanSynth.title,
                category = cleanSynth.category,
                summary = cleanSynth.summary,
                body = cleanSynth.body,
                keywords = cleanSynth.tags,
                sourceType = sourceType,
                sourceLabel = cleanSourceLabel,
                sourceUrl = cleanSourceUrl,
                confidenceScore = cleanConfidence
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
        try {
            onKnowledgeUpserted?.invoke(upsertResult)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // El aviso posterior no invalida la ficha guardada.
        }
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
        val safeMaxSubtopics = maxSubtopics.coerceIn(1, 5)
        if (topicOrUrl.length > 4_096) {
            val errSummary = HarvestProgressSummary(
                topic = topicOrUrl.take(120),
                totalSteps = 1,
                completedSteps = 1,
                currentLabel = "Tema o enlace demasiado largo; acórtalo y vuelve a intentarlo.",
                isFinished = true,
                hasError = true
            )
            onProgress(errSummary)
            return errSummary
        }
        val preSafety = safetyEngine.evaluateExternalSource(topicOrUrl, strictShield)
        if (!preSafety.isAllowed) {
            connectorsManager.logAudit(
                service = "Aprendizaje online",
                operation = AuditOperation.KNOWLEDGE,
                decision = AuditDecision.BLOCKED,
                reason = "Tema/URL rechazado por seguridad",
                detail = preSafety.reason
            )
            val errSummary = HarvestProgressSummary(
                topic = topicOrUrl,
                totalSteps = 1,
                completedSteps = 1,
                currentLabel = "Bloqueado por seguridad: ${preSafety.reason}",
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
                totalSteps = safeMaxSubtopics,
                completedSteps = 0,
                currentLabel = "Planificando subtemas esenciales con Gemini..."
            )
        )

        val (resolvedCategory, plannedSubtopics) = try {
            if (cleanTarget.startsWith("http://", true) || cleanTarget.startsWith("https://", true)) {
                (preferredCategory ?: KnowledgeCategory.TECNOLOGIA) to listOf(cleanTarget)
            } else {
                val (cat, planned) = geminiEngine.planHarvestSubtopics(cleanTarget, safeMaxSubtopics)
                (preferredCategory ?: cat) to planned
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            (preferredCategory ?: KnowledgeCategory.TECNOLOGIA) to listOf(cleanTarget)
        }

        // La planificación externa no puede inflar el ciclo: tope duro de
        // subtemas, sin duplicados y con longitud acotada (red/batería).
        val subtopics = plannedSubtopics
            .map { it.trim().take(160) }
            .filter { it.isNotBlank() }
            .distinctBy { CompressionUtil.normalizeText(it) }
            .take(safeMaxSubtopics)
            .ifEmpty { listOf(cleanTarget.take(160)) }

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
                val rawSynthesized = geminiEngine.synthesizeKnowledgeEntry(
                    sourceOrTopic = "$cleanTarget — $subtopic",
                    preferredCategory = resolvedCategory
                )
                // Se guarda el texto SANEADO campo a campo, no el original:
                // antes se evaluaba la seguridad y se descartaba el resultado.
                val titleSafety = safetyEngine.evaluateInput(
                    rawText = rawSynthesized.title,
                    strictShield = strictShield,
                    redactPii = true
                )
                val summarySafety = safetyEngine.evaluateInput(
                    rawText = rawSynthesized.summary,
                    strictShield = strictShield,
                    redactPii = true
                )
                val bodySafety = safetyEngine.evaluateInput(
                    rawText = rawSynthesized.body,
                    strictShield = strictShield,
                    redactPii = true
                )
                if (!titleSafety.isAllowed || !summarySafety.isAllowed || !bodySafety.isAllowed) {
                    connectorsManager.logAudit(
                        service = "Aprendizaje online",
                        operation = AuditOperation.SECURITY,
                        decision = AuditDecision.BLOCKED,
                        reason = "Subtema descartado post-análisis",
                        detail = "Contenido bloqueado por seguridad"
                    )
                    continue
                }
                val synthesized = rawSynthesized.copy(
                    title = titleSafety.sanitizedText.trim(),
                    summary = summarySafety.sanitizedText.trim(),
                    body = bodySafety.sanitizedText.trim()
                )
                val isSourceUrl = cleanTarget.startsWith("http://", true) ||
                    cleanTarget.startsWith("https://", true)
                val upsert = upsertDeduplicated(
                    synthesized = synthesized,
                    sourceLabel = "Aprendido online · ${synthesized.engineUsed}",
                    sourceUrl = if (isSourceUrl) cleanTarget else "harvest://aprendizaje-online",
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
                    service = "Aprendizaje online",
                    operation = AuditOperation.KNOWLEDGE,
                    decision = AuditDecision.BLOCKED,
                    reason = "Subtema fallido",
                    detail = diag
                )
            }
        }

        val ratio = computeRatio(totalOrig, totalComp)
        connectorsManager.logAudit(
            service = "Aprendizaje online",
            operation = AuditOperation.KNOWLEDGE,
            decision = if (added + merged > 0) AuditDecision.ALLOWED else AuditDecision.BLOCKED,
            reason = "Aprendizaje: +$added nuevas, $merged fusionadas ($ratio% ahorro)",
            detail = "Tema omitido por privacidad"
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
