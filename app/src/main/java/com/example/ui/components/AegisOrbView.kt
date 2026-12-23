package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.DriveBlue
import com.example.ui.theme.GuardAmber
import com.example.ui.theme.NeuralEmerald
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Estados visuales reactivos del núcleo de Aegis Core.
 */
enum class AgentState(val contentDescription: String) {
    IDLE("Núcleo Aegis en reposo"),
    LISTENING("Núcleo Aegis escuchando voz"),
    SPEAKING("Núcleo Aegis hablando"),
    THINKING_LOCAL("Núcleo Aegis razonando en local"),
    THINKING_CLOUD("Núcleo Aegis consultando nube"),
    ERROR_DEGRADED("Núcleo Aegis en modo degradado")
}

private const val WAVE_SEGMENT_COUNT = 28
private const val TWO_PI_F = (2.0 * PI).toFloat()

/**
 * Orbe HUD reactivo en tiempo real (60/120 FPS) construido sobre Compose `Canvas`.
 *
 * Optimizado para cero asignaciones por frame dentro de `onDraw`:
 * - Los pinceles de trazo (`Stroke`) y ángulos precalculados se memoizan fuera del draw pass.
 * - El gradiente radial base se cachea con `drawWithCache` y solo se recrea si cambia tamaño o color.
 */
