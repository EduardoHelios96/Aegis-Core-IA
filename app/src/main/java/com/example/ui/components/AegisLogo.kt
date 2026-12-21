package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.NeuralEmerald
import com.example.ui.theme.ObsidianSurface
import kotlin.math.cos
import kotlin.math.sin

/**
 * Vector geometric logo for Aegis Core:
 * Minimalist hexagonal cyber-shield housing a neural diamond core.
 */
@Composable
fun AegisLogoMark(
    size: Dp = 40.dp,
    animated: Boolean = true,
    modifier: Modifier = Modifier
) {
    val pulse = if (animated) {
        val transition = rememberInfiniteTransition(label = "aegis_pulse")
        val value by transition.animateFloat(
            initialValue = 0.72f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "core_glow"
        )
        value
    } else {
        0.9f
    }

    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = "Logotipo oficial de Aegis Core" }
    ) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val radius = this.size.minDimension * 0.44f

        // Outer hexagonal shield
        val outerHex = Path().apply {
            for (i in 0 until 6) {
                val angle = Math.toRadians((60.0 * i) - 90.0)
                val x = cx + (radius * cos(angle)).toFloat()
                val y = cy + (radius * sin(angle)).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }

        drawPath(
            path = outerHex,
            color = ObsidianSurface
        )

        drawPath(
            path = outerHex,
            brush = Brush.linearGradient(
                colors = listOf(AegisCyan, NeuralEmerald),
                start = Offset(0f, 0f),
                end = Offset(this.size.width, this.size.height)
            ),
            style = Stroke(
                width = this.size.minDimension * 0.068f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        // Inner neural circuit ticks
        val innerR = radius * 0.72f
        for (i in listOf(0, 2, 4)) {
            val angle = Math.toRadians((60.0 * i) - 90.0)
            val startX = cx + (innerR * 0.72f * cos(angle)).toFloat()
            val startY = cy + (innerR * 0.72f * sin(angle)).toFloat()
            val endX = cx + (radius * 0.94f * cos(angle)).toFloat()
            val endY = cy + (radius * 0.94f * sin(angle)).toFloat()
            drawLine(
                color = AegisCyan.copy(alpha = 0.55f),
                start = Offset(startX, startY),
                end = Offset(endX, endY),
                strokeWidth = this.size.minDimension * 0.032f,
                cap = StrokeCap.Round
            )
        }

        // Core ambient glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    NeuralEmerald.copy(alpha = 0.35f * pulse),
                    AegisCyan.copy(alpha = 0.14f * pulse),
                    ObsidianSurface.copy(alpha = 0f)
                ),
                center = Offset(cx, cy),
                radius = radius * 0.85f
            ),
            radius = radius * 0.85f,
            center = Offset(cx, cy)
        )

        // Diamond neural core
        val dH = radius * 0.58f
        val dW = radius * 0.38f
        val diamond = Path().apply {
            moveTo(cx, cy - dH)
            lineTo(cx + dW, cy)
            lineTo(cx, cy + dH)
            lineTo(cx - dW, cy)
            close()
        }
        drawPath(
            path = diamond,
            brush = Brush.verticalGradient(
                colors = listOf(AegisCyan, NeuralEmerald),
                startY = cy - dH,
                endY = cy + dH
            )
        )

        // Crisp center facet
        drawCircle(
            color = ObsidianSurface.copy(alpha = 0.85f),
            radius = radius * 0.11f,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = AegisCyan,
            radius = radius * 0.055f,
            center = Offset(cx, cy)
        )
    }
}
