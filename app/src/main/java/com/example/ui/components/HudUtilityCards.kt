package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.NoteAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.CapabilitiesCardSummary
import com.example.data.model.HarvestProgressSummary
import com.example.data.model.LocalUtilityCardSummary
import com.example.data.model.PendingCustomToolProposal
import com.example.data.model.PendingPermissionChange
import com.example.domain.knowledge.CompressionUtil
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

private val supportedOfflineExtensions = listOf(
    ".txt", ".md", ".csv", ".json", ".html", ".pdf", ".docx", ".xlsx", "IMG"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CapabilitiesHudCard(card: CapabilitiesCardSummary) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("capabilities_hud_card"),
        shape = RoundedCornerShape(14.dp),
        color = DeepTeal.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, AegisCyan.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (card.headerSubtitle.isNotBlank()) {
                Text(
                    text = card.headerSubtitle.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = AegisCyan,
                    fontWeight = FontWeight.Bold
                )
            }
            card.sections.forEachIndexed { idx, sec ->
                val icon = when (sec.iconKey) {
                    "brain" -> Icons.Rounded.MenuBook
                    "tool_forge" -> Icons.Rounded.AutoFixHigh
                    "files" -> Icons.Rounded.AttachFile
                    "connectors" -> Icons.Rounded.Hub
                    "live" -> Icons.Rounded.GraphicEq
                    else -> Icons.Rounded.Build
                }
                val accent = if (sec.isActive) AegisCyan else TextSecondary
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = sec.title,
                            tint = accent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = sec.title,
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            if (sec.statusBadge.isNotBlank()) {
                                StatusPill(
                                    label = sec.statusBadge,
                                    accent = accent,
                                    showDot = false
                                )
                            }
                        }
                        if (sec.iconKey == "files") {
                            Text(
                                text = "Lectura, resumen y guardado directo en Cerebro:",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                supportedOfflineExtensions.forEach { ext ->
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = AegisCyan.copy(alpha = 0.12f),
                                        border = BorderStroke(0.7.dp, AegisCyan.copy(alpha = 0.42f))
                                    ) {
                                        Text(
                                            text = ext,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AegisCyan,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = sec.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                }
                if (idx < card.sections.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.6.dp,
                        color = StructuralBorder.copy(alpha = 0.45f)
                    )
                }
            }
        }
    }
}

