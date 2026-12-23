package com.example.domain.memory

import com.example.data.local.KnowledgeArticleEntity
import com.example.data.local.KnowledgeDao
import com.example.data.model.KnowledgeCategory
import com.example.data.model.KnowledgeSourceType
import com.example.domain.knowledge.CompressionUtil
import java.security.MessageDigest

data class SynthesizedKnowledgeChip(
    val title: String,
    val category: KnowledgeCategory,
    val summary: String,
    val body: String,
    val tags: List<String>,
    val sourceUrl: String
)

/**
 * Background Summarization Engine.
 * Compresses evicted conversation turns into concise, structured Knowledge Chips
 * stored in local Room FTS5 storage (Deflater-compressed) for long-term semantic recall.
 */
object ConversationSummarizer {

    private const val MIN_TURNS_TO_CHIP = 2
    private const val MIN_TOTAL_CHARS = 90

    fun summarizeEvictedTurns(evictedTurns: List<ConversationTurn>): SynthesizedKnowledgeChip? {
        val meaningful = evictedTurns.filter { turn ->
            turn.content.trim().length >= 16 && !isPureNoise(turn.content)
        }
        if (meaningful.size < MIN_TURNS_TO_CHIP) return null
        val totalChars = meaningful.sumOf { it.content.length }
        if (totalChars < MIN_TOTAL_CHARS) return null

        // Extract top salient concepts using normalized term frequency
        val freq = mutableMapOf<String, Int>()
        meaningful.forEach { turn ->
            CompressionUtil.tokenize(turn.content).forEach { tok ->
                if (tok.length >= 3) freq[tok] = (freq[tok] ?: 0) + 1
            }
        }
        val topTerms = freq.entries
            .sortedByDescending { it.value }
            .take(5)
            .map { it.key }
        if (topTerms.isEmpty()) return null

        val primaryConcepts = topTerms.take(3).joinToString(" · ") { it.replaceFirstChar { c -> c.uppercase() } }
        val title = "Chip Conversación: $primaryConcepts".take(88)
        val category = inferCategory(topTerms)

        val userHighlights = meaningful
            .filter { it.role.equals("Usuario", ignoreCase = true) }
            .take(3)
            .map { "- Objetivo/Consulta: ${it.content.replace('\n', ' ').trim().take(160)}" }
        val assistantHighlights = meaningful
            .filter { !it.role.equals("Usuario", ignoreCase = true) }
            .take(3)
            .map { "- Síntesis: ${it.content.replace('\n', ' ').trim().take(190)}" }

        val bullets = (userHighlights + assistantHighlights).take(5)
        if (bullets.isEmpty()) return null

        val summary = "Memoria comprimida (${meaningful.size} turnos): ${topTerms.joinToString(", ")}."
            .take(210)
        val body = buildString {
            appendLine("Chip semántico generado automáticamente desde turnos evicted del buffer LRU.")
            appendLine("Conceptos clave: ${topTerms.joinToString(", ")}")
            appendLine()
            bullets.forEach { appendLine(it) }
        }.trim()

        val hash = sha256Short(meaningful.joinToString("|") { "${it.id}:${it.content.take(40)}" })
        val tags = (topTerms + listOf("chat-chip", "memoria-largo-plazo")).distinct().take(7)

        return SynthesizedKnowledgeChip(
            title = title,
            category = category,
            summary = summary,
            body = body,
            tags = tags,
            sourceUrl = "local://chat_chip/$hash"
        )
    }

    suspend fun persistChipIfNew(
        knowledgeDao: KnowledgeDao,
        chip: SynthesizedKnowledgeChip
    ): Boolean {
        val existing = knowledgeDao.getAllArticlesOnce()
        val normTitle = CompressionUtil.normalizeText(chip.title)
        val duplicate = existing.any { art ->
            art.sourceUrl == chip.sourceUrl ||
                CompressionUtil.normalizeText(art.title) == normTitle
        }
        if (duplicate) return false

        val compressed = CompressionUtil.compress(chip.body)
        val indexTokens = CompressionUtil.buildIndexString(
            title = chip.title,
            summary = chip.summary,
            body = chip.body,
            tags = chip.tags
        )
        val now = System.currentTimeMillis()
        knowledgeDao.insert(
            KnowledgeArticleEntity(
                title = chip.title,
                category = chip.category.name,
                summary = chip.summary,
                compressedPayloadBase64 = compressed.base64Data,
                searchTokens = indexTokens,
                tagsCsv = chip.tags.joinToString(","),
                sourceLabel = "Chip Memoria Chat",
                sourceUrl = chip.sourceUrl,
                originalBytes = compressed.originalBytes,
                compressedBytes = compressed.compressedBytes,
                compressionRatioPercent = compressed.ratioPercent,
                createdAtMs = now,
                isSeed = false,
                sourceType = KnowledgeSourceType.CONVERSATION.name,
                confidenceScore = 0.80f,
                accessCount = 0,
                version = 1,
                updatedAtMs = now
            )
        )
        return true
    }

    private fun inferCategory(topTerms: List<String>): KnowledgeCategory {
        val joined = topTerms.joinToString(" ")
        return when {
            Regex("kotlin|room|android|compose|fts5|onnx|rag|api|json|codigo|gradle").containsMatchIn(joined) ->
                KnowledgeCategory.TECNOLOGIA
            Regex("salud|agua|dosis|energia|sueño|sueno|ejercicio|nutricion").containsMatchIn(joined) ->
                KnowledgeCategory.SALUD
            Regex("historia|roma|guerra|siglo|imperio|fecha").containsMatchIn(joined) ->
                KnowledgeCategory.HISTORIA
            else -> KnowledgeCategory.TECNOLOGIA
        }
    }

    private fun isPureNoise(text: String): Boolean {
        val norm = CompressionUtil.normalizeText(text).trim()
        return norm in setOf("hola", "ok", "okey", "gracias", "listo", "vale", "perfecto", "si", "no", "adios", "chao")
    }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(16)
    }
}
