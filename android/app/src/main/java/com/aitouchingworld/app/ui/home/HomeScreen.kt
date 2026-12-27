package com.aitouchingworld.app.ui.home

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.aitouchingworld.app.R
import com.aitouchingworld.app.ui.AppUiState
import com.aitouchingworld.app.ui.theme.DataBlue
import com.aitouchingworld.app.ui.theme.DataCyan
import com.aitouchingworld.app.ui.theme.GlassCardBorder
import com.aitouchingworld.app.ui.theme.HumanGold
import com.aitouchingworld.app.ui.theme.Ink
import com.aitouchingworld.app.ui.theme.Ink2
import com.aitouchingworld.app.ui.theme.Ivory
import com.aitouchingworld.app.ui.theme.Muted
import com.aitouchingworld.app.ui.theme.SuccessGreen
import kotlinx.coroutines.delay

private data class RainColumn(
    val xFrac: Float,
    val speed: Float,
    val offset: Float,
    val trail: Int,
    val seed: Int,
    val alpha: Float
)

@Composable
fun HomeScreen(
    state: AppUiState,
    onOpenModel: () -> Unit,
    onOpenSensors: () -> Unit,
    onOpenCapabilities: () -> Unit,
    onOpenMemory: () -> Unit,
    onLongPress: () -> Unit,
    onResume: () -> Unit
) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onResume() }

    var hint by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(hint) {
        if (hint != null) {
            delay(2600)
            hint = null
        }
    }

    // "Ready" means the model is configured and camera + microphone are granted:
    // then the four-step setup checklist collapses into a slim drawer handle.
    val readinessComplete = state.settings.configured && state.permissions.canCapture
    var userToggled by rememberSaveable { mutableStateOf(false) }
    var userExpanded by rememberSaveable { mutableStateOf(false) }
    val drawerExpanded = if (userToggled) userExpanded else !readinessComplete
    LaunchedEffect(readinessComplete) { userToggled = false }

    // The drawer sits near the bottom of the page; whenever it is expanded (either
    // automatically because setup is incomplete, or because the user opened it by hand)
    // scroll the four readiness cards into view. When setup is complete it stays
    // collapsed and this effect does nothing.
    val scrollState = rememberScrollState()
    LaunchedEffect(drawerExpanded) {
        if (drawerExpanded) {
            delay(220)
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    // 0 = nothing but the data waterfall, 1 = the whale girl's fingertip touches the curtain.
    var pressing by remember { mutableStateOf(false) }
    val approach by animateFloatAsState(
        targetValue = if (pressing) 1f else 0f,
        animationSpec = tween(durationMillis = if (pressing) 950 else 480, easing = FastOutSlowInEasing),
        label = "whale-approach"
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()
        val touchTopGap = (maxHeight * 0.34f).coerceIn(140.dp, 340.dp)
        val whaleImage = ImageBitmap.imageResource(R.drawable.whale_girl)
        // Where her fingertip meets the water curtain: a point of the backdrop image
        // (1080x1912, drawn with ContentScale.Crop + TopCenter) mapped to the screen.
        val backdropScale = max(widthPx / 1080f, heightPx / 1912f)
        val contactPoint = Offset(
            x = (widthPx - 1080f * backdropScale) / 2f + 655f * backdropScale,
            y = 600f * backdropScale
        )

        // 1) Right-side warm human hand + central water curtain backdrop.
        Image(
            painter = painterResource(R.drawable.home_backdrop),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize()
        )

        // 2) Deep-blue scrim on the whale-girl (left) side: keeps the scene blue and
        //    gives the 0/1 waterfall a dark surface to read against. No green cast.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to Color(0xFF04122B).copy(alpha = 0.55f),
                        0.42f to Color(0xFF04122B).copy(alpha = 0.28f),
                        0.70f to Color.Transparent
                    )
                )
        )

        // 3) Animated waterfall of green 0/1 digits on the whale-girl side.
        BinaryRain(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth(0.72f)
                .fillMaxHeight()
        )

        // 4) The whale girl: absent at rest (nothing but digits); while the touch key is
        //    held she gathers out of the 0/1 stream, swims over undulating and touches
        //    the water curtain with her fingertip.
        WhaleGirlApproach(
            approach = approach,
            image = whaleImage,
            contact = contactPoint,
            modifier = Modifier.fillMaxSize()
        )

        // 5) Curtain reaction where her fingertip lands: light band, flare and ripples.
        //    No digit layer is drawn in front of her: the green 0/1 stream stays behind
        //    the character, so no green lands on her.
        CurtainContact(
            approach = approach,
            contact = contactPoint,
            modifier = Modifier.fillMaxSize()
        )

        // 6) Top and bottom scrims for copy legibility.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Ink.copy(alpha = 0.78f),
                            0.16f to Ink.copy(alpha = 0.36f),
                            0.30f to Color.Transparent,
                            0.52f to Color.Transparent,
                            0.68f to Ink.copy(alpha = 0.60f),
                            0.82f to Ink.copy(alpha = 0.92f),
                            1.0f to Ink.copy(alpha = 0.98f)
                        )
                    )
                )
        )

        // 8) Foreground: header on top, thumb-reachable touch key, collapsible readiness drawer.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "01 // AI-IS-TOUCHING-WORLD",
                    style = MaterialTheme.typography.labelMedium,
                    color = DataCyan
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "AI 正在触碰世界",
                    style = MaterialTheme.typography.displayLarge,
                    color = Ivory
                )
                Spacer(Modifier.height(8.dp))
                SurfacePill(text = "无服务端 · 数据只在本机", color = DataCyan)
            }

            Spacer(Modifier.height(touchTopGap))

            WaterRippleKey(
                configured = state.settings.configured,
                pressed = pressing,
                onPressedChange = { pressing = it },
                onLongPress = {
                    hint = null
                    onLongPress()
                },
                onShortPress = {
                    hint = "短按不会启动相机。按住约 1 秒，鲸鱼娘才会游出来触碰世界。"
                }
            )

            if (hint != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = hint.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = HumanGold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Ink2.copy(alpha = 0.86f))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }

            Spacer(Modifier.height(14.dp))

            ReadinessDrawer(
                state = state,
                ready = readinessComplete,
                expanded = drawerExpanded,
                onToggle = {
                    userToggled = true
                    userExpanded = !drawerExpanded
                },
                onOpenModel = onOpenModel,
                onOpenSensors = onOpenSensors,
                onOpenCapabilities = onOpenCapabilities,
                onOpenMemory = onOpenMemory
            )

            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun BinaryRain(
    modifier: Modifier = Modifier,
    columnCount: Int = 34,
    fontSize: TextUnit = 12.sp,
    speedScale: Float = 1f,
    alphaScale: Float = 1f,
    seed: Long = 20261227L
) {
    val clock = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            clock.floatValue += ((now - last) / 1_000_000_000f).coerceAtMost(0.1f)
            last = now
        }
    }
    val columns = remember(columnCount, seed) {
        val random = java.util.Random(seed)
        List(columnCount) { index ->
            RainColumn(
                xFrac = (index + 0.5f + (random.nextFloat() - 0.5f) * 0.4f) / columnCount.toFloat(),
                speed = 0.10f + random.nextFloat() * 0.26f,
                offset = random.nextFloat(),
                trail = 7 + random.nextInt(11),
                seed = random.nextInt(100000),
                alpha = 0.5f + random.nextFloat() * 0.5f
            )
        }
    }
    val fontSizePx = with(LocalDensity.current) { fontSize.toPx() }
    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
        }
    }
    val headColor = Color(0xFFD9FFE8)
    val bodyColor = Color(0xFF38F58F)

    Canvas(modifier = modifier) {
        val t = clock.floatValue
        paint.textSize = fontSizePx
        val native = drawContext.canvas.nativeCanvas
        val width = size.width
        val height = size.height
        val step = fontSizePx * 1.14f
        val rows = (height / step).toInt() + 2
        val tick = (t * 1.8f).toInt()
        for (column in columns) {
            val x = column.xFrac * width
            val edgeFade = ((1f - column.xFrac) / 0.34f).coerceIn(0f, 1f)
            val cycle = rows + column.trail
            val head = (column.offset * cycle + t * column.speed * speedScale * rows) % cycle
            for (k in 0 until column.trail) {
                val rowF = head - k
                if (rowF < 0f) continue
                val row = rowF.toInt()
                if (row >= rows) continue
                val fall = 1f - k.toFloat() / column.trail
                val alpha = (if (k == 0) 1f else fall * fall * 0.9f) * column.alpha * edgeFade * alphaScale
                val bit = (row * 31 + column.seed * 7 + tick * 13 + (row shr 1) * tick) and 1
                val glyph = if (bit == 0) "0" else "1"
                paint.color = (if (k == 0) headColor else bodyColor).copy(alpha = alpha.coerceIn(0f, 1f)).toArgb()
                native.drawText(glyph, x, (row + 1) * step, paint)
            }
        }
    }
}

