package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.ai.CircuitState
import com.example.domain.vector.HudTelemetryState
import com.example.domain.vector.HudTelemetryTracker
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.GuardAmber
import com.example.ui.theme.NeuralEmerald
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.StructuralBorderSubtle
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay

/**
 * Mini-barra compacta de telemetría del HUD superior (activable desde Seguridad).
 *
 * Muestra:
 * - Latencia del último motor ejecutado (ej. `55ms`)
 * - RAM aproximada usada por la app (MB)
 * - Ratio de aciertos del caché semántico local (`Caché: 42%`)
 * - Aviso discreto cuando el disyuntor (Circuit Breaker) de Gemini está abierto
 */
@Composable
fun HudTelemetryBar(
    telemetry: HudTelemetryState,
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    var usedRamMb by remember { mutableIntStateOf(HudTelemetryTracker.approxUsedRamMb()) }

    LaunchedEffect(visible) {
        while (visible) {
            usedRamMb = HudTelemetryTracker.approxUsedRamMb()
            delay(3_000L)
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .animateContentSize()
                .testTag("hud_telemetry_bar"),
            shape = RoundedCornerShape(10.dp),
            color = ObsidianSurface.copy(alpha = 0.88f),
            border = BorderStroke(
                width = 1.dp,
                color = if (telemetry.circuitState == CircuitState.OPEN) {
                    GuardAmber.copy(alpha = 0.55f)
                } else {
                    StructuralBorderSubtle
                }
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TelemetryMetric(
                    icon = Icons.Rounded.Speed,
                    description = if (telemetry.lastLatencyMs > 0L) {
                        "Última respuesta en ${telemetry.lastLatencyMs} milisegundos"
                    } else {
                        "Aún sin respuestas medidas"
                    },
                    value = if (telemetry.lastLatencyMs > 0L) "${telemetry.lastLatencyMs} ms" else "—",
                    tint = when {
                        telemetry.lastLatencyMs in 1..250 -> NeuralEmerald
                        telemetry.lastLatencyMs > 1500 -> GuardAmber
                        else -> AegisCyan
                    }
                )

                TelemetryDivider()

                TelemetryMetric(
                    icon = Icons.Rounded.Memory,
                    description = "Memoria usada por la app: $usedRamMb megabytes",
                    value = "$usedRamMb MB",
                    tint = TextSecondary
                )

                TelemetryDivider()

                TelemetryMetric(
                    icon = Icons.Rounded.Bolt,
                    description = "Respuestas reutilizadas de memoria: ${telemetry.cacheHitPercent} por ciento",
                    value = "Memoria: ${telemetry.cacheHitPercent}%",
                    tint = if (telemetry.cacheHits > 0) NeuralEmerald else AegisCyan.copy(alpha = 0.85f)
                )

                if (telemetry.circuitState == CircuitState.OPEN) {
                    TelemetryDivider()
                    TelemetryMetric(
                        icon = Icons.Rounded.WarningAmber,
                        description = "Gemini en pausa, respondiendo en local",
                        value = if (telemetry.circuitRemainingSec > 0L) {
                            "En local ${telemetry.circuitRemainingSec} s"
                        } else {
                            "En local"
                        },
                        tint = GuardAmber.copy(alpha = 0.95f)
                    )
                }
            }
        }
    }
}

@Composable
private fun TelemetryMetric(
    icon: ImageVector,
    value: String,
    tint: Color,
    description: String = value
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.semantics(mergeDescendants = true) {
            contentDescription = description
        }
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(12.dp)
        )
        Spacer(Modifier.width(3.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold
            ),
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TelemetryDivider() {
    Text(
        text = "·",
        style = MaterialTheme.typography.labelSmall,
        color = StructuralBorderSubtle
    )
}
