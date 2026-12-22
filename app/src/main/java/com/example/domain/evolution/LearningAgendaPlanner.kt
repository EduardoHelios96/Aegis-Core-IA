package com.example.domain.evolution

import com.example.data.local.ChatMessageEntity
import com.example.data.local.KnowledgeArticleEntity
import com.example.data.model.MessageSender
import com.example.data.model.UserTwinProfileUi
import com.example.domain.knowledge.CompressionUtil
import com.example.domain.web.PublicKnowledgeClient

enum class LearningSourceHint(val label: String) {
    GITHUB("GitHub"),
    ARXIV("arXiv"),
    WIKIPEDIA("Wikipedia"),
    DUCKDUCKGO("DuckDuckGo"),
    AUTO("Auto")
}

data class LearningGoal(
    val topic: String,
    val reason: String,
    val sourceHint: LearningSourceHint,
    val priority: Int
)

/**
 * Pure local agenda planner (zero network calls).
 * Analyzes Room v7 knowledge gaps, recent unmatched user queries, User Twin profile,
 * and user-defined priority topics / GitHub repositories to select at most 2-3 high-value
 * goals per autonomous evolution cycle.
 */
object LearningAgendaPlanner {

    const val DEFAULT_MAX_GOALS = 3
    private const val LOW_CONFIDENCE_THRESHOLD = 0.72f

    private val scientificHintRegex = Regex(
        "\\b(arxiv|paper|algoritmo|cuantic|quantum|neural|neurona|transformer|llm|rag|ciencia|fisica|quimi|biolog|teorema|matemat|entrenamiento|modelo)\\b",
        RegexOption.IGNORE_CASE
    )
    private val noMatchMarkers = listOf(
        "no encontré una coincidencia",
        "no encontre una coincidencia",
        "sin coincidencias",
        "no pude obtener contenido",
        "no encontré un resumen"
    )
    private val metaCommandPrefix = Regex(
        "^(aprende|evoluciona|mejorate|mejórate|busca lo que necesites|hola|gracias|adios|activa|desactiva|pon|mis notas|glosario|ayuda|que puedes hacer)\\b",
        RegexOption.IGNORE_CASE
    )

    fun planGoals(
        articles: List<KnowledgeArticleEntity>,
        recentMessagesNewestFirst: List<ChatMessageEntity>,
        userTwin: UserTwinProfileUi,
        focusTopics: List<String>,
        maxGoals: Int = DEFAULT_MAX_GOALS
    ): List<LearningGoal> {
        val safeCap = maxGoals.coerceIn(1, 3)
        val candidates = mutableListOf<LearningGoal>()
        val seenKeys = mutableSetOf<String>()

        fun tryAdd(topic: String, reason: String, hint: LearningSourceHint, priority: Int) {
            val clean = topic.trim().replace(Regex("\\s+"), " ").take(100)
            if (clean.length < 3) return
            val key = CompressionUtil.normalizeText(clean)
            if (key.isBlank() || !seenKeys.add(key)) return
            candidates.add(LearningGoal(clean, reason, hint, priority))
        }

        // Priority 1: User-defined focus topics / GitHub repositories
        focusTopics.forEachIndexed { idx, raw ->
            val hint = inferSourceHint(raw)
            tryAdd(
                topic = raw,
                reason = if (hint == LearningSourceHint.GITHUB) "Repositorio GitHub prioritario" else "Tema prioritario del usuario",
                hint = hint,
                priority = 100 - idx
            )
        }

        // Priority 2: Failed or unmatched user queries from recent chat history
        val chronological = recentMessagesNewestFirst.sortedBy { it.timestampMs }
        for (i in 1 until chronological.size) {
            val reply = chronological[i]
            val prev = chronological[i - 1]
            if (reply.sender != MessageSender.AGENT.name || prev.sender != MessageSender.USER.name) continue
            val replyLower = reply.content.lowercase()
            if (noMatchMarkers.none { replyLower.contains(it) }) continue
            val userQuery = prev.content.trim()
            if (userQuery.length !in 4..90) continue
            if (metaCommandPrefix.containsMatchIn(userQuery)) continue
            tryAdd(
                topic = userQuery,
                reason = "Consulta reciente sin respuesta local",
                hint = inferSourceHint(userQuery),
                priority = 80
            )
        }

        // Priority 3: Low-confidence articles in Room that deserve reinforcement
        articles
            .filter { it.confidenceScore < LOW_CONFIDENCE_THRESHOLD && it.title.length >= 4 }
            .sortedBy { it.confidenceScore }
            .take(3)
            .forEach { art ->
                val pct = (art.confidenceScore * 100).toInt()
                tryAdd(
                    topic = art.title,
                    reason = "Reforzar ficha de baja confianza ($pct%)",
                    hint = inferSourceHint("${art.title} ${art.tagsCsv}"),
                    priority = 65
                )
            }

        // Priority 4: User Twin active projects and interests
        userTwin.activeProjects.forEach { project ->
            tryAdd(
                topic = project,
                reason = "Proyecto activo en User Twin",
                hint = inferSourceHint(project),
                priority = 55
            )
        }
        userTwin.interests.forEach { interest ->
            tryAdd(
                topic = interest,
                reason = "Interés registrado en User Twin",
                hint = inferSourceHint(interest),
                priority = 45
            )
        }

        // Priority 5: Safe evergreen fallback when the device is fresh and has no focus/history yet
        if (candidates.isEmpty()) {
            tryAdd(
                topic = "Retrieval augmented generation",
                reason = "Expansión base de IA local (RAG)",
                hint = LearningSourceHint.WIKIPEDIA,
                priority = 20
            )
            tryAdd(
                topic = "SQLite FTS5",
                reason = "Optimización de búsqueda offline",
                hint = LearningSourceHint.DUCKDUCKGO,
                priority = 15
            )
        }

        return candidates
            .sortedByDescending { it.priority }
            .take(safeCap)
    }

    fun inferSourceHint(raw: String): LearningSourceHint {
        val clean = raw.trim()
        return when {
            PublicKnowledgeClient.parseGithubRepoSpec(clean) != null -> LearningSourceHint.GITHUB
            scientificHintRegex.containsMatchIn(clean) -> LearningSourceHint.ARXIV
            clean.split(Regex("\\s+")).size <= 3 -> LearningSourceHint.WIKIPEDIA
            else -> LearningSourceHint.AUTO
        }
    }
}
