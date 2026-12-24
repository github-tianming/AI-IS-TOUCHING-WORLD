package com.aitouchingworld.app.ui.debug

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.aitouchingworld.app.domain.ScenePromptBuilder
import com.aitouchingworld.app.platform.DebugHttpTrace
import com.aitouchingworld.app.platform.DebugTraceStore
import com.aitouchingworld.app.ui.AppUiState
import com.aitouchingworld.app.ui.AppViewModel
import com.aitouchingworld.app.ui.components.GlassCard
import com.aitouchingworld.app.ui.components.Pill
import com.aitouchingworld.app.ui.components.SecondaryButton
import com.aitouchingworld.app.ui.components.SecondaryButtonWeighted
import com.aitouchingworld.app.ui.components.SecondaryScreen
import com.aitouchingworld.app.ui.theme.DataCyan
import com.aitouchingworld.app.ui.theme.Danger
import com.aitouchingworld.app.ui.theme.HumanGold
import com.aitouchingworld.app.ui.theme.Ink
import com.aitouchingworld.app.ui.theme.Ivory
import com.aitouchingworld.app.ui.theme.Muted
import com.aitouchingworld.app.ui.theme.SuccessGreen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DebugScreen(
    viewModel: AppViewModel,
    state: AppUiState,
    onBack: () -> Unit
) {
    val settings = state.settings
    val defaultPrompt = remember { ScenePromptBuilder.defaultSystemPrompt() }
    var promptText by rememberSaveable { mutableStateOf(settings.customSystemPrompt.ifBlank { defaultPrompt }) }
    var promptStatus by remember { mutableStateOf<String?>(null) }
    val traces = state.debugTraces
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = DataCyan,
        unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
        focusedLabelColor = DataCyan,
        unfocusedLabelColor = Muted,
        cursorColor = DataCyan,
        focusedTextColor = Ivory,
        unfocusedTextColor = Ivory
    )

    SecondaryScreen(
        title = "调试模式",
        subtitle = "查看请求/响应报文，调整主模型系统提示词",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                GlassCard(modifier = Modifier.padding(top = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "记录请求与响应报文",
                                style = MaterialTheme.typography.titleMedium,
                                color = Ivory
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "开启后记录每次模型请求的阶段、URL、模型、请求体、HTTP 状态、响应原文与耗时；图片和音频的 base64 会替换为长度占位。只保存在内存中（最多 ${DebugTraceStore.MAX_ENTRIES} 条），退出应用或清空即删除，不写入磁盘。",
                                style = MaterialTheme.typography.bodySmall,
                                color = Muted
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Switch(
                            checked = settings.debugMode,
                            onCheckedChange = { viewModel.setDebugMode(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Ink,
                                checkedTrackColor = DataCyan,
                                uncheckedThumbColor = Muted,
                                uncheckedTrackColor = Color.White.copy(alpha = 0.12f)
                            )
                        )
                    }
                }
            }

            item {
                GlassCard(borderColor = DataCyan.copy(alpha = 0.24f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "主模型系统提示词",
                            style = MaterialTheme.typography.titleMedium,
                            color = Ivory,
                            modifier = Modifier.weight(1f)
                        )
                        Pill(
                            text = if (settings.customSystemPrompt.isNotBlank()) "自定义" else "内置默认",
                            color = if (settings.customSystemPrompt.isNotBlank()) HumanGold else DataCyan
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "修改后只影响后续主模型的场景分析与科普兜底；用户消息里的数据区块与输出 JSON 结构要求仍会照常附上。留空保存或与默认一致时使用内置提示词。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = promptText,
                        onValueChange = { promptText = it; promptStatus = null },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 8,
                        maxLines = 16,
                        textStyle = MaterialTheme.typography.bodySmall,
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SecondaryButtonWeighted(
                            text = "保存提示词",
                            onClick = {
                                viewModel.saveCustomPrompt(promptText)
                                promptStatus = if (promptText.trim() == defaultPrompt.trim()) {
                                    "已保存为内置默认提示词"
                                } else {
                                    "已保存自定义提示词，后续分析生效"
                                }
                            }
                        )
                        SecondaryButtonWeighted(
                            text = "恢复默认",
                            onClick = {
                                promptText = defaultPrompt
                                viewModel.saveCustomPrompt("")
                                promptStatus = "已恢复默认提示词"
                            }
                        )
                    }
                    if (promptStatus != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = promptStatus!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = SuccessGreen
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "最近报文 · ${traces.size} 条",
                        style = MaterialTheme.typography.labelMedium,
                        color = Muted,
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryButton(
                        text = "清空",
                        enabled = traces.isNotEmpty(),
                        onClick = { viewModel.clearDebugTraces() }
                    )
                }
            }

            if (!settings.debugMode) {
                item {
                    GlassCard(borderColor = HumanGold.copy(alpha = 0.4f)) {
                        Text(
                            text = "调试模式已关闭：新的模型请求不会被记录。开启后重试一次即可看到请求与响应报文。",
                            style = MaterialTheme.typography.bodySmall,
                            color = HumanGold
                        )
                    }
                }
            }

            if (traces.isEmpty()) {
                item {
                    GlassCard {
                        Text(
                            text = "还没有报文记录",
                            style = MaterialTheme.typography.titleMedium,
                            color = Ivory
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "发起一次分析、拉取模型、测试连接或让 AI 解释传感器后，这里会出现每次请求的报文与响应。若分析在发出请求前就失败（例如模型未配置），这里也会记录前置检查的失败原因。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted
                        )
                    }
                }
            } else {
                items(traces, key = { it.id }) { trace ->
                    TraceCard(trace)
                }
            }
        }
    }
}

