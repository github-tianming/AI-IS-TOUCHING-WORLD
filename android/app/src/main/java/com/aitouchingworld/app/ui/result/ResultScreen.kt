package com.aitouchingworld.app.ui.result

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.aitouchingworld.app.domain.RankedOption
import com.aitouchingworld.app.ui.AnalysisUiState
import com.aitouchingworld.app.ui.components.AppBackground
import com.aitouchingworld.app.ui.components.GlassCard
import com.aitouchingworld.app.ui.components.Pill
import com.aitouchingworld.app.ui.components.PrimaryButton
import com.aitouchingworld.app.ui.components.SecondaryButton
import com.aitouchingworld.app.ui.theme.DataBlue
import com.aitouchingworld.app.ui.theme.DataCyan
import com.aitouchingworld.app.ui.theme.Danger
import com.aitouchingworld.app.ui.theme.HumanGold
import com.aitouchingworld.app.ui.theme.Ink
import com.aitouchingworld.app.ui.theme.Ivory
import com.aitouchingworld.app.ui.theme.Muted
import com.aitouchingworld.app.ui.theme.SuccessGreen
import kotlin.math.roundToInt

@Composable
fun ResultScreen(
    state: AnalysisUiState,
    onRetry: () -> Unit,
    onSelect: (Int) -> Unit,
    onOpenModel: () -> Unit,
    onOpenDebug: () -> Unit,
    onTouchAgain: () -> Unit,
    onHome: () -> Unit
) {
    AppBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 8.dp, top = 6.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "02 // TOUCH RESULT",
                        style = MaterialTheme.typography.labelMedium,
                        color = DataCyan
                    )
                    Text(
                        text = "触碰结果",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Ivory
                    )
                }
                IconButton(
                    onClick = onHome,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭",
                        tint = Ivory
                    )
                }
            }

            when (state) {
                is AnalysisUiState.Idle -> IdleBody(onHome)
                is AnalysisUiState.Working -> WorkingBody(stage = state.stage, onCancel = onHome)
                is AnalysisUiState.Failed -> FailedBody(
                    state = state,
                    onRetry = onRetry,
                    onOpenModel = onOpenModel,
                    onOpenDebug = onOpenDebug,
                    onHome = onHome
                )
                is AnalysisUiState.Success -> SuccessBody(
                    state = state,
                    onSelect = onSelect,
                    onTouchAgain = onTouchAgain,
                    onHome = onHome
                )
            }
        }
    }
}

@Composable
private fun IdleBody(onHome: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "现在没有正在进行的触碰",
            style = MaterialTheme.typography.titleMedium,
            color = Ivory
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "回到首页，长按水幕 AI 键开始一次新的感知。",
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(18.dp))
        PrimaryButton(text = "返回首页", onClick = onHome)
    }
}