@Composable
fun AegisOrbView(
    state: AgentState,
    modifier: Modifier = Modifier,
    micLevel: Float = 0f,
    size: Dp = 44.dp,
    animationsEnabled: Boolean = true,
    evolutionLevel: Int = 1
) {
    val clampedMic = micLevel.coerceIn(0f, 1f)
    val smoothMic by animateFloatAsState(
        targetValue = if (state == AgentState.LISTENING || state == AgentState.SPEAKING) clampedMic else 0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "orb_mic_level"
    )

    val targetPrimary = when (state) {
        AgentState.IDLE -> AegisCyan
        AgentState.LISTENING -> NeuralEmerald
        AgentState.SPEAKING -> AegisCyan
        AgentState.THINKING_LOCAL -> AegisCyan
        AgentState.THINKING_CLOUD -> DriveBlue
        AgentState.ERROR_DEGRADED -> GuardAmber
    }
    val targetSecondary = when (state) {
        AgentState.IDLE -> DeepTeal
        AgentState.LISTENING -> AegisCyan
        AgentState.SPEAKING -> NeuralEmerald
        AgentState.THINKING_LOCAL -> NeuralEmerald
        AgentState.THINKING_CLOUD -> AegisCyan
        AgentState.ERROR_DEGRADED -> GuardAmber.copy(alpha = 0.55f)
    }

    val primaryColor by animateColorAsState(
        targetValue = targetPrimary,
        animationSpec = tween(durationMillis = 360),
        label = "orb_primary_color"
    )
    val secondaryColor by animateColorAsState(
        targetValue = targetSecondary,
        animationSpec = tween(durationMillis = 360),
        label = "orb_secondary_color"
    )

    val speedFactor = when (state) {
        AgentState.IDLE -> 1f
        AgentState.LISTENING -> 2.1f
        AgentState.SPEAKING -> 1.85f
        AgentState.THINKING_LOCAL -> 2.4f
        AgentState.THINKING_CLOUD -> 3.0f
        AgentState.ERROR_DEGRADED -> 0.85f
    }

    val infinite = rememberInfiniteTransition(label = "aegis_orb_loop")
    val spinDeg by if (animationsEnabled) {
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 5200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orb_spin"
        )
    } else {
        remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    }

    val pulsePhase by if (animationsEnabled) {
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "orb_pulse"
        )
    } else {
        remember { androidx.compose.runtime.mutableFloatStateOf(0.5f) }
    }

    // Pre-allocate strokes & trig lookup table outside Canvas draw loop (0 GC allocs/frame)
    val outerStroke = remember { Stroke(width = 2.6f, cap = StrokeCap.Round) }
    val innerStroke = remember { Stroke(width = 1.9f, cap = StrokeCap.Round) }
    val tickStroke = remember { Stroke(width = 1.6f, cap = StrokeCap.Round) }
    val segCos = remember {
        FloatArray(WAVE_SEGMENT_COUNT) { idx ->
            cos((idx.toFloat() / WAVE_SEGMENT_COUNT) * TWO_PI_F)
        }
    }
    val segSin = remember {
        FloatArray(WAVE_SEGMENT_COUNT) { idx ->
            sin((idx.toFloat() / WAVE_SEGMENT_COUNT) * TWO_PI_F)
        }
    }

    val isThinking = state == AgentState.THINKING_LOCAL || state == AgentState.THINKING_CLOUD
    val isListening = state == AgentState.LISTENING || state == AgentState.SPEAKING
    val isDegraded = state == AgentState.ERROR_DEGRADED
    val rankRings = evolutionLevel.coerceIn(1, 7)

    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = state.contentDescription }
            .drawWithCache {
                val center = Offset(this.size.width * 0.5f, this.size.height * 0.5f)
                val maxRadius = minOf(this.size.width, this.size.height) * 0.5f
                val haloBrush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.42f),
                        secondaryColor.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxRadius
                )
                val coreBrush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.90f),
                        primaryColor.copy(alpha = 0.85f),
                        secondaryColor.copy(alpha = 0.18f)
                    ),
                    center = center,
                    radius = maxRadius * 0.44f
                )
                onDrawBehind {
                    drawCircle(brush = haloBrush, radius = maxRadius, center = center)
                    drawCircle(
                        brush = coreBrush,
                        radius = maxRadius * (0.28f + pulsePhase * 0.05f + smoothMic * 0.14f),
                        center = center
                    )
                }
            }
    ) {
        val cx = this.size.width * 0.5f
        val cy = this.size.height * 0.5f
        val center = Offset(cx, cy)
        val radius = minOf(this.size.width, this.size.height) * 0.48f

        val breathBoost = if (isListening) {
            smoothMic * 0.16f + pulsePhase * 0.04f
        } else if (isThinking) {
            0.05f + pulsePhase * 0.08f
        } else {
            pulsePhase * 0.05f
        }

        val outerR = radius * (0.86f + breathBoost * 0.35f)
        val midR = radius * (0.66f + breathBoost * 0.25f)
        val coreR = radius * (0.26f + smoothMic * 0.14f + pulsePhase * 0.04f)

        // Subtle outer telemetry ring
        drawCircle(
            color = secondaryColor.copy(alpha = if (isDegraded) 0.55f else 0.32f),
            radius = outerR,
            center = center,
            style = tickStroke
        )

        // Rotating primary HUD arcs
        val angleA = (spinDeg * speedFactor) % 360f
        rotate(degrees = angleA, pivot = center) {
            val outerSize = Size(outerR * 2f, outerR * 2f)
            val outerTopLeft = Offset(cx - outerR, cy - outerR)
            val arcSweep = if (isThinking) 108f else if (isDegraded) 52f else 84f
            drawArc(
                color = primaryColor.copy(alpha = 0.92f),
                startAngle = 0f,
                sweepAngle = arcSweep,
                useCenter = false,
                topLeft = outerTopLeft,
                size = outerSize,
                style = outerStroke
            )
            drawArc(
                color = primaryColor.copy(alpha = 0.68f),
                startAngle = 180f,
                sweepAngle = arcSweep,
                useCenter = false,
                topLeft = outerTopLeft,
                size = outerSize,
                style = outerStroke
            )
            if (isThinking) {
                drawArc(
                    color = secondaryColor.copy(alpha = 0.55f),
                    startAngle = 120f,
                    sweepAngle = 40f,
                    useCenter = false,
                    topLeft = outerTopLeft,
                    size = outerSize,
                    style = innerStroke
                )
            }
        }

        // Counter-rotating inner ring
        val angleB = (-spinDeg * (speedFactor * 0.72f)) % 360f
        rotate(degrees = angleB, pivot = center) {
            val innerSize = Size(midR * 2f, midR * 2f)
            val innerTopLeft = Offset(cx - midR, cy - midR)
            drawArc(
                color = secondaryColor.copy(alpha = 0.85f),
                startAngle = 35f,
                sweepAngle = if (isListening) 130f else 92f,
                useCenter = false,
                topLeft = innerTopLeft,
                size = innerSize,
                style = innerStroke
            )
            drawArc(
                color = primaryColor.copy(alpha = 0.52f),
                startAngle = 215f,
                sweepAngle = 72f,
                useCenter = false,
                topLeft = innerTopLeft,
                size = innerSize,
                style = innerStroke
            )
        }

        // Audio-reactive radial equalizer ticks (listening or thinking)
        val baseTickR = radius * 0.56f
        val maxTickAmp = if (isListening) {
            radius * (0.10f + smoothMic * 0.34f)
        } else if (isThinking) {
            radius * (0.08f + pulsePhase * 0.08f)
        } else {
            radius * 0.04f
        }
        val phaseRad = angleA * 0.052f
        val activeTicks = if (isListening || isThinking) WAVE_SEGMENT_COUNT else (rankRings * 4).coerceAtMost(WAVE_SEGMENT_COUNT)
        val step = (WAVE_SEGMENT_COUNT / activeTicks.coerceAtLeast(1)).coerceAtLeast(1)

        var i = 0
        while (i < WAVE_SEGMENT_COUNT) {
            val c = segCos[i]
            val s = segSin[i]
            val harmonic = sin(phaseRad + i * 0.75f).let { if (it < 0f) -it else it }
            val tickLen = maxTickAmp * (0.35f + harmonic * 0.65f)
            val startX = cx + c * baseTickR
            val startY = cy + s * baseTickR
            val endX = cx + c * (baseTickR + tickLen)
            val endY = cy + s * (baseTickR + tickLen)
            drawLine(
                color = if (i % 2 == 0) primaryColor.copy(alpha = if (isListening) 0.88f else 0.42f)
                else secondaryColor.copy(alpha = if (isListening) 0.65f else 0.28f),
                start = Offset(startX, startY),
                end = Offset(endX, endY),
                strokeWidth = if (isListening) 2.2f else 1.4f,
                cap = StrokeCap.Round
            )
            i += step
        }

        // Inner crisp luminous core ring
        drawCircle(
            color = primaryColor.copy(alpha = if (isDegraded) 0.90f else 0.95f),
            radius = coreR,
            center = center,
            style = innerStroke
        )

        // Subtle error indicator cross-pulse when circuit/engine degraded
        if (isDegraded) {
            val d = coreR * 0.55f
            val alpha = 0.5f + pulsePhase * 0.5f
            drawLine(
                color = GuardAmber.copy(alpha = alpha),
                start = Offset(cx - d, cy - d),
                end = Offset(cx + d, cy + d),
                strokeWidth = 2.0f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = GuardAmber.copy(alpha = alpha),
                start = Offset(cx + d, cy - d),
                end = Offset(cx - d, cy + d),
                strokeWidth = 2.0f,
                cap = StrokeCap.Round
            )
        }
    }
}
