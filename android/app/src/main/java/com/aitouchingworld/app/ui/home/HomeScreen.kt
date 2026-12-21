package com.aitouchingworld.app.ui.home

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Canvas
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.aitouchingworld.app.R
import com.aitouchingworld.app.ui.AppUiState
import com.aitouchingworld.app.ui.theme.DataCyan
import com.aitouchingworld.app.ui.theme.DataBlue
import com.aitouchingworld.app.ui.theme.GlassCardBorder
import com.aitouchingworld.app.ui.theme.HumanGold
import com.aitouchingworld.app.ui.theme.Ink
import com.aitouchingworld.app.ui.theme.Ink2
import com.aitouchingworld.app.ui.theme.Ivory
import com.aitouchingworld.app.ui.theme.Muted
import com.aitouchingworld.app.ui.theme.SuccessGreen
import kotlinx.coroutines.delay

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

    Box(modifier = Modifier.fillMaxSize()) {
        Image(
            painter = painterResource(R.drawable.promo_poster),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Ink.copy(alpha = 0.42f),
                            0.34f to Ink.copy(alpha = 0.78f),
                            0.62f to Ink.copy(alpha = 0.93f),
                            1.0f to Ink
                        )
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
                .verticalScroll(rememberScrollState())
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

            Spacer(Modifier.height(18.dp))

            WaterRippleKey(
                configured = state.settings.configured,
                onLongPress = {
                    hint = null
                    onLongPress()
                },
                onShortPress = {
                    hint = "短按不会启动相机。长按 0.6 秒，才开始触碰世界。"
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

            Spacer(Modifier.height(22.dp))

            Text(
                text = "四步就绪 · READINESS",
                style = MaterialTheme.typography.labelMedium,
                color = Muted,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))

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
            Spacer(Modifier.height(10.dp))
            ReadinessCard(
                index = "02",
                title = "感官",
                status = if (state.sensors.isEmpty()) "未检测到硬件传感器" else "检测到 ${state.sensors.size} 个传感器",
                detail = state.permissions.captureLabel + " · " + state.permissions.locationLabel,
                accent = DataCyan,
                onClick = onOpenSensors
            )
            Spacer(Modifier.height(10.dp))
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
            Spacer(Modifier.height(10.dp))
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

            Spacer(Modifier.height(16.dp))
            Text(
                text = "长按水幕 AI 键 → 录 6 秒带声音的短片 → 全量传感器同步采样 → 多模态模型判断场景 → 只在你点选后执行",
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
            Spacer(Modifier.height(10.dp))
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
    onLongPress: () -> Unit,
    onShortPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }
    var fired by remember { mutableStateOf(false) }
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
                onLongPress()
            }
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
                        pressed = true
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) break
                        }
                        pressed = false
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
                    text = "01",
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
        Spacer(Modifier.height(6.dp))
        Text(
            text = "长按 · 让 AI 触碰世界",
            style = MaterialTheme.typography.titleMedium,
            color = Ivory,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = if (configured) {
                "按住 0.6 秒，水幕会记录下你的画面、声音与全部感官"
            } else {
                "模型尚未配置：长按会先带你完成配置"
            },
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp)
        )
    }
}
