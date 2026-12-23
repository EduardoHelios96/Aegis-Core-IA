package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.PendingWriteAction
import com.example.data.model.PlanStep
import com.example.data.model.PlanStepStatus
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.GuardAmber
import com.example.ui.theme.NeuralEmerald
import com.example.ui.theme.OnThreatCrimson
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.StructuralBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThreatCrimson

@Composable
fun AegisCard(
    modifier: Modifier = Modifier,
    borderColor: Color = StructuralBorder,
    containerColor: Color = ObsidianSurface,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 2.dp
    ) {
        content()
    }
}

@Composable
fun StatusPill(
    label: String,
    accent: Color,
    showDot: Boolean = true,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (showDot) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

fun parseBoldMarkdown(text: String): AnnotatedString {
    return buildAnnotatedString {
        var cursor = 0
        while (cursor < text.length) {
            val start = text.indexOf("**", cursor)
            if (start == -1) {
                append(text.substring(cursor))
                break
            }
            append(text.substring(cursor, start))
            val end = text.indexOf("**", start + 2)
            if (end == -1) {
                append(text.substring(start))
                break
            }
            pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = TextPrimary))
            append(text.substring(start + 2, end))
            pop()
            cursor = end + 2
        }
    }
}

@Composable
fun ExecutionPlanCard(
    steps: List<PlanStep>,
    defaultExpanded: Boolean = false
) {
    var expanded by remember(steps) { mutableStateOf(defaultExpanded) }
    val completedCount = steps.count { it.status == PlanStepStatus.COMPLETED }
    val hasBlocked = steps.any { it.status == PlanStepStatus.BLOCKED }
    val hasPending = steps.any { it.status == PlanStepStatus.AWAITING_APPROVAL }
    val accent = when {
        hasBlocked -> ThreatCrimson
        hasPending -> GuardAmber
        else -> AegisCyan
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = accent.copy(alpha = 0.06f),
        border = BorderStroke(0.8.dp, accent.copy(alpha = 0.28f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .semantics {
                        stateDescription = if (expanded) "Pasos visibles" else "Pasos ocultos"
                    }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Ver pasos ($completedCount/${steps.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.Medium
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Column(
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    steps.forEach { step ->
                        val (icon, color) = when (step.status) {
                            PlanStepStatus.COMPLETED -> Icons.Rounded.CheckCircle to NeuralEmerald
                            PlanStepStatus.RUNNING -> Icons.Rounded.PlayCircle to AegisCyan
                            PlanStepStatus.PENDING -> Icons.Rounded.HourglassTop to TextSecondary
                            PlanStepStatus.BLOCKED -> Icons.Rounded.Block to ThreatCrimson
                            PlanStepStatus.AWAITING_APPROVAL -> Icons.Rounded.WarningAmber to GuardAmber
                        }
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = when (step.status) {
                                    PlanStepStatus.COMPLETED -> "Paso completado"
                                    PlanStepStatus.RUNNING -> "Paso en curso"
                                    PlanStepStatus.PENDING -> "Paso pendiente"
                                    PlanStepStatus.BLOCKED -> "Paso bloqueado"
                                    PlanStepStatus.AWAITING_APPROVAL -> "Paso esperando tu confirmación"
                                },
                                tint = color,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(15.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "${step.index}. ${step.title}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Text(
                                    text = "${step.toolUsed}${if (step.detail.isNotBlank()) " · ${step.detail}" else ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HitlApprovalCard(
    action: PendingWriteAction,
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    val borderColor = when {
        action.resolved && action.approved -> NeuralEmerald.copy(alpha = 0.5f)
        action.resolved && !action.approved -> ThreatCrimson.copy(alpha = 0.45f)
        else -> GuardAmber.copy(alpha = 0.65f)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.2.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Security,
                    contentDescription = "Confirmación requerida",
                    tint = if (action.resolved) {
                        if (action.approved) NeuralEmerald else ThreatCrimson
                    } else {
                        GuardAmber
                    },
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (action.resolved) {
                        if (action.approved) "APROBADO · ${action.connector.displayName.uppercase()}"
                        else "CANCELADO · ${action.connector.displayName.uppercase()}"
                    } else {
                        "NECESITO TU CONFIRMACIÓN"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (action.resolved) {
                        if (action.approved) NeuralEmerald else ThreatCrimson
                    } else {
                        GuardAmber
                    }
                )
            }

            Text(
                text = "Destino: ${action.target}",
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "Texto exacto: «${action.sanitizedPayload.take(180)}»",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            if (action.piiRedactedCount > 0) {
                StatusPill(
                    label = "${action.piiRedactedCount} dato(s) personal(es) oculto(s)",
                    accent = NeuralEmerald
                )
            }

            if (!action.resolved) {
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onReject,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("hitl_reject_button"),
                        border = BorderStroke(1.dp, ThreatCrimson.copy(alpha = 0.6f))
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            tint = ThreatCrimson,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Cancelar", color = ThreatCrimson)
                    }
                    Button(
                        onClick = onApprove,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("hitl_approve_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NeuralEmerald,
                            contentColor = MaterialTheme.colorScheme.onSecondary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sí, enviar")
                    }
                }
            }
        }
    }
}

/**
 * Confirmación clara y reutilizable antes de acciones sensibles
 * (borrar, archivar, deshacer). Cancelar es siempre la salida segura:
 * tocar fuera o pulsar atrás también cancela.
 */
@Composable
fun ConfirmActionDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurface,
        title = { Text(title, color = TextPrimary) },
        text = { Text(message, color = TextSecondary) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ThreatCrimson,
                    contentColor = OnThreatCrimson
                )
            ) {
                Text(confirmLabel, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = TextSecondary)
            }
        }
    )
}
