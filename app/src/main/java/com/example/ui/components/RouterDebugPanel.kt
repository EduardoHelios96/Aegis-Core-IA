package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.AegisDatabase
import com.example.data.local.PreferencesManager
import com.example.data.model.QueryEngineMode
import com.example.domain.agent.IntentRouter
import com.example.domain.ai.CircuitState
import com.example.domain.knowledge.CompressionUtil
import com.example.domain.vector.HudTelemetryTracker
import com.example.domain.vector.HybridVectorEngine
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.GraphiteElevated
import com.example.ui.theme.GuardAmber
import com.example.ui.theme.NeuralEmerald
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.StructuralBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidBlack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Bm25CandidateDebug(
    val title: String,
    val score: Double
)

private data class RouterDebugReport(
    val intentLabel: String,
    val cleanQuery: String,
    val filteredStopwords: List<String>,
    val topCandidates: List<Bm25CandidateDebug>,
    val bestCacheSimilarity: Float,
    val circuitState: CircuitState,
    val circuitRemainingSec: Long,
    val selectedEngineLabel: String
)

/**
 * Sandbox de diagnóstico en seco del `IntentRouter` dentro de `Seguridad`.
 *
 * Permite probar cualquier frase SIN consumir tokens de Gemini ni alterar contadores:
 * - Intención detectada y consulta limpia
 * - Stopwords filtradas
 * - Top 3 candidatos BM25 en Room con score
 * - Mejor similitud en caché semántico local (`semantic_response_cache`)
 * - Estado del `EngineCircuitBreaker` y motor efectivo que se elegiría
 */
@Composable
fun RouterDebugPanel(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var testPhrase by remember { mutableStateOf("¿Qué recuerdas de mí?") }
    var isRunning by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<RouterDebugReport?>(null) }

    AegisCard(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("router_debug_panel"),
        borderColor = AegisCyan.copy(alpha = 0.35f)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .semantics {
                        stateDescription = if (expanded) "Diagnóstico abierto" else "Diagnóstico cerrado"
                    }
                    .testTag("router_debug_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BugReport,
                        contentDescription = null,
                        tint = AegisCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = "DIAGNÓSTICO DEL ENRUTADOR",
                            style = MaterialTheme.typography.labelMedium,
                            color = AegisCyan,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Prueba sin enviar nada · no gasta Gemini",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = TextSecondary
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = testPhrase,
                        onValueChange = { testPhrase = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("router_debug_input"),
                        label = { Text("Frase de prueba") },
                        singleLine = false,
                        maxLines = 2,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AegisCyan,
                            unfocusedBorderColor = StructuralBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )

                    Button(
                        onClick = {
                            if (isRunning || testPhrase.isBlank()) return@Button
                            isRunning = true
                            val query = testPhrase.trim()
                            scope.launch {
                                val result = withContext(Dispatchers.Default) {
                                    runDryDiagnostic(context, query)
                                }
                                report = result
                                isRunning = false
                            }
                        },
                        enabled = !isRunning && testPhrase.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("router_debug_run_button"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AegisCyan,
                            contentColor = VoidBlack
                        )
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isRunning) "Analizando…" else "Simular sin enviar nada")
                    }

                    report?.let { r ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ObsidianSurface,
                            border = BorderStroke(1.dp, StructuralBorder)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                DebugKvLine("Intención:", r.intentLabel, AegisCyan)
                                DebugKvLine("Motor elegido:", r.selectedEngineLabel, NeuralEmerald)
                                DebugKvLine(
                                    "Pausa de Gemini:",
                                    if (r.circuitState == CircuitState.OPEN) "En pausa (${r.circuitRemainingSec} s)" else "Sin pausa",
                                    if (r.circuitState == CircuitState.OPEN) GuardAmber else NeuralEmerald
                                )
                                DebugKvLine(
                                    "Similitud caché:",
                                    String.format(java.util.Locale("es", "ES"), "%.2f (umbral 0,88)", r.bestCacheSimilarity),
                                    if (r.bestCacheSimilarity >= 0.88f) NeuralEmerald else TextSecondary
                                )
                                Text(
                                    text = "Palabras ignoradas: ${
                                        if (r.filteredStopwords.isEmpty()) "ninguna"
                                        else r.filteredStopwords.joinToString(", ")
                                    }",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = TextSecondary
                                )
                                Text(
                                    text = "Consulta limpia: ${r.cleanQuery.ifBlank { "(vacía)" }}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = TextSecondary
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "Fichas que mejor coinciden:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AegisCyan,
                                    fontWeight = FontWeight.Bold
                                )
                                if (r.topCandidates.isEmpty()) {
                                    Text(
                                        text = "• Ninguna ficha coincide lo bastante.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary
                                    )
                                } else {
                                    r.topCandidates.forEachIndexed { idx, cand ->
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = GraphiteElevated
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = "${idx + 1}. ${cand.title}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = TextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Text(
                                                    text = String.format(java.util.Locale("es", "ES"), "%.2f", cand.score),
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                    color = NeuralEmerald
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DebugKvLine(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        Text(
            text = value,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            ),
            color = valueColor
        )
    }
}

