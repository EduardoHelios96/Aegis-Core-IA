package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.PendingPhoneAction
import com.example.data.model.PhoneActionKind
import com.example.data.model.RagTelemetry
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.GraphiteElevated
import com.example.ui.theme.GuardAmber
import com.example.ui.theme.NeuralEmerald
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.StructuralBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidBlack
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Top-center translucent turquoise HUD toast pill.
 * Replaces solid white Material Snackbar so it never covers the chat input or mic button.
 */
@Composable
fun HudToastPill(
    message: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = !message.isNullOrBlank(),
        enter = fadeIn() + slideInVertically { -it },
        exit = fadeOut() + slideOutVertically { -it },
        modifier = modifier
    ) {
        val text = message.orEmpty()
        Surface(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .shadow(
                    elevation = 12.dp,
                    shape = RoundedCornerShape(50),
                    ambientColor = AegisCyan.copy(alpha = 0.35f),
                    spotColor = AegisCyan.copy(alpha = 0.35f)
                )
                .clip(RoundedCornerShape(50))
                .clickable(role = Role.Button, onClick = onDismiss)
                .semantics(mergeDescendants = true) {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = "Aviso: $text. Toca para cerrar."
                }
                .testTag("hud_toast_pill"),
            shape = RoundedCornerShape(50),
            color = Color.Transparent,
            border = BorderStroke(1.dp, AegisCyan.copy(alpha = 0.35f))
        ) {
            Row(
                modifier = Modifier
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                ObsidianSurface.copy(alpha = 0.90f),
                                DeepTeal.copy(alpha = 0.62f),
                                ObsidianSurface.copy(alpha = 0.90f)
                            )
                        )
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(AegisCyan)
                )
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.Medium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Differential Sync Queue (Delta Sync) banner displayed in AgentScreen when ONLINE_GEMINI
 * is active and offline queued tasks are waiting.
 */
@Composable
fun DeltaSyncBanner(
    pendingCount: Int,
    isSyncing: Boolean,
    onProcessNow: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("delta_sync_banner"),
        color = DeepTeal.copy(alpha = 0.24f),
        border = BorderStroke(0.8.dp, AegisCyan.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isSyncing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = AegisCyan
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.CloudSync,
                    contentDescription = null,
                    tint = AegisCyan,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = if (isSyncing) {
                    "Sincronizando tareas pendientes…"
                } else {
                    val word = if (pendingCount == 1) "tarea pendiente" else "tareas pendientes"
                    "Tienes $pendingCount $word"
                },
                style = MaterialTheme.typography.labelMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (!isSyncing) {
                Button(
                    onClick = onProcessNow,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AegisCyan,
                        contentColor = VoidBlack
                    ),
                    modifier = Modifier.testTag("delta_sync_process_button")
                ) {
                    Text(
                        text = "Procesar ahora",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("delta_sync_dismiss_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Ocultar aviso de sincronización",
                        tint = TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

/**
 * Discrete expandable footer telemetry chip showing Hybrid RAG confidence %, source, engine, and latency.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RagCitationTelemetryBar(
    telemetry: RagTelemetry,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val isOnline = telemetry.engineTag.contains("ONLINE", ignoreCase = true) ||
        telemetry.engineTag.contains("GEMINI", ignoreCase = true)
    val accent = when {
        telemetry.confidencePercent >= 78 -> if (isOnline) AegisCyan else NeuralEmerald
        telemetry.confidencePercent >= 50 -> GuardAmber
        else -> TextSecondary
    }
    val dateLabel = remember(telemetry.indexedAtMs) {
        if (telemetry.indexedAtMs > 0L) {
            SimpleDateFormat("dd MMM yyyy · HH:mm", Locale("es", "ES")).format(Date(telemetry.indexedAtMs))
        } else "Tiempo real"
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics {
                    stateDescription = if (expanded) "Fuente visible" else "Fuente oculta"
                }
                .testTag("rag_telemetry_bar"),
            shape = RoundedCornerShape(10.dp),
            color = GraphiteElevated.copy(alpha = 0.72f),
            border = BorderStroke(0.7.dp, accent.copy(alpha = 0.35f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 9.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (isOnline) Icons.Rounded.AutoAwesome else Icons.Rounded.Speed,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(13.dp)
                )
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Confianza ${telemetry.confidencePercent}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "· ${telemetry.sourceLabel.take(24)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "· " + when {
                            telemetry.engineTag.contains("GEMINI", ignoreCase = true) -> "Gemini"
                            telemetry.engineTag.contains("ONLINE", ignoreCase = true) -> "En línea"
                            else -> "En tu teléfono"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1
                    )
                    Text(
                        text = "· tardó ${telemetry.latencyMs} ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = AegisCyan,
                        maxLines = 1
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = ObsidianSurface.copy(alpha = 0.94f),
                border = BorderStroke(0.7.dp, StructuralBorder)
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "FUENTE · $dateLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (telemetry.snippet.isNotBlank()) {
                        Text(
                            text = "«${telemetry.snippet.trim().take(280)}»",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    } else {
                        Text(
                            text = "Respuesta creada al momento, sin una ficha previa que citar.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        }
    }
}

/**
 * Mandatory explicit confirmation card before opening dialer (ACTION_DIAL) or SMS/email drafts (ACTION_SENDTO).
 * Never executes a call or message automatically.
 */
@Composable
fun PhoneActionConfirmationCard(
    action: PendingPhoneAction,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    val accent = when {
        action.resolved && action.approved -> NeuralEmerald
        action.resolved && !action.approved -> TextSecondary
        else -> GuardAmber
    }
    val icon = when (action.kind) {
        PhoneActionKind.PREPARE_DIAL -> Icons.Rounded.Call
        PhoneActionKind.PREPARE_SMS -> Icons.Rounded.Sms
        PhoneActionKind.PREPARE_EMAIL -> Icons.Rounded.Email
        else -> Icons.Rounded.Info
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("phone_action_confirm_card"),
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                Text(
                    text = action.kind.displayName.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = accent,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = action.summary,
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary
            )
            if (action.body.isNotBlank()) {
                Text(
                    text = "Texto: «${action.body}»",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
            Text(
                text = action.warning,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )

            if (action.resolved) {
                Text(
                    text = if (action.approved) "Confirmado. Si se abrió otra app, termina allí." else "Cancelado. No se hizo nada.",
                    style = MaterialTheme.typography.labelMedium,
                    color = accent,
                    fontWeight = FontWeight.Bold
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onConfirm,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("phone_action_confirm_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AegisCyan,
                            contentColor = VoidBlack
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Sí, continuar", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onCancel,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("phone_action_cancel_button"),
                        border = BorderStroke(1.dp, StructuralBorder),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Cancelar", color = TextSecondary, maxLines = 1)
                    }
                }
            }
        }
    }
}

