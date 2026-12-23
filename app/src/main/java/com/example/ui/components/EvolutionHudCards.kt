package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ConstitutionRuleUi
import com.example.data.model.EvolutionProposalUi
import com.example.data.model.EvolutionStateUi
import com.example.data.model.ProposalStatus
import com.example.data.model.ReflectionReportUi
import com.example.data.model.ResponseStylePref
import com.example.data.model.TechnicalTonePref
import com.example.data.model.UserTwinProfileUi
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.GraphiteElevated
import com.example.ui.theme.GuardAmber
import com.example.ui.theme.NeuralEmerald
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.StructuralBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThreatCrimson
import com.example.ui.theme.VoidBlack
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun EvolutionStatusCard(
    evolutionState: EvolutionStateUi,
    synapsesCount: Int,
    proposals: List<EvolutionProposalUi>,
    lastReport: ReflectionReportUi?,
    isConsolidating: Boolean,
    onConsolidateMind: () -> Unit,
    onApproveProposal: (String) -> Unit,
    onRejectProposal: (String) -> Unit,
    onRollbackProposal: (String) -> Unit
) {
    var showLog by remember { mutableStateOf(false) }
    var pendingRollback by remember { mutableStateOf<EvolutionProposalUi?>(null) }
    val pendingProposals = remember(proposals) { proposals.filter { it.status == ProposalStatus.PENDING } }
    val approvedRollbackable = remember(proposals) { proposals.filter { it.canRollback }.take(2) }
    val dateFmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }

    AegisCard(
        borderColor = AegisCyan.copy(alpha = 0.55f),
        modifier = Modifier.hudCornerBrackets(color = AegisCyan.copy(alpha = 0.42f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                JarvisCoreOrb(
                    size = 48.dp,
                    state = if (isConsolidating) OrbState.THINKING else OrbState.IDLE,
                    evolutionLevel = evolutionState.level
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = evolutionState.displayRankLabel,
                            style = MaterialTheme.typography.titleMedium,
                            color = AegisCyan,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        StatusPill(
                            label = "${evolutionState.xpTotal} XP",
                            accent = NeuralEmerald,
                            showDot = false
                        )
                    }
                    val nextInfo = buildString {
                        append("Nv. ${evolutionState.level + 1}: faltan ${evolutionState.xpRemainingForNextLevel} XP")
                        evolutionState.nextStage?.let {
                            append(" · Rango ${it.title} (Nv. ${it.minLevel})")
                        } ?: append(" · Prestigio continuo")
                    }
                    Text(
                        text = nextInfo,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            LinearProgressIndicator(
                progress = { evolutionState.progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(50)),
                color = AegisCyan,
                trackColor = GraphiteElevated
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                EvolutionMiniMetric("Fichas nuevas", "${evolutionState.knowledgeCreated}", AegisCyan, Modifier.weight(1f))
                EvolutionMiniMetric("Fusionadas", "${evolutionState.knowledgeMerged}", NeuralEmerald, Modifier.weight(1f))
                EvolutionMiniMetric("Sin conexión", "${evolutionState.offlineHits}", GuardAmber, Modifier.weight(1f))
                EvolutionMiniMetric("Sinapsis", "$synapsesCount", AegisCyan, Modifier.weight(1f))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onConsolidateMind,
                    enabled = !isConsolidating,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("consolidate_mind_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AegisCyan,
                        contentColor = VoidBlack
                    )
                ) {
                    if (isConsolidating) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = VoidBlack
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Consolidando…", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else {
                        Icon(Icons.Rounded.Nightlight, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Consolidar mente", maxLines = 1, fontWeight = FontWeight.Bold)
                    }
                }
                IconButton(
                    onClick = { showLog = !showLog },
                    modifier = Modifier.testTag("toggle_evolution_log_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = if (showLog) "Ocultar historial de evolución" else "Ver historial de evolución",
                        tint = if (showLog) AegisCyan else TextSecondary
                    )
                }
            }

            lastReport?.let { rep ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = NeuralEmerald.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, NeuralEmerald.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Última auto-reflexión",
                                style = MaterialTheme.typography.labelSmall,
                                color = NeuralEmerald,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = rep.modeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                        Text(
                            text = rep.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                }
            }

            if (pendingProposals.isNotEmpty()) {
                Text(
                    text = "PROPUESTAS PENDIENTES DE APROBACIÓN (${pendingProposals.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = GuardAmber,
                    fontWeight = FontWeight.Bold
                )
                pendingProposals.forEach { prop ->
                    val haptic = LocalHapticFeedback.current
                    Surface(
                        modifier = Modifier.animateContentSize(),
                        shape = RoundedCornerShape(12.dp),
                        color = GuardAmber.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, GuardAmber.copy(alpha = 0.45f))
                    ) {
                        Column(
                            modifier = Modifier
                                .animateContentSize()
                                .padding(11.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = GuardAmber, modifier = Modifier.size(15.dp))
                                Text(
                                    text = prop.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                StatusPill(label = prop.kind.label, accent = GuardAmber, showDot = false)
                            }
                            Text(
                                text = prop.rationale,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onApproveProposal(prop.id)
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("approve_proposal_${prop.id}"),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = NeuralEmerald,
                                        contentColor = VoidBlack
                                    )
                                ) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Aprobar", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                                }
                                OutlinedButton(
                                    onClick = { onRejectProposal(prop.id) },
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("reject_proposal_${prop.id}"),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, StructuralBorder)
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Rechazar", color = TextSecondary, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            if (approvedRollbackable.isNotEmpty()) {
                approvedRollbackable.forEach { prop ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Aplicada: ${prop.title}",
                            style = MaterialTheme.typography.labelSmall,
                            color = NeuralEmerald,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { pendingRollback = prop },
                            modifier = Modifier.testTag("rollback_proposal_${prop.id}")
                        ) {
                            Icon(Icons.Rounded.Undo, contentDescription = null, modifier = Modifier.size(14.dp), tint = GuardAmber)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Deshacer", color = GuardAmber, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            AnimatedVisibility(visible = showLog) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "HISTORIAL DE HITOS EVOLUTIVOS",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                    if (evolutionState.evolutionLog.isEmpty()) {
                        Text(
                            text = "Aún no hay hitos. Aprende una ficha o pulsa «Consolidar mente».",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    } else {
                        evolutionState.evolutionLog.take(8).forEach { entry ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${entry.eventLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "+${entry.xpDelta} XP · ${dateFmt.format(Date(entry.timestampMs))}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AegisCyan
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    pendingRollback?.let { prop ->
        ConfirmActionDialog(
            title = "¿Deshacer «${prop.title.take(60)}»?",
            message = "Se revertirá esta mejora aplicada. Podrás volver a aprobarla si reaparece como propuesta.",
            confirmLabel = "Sí, deshacer",
            onConfirm = {
                pendingRollback = null
                onRollbackProposal(prop.id)
            },
            onDismiss = { pendingRollback = null }
        )
    }
}

@Composable
private fun EvolutionMiniMetric(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = GraphiteElevated,
        border = BorderStroke(0.8.dp, StructuralBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, style = MaterialTheme.typography.titleSmall, color = accent, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(label, style = MaterialTheme.typography.labelSmall, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UserTwinCard(
    profile: UserTwinProfileUi,
    onSave: (UserTwinProfileUi) -> Unit,
    onReset: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var draftStyle by remember(profile) { mutableStateOf(profile.stylePreference) }
    var draftTone by remember(profile) { mutableStateOf(profile.tonePreference) }
    var draftLang by remember(profile) { mutableStateOf(profile.preferredLanguage) }
    var draftCode by remember(profile) { mutableStateOf(profile.preferredCodeBlocks) }
    var draftInterests by remember(profile) { mutableStateOf(profile.interests) }
    var draftProjects by remember(profile) { mutableStateOf(profile.activeProjects) }
    var newInterest by remember { mutableStateOf("") }
    var newProject by remember { mutableStateOf("") }
    var showResetConfirm by remember { mutableStateOf(false) }

    AegisCard(borderColor = NeuralEmerald.copy(alpha = 0.42f)) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .semantics {
                        stateDescription = if (expanded) "Perfil abierto" else "Perfil cerrado"
                    }
                    .testTag("user_twin_card_header"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Person, contentDescription = null, tint = NeuralEmerald, modifier = Modifier.size(19.dp))
                    Column {
                        Text(
                            text = "Tu perfil · solo en tu teléfono",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${profile.stylePreference.label} · ${profile.tonePreference.label} · ${profile.preferredLanguage}",
                            style = MaterialTheme.typography.labelSmall,
                            color = NeuralEmerald,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = if (expanded) "Cerrar tu perfil" else "Editar tu perfil",
                    tint = if (expanded) AegisCyan else TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }

            if (!expanded && (profile.interests.isNotEmpty() || profile.activeProjects.isNotEmpty())) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    profile.interests.take(4).forEach { tag ->
                        StatusPill(label = tag, accent = AegisCyan, showDot = false)
                    }
                    profile.activeProjects.take(2).forEach { proj ->
                        StatusPill(label = "Proyecto: $proj", accent = NeuralEmerald, showDot = false)
                    }
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Estilo de respuesta", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        ResponseStylePref.entries.forEach { st ->
                            FilterChip(
                                selected = draftStyle == st,
                                onClick = { draftStyle = st },
                                label = { Text(st.label, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AegisCyan.copy(alpha = 0.2f),
                                    selectedLabelColor = AegisCyan
                                )
                            )
                        }
                    }

                    Text("Tono", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        TechnicalTonePref.entries.forEach { tn ->
                            FilterChip(
                                selected = draftTone == tn,
                                onClick = { draftTone = tn },
                                label = { Text(tn.label, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = NeuralEmerald.copy(alpha = 0.2f),
                                    selectedLabelColor = NeuralEmerald
                                )
                            )
                        }
                    }

                    OutlinedTextField(
                        value = draftLang,
                        onValueChange = { draftLang = it },
                        label = { Text("Idioma preferido") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AegisCyan,
                            unfocusedBorderColor = StructuralBorder
                        )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Preferir bloques de código y pasos",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                        Switch(
                            checked = draftCode,
                            onCheckedChange = { draftCode = it },
                            modifier = Modifier.semantics {
                                contentDescription = "Preferir bloques de código y pasos"
                            },
                            colors = SwitchDefaults.colors(checkedTrackColor = AegisCyan.copy(alpha = 0.4f), checkedThumbColor = AegisCyan)
                        )
                    }

                    // Interests chips editable
                    Text("Intereses aprendidos (pulsa para quitar)", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    if (draftInterests.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            draftInterests.forEach { item ->
                                FilterChip(
                                    selected = true,
                                    onClick = { draftInterests = draftInterests.filterNot { it == item } },
                                    label = { Text("$item ×", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newInterest,
                            onValueChange = { newInterest = it },
                            label = { Text("Nuevo interés") },
                            placeholder = { Text("Ej. fútbol") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        )
                        IconButton(
                            onClick = {
                                val clean = newInterest.trim()
                                if (clean.isNotBlank() && draftInterests.none { it.equals(clean, ignoreCase = true) }) {
                                    draftInterests = draftInterests + clean
                                    newInterest = ""
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Añadir interés", tint = AegisCyan)
                        }
                    }

                    // Active projects editable
                    Text("Proyectos activos (pulsa para quitar)", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    if (draftProjects.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            draftProjects.forEach { proj ->
                                FilterChip(
                                    selected = true,
                                    onClick = { draftProjects = draftProjects.filterNot { it == proj } },
                                    label = { Text("$proj ×", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newProject,
                            onValueChange = { newProject = it },
                            label = { Text("Nuevo proyecto") },
                            placeholder = { Text("Ej. mi tienda") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        )
                        IconButton(
                            onClick = {
                                val clean = newProject.trim()
                                if (clean.isNotBlank() && draftProjects.none { it.equals(clean, ignoreCase = true) }) {
                                    draftProjects = draftProjects + clean
                                    newProject = ""
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Añadir proyecto", tint = NeuralEmerald)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                onSave(
                                    profile.copy(
                                        stylePreference = draftStyle,
                                        tonePreference = draftTone,
                                        preferredLanguage = draftLang,
                                        preferredCodeBlocks = draftCode,
                                        interests = draftInterests,
                                        activeProjects = draftProjects
                                    )
                                )
                                expanded = false
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("save_user_twin_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = NeuralEmerald, contentColor = VoidBlack),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Guardar perfil", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = { showResetConfirm = true },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("reset_user_twin_button"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = ThreatCrimson, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Borrar", color = ThreatCrimson, maxLines = 1)
                        }
                    }
                }
            }
        }
    }

    if (showResetConfirm) {
        ConfirmActionDialog(
            title = "¿Borrar tu perfil aprendido?",
            message = "Se borrarán tu estilo, tono, intereses y proyectos guardados. Tus fichas y recuerdos no se tocan.",
            confirmLabel = "Sí, borrar",
            onConfirm = {
                showResetConfirm = false
                expanded = false
                onReset()
            },
            onDismiss = { showResetConfirm = false }
        )
    }
}

@Composable
fun AegisConstitutionCard(
    rules: List<ConstitutionRuleUi>,
    onAddRule: (String) -> Unit,
    onToggleRule: (ConstitutionRuleUi, Boolean) -> Unit,
    onDeleteCustomRule: (String) -> Unit
) {
    var draftRule by remember { mutableStateOf("") }
    var pendingDeleteRule by remember { mutableStateOf<ConstitutionRuleUi?>(null) }

    AegisCard(
        borderColor = AegisCyan.copy(alpha = 0.65f),
        containerColor = ObsidianSurface
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Gavel, contentDescription = null, tint = AegisCyan, modifier = Modifier.size(20.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "REGLAS QUE AEGIS SIEMPRE RESPETA",
                        style = MaterialTheme.typography.labelMedium,
                        color = AegisCyan,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Van primero en cada respuesta, también con Gemini. Ninguna mejora automática puede cambiarlas.",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
            }

            if (rules.isEmpty()) {
                Text(
                    text = "Aún no hay reglas. Añade la primera abajo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            rules.forEachIndexed { idx, rule ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (rule.isCore) AegisCyan.copy(alpha = 0.08f) else GraphiteElevated,
                    border = BorderStroke(
                        width = 0.8.dp,
                        color = if (rule.isCore) AegisCyan.copy(alpha = 0.45f) else StructuralBorder
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (rule.isCore) Icons.Rounded.Lock else Icons.Rounded.CheckCircle,
                            contentDescription = if (rule.isCore) "Regla base protegida" else "Regla personalizada",
                            tint = if (rule.isCore) AegisCyan else NeuralEmerald,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${idx + 1}. ${rule.text}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        if (rule.isCore) {
                            StatusPill(label = "FIJA", accent = AegisCyan, showDot = false)
                        } else {
                            Switch(
                                checked = rule.isEnabled,
                                onCheckedChange = { onToggleRule(rule, it) },
                                modifier = Modifier.semantics {
                                    contentDescription = "Activar regla: ${rule.text.take(60)}"
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = NeuralEmerald)
                            )
                            IconButton(
                                onClick = { pendingDeleteRule = rule },
                                modifier = Modifier.testTag("delete_constitution_${rule.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Eliminar regla personalizada",
                                    tint = ThreatCrimson,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = draftRule,
                    onValueChange = { draftRule = it },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("constitution_rule_input"),
                    label = { Text("Nueva regla") },
                    placeholder = { Text("Ej. Responde siempre en español", style = MaterialTheme.typography.bodySmall) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AegisCyan,
                        unfocusedBorderColor = StructuralBorder
                    )
                )
                Button(
                    onClick = {
                        val clean = draftRule.trim()
                        if (clean.length >= 6) {
                            onAddRule(clean)
                            draftRule = ""
                        }
                    },
                    enabled = draftRule.trim().length >= 6,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("add_constitution_rule_button"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AegisCyan, contentColor = VoidBlack)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Añadir", maxLines = 1)
                }
            }
        }
    }

    pendingDeleteRule?.let { rule ->
        ConfirmActionDialog(
            title = "¿Borrar esta regla?",
            message = "«${rule.text.take(120)}» dejará de aplicarse. No se puede deshacer.",
            confirmLabel = "Sí, borrar",
            onConfirm = {
                pendingDeleteRule = null
                onDeleteCustomRule(rule.id)
            },
            onDismiss = { pendingDeleteRule = null }
        )
    }
}
