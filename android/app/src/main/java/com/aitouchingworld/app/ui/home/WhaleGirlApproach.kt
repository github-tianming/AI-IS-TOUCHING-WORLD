package com.aitouchingworld.app.ui.home

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint as ComposePaint
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aitouchingworld.app.ui.theme.DataCyan
import com.aitouchingworld.app.ui.theme.HumanGold
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** Fingertip position inside the whale-girl artwork, as a fraction of its width / height. */
private const val TipU = 0.9831f
private const val TipV = 0.2455f

/** Number of vertical slices used for the swim warp and the materialise mask. */
private const val WarpColumns = 36

private data class GatherParticle(
    val x: Float,
    val y: Float,
    val delay: Float,
    val bit: String,
    val size: Float
)

private fun quadratic(a: Offset, b: Offset, c: Offset, t: Float): Offset {
    val u = 1f - t
    return Offset(
        x = u * u * a.x + 2f * u * t * b.x + t * t * c.x,
        y = u * u * a.y + 2f * u * t * b.y + t * t * c.y
    )
}

/**
 * The whale girl. At rest she is not there at all (only the 0/1 waterfall). While the
 * touch key is held, digits stream in and assemble her column by column from the
 * data-stream side, she swims along an arc with a travelling undulation through
 * hair, skirt and tail, and her fingertip lands on [contact] (the water curtain).
 */
@Composable
internal fun WhaleGirlApproach(
    approach: Float,
    image: ImageBitmap,
    contact: Offset,
    modifier: Modifier = Modifier
) {
    val active = approach > 0.002f
    val clock = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            clock.floatValue += ((now - last) / 1_000_000_000f).coerceAtMost(0.1f)
            last = now
        }
    }
    val glow = remember(image) {
        val glowWidth = 96
        val glowHeight = (96f * image.height / image.width).roundToInt().coerceAtLeast(8)
        Bitmap.createScaledBitmap(image.asAndroidBitmap(), glowWidth, glowHeight, true).asImageBitmap()
    }
    val textPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
        }
    }
    val fontPx = with(LocalDensity.current) { 13.sp.toPx() }
    val particles = remember {
        val random = java.util.Random(77L)
        List(26) {
            GatherParticle(
                x = random.nextFloat(),
                y = random.nextFloat(),
                delay = random.nextFloat() * 0.30f,
                bit = if (random.nextBoolean()) "0" else "1",
                size = 0.75f + random.nextFloat() * 0.9f
            )
        }
    }

    Canvas(modifier) {
        if (approach <= 0.002f) return@Canvas
        val t = clock.floatValue
        val w = size.width
        val h = size.height
        val reveal = (approach / 0.40f).coerceIn(0f, 1f)
        val travel = FastOutSlowInEasing.transform(((approach - 0.10f) / 0.78f).coerceIn(0f, 1f))
        val touch = ((approach - 0.84f) / 0.16f).coerceIn(0f, 1f)
        val alpha = (approach / 0.20f).coerceIn(0f, 1f)

        // At full approach she fills the space left of the curtain, so the whole figure
        // (tail included) stays on screen while the fingertip lands on the contact point.
        val fullW = (contact.x / TipU).coerceAtMost(w * 0.96f)
        val drawW = fullW * (0.50f + 0.50f * travel)
        val drawH = drawW * image.height / image.width
        val start = Offset(w * 0.30f, h * 0.22f)
        val ctrl = Offset(w * 0.48f, h * 0.14f)
        val tip = quadratic(start, ctrl, contact, travel)
        val left = tip.x - TipU * drawW
        val top = tip.y - TipV * drawH
        val sweep = sin(PI.toFloat() * approach)
        val amp = drawH * (0.006f + 0.020f * sweep)
        val dstOffset = IntOffset(left.roundToInt(), top.roundToInt())
        val dstSize = IntSize(drawW.roundToInt(), drawH.roundToInt())
        val native = drawContext.canvas.nativeCanvas

        // Soft cyan bloom behind her, strongest at the moment of contact.
        drawImage(
            image = glow,
            dstOffset = IntOffset((left - drawW * 0.06f).roundToInt(), (top - drawH * 0.04f).roundToInt()),
            dstSize = IntSize((drawW * 1.12f).roundToInt(), (drawH * 1.08f).roundToInt()),
            alpha = (0.40f + 0.30f * touch) * alpha,
            colorFilter = ColorFilter.tint(DataCyan, BlendMode.Modulate),
            blendMode = BlendMode.Plus
        )

        // Body: vertical slices displaced by a travelling wave, so tail, hair and skirt
        // undulate like a swimmer instead of one rigid picture sliding across the screen.
        val bounds = Rect(left - drawW * 0.05f, top - drawH * 0.08f, left + drawW * 1.05f, top + drawH * 1.08f)
        drawContext.canvas.saveLayer(bounds, ComposePaint().apply { this.alpha = alpha })
        for (i in 0 until WarpColumns) {
            val u0 = i / WarpColumns.toFloat()
            val u1 = (i + 1) / WarpColumns.toFloat()
            val weight = (1f - u0).pow(1.3f)
            val phase = 2f * PI.toFloat() * (u0 * 1.15f - t * 1.5f)
            native.save()
            native.clipRect(left + drawW * u0, top - drawH, left + drawW * u1 + 0.6f, top + drawH * 2f)
            native.translate(amp * 0.3f * weight * cos(phase), amp * weight * sin(phase))
            drawImage(image = image, dstOffset = dstOffset, dstSize = dstSize, blendMode = BlendMode.Src)
            native.restore()
        }
        // Materialise column by column from the data-stream side (tail) to the fingertip.
        for (i in 0 until WarpColumns) {
            val u0 = i / WarpColumns.toFloat()
            val a = ((reveal - 0.55f * u0) / 0.35f).coerceIn(0f, 1f)
            drawRect(
                color = Color.Black.copy(alpha = a),
                topLeft = Offset(left + drawW * u0 - 2f, top - drawH * 0.1f),
                size = Size(drawW / WarpColumns + 2f, drawH * 1.3f),
                blendMode = BlendMode.DstIn
            )
        }
        // Her lower edge (the artwork ends at the frame border) dissolves into the
        // stream instead of showing a hard cut.
        val fadeTop = top + drawH * 0.86f
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Black, Color.Transparent),
                startY = fadeTop,
                endY = top + drawH
            ),
            topLeft = Offset(left - drawW * 0.05f, fadeTop),
            size = Size(drawW * 1.10f, top + drawH - fadeTop),
            blendMode = BlendMode.DstIn
        )
        drawContext.canvas.restore()

        // Digits streaming in from the waterfall to assemble her.
        val bodyCenter = Offset(left + drawW * 0.62f, top + drawH * 0.42f)
        for (p in particles) {
            val k = ((approach - p.delay) / 0.34f).coerceIn(0f, 1f)
            if (k <= 0f || k >= 1f) continue
            val e = FastOutSlowInEasing.transform(k)
            textPaint.textSize = fontPx * p.size
            textPaint.color = Color(0xFFD9F4FF).copy(alpha = sin(PI.toFloat() * k) * 0.9f).toArgb()
            native.drawText(
                p.bit,
                p.x * w * 0.8f + (bodyCenter.x - p.x * w * 0.8f) * e,
                p.y * h * 0.55f + (bodyCenter.y - p.y * h * 0.55f) * e,
                textPaint
            )
        }
        // Wake of digits behind her while she swims.
        if (sweep > 0.05f) {
            for (k in 1..14) {
                val lag = k * 0.035f
                val tail = quadratic(start, ctrl, contact, (travel - lag).coerceAtLeast(0f))
                textPaint.textSize = fontPx * (0.8f + (k % 4) * 0.25f)
                textPaint.color = DataCyan.copy(alpha = sweep * (1f - k / 15f) * 0.75f).toArgb()
                native.drawText(
                    if (k % 2 == 0) "0" else "1",
                    tail.x - drawW * (0.45f + 0.22f * (k % 3)),
                    tail.y - drawH * 0.05f + drawH * 0.05f * ((k * 37) % 7 - 3),
                    textPaint
                )
            }
        }
    }
}

