package com.example.domain.knowledge

import com.example.data.local.KnowledgeArticleEntity
import com.example.data.model.KnowledgeCategory
import com.example.data.model.KnowledgeSourceType
import kotlin.math.min

/**
 * Evolutionary Knowledge Engine (Offline-First).
 * Handles:
 * 1) Safe FTS5/BM25 query sanitization (prevents crashes on quotes, hyphens, accents, ?, etc.)
 * 2) Semantic/lexical duplicate detection by title + keyword Jaccard + summary overlap
 * 3) Evolutionary article fusion (increments version, merges keywords, updates summary & timestamp)
 * 4) Usage tracking helper (accessCount)
 */
object KnowledgeEvolutionEngine {

    const val DUPLICATE_TITLE_JACCARD_THRESHOLD = 0.60
    const val DUPLICATE_COMBINED_THRESHOLD = 0.56
    private const val FILE_SOURCE_PREFIX = "Archivo Local"

    private val FTS_RESERVED_WORDS = setOf("and", "or", "not", "near")

    data class EvolutionCandidateInput(
        val title: String,
        val category: KnowledgeCategory,
        val summary: String,
        val body: String,
        val keywords: List<String>,
        val sourceType: KnowledgeSourceType,
        val sourceLabel: String,
        val sourceUrl: String,
        val confidenceScore: Float = 0.88f
    )

    data class EvolutionOutcome(
        val entity: KnowledgeArticleEntity,
        val merged: Boolean,
        val previousVersion: Int,
        val originalBytes: Int,
        val compressedBytes: Int,
        val ratioPercent: Int
    )

    /**
     * Sanitizes any user query before running FTS5 MATCH or BM25 scoring.
     * Strips quotes, hyphens, wildcards, punctuation, diacritics, and reserved FTS operators.
     */
    fun sanitizeSearchQuery(raw: String): String {
        val normalized = CompressionUtil.normalizeText(raw.take(2_000))
        val safeChars = normalized.replace(Regex("[^a-z0-9\\s]"), " ")
        val tokens = safeChars
            .split(Regex("\\s+"))
            .map { it.trim() }
            .filter { it.length >= 2 && it !in FTS_RESERVED_WORDS }
            .distinct()
            .take(32)
        return tokens.joinToString(" ")
    }

    /**
     * Finds the strongest duplicate/similar encyclopedia article (never modifies user local files!).
     */
    fun findBestDuplicateCandidate(
        title: String,
        keywords: List<String>,
        existing: List<KnowledgeArticleEntity>
    ): KnowledgeArticleEntity? {
        val normTitle = CompressionUtil.normalizeText(title)
        val titleTokens = CompressionUtil.tokenize(title).toSet()
        val incomingKeywords = keywords.take(24)
            .map { CompressionUtil.normalizeText(it.take(80)) }
            .filter { it.length >= 2 }
            .toSet()

        return existing
            .filterNot { it.sourceLabel.startsWith(FILE_SOURCE_PREFIX) || it.sourceType == KnowledgeSourceType.USER_NOTE.name }
            .mapNotNull { candidate ->
                val existingTitleNorm = CompressionUtil.normalizeText(candidate.title)
                if (existingTitleNorm == normTitle && normTitle.isNotBlank()) {
                    return@mapNotNull candidate to 1.0
                }
                val existingTitleTokens = CompressionUtil.tokenize(candidate.title).toSet()
                val titleJaccard = jaccard(titleTokens, existingTitleTokens)
                if (titleJaccard >= DUPLICATE_TITLE_JACCARD_THRESHOLD) {
                    return@mapNotNull candidate to titleJaccard
                }
                val existingKeywords = candidate.tagsCsv.take(2_000)
                    .split(",")
                    .take(32)
                    .map { CompressionUtil.normalizeText(it.take(80)) }
                    .filter { it.length >= 2 }
                    .toSet()
                val keywordJaccard = jaccard(incomingKeywords, existingKeywords)
                val combined = (titleJaccard * 0.65) + (keywordJaccard * 0.35)
                if (combined >= DUPLICATE_COMBINED_THRESHOLD && titleJaccard >= 0.34) {
                    candidate to combined
                } else {
                    null
                }
            }
            .maxByOrNull { it.second }
            ?.first
    }

