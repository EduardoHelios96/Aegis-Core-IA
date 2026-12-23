package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.OrbQuality
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.GuardAmber
import com.example.ui.theme.NeuralEmerald
import com.example.ui.theme.ThreatCrimson
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

val LocalOrbQuality = staticCompositionLocalOf { OrbQuality.MEDIUM }

enum class OrbState(val label: String) {
    IDLE("EN ESPERA"),
    LISTENING("ESCUCHANDO"),
    THINKING("PROCESANDO"),
    SPEAKING("HABLANDO"),
    EXECUTING("EJECUTANDO"),
    ERROR("BLOQUEADO")
}

/**
 * Futuristic J.A.R.V.I.S.-inspired holographic turquoise core orb.
 * Adapts animation and draw complexity based on OrbQuality (HIGH, MEDIUM, STATIC).
 * When STATIC, skips rememberInfiniteTransition entirely for zero frame redraws and max battery saving.
 */
@Composable
fun JarvisCoreOrb(
    size: Dp = 44.dp,
    state: OrbState = OrbState.IDLE,
    quality: OrbQuality = LocalOrbQuality.current,
    evolutionLevel: Int = 1,
    modifier: Modifier = Modifier
) {
    val safeLevel = evolutionLevel.coerceAtLeast(1)
    val rankOrder = com.example.data.model.EvolutionStage.forLevel(safeLevel).rankOrder
    val targetPrimary = when {
        state == OrbState.LISTENING -> Color(0xFF00FFE1)
        state == OrbState.THINKING -> NeuralEmerald
        state == OrbState.SPEAKING -> Color(0xFF28FFE8)
        state == OrbState.EXECUTING -> GuardAmber
        state == OrbState.ERROR -> ThreatCrimson
        rankOrder >= 7 -> Color(0xFFA2FFF4) // Singularidad
        rankOrder >= 6 -> Color(0xFF5CFCE8) // Soberano
        rankOrder >= 5 -> Color(0xFF2AF7DF) // Arquitecto
        rankOrder >= 4 -> Color(0xFF1CECD8) // Estratega
        else -> AegisCyan
    }
    val primary by animateColorAsState(
        targetValue = targetPrimary,
        animationSpec = tween(if (quality.isStatic) 120 else 320),
        label = "orb_primary"
    )

    val outerAngle: Float
    val innerAngle: Float
    val pulse: Float

    if (quality.isStatic) {
        // Zero infinite transition allocations or continuous frame invalidations (ECO/STATIC mode)
        outerAngle = 0f
        innerAngle = 360f
        pulse = 0.94f
    } else {
        val factor = quality.speedFactor.coerceAtLeast(1.0f)
        val transition = rememberInfiniteTransition(label = "jarvis_orb_anim")
        val animatedOuter by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = (when (state) {
                        OrbState.THINKING, OrbState.EXECUTING -> 4200
                        OrbState.LISTENING, OrbState.SPEAKING -> 6400
                        OrbState.ERROR -> 12000
                        OrbState.IDLE -> 11000
                    } * factor).roundToInt(),
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "outer_ring_angle"
        )
        val animatedInner by transition.animateFloat(
            initialValue = 360f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = (when (state) {
                        OrbState.THINKING, OrbState.EXECUTING -> 3000
                        OrbState.LISTENING, OrbState.SPEAKING -> 4600
                        else -> 8800
                    } * factor).roundToInt(),
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "inner_ring_angle"
        )
        val animatedPulse by transition.animateFloat(
            initialValue = when (state) {
                OrbState.LISTENING, OrbState.SPEAKING -> 0.78f
                OrbState.THINKING -> 0.72f
                else -> 0.86f
            },
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = (when (state) {
                        OrbState.LISTENING, OrbState.SPEAKING -> 650
                        OrbState.THINKING, OrbState.EXECUTING -> 900
                        OrbState.ERROR -> 520
                        OrbState.IDLE -> 2100
                    } * factor).roundToInt(),
                    easing = FastOutSlowInEasing
                ),
                repeatMode = RepeatMode.Reverse
            ),
            label = "core_pulse"
        )
        outerAngle = animatedOuter
        innerAngle = animatedInner
        pulse = animatedPulse
    }

    Canvas(
        modifier = modifier
            .size(size)
            .semantics {
                contentDescription = "Orbe holográfico Aegis Core Nv.$safeLevel: ${state.label} (${quality.label})"
            }
    ) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val minDim = this.size.minDimension
        val rOuter = minDim * 0.46f
        val rMid = minDim * 0.37f
        val rInner = minDim * 0.25f

        // 1) Ambient holographic glow halo (disabled in STATIC mode)
        if (quality.drawAmbientGlow) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = (if (quality == OrbQuality.HIGH) 0.32f else 0.18f) * pulse),
                        DeepTeal.copy(alpha = (0.10f + rankOrder * 0.025f).coerceAtMost(0.30f) * pulse),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = minDim * 0.50f
                ),
                radius = minDim * 0.50f,
                center = Offset(cx, cy)
            )
        }

        // 2) Radial telemetry ticks (HIGH quality only)
        if (quality.drawTicks) {
            val tickCount = if (minDim >= 120f) 36 else 18
            for (i in 0 until tickCount) {
                val deg = (360f / tickCount) * i
                val rad = Math.toRadians(deg.toDouble())
                val isMajor = i % 3 == 0
                val len = if (isMajor) rOuter * 0.11f else rOuter * 0.055f
                val sx = cx + ((rOuter - len) * cos(rad)).toFloat()
                val sy = cy + ((rOuter - len) * sin(rad)).toFloat()
                val ex = cx + (rOuter * cos(rad)).toFloat()
                val ey = cy + (rOuter * sin(rad)).toFloat()
                drawLine(
                    color = primary.copy(alpha = if (isMajor) 0.65f else 0.25f),
                    start = Offset(sx, sy),
                    end = Offset(ex, ey),
                    strokeWidth = (minDim * (if (isMajor) 0.016f else 0.010f)).coerceAtLeast(1f),
                    cap = StrokeCap.Round
                )
            }
        }

        // 3) Outer counter-rotating HUD arc segments (gains extra arc crown at Level 4+)
        rotate(degrees = outerAngle, pivot = Offset(cx, cy)) {
            val arcRect = Size(rOuter * 1.88f, rOuter * 1.88f)
            val topLeft = Offset(cx - rOuter * 0.94f, cy - rOuter * 0.94f)
            val strokeW = (minDim * 0.030f).coerceAtLeast(1.4f)
            val outerArcs = if (rankOrder >= 4) {
                listOf(0f to 58f, 90f to 58f, 180f to 58f, 270f to 58f)
            } else {
                listOf(0f to 68f, 118f to 76f, 240f to 62f)
            }
            outerArcs.forEach { (start, sweep) ->
                drawArc(
                    color = primary.copy(alpha = 0.85f),
                    startAngle = start,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcRect,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
            }
            // Synaptic orbital nodes unlocked at Rank 2+ (skipped when STATIC for zero clutter)
            if (rankOrder >= 2 && !quality.isStatic) {
                val nodeCount = rankOrder.coerceAtMost(7)
                val nodeR = rOuter * 0.94f
                for (n in 0 until nodeCount) {
                    val a = Math.toRadians((360.0 / nodeCount) * n)
                    val nx = cx + (nodeR * cos(a)).toFloat()
                    val ny = cy + (nodeR * sin(a)).toFloat()
                    drawCircle(
                        color = if (n % 2 == 0) Color.White.copy(alpha = 0.9f) else NeuralEmerald,
                        radius = (minDim * 0.028f).coerceAtLeast(1.5f),
                        center = Offset(nx, ny)
                    )
                }
            }
        }

        // 4) Middle solid thin telemetry ring (dual corona at Level 3+)
        drawCircle(
            color = DeepTeal.copy(alpha = 0.55f),
            radius = rMid,
            center = Offset(cx, cy),
            style = Stroke(width = (minDim * 0.012f).coerceAtLeast(0.9f))
        )
        if (rankOrder >= 3) {
            drawCircle(
                color = primary.copy(alpha = 0.28f),
                radius = rMid * 0.78f,
                center = Offset(cx, cy),
                style = Stroke(width = (minDim * 0.010f).coerceAtLeast(0.8f))
            )
        }

        // 5) Inner counter-rotating precision arcs
        rotate(degrees = innerAngle, pivot = Offset(cx, cy)) {
            val arcRect = Size(rMid * 1.76f, rMid * 1.76f)
            val topLeft = Offset(cx - rMid * 0.88f, cy - rMid * 0.88f)
            val strokeW = (minDim * 0.026f).coerceAtLeast(1.3f)
            listOf(25f to 85f, 160f to 60f, 265f to 55f).forEach { (start, sweep) ->
                drawArc(
                    color = NeuralEmerald.copy(alpha = 0.9f),
                    startAngle = start,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcRect,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
            }
        }

        // 6) Core energy sphere
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.88f * pulse),
                    primary.copy(alpha = 0.92f * pulse),
                    DeepTeal.copy(alpha = 0.55f),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = rInner * pulse
            ),
            radius = rInner * pulse,
            center = Offset(cx, cy)
        )

        // 7) Evolutionary core geometry (Hexagon R1-2 -> Octagon R3 -> Star lattice R4-7)
        val sides = when {
            rankOrder >= 7 -> 12
            rankOrder >= 4 -> 8
            rankOrder >= 3 -> 8
            else -> 6
        }
        val polyR = rInner * 0.64f * pulse
        val polyPath = Path().apply {
            for (i in 0 until sides) {
                val r = if (rankOrder >= 4 && i % 2 == 1) polyR * 0.55f else polyR
                val a = Math.toRadians(((360.0 / sides) * i) - 90.0)
                val x = cx + (r * cos(a)).toFloat()
                val y = cy + (r * sin(a)).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        drawPath(
            path = polyPath,
            color = if (rankOrder >= 6) Color.White.copy(alpha = 0.68f) else Color(0xFF03090C).copy(alpha = 0.45f),
            style = Stroke(width = (minDim * 0.015f).coerceAtLeast(0.8f))
        )

        // 8) Extra bright pulse ring when active (listening / speaking / executing)
        if (state == OrbState.LISTENING || state == OrbState.SPEAKING || state == OrbState.EXECUTING) {
            drawCircle(
                color = primary.copy(alpha = 0.35f * (1.05f - pulse).coerceIn(0.15f, 0.55f)),
                radius = rMid * (0.95f + (1f - pulse) * 0.45f),
                center = Offset(cx, cy),
                style = Stroke(width = (minDim * 0.018f).coerceAtLeast(1f))
            )
        }
    }
}

