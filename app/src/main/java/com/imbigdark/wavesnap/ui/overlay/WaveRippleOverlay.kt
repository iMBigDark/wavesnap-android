package com.imbigdark.wavesnap.ui.overlay

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.imbigdark.wavesnap.ui.theme.WaveCyan
import com.imbigdark.wavesnap.ui.theme.WaveViolet
import kotlin.math.sin

/**
 * Lightweight GPU-friendly light wave ripple that sweeps cleanly across the frozen screen
 * on trigger, then settles into a subtle hairline breathing glow around the display border
 * so the screenshot content stays completely unobstructed.
 */
@Composable
fun WaveRippleOverlay(
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!enabled) return

    val sweep = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        sweep.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 820, easing = FastOutSlowInEasing),
        )
    }

    val infinite = rememberInfiniteTransition(label = "edgeGlow")
    val pulse by infinite.animateFloat(
        initialValue = 0.22f,
        targetValue = 0.50f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse",
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val progress = sweep.value
        val w = size.width
        val h = size.height

        // 1. Expanding light ripple wave from bottom-center during the first 820 ms
        if (progress < 1f) {
            val maxRadius = kotlin.math.hypot(w, h) * 1.05f
            val radius = maxRadius * progress
            val fade = (1f - progress) * sin(progress * Math.PI).toFloat().coerceAtLeast(0.15f)
            val origin = Offset(w * 0.5f, h * 0.92f)

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.Transparent,
                        WaveCyan.copy(alpha = 0.06f * fade),
                        WaveViolet.copy(alpha = 0.24f * fade),
                        Color.White.copy(alpha = 0.42f * fade),
                        Color.Transparent,
                    ),
                    center = origin,
                    radius = (radius + 60f).coerceAtLeast(1f),
                ),
                radius = radius + 60f,
                center = origin,
            )

            // Crisp luminous leading crest ring
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(WaveCyan, WaveViolet, Color.White, WaveCyan),
                    center = origin,
                ),
                radius = radius,
                center = origin,
                alpha = fade * 0.7f,
                style = Stroke(width = 3.5.dp.toPx()),
            )
        }

        // 2. Subtle hairline border glow so user knows capture mode is active without clutter
        val strokeWidth = 2.dp.toPx()
        val inset = strokeWidth / 2f
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    WaveCyan.copy(alpha = pulse),
                    WaveViolet.copy(alpha = pulse * 0.85f),
                    Color.White.copy(alpha = pulse * 0.5f),
                    WaveCyan.copy(alpha = pulse),
                ),
                start = Offset.Zero,
                end = Offset(w, h),
            ),
            topLeft = Offset(inset, inset),
            size = Size(w - strokeWidth, h - strokeWidth),
            cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx()),
            style = Stroke(width = strokeWidth),
        )
    }
}
