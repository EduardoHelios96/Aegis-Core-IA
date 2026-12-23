package com.example.domain.evolution

import com.example.data.local.AuditLogEntity
import com.example.data.local.ChatMessageEntity
import com.example.data.local.CustomToolEntity
import com.example.data.local.EpisodicMemoryEntity
import com.example.data.local.EvolutionProposalEntity
import com.example.data.local.KnowledgeArticleEntity
import com.example.data.local.MacroEntity
import com.example.data.model.AuditDecision
import com.example.data.model.ChatMessageUi
import com.example.data.model.CustomToolDefinition
import com.example.data.model.CustomToolKind
import com.example.data.model.EpisodicCategory
import com.example.data.model.MessageSender
import com.example.data.model.ProposalStatus
import com.example.data.model.UserTwinProfileUi
import com.example.domain.knowledge.CompressionUtil
import java.util.UUID

/**
 * Autodiagnóstico local del comando de evolución («evoluciona», «revísate y
 * mejora», «busca tus carencias y errores», «aprende todo lo que creas que
 * necesites»).
 *
 * Solo lee datos que ya existen en el teléfono (fichas, chat con 👍/👎,
 * correcciones, auditoría, propuestas, herramientas y macros). No hace red,
 * no inventa métricas: si un registro no existe, el informe lo dice.
 * Lo que aprende Aegis es conocimiento en fichas, memoria y herramientas
 * aprobadas; no reentrena pesos ni reescribe su código.
 */
object SelfImprovementEngine {

    /** Tope de búsquedas online por sesión de evolución. */
    const val MAX_SEARCHES_PER_SESSION = 5

    /** Tope de fichas borrador sin verificar guardadas; al llegar, no busca más. */
    const val MAX_UNVERIFIED_DRAFTS = 60

    /** Etiqueta que marca toda ficha aprendida online sin verificar. */
    const val DRAFT_TAG = "borrador-sin-verificar"

    const val PROPOSED_TOOL_NAME = "Revisión antes de responder"

    data class Diagnosis(
        val findings: List<String>,
        val goals: List<LearningGoal>,
        val lowConfidenceCount: Int,
        val unusedCount: Int,
        val draftCount: Int,
        val correctionsCount: Int,
        val positiveFeedback: Int,
        val negativeFeedback: Int,
        val unmatchedCount: Int,
        val rejectedCount: Int,
        val recentErrorCount: Int,
        val pendingProposals: Int,
        val customToolsCount: Int,
        val macrosCount: Int,
        val proposedTool: CustomToolDefinition?
    ) {
        val hasSearchableGaps: Boolean get() = goals.isNotEmpty()
    }

