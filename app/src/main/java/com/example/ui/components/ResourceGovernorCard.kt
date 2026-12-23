package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.GeminiOutputBudget
import com.example.data.model.OrbQuality
import com.example.data.model.ResourceConfig
import com.example.data.model.ResourceProfile
import com.example.data.model.ResourceTelemetry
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
import kotlin.math.roundToInt

/**
 * Turquoise J.A.R.V.I.S. HUD card controlling CPU concurrency, RAM context history,
 * RAG fragment budget, Orb rendering quality, Gemini maxOutputTokens, background/PiP policy,
 * and displaying live RAM / thread / battery / orb telemetry.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ResourceGovernorCard(
    savedConfig: ResourceConfig,
    telemetry: ResourceTelemetry,
    onSelectProfile: (ResourceProfile) -> Unit,
    onUpdateCustom: ((ResourceConfig) -> ResourceConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    val maxThreadsAllowed = minOf(ResourceConfig.MAX_THREADS, telemetry.availableCpuCores.coerceAtLeast(1))
    val profileAccent = when (telemetry.effectiveProfile) {
        ResourceProfile.ECO -> NeuralEmerald
        ResourceProfile.BALANCED -> AegisCyan
        ResourceProfile.TURBO -> GuardAmber
        ResourceProfile.CUSTOM -> AegisCyan
    }

    AegisCard(
        modifier = modifier.hudCornerBrackets(
            color = profileAccent.copy(alpha = 0.42f),
            cornerLength = 10.dp,
            strokeWidth = 1.dp
        ),
        borderColor = profileAccent.copy(alpha = 0.45f)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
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
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = null,
                        tint = profileAccent,
                        modifier = Modifier.size(19.dp)
                    )
                    Text(
                        text = "POTENCIA Y RECURSOS",
                        style = MaterialTheme.typography.labelMedium,
                        color = profileAccent,
                        fontWeight = FontWeight.Bold
                    )
                }
                StatusPill(
                    label = if (telemetry.lowBatteryEcoActive) "ECO AUTOMÁTICO" else telemetry.effectiveProfile.label,
                    accent = if (telemetry.lowBatteryEcoActive) GuardAmber else profileAccent
                )
            }

            // Quick Profile Selector
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ResourceProfile.entries.forEach { profile ->
                    val isSelected = savedConfig.profile == profile
                    val accent = when (profile) {
                        ResourceProfile.ECO -> NeuralEmerald
                        ResourceProfile.BALANCED -> AegisCyan
                        ResourceProfile.TURBO -> GuardAmber
                        ResourceProfile.CUSTOM -> AegisCyan
                    }
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.RadioButton) { onSelectProfile(profile) }
                            .semantics { selected = isSelected }
                            .testTag("resource_profile_${profile.name.lowercase()}"),
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) accent.copy(alpha = 0.20f) else GraphiteElevated,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) accent.copy(alpha = 0.85f) else StructuralBorder
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            if (profile == ResourceProfile.TURBO) {
                                Icon(
                                    imageVector = Icons.Rounded.Bolt,
                                    contentDescription = null,
                                    tint = if (isSelected) accent else TextSecondary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Text(
                                text = profile.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSelected) accent else TextSecondary,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Text(
                text = savedConfig.profile.description,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            // Low Battery Warning Banner
            if (telemetry.lowBatteryEcoActive) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = GuardAmber.copy(alpha = 0.14f),
                    border = BorderStroke(0.8.dp, GuardAmber.copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BatteryAlert,
                            contentDescription = null,
                            tint = GuardAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Batería al ${telemetry.batteryPercent}%: modo ECO activado solo para ahorrar.",
                            style = MaterialTheme.typography.labelSmall,
                            color = GuardAmber
                        )
                    }
                }
            }

            // Live Compact Telemetry Monitor
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = DeepTeal.copy(alpha = 0.14f),
                border = BorderStroke(0.8.dp, StructuralBorder)
            ) {
                Column(
                    modifier = Modifier.padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val ramFraction = if (telemetry.appMaxRamMb > 0L) {
                        (telemetry.appUsedRamMb.toFloat() / telemetry.appMaxRamMb.toFloat()).coerceIn(0f, 1f)
                    } else 0.1f

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TelemetryCell(
                            label = "MEMORIA DE LA APP",
                            value = "${telemetry.appUsedRamMb} MB",
                            sub = "${telemetry.systemFreeRamMb} MB libres",
                            accent = AegisCyan,
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryCell(
                            label = "TAREAS A LA VEZ",
                            value = "${telemetry.activeWorkerLimit}/${telemetry.availableCpuCores}",
                            sub = if (telemetry.backgroundPaused) "Fondo pausado" else "Fondo activo",
                            accent = if (telemetry.backgroundPaused) GuardAmber else NeuralEmerald,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val batAccent = when {
                            telemetry.isCharging -> NeuralEmerald
                            telemetry.batteryPercent <= 20 -> ThreatCrimson
                            else -> TextPrimary
                        }
                        TelemetryCell(
                            label = "BATERÍA",
                            value = "${telemetry.batteryPercent}%",
                            sub = if (telemetry.isCharging) "Cargando" else "En descarga",
                            accent = batAccent,
                            icon = {
                                Icon(
                                    imageVector = if (telemetry.isCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                                    contentDescription = null,
                                    tint = batAccent,
                                    modifier = Modifier.size(13.dp)
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryCell(
                            label = "ANIMACIÓN",
                            value = telemetry.orbQuality.label,
                            sub = "Respuesta ${savedConfig.outputBudget.shortLabel}",
                            accent = profileAccent,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    LinearProgressIndicator(
                        progress = { ramFraction.coerceAtLeast(0.03f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = if (ramFraction > 0.80f) GuardAmber else AegisCyan,
                        trackColor = GraphiteElevated
                    )
                }
            }

            HorizontalDivider(color = StructuralBorder)

            // Fine-grained Custom Sliders (auto-switches profile to CUSTOM)
            Text(
                text = "AJUSTE FINO (PERSONALIZADO)",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )

            // CPU Worker Threads Slider
            LabeledSlider(
                label = "Tareas en segundo plano",
                valueLabel = "${savedConfig.maxWorkerThreads} hilo(s)",
                value = savedConfig.maxWorkerThreads.toFloat(),
                valueRange = ResourceConfig.MIN_THREADS.toFloat()..maxThreadsAllowed.toFloat().coerceAtLeast(1f),
                steps = (maxThreadsAllowed - ResourceConfig.MIN_THREADS - 1).coerceAtLeast(0),
                enabled = maxThreadsAllowed > 1,
                accent = AegisCyan,
                testTag = "slider_worker_threads",
                onValueChange = { v ->
                    onUpdateCustom { it.copy(maxWorkerThreads = v.roundToInt()) }
                }
            )

            // RAM Chat History Slider
            LabeledSlider(
                label = "Mensajes del chat en memoria",
                valueLabel = "${savedConfig.maxHistoryMessages} mensajes",
                value = savedConfig.maxHistoryMessages.toFloat(),
                valueRange = ResourceConfig.MIN_HISTORY.toFloat()..ResourceConfig.MAX_HISTORY.toFloat(),
                steps = 11,
                accent = NeuralEmerald,
                testTag = "slider_history_limit",
                onValueChange = { v ->
                    onUpdateCustom { it.copy(maxHistoryMessages = v.roundToInt()) }
                }
            )

            // RAG Chunks Slider
            LabeledSlider(
                label = "Fichas por consulta",
                valueLabel = "${savedConfig.maxRagChunks} fichas",
                value = savedConfig.maxRagChunks.toFloat(),
                valueRange = ResourceConfig.MIN_RAG_CHUNKS.toFloat()..ResourceConfig.MAX_RAG_CHUNKS.toFloat(),
                steps = 7,
                accent = GuardAmber,
                testTag = "slider_rag_chunks",
                onValueChange = { v ->
                    onUpdateCustom { it.copy(maxRagChunks = v.roundToInt()) }
                }
            )

            // Orb HUD Quality selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Calidad de la animación", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OrbQuality.entries.forEach { q ->
                        FilterChip(
                            selected = savedConfig.orbQuality == q,
                            onClick = { onUpdateCustom { it.copy(orbQuality = q) } },
                            modifier = Modifier.testTag("orb_quality_${q.name.lowercase()}"),
                            label = { Text(q.label) },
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

            // Gemini maxOutputTokens selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Longitud de respuesta de Gemini", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GeminiOutputBudget.entries.forEach { budget ->
                        FilterChip(
                            selected = savedConfig.outputBudget == budget,
                            onClick = { onUpdateCustom { it.copy(outputBudget = budget) } },
                            modifier = Modifier.testTag("gemini_budget_${budget.name.lowercase()}"),
                            label = { Text(budget.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NeuralEmerald.copy(alpha = 0.2f),
                                selectedLabelColor = NeuralEmerald,
                                containerColor = ObsidianSurface,
                                labelColor = TextSecondary
                            )
                        )
                    }
                }
            }

            // Background / PiP toggle
            ResourceToggleRow(
                title = "Tareas en segundo plano",
                desc = "Permite guardar y ordenar fichas con la app minimizada o en ventana flotante.",
                checked = savedConfig.allowBackgroundTasksInPip,
                onCheckedChange = { enabled ->
                    onUpdateCustom { it.copy(allowBackgroundTasksInPip = enabled) }
                },
                testTag = "toggle_allow_bg_pip"
            )

            // Low battery auto-ECO protection toggle
            ResourceToggleRow(
                title = "Protección batería baja (≤ 20%)",
                desc = "Pasa solo a modo ECO si la batería baja y no está cargando.",
                checked = savedConfig.lowBatteryAutoEco,
                onCheckedChange = { enabled ->
                    onUpdateCustom { it.copy(lowBatteryAutoEco = enabled) }
                },
                testTag = "toggle_low_battery_eco"
            )
        }
    }
}

@Composable
private fun TelemetryCell(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    icon: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = ObsidianSurface,
        border = BorderStroke(0.6.dp, StructuralBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (icon != null) {
                    icon()
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Memory,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(12.dp)
                    )
                }
                Text(label, style = MaterialTheme.typography.labelSmall, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(value, style = MaterialTheme.typography.titleSmall, color = accent, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = MaterialTheme.typography.labelSmall, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    accent: Color,
    testTag: String,
    enabled: Boolean = true,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
            Text(valueLabel, style = MaterialTheme.typography.labelMedium, color = accent, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            enabled = enabled,
            modifier = Modifier
                .semantics { contentDescription = label }
                .testTag(testTag),
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = GraphiteElevated
            )
        )
    }
}

@Composable
private fun ResourceToggleRow(
    title: String,
    desc: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodySmall, color = TextPrimary, fontWeight = FontWeight.Medium)
            Text(desc, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier
                .semantics { contentDescription = title }
                .testTag(testTag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = VoidBlack,
                checkedTrackColor = AegisCyan,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = GraphiteElevated
            )
        )
    }
}