@Composable
private fun WorkingBody(stage: String, onCancel: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator(
            color = DataCyan,
            strokeWidth = 3.dp,
            modifier = Modifier.size(58.dp)
        )
        Spacer(Modifier.height(20.dp))
        Text(
            text = stage,
            style = MaterialTheme.typography.titleMedium,
            color = Ivory,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "AI 正在用视觉、听觉与全部传感器理解此刻；只有你点选后才会执行任何能力。",
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(22.dp))
        SecondaryButton(
            text = "取消并返回首页",
            modifier = Modifier.fillMaxWidth(),
            onClick = onCancel
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "取消会删除本次的临时音视频与定位缓存，不写入记忆。",
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun FailedBody(
    state: AnalysisUiState.Failed,
    onRetry: () -> Unit,
    onOpenModel: () -> Unit,
    onOpenDebug: () -> Unit,
    onHome: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .padding(top = 10.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GlassCard(borderColor = Danger.copy(alpha = 0.45f)) {
            Text(
                text = "分析没有完成",
                style = MaterialTheme.typography.titleMedium,
                color = Danger
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = state.message,
                style = MaterialTheme.typography.bodyMedium,
                color = Ivory
            )
            if (!state.detail.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "技术摘要：${state.detail}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Muted
                )
            }
        }
        Text(
            text = "本次录制的原始媒体仍保留在应用私有缓存中，方便你修正后重试；点击“返回首页”会立即删除它们，记忆也不会新增记录。",
            style = MaterialTheme.typography.bodySmall,
            color = Muted
        )
        Spacer(Modifier.height(4.dp))
        if (state.needsConfig) {
            SecondaryButton(
                text = "修改模型配置",
                modifier = Modifier.fillMaxWidth(),
                onClick = onOpenModel
            )
        }
        PrimaryButton(
            text = "重试分析",
            modifier = Modifier.fillMaxWidth(),
            onClick = onRetry
        )
        SecondaryButton(
            text = "查看调试日志（请求/响应报文）",
            modifier = Modifier.fillMaxWidth(),
            onClick = onOpenDebug
        )
        SecondaryButton(
            text = "返回首页",
            modifier = Modifier.fillMaxWidth(),
            onClick = onHome
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuccessBody(
    state: AnalysisUiState.Success,
    onSelect: (Int) -> Unit,
    onTouchAgain: () -> Unit,
    onHome: () -> Unit
) {
    val scene = state.scene
    val answer = state.answer
    val hasModelOptions = state.options.any { !it.isFallback }
    val allRealOptions = state.options.isNotEmpty() && state.options.none { it.isFallback }
    val allDone = state.executedSuccessIndex != null
    val executing = state.executingIndex != null
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassCard(borderColor = DataCyan.copy(alpha = 0.28f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "场景判断",
                        style = MaterialTheme.typography.labelMedium,
                        color = DataCyan,
                        modifier = Modifier.weight(1f)
                    )
                    Pill(
                        text = "置信度 ${(scene.confidence * 100).roundToInt()}%",
                        color = if (scene.confidence >= 0.6) SuccessGreen else HumanGold
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = scene.title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Ivory
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = scene.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ivory.copy(alpha = 0.88f)
                )
                if (scene.signals.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (signal in scene.signals) {
                            Pill(text = signal, color = DataBlue)
                        }
                    }
                }
                if (!state.audioNote.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = state.audioNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = HumanGold
                    )
                }
            }
        }

        if (answer != null) {
            item {
                GlassCard(borderColor = HumanGold.copy(alpha = 0.42f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "观察与科普",
                            style = MaterialTheme.typography.labelMedium,
                            color = HumanGold,
                            modifier = Modifier.weight(1f)
                        )
                        Pill(
                            text = if (hasModelOptions) "AI 补充观察" else "无合适工具时的回答",
                            color = HumanGold
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = answer.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = Ivory
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = answer.content,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Ivory.copy(alpha = 0.9f)
                    )
                }
            }
        }

        item {
            Text(
                text = when {
                    allRealOptions -> "三个选项 · 点选之后才会执行，未点选不会调用任何能力"
                    hasModelOptions -> "可执行选项 · 点选之后才会执行，其余为本地兜底"
                    else -> "没有匹配到合适的工具 · 点选只会把这一刻记入本地记忆"
                },
                style = MaterialTheme.typography.labelMedium,
                color = Muted,
                modifier = Modifier.padding(top = 2.dp)
            )
        }

        itemsIndexed(state.options, key = { index, ranked -> "$index-${ranked.ref}" }) { index, ranked ->
            OptionCard(
                index = index,
                ranked = ranked,
                state = state,
                enabled = !executing && !allDone,
                onSelect = { onSelect(index) }
            )
        }

        if (allDone) {
            item {
                val message = state.attemptMessage.orEmpty()
                GlassCard(borderColor = SuccessGreen.copy(alpha = 0.45f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = SuccessGreen,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "已执行并写入本地记忆",
                                style = MaterialTheme.typography.titleMedium,
                                color = SuccessGreen
                            )
                            if (message.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Ivory
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                PrimaryButton(
                    text = "再触碰一次",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onTouchAgain
                )
                Spacer(Modifier.height(8.dp))
                SecondaryButton(
                    text = "返回首页",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onHome
                )
            }
        } else {
            item {
                if (state.attemptIndex != null && !state.attemptSuccess && !state.attemptMessage.isNullOrBlank()) {
                    Text(
                        text = "上一次执行没有成功：可以点选其他卡片再试，或返回首页（未成功的结果会如实记入本地记忆）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = HumanGold
                    )
                } else {
                    Text(
                        text = "现在离开会保留本次记录为“未选择”，但原始音视频会被清理。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted
                    )
                }
                Spacer(Modifier.height(8.dp))
                SecondaryButton(
                    text = "返回首页",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onHome
                )
            }
        }
    }
}

@Composable
private fun OptionCard(
    index: Int,
    ranked: RankedOption,
    state: AnalysisUiState.Success,
    enabled: Boolean,
    onSelect: () -> Unit
) {
    val isExecuting = state.executingIndex == index
    val isSuccess = state.executedSuccessIndex == index
    val hasAttempt = state.attemptIndex == index && !state.attemptMessage.isNullOrBlank()
    val attemptFailed = hasAttempt && !state.attemptSuccess
    val dimmed = state.executedSuccessIndex != null && !isSuccess
    val fallback = ranked.isFallback
    val borderColor = when {
        isSuccess -> SuccessGreen.copy(alpha = 0.7f)
        attemptFailed -> Danger.copy(alpha = 0.55f)
        fallback -> Color.White.copy(alpha = 0.12f)
        else -> DataCyan.copy(alpha = 0.30f)
    }
    val number = (index + 1).toString().padStart(2, '0')
    val badgeColor = if (fallback) Muted else DataCyan
    val conf = ranked.option.confidence

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (dimmed) 0.45f else 1f)
            .clip(RoundedCornerShape(22.dp))
            .clickable(enabled = enabled) { onSelect() },
        borderColor = borderColor
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .padding(0.dp),
                contentAlignment = Alignment.Center
            ) {
                Pill(text = number, color = badgeColor)
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = ranked.option.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (fallback) Ivory.copy(alpha = 0.82f) else Ivory
                )
                if (ranked.option.subtitle.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = ranked.option.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted
                    )
                }
            }
            when {
                isExecuting -> CircularProgressIndicator(
                    color = DataCyan,
                    strokeWidth = 2.dp,
                    modifier = Modifier
                        .padding(start = 8.dp, top = 2.dp)
                        .size(20.dp)
                )
                isSuccess -> Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "已执行成功",
                    tint = SuccessGreen,
                    modifier = Modifier.size(22.dp)
                )
                attemptFailed -> Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = "执行失败",
                    tint = Danger,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        if (fallback) {
            Spacer(Modifier.height(8.dp))
            Pill(text = "本地兜底 · 不调用任何外部能力", color = Muted)
        }

        if (ranked.option.reason.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = ranked.option.reason,
                style = MaterialTheme.typography.bodySmall,
                color = Ivory.copy(alpha = 0.82f)
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!fallback && conf != null) {
                LinearProgressIndicator(
                    progress = { conf.coerceIn(0.0, 1.0).toFloat() },
                    modifier = Modifier
                        .width(74.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(50)),
                    color = DataCyan,
                    trackColor = Color.White.copy(alpha = 0.10f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "模型置信 ${(conf * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = Muted
                )
            } else {
                Text(
                    text = ranked.ref,
                    style = MaterialTheme.typography.labelSmall,
                    color = Muted
                )
            }
            Spacer(Modifier.weight(1f))
            if (ranked.memoryBoosted && ranked.memoryCount > 0) {
                Pill(
                    text = "你曾选择 ${ranked.memoryCount} 次",
                    color = HumanGold
                )
            }
        }

        if (isExecuting) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "正在执行，请稍候…",
                style = MaterialTheme.typography.labelSmall,
                color = DataCyan
            )
        } else if (hasAttempt) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (state.attemptSuccess) "✓ " else "✗ ",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (state.attemptSuccess) SuccessGreen else Danger
                )
                Text(
                    text = state.attemptMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.attemptSuccess) SuccessGreen else Danger,
                    modifier = Modifier.weight(1f)
                )
            }
        } else if (enabled) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (fallback) "点选：只记下这一刻" else "点选执行",
                style = MaterialTheme.typography.labelSmall,
                color = DataCyan
            )
        }
    }
}
