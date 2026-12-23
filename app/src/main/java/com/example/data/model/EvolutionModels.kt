package com.example.data.model

/**
 * Visual cognitive evolution ranks (no fixed Nv. 5 cap) for Aegis Core.
 * Continuous sublevels advance via exponential XP: XP required for next level = 100 * level^2.
 * Beyond level 100, the companion ascends in Prestige tiers inside Singularidad.
 */
enum class EvolutionStage(
    val rankOrder: Int,
    val level: Int,
    val title: String,
    val minLevel: Int,
    val maxLevel: Int?,
    val geometryHint: String
) {
    INICIADO(
        rankOrder = 1,
        level = 1,
        title = "Iniciado",
        minLevel = 1,
        maxLevel = 2,
        geometryHint = "Hexágono base y 2 arcos concéntricos"
    ),
    ANALISTA(
        rankOrder = 2,
        level = 3,
        title = "Analista",
        minLevel = 3,
        maxLevel = 4,
        geometryHint = "Anillo orbital dual y nodos sinápticos"
    ),
    TACTICO(
        rankOrder = 3,
        level = 5,
        title = "Táctico",
        minLevel = 5,
        maxLevel = 7,
        geometryHint = "Retícula octagonal y pulso armónico"
    ),
    ESTRATEGA(
        rankOrder = 4,
        level = 8,
        title = "Estratega",
        minLevel = 8,
        maxLevel = 12,
        geometryHint = "Corona cuádruple y enlaces de fase"
    ),
    ARQUITECTO(
        rankOrder = 5,
        level = 13,
        title = "Arquitecto",
        minLevel = 13,
        maxLevel = 20,
        geometryHint = "Estrella geométrica y triple corona orbital"
    ),
    SOBERANO(
        rankOrder = 6,
        level = 21,
        title = "Soberano",
        minLevel = 21,
        maxLevel = 35,
        geometryHint = "Núcleo soberano con corona sináptica completa"
    ),
    SINGULARIDAD(
        rankOrder = 7,
        level = 36,
        title = "Singularidad",
        minLevel = 36,
        maxLevel = null,
        geometryHint = "Celosía cuántica de singularidad y prestigio continuo"
    );

    val stageName: String
        get() = formatLabel(minLevel)

    val minXp: Long
        get() = xpThresholdForLevel(minLevel)

    companion object {
        const val LEVELS_PER_PRESTIGE = 100
        const val MAX_SAFE_LEVEL = 100_000

        /**
         * Cumulative XP threshold required to reach [level] (level 1 starts at 0 XP).
         * Uses exact exponential curve: XP requerida = 100 * (nivel - 1)^2, so reaching
         * Nv. 2 requires 100 XP, Nv. 3 = 400 XP, Nv. 4 = 900 XP, Nv. 5 = 1,600 XP, etc.
         */
        fun xpThresholdForLevel(level: Int): Long {
            // Tope anti-overflow: un nivel corrupto en BD (Int.MAX_VALUE)
            // desbordaba el Long al elevar al cuadrado.
            val safe = level.coerceIn(1, MAX_SAFE_LEVEL)
            val prev = (safe - 1).toLong()
            return 100L * prev * prev
        }

        /**
         * Exact prompt formula for next-level milestone: 100 * level^2.
         */
        fun xpRequiredForNextLevel(currentLevel: Int): Long {
            val safe = currentLevel.coerceIn(1, MAX_SAFE_LEVEL).toLong()
            return 100L * safe * safe
        }

        /**
         * Resolves continuous unbounded level from total XP without a fixed Nv. 5 cap.
         */
        fun levelForXp(xpTotal: Int): Int {
            val safeXp = xpTotal.coerceAtLeast(0).toLong()
            var level = kotlin.math.sqrt(safeXp.toDouble() / 100.0).toInt() + 1
            while (xpThresholdForLevel(level + 1) <= safeXp) level++
            while (level > 1 && xpThresholdForLevel(level) > safeXp) level--
            return level.coerceAtLeast(1)
        }

        fun prestigeForLevel(level: Int): Int {
            val safe = level.coerceIn(1, MAX_SAFE_LEVEL)
            return ((safe - 1) / LEVELS_PER_PRESTIGE)
        }

        fun sublevelInPrestige(level: Int): Int {
            val safe = level.coerceIn(1, MAX_SAFE_LEVEL)
            return ((safe - 1) % LEVELS_PER_PRESTIGE) + 1
        }

        fun forLevel(level: Int): EvolutionStage {
            val safe = level.coerceIn(1, MAX_SAFE_LEVEL)
            return entries.lastOrNull { safe >= it.minLevel } ?: INICIADO
        }

        fun forXp(xpTotal: Int): EvolutionStage {
            return forLevel(levelForXp(xpTotal))
        }

        fun nextAfter(stage: EvolutionStage): EvolutionStage? {
            return entries.firstOrNull { it.rankOrder == stage.rankOrder + 1 }
        }

        fun formatLabel(level: Int): String {
            val safe = level.coerceIn(1, MAX_SAFE_LEVEL)
            val rank = forLevel(safe)
            val prestige = prestigeForLevel(safe)
            val sub = sublevelInPrestige(safe)
            return if (prestige > 0) {
                "P$prestige · Nv. $sub ${rank.title}"
            } else {
                "Nv. $safe ${rank.title}"
            }
        }
    }
}

