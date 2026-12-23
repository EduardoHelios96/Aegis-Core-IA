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
        val normalized = CompressionUtil.normalizeText(raw)
        val safeChars = normalized.replace(Regex("[^a-z0-9\\s]"), " ")
        val tokens = safeChars
            .split(Regex("\\s+"))
            .map { it.trim() }
            .filter { it.length >= 2 && it !in FTS_RESERVED_WORDS }
            .distinct()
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
        val incomingKeywords = keywords
            .map { CompressionUtil.normalizeText(it) }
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
                val existingKeywords = candidate.tagsCsv
                    .split(",")
                    .map { CompressionUtil.normalizeText(it) }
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
        val cleanTitle = incoming.title.trim()
        val cleanSummary = incoming.summary.trim()
        val cleanBody = incoming.body.trim()
        val cleanKeywords = incoming.keywords
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(12)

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
                else -> "$prevBody\n\nActualización v${duplicate.version + 1} (${incoming.sourceLabel}):\n$cleanBody".trim()
            }

            val mergedKeywords = (duplicate.tagsCsv.split(",") + cleanKeywords)
                .map { it.trim().lowercase() }
                .filter { it.isNotBlank() }
                .distinct()
                .take(14)

            val improvedSummary = when {
                cleanSummary.length > duplicate.summary.length && cleanSummary.length <= 260 -> cleanSummary
                duplicate.summary.isBlank() -> cleanSummary
                else -> duplicate.summary
            }

            val bundle = CompressionUtil.compress(mergedBody)
            val updatedConfidence = min(0.99f, maxOf(duplicate.confidenceScore, incoming.confidenceScore) + 0.02f)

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
                sourceLabel = "${incoming.sourceLabel} (v${duplicate.version + 1})",
                sourceType = if (duplicate.isSeed && incoming.sourceType != KnowledgeSourceType.SEED) {
                    // Preserve origin evolution visibly as learned/updated when enriched online
                    incoming.sourceType.name
                } else {
                    duplicate.sourceType
                },
                confidenceScore = updatedConfidence,
                version = duplicate.version + 1,
                updatedAtMs = nowMs,
                originalBytes = bundle.originalBytes,
                compressedBytes = bundle.compressedBytes,
                compressionRatioPercent = bundle.ratioPercent,
                createdAtMs = nowMs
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
            sourceLabel = incoming.sourceLabel,
            sourceUrl = incoming.sourceUrl,
            originalBytes = bundle.originalBytes,
            compressedBytes = bundle.compressedBytes,
            compressionRatioPercent = bundle.ratioPercent,
            createdAtMs = nowMs,
            isSeed = incoming.sourceType == KnowledgeSourceType.SEED,
            sourceType = incoming.sourceType.name,
            confidenceScore = incoming.confidenceScore.coerceIn(0.1f, 1.0f),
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
        return entity.copy(accessCount = entity.accessCount + 1)
    }

    private fun jaccard(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val intersection = a.intersect(b).size.toDouble()
        val union = a.union(b).size.toDouble()
        return if (union > 0.0) intersection / union else 0.0
    }
}
