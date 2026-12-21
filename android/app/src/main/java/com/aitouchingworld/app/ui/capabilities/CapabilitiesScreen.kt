package com.aitouchingworld.app.ui.capabilities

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.aitouchingworld.app.core.TimeText
import com.aitouchingworld.app.data.McpServer
import com.aitouchingworld.app.ui.AppUiState
import com.aitouchingworld.app.ui.AppViewModel
import com.aitouchingworld.app.ui.components.GlassCard
import com.aitouchingworld.app.ui.components.Pill
import com.aitouchingworld.app.ui.components.PrimaryButton
import com.aitouchingworld.app.ui.components.SecondaryButton
import com.aitouchingworld.app.ui.components.SecondaryButtonWeighted
import com.aitouchingworld.app.ui.components.SecondaryScreen
import com.aitouchingworld.app.ui.theme.DataBlue
import com.aitouchingworld.app.ui.theme.DataCyan
import com.aitouchingworld.app.ui.theme.Danger
import com.aitouchingworld.app.ui.theme.HumanGold
import com.aitouchingworld.app.ui.theme.Ivory
import com.aitouchingworld.app.ui.theme.Muted
import com.aitouchingworld.app.ui.theme.SuccessGreen
import com.aitouchingworld.app.platform.McpCandidate
import kotlinx.coroutines.launch