@Composable
fun LocalUtilityHudCard(card: LocalUtilityCardSummary) {
    val icon = when (card.toolKind) {
        "NOTES" -> Icons.Rounded.NoteAlt
        "CALCULATOR" -> Icons.Rounded.Calculate
        "CONVERTER" -> Icons.Rounded.SwapHoriz
        "GLOSSARY" -> Icons.Rounded.Translate
        "PERMISSIONS" -> Icons.Rounded.Security
        "CUSTOM_TOOL" -> Icons.Rounded.AutoFixHigh
        else -> Icons.Rounded.Build
    }
    val accent = when (card.toolKind) {
        "PERMISSIONS" -> GuardAmber
        "CALCULATOR", "CONVERTER", "CUSTOM_TOOL" -> NeuralEmerald
        else -> AegisCyan
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("utility_hud_card_${card.toolKind.lowercase()}"),
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = card.title,
                    tint = accent,
                    modifier = Modifier.size(17.dp)
                )
                Text(
                    text = card.title.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = card.primaryValue,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
            if (card.subtitle.isNotBlank()) {
                Text(
                    text = card.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            if (card.bullets.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(ObsidianSurface.copy(alpha = 0.65f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    card.bullets.forEach { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                }
            }
            if (card.disclaimer.isNotBlank()) {
                Text(
                    text = card.disclaimer,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary.copy(alpha = 0.85f)
                )
            }
        }
    }
}

@Composable
fun PermissionEscalationCard(
    pending: PendingPermissionChange,
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("permission_hitl_card"),
        shape = RoundedCornerShape(14.dp),
        color = GuardAmber.copy(alpha = 0.09f),
        border = BorderStroke(1.dp, GuardAmber.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Security,
                    contentDescription = null,
                    tint = GuardAmber,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = when {
                        pending.resolved && pending.approved -> "PERMISO APROBADO"
                        pending.resolved -> "CAMBIO CANCELADO"
                        else -> "CONFIRMACIÓN DE PERMISO SENSIBLE"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        pending.resolved && pending.approved -> NeuralEmerald
                        pending.resolved -> ThreatCrimson
                        else -> GuardAmber
                    },
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = pending.summary,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = pending.warning,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            if (!pending.resolved) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button, onClick = onReject)
                            .testTag("reject_permission_button"),
                        shape = RoundedCornerShape(10.dp),
                        color = GraphiteElevated,
                        border = BorderStroke(1.dp, StructuralBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                tint = ThreatCrimson,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = " Cancelar",
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button, onClick = onApprove)
                            .testTag("approve_permission_button"),
                        shape = RoundedCornerShape(10.dp),
                        color = AegisCyan,
                        border = BorderStroke(1.dp, AegisCyan)
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = VoidBlack,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = " Autorizar",
                                style = MaterialTheme.typography.labelLarge,
                                color = VoidBlack,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HarvestProgressHudCard(progress: HarvestProgressSummary) {
    val fraction = if (progress.totalSteps > 0) {
        (progress.completedSteps.toFloat() / progress.totalSteps.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val accent = when {
        progress.hasError -> ThreatCrimson
        progress.isFinished -> NeuralEmerald
        else -> AegisCyan
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("harvest_progress_hud_card"),
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.09f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.50f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (progress.isFinished) "APRENDIZAJE COMPLETADO" else "APRENDIENDO…",
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    fontWeight = FontWeight.Bold
                )
                StatusPill(
                    label = "${progress.completedSteps}/${progress.totalSteps}",
                    accent = accent,
                    showDot = false
                )
            }
            Text(
                text = progress.topic,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(50)),
                color = accent,
                trackColor = GraphiteElevated
            )
            Text(
                text = progress.currentLabel,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            if (progress.totalOriginalBytes > 0L) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusPill(
                        label = "${progress.ratioPercent}% ahorro",
                        accent = NeuralEmerald,
                        showDot = false
                    )
                    StatusPill(
                        label = "+${progress.addedCount} nuevas · ${progress.mergedCount} fusionadas",
                        accent = AegisCyan,
                        showDot = false
                    )
                }
                Text(
                    text = "${CompressionUtil.formatBytes(progress.totalOriginalBytes)} → ${CompressionUtil.formatBytes(progress.totalCompressedBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
            if (progress.completedTitles.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(ObsidianSurface.copy(alpha = 0.65f))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    progress.completedTitles.takeLast(8).forEach { title ->
                        Text(
                            text = "• $title",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolProposalPreviewCard(
    proposal: PendingCustomToolProposal,
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    val tool = proposal.tool
    val headerAccent = when {
        proposal.resolved && proposal.approved -> NeuralEmerald
        proposal.resolved -> ThreatCrimson
        else -> AegisCyan
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tool_proposal_preview_card"),
        shape = RoundedCornerShape(14.dp),
        color = headerAccent.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, headerAccent.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoFixHigh,
                        contentDescription = null,
                        tint = headerAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = when {
                            proposal.resolved && proposal.approved -> "HERRAMIENTA GUARDADA"
                            proposal.resolved -> "PROPUESTA CANCELADA"
                            else -> "HERRAMIENTA PROPUESTA"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = headerAccent,
                        fontWeight = FontWeight.Bold
                    )
                }
                StatusPill(label = tool.kind.displayName.uppercase(), accent = AegisCyan, showDot = false)
            }

            Text(
                text = tool.name,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
            if (tool.description.isNotBlank()) {
                Text(
                    text = tool.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }

            if (tool.inputs.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    tool.inputs.forEach { field ->
                        val unitStr = if (field.unit.isNotBlank()) " (${field.unit})" else ""
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = ObsidianSurface.copy(alpha = 0.75f),
                            border = BorderStroke(0.7.dp, StructuralBorder)
                        ) {
                            Text(
                                text = "${field.label}$unitStr",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            if (tool.formulaOrRules.isNotBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(ObsidianSurface.copy(alpha = 0.78f))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "REGLA O FÓRMULA",
                        style = MaterialTheme.typography.labelSmall,
                        color = NeuralEmerald
                    )
                    Text(
                        text = tool.formulaOrRules,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary
                    )
                }
            }

            if (tool.checklistItems.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(ObsidianSurface.copy(alpha = 0.78f))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    tool.checklistItems.forEach { item ->
                        Text(
                            text = "• $item",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                }
            }

            if (tool.outputTemplate.isNotBlank()) {
                Text(
                    text = "Resultado: ${tool.outputTemplate}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }

            if (!proposal.resolved) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button, onClick = onReject)
                            .testTag("reject_tool_proposal_button"),
                        shape = RoundedCornerShape(10.dp),
                        color = GraphiteElevated,
                        border = BorderStroke(1.dp, StructuralBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                tint = ThreatCrimson,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = " Cancelar",
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button, onClick = onApprove)
                            .testTag("approve_tool_proposal_button"),
                        shape = RoundedCornerShape(10.dp),
                        color = NeuralEmerald,
                        border = BorderStroke(1.dp, NeuralEmerald)
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = VoidBlack,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = " Guardar herramienta",
                                style = MaterialTheme.typography.labelLarge,
                                color = VoidBlack,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Tarjeta de confirmación de búsqueda online de auto-aprendizaje: lista los
 * temas exactos y exige el «sí» de Eduardo antes de salir a internet.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EvolutionSearchConfirmationCard(
    pending: com.example.data.model.PendingEvolutionSearch,
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    val accent = when {
        pending.resolved && pending.approved -> NeuralEmerald
        pending.resolved -> ThreatCrimson
        else -> GuardAmber
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("evolution_search_confirmation_card"),
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = when {
                    pending.resolved && pending.approved -> "BÚSQUEDA APROBADA"
                    pending.resolved -> "BÚSQUEDA CANCELADA"
                    else -> "¿BUSCO ESTO FUERA?"
                },
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                fontWeight = FontWeight.Bold
            )
            pending.topics.forEachIndexed { idx, topic ->
                val reason = pending.reasons.getOrNull(idx).orEmpty()
                val source = pending.sourceHints.getOrNull(idx).orEmpty()
                Text(
                    text = buildString {
                        append("${idx + 1}. $topic")
                        if (source.isNotBlank()) append(" · $source")
                        if (reason.isNotBlank()) append("\n   $reason")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary
                )
            }
            Text(
                text = pending.warning,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
            if (!pending.resolved) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button, onClick = onReject)
                            .testTag("reject_evolution_search_button"),
                        shape = RoundedCornerShape(10.dp),
                        color = GraphiteElevated,
                        border = BorderStroke(1.dp, StructuralBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                tint = ThreatCrimson,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = " No, no busques",
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button, onClick = onApprove)
                            .testTag("approve_evolution_search_button"),
                        shape = RoundedCornerShape(10.dp),
                        color = NeuralEmerald,
                        border = BorderStroke(1.dp, NeuralEmerald)
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = VoidBlack,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = " Sí, busca",
                                style = MaterialTheme.typography.labelLarge,
                                color = VoidBlack,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}