    fun diagnose(
        articles: List<KnowledgeArticleEntity>,
        recentMessages: List<ChatMessageUi>,
        recentMessageEntities: List<ChatMessageEntity>,
        episodicMemories: List<EpisodicMemoryEntity>,
        auditLogs: List<AuditLogEntity>,
        proposals: List<EvolutionProposalEntity>,
        customTools: List<CustomToolEntity>,
        macros: List<MacroEntity>,
        userTwin: UserTwinProfileUi,
        focusTopics: List<String>,
        nowMs: Long = System.currentTimeMillis()
    ): Diagnosis {
        val findings = mutableListOf<String>()

        val lowConfidence = articles.filter {
            it.confidenceScore.isFinite() && it.confidenceScore < 0.72f
        }
        val drafts = articles.filter { art ->
            art.tagsCsv.split(",").any { it.trim() == DRAFT_TAG }
        }
        // Sin uso y con más de 30 días: candidatas a revisar, nunca a borrar solas.
        val unused = articles.filter {
            !it.isSeed && it.accessCount == 0 &&
                nowMs - it.createdAtMs > 30L * 24L * 60L * 60L * 1000L
        }
        val corrections = episodicMemories.count {
            it.category == EpisodicCategory.CORRECCION.name
        }
        val agentMessages = recentMessages.filter { it.sender == MessageSender.AGENT }
        val positive = agentMessages.count { it.userFeedback > 0 }
        val negative = agentMessages.count { it.userFeedback < 0 }
        val unmatched = agentMessages.count {
            it.content.contains("No encontré una coincidencia", ignoreCase = true) ||
                it.content.contains("sin coincidencias", ignoreCase = true) ||
                it.content.contains("no pude obtener contenido", ignoreCase = true)
        }
        val rejectedProposals = proposals.count { it.status == ProposalStatus.REJECTED.name }
        val rejectedActions = auditLogs.count {
            it.reason.contains("Rechazado", ignoreCase = true) ||
                it.reason.contains("rechazada", ignoreCase = true) ||
                it.reason.contains("Cancelado", ignoreCase = true)
        }
        val recentErrors = auditLogs.count {
            it.decision == AuditDecision.BLOCKED.name &&
                it.timestampMs in (nowMs - 7L * 24L * 60L * 60L * 1000L)..nowMs
        }
        val pendingProposals = proposals.count { it.status == ProposalStatus.PENDING.name }

        if (articles.isEmpty()) {
            findings += "No hay fichas en el Cerebro todavía: sin base local no puedo medir carencias de conocimiento."
        } else {
            findings += "Fichas revisadas: ${articles.size} (${lowConfidence.size} con confianza baja, ${drafts.size} borrador sin verificar, ${unused.size} sin uso desde hace más de 30 días)."
            lowConfidence.sortedBy { it.confidenceScore }.take(3).forEach { art ->
                findings += "Confianza baja: «${art.title.replace(Regex("\\s+"), " ").trim().take(60)}» (${(art.confidenceScore.coerceIn(0f, 1f) * 100).toInt()}%)."
            }
        }
        if (corrections > 0) {
            findings += "Correcciones tuyas guardadas: $corrections. Mandan sobre cualquier ficha y nunca las sobrescribo."
        } else {
            findings += "Sin correcciones tuyas registradas: si me equivoco, dime «corrección: …» y lo guardo."
        }
        if (positive + negative > 0) {
            findings += "Valoraciones recientes: $positive 👍 / $negative 👎. El 👎 baja la prioridad de las fichas citadas y el 👍 la sube (ajuste acotado y reversible cambiando la valoración)."
        } else {
            findings += "Sin valoraciones 👍/👎 registradas en los mensajes recientes: no tengo esa señal para ajustar."
        }
        if (unmatched > 0) {
            findings += "Consultas recientes sin buena respuesta local: $unmatched."
        }
        if (rejectedProposals + rejectedActions > 0) {
            findings += "Propuestas/acciones rechazadas por ti: ${rejectedProposals + rejectedActions}. No las vuelvo a proponer igual."
        }
        if (recentErrors > 0) {
            findings += "Bloqueos o errores registrados en auditoría (7 días): $recentErrors. Están en Seguridad → auditoría."
        } else {
            findings += "Sin bloqueos recientes en el registro de auditoría."
        }
        if (pendingProposals > 0) {
            findings += "Propuestas de mejora esperando tu aprobación en Cerebro: $pendingProposals."
        }
        findings += "Herramientas propias guardadas: ${customTools.size}; macros: ${macros.size}."

        // Plan priorizado reutilizando el planificador existente, sin temas
        // de relleno: si no hay carencia real, no se busca nada.
        val goals = LearningAgendaPlanner.planGoals(
            articles = articles,
            recentMessagesNewestFirst = recentMessageEntities,
            userTwin = userTwin,
            focusTopics = focusTopics,
            maxGoals = MAX_SEARCHES_PER_SESSION,
            allowEvergreenFallback = false
        )

        val proposedTool = proposeChecklistTool(
            customTools = customTools,
            auditLogs = auditLogs,
            corrections = corrections,
            negative = negative,
            unmatched = unmatched
        )

        return Diagnosis(
            findings = findings,
            goals = goals,
            lowConfidenceCount = lowConfidence.size,
            unusedCount = unused.size,
            draftCount = drafts.size,
            correctionsCount = corrections,
            positiveFeedback = positive,
            negativeFeedback = negative,
            unmatchedCount = unmatched,
            rejectedCount = rejectedProposals + rejectedActions,
            recentErrorCount = recentErrors,
            pendingProposals = pendingProposals,
            customToolsCount = customTools.size,
            macrosCount = macros.size,
            proposedTool = proposedTool
        )
    }

