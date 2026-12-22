package com.example.data.model

/**
 * Cognitive evolution stages (Digimon-inspired progression) for Aegis Core.
 * Each stage unlocks subtle geometric upgrades in the animated HUD orb.
 */
enum class EvolutionStage(
    val level: Int,
    val title: String,
    val stageName: String,
    val minXp: Int,
    val geometryHint: String
) {
    NUCLEO(
        level = 1,
        title = "Núcleo",
        stageName = "Nv. 1 Núcleo",
        minXp = 0,
        geometryHint = "Hexágono base y 2 arcos concéntricos"
    ),
    COGNITIVO(
        level = 2,
        title = "Cognitivo",
        stageName = "Nv. 2 Cognitivo",
        minXp = 100,
        geometryHint = "Anillo orbital dual y nodos sinápticos"
    ),
    ANALISTA(
        level = 3,
        title = "Analista",
        stageName = "Nv. 3 Analista",
        minXp = 250,
        geometryHint = "Retícula octagonal y pulso armónico"
    ),
    TACTICO(
        level = 4,
        title = "Táctico",
        stageName = "Nv. 4 Táctico",
        minXp = 500,
        geometryHint = "Estrella geométrica y triple corona orbital"
    ),
    SOBERANO(
        level = 5,
        title = "Soberano",
        stageName = "Nv. 5 Soberano",
        minXp = 900,
        geometryHint = "Núcleo soberano con corona sináptica completa"
    );

    companion object {
        fun forXp(xpTotal: Int): EvolutionStage {
            val safeXp = xpTotal.coerceAtLeast(0)
            return entries.lastOrNull { safeXp >= it.minXp } ?: NUCLEO
        }

        fun forLevel(level: Int): EvolutionStage {
            return entries.firstOrNull { it.level == level }
                ?: if (level > SOBERANO.level) SOBERANO else NUCLEO
        }

        fun nextAfter(stage: EvolutionStage): EvolutionStage? {
            return entries.firstOrNull { it.level == stage.level + 1 }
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
    val stageName: String = EvolutionStage.NUCLEO.stageName,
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
    val xpIntoStage: Int get() = (xpTotal - stage.minXp).coerceAtLeast(0)
    val xpSpanForNext: Int
        get() = nextStage?.let { (it.minXp - stage.minXp).coerceAtLeast(1) } ?: 1
    val progressFraction: Float
        get() = if (nextStage == null) 1f else (xpIntoStage.toFloat() / xpSpanForNext.toFloat()).coerceIn(0f, 1f)
    val xpRemainingForNext: Int
        get() = nextStage?.let { (it.minXp - xpTotal).coerceAtLeast(0) } ?: 0
}

enum class ResponseStylePref(val label: String, val promptHint: String) {
    CONCISO("Conciso", "Responde de forma breve, directa y sin relleno."),
    BALANCEADO("Balanceado", "Equilibra claridad y contexto esencial."),
    DETALLADO("Detallado", "Ofrece explicaciones completas con pasos y ejemplos.");

    companion object {
        fun fromString(raw: String): ResponseStylePref =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: BALANCEADO
    }
}

enum class TechnicalTonePref(val label: String, val promptHint: String) {
    TECNICO("Técnico", "Usa terminología precisa y estructura técnica."),
    SIMPLE("Simple", "Usa lenguaje sencillo y analogías claras."),
    EJECUTIVO("Ejecutivo", "Prioriza conclusiones y decisiones accionables.");

    companion object {
        fun fromString(raw: String): TechnicalTonePref =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: TECNICO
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
        appendLine("- Idioma preferido: $preferredLanguage")
        appendLine("- Estilo de respuesta: ${stylePreference.label} (${stylePreference.promptHint})")
        appendLine("- Tono preferido: ${tonePreference.label} (${tonePreference.promptHint})")
        if (preferredCodeBlocks) {
            appendLine("- Formato preferido: incluir bloques de código / pasos estructurados cuando aporte valor.")
        }
        if (interests.isNotEmpty()) {
            appendLine("- Intereses recurrentes: ${interests.joinToString(", ")}")
        }
        if (activeProjects.isNotEmpty()) {
            appendLine("- Proyectos activos: ${activeProjects.joinToString(", ")}")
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
    STYLE_ADAPTATION("Estilo User Twin"),
    MERGE_KNOWLEDGE("Fusión de fichas"),
    CONFIDENCE_TUNING("Ajuste de confianza"),
    SYNAPSE_CLUSTER("Refuerzo sináptico"),
    SYSTEM_HINT("Sugerencia cognitiva");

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
