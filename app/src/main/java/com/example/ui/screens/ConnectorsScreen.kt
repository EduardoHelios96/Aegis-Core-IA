package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AuditDecision
import com.example.data.model.AuditLogUi
import com.example.data.model.ConnectorStateUi
import com.example.data.model.ConnectorType
import com.example.data.model.PermissionMode
import com.example.ui.components.AegisCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.DriveBlue
import com.example.ui.theme.GmailCoral
import com.example.ui.theme.GraphiteElevated
import com.example.ui.theme.GuardAmber
import com.example.ui.theme.NeuralEmerald
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.StructuralBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThreatCrimson
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.WhatsAppGreen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class AuditFilter(val label: String) {
    ALL("Todos"),
    ALLOWED("Permitidos"),
    BLOCKED("Bloqueados")
}

@Composable
fun ConnectorsScreen(
    connectors: List<ConnectorStateUi>,
    auditLogs: List<AuditLogUi>,
    onToggleConnected: (ConnectorType, Boolean) -> Unit,
    onChangePermission: (ConnectorType, PermissionMode) -> Unit,
    onTestRead: (ConnectorType) -> Unit,
    onTestWrite: (ConnectorType) -> Unit
) {
    var auditFilter by remember { mutableStateOf(AuditFilter.ALL) }
    val filteredLogs = remember(auditLogs, auditFilter) {
        when (auditFilter) {
            AuditFilter.ALL -> auditLogs
            AuditFilter.ALLOWED -> auditLogs.filter {
                it.decision == AuditDecision.ALLOWED || it.decision == AuditDecision.SANITIZED
            }
            AuditFilter.BLOCKED -> auditLogs.filter {
                it.decision == AuditDecision.BLOCKED || it.decision == AuditDecision.PENDING_HITL
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(AegisCyan.copy(alpha = 0.06f), VoidBlack),
                    endY = 400f
                )
            )
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Conectores y Permisos",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "Menor privilegio enforced en código + Registro de Auditoría",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            // Honest architecture notice
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = AegisCyan.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, AegisCyan.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = AegisCyan,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(18.dp)
                        )
                        Text(
                            text = "Adaptadores OAuth2 / Webhook listos para producción sin claves incrustadas. " +
                                "En este entorno operan sobre un simulador local seguro para validar bloqueos reales.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                }
            }

            items(connectors, key = { it.type.name }) { connector ->
                ConnectorCard(
                    state = connector,
                    onToggleConnected = { onToggleConnected(connector.type, it) },
                    onChangePermission = { onChangePermission(connector.type, it) },
                    onTestRead = { onTestRead(connector.type) },
                    onTestWrite = { onTestWrite(connector.type) }
                )
            }

            // Audit Log header
            item {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = AegisCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Registro de Auditoría (${auditLogs.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AuditFilter.entries.forEach { f ->
                        FilterChip(
                            selected = auditFilter == f,
                            onClick = { auditFilter = f },
                            label = { Text(f.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AegisCyan.copy(alpha = 0.2f),
                                selectedLabelColor = AegisCyan,
                                containerColor = ObsidianSurface,
                                labelColor = TextSecondary
                            )
                        )
                    }
                }
            }

            if (filteredLogs.isEmpty()) {
                item {
                    AegisCard {
                        Text(
                            text = "Sin eventos registrados en esta vista.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }

            items(filteredLogs.take(40), key = { it.id }) { log ->
                AuditLogRow(log)
            }
        }
    }
}

@Composable
private fun ConnectorCard(
    state: ConnectorStateUi,
    onToggleConnected: (Boolean) -> Unit,
    onChangePermission: (PermissionMode) -> Unit,
    onTestRead: () -> Unit,
    onTestWrite: () -> Unit
) {
    val (brandIcon, brandColor) = when (state.type) {
        ConnectorType.WHATSAPP -> Icons.Rounded.Chat to WhatsAppGreen
        ConnectorType.GMAIL -> Icons.Rounded.Email to GmailCoral
        ConnectorType.DRIVE -> Icons.Rounded.Folder to DriveBlue
    }

    val permAccent = when (state.permissionMode) {
        PermissionMode.NONE -> ThreatCrimson
        PermissionMode.READ_ONLY -> GuardAmber
        PermissionMode.WRITE_ONLY -> AegisCyan
        PermissionMode.READ_WRITE -> NeuralEmerald
    }

    AegisCard(
        borderColor = if (state.isConnected) brandColor.copy(alpha = 0.4f) else StructuralBorder
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(brandColor.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = brandIcon,
                            contentDescription = state.type.displayName,
                            tint = brandColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column {
                        Text(
                            text = state.type.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = state.type.protocolHint,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Switch(
                    checked = state.isConnected,
                    onCheckedChange = onToggleConnected,
                    modifier = Modifier.testTag("connector_switch_${state.type.name.lowercase()}"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = VoidBlack,
                        checkedTrackColor = brandColor,
                        uncheckedThumbColor = TextSecondary,
                        uncheckedTrackColor = GraphiteElevated
                    )
                )
            }

            // Status strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(
                    label = if (state.isConnected) "CONECTADO" else "DESCONECTADO",
                    accent = if (state.isConnected) NeuralEmerald else ThreatCrimson
                )
                Text(
                    text = "L:${state.readCount} · E:${state.writeCount} · Bloq:${state.blockedCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }

            // 4-way permission selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "MODO DE PERMISO",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PermissionMode.entries.forEach { mode ->
                        val selected = state.permissionMode == mode
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onChangePermission(mode) }
                                .testTag("perm_${state.type.name.lowercase()}_${mode.name.lowercase()}"),
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) permAccent.copy(alpha = 0.2f) else GraphiteElevated,
                            border = BorderStroke(
                                1.dp,
                                if (selected) permAccent else StructuralBorder
                            )
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode.shortLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) permAccent else TextSecondary,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Code-level enforcement hint
            if (state.permissionMode == PermissionMode.READ_ONLY && state.isConnected) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = GuardAmber,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Solo Lectura: cualquier envío o escritura está bloqueado por código.",
                        style = MaterialTheme.typography.labelSmall,
                        color = GuardAmber
                    )
                }
            }

            // Quick verification actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onTestRead,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, StructuralBorder)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Visibility,
                        contentDescription = null,
                        tint = AegisCyan,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Probar lectura", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                }
                OutlinedButton(
                    onClick = onTestWrite,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, StructuralBorder)
                ) {
                    Icon(
                        imageVector = if (state.permissionMode.allowsWrite()) Icons.Rounded.Edit else Icons.Rounded.Block,
                        contentDescription = null,
                        tint = if (state.permissionMode.allowsWrite()) GuardAmber else ThreatCrimson,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Probar escritura", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                }
            }
        }
    }
}

@Composable
private fun AuditLogRow(log: AuditLogUi) {
    val accent: Color
    val decisionText = log.decision.displayName
    accent = when (log.decision) {
        AuditDecision.ALLOWED -> NeuralEmerald
        AuditDecision.BLOCKED -> ThreatCrimson
        AuditDecision.PENDING_HITL -> GuardAmber
        AuditDecision.SANITIZED -> AegisCyan
    }
    val timeStr = remember(log.timestampMs) {
        SimpleDateFormat("HH:mm:ss", Locale("es", "ES")).format(Date(log.timestampMs))
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 5.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${log.service} · ${log.operation.displayName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = timeStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
                Text(
                    text = "$decisionText — ${log.reason}",
                    style = MaterialTheme.typography.bodySmall,
                    color = accent
                )
                if (log.detail.isNotBlank()) {
                    Text(
                        text = log.detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
