package com.aitouchingworld.app.ui.sensors

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aitouchingworld.app.domain.SensorGlossary
import com.aitouchingworld.app.domain.SensorMeta
import com.aitouchingworld.app.domain.SensorNote
import com.aitouchingworld.app.ui.AppUiState
import com.aitouchingworld.app.ui.SensorExplainState
import com.aitouchingworld.app.ui.components.GlassCard
import com.aitouchingworld.app.ui.components.InfoRow
import com.aitouchingworld.app.ui.components.Pill
import com.aitouchingworld.app.ui.components.SecondaryButton
import com.aitouchingworld.app.ui.components.SecondaryScreen
import com.aitouchingworld.app.ui.theme.DataBlue
import com.aitouchingworld.app.ui.theme.DataCyan
import com.aitouchingworld.app.ui.theme.Danger
import com.aitouchingworld.app.ui.theme.HumanGold
import com.aitouchingworld.app.ui.theme.Ivory
import com.aitouchingworld.app.ui.theme.Muted
import com.aitouchingworld.app.ui.theme.SuccessGreen
import java.util.Locale

@Composable
fun SensorsScreen(
    state: AppUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onExplain: (Boolean) -> Unit
) {
    val sensors = state.sensors
    val unknownSensors = sensors.filter { SensorGlossary.lookup(it) == null }
    val unknownKeys = unknownSensors.map { SensorGlossary.key(it) }.distinct()
    val cachedCount = unknownKeys.count { state.sensorNotes.containsKey(it) }
    val pendingCount = unknownKeys.size - cachedCount
    val explainState = state.sensorExplain
    val explaining = explainState is SensorExplainState.Working

    SecondaryScreen(
        title = "感官",
        subtitle = "手机报告给 AI 的全部硬件传感器",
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
                                text = "传感器总数",
                                style = MaterialTheme.typography.labelMedium,
                                color = Muted
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = if (sensors.isEmpty()) "未检测到硬件传感器" else "${sensors.size} 个",
                                style = MaterialTheme.typography.headlineMedium,
                                color = if (sensors.isEmpty()) HumanGold else DataCyan
                            )
                        }
                        SecondaryButton(
                            text = "刷新",
                            onClick = onRefresh
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "只在你长按 AI 键的几秒录制窗口内以 SENSOR_DELAY_GAME 采样，随后立即注销；不会在后台采集。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "即使没有硬件传感器，AI 仍能读取时间、电量与网络环境。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "内置中文词典已为常见 Android 标准传感器标注中文名与作用；厂商自定义或未知类型可以让主模型只按元数据推断并缓存。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted
                    )
                }
            }

            if (sensors.isNotEmpty() && unknownKeys.isNotEmpty()) {
                item {
                    GlassCard(borderColor = DataBlue.copy(alpha = 0.32f)) {
                        Text(
                            text = "未知传感器中文说明",
                            style = MaterialTheme.typography.titleMedium,
                            color = Ivory
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "有 ${unknownKeys.size} 个传感器不在内置词典中（通常是厂商自定义类型）。可以让主模型只根据传感器元数据推断中文名称与作用，不会发送画面、位置、语音或记忆；结果会缓存在本机。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted
                        )
                        if (!state.settings.configured) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "需要先在“模型”页配置主模型（API URL、API Key 与模型名）后才能使用。",
                                style = MaterialTheme.typography.bodySmall,
                                color = HumanGold
                            )
                        }
                        if (explainState is SensorExplainState.Error) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "上次解释失败：${explainState.message}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Danger
                            )
                        }
                        if (cachedCount > 0) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "已缓存 $cachedCount 个 AI 解释",
                                style = MaterialTheme.typography.bodySmall,
                                color = SuccessGreen
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        SecondaryButton(
                            text = when {
                                explaining -> "正在请 AI 解释未知传感器…"
                                pendingCount > 0 -> "让 AI 解释未知传感器（$pendingCount 个）"
                                else -> "重新让 AI 解释未知传感器（${unknownKeys.size} 个）"
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = state.settings.configured && !explaining,
                            loading = explaining,
                            onClick = { onExplain(pendingCount == 0) }
                        )
                    }
                }
            }

            if (sensors.isEmpty()) {
                item {
                    GlassCard {
                        Text(
                            text = "未检测到硬件传感器",
                            style = MaterialTheme.typography.titleMedium,
                            color = Ivory
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "这可能是模拟器或设备未向系统上报传感器。时间、电量、网络与相机画面仍可继续使用。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted
                        )
                    }
                }
            }

            items(sensors, key = { "${it.type}-${it.name}" }) { sensor ->
                SensorCard(sensor = sensor, note = state.sensorNotes[SensorGlossary.key(sensor)])
            }
        }
    }
}

@Composable
private fun SensorCard(sensor: SensorMeta, note: SensorNote?) {
    val local = SensorGlossary.lookup(sensor)
    val aiNote = if (local == null) note else null
    val rawName = sensor.name.ifBlank { "未命名传感器" }
    val displayName = local?.label ?: aiNote?.name ?: rawName
    val description = local?.description ?: aiNote?.description

    GlassCard {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = Ivory
                    )
                    if (aiNote != null) {
                        Pill(text = "AI 解释", color = DataBlue)
                    }
                }
                if (displayName != rawName) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = rawName,
                        style = MaterialTheme.typography.labelSmall,
                        color = Muted
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = sensor.typeString,
                    style = MaterialTheme.typography.labelSmall,
                    color = DataCyan
                )
            }
            if (sensor.permissionHint != null) {
                Pill(text = sensor.permissionHint, color = HumanGold)
            }
        }
        Spacer(Modifier.height(8.dp))
        if (description != null) {
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = Ivory.copy(alpha = 0.86f)
            )
        } else {
            Text(
                text = "内置词典暂无中文说明，可让 AI 按元数据推断。",
                style = MaterialTheme.typography.bodySmall,
                color = Muted
            )
        }
        Spacer(Modifier.height(10.dp))
        InfoRow("厂商", sensor.vendor.ifBlank { "未知" })
        InfoRow("类型编号", sensor.type.toString())
        InfoRow("版本", sensor.version.toString())
        InfoRow("量程 / 精度", formatFloat(sensor.maxRange) + " / " + formatFloat(sensor.resolution))
        InfoRow("功耗", formatFloat(sensor.power) + " mA")
        InfoRow("最小延迟", sensor.minDelay.toString() + " µs")
        InfoRow("唤醒传感器", if (sensor.wakeUp) "是" else "否", if (sensor.wakeUp) HumanGold else Ivory)
        InfoRow("上报模式", sensor.reportingMode)
    }
}

private fun formatFloat(value: Float): String {
    if (!value.isFinite()) return "—"
    return if (value == 0f || value >= 100f || value <= -100f) {
        String.format(Locale.US, "%.0f", value)
    } else {
        String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')
    }
}
