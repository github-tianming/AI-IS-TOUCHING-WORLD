package com.aitouchingworld.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aitouchingworld.app.ui.theme.DataBlue
import com.aitouchingworld.app.ui.theme.DataCyan
import com.aitouchingworld.app.ui.theme.HumanGold
import com.aitouchingworld.app.ui.theme.Ink
import com.aitouchingworld.app.ui.theme.Ivory

/** Size of the touch key; the home page and the capture page both place it at the same spot. */
val TOUCH_KEY_SIZE: Dp = 244.dp

/** Distance of the touch key's centre above the bottom of the screen, matching the home layout. */
val TOUCH_KEY_CENTER_FROM_BOTTOM: Dp = 300.dp

/**
 * The water-ripple touch key face: ripples, glowing ball, golden progress arc and two labels.
 * Shared by the home page and the capture page (where it turns semi-transparent over the
 * camera preview) so that a press held from the home page feels like one and the same button.
 *
 * @param progress golden arc around the ball, 0..1 (hold progress on home, take progress on capture).
 * @param alpha overall opacity; the capture page lowers it so the camera preview shows through.
 */
@Composable
fun TouchKeyVisual(
    progress: Float,
    topLabel: String,
    mainLabel: String,
    modifier: Modifier = Modifier,
    alpha: Float = 1f
) {
    val infinite = rememberInfiniteTransition(label = "water-ripples")
    val ripple by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ripple-phase"
    )
    val glow by infinite.animateFloat(
        initialValue = 0.7f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow-pulse"
    )

    Box(
        modifier = modifier
            .size(TOUCH_KEY_SIZE)
            .alpha(alpha),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension * 0.48f
            for (i in 0..2) {
                val phase = (ripple + i / 3f) % 1f
                val radius = maxR * (0.30f + 0.70f * phase)
                val ringAlpha = (1f - phase) * 0.55f * (0.55f + 0.45f * glow)
                drawCircle(
                    color = DataCyan.copy(alpha = ringAlpha),
                    radius = radius,
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
            drawCircle(
                color = DataCyan.copy(alpha = 0.10f * glow),
                radius = maxR * 0.92f,
                center = center
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFC8F8FF), DataCyan, DataBlue, Color(0xFF0A1B3D)),
                    center = center,
                    radius = maxR * 0.62f
                ),
                radius = maxR * 0.56f,
                center = center
            )
            // Warm human-side glint across the water curtain.
            drawCircle(
                color = HumanGold.copy(alpha = 0.55f + 0.35f * glow),
                radius = maxR * 0.065f,
                center = Offset(center.x + maxR * 0.50f, center.y)
            )
            drawCircle(
                color = Ink.copy(alpha = 0.78f),
                radius = maxR * 0.30f,
                center = center
            )
            if (progress > 0.01f) {
                val ringR = maxR * 0.86f
                drawArc(
                    color = HumanGold,
                    startAngle = -90f,
                    sweepAngle = 360f * progress.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = Offset(center.x - ringR, center.y - ringR),
                    size = Size(ringR * 2f, ringR * 2f),
                    style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = topLabel,
                style = MaterialTheme.typography.labelSmall,
                color = DataCyan.copy(alpha = 0.85f)
            )
            Text(
                text = mainLabel,
                style = if (mainLabel.length <= 2) {
                    MaterialTheme.typography.titleLarge
                } else {
                    MaterialTheme.typography.titleMedium
                },
                color = Ivory
            )
        }
    }
}