    /**
     * Herramienta propia propuesta solo cuando hay señal real (correcciones,
     * 👎 o consultas sin respuesta) y no existe ni fue rechazada antes.
     * Es una checklist declarativa: sin código, sin permisos nuevos, y solo
     * se guarda si Eduardo aprueba la tarjeta.
     */
    private fun proposeChecklistTool(
        customTools: List<CustomToolEntity>,
        auditLogs: List<AuditLogEntity>,
        corrections: Int,
        negative: Int,
        unmatched: Int
    ): CustomToolDefinition? {
        if (corrections == 0 && negative == 0 && unmatched < 2) return null
        val normName = CompressionUtil.normalizeText(PROPOSED_TOOL_NAME)
        if (customTools.any { CompressionUtil.normalizeText(it.name) == normName }) return null
        val wasRejected = auditLogs.any {
            it.detail.contains(PROPOSED_TOOL_NAME, ignoreCase = true) &&
                (it.reason.contains("rechazada", ignoreCase = true) ||
                    it.reason.contains("Cancelado", ignoreCase = true))
        }
        if (wasRejected) return null
        return CustomToolDefinition(
            id = "tool_revision_${UUID.randomUUID().toString().take(8)}",
            name = PROPOSED_TOOL_NAME,
            description = "Checklist offline para no repetir errores: revisar correcciones, confianza de la ficha y si falta un dato antes de responder.",
            kind = CustomToolKind.CHECKLIST,
            triggerKeywords = listOf("revisión", "revisar respuesta", "checklist", "antes de responder"),
            formulaOrRules = "Solo muestra la lista; no ejecuta acciones ni pide permisos.",
            outputTemplate = "Revisa cada punto antes de dar la respuesta por buena.",
            checklistItems = listOf(
                "¿Contradice alguna corrección guardada de Eduardo?",
                "¿La ficha usada es borrador sin verificar? Avisarlo.",
                "¿Falta un dato clave? Pedir solo ese dato.",
                "¿Es confirmado, oferta o sin confirmar? Decirlo tal cual.",
                "¿Hay que enviar, llamar o borrar algo? Pedir confirmación antes."
            ),
            engineUsed = "Auto-mejora local"
        )
    }

    /** Informe en español para el chat. [onlineNote] explica el paso online. */
    fun formatReport(
        diagnosis: Diagnosis,
        onlineNote: String,
        learnedTitles: List<String> = emptyList(),
        searchedTopics: List<String> = emptyList(),
        proposalsCreated: Int = 0,
        toolProposed: Boolean = false
    ): String = buildString {
        appendLine("**Autodiagnóstico local** (solo datos de tu teléfono, sin salir a internet):")
        diagnosis.findings.forEach { appendLine("• $it") }
        appendLine()
        if (diagnosis.goals.isEmpty()) {
            appendLine("**Plan:** no detecté carencias concretas que merezcan buscar fuera. No invento temas de relleno.")
        } else {
            appendLine("**Plan priorizado** (máx. $MAX_SEARCHES_PER_SESSION búsquedas por sesión):")
            diagnosis.goals.take(MAX_SEARCHES_PER_SESSION).forEachIndexed { idx, goal ->
                val safeTopic = goal.topic.replace(Regex("\\s+"), " ").trim().take(120)
                val safeReason = goal.reason.replace(Regex("\\s+"), " ").trim().take(160)
                appendLine("${idx + 1}. **$safeTopic** — $safeReason (fuente: ${goal.sourceHint.label})")
            }
        }
        if (searchedTopics.isNotEmpty()) {
            appendLine()
            appendLine("**Busqué:** ${searchedTopics.take(MAX_SEARCHES_PER_SESSION).joinToString(", ") { it.replace(Regex("\\s+"), " ").trim().take(120) }}.")
        }
        if (learnedTitles.isNotEmpty()) {
            appendLine("**Aprendí como borrador sin verificar** (confianza baja, con fuente y fecha; revísalo en Cerebro y bórralo si no vale):")
            learnedTitles.take(10).forEach { appendLine("• ${it.replace(Regex("\\s+"), " ").trim().take(140)}") }
        }
        appendLine()
        appendLine(onlineNote)
        val approvals = mutableListOf<String>()
        if (proposalsCreated > 0) approvals += "$proposalsCreated propuesta(s) nueva(s) en Cerebro"
        if (diagnosis.pendingProposals > 0) approvals += "${diagnosis.pendingProposals} propuesta(s) anterior(es) en Cerebro"
        if (toolProposed) approvals += "la herramienta propuesta en la tarjeta de abajo"
        if (approvals.isNotEmpty()) {
            appendLine("**Necesita tu aprobación:** ${approvals.joinToString("; ")}.")
        }
        append("Aprendo conocimiento, memoria y herramientas que apruebes; no reentreno pesos ni reescribo mi código.")
    }.trim()
}
