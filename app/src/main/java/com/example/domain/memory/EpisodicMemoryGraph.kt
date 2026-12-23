package com.example.domain.memory

import com.example.data.model.EpisodicCategory
import com.example.data.model.EpisodicMemoryUi
import com.example.domain.knowledge.CompressionUtil
import kotlin.math.exp

data class AdaptiveEpisodicNode(
    val memory: EpisodicMemoryUi,
    val tokens: Set<String>,
    val recencyFactor: Double,
    val twinAlignmentBoost: Double,
    val activationScore: Double,
    val neighborIds: List<Long>
)

data class AdaptiveEpisodicContext(
    val promptText: String,
    val selectedNodes: List<AdaptiveEpisodicNode>,
    val totalNodes: Int,
    val prunedStaleCount: Int,
    val activeEdges: Int,
    val estimatedTokens: Int
)

/**
 * Adaptive Episodic Memory Compression Graph.
 *
 * Replaces flat short-term memory slicing with a weighted concept graph:
 * 1. Each memory is a node weighted by category prior, query overlap, and User Twin alignment.
 * 2. Temporal exponential decay degrades stale low-relevance context (`exp(-ageDays / halfLife)`).
 * 3. Edges connect nodes sharing normalized concepts; 1-hop spreading activation elevates linked memories.
 * 4. Strict character/token budget compresses the active subgraph to save RAM and LLM tokens.
 */
object EpisodicMemoryGraph {

    private const val DAY_MS = 24.0 * 60.0 * 60.0 * 1000.0
    private const val MIN_EDGE_JACCARD = 0.05
    private const val SPREADING_DAMPING = 0.35