    /**
     * Builds either a new KnowledgeArticleEntity (version 1) or merges into an existing similar
     * article (version + 1, combined keywords, improved summary, updated timestamp & confidence).
     */
    fun evolve(
        incoming: EvolutionCandidateInput,
        existingArticles: List<KnowledgeArticleEntity>,
        nowMs: Long = System.currentTimeMillis()
    ): EvolutionOutcome {
        val cleanTitle = incoming.title.trim().take(200)
        val cleanSummary = incoming.summary.trim().take(600)
        val cleanBody = incoming.body.trim().take(30_000)
        val cleanKeywords = incoming.keywords
            .map { it.trim().lowercase().replace(",", " ").take(60) }
            .filter { it.isNotBlank() }
            .distinct()
            .take(12)
        val cleanSourceLabel = incoming.sourceLabel.trim().take(120)
            .ifBlank { "Aprendido" }
        val cleanSourceUrl = incoming.sourceUrl.trim().take(2_048)
        val cleanConfidence = incoming.confidenceScore
            .takeIf { it.isFinite() }?.coerceIn(0.1f, 1.0f) ?: 0.5f

        val duplicate = findBestDuplicateCandidate(cleanTitle, cleanKeywords, existingArticles)
        if (duplicate != null) {
            val prevBody = CompressionUtil.decompress(duplicate.compressedPayloadBase64)
            val normPrevBody = CompressionUtil.normalizeText(prevBody)
            val normSummary = CompressionUtil.normalizeText(cleanSummary)
            val normNewBody = CompressionUtil.normalizeText(cleanBody.take(180))

            val mergedBody = when {
                cleanBody.isBlank() -> prevBody
                normPrevBody.contains(normNewBody) && normNewBody.length >= 40 -> prevBody
                normSummary.length >= 30 && normPrevBody.contains(normSummary) && cleanBody.length <= prevBody.length -> prevBody
                else -> "$prevBody\n\nActualización v${duplicate.version.coerceIn(1, 1_000_000) + 1} ($cleanSourceLabel):\n$cleanBody".trim().take(60_000)
            }

            val mergedKeywords = (duplicate.tagsCsv.take(2_000).split(",") + cleanKeywords)
                .map { it.trim().lowercase().replace(",", " ").take(60) }
                .filter { it.isNotBlank() }
                .distinct()
                .take(14)

            val improvedSummary = when {
                cleanSummary.length > duplicate.summary.length && cleanSummary.length <= 260 -> cleanSummary
                duplicate.summary.isBlank() -> cleanSummary
                else -> duplicate.summary
            }

            val bundle = CompressionUtil.compress(mergedBody)
            val prevConfidence = duplicate.confidenceScore
                .takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f
            val updatedConfidence = min(0.99f, maxOf(prevConfidence, cleanConfidence) + 0.02f)

            val updatedEntity = duplicate.copy(
                summary = improvedSummary,
                compressedPayloadBase64 = bundle.base64Data,
                searchTokens = CompressionUtil.buildIndexString(
                    duplicate.title,
                    improvedSummary,
                    mergedBody,
                    mergedKeywords
                ),
                tagsCsv = mergedKeywords.joinToString(","),
                sourceLabel = "$cleanSourceLabel (v${duplicate.version.coerceIn(1, 1_000_000) + 1})",
                sourceType = if (duplicate.isSeed && incoming.sourceType != KnowledgeSourceType.SEED) {
                    // Preserve origin evolution visibly as learned/updated when enriched online
                    incoming.sourceType.name
                } else {
                    duplicate.sourceType
                },
                confidenceScore = updatedConfidence,
                // El contenido nuevo no está revisado aunque la ficha
                // anterior sí lo estuviera.
                reviewed = false,
                version = duplicate.version.coerceIn(1, 1_000_000) + 1,
                updatedAtMs = nowMs,
                originalBytes = bundle.originalBytes,
                compressedBytes = bundle.compressedBytes,
                compressionRatioPercent = bundle.ratioPercent,
                // La fecha de creación original no se reescribe al fusionar.
                createdAtMs = duplicate.createdAtMs.takeIf { it > 0L } ?: nowMs
            )

            return EvolutionOutcome(
                entity = updatedEntity,
                merged = true,
                previousVersion = duplicate.version,
                originalBytes = bundle.originalBytes,
                compressedBytes = bundle.compressedBytes,
                ratioPercent = bundle.ratioPercent
            )
        }

        val bundle = CompressionUtil.compress(cleanBody)
        val newEntity = KnowledgeArticleEntity(
            title = cleanTitle,
            category = incoming.category.name,
            summary = cleanSummary,
            compressedPayloadBase64 = bundle.base64Data,
            searchTokens = CompressionUtil.buildIndexString(cleanTitle, cleanSummary, cleanBody, cleanKeywords),
            tagsCsv = cleanKeywords.joinToString(","),
            sourceLabel = cleanSourceLabel,
            sourceUrl = cleanSourceUrl,
            originalBytes = bundle.originalBytes,
            compressedBytes = bundle.compressedBytes,
            compressionRatioPercent = bundle.ratioPercent,
            createdAtMs = nowMs,
            isSeed = incoming.sourceType == KnowledgeSourceType.SEED,
            sourceType = incoming.sourceType.name,
            confidenceScore = cleanConfidence,
            accessCount = 0,
            version = 1,
            updatedAtMs = nowMs
        )

        return EvolutionOutcome(
            entity = newEntity,
            merged = false,
            previousVersion = 0,
            originalBytes = bundle.originalBytes,
            compressedBytes = bundle.compressedBytes,
            ratioPercent = bundle.ratioPercent
        )
    }

    fun recordAccess(entity: KnowledgeArticleEntity): KnowledgeArticleEntity {
        return entity.copy(accessCount = (entity.accessCount.coerceAtLeast(0) + 1).coerceAtMost(1_000_000_000))
    }

    private fun jaccard(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val intersection = a.intersect(b).size.toDouble()
        val union = a.union(b).size.toDouble()
        return if (union > 0.0) intersection / union else 0.0
    }
}
