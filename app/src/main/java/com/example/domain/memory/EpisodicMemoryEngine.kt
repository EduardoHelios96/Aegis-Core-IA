package com.example.domain.memory

import com.example.data.model.EpisodicCategory
import com.example.data.model.EpisodicMemoryUi
import com.example.domain.knowledge.CompressionUtil

enum class EpisodicCommandKind {
    REMEMBER,
    RECALL,
    FORGET
}

data class EpisodicCommandRequest(
    val kind: EpisodicCommandKind,
    val factText: String = "",
    val queryOrId: String = "",
    val category: EpisodicCategory = EpisodicCategory.PREFERENCIA
)

/**
 * Two-Tier Episodic Memory engine (100% offline).
 * Understands natural Spanish remember/recall/forget commands and injects compact
 * relevant user context into both Offline and Online (Gemini) prompts.
 */
object EpisodicMemoryEngine {

    private val recallRegex = Regex(
        "^(?:que\\s+recuerdas(?:\\s+de\\s+mi)?|que\\s+sabes\\s+de\\s+mi|mis\\s+recuerdos|muestra(?:me)?\\s+(?:mis\\s+)?recuerdos|lista(?:r)?\\s+(?:mis\\s+)?recuerdos|ver\\s+memoria\\s+episodica|memoria\\s+episodica)$"
    )

    private val rememberRegex = Regex(
        "(?i)^(?:oye\\s+aegis\\s*[,:]?\\s*)?(?:recuerda(?:me)?|memoriza|guarda\\s+en\\s+tu\\s+memoria\\s+episodica|no\\s+olvides)\\s+(?:que\\s+)?(.+)$"
    )

    private val forgetRegex = Regex(
        "(?i)^(?:oye\\s+aegis\\s*[,:]?\\s*)?(?:olvida(?:te\\s+de)?|borra\\s+(?:el\\s+|mi\\s+)?recuerdo|elimina\\s+(?:el\\s+|mi\\s+)?recuerdo)\\s+(?:que\\s+|el\\s+|sobre\\s+|de\\s+)?(.+)$"
    )

    private val forgetNumberRegex = Regex("^(?:el\\s+|#)?(\\d+)$")

    fun detectCommand(rawInput: String, normalizedInput: String): EpisodicCommandRequest? {
        val trimmed = rawInput.trim().trimEnd('?', '!', '.', ' ')
        val normClean = normalizedInput
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        if (recallRegex.containsMatchIn(normClean)) {
            return EpisodicCommandRequest(kind = EpisodicCommandKind.RECALL)
        }

        rememberRegex.find(trimmed)?.let { m ->
            val fact = m.groupValues[1].trim().trimEnd('.', ' ')
            if (fact.length >= 3) {
                return EpisodicCommandRequest(
                    kind = EpisodicCommandKind.REMEMBER,
                    factText = fact,
                    category = classifyCategory(fact)
                )
            }
        }

        forgetRegex.find(trimmed)?.let { m ->
            val target = m.groupValues[1].trim().trimEnd('.', ' ')
            if (target.isNotBlank()) {
                return EpisodicCommandRequest(
                    kind = EpisodicCommandKind.FORGET,
                    queryOrId = target
                )
            }
        }

        return null
    }

    fun classifyCategory(factText: String): EpisodicCategory {
        val norm = CompressionUtil.normalizeText(factText)
        return when {
            Regex("\\b(prefiero|me gusta|no me gusta|respuesta[s]?\\s+cortas?|conciso|breve|tono|idioma|formato|siempre|nunca\\s+uses)\\b")
                .containsMatchIn(norm) -> EpisodicCategory.PREFERENCIA
            Regex("\\b(me llamo|soy\\s+|mi nombre|vivo en|trabajo en|estudio|tengo\\s+\\d+\\s+anos|mi ciudad|mi edad)\\b")
                .containsMatchIn(norm) -> EpisodicCategory.PERFIL
            Regex("\\b(proyecto|app|meta|objetivo|estoy construyendo|estoy haciendo|empresa|cliente|equipo|entrega)\\b")
                .containsMatchIn(norm) -> EpisodicCategory.PROYECTO
            else -> EpisodicCategory.CONTEXTO
        }
    }

    fun deriveKeyLabel(factText: String): String {
        val norm = CompressionUtil.normalizeText(factText)
        return when {
            norm.contains("respuesta") && (norm.contains("corta") || norm.contains("breve")) -> "Estilo de respuesta"
            norm.contains("me llamo") || norm.contains("mi nombre") -> "Nombre"
            norm.contains("vivo en") || norm.contains("mi ciudad") -> "Ubicación"
            norm.contains("trabajo") || norm.contains("estudio") -> "Actividad"
            norm.contains("proyecto") || norm.contains("app") -> "Proyecto"
            else -> factText
                .split(Regex("\\s+"))
                .take(3)
                .joinToString(" ")
                .replaceFirstChar { it.uppercase() }
                .take(28)
                .ifBlank { "Recuerdo" }
        }
    }

    fun findBestMatchToForget(
        memories: List<EpisodicMemoryUi>,
        queryOrId: String
    ): EpisodicMemoryUi? {
        if (memories.isEmpty()) return null
        val cleaned = queryOrId.trim()
        forgetNumberRegex.find(cleaned)?.let { m ->
            val indexOneBased = m.groupValues[1].toIntOrNull() ?: return@let
            if (indexOneBased in 1..memories.size) {
                return memories[indexOneBased - 1]
            }
            memories.firstOrNull { it.id == indexOneBased.toLong() }?.let { return it }
        }

        val queryTokens = CompressionUtil.tokenize(cleaned).distinct()
        val normQuery = CompressionUtil.normalizeText(cleaned)
        if (normQuery == "todo" || normQuery == "todos") return null

        return memories.map { mem ->
            val hay = CompressionUtil.normalizeText("${mem.keyLabel} ${mem.factText} ${mem.category.displayName}")
            val exactBonus = if (hay.contains(normQuery) && normQuery.length >= 3) 10.0 else 0.0
            val overlap = queryTokens.count { hay.contains(it) }.toDouble()
            mem to (exactBonus + overlap)
        }.filter { it.second >= 1.0 }
            .maxByOrNull { it.second }
            ?.first
    }

    fun formatRelevantContext(
        memories: List<EpisodicMemoryUi>,
        prompt: String,
        maxItems: Int = 6
    ): String {
        if (memories.isEmpty()) return ""
        val qTokens = CompressionUtil.tokenize(prompt).toSet()
        val ranked = memories.sortedByDescending { mem ->
            val prefBoost = if (mem.category == EpisodicCategory.PREFERENCIA) 3.0 else 0.0
            val profileBoost = if (mem.category == EpisodicCategory.PERFIL) 2.0 else 0.0
            val mTokens = CompressionUtil.tokenize("${mem.keyLabel} ${mem.factText}")
            val overlap = mTokens.count { it in qTokens } * 2.5
            prefBoost + profileBoost + overlap
        }.take(maxItems)

        return ranked.joinToString("\n") { "- [${it.category.displayName}] ${it.factText}" }
    }

    fun prefersShortAnswers(memories: List<EpisodicMemoryUi>): Boolean {
        return memories.any { mem ->
            val norm = CompressionUtil.normalizeText(mem.factText)
            Regex("\\b(respuestas?\\s+(cortas?|breves?|concisas?|directas?)|se\\s+breve|mas\\s+corto|al\\s+grano)\\b")
                .containsMatchIn(norm)
        }
    }
}
