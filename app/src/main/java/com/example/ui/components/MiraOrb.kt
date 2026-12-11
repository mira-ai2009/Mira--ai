package com.example.ui.components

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.cos
import kotlin.math.sin

enum class MiraOrbState {
    IDLE,
    LISTENING,
    THINKING,
    STREAMING,
    SPEAKING
}

@Composable
fun MiraOrb(
    orbState: MiraOrbState,
    voiceLevel: Float = 0f,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary

    val transition = rememberInfiniteTransition(label = "mira_orb_transition")

    val rotationSlow by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (orbState) {
                    MiraOrbState.THINKING, MiraOrbState.STREAMING -> 3800
                    MiraOrbState.LISTENING, MiraOrbState.SPEAKING -> 5200
                    MiraOrbState.IDLE -> 11000
                },
                easing = LinearEasing
            )
        ),
        label = "rotation_slow"
    )

    val rotationCounter by transition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (orbState) {
                    MiraOrbState.THINKING -> 2800
                    else -> 8000
                },
                easing = LinearEasing
            )
        ),
        label = "rotation_counter"
    )

    val pulse by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (orbState) {
                    MiraOrbState.THINKING, MiraOrbState.STREAMING -> 900
                    MiraOrbState.LISTENING, MiraOrbState.SPEAKING -> 700
                    MiraOrbState.IDLE -> 2400
                },
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val smoothLevel by animateFloatAsState(
        targetValue = voiceLevel.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = 280f, dampingRatio = 0.65f),
        label = "voice_level"
    )

    val activeAccent = when (orbState) {
        MiraOrbState.LISTENING -> tertiary
        MiraOrbState.SPEAKING -> primary
        MiraOrbState.THINKING -> secondary
        MiraOrbState.STREAMING -> primary
        MiraOrbState.IDLE -> primary
    }

    Canvas(modifier = modifier) {
        val minDim = size.minDimension
        if (size.width <= 1f || size.height <= 1f || minDim <= 1f) {
            return@Canvas
        }
        val center = Offset(size.width / 2f, size.height / 2f)
        val baseRadius = (minDim * 0.30f).coerceAtLeast(1f)
        val dynamicBoost = 1f + (smoothLevel * 0.22f)
        val coreRadius = (baseRadius * pulse * dynamicBoost).coerceAtLeast(1f)
        val haloRadius = (minDim * 0.50f).coerceAtLeast(1f)

        // Outer ambient neural halo
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    activeAccent.copy(alpha = 0.36f + smoothLevel * 0.24f),
                    secondary.copy(alpha = 0.16f),
                    Color.Transparent
                ),
                center = center,
                radius = haloRadius
            ),
            radius = haloRadius,
            center = center
        )

        // Rotating segmented orbital ring 1
        rotate(degrees = rotationSlow, pivot = center) {
            val ringRadius = (minDim * 0.39f * (1f + smoothLevel * 0.08f)).coerceAtLeast(1f)
            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        primary.copy(alpha = 0.9f),
                        secondary.copy(alpha = 0.7f),
                        tertiary.copy(alpha = 0.85f),
                        primary.copy(alpha = 0.9f)
                    ),
                    center = center
                ),
                startAngle = 0f,
                sweepAngle = 220f,
                useCenter = false,
                topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                size = androidx.compose.ui.geometry.Size(ringRadius * 2, ringRadius * 2),
                style = Stroke(width = (minDim * 0.025f).coerceAtLeast(1f), cap = StrokeCap.Round)
            )
        }

        // Counter-rotating subtle energy ring 2
        rotate(degrees = rotationCounter, pivot = center) {
            val ringRadius = (minDim * 0.44f * (1f + smoothLevel * 0.05f)).coerceAtLeast(1f)
            val ringStroke = (minDim * 0.016f).coerceAtLeast(0.8f)
            drawArc(
                color = secondary.copy(alpha = 0.55f),
                startAngle = 40f,
                sweepAngle = 140f,
                useCenter = false,
                topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                size = androidx.compose.ui.geometry.Size(ringRadius * 2, ringRadius * 2),
                style = Stroke(width = ringStroke, cap = StrokeCap.Round)
            )
            drawArc(
                color = tertiary.copy(alpha = 0.50f),
                startAngle = 220f,
                sweepAngle = 110f,
                useCenter = false,
                topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                size = androidx.compose.ui.geometry.Size(ringRadius * 2, ringRadius * 2),
                style = Stroke(width = ringStroke, cap = StrokeCap.Round)
            )
        }

        // Core luminous sphere
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.95f),
                    activeAccent.copy(alpha = 0.95f),
                    secondary.copy(alpha = 0.88f),
                    secondary.copy(alpha = 0.20f)
                ),
                center = Offset(center.x - coreRadius * 0.20f, center.y - coreRadius * 0.20f),
                radius = (coreRadius * 1.2f).coerceAtLeast(1f)
            ),
            radius = coreRadius,
            center = center
        )

        // Stylized glowing futuristic "M" logo in center
        val mWidth = coreRadius * 0.85f
        val mHeight = coreRadius * 0.85f
        val left = center.x - mWidth / 2f
        val right = center.x + mWidth / 2f
        val top = center.y - mHeight / 2f
        val bottom = center.y + mHeight / 2f
        val midY = center.y + mHeight * 0.12f

        val mPath = androidx.compose.ui.graphics.Path().apply {
            moveTo(left, bottom)
            lineTo(left + mWidth * 0.16f, top)
            lineTo(center.x, midY)
            lineTo(right - mWidth * 0.16f, top)
            lineTo(right, bottom)
        }

        // Glow behind M
        drawPath(
            path = mPath,
            color = Color.White.copy(alpha = 0.6f),
            style = Stroke(
                width = coreRadius * 0.32f,
                cap = StrokeCap.Round,
                join = androidx.compose.ui.graphics.StrokeJoin.Round
            )
        )

        // Sharp neon M
        drawPath(
            path = mPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White,
                    Color(0xFF00E5FF),
                    Color(0xFF7C4DFF)
                )
            ),
            style = Stroke(
                width = coreRadius * 0.20f,
                cap = StrokeCap.Round,
                join = androidx.compose.ui.graphics.StrokeJoin.Round
            )
        )

        // Orbiting micro-nodes
        val nodeOrbit = minDim * 0.41f
        for (i in 0 until 4) {
            val angleRad = Math.toRadians((rotationSlow + i * 90.0))
            val nodeCenter = Offset(
                x = center.x + (cos(angleRad) * nodeOrbit).toFloat(),
                y = center.y + (sin(angleRad) * nodeOrbit).toFloat()
            )
            drawCircle(
                color = if (i % 2 == 0) primary else tertiary,
                radius = minDim * 0.024f,
                center = nodeCenter
            )
        }
    }
}