/**
 * Draws delicate J.A.R.V.I.S. corner HUD brackets around cards or overlays.
 */
fun Modifier.hudCornerBrackets(
    color: Color = AegisCyan.copy(alpha = 0.48f),
    cornerLength: Dp = 10.dp,
    strokeWidth: Dp = 1.4.dp
): Modifier = this.drawBehind {
    val len = cornerLength.toPx()
    val sw = strokeWidth.toPx()
    val w = size.width
    val h = size.height
    // Top-left
    drawLine(color, Offset(0f, 0f), Offset(len, 0f), sw, StrokeCap.Round)
    drawLine(color, Offset(0f, 0f), Offset(0f, len), sw, StrokeCap.Round)
    // Top-right
    drawLine(color, Offset(w, 0f), Offset(w - len, 0f), sw, StrokeCap.Round)
    drawLine(color, Offset(w, 0f), Offset(w, len), sw, StrokeCap.Round)
    // Bottom-left
    drawLine(color, Offset(0f, h), Offset(len, h), sw, StrokeCap.Round)
    drawLine(color, Offset(0f, h), Offset(0f, h - len), sw, StrokeCap.Round)
    // Bottom-right
    drawLine(color, Offset(w, h), Offset(w - len, h), sw, StrokeCap.Round)
    drawLine(color, Offset(w, h), Offset(w, h - len), sw, StrokeCap.Round)
}