@Composable
fun CapabilitiesScreen(
    viewModel: AppViewModel,
    state: AppUiState,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val scan = state.scanResult

    var serverName by remember { mutableStateOf("") }
    var serverUrl by remember { mutableStateOf("") }
    var serverToken by remember { mutableStateOf("") }
    var showToken by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }
    var formMessage by remember { mutableStateOf<String?>(null) }
    var formSubmitting by remember { mutableStateOf(false) }
    var candidateFeedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var addingCandidateKey by remember { mutableStateOf<String?>(null) }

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
        title = "能力",
        subtitle = "AI 助手 · MCP · 内置 Android 入口",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                GlassCard(modifier = Modifier.padding(top = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "能力扫描",
                                style = MaterialTheme.typography.titleMedium,
                                color = Ivory
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = when {
                                    state.scanning && scan == null -> "正在扫描已安装应用…"
                                    scan == null -> "尚未完成扫描"
                                    else -> "已扫描 ${scan.installedPackageCount} 个已安装包 · ${TimeText.shortClock(scan.scannedAtMs)}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = Muted
                            )
                        }
                        SecondaryButton(
                            text = if (state.scanning) "扫描中" else "重新扫描",
                            enabled = !state.scanning,
                            loading = state.scanning,
                            onClick = { viewModel.refreshScan() }
                        )
                    }
                    if (state.scanError != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "扫描异常：${state.scanError}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Danger
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "AI 助手 ${scan?.aiAssistants?.size ?: 0} · MCP 声明 ${scan?.mcpCandidates?.size ?: 0} · 内置入口 ${scan?.builtInEntries?.size ?: 0}",
                        style = MaterialTheme.typography.labelSmall,
                        color = DataCyan
                    )
                }
            }

            // ---------------- 用户已配置的 MCP 服务器 ----------------
            item {
                SectionLabel("我的 MCP 服务器 · ${state.servers.size}")
            }
            if (state.servers.isEmpty()) {
                item {
                    GlassCard {
                        Text(
                            text = "还没有 HTTP MCP 服务器",
                            style = MaterialTheme.typography.titleMedium,
                            color = Ivory
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "在下方手动添加，或从扫描结果确认添加带 HTTP(S) 端点的候选。只有已启用的服务器工具才会进入模型能力目录，且只在用户点选后调用。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted
                        )
                    }
                }
            }
            items(state.servers, key = { it.id }) { server ->
                ServerCard(
                    server = server,
                    busy = server.id in state.busyServerIds,
                    onConnect = { scope.launch { viewModel.connectServer(server.id) } },
                    onToggle = { enabled -> scope.launch { viewModel.setServerEnabled(server.id, enabled) } },
                    onDelete = { scope.launch { viewModel.removeServer(server.id) } }
                )
            }

            // ---------------- 手动添加 ----------------
            item {
                SectionLabel("手动添加 HTTP MCP 服务器")
            }
            item {
                GlassCard {
                    Text("名称", style = MaterialTheme.typography.labelSmall, color = Muted)
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = serverName,
                        onValueChange = { serverName = it; formError = null; formMessage = null },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("例如 出行助手", color = Muted.copy(alpha = 0.7f)) },
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("URL（Streamable HTTP 单端点）", style = MaterialTheme.typography.labelSmall, color = Muted)
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it; formError = null; formMessage = null },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("https://mcp.example.com/mcp", color = Muted.copy(alpha = 0.7f)) },
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("Bearer Token（可选）", style = MaterialTheme.typography.labelSmall, color = Muted)
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = serverToken,
                        onValueChange = { serverToken = it; formError = null; formMessage = null },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("留空表示不带鉴权头", color = Muted.copy(alpha = 0.7f)) },
                        visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            androidx.compose.material3.IconButton(onClick = { showToken = !showToken }) {
                                Text(
                                    text = if (showToken) "隐藏" else "显示",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DataCyan
                                )
                            }
                        },
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Token 仅经系统密钥库加密保存在本机，不写入服务器配置文件；请求只会发往你填写的地址。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "仅支持 Streamable HTTP（application/json 或 text/event-stream 响应）；不支持 stdio、OAuth 授权流程与旧式双端点 SSE。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted
                    )
                    if (formError != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(formError.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = Danger)
                    }
                    if (formMessage != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(formMessage.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = SuccessGreen)
                    }
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton(
                        text = "添加并连接",
                        modifier = Modifier.fillMaxWidth(),
                        loading = formSubmitting,
                        onClick = {
                            scope.launch {
                                formSubmitting = true
                                formError = null
                                formMessage = null
                                val err = viewModel.addServer(serverName, serverUrl, serverToken)
                                formSubmitting = false
                                if (err != null) {
                                    formError = err
                                } else {
                                    serverName = ""
                                    serverUrl = ""
                                    serverToken = ""
                                    formMessage = "已添加服务器并完成首次连接尝试，状态见上方列表。"
                                }
                            }
                        }
                    )
                }
            }

            // ---------------- 内置 Android 能力 ----------------
            item {
                SectionLabel("内置 Android 入口 · ${scan?.builtInEntries?.size ?: 0}")
            }
            val builtIns = scan?.builtInEntries.orEmpty()
            if (builtIns.isEmpty()) {
                item {
                    GlassCard {
                        Text(
                            text = "未发现已安装的内置目录应用",
                            style = MaterialTheme.typography.titleMedium,
                            color = Ivory
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "内置目录只包含固定白名单（支付宝乘车码、各品牌钱包、微信、美团、点评、饿了么、高德、滴滴、携程、12306、淘宝、京东、Google 地图），且仅对已安装应用开放。未安装的条目不会出现在模型目录里。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted
                        )
                    }
                }
            } else {
                items(builtIns, key = { it.ref }) { entry ->
                    GlassCard {
                        Text(entry.title, style = MaterialTheme.typography.titleMedium, color = Ivory)
                        Spacer(Modifier.height(3.dp))
                        Text(entry.ref, style = MaterialTheme.typography.labelSmall, color = DataCyan)
                        Spacer(Modifier.height(5.dp))
                        Text(entry.description, style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
            }

            // ---------------- AI 助手 ----------------
            item {
                SectionLabel("已发现的 AI 助手 · ${scan?.aiAssistants?.size ?: 0}")
            }
            val assistants = scan?.aiAssistants.orEmpty()
            if (assistants.isEmpty()) {
                item {
                    GlassCard {
                        Text(
                            text = "未发现 AI 助手应用",
                            style = MaterialTheme.typography.titleMedium,
                            color = Ivory
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "识别依据：已知助手包名、应用名称关键词，以及系统默认助手 / 语音交互服务角色。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted
                        )
                    }
                }
            } else {
                items(assistants, key = { it.packageName }) { assistant ->
                    GlassCard {
                        Text(assistant.label, style = MaterialTheme.typography.titleMedium, color = Ivory)
                        Spacer(Modifier.height(2.dp))
                        Text(assistant.packageName, style = MaterialTheme.typography.labelSmall, color = DataCyan)
                        Spacer(Modifier.height(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            for (evidence in assistant.evidences) {
                                Pill(text = evidence, color = DataBlue)
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "仅作发现展示：本应用不会自动操控其他 AI 助手。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted
                        )
                    }
                }
            }

            // ---------------- MCP 声明扫描 ----------------
            item {
                SectionLabel("应用声明的 MCP · ${scan?.mcpCandidates?.size ?: 0}")
            }
            if (candidateFeedback != null) {
                item {
                    val (msg, ok) = candidateFeedback!!
                    GlassCard(borderColor = (if (ok) SuccessGreen else Danger).copy(alpha = 0.5f)) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (ok) SuccessGreen else Danger
                        )
                    }
                }
            }
            val candidates = scan?.mcpCandidates.orEmpty()
            if (candidates.isEmpty()) {
                item {
                    GlassCard {
                        Text(
                            text = "未发现声明 MCP 的应用组件",
                            style = MaterialTheme.typography.titleMedium,
                            color = Ivory
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "扫描范围：所有已安装应用的导出 Activity / Service / Receiver / Provider 的 intent filter 与 meta-data（action、scheme 或 meta-data 键含 mcp）。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted
                        )
                    }
                }
            } else {
                items(candidates, key = { "${it.packageName}|${it.componentName}" }) { candidate ->
                    val key = "${candidate.packageName}|${candidate.componentName}"
                    CandidateCard(
                        candidate = candidate,
                        adding = addingCandidateKey == key,
                        onAdd = {
                            scope.launch {
                                addingCandidateKey = key
                                candidateFeedback = null
                                val err = viewModel.addDiscoveredCandidate(candidate)
                                addingCandidateKey = null
                                candidateFeedback = if (err != null) {
                                    err to false
                                } else {
                                    "已添加「${candidate.appLabel} MCP」并尝试连接，状态见“我的 MCP 服务器”。" to true
                                }
                            }
                        }
                    )
                }
            }

            // ---------------- AppFunctions 说明 ----------------
            item {
                GlassCard(borderColor = HumanGold.copy(alpha = 0.36f)) {
                    Text(
                        text = "关于 Android 16+ 的 AppFunctions",
                        style = MaterialTheme.typography.titleMedium,
                        color = HumanGold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Android 16 起，AppFunctions 被视作系统级的 MCP 等价物。但枚举或调用其他应用声明的 AppFunctions 需要特权权限 EXECUTE_APP_FUNCTIONS，只对系统授权的助手开放；普通第三方应用只能调用自身声明的 AppFunctions。\n\n" +
                            "因此本应用不会、也不能枚举或调用其他 App 的 AppFunctions，不会把它们显示为可用工具，只会如实展示上面基于公开组件信息发现的 MCP 声明。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = DataCyan,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
    )
}

@Composable
private fun ServerCard(
    server: McpServer,
    busy: Boolean,
    onConnect: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = server.name,
                style = MaterialTheme.typography.titleMedium,
                color = Ivory,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            when {
                !server.enabled -> Pill("已停用", Muted)
                busy -> Pill("连接中…", DataCyan)
                server.connected -> Pill("已连接 · ${server.tools.size} 个工具", SuccessGreen)
                else -> Pill("未连接", HumanGold)
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(server.url, style = MaterialTheme.typography.labelSmall, color = DataBlue)
        Spacer(Modifier.height(5.dp))
        Text(
            text = if (server.origin == "discovered") {
                "来源：扫描自 ${server.sourcePackage ?: "已安装应用"}（由你确认后添加）"
            } else {
                "来源：手动添加 · Token 仅加密保存在本机"
            },
            style = MaterialTheme.typography.bodySmall,
            color = Muted
        )
        if (!server.lastError.isNullOrBlank() && !server.connected) {
            Spacer(Modifier.height(5.dp))
            Text(
                text = "最近失败：${server.lastError}",
                style = MaterialTheme.typography.bodySmall,
                color = Danger
            )
        }
        if (server.connected && server.tools.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            for (tool in server.tools) {
                Text(
                    text = "· ${tool.name}",
                    style = MaterialTheme.typography.labelSmall,
                    color = DataCyan
                )
                if (tool.description.isNotBlank()) {
                    Text(
                        text = tool.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                        maxLines = 2
                    )
                }
            }
        } else if (!server.connected && server.tools.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "有 ${server.tools.size} 个上次缓存的工具；重新连接成功后才会进入模型目录。",
                style = MaterialTheme.typography.bodySmall,
                color = Muted
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (server.enabled) {
                SecondaryButtonWeighted(
                    text = if (server.connected) "重连" else "连接",
                    enabled = !busy,
                    loading = busy,
                    onClick = onConnect
                )
            }
            SecondaryButtonWeighted(
                text = if (server.enabled) "停用" else "启用",
                enabled = !busy,
                onClick = { onToggle(!server.enabled) }
            )
            SecondaryButtonWeighted(
                text = "删除",
                enabled = !busy,
                contentColor = Danger,
                onClick = onDelete
            )
        }
    }
}

@Composable
private fun CandidateCard(
    candidate: McpCandidate,
    adding: Boolean,
    onAdd: () -> Unit
) {
    GlassCard {
        Text(
            text = "${candidate.appLabel} · ${candidate.componentType}",
            style = MaterialTheme.typography.titleMedium,
            color = Ivory
        )
        Spacer(Modifier.height(2.dp))
        Text(candidate.packageName, style = MaterialTheme.typography.labelSmall, color = DataCyan)
        Spacer(Modifier.height(2.dp))
        Text(candidate.componentName, style = MaterialTheme.typography.labelSmall, color = Muted)
        Spacer(Modifier.height(6.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Pill(text = candidate.reason, color = DataBlue)
            if (candidate.callable && candidate.endpoint != null) {
                Pill(text = "发现 HTTP 端点", color = SuccessGreen)
            } else {
                Pill(text = "仅声明，需手动填写端点", color = HumanGold)
            }
        }
        if (candidate.endpoint != null) {
            Spacer(Modifier.height(6.dp))
            Text(candidate.endpoint, style = MaterialTheme.typography.labelSmall, color = Ivory)
        }
        if (candidate.callable && candidate.endpoint != null) {
            Spacer(Modifier.height(10.dp))
            SecondaryButton(
                text = "添加并连接",
                enabled = !adding,
                loading = adding,
                modifier = Modifier.fillMaxWidth(),
                onClick = onAdd
            )
        } else {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "该组件只声明了 MCP 入口，没有可用的 HTTP(S) 端点；系统不会自动向任何地址发起连接，请向应用开发者获取端点后在下方手动填写。",
                style = MaterialTheme.typography.bodySmall,
                color = Muted
            )
        }
    }
}
