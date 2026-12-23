package com.example.domain.memory

import com.example.data.model.EpisodicCategory
import com.example.data.model.EpisodicMemoryUi
import com.example.domain.knowledge.CompressionUtil

enum class EpisodicCommandKind {
    REMEMBER,
    RECALL,
    FORGET,
    CORRECTION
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

    /**
     * Corrección explícita del usuario con el dato correcto a continuación:
     * «te equivocas, es el sábado», «eso no es así: trabajo de noche»,
     * «en realidad, mi turno es a las 12», «corrección: ...», «corrijo: ...».
     * "en realidad" exige puntuación o un verbo de estado para no secuestrar
     * frases normales que empiezan así («en realidad quiero...»).
     */
    private val correctionRegex = Regex(
        "(?i)^(?:oye\\s+aegis\\s*[,:]?\\s*)?(?:no\\s*[,.:]?\\s*)?(?:" +
            "te\\s+(?:equivocas|has\\s+equivocado|corrijo)|" +
            "eso\\s+no\\s+es\\s+as[ií]|eso\\s+est[aá]\\s+mal|" +
            "correcci[oó]n\\s*:|corrijo\\s*[:,]|" +
            "en\\s+realidad\\s*[,\\-—:]|" +
            "en\\s+realidad(?=\\s+(?:es|son|era|fue|tengo|trabajo|vivo|me\\s+llamo|mi\\s+(?:nombre|turno|trabajo|casa|ciudad)\\b))" +
            ")\\s*[:,\\-—]?\\s*(?:que\\s+)?(.+)$"
    )

    /** Corrección sin dato («te equivocas» a secas): se pide el dato correcto. */
    private val correctionBareRegex = Regex(
        "(?i)^(?:oye\\s+aegis\\s*[,:]?\\s*)?(?:no\\s*[,.:]?\\s*)?" +
            "(?:te\\s+(?:equivocas|has\\s+equivocado)|eso\\s+no\\s+es\\s+as[ií]|eso\\s+est[aá]\\s+mal)\\s*[,!.]?$"
    )

    fun detectCommand(rawInput: String, normalizedInput: String): EpisodicCommandRequest? {
        val trimmed = rawInput.trim().trimEnd('?', '!', '.', ' ')
        val normClean = normalizedInput
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        // Corrección primero: manda sobre cualquier otra interpretación.
        correctionRegex.find(trimmed)?.let { m ->
            val fact = m.groupValues[1].trim().trimStart(',', ':', '-', '—', ' ').trimEnd('.', ' ').take(600)
            // Una pregunta tras el disparador no es una corrección («en realidad, ¿...?»).
            if (fact.length >= 3 && !fact.startsWith("¿")) {
                return EpisodicCommandRequest(
                    kind = EpisodicCommandKind.CORRECTION,
                    factText = fact,
                    category = EpisodicCategory.CORRECCION
                )
            }
        }
        if (correctionBareRegex.containsMatchIn(trimmed)) {
            return EpisodicCommandRequest(
                kind = EpisodicCommandKind.CORRECTION,
                factText = "",
                category = EpisodicCategory.CORRECCION
            )
        }

        if (recallRegex.containsMatchIn(normClean)) {
            return EpisodicCommandRequest(kind = EpisodicCommandKind.RECALL)
        }

        rememberRegex.find(trimmed)?.let { m ->
            val fact = m.groupValues[1].trim().trimEnd('.', ' ').take(600)
            if (fact.length >= 3) {
                return EpisodicCommandRequest(
                    kind = EpisodicCommandKind.REMEMBER,
                    factText = fact,
                    category = classifyCategory(fact)
                )
            }
        }

        forgetRegex.find(trimmed)?.let { m ->
            val target = m.groupValues[1].trim().trimEnd('.', ' ').take(200)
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
            Regex("\\b(te equivocas|eso no es asi|correccion|corrijo)\\b")
                .containsMatchIn(norm) -> EpisodicCategory.CORRECCION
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
            norm.contains("correccion") || norm.contains("te equivocas") || norm.contains("corrijo") -> "Corrección"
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

        val queryTokens = CompressionUtil.tokenize(cleaned).distinct().take(16)
        val normQuery = CompressionUtil.normalizeText(cleaned)
            .replace(Regex("[^a-z0-9\\s]"), " ").replace(Regex("\\s+"), " ").trim()
        if (normQuery == "todo" || normQuery == "todos") return null
        if (queryTokens.isEmpty()) return null

        // Olvidar borra sin tarjeta de confirmación: el match debe ser
        // inequívoco. Palabras completas (no subcadenas: «sol» no casa
        // con «solo»), con 2+ términos deben coincidir al menos 2, y un
        // empate en cabeza es ambiguo y no borra nada.
        val scored = memories.map { mem ->
            val hayTokens = CompressionUtil.tokenize(
                "${mem.keyLabel} ${mem.factText} ${mem.category.displayName}"
            ).toSet()
            val hayNorm = CompressionUtil.normalizeText("${mem.keyLabel} ${mem.factText}")
                .replace(Regex("[^a-z0-9\\s]"), " ").replace(Regex("\\s+"), " ").trim()
            val exactBonus = if (normQuery.length >= 4 &&
                " $hayNorm ".contains(" $normQuery ")
            ) 10.0 else 0.0
            val overlap = queryTokens.count { it in hayTokens }.toDouble()
            mem to (exactBonus + overlap)
        }.filter { (_, score) ->
            score >= 10.0 || score >= minOf(2, queryTokens.size).toDouble()
        }.sortedByDescending { it.second }
        val best = scored.firstOrNull() ?: return null
        if (scored.size > 1 && scored[1].second == best.second) return null
        return best.first
    }

    fun formatRelevantContext(
        memories: List<EpisodicMemoryUi>,
        prompt: String,
        maxItems: Int = 6,
        userTwinTags: Set<String> = emptySet(),
        maxChars: Int = 680
    ): String {
        return EpisodicMemoryGraph.buildAdaptiveContext(
            memories = memories,
            prompt = prompt,
            userTwinTags = userTwinTags,
            maxItems = maxItems,
            maxChars = maxChars
        ).promptText
    }

    fun prefersShortAnswers(memories: List<EpisodicMemoryUi>): Boolean {
        return memories.any { mem ->
            val norm = CompressionUtil.normalizeText(mem.factText)
            Regex("\\b(respuestas?\\s+(cortas?|breves?|concisas?|directas?)|se\\s+breve|mas\\s+corto|al\\s+grano)\\b")
                .containsMatchIn(norm)
        }
    }
}