private suspend fun runDryDiagnostic(
    context: android.content.Context,
    rawQuery: String
): RouterDebugReport {
    val routed = IntentRouter.route(rawQuery)
    val prefs = PreferencesManager(context)
    val db = AegisDatabase.getInstance(context)

    // Detect stopwords removed by CompressionUtil.tokenize
    val rawWords = CompressionUtil.normalizeText(rawQuery)
        .split(Regex("[^\\p{L}\\p{N}]+"))
        .filter { it.isNotBlank() }
        .distinct()
    val keptTokens = CompressionUtil.tokenize(rawQuery).toSet()
    val filteredStopwords = rawWords.filter { it !in keptTokens }

    // Top 3 BM25 local candidates (pure IO read)
    val topCandidates = withContext(Dispatchers.IO) {
        val all = db.knowledgeDao().getAllArticlesOnce()
        if (all.isEmpty() || keptTokens.isEmpty()) emptyList()
        else {
            val dfCache = keptTokens.associateWith { qt ->
                all.count { e ->
                    val hay = "${e.searchTokens} ${CompressionUtil.normalizeText(e.title)} ${CompressionUtil.normalizeText(e.tagsCsv)}"
                    hay.contains(qt)
                }
            }
            all.map { entity ->
                val score = CompressionUtil.scoreBm25(
                    query = routed.cleanQuery.ifBlank { rawQuery },
                    title = entity.title,
                    tagsCsv = entity.tagsCsv,
                    indexTokens = entity.searchTokens,
                    summary = entity.summary,
                    totalDocs = all.size.coerceAtLeast(1),
                    docFrequencyProvider = { tok -> dfCache[tok] ?: 1 }
                )
                Bm25CandidateDebug(entity.title, score)
            }
                .filter { it.score > 0.0 }
                .sortedByDescending { it.score }
                .take(3)
        }
    }

    // Best semantic cache similarity (read-only hash embedding check)
    val bestSim = withContext(Dispatchers.IO) {
        runCatching {
            val norm = CompressionUtil.normalizeText(rawQuery).trim()
            val qVec = HybridVectorEngine.computeHashedEmbedding(norm)
            val entries = db.semanticCacheDao().getActiveOnce(
                modelId = HybridVectorEngine.HASH_MODEL_ID,
                nowMs = System.currentTimeMillis(),
                limit = 64
            )
            entries.maxOfOrNull { entry ->
                val vec = HybridVectorEngine.decodeVectorBase64(entry.vectorBase64)
                if (vec.isEmpty()) 0f else HybridVectorEngine.cosineSimilarity(qVec, vec)
            } ?: 0f
        }.getOrDefault(0f)
    }

    val telemetry = HudTelemetryTracker.state.value
    val configuredEngine = if (prefs.airGappedMode.value) QueryEngineMode.OFFLINE else prefs.queryEngineMode.value
    val topScore = topCandidates.firstOrNull()?.score ?: 0.0

    val chosenEngine = when {
        prefs.airGappedMode.value -> "Aislado · en tu teléfono"
        configuredEngine == QueryEngineMode.OFFLINE -> "Sin conexión · en tu teléfono"
        routed.type.name != "ENCYCLOPEDIA_QUERY" -> "En tu teléfono"
        bestSim >= 0.88f -> "Respuesta guardada (sin gastar Gemini)"
        configuredEngine == QueryEngineMode.AUTO && topScore >= CompressionUtil.MIN_RELEVANCE_THRESHOLD ->
            "En tu teléfono"
        telemetry.circuitState == CircuitState.OPEN ->
            "Respaldo local o web"
        else -> configuredEngine.label
    }

    return RouterDebugReport(
        intentLabel = routed.type.name,
        cleanQuery = routed.cleanQuery,
        filteredStopwords = filteredStopwords,
        topCandidates = topCandidates,
        bestCacheSimilarity = bestSim,
        circuitState = telemetry.circuitState,
        circuitRemainingSec = telemetry.circuitRemainingSec,
        selectedEngineLabel = chosenEngine
    )
}