enum class XpEvent(val xpDelta: Int, val label: String) {
    KNOWLEDGE_CREATED(20, "Ficha nueva aprendida"),
    KNOWLEDGE_MERGED(30, "Ficha mejorada / fusionada"),
    OFFLINE_HIT(15, "Respuesta exitosa Offline / Air-Gap"),
    ONLINE_ASSIST(10, "Asistencia Online completada"),
    POSITIVE_FEEDBACK(10, "Valoración positiva del usuario"),
    NEGATIVE_FEEDBACK(0, "Valoración negativa registrada"),
    REFLECTION_COMPLETED(40, "Consolidación y auto-reflexión")
}

data class EvolutionLogEntry(
    val timestampMs: Long,
    val eventLabel: String,
    val xpDelta: Int,
    val newLevel: Int,
    val stageName: String
)

data class EvolutionStateUi(
    val xpTotal: Int = 0,
    val level: Int = 1,
    val stageName: String = EvolutionStage.formatLabel(1),
    val knowledgeCreated: Int = 0,
    val knowledgeMerged: Int = 0,
    val offlineHits: Int = 0,
    val onlineAssists: Int = 0,
    val positiveFeedbackCount: Int = 0,
    val negativeFeedbackCount: Int = 0,
    val reflectionsCompleted: Int = 0,
    val evolutionLog: List<EvolutionLogEntry> = emptyList(),
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    val stage: EvolutionStage get() = EvolutionStage.forLevel(level)
    val nextStage: EvolutionStage? get() = EvolutionStage.nextAfter(stage)
    val prestige: Int get() = EvolutionStage.prestigeForLevel(level)
    val sublevel: Int get() = EvolutionStage.sublevelInPrestige(level)
    val currentLevelBaseXp: Long get() = EvolutionStage.xpThresholdForLevel(level)
    val nextLevelTargetXp: Long get() = EvolutionStage.xpRequiredForNextLevel(level)
    val xpIntoCurrentLevel: Long get() = (xpTotal.toLong() - currentLevelBaseXp).coerceAtLeast(0L)
    val xpSpanForNextLevel: Long get() = (nextLevelTargetXp - currentLevelBaseXp).coerceAtLeast(1L)
    val progressFraction: Float
        get() = (xpIntoCurrentLevel.toFloat() / xpSpanForNextLevel.toFloat()).coerceIn(0f, 1f)
    val xpRemainingForNextLevel: Long
        get() = (nextLevelTargetXp - xpTotal.toLong()).coerceAtLeast(0L)
    val xpRemainingForNext: Int
        get() = nextStage?.let { (it.minXp - xpTotal.toLong()).coerceAtLeast(0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt() }
            ?: xpRemainingForNextLevel.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    val displayRankLabel: String get() = EvolutionStage.formatLabel(level)
}

enum class ResponseStylePref(val label: String, val promptHint: String) {
    CONCISO("Conciso", "Responde de forma breve, directa y sin relleno."),
    BALANCEADO("Balanceado", "Equilibra claridad y contexto esencial."),
    DETALLADO("Detallado", "Ofrece explicaciones completas con pasos y ejemplos.");

    companion object {
        fun fromString(raw: String): ResponseStylePref =
            entries.firstOrNull {
                normalizeCategoryName(it.name) == normalizeCategoryName(raw) ||
                    normalizeCategoryName(it.label) == normalizeCategoryName(raw)
            } ?: BALANCEADO
    }
}

enum class TechnicalTonePref(val label: String, val promptHint: String) {
    TECNICO("Técnico", "Usa terminología precisa y estructura técnica."),
    SIMPLE("Simple", "Usa lenguaje sencillo y analogías claras."),
    EJECUTIVO("Ejecutivo", "Prioriza conclusiones y decisiones accionables.");

    companion object {
        fun fromString(raw: String): TechnicalTonePref =
            entries.firstOrNull {
                normalizeCategoryName(it.name) == normalizeCategoryName(raw) ||
                    normalizeCategoryName(it.label) == normalizeCategoryName(raw)
            } ?: TECNICO
    }
}

data class UserTwinProfileUi(
    val stylePreference: ResponseStylePref = ResponseStylePref.BALANCEADO,
    val tonePreference: TechnicalTonePref = TechnicalTonePref.TECNICO,
    val preferredLanguage: String = "Español",
    val interests: List<String> = emptyList(),
    val activeProjects: List<String> = emptyList(),
    val preferredCodeBlocks: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    fun formatForPrompt(): String = buildString {
        // Topes y una sola línea por dato: el perfil va dentro del prompt
        // y un interés con saltos de línea podría fingir instrucciones.
        fun oneLine(v: String, max: Int) = v.replace(Regex("\\s+"), " ").trim().take(max)
        appendLine("- Idioma preferido: ${oneLine(preferredLanguage, 32).ifBlank { "Español" }}")
        appendLine("- Estilo de respuesta: ${stylePreference.label} (${stylePreference.promptHint})")
        appendLine("- Tono preferido: ${tonePreference.label} (${tonePreference.promptHint})")
        if (preferredCodeBlocks) {
            appendLine("- Formato preferido: incluir bloques de código / pasos estructurados cuando aporte valor.")
        }
        if (interests.isNotEmpty()) {
            appendLine("- Intereses recurrentes: ${interests.take(12).joinToString(", ") { oneLine(it, 64) }}")
        }
        if (activeProjects.isNotEmpty()) {
            appendLine("- Proyectos activos: ${activeProjects.take(8).joinToString(", ") { oneLine(it, 64) }}")
        }
    }.trim()
}

data class ConstitutionRuleUi(
    val id: String,
    val text: String,
    val isCore: Boolean = false,
    val isEnabled: Boolean = true,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class KnowledgeSynapseUi(
    val id: String,
    val sourceArticleId: Long,
    val targetArticleId: Long,
    val targetTitle: String,
    val strength: Float,
    val reasonLabel: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

enum class ProposalKind(val label: String) {
    STYLE_ADAPTATION("Estilo de respuesta"),
    MERGE_KNOWLEDGE("Fusión de fichas"),
    CONFIDENCE_TUNING("Ajuste de confianza"),
    SYNAPSE_CLUSTER("Relaciones entre fichas"),
    SYSTEM_HINT("Sugerencia");

    companion object {
        fun fromString(raw: String): ProposalKind =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SYSTEM_HINT
    }
}

enum class ProposalStatus(val label: String) {
    PENDING("Pendiente"),
    APPROVED("Aprobada"),
    REJECTED("Rechazada"),
    ROLLED_BACK("Revertida");

    companion object {
        fun fromString(raw: String): ProposalStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PENDING
    }
}

data class EvolutionProposalUi(
    val id: String,
    val title: String,
    val rationale: String,
    val kind: ProposalKind,
    val payloadJson: String,
    val previousSnapshotJson: String = "",
    val status: ProposalStatus = ProposalStatus.PENDING,
    val createdAtMs: Long = System.currentTimeMillis(),
    val resolvedAtMs: Long = 0L
) {
    val canRollback: Boolean
        get() = status == ProposalStatus.APPROVED && previousSnapshotJson.isNotBlank()
}

data class ReflectionReportUi(
    val timestampMs: Long = System.currentTimeMillis(),
    val modeLabel: String = "Heurística local",
    val analyzedArticles: Int = 0,
    val lowConfidenceCount: Int = 0,
    val synapsesCreated: Int = 0,
    val feedbackAnalyzed: Int = 0,
    val summary: String = "",
    val proposalsCreated: Int = 0
)

data class LevelUpEvent(
    val previousLevel: Int,
    val newLevel: Int,
    val newStageName: String,
    val xpTotal: Int,
    val timestampMs: Long = System.currentTimeMillis()
)