@Composable
private fun TraceCard(trace: DebugHttpTrace) {
    var expanded by remember { mutableStateOf(false) }
    val success = trace.responseStatus != null && trace.responseStatus in 200..299
    val statusText = when {
        trace.responseStatus != null -> "HTTP ${trace.responseStatus}"
        trace.error != null -> "失败"
        else -> "未知"
    }
    val statusColor = when {
        success -> SuccessGreen
        trace.responseStatus != null || trace.error != null -> Danger
        else -> Muted
    }
    val timeText = remember(trace.timestampMs) {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(trace.timestampMs))
    }

    GlassCard(borderColor = if (success) DataCyan.copy(alpha = 0.2f) else Danger.copy(alpha = 0.3f)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Pill(text = trace.stage, color = DataCyan)
            Pill(text = statusText, color = statusColor)
            Spacer(Modifier.weight(1f))
            Text(
                text = "${trace.durationMs} ms",
                style = MaterialTheme.typography.labelSmall,
                color = Muted
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "$timeText · ${trace.method} ${trace.url}",
            style = MaterialTheme.typography.bodySmall,
            color = Ivory.copy(alpha = 0.86f)
        )
        if (!trace.model.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = "model: ${trace.model}",
                style = MaterialTheme.typography.labelSmall,
                color = Muted
            )
        }
        if (!trace.error.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "错误：${trace.error}",
                style = MaterialTheme.typography.bodySmall,
                color = Danger
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (expanded) "收起请求与响应报文 ▴" else "展开请求与响应报文 ▾",
            style = MaterialTheme.typography.labelMedium,
            color = DataCyan,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(vertical = 4.dp)
        )
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "请求报文（图片/音频 base64 已省略）",
                style = MaterialTheme.typography.labelMedium,
                color = DataCyan
            )
            Spacer(Modifier.height(4.dp))
            SelectionContainer {
                Text(
                    text = trace.requestBody.ifBlank { "(空)" },
                    style = MaterialTheme.typography.labelSmall,
                    color = Ivory
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "响应报文",
                style = MaterialTheme.typography.labelMedium,
                color = DataCyan
            )
            Spacer(Modifier.height(4.dp))
            SelectionContainer {
                Text(
                    text = trace.responseBody?.ifBlank { "(空响应体)" } ?: "(无响应)",
                    style = MaterialTheme.typography.labelSmall,
                    color = Ivory
                )
            }
        }
    }
}