/**
 * What the water curtain does when her fingertip lands on it: a thin band of light
 * along the membrane, a warm flare at the contact point and ripples spreading on it.
 */
@Composable
internal fun CurtainContact(
    approach: Float,
    contact: Offset,
    modifier: Modifier = Modifier
) {
    val touch = ((approach - 0.84f) / 0.16f).coerceIn(0f, 1f)
    val active = touch > 0f
    val clock = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            clock.floatValue += ((now - last) / 1_000_000_000f).coerceAtMost(0.1f)
            last = now
        }
    }
    val strokePx = with(LocalDensity.current) { 2.dp.toPx() }

    Canvas(modifier) {
        if (touch <= 0f) return@Canvas
        val t = clock.floatValue
        val bandW = size.width * 0.07f
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, DataCyan.copy(alpha = 0.22f * touch), Color.Transparent)
            ),
            topLeft = Offset(contact.x - bandW / 2f, 0f),
            size = Size(bandW, size.height),
            blendMode = BlendMode.Plus
        )
        val flareR = size.height * 0.085f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    HumanGold.copy(alpha = 0.85f * touch),
                    DataCyan.copy(alpha = 0.35f * touch),
                    Color.Transparent
                ),
                center = contact,
                radius = flareR
            ),
            radius = flareR,
            center = contact,
            blendMode = BlendMode.Plus
        )
        // Ripples on a vertical membrane seen at a slight angle: squashed ovals.
        for (i in 0..2) {
            val phase = (t * 0.9f + i / 3f) % 1f
            val r = size.height * (0.018f + 0.10f * phase)
            drawOval(
                color = lerp(DataCyan, HumanGold, 0.5f).copy(alpha = (1f - phase) * 0.8f * touch),
                topLeft = Offset(contact.x - r * 0.42f, contact.y - r),
                size = Size(r * 0.84f, r * 2f),
                style = Stroke(width = strokePx)
            )
        }
    }
}
