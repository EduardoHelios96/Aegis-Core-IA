package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.local.BackgroundLearningConfig
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.GraphiteElevated
import com.example.ui.theme.GuardAmber
import com.example.ui.theme.NeuralEmerald
import com.example.ui.theme.StructuralBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidBlack
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Shared HUD card placed in both Cerebro (next to EvolutionStatusCard) and
 * Seguridad (next to ResourceGovernorCard).
 * Strictly OFF by default, respects Air-Gap / ECO, and handles optional Android 13+
 * POST_NOTIFICATIONS runtime permission cleanly.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackgroundLearningCard(
    config: BackgroundLearningConfig,
    airGappedMode: Boolean,
    isEcoMode: Boolean,
    isRunning: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onToggleOnlyWifi: (Boolean) -> Unit,
    onTogglePauseLowBattery: (Boolean) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onSelectIntervalHours: (Long) -> Unit,
    onAddFocusTopic: (String) -> Unit,
    onRemoveFocusTopic: (String) -> Unit,
    onRunNow: () -> Unit,
    onToggleSelfLearning: (Boolean) -> Unit = {},
    testTagPrefix: String = "bg_learning"
) {
    val context = LocalContext.current
    var topicDraft by remember { mutableStateOf("") }
    var showAdvanced by remember { mutableStateOf(config.backgroundLearningEnabled) }
    val dateFmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onToggleNotifications(granted)
    }

    val ensureNotificationPermThenToggle: (Boolean) -> Unit = { enable ->
        if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                onToggleNotifications(true)
            } else {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            onToggleNotifications(enable)
        }
    }

    val statusColor = when {
        airGappedMode -> GuardAmber
        config.backgroundLearningEnabled && isEcoMode -> GuardAmber
        config.backgroundLearningEnabled -> NeuralEmerald
        else -> AegisCyan
    }
    val statusBadge = when {
        airGappedMode -> "AISLADO"
        isRunning -> "TRABAJANDO"
        config.backgroundLearningEnabled && isEcoMode -> "PAUSA ECO"
        config.backgroundLearningEnabled -> "CADA ${config.intervalHours} H"
        else -> "APAGADO"
    }

    AegisCard(
        borderColor = if (config.backgroundLearningEnabled && !airGappedMode) {
            NeuralEmerald.copy(alpha = 0.55f)
        } else {
            StructuralBorder
        }
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header row with master ON/OFF toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Autorenew,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Aprendizaje en segundo plano",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StatusPill(label = statusBadge, accent = statusColor, showDot = config.backgroundLearningEnabled)
                            Text(
                                text = if (config.onlyOnWifi) "Solo Wi-Fi" else "Cualquier red",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
                Switch(
                    checked = config.backgroundLearningEnabled,
                    enabled = !airGappedMode,
                    onCheckedChange = { enable ->
                        if (enable && config.notificationsEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) == PackageManager.PERMISSION_GRANTED
                            if (!granted) {
                                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                        onToggleEnabled(enable)
                        if (enable) showAdvanced = true
                    },
                    modifier = Modifier
                        .semantics {
                            contentDescription = "Aprendizaje en segundo plano"
                            if (airGappedMode) stateDescription = "Bloqueado por el modo aislado"
                        }
                        .testTag("${testTagPrefix}_master_switch"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = VoidBlack,
                        checkedTrackColor = NeuralEmerald,
                        uncheckedThumbColor = TextSecondary,
                        uncheckedTrackColor = GraphiteElevated
                    )
                )
            }

            // Last run summary or guidance
            Text(
                text = when {
                    airGappedMode -> "Bloqueado por el modo aislado: no se ejecutará nada en segundo plano."
                    config.backgroundLearningEnabled && isEcoMode -> "En modo ECO se pausa solo para ahorrar batería."
                    config.lastRunMs > 0L && config.lastSummary.isNotBlank() ->
                        "Último ciclo (${dateFmt.format(Date(config.lastRunMs))}): ${config.lastSummary}"
                    else -> "Opcional y apagado por defecto. Si lo activas, Aegis refuerza tu Cerebro de vez en cuando sin que tengas que pedirlo."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (airGappedMode) GuardAmber else TextSecondary
            )

            // Interruptor maestro de auto-aprendizaje
            BgPolicySwitchRow(
                label = "Auto-aprendizaje (correcciones, 👍/👎 y borradores con tu permiso)",
                checked = config.selfLearningEnabled,
                onCheckedChange = onToggleSelfLearning
            )
            if (!config.selfLearningEnabled) {
                Text(
                    text = "Apagado: no aprendo de la conversación ni busco fuera. Lo ya guardado sigue en Cerebro y puedes borrarlo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GuardAmber
                )
            }
            if (config.lastAdjustmentSummary.isNotBlank()) {
                Text(
                    text = "Último ajuste automático: ${config.lastAdjustmentSummary}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }

            // Quick action row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onRunNow,
                    enabled = !isRunning && !airGappedMode && config.selfLearningEnabled,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("${testTagPrefix}_run_now_button"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AegisCyan,
                        contentColor = VoidBlack
                    )
                ) {
                    if (isRunning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = VoidBlack
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Trabajando…", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Aprender ahora", maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
                    }
                }
                TextButton(
                    onClick = { showAdvanced = !showAdvanced },
                    modifier = Modifier.testTag("${testTagPrefix}_options_button")
                ) {
                    Text(
                        text = if (showAdvanced) "Ocultar" else "Opciones",
                        color = AegisCyan,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            AnimatedVisibility(visible = showAdvanced) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Frequency interval selector
                    Text(
                        text = "Cada cuánto",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        BackgroundLearningConfig.SUPPORTED_INTERVALS.forEach { hrs ->
                            FilterChip(
                                selected = config.intervalHours == hrs,
                                onClick = { onSelectIntervalHours(hrs) },
                                label = { Text("Cada $hrs h", style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AegisCyan.copy(alpha = 0.2f),
                                    selectedLabelColor = AegisCyan
                                ),
                                modifier = Modifier.testTag("${testTagPrefix}_interval_${hrs}h")
                            )
                        }
                    }

                    // Policy switches
                    BgPolicySwitchRow(
                        label = "Solo con Wi-Fi (sin datos móviles)",
                        checked = config.onlyOnWifi,
                        onCheckedChange = onToggleOnlyWifi,
                        icon = Icons.Rounded.Wifi
                    )
                    BgPolicySwitchRow(
                        label = "Pausar con batería baja",
                        checked = config.pauseOnLowBattery,
                        onCheckedChange = onTogglePauseLowBattery
                    )
                    BgPolicySwitchRow(
                        label = "Notificación discreta al terminar",
                        checked = config.notificationsEnabled,
                        onCheckedChange = ensureNotificationPermThenToggle,
                        icon = Icons.Rounded.NotificationsActive
                    )

                    // Priority focus topics & GitHub repos
                    Text(
                        text = "Temas prioritarios (o un repositorio de GitHub)",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    if (config.autoFocusTopics.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            config.autoFocusTopics.forEach { topic ->
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = GraphiteElevated,
                                    border = BorderStroke(0.8.dp, AegisCyan.copy(alpha = 0.45f))
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp)
                                    ) {
                                        Text(
                                            text = topic,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        IconButton(
                                            onClick = { onRemoveFocusTopic(topic) }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Quitar $topic",
                                                tint = TextSecondary,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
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
                            value = topicDraft,
                            onValueChange = { topicDraft = it },
                            label = { Text("Tema prioritario") },
                            placeholder = { Text("Ej. astronomía o github.com/usuario/repo", style = MaterialTheme.typography.bodySmall) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("${testTagPrefix}_topic_input"),
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AegisCyan,
                                unfocusedBorderColor = StructuralBorder
                            )
                        )
                        IconButton(
                            onClick = {
                                val clean = topicDraft.trim()
                                if (clean.length >= 2) {
                                    onAddFocusTopic(clean)
                                    topicDraft = ""
                                }
                            },
                            enabled = topicDraft.trim().length >= 2,
                            modifier = Modifier.testTag("${testTagPrefix}_add_topic_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Añadir tema prioritario", tint = AegisCyan)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BgPolicySwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f).padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = if (checked) AegisCyan else TextSecondary, modifier = Modifier.size(16.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.semantics { contentDescription = label },
            colors = SwitchDefaults.colors(
                checkedThumbColor = VoidBlack,
                checkedTrackColor = AegisCyan,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = GraphiteElevated
            )
        )
    }
}
