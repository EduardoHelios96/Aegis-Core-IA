package com.example.domain.memory

import com.example.domain.knowledge.CompressionUtil

data class ConversationTurn(
    val id: Long,
    val role: String,
    val content: String,
    val timestampMs: Long,
    val isPinnedCore: Boolean = false
) {
    val estimatedTokens: Int
        get() = ((content.length + role.length + 4) + 3) / 4
}

data class PrunedContextResult(
    val retainedTurns: List<ConversationTurn>,
    val evictedTurns: List<ConversationTurn>,
    val formattedHistory: String,
    val estimatedTokens: Int,
    val maxTokenBudget: Int
)

/**
 * Dynamic LRU (Least Recently Used) Sliding Window for conversation context pruning.
 *
 * - Maintains an access-ordered LRU window bounded by `maxTokenBudget`.
 * - Permanently pins core user intent (first substantive user message) and persona/constraint
 *   directives ("prefiero", "siempre", "recuerda", "mi proyecto", etc.).
 * - Refreshes LRU recency for turns that share concepts with the active query so
 *   relevant earlier context stays warm while stale noise turns are evicted first.
 * - Hands evicted turns to [ConversationSummarizer] for long-term FTS5 knowledge chip storage.
 */
class ConversationContextPruner(
    private val defaultMaxTokenBudget: Int = 420
) {
    private val lruAccessOrder = LinkedHashMap<Long, Long>(64, 0.75f, true)
    private var accessClock: Long = 0L

    @Synchronized
    fun touch(turnId: Long) {
        accessClock++
        lruAccessOrder[turnId] = accessClock
    }

    @Synchronized
    fun prune(
        chronologicalTurns: List<ConversationTurn>,
        activeQuery: String,
        personaHint: String = "",
        maxTokenBudget: Int = defaultMaxTokenBudget
    ): PrunedContextResult {
        if (chronologicalTurns.isEmpty()) {
            val formatted = if (personaHint.isNotBlank()) {
                "Persona activa: " + personaHint.replace(Regex("\\s+"), " ").trim().take(240)
            } else {
                ""
            }
            return PrunedContextResult(
                retainedTurns = emptyList(),
                evictedTurns = emptyList(),
                formattedHistory = formatted,
                estimatedTokens = (formatted.length + 3) / 4,
                maxTokenBudget = maxTokenBudget
            )
        }

        val safeBudget = maxTokenBudget.coerceIn(80, 8_000)
        // La pista de persona se acota antes de presupuestar y va en una
        // sola línea: con saltos podría fingir turnos del historial.
        val cleanPersonaHint = personaHint.replace(Regex("\\s+"), " ").trim().take(240)
        val personaTokens = if (cleanPersonaHint.isNotBlank()) (cleanPersonaHint.length + 20) / 4 else 0
        val availableTurnBudget = (safeBudget - personaTokens).coerceAtLeast(48)

        val queryTokens = CompressionUtil.tokenize(activeQuery).toSet()
        val firstSubstantiveUserIdx = chronologicalTurns.indexOfFirst {
            it.role.equals("Usuario", ignoreCase = true) && it.content.trim().length >= 12
        }

        // Annotate core intent & persona constraints
        val annotated = chronologicalTurns.mapIndexed { idx, turn ->
            val core = turn.isPinnedCore ||
                idx == firstSubstantiveUserIdx ||
                isPersonaOrIntentAnchor(turn.role, turn.content)
            turn.copy(isPinnedCore = core)
        }

        // El mapa LRU no crece sin límite entre conversaciones: solo se
        // conservan los ids del historial actual.
        val currentIds = annotated.map { it.id }.toSet()
        lruAccessOrder.keys.retainAll(currentIds)

        // Seed LRU clock in chronological order, then touch turns relevant to activeQuery
        for (turn in annotated) {
            if (!lruAccessOrder.containsKey(turn.id)) {
                accessClock++
                lruAccessOrder[turn.id] = accessClock
            }
        }
        if (queryTokens.isNotEmpty()) {
            for (turn in annotated) {
                val turnTokens = CompressionUtil.tokenize(turn.content)
                if (turnTokens.any { it in queryTokens }) {
                    touch(turn.id)
                }
            }
        }
        // Always refresh the latest 2 turns so immediate follow-ups remain hot
        annotated.takeLast(2).forEach { touch(it.id) }

        val activeIds = annotated.map { it.id }.toMutableSet()
        var usedTokens = annotated.sumOf { it.estimatedTokens }

        // Evict least-recently-used non-pinned turns until within token budget
        if (usedTokens > availableTurnBudget) {
            val evictCandidates = annotated
                .filter { !it.isPinnedCore }
                .sortedBy { lruAccessOrder[it.id] ?: 0L }

            for (candidate in evictCandidates) {
                if (usedTokens <= availableTurnBudget) break
                activeIds.remove(candidate.id)
                usedTokens -= candidate.estimatedTokens
                lruAccessOrder.remove(candidate.id)
            }
        }

        // If pinned turns alone exceed budget, keep newest pinned + core intent
        if (usedTokens > availableTurnBudget) {
            val pinnedOnly = annotated.filter { it.id in activeIds }
            val mustKeepFirst = pinnedOnly.firstOrNull()?.id
            for (candidate in pinnedOnly.drop(1).dropLast(1)) {
                if (usedTokens <= availableTurnBudget) break
                if (candidate.id != mustKeepFirst) {
                    activeIds.remove(candidate.id)
                    usedTokens -= candidate.estimatedTokens
                }
            }
        }

        val retained = annotated.filter { it.id in activeIds }
        val evicted = annotated.filter { it.id !in activeIds }

        val formatted = buildString {
            if (cleanPersonaHint.isNotBlank()) {
                appendLine("Persona activa: $cleanPersonaHint")
            }
            retained.forEach { turn ->
                val pinTag = if (turn.isPinnedCore) " [CORE]" else ""
                val cleanRole = turn.role.replace(Regex("\\s+"), " ").trim().take(24)
                    .ifBlank { "Turno" }
                appendLine("$cleanRole$pinTag: ${turn.content.replace(Regex("\\s+"), " ").trim().take(320)}")
            }
        }.trim().let { text ->
            // Presupuesto duro también en el texto final: un turno fijado
            // gigante no debe pasarse del límite de tokens prometido.
            val maxChars = safeBudget * 4
            if (text.length > maxChars) text.take(maxChars).trimEnd() else text
        }

        return PrunedContextResult(
            retainedTurns = retained,
            evictedTurns = evicted,
            formattedHistory = formatted,
            estimatedTokens = (formatted.length + 3) / 4,
            maxTokenBudget = safeBudget
        )
    }

    @Synchronized
    fun clear() {
        lruAccessOrder.clear()
        accessClock = 0L
    }

    companion object {
        private val personaAnchorRegex = Regex(
            "(?i)\\b(prefiero|siempre|nunca|recuerda|mi\\s+objetivo|mi\\s+proyecto|mi\\s+nombre|me\\s+llamo|responde\\s+en|estilo\\s+conciso|arquitectura|restricci[oó]n)\\b"
        )

        fun isPersonaOrIntentAnchor(role: String, content: String): Boolean {
            if (!role.equals("Usuario", ignoreCase = true)) return false
            return personaAnchorRegex.containsMatchIn(content)
        }
    }
}
