package com.aitouchingworld.app.ui.model

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.aitouchingworld.app.data.SettingsStore
import com.aitouchingworld.app.ui.AppUiState
import com.aitouchingworld.app.ui.AppViewModel
import com.aitouchingworld.app.ui.components.GlassCard
import com.aitouchingworld.app.ui.components.PrimaryButton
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
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModelConfigScreen(
    viewModel: AppViewModel,
    state: AppUiState,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    onOpenDebug: () -> Unit
) {
    val settings = state.settings
    var apiUrl by rememberSaveable { mutableStateOf(settings.apiUrl) }
    var apiKeyInput by rememberSaveable { mutableStateOf("") }
    var showKey by rememberSaveable { mutableStateOf(false) }
    var model by rememberSaveable { mutableStateOf(settings.model) }
    var sendAudio by rememberSaveable { mutableStateOf(settings.sendAudio) }
    var captureSeconds by rememberSaveable { mutableIntStateOf(settings.captureSeconds) }
    var audioApiUrl by rememberSaveable { mutableStateOf(settings.audioApiUrl) }
    var audioModel by rememberSaveable { mutableStateOf(settings.audioModel) }
    var audioKeyInput by rememberSaveable { mutableStateOf("") }
    var showAudioKey by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var fetching by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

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
        title = "模型配置",
        subtitle = "只连接你自己的 OpenAI 兼容多模态端点",
        onBack = onBack
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 28.dp)
        ) {
            val notice = state.configNotice
            if (!notice.isNullOrBlank()) {
                GlassCard(borderColor = HumanGold.copy(alpha = 0.45f)) {
                    Text(text = notice, style = MaterialTheme.typography.bodyMedium, color = HumanGold)
                }
                Spacer(Modifier.height(12.dp))
            }

            Text("API URL", style = MaterialTheme.typography.labelMedium, color = DataCyan)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = apiUrl,
                onValueChange = { apiUrl = it; error = null },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("https://api.example.com/v1", color = Muted.copy(alpha = 0.7f)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                colors = fieldColors,
                shape = RoundedCornerShape(14.dp)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "仅接受 https://，或本机调试地址 http://localhost / 127.0.0.1 / 10.0.2.2",
                style = MaterialTheme.typography.bodySmall,
                color = Muted
            )

            Spacer(Modifier.height(16.dp))
            Text("API KEY", style = MaterialTheme.typography.labelMedium, color = DataCyan)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = apiKeyInput,
                onValueChange = { apiKeyInput = it; error = null },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = {
                    Text(
                        text = if (settings.hasKey) "已加密保存，留空则保持不变" else "sk-...",
                        color = Muted.copy(alpha = 0.7f)
                    )
                },
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { showKey = !showKey }) {
                        Icon(
                            imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (showKey) "隐藏密钥" else "显示密钥",
                            tint = Muted
                        )
                    }
                },
                colors = fieldColors,
                shape = RoundedCornerShape(14.dp)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "仅经系统密钥库加密保存在本机，只发送到你填写的模型端点",
                style = MaterialTheme.typography.bodySmall,
                color = Muted
            )
            if (settings.hasKey) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "● 已在本机保存加密密钥（不回显）",
                        style = MaterialTheme.typography.bodySmall,
                        color = SuccessGreen,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Text("模型名", style = MaterialTheme.typography.labelMedium, color = DataCyan)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = model,
                onValueChange = { model = it; error = null },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("例如 gpt-4o-mini / qwen-vl-max", color = Muted.copy(alpha = 0.7f)) },
                colors = fieldColors,
                shape = RoundedCornerShape(14.dp)
            )

            if (settings.models.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "已发现的模型（点选填入）",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (id in settings.models) {
                        val selected = id == model
                        Text(
                            text = id,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) Ink else Ivory,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) DataCyan else Color.White.copy(alpha = 0.08f))
                                .clickable { model = id }
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SecondaryButtonWeighted(
                    text = "拉取模型",
                    loading = fetching,
                    enabled = !fetching && !testing,
                    onClick = {
                        scope.launch {
                            fetching = true
                            error = null
                            statusMessage = null
                            val result = viewModel.fetchModels(apiUrl, apiKeyInput)
                            fetching = false
                            result.onSuccess { models ->
                                statusMessage = (
                                    if (models.isEmpty()) {
                                        "连接成功，但端点没有返回模型列表，请手动填写模型名"
                                    } else {
                                        "已发现 ${models.size} 个模型，点选下方模型即可填入"
                                    }
                                    ) to true
                            }.onFailure { e ->
                                statusMessage = (e.message ?: "拉取模型失败") to false
                            }
                        }
                    }
                )
                SecondaryButtonWeighted(
                    text = "测试连接",
                    loading = testing,
                    enabled = !fetching && !testing,
                    onClick = {
                        scope.launch {
                            testing = true
                            error = null
                            statusMessage = null
                            val result = viewModel.testModelConnection(apiUrl, model, apiKeyInput)
                            testing = false
                            statusMessage = result.message to result.success
                        }
                    }
                )
            }

            if (statusMessage != null) {
                val (message, ok) = statusMessage!!
                Spacer(Modifier.height(10.dp))
                GlassCard(borderColor = (if (ok) SuccessGreen else Danger).copy(alpha = 0.5f)) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (ok) SuccessGreen else Danger
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            Text("声音分析模型（可选）", style = MaterialTheme.typography.labelMedium, color = DataCyan)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "先把 6 秒录音交给专门的声音模型，再把它的文字结果随 4 帧画面与传感器一起发给主模型。" +
                    "填 base（如 MiniMax https://api.minimax.cn/v1）或 …/speech_to_text、…/audio/transcriptions → ASR 转写；" +
                    "填 …/chat/completions → 音频理解（可描述环境声与声学事件）。留空则把 WAV 直接发给主模型。",
                style = MaterialTheme.typography.bodySmall,
                color = Muted
            )
            Spacer(Modifier.height(8.dp))
            Text("声音分析 API URL", style = MaterialTheme.typography.labelMedium, color = DataCyan)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = audioApiUrl,
                onValueChange = { audioApiUrl = it; error = null },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("https://api.minimax.cn/v1 或 …/v1/chat/completions", color = Muted.copy(alpha = 0.7f)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                colors = fieldColors,
                shape = RoundedCornerShape(14.dp)
            )
            Spacer(Modifier.height(12.dp))
            Text("声音分析 API KEY（可选）", style = MaterialTheme.typography.labelMedium, color = DataCyan)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = audioKeyInput,
                onValueChange = { audioKeyInput = it; error = null },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = {
                    Text(
                        text = if (settings.hasAudioKey) "已加密保存，留空则保持不变" else "留空则复用主模型 API Key",
                        color = Muted.copy(alpha = 0.7f)
                    )
                },
                visualTransformation = if (showAudioKey) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { showAudioKey = !showAudioKey }) {
                        Icon(
                            imageVector = if (showAudioKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (showAudioKey) "隐藏声音密钥" else "显示声音密钥",
                            tint = Muted
                        )
                    }
                },
                colors = fieldColors,
                shape = RoundedCornerShape(14.dp)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (settings.hasAudioKey) {
                    "● 已在本机保存加密的声音分析密钥（不回显）"
                } else {
                    "仅经系统密钥库加密保存在本机；留空时使用上面配置的主模型 API Key"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (settings.hasAudioKey) SuccessGreen else Muted
            )
            Spacer(Modifier.height(12.dp))
            Text("声音分析模型名", style = MaterialTheme.typography.labelMedium, color = DataCyan)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = audioModel,
                onValueChange = { audioModel = it; error = null },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("例如 asr-1.0（ASR）/ qwen3.8-omni-flash（音频理解）", color = Muted.copy(alpha = 0.7f)) },
                colors = fieldColors,
                shape = RoundedCornerShape(14.dp)
            )

            Spacer(Modifier.height(16.dp))
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("使用语音（听觉）", style = MaterialTheme.typography.titleMedium, color = Ivory)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "开启后：已配置声音分析模型时先由它处理声音，再把文字结果随画面与传感器发给主模型；未配置时把 WAV 直接发给主模型。关闭后不处理也不发送语音。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = sendAudio,
                        onCheckedChange = { sendAudio = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Ink,
                            checkedTrackColor = DataCyan,
                            uncheckedThumbColor = Muted,
                            uncheckedTrackColor = Color.White.copy(alpha = 0.12f)
                        )
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            GlassCard {
                Text("录制时长", style = MaterialTheme.typography.titleMedium, color = Ivory)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "默认 6 秒，最长 8 秒；录制满 1 秒后可以点“完成”提前结束",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (seconds in SettingsStore.MIN_CAPTURE_SECONDS..SettingsStore.MAX_CAPTURE_SECONDS) {
                        val selected = seconds == captureSeconds
                        Text(
                            text = "$seconds 秒",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) Ink else Ivory,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) DataCyan else Color.White.copy(alpha = 0.08f))
                                .clickable { captureSeconds = seconds }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            GlassCard {
                Text("调试模式与提示词", style = MaterialTheme.typography.titleMedium, color = Ivory)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "调用接口没有返回结果时，可在调试页查看每次请求与响应报文（图片、音频 base64 会省略，仅保存在内存）；也可以在那里修改主模型的系统提示词。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted
                )
                Spacer(Modifier.height(10.dp))
                SecondaryButton(
                    text = "打开调试与提示词",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onOpenDebug
                )
            }

            if (error != null) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = error!!,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Danger
                )
            }
            if (!error.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
            } else {
                Spacer(Modifier.height(16.dp))
            }

            PrimaryButton(
                text = "保存配置",
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val err = viewModel.saveModelConfig(
                        apiUrl,
                        model,
                        apiKeyInput,
                        sendAudio,
                        captureSeconds,
                        audioApiUrl,
                        audioModel,
                        audioKeyInput
                    )
                    if (err != null) {
                        error = err
                        statusMessage = null
                    } else {
                        onSaved()
                    }
                }
            )
            Spacer(Modifier.height(10.dp))
            SecondaryButton(
                text = "清除本机保存的 API Key",
                modifier = Modifier.fillMaxWidth(),
                enabled = settings.hasKey || apiKeyInput.isNotBlank(),
                contentColor = Danger,
                onClick = {
                    viewModel.clearApiKey()
                    apiKeyInput = ""
                    error = null
                    statusMessage = "已清除本机保存的 API Key" to true
                }
            )
            Spacer(Modifier.height(10.dp))
            SecondaryButton(
                text = "清除声音分析密钥",
                modifier = Modifier.fillMaxWidth(),
                enabled = settings.hasAudioKey || audioKeyInput.isNotBlank(),
                contentColor = Danger,
                onClick = {
                    viewModel.clearAudioApiKey()
                    audioKeyInput = ""
                    error = null
                    statusMessage = "已清除本机保存的声音分析密钥" to true
                }
            )

            Spacer(Modifier.height(16.dp))
            Text(
                text = "隐私说明：本应用没有服务端，也没有账号。模型请求只会发往上方你填写的端点；" +
                    "API Key 以 Android Keystore 托管的 AES-256-GCM 密钥加密，偏好文件与日志中不会出现明文。" +
                    "分析时会把最多 4 张画面帧、时间/位置标签、传感器摘要与本地记忆画像发送给主模型端点；" +
                    "若配置了声音分析模型，6 秒 WAV 会先发送到该声音分析端点，其返回文字（转写或声音描述）再随前述内容发给主模型端点；" +
                    "未配置声音分析模型时，6 秒 WAV 直接随主模型请求发送。",
                style = MaterialTheme.typography.bodySmall,
                color = Muted
            )
        }
    }
}