    fun buildAdaptiveContext(
        memories: List<EpisodicMemoryUi>,
        prompt: String,
        userTwinTags: Set<String> = emptySet(),
        nowMs: Long = System.currentTimeMillis(),
        maxItems: Int = 6,
        maxChars: Int = 680
    ): AdaptiveEpisodicContext {
        val safeMaxItems = maxItems.coerceIn(0, 24)
        val safeMaxChars = maxChars.coerceIn(0, 8_000)
        if (memories.isEmpty() || safeMaxItems == 0 || safeMaxChars == 0) {
            return AdaptiveEpisodicContext(
                promptText = "",
                selectedNodes = emptyList(),
                totalNodes = 0,
                prunedStaleCount = 0,
                activeEdges = 0,
                estimatedTokens = 0
            )
        }

        // Tope para el barrido O(n²) de aristas: correcciones primero y
        // luego los recuerdos más recientes.
        val boundedMemories = if (memories.size > 300) {
            memories.sortedWith(
                compareByDescending<EpisodicMemoryUi> {
                    it.category == EpisodicCategory.CORRECCION
                }.thenByDescending { it.updatedAtMs }
            ).take(300)
        } else {
            memories
        }
        val queryTokens = CompressionUtil.tokenize(prompt).toSet()
        val normalizedTwinTags = userTwinTags
            .flatMap { CompressionUtil.tokenize(it) }
            .toSet()

        // 1) Tokenize nodes and compute base activation + temporal decay
        val tokenMap = boundedMemories.associate { mem ->
            mem.id to CompressionUtil.tokenize("${mem.keyLabel} ${mem.factText}").toSet()
        }
        val baseScores = mutableMapOf<Long, Double>()
        val recencyMap = mutableMapOf<Long, Double>()
        val twinMap = mutableMapOf<Long, Double>()

        for (mem in boundedMemories) {
            val mTokens = tokenMap[mem.id].orEmpty()
            val ageDays = ((nowMs - mem.updatedAtMs).coerceAtLeast(0L).toDouble()) / DAY_MS
            val halfLifeDays = when (mem.category) {
                // Una corrección del usuario no caduca: sin decaimiento temporal.
                EpisodicCategory.CORRECCION -> Double.POSITIVE_INFINITY
                EpisodicCategory.PREFERENCIA -> 180.0
                EpisodicCategory.PERFIL -> 180.0
                EpisodicCategory.PROYECTO -> 60.0
                EpisodicCategory.CONTEXTO -> 21.0
            }
            val recency = if (mem.category == EpisodicCategory.CORRECCION) {
                1.0
            } else {
                exp(-ageDays / halfLifeDays).coerceIn(0.08, 1.0)
            }
            val categoryPrior = when (mem.category) {
                // Prior máximo: la corrección manda sobre cualquier otro recuerdo.
                EpisodicCategory.CORRECCION -> 5.0
                EpisodicCategory.PREFERENCIA -> 2.8
                EpisodicCategory.PERFIL -> 2.2
                EpisodicCategory.PROYECTO -> 1.8
                EpisodicCategory.CONTEXTO -> 1.0
            }
            val queryOverlap = mTokens.count { it in queryTokens } * 2.6
            val twinOverlap = if (normalizedTwinTags.isNotEmpty()) {
                mTokens.count { it in normalizedTwinTags } * 1.9
            } else 0.0

            recencyMap[mem.id] = recency
            twinMap[mem.id] = twinOverlap
            baseScores[mem.id] = (categoryPrior + queryOverlap + twinOverlap) * (0.35 + 0.65 * recency)
        }

        // 2) Build undirected weighted concept edges
        val adjacency = boundedMemories.associate { it.id to mutableListOf<Pair<Long, Double>>() }
        var edgeCount = 0
        for (i in 0 until boundedMemories.size) {
            val a = boundedMemories[i]
            val ta = tokenMap[a.id].orEmpty()
            if (ta.isEmpty()) continue
            for (j in i + 1 until boundedMemories.size) {
                val b = boundedMemories[j]
                val tb = tokenMap[b.id].orEmpty()
                if (tb.isEmpty()) continue
                val inter = ta.count { it in tb }
                if (inter == 0) continue
                val union = (ta.size + tb.size - inter).coerceAtLeast(1)
                val jaccard = inter.toDouble() / union.toDouble()
                if (inter >= 1 && jaccard >= MIN_EDGE_JACCARD) {
                    adjacency.getValue(a.id).add(b.id to jaccard)
                    adjacency.getValue(b.id).add(a.id to jaccard)
                    edgeCount++
                }
            }
        }

        // 3) 1-hop spreading activation across the concept graph
        val finalNodes = boundedMemories.map { mem ->
            val base = baseScores[mem.id] ?: 0.0
            val neighbors = adjacency[mem.id].orEmpty()
            val propagated = neighbors.sumOf { (neighborId, weight) ->
                (baseScores[neighborId] ?: 0.0) * weight * SPREADING_DAMPING
            }
            AdaptiveEpisodicNode(
                memory = mem,
                tokens = tokenMap[mem.id].orEmpty(),
                recencyFactor = recencyMap[mem.id] ?: 1.0,
                twinAlignmentBoost = twinMap[mem.id] ?: 0.0,
                activationScore = base + propagated,
                neighborIds = neighbors.map { it.first }
            )
        }.sortedWith(
            // Las correcciones se seleccionan siempre primero, en orden de activación.
            compareByDescending<AdaptiveEpisodicNode> {
                it.memory.category == EpisodicCategory.CORRECCION
            }.thenByDescending { it.activationScore }
        )

        // 4) Prune stale low-activation nodes & pack within strict token/char budget
        val selected = mutableListOf<AdaptiveEpisodicNode>()
        val lines = mutableListOf<String>()
        val correctionHeader =
            "Correcciones del usuario (prioridad máxima; no repitas el dato corregido):"
        val hasCorrection = safeMaxChars > correctionHeader.length + 20 &&
            finalNodes.any { it.memory.category == EpisodicCategory.CORRECCION }
        var usedChars = if (hasCorrection) correctionHeader.length + 1 else 0
        var prunedStale = 0

        for (node in finalNodes) {
            if (selected.size >= safeMaxItems) {
                prunedStale++
                continue
            }
            // Drop deeply decayed context nodes if there's no query/twin match
            val isStaleUnmatched = node.recencyFactor < 0.25 &&
                node.twinAlignmentBoost == 0.0 &&
                node.tokens.none { it in queryTokens } &&
                node.memory.category == EpisodicCategory.CONTEXTO
            if (isStaleUnmatched) {
                prunedStale++
                continue
            }

            // Una línea por recuerdo: un factText con saltos no puede
            // fingir otra corrección dentro del contexto del prompt.
            val cleanFact = node.memory.factText.replace(Regex("\\s+"), " ").trim().take(400)
            val line = "- [${node.memory.category.displayName}] $cleanFact"
            val needed = line.length + if (lines.isEmpty()) 0 else 1
            if (usedChars + needed > safeMaxChars && selected.isNotEmpty()) {
                prunedStale++
                continue
            }
            selected.add(node)
            // Primera línea: truncar al presupuesto restante (cabecera incluida).
            val room = (safeMaxChars - usedChars).coerceAtLeast(0)
            lines.add(if (line.length > room && lines.isEmpty()) line.take(room) else line)
            usedChars += needed
        }

        val bodyText = lines.joinToString("\n")
        val text = if (hasCorrection && selected.any {
                it.memory.category == EpisodicCategory.CORRECCION
            }
        ) {
            "$correctionHeader\n$bodyText"
        } else {
            bodyText
        }
        val estTokens = (text.length + 3) / 4
        return AdaptiveEpisodicContext(
            promptText = text,
            selectedNodes = selected,
            totalNodes = memories.size,
            prunedStaleCount = prunedStale,
            activeEdges = edgeCount,
            estimatedTokens = estTokens
        )
    }
}
