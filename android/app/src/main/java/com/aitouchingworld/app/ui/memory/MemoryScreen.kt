package com.aitouchingworld.app.ui.memory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aitouchingworld.app.core.TimeText
import com.aitouchingworld.app.data.MemoryRecord
import com.aitouchingworld.app.domain.MemoryProfile
import com.aitouchingworld.app.domain.MemoryProfileBuilder
import com.aitouchingworld.app.ui.AppUiState
import com.aitouchingworld.app.ui.components.GlassCard
import com.aitouchingworld.app.ui.components.Pill
import com.aitouchingworld.app.ui.components.SecondaryButton
import com.aitouchingworld.app.ui.components.SecondaryScreen
import com.aitouchingworld.app.ui.theme.DataBlue
import com.aitouchingworld.app.ui.theme.DataCyan
import com.aitouchingworld.app.ui.theme.Danger
import com.aitouchingworld.app.ui.theme.HumanGold
import com.aitouchingworld.app.ui.theme.Ink2
import com.aitouchingworld.app.ui.theme.Ivory
import com.aitouchingworld.app.ui.theme.Muted
import com.aitouchingworld.app.ui.theme.SuccessGreen

@Composable
fun MemoryScreen(
    state: AppUiState,
    onBack: () -> Unit,
    onClear: () -> Unit
) {
    val records = state.memory.records
    val profile = remember(records) { MemoryProfileBuilder.build(records) }
    var showConfirm by remember { mutableStateOf(false) }

    SecondaryScreen(
        title = "记忆",
        subtitle = "只存本机：文字摘要与选择，不存音视频与坐标",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                GlassCard(modifier = Modifier.padding(top = 4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        StatBlock(label = "本地记忆", value = "${records.size}", color = DataCyan)
                        StatBlock(label = "已做选择", value = "${profile.selectedCount}", color = HumanGold)
                        StatBlock(label = "覆盖能力", value = "${profile.stats.size}", color = DataBlue)
                    }
                    if (profile.topActions.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "最常被选择的能力",
                            style = MaterialTheme.typography.labelMedium,
                            color = Muted
                        )
                        Spacer(Modifier.height(6.dp))
                        for (item in profile.topActions) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.ref,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DataCyan,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${item.selected}/${item.offered} 次",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = HumanGold
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "偏好公式：仅当某能力历史展示 ≥ 2 次才加分，偏好 = (选择 + 1) / (展示 + 2) × 2 − 1，最终分 = 模型置信度 + 0.3 × 偏好。仅重排，不新增或删除选项。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted
                    )
                }
            }

            if (records.isEmpty()) {
                item {
                    GlassCard {
                        Text(
                            text = "还没有本地记忆",
                            style = MaterialTheme.typography.titleMedium,
                            color = Ivory
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "回到首页长按水幕 AI 键，完成一次触碰并点选一个选项，这里就会出现记录。记忆只保存在本机单个 JSON 文件中。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted
                        )
                    }
                }
            } else {
                items(records, key = { it.id }) { record ->
                    MemoryRecordCard(record)
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                SecondaryButton(
                    text = "清空全部记忆",
                    modifier = Modifier.fillMaxWidth(),
                    enabled = records.isNotEmpty(),
                    contentColor = Danger,
                    onClick = { showConfirm = true }
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "记忆用于生成偏好画像与轻量重排；清空后将无法恢复，下一次分析回到“暂无历史选择”。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted
                )
            }
        }
    }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            containerColor = Ink2,
            title = {
                Text("清空全部记忆？", color = Ivory)
            },
            text = {
                Text(
                    text = "将删除本机全部 ${records.size} 条记忆与偏好画像，删除后无法恢复。",
                    color = Muted
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showConfirm = false
                        onClear()
                    }
                ) {
                    Text("确认清空", color = Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) {
                    Text("取消", color = Ivory)
                }
            }
        )
    }
}

@Composable
private fun StatBlock(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Column {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = Muted)
        Spacer(Modifier.height(2.dp))
        Text(text = value, style = MaterialTheme.typography.headlineMedium, color = color)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemoryRecordCard(record: MemoryRecord) {
    GlassCard {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = record.sceneTitle.ifBlank { "未命名场景" },
                    style = MaterialTheme.typography.titleMedium,
                    color = Ivory
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = TimeText.shortClock(record.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = Muted
                )
            }
            val selected = !record.selectedRef.isNullOrBlank()
            Pill(
                text = if (selected) "已选择" else "未选择",
                color = if (selected) SuccessGreen else Muted
            )
        }
        if (record.sceneSummary.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = record.sceneSummary,
                style = MaterialTheme.typography.bodySmall,
                color = Muted
            )
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (record.timeBucket.isNotBlank()) Pill(record.timeBucket, DataBlue)
            Pill(record.locationLabel, HumanGold)
            if (record.networkType.isNotBlank()) Pill(record.networkType, DataCyan)
            for (tag in record.sceneTags.take(4)) {
                Pill(tag, Muted)
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = "当时给出的三个选项",
            style = MaterialTheme.typography.labelSmall,
            color = Muted
        )
        Spacer(Modifier.height(4.dp))
        for (option in record.options) {
            val isChosen = option.ref == record.selectedRef
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isChosen) "✓ " else "· ",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isChosen) SuccessGreen else Muted
                )
                Text(
                    text = option.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isChosen) Ivory else Muted
                )
                if (option.isFallback) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "兜底",
                        style = MaterialTheme.typography.labelSmall,
                        color = Muted
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        val exec = record.execution
        when {
            record.selectedRef.isNullOrBlank() -> {
                Text(
                    text = "看了三个选项，但没有点选任何能力。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted
                )
            }
            exec == null -> {
                Text(
                    text = "已选择「${record.selectedTitle.orEmpty()}」，没有执行记录。",
                    style = MaterialTheme.typography.bodySmall,
                    color = DataCyan
                )
            }
            else -> {
                val kindLabel = when (exec.kind) {
                    "mcp" -> "MCP 工具"
                    "android_intent" -> "Android 跳转"
                    "record_only" -> "仅记录"
                    else -> exec.kind
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (exec.success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                        contentDescription = if (exec.success) "执行成功" else "执行失败",
                        tint = if (exec.success) SuccessGreen else Danger,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "已选择「${record.selectedTitle.orEmpty()}」· $kindLabel · ${if (exec.success) "成功" else "失败"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (exec.success) SuccessGreen else Danger
                    )
                }
                if (exec.message.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = exec.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = Ivory.copy(alpha = 0.82f)
                    )
                }
            }
        }
    }
}
