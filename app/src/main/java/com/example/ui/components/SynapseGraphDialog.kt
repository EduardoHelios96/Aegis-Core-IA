package com.example.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.AegisDatabase
import com.example.data.model.KnowledgeArticleUi
import com.example.data.model.KnowledgeSynapseUi
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.GraphiteElevated
import com.example.ui.theme.GuardAmber
import com.example.ui.theme.NeuralEmerald
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.StructuralBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThreatCrimson
import com.example.ui.theme.VoidBlack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Visor modal interactivo del Grafo de Sinapsis para la ficha seleccionada en «Cerebro».
 *
 * Incluye:
 * - Grafo radial en Compose `Canvas` (nodo central + conexiones ponderadas por fuerza).
 * - Lista navegable de fichas conectadas.
 * - Ajuste manual de relevancia (`confidenceScore`) persistido en Room v10 (`Dispatchers.IO`).
 * - Botón para archivar la ficha (`mergedIntoId = -1L`, `reviewed = true`).
 */
@Composable
fun SynapseGraphDialog(
    article: KnowledgeArticleUi,
    allArticles: List<KnowledgeArticleUi>,
    synapses: List<KnowledgeSynapseUi>,
    onDismiss: () -> Unit,
    onSelectRelated: (KnowledgeArticleUi) -> Unit,
    onArticleArchived: () -> Unit,
    onNotify: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val related = remember(article.id, synapses) {
        synapses
            .filter { it.sourceArticleId == article.id }
            .distinctBy { it.targetArticleId }
            .sortedByDescending { it.strength }
            .take(10)
    }

    var relevance by remember(article.id) { mutableFloatStateOf(article.confidenceScore.coerceIn(0.1f, 1.0f)) }
    var isSaving by remember { mutableStateOf(false) }
    var showArchiveConfirm by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .animateContentSize()
                .testTag("synapse_graph_dialog"),
            shape = RoundedCornerShape(20.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, StructuralBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Hub,
                            contentDescription = null,
                            tint = AegisCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "Temas relacionados",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = article.title,
                                style = MaterialTheme.typography.labelSmall,
                                color = AegisCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("synapse_graph_close")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cerrar temas relacionados", tint = TextSecondary)
                    }
                }

                // Radial Canvas graph
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(VoidBlack)
                        .semantics {
                            contentDescription = if (related.isEmpty()) {
                                "Mapa sin temas relacionados todavía"
                            } else {
                                "Mapa con ${related.size} tema(s) relacionado(s) con ${article.title}"
                            }
                        }
                        .padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (related.isEmpty()) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Hub,
                                contentDescription = null,
                                tint = DeepTeal,
                                modifier = Modifier.size(30.dp)
                            )
                            Text(
                                text = "Aún no hay temas relacionados",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                            Text(
                                text = "Pulsa «Consolidar mente» en Cerebro para descubrir enlaces.",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    } else {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            val center = Offset(cx, cy)
                            val orbitRx = size.width * 0.36f
                            val orbitRy = size.height * 0.36f

                            // Background subtle orbit ring
                            drawCircle(
                                color = DeepTeal.copy(alpha = 0.28f),
                                radius = minOf(orbitRx, orbitRy),
                                center = center,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2f)
                            )

                            val count = related.size
                            for (i in 0 until count) {
                                val syn = related[i]
                                val angle = (2.0 * PI * i / count) - (PI / 2.0)
                                val nx = cx + (cos(angle) * orbitRx).toFloat()
                                val ny = cy + (sin(angle) * orbitRy).toFloat()
                                val nodePos = Offset(nx, ny)
                                val weight = syn.strength.coerceIn(0.15f, 1.0f)

                                drawLine(
                                    color = AegisCyan.copy(alpha = 0.25f + weight * 0.6f),
                                    start = center,
                                    end = nodePos,
                                    strokeWidth = 1.4f + weight * 3.0f,
                                    cap = StrokeCap.Round
                                )
                                drawCircle(
                                    color = ObsidianSurface,
                                    radius = 12f + weight * 6f,
                                    center = nodePos
                                )
                                drawCircle(
                                    color = if (weight >= 0.7f) NeuralEmerald else AegisCyan,
                                    radius = 7f + weight * 4f,
                                    center = nodePos
                                )
                            }

                            // Center node (current article)
                            drawCircle(
                                color = AegisCyan.copy(alpha = 0.25f),
                                radius = 26f,
                                center = center
                            )
                            drawCircle(
                                color = AegisCyan,
                                radius = 14f,
                                center = center
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 5f,
                                center = center
                            )
                        }
                    }
                }

                // Connected articles list
                if (related.isNotEmpty()) {
                    Text(
                        text = "Temas conectados (${related.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = AegisCyan,
                        fontWeight = FontWeight.Bold
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 148.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(related, key = { it.id }) { syn ->
                            val pct = (syn.strength * 100).toInt().coerceIn(0, 100)
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(role = Role.Button) {
                                        allArticles.firstOrNull { it.id == syn.targetArticleId }?.let { target ->
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSelectRelated(target)
                                        }
                                    }
                                    .testTag("synapse_dialog_node_${syn.targetArticleId}"),
                                shape = RoundedCornerShape(10.dp),
                                color = GraphiteElevated,
                                border = BorderStroke(0.8.dp, StructuralBorder.copy(alpha = 0.6f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(if (pct >= 70) NeuralEmerald else AegisCyan)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                text = syn.targetTitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (syn.reasonLabel.isNotBlank()) {
                                                Text(
                                                    text = syn.reasonLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = TextSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = "$pct%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (pct >= 70) NeuralEmerald else AegisCyan,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                // Manual relevance slider
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = GraphiteElevated,
                    border = BorderStroke(0.8.dp, StructuralBorder.copy(alpha = 0.55f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Relevancia manual",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${(relevance * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (relevance >= 0.7f) NeuralEmerald else GuardAmber,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Slider(
                            value = relevance,
                            onValueChange = { relevance = it },
                            valueRange = 0.1f..1.0f,
                            colors = SliderDefaults.colors(
                                thumbColor = AegisCyan,
                                activeTrackColor = AegisCyan,
                                inactiveTrackColor = ObsidianSurface
                            ),
                            modifier = Modifier
                                .semantics { contentDescription = "Relevancia de esta ficha" }
                                .testTag("synapse_relevance_slider")
                        )
                    }
                }

                // Actions: Save relevance & Archive article
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (isSaving) return@Button
                            isSaving = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val dao = AegisDatabase.getInstance(context).knowledgeDao()
                                        val existing = dao.getById(article.id) ?: return@runCatching false
                                        dao.update(
                                            existing.copy(
                                                confidenceScore = relevance.coerceIn(0.1f, 1.0f),
                                                reviewed = true,
                                                updatedAtMs = System.currentTimeMillis()
                                            )
                                        )
                                        true
                                    }.getOrDefault(false)
                                }
                                isSaving = false
                                if (ok) {
                                    onNotify("Relevancia actualizada a ${(relevance * 100).toInt()}%.")
                                    onDismiss()
                                } else {
                                    onNotify("No se pudo actualizar la relevancia.")
                                }
                            }
                        },
                        enabled = !isSaving,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("synapse_save_relevance_button"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AegisCyan,
                            contentColor = VoidBlack
                        )
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isSaving) "Guardando…" else "Guardar relevancia", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                    }

                    OutlinedButton(
                        onClick = { showArchiveConfirm = true },
                        enabled = !isSaving,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("synapse_archive_button"),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, ThreatCrimson.copy(alpha = 0.65f))
                    ) {
                        Icon(
                            Icons.Rounded.Archive,
                            contentDescription = null,
                            tint = ThreatCrimson,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Archivar", color = ThreatCrimson, maxLines = 1, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }

    if (showArchiveConfirm) {
        ConfirmActionDialog(
            title = "¿Archivar la ficha «${article.title.take(60)}»?",
            message = "Dejará de aparecer entre tus fichas activas.",
            confirmLabel = "Sí, archivar",
            onConfirm = {
                showArchiveConfirm = false
                if (isSaving) return@ConfirmActionDialog
                isSaving = true
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        runCatching {
                            val dao = AegisDatabase.getInstance(context).knowledgeDao()
                            val existing = dao.getById(article.id) ?: return@runCatching false
                            dao.update(
                                existing.copy(
                                    mergedIntoId = -1L,
                                    reviewed = true,
                                    updatedAtMs = System.currentTimeMillis()
                                )
                            )
                            true
                        }.getOrDefault(false)
                    }
                    isSaving = false
                    if (ok) {
                        onNotify("Ficha archivada correctamente.")
                        onArticleArchived()
                    } else {
                        onNotify("No se pudo archivar la ficha.")
                    }
                }
            },
            onDismiss = { showArchiveConfirm = false }
        )
    }
}
