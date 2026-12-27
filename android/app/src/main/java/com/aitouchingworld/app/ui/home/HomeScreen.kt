package com.aitouchingworld.app.ui.home

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.aitouchingworld.app.R
import com.aitouchingworld.app.ui.AppUiState
import com.aitouchingworld.app.ui.components.TouchKeyVisual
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
    onResume: () -> Unit,
    onTouchKeyCenterY: (Float) -> Unit = {}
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

    // The checklist is a bottom sheet pinned to the bottom edge of the screen. As it
    // opens, the page rides up with it so the touch key and its caption stay visible
    // above the sheet instead of ending up underneath it.
    val scrollState = rememberScrollState()
    var sheetFraction by remember { mutableFloatStateOf(0f) }
    // Lift the page by the height difference between the collapsed handle and the
    // opened sheet, so the caption lands just above the open sheet (about 10dp).
    val sheetPushPx = with(LocalDensity.current) { 396.dp.toPx() }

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
        // Anchor the touch key and its caption to the bottom of the page: the caption
        // sits 16dp above the collapsed handle (the fixed block above it — header, key,
        // caption and the collapsed sheet — is about 563dp tall), so no empty band is
        // left between the caption and "配置已就绪".
        val touchTopGap = (maxHeight - 563.dp).coerceAtLeast(120.dp)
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
                .graphicsLayer { translationY = -sheetFraction * sheetPushPx }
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
                },
                onKeyCenterY = onTouchKeyCenterY,
                resting = sheetFraction == 0f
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

            // The caption already sits just above the collapsed sheet handle; a small
            // tail keeps the content taller than the viewport only by a hair, so the
            // page stays still until the sheet opens.
            Spacer(Modifier.height(8.dp))
        }

    // 9) Bottom sheet: the four-step readiness checklist. Its handle is a centred
    //    chevron pinned to the bottom edge — drag it up to open the sheet, hold it
    //    and drag down to close it, the way a phone bottom sheet behaves.
    ReadinessSheet(
        state = state,
        ready = readinessComplete,
        expanded = drawerExpanded,
        onExpand = {
            userToggled = true
            userExpanded = true
        },
        onCollapse = {
            userToggled = true
            userExpanded = false
        },
        onOpenModel = onOpenModel,
        onOpenSensors = onOpenSensors,
        onOpenCapabilities = onOpenCapabilities,
        onOpenMemory = onOpenMemory,
        onFractionChange = { sheetFraction = it },
        modifier = Modifier.align(Alignment.BottomCenter)
    )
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
private fun ReadinessSheet(
    state: AppUiState,
    ready: Boolean,
    expanded: Boolean,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
    onOpenModel: () -> Unit,
    onOpenSensors: () -> Unit,
    onOpenCapabilities: () -> Unit,
    onOpenMemory: () -> Unit,
    onFractionChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val sheetShape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    // A real bottom sheet: the grabber with the up arrow sits at the very top of
    // the panel and the panel itself follows the finger. Swipe up on the grabber to
    // pull the sheet open, swipe down to push it back; a clear move in either
    // direction wins, otherwise the sheet settles to whichever half it ended in.
    var sheetHeight by remember { mutableIntStateOf(0) }
    var grabberHeight by remember { mutableIntStateOf(0) }
    var isDragging by remember { mutableStateOf(false) }
    var instant by remember { mutableStateOf(true) }
    var offsetTarget by remember { mutableFloatStateOf(0f) }
    val collapsedOffset = (sheetHeight - grabberHeight).coerceAtLeast(0).toFloat()
    val offset by animateFloatAsState(
        targetValue = offsetTarget,
        animationSpec = if (instant || isDragging) snap() else tween(260),
        label = "sheet-offset"
    )
    val expand by rememberUpdatedState(onExpand)
    val collapse by rememberUpdatedState(onCollapse)
    val currentOffset by rememberUpdatedState(offset)

    LaunchedEffect(expanded, collapsedOffset) {
        if (collapsedOffset <= 0f) return@LaunchedEffect
        val target = if (expanded) 0f else collapsedOffset
        if (instant) {
            offsetTarget = target
            delay(80)
            instant = false
        } else if (!isDragging) {
            offsetTarget = target
        }
    }

    val openFraction = if (collapsedOffset > 0f) {
        (1f - offset / collapsedOffset).coerceIn(0f, 1f)
    } else {
        1f
    }

    SideEffect { onFractionChange(openFraction) }

    Column(
        // Offset has to be the outermost modifier so the panel's own background
        // travels with its content; applied later it would only shift the children
        // and leave the backdrop parked on top of the page.
        modifier = modifier
            .offset { IntOffset(0, offset.roundToInt()) }
            .fillMaxWidth()
            .clip(sheetShape)
            .background(Ink.copy(alpha = 0.96f))
            .border(1.dp, GlassCardBorder, sheetShape)
            .navigationBarsPadding()
            .onSizeChanged { sheetHeight = it.height }
            .alpha(if (sheetHeight > 0) 1f else 0f),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Grabber: the arrow is the top edge of the sheet and drags the whole sheet.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { grabberHeight = it.height }
                .pointerInput(collapsedOffset) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startOffset = currentOffset
                        var dragging = false
                        var total = 0f
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            total += change.positionChange().y
                            if (!dragging && abs(total) > 12f) {
                                dragging = true
                            }
                            if (dragging) {
                                isDragging = true
                                offsetTarget = (startOffset + total).coerceIn(0f, collapsedOffset)
                                change.consume()
                            }
                        }
                        if (dragging) {
                            val moved = startOffset - offsetTarget
                            val fraction = if (collapsedOffset > 0f) {
                                1f - offsetTarget / collapsedOffset
                            } else {
                                1f
                            }
                            // A clear drag in either direction wins; a tiny drag falls
                            // back to whichever half of the sheet it ended up in.
                            val shouldOpen = when {
                                moved > collapsedOffset * 0.15f -> true
                                moved < -collapsedOffset * 0.15f -> false
                                else -> fraction >= 0.5f
                            }
                            isDragging = false
                            offsetTarget = if (shouldOpen) 0f else collapsedOffset
                            if (shouldOpen) expand() else collapse()
                        }
                    }
                }
                .padding(top = 10.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Rounded.ExpandLess,
                contentDescription = "上滑展开四步就绪配置，下滑收起",
                tint = if (ready) SuccessGreen else HumanGold,
                modifier = Modifier
                    .size(30.dp)
                    .rotate(180f * openFraction)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (ready) "配置已就绪 · 四步就绪" else "四步就绪 · 待配置",
                style = MaterialTheme.typography.labelMedium,
                color = if (ready) SuccessGreen else HumanGold,
                textAlign = TextAlign.Center
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 16.dp),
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
                                // Keep the card detail to two lines: the audio endpoint lives
                                // in the model config page, appending it here would wrap and
                                // leave a dangling separator.
                                append("\n声音分析 · ${state.settings.audioModel}")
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
                    // captureLabel already names the location state when it is granted;
                    // only add the hint when a capture would be missing its location.
                    detail = if (state.permissions.location) {
                        state.permissions.captureLabel
                    } else {
                        state.permissions.captureLabel + " · 采集时缺少位置"
                    },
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
                    text = "长按水幕 AI 键 → 按住录制一段带声音的短片 → 全量传感器同步采样 → 多模态模型判断场景 → 只在你点选后执行",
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
            .background(Ink2.copy(alpha = 0.96f))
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
    onKeyCenterY: (Float) -> Unit = {},
    resting: Boolean = true,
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
        TouchKeyVisual(
            progress = progress,
            topLabel = if (pressed) "正在触碰" else "01",
            mainLabel = "触碰",
            modifier = Modifier
                .onGloballyPositioned { coordinates ->
                    // Remember where the resting key sits so the capture page can put the
                    // very same button at the very same spot, staying under the finger.
                    if (resting) {
                        onKeyCenterY(coordinates.positionInRoot().y + coordinates.size.height / 2f)
                    }
                }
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
                }
        )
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