@Composable
private fun SurfacePill(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(text = text, style = MaterialTheme.typography.labelSmall, color = color)
    }
}

@Composable
private fun ReadinessDrawer(
    state: AppUiState,
    ready: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenModel: () -> Unit,
    onOpenSensors: () -> Unit,
    onOpenCapabilities: () -> Unit,
    onOpenMemory: () -> Unit
) {
    val handleShape = RoundedCornerShape(16.dp)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(handleShape)
                .background(Ink2.copy(alpha = 0.78f))
                .border(1.dp, GlassCardBorder, handleShape)
                .clickable(onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .semantics {
                    contentDescription = if (expanded) "收起四步就绪配置" else "展开四步就绪配置"
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (ready) SuccessGreen else HumanGold)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = when {
                    expanded -> "四步就绪 · READINESS"
                    ready -> "配置已就绪 · 四步就绪"
                    else -> "四步就绪 · 待配置"
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (ready) SuccessGreen else HumanGold,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (expanded) "收起" else "展开",
                style = MaterialTheme.typography.labelSmall,
                color = Muted
            )
            Spacer(Modifier.width(2.dp))
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = Muted,
                modifier = Modifier.size(20.dp)
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(240)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(200)) + fadeOut(tween(140))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ReadinessCard(
                    index = "01",
                    title = "模型",
                    status = if (state.settings.configured) "已就绪 · ${state.settings.model}" else "未配置",
                    detail = if (state.settings.configured) {
                        buildString {
                            append(state.settings.apiUrl)
                            if (state.settings.audioConfigured) {
                                append("\n声音分析 · ${state.settings.audioModel} · ${state.settings.audioApiUrl}")
                            }
                        }
                    } else {
                        "填写 API URL、API Key 与模型名（仅本机加密保存）"
                    },
                    accent = if (state.settings.configured) SuccessGreen else HumanGold,
                    onClick = onOpenModel
                )
                ReadinessCard(
                    index = "02",
                    title = "感官",
                    status = if (state.sensors.isEmpty()) "未检测到硬件传感器" else "检测到 ${state.sensors.size} 个传感器",
                    detail = state.permissions.captureLabel + " · " + state.permissions.locationLabel,
                    accent = DataCyan,
                    onClick = onOpenSensors
                )
                ReadinessCard(
                    index = "03",
                    title = "能力",
                    status = when {
                        state.scanning && state.scanResult == null -> "正在扫描已安装应用…"
                        else -> "${state.connectedToolCount} 个 MCP 工具 · ${state.aiAssistantCount} 个 AI 助手"
                    },
                    detail = buildString {
                        val builtIns = state.scanResult?.builtInEntries?.size ?: 0
                        append("内置 Android 入口 $builtIns 个")
                        append(" · 服务器 ${state.servers.size} 个")
                        state.scanError?.let { append(" · 扫描异常：$it") }
                    },
                    accent = DataBlue,
                    onClick = onOpenCapabilities
                )
                ReadinessCard(
                    index = "04",
                    title = "记忆",
                    status = "${state.memoryCount} 条本地记忆",
                    detail = if (state.memoryCount == 0) {
                        "还没有选择记录；每次触碰都会让偏好更贴近你"
                    } else {
                        "仅保存文字摘要、场景标签与执行结果，不含音视频与坐标"
                    },
                    accent = HumanGold,
                    onClick = onOpenMemory
                )
                Text(
                    text = "长按水幕 AI 键 → 录 6 秒带声音的短片 → 全量传感器同步采样 → 多模态模型判断场景 → 只在你点选后执行",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun ReadinessCard(
    index: String,
    title: String,
    status: String,
    detail: String,
    accent: Color,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(shape)
            .background(Ink2.copy(alpha = 0.82f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = index,
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Ivory
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = status,
                    style = MaterialTheme.typography.labelLarge,
                    color = accent
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
                maxLines = 2
            )
        }
        Spacer(Modifier.width(6.dp))
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = Muted,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun WaterRippleKey(
    configured: Boolean,
    pressed: Boolean,
    onPressedChange: (Boolean) -> Unit,
    onLongPress: () -> Unit,
    onShortPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var fired by remember { mutableStateOf(false) }
    var armed by remember { mutableStateOf(false) }
    val progress by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = tween(durationMillis = if (pressed) 600 else 200, easing = LinearEasing),
        label = "hold-progress"
    )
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

    LaunchedEffect(pressed) {
        if (pressed) {
            delay(600)
            if (pressed) {
                fired = true
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                armed = true
            }
        }
    }
    // Give the whale girl time to gather, swim over and touch the curtain before
    // the screen switches to capture (600 ms trigger + 560 ms of approach).
    LaunchedEffect(armed) {
        if (armed) {
            delay(560)
            armed = false
            onLongPress()
        }
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(244.dp)
                .semantics {
                    contentDescription = "长按，让 AI 触碰世界"
                    role = Role.Button
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        fired = false
                        onPressedChange(true)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) break
                        }
                        onPressedChange(false)
                        if (!fired) {
                            onShortPress()
                        }
                        fired = false
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxR = size.minDimension * 0.48f
                for (i in 0..2) {
                    val phase = (ripple + i / 3f) % 1f
                    val radius = maxR * (0.30f + 0.70f * phase)
                    val alpha = (1f - phase) * 0.55f * (0.55f + 0.45f * glow)
                    drawCircle(
                        color = DataCyan.copy(alpha = alpha),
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
                        sweepAngle = 360f * progress,
                        useCenter = false,
                        topLeft = Offset(center.x - ringR, center.y - ringR),
                        size = Size(ringR * 2f, ringR * 2f),
                        style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (pressed) "正在触碰" else "01",
                    style = MaterialTheme.typography.labelSmall,
                    color = DataCyan.copy(alpha = 0.85f)
                )
                Text(
                    text = "触碰",
                    style = MaterialTheme.typography.titleLarge,
                    color = Ivory
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        // Dark translucent plate keeps the caption readable when the page scrolls
        // or the whale girl / golden hand pass behind it.
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(Ink.copy(alpha = 0.62f))
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Text(
                text = "长按 · 让 AI 触碰世界",
                style = MaterialTheme.typography.titleMedium,
                color = Ivory,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = when {
                    pressed && configured -> "触碰中 · 鲸鱼娘正从数字瀑布里游向你…"
                    configured -> "按住约 1 秒，鲸鱼娘会从数字瀑布里游出来，触碰水幕这一侧的你"
                    else -> "模型尚未配置：长按会先带你完成配置"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (pressed) HumanGold else Muted,
                textAlign = TextAlign.Center
            )
        }
    }
}
