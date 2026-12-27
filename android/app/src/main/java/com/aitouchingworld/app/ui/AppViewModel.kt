package com.aitouchingworld.app.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.aitouchingworld.app.AiTouchingApp
import com.aitouchingworld.app.core.AudioEndpointResolver
import com.aitouchingworld.app.core.UrlPolicy
import com.aitouchingworld.app.data.AddServerResult
import com.aitouchingworld.app.data.McpServer
import com.aitouchingworld.app.data.McpServerStore
import com.aitouchingworld.app.data.MemoryFile
import com.aitouchingworld.app.data.MemoryOption
import com.aitouchingworld.app.data.MemoryStore
import com.aitouchingworld.app.data.ModelSettings
import com.aitouchingworld.app.data.SettingsStore
import com.aitouchingworld.app.domain.AnalysisParseException
import com.aitouchingworld.app.platform.ActionExecutionException
import com.aitouchingworld.app.domain.AnalysisParser
import com.aitouchingworld.app.domain.AnswerInsight
import com.aitouchingworld.app.domain.CatalogEntry
import com.aitouchingworld.app.domain.EnvironmentInfo
import com.aitouchingworld.app.domain.KIND_ANDROID
import com.aitouchingworld.app.domain.KIND_MCP
import com.aitouchingworld.app.domain.KIND_RECORD_ONLY
import com.aitouchingworld.app.domain.LOCAL_RECORD_ONLY
import com.aitouchingworld.app.domain.LocationInfo
import com.aitouchingworld.app.domain.MemoryProfileBuilder
import com.aitouchingworld.app.domain.ObservationContext
import com.aitouchingworld.app.domain.OptionRanker
import com.aitouchingworld.app.domain.ParsedAnalysis
import com.aitouchingworld.app.domain.RankedOption
import com.aitouchingworld.app.domain.SceneInsight
import com.aitouchingworld.app.domain.ScenePromptBuilder
import com.aitouchingworld.app.domain.SensorExplainPromptBuilder
import com.aitouchingworld.app.domain.SensorGlossary
import com.aitouchingworld.app.domain.SensorMeta
import com.aitouchingworld.app.domain.SensorNote
import com.aitouchingworld.app.domain.SensorNoteParser
import com.aitouchingworld.app.domain.SensorSnapshot
import com.aitouchingworld.app.platform.CaptureFiles
import com.aitouchingworld.app.platform.CapabilityScanResult
import com.aitouchingworld.app.platform.ConnectionTestResult
import com.aitouchingworld.app.platform.DebugHttpTrace
import com.aitouchingworld.app.platform.GatewayErrorKind
import com.aitouchingworld.app.platform.GatewayException
import com.aitouchingworld.app.platform.McpAuthException
import com.aitouchingworld.app.platform.McpCandidate
import com.aitouchingworld.app.platform.McpSession
import com.aitouchingworld.app.platform.RawCapture
import com.aitouchingworld.app.platform.SensorSamplingSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import java.io.File
import java.util.UUID

data class PermissionSummary(
    val camera: Boolean = false,
    val microphone: Boolean = false,
    val location: Boolean = false
) {
    val canCapture: Boolean get() = camera && microphone

    val captureLabel: String
        get() = when {
            !camera && !microphone -> "相机、麦克风未授权"
            !camera -> "相机未授权"
            !microphone -> "麦克风未授权"
            location -> "相机、麦克风、定位已授权"
            else -> "相机、麦克风已授权 · 定位未授权"
        }

    val locationLabel: String
        get() = if (location) "定位已授权" else "定位未授权（采集时缺少位置）"
}

sealed interface SensorExplainState {
    data object Idle : SensorExplainState
    data object Working : SensorExplainState
    data class Error(val message: String) : SensorExplainState
}

sealed interface AnalysisUiState {
    data object Idle : AnalysisUiState
    data class Working(val stage: String) : AnalysisUiState
    data class Success(
        val sessionId: String,
        val scene: SceneInsight,
        val options: List<RankedOption>,
        val audioUsed: Boolean,
        val audioNote: String? = null,
        val executingIndex: Int? = null,
        val executedSuccessIndex: Int? = null,
        val attemptIndex: Int? = null,
        val attemptSuccess: Boolean = false,
        val attemptMessage: String? = null,
        val attemptKind: String? = null,
        val answer: AnswerInsight? = null
    ) : AnalysisUiState
    data class Failed(
        val message: String,
        val detail: String? = null,
        val needsConfig: Boolean = false
    ) : AnalysisUiState
}

data class AppUiState(
    val settings: ModelSettings = ModelSettings(),
    val memory: MemoryFile = MemoryFile(),
    val servers: List<McpServer> = emptyList(),
    val sensors: List<SensorMeta> = emptyList(),
    val scanning: Boolean = false,
    val scanResult: CapabilityScanResult? = null,
    val scanError: String? = null,
    val busyServerIds: Set<String> = emptySet(),
    val permissions: PermissionSummary = PermissionSummary(),
    val configNotice: String? = null,
    val analysis: AnalysisUiState = AnalysisUiState.Idle,
    val sensorNotes: Map<String, SensorNote> = emptyMap(),
    val sensorExplain: SensorExplainState = SensorExplainState.Idle,
    val debugTraces: List<DebugHttpTrace> = emptyList()
) {
    val connectedToolCount: Int get() = servers.filter { it.enabled && it.connected }.sumOf { it.tools.size }
    val memoryCount: Int get() = memory.records.size
    val aiAssistantCount: Int get() = scanResult?.aiAssistants?.size ?: 0
}

data class CaptureTarget(
    val sessionId: String,
    val clipFile: File
)

private data class LocalState(
    val sensors: List<SensorMeta> = emptyList(),
    val scanning: Boolean = false,
    val scanResult: CapabilityScanResult? = null,
    val scanError: String? = null,
    val busyServerIds: Set<String> = emptySet(),
    val permissions: PermissionSummary = PermissionSummary(),
    val configNotice: String? = null,
    val analysis: AnalysisUiState = AnalysisUiState.Idle,
    val sensorExplain: SensorExplainState = SensorExplainState.Idle
)

private class PendingCapture(
    val sessionId: String,
    val dir: File,
    val clipFile: File,
    var startedAtMs: Long = 0L,
    var sensorSession: SensorSamplingSession? = null,
    var locationDeferred: Deferred<LocationInfo>? = null
)

private class ActiveCapture(
    val sessionId: String,
    val dir: File,
    val raw: RawCapture,
    var frames: List<String>? = null,
    var wavBase64: String? = null,
    var wavExtracted: Boolean = false,
    var catalog: List<CatalogEntry> = emptyList(),
    var catalogRefs: Set<String> = emptySet()
)

private data class ExecutionOutcome(val success: Boolean, val message: String)

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as AiTouchingApp).container
    private val settingsStore = container.settingsStore
    private val memoryStore = container.memoryStore
    private val mcpServerStore = container.mcpServerStore

    private val _local = MutableStateFlow(LocalState())

    private val _captureRequests = MutableStateFlow(0)
    val captureRequests: StateFlow<Int> = _captureRequests.asStateFlow()

    val uiState: StateFlow<AppUiState> = combine(
        combine(settingsStore.state, memoryStore.data, mcpServerStore.servers) { settings, memory, servers ->
            Triple(settings, memory, servers)
        },
        combine(container.sensorNoteStore.notes, container.debugTraceStore.traces) { notes, traces ->
            notes to traces
        },
        _local
    ) { (settings, memory, servers), (sensorNotes, traces), local ->
        AppUiState(
            settings = settings,
            memory = memory,
            servers = servers,
            sensors = local.sensors,
            scanning = local.scanning,
            scanResult = local.scanResult,
            scanError = local.scanError,
            busyServerIds = local.busyServerIds,
            permissions = local.permissions,
            configNotice = local.configNotice,
            analysis = local.analysis,
            sensorNotes = sensorNotes,
            sensorExplain = local.sensorExplain,
            debugTraces = traces
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AppUiState(
            settings = settingsStore.snapshot(),
            memory = memoryStore.snapshot(),
            servers = mcpServerStore.snapshot(),
            sensors = _local.value.sensors,
            permissions = _local.value.permissions,
            sensorNotes = container.sensorNoteStore.snapshot()
        )
    )

    private val mcpSessions = mutableMapOf<String, McpSession>()
    private var pendingCapture: PendingCapture? = null
    private var activeCapture: ActiveCapture? = null
    private var analysisJob: Job? = null
    private var executionJob: Job? = null

    init {
        refreshPermissions()
        refreshSensors()
        refreshScan()
        viewModelScope.launch { reconnectEnabledServers() }
    }

    // ---------------------------------------------------------------------
    // Runtime status
    // ---------------------------------------------------------------------

    fun refreshPermissions() {
        val app = getApplication<Application>()
        fun granted(permission: String): Boolean =
            ContextCompat.checkSelfPermission(app, permission) == PackageManager.PERMISSION_GRANTED
        val summary = PermissionSummary(
            camera = granted(Manifest.permission.CAMERA),
            microphone = granted(Manifest.permission.RECORD_AUDIO),
            location = granted(Manifest.permission.ACCESS_FINE_LOCATION) ||
                granted(Manifest.permission.ACCESS_COARSE_LOCATION)
        )
        _local.update { it.copy(permissions = summary) }
    }

    fun refreshSensors() {
        viewModelScope.launch {
            val sensors = withContext(Dispatchers.IO) { container.sensorCollector.listSensors() }
            _local.update { it.copy(sensors = sensors) }
        }
    }

    /** Asks the configured main model to explain vendor/custom sensors using metadata only. */
    fun explainUnknownSensors(force: Boolean = false) {
        if (_local.value.sensorExplain is SensorExplainState.Working) return
        val sensors = _local.value.sensors
        val unknown = sensors.filter { SensorGlossary.lookup(it) == null }
        if (unknown.isEmpty()) return
        val notes = container.sensorNoteStore.snapshot()
        val pending = if (force) {
            unknown
        } else {
            unknown.filter { notes[SensorGlossary.key(it)] == null }
        }.distinctBy { SensorGlossary.key(it) }
        if (pending.isEmpty()) return

        val settings = settingsStore.snapshot()
        val apiKey = settingsStore.apiKey()
        if (!settings.configured || apiKey.isNullOrBlank()) {
            _local.update {
                it.copy(sensorExplain = SensorExplainState.Error("需要先在“模型”页配置主模型（API URL、API Key 与模型名）"))
            }
            return
        }
        _local.update { it.copy(sensorExplain = SensorExplainState.Working) }
        viewModelScope.launch {
            try {
                val payload = SensorExplainPromptBuilder.build(pending)
                val requestedKeys = pending.map { SensorGlossary.key(it) }.toSet()
                val content = container.modelGateway.completeText(
                    settings = settings,
                    apiKey = apiKey,
                    systemPrompt = payload.systemPrompt,
                    userText = payload.userText,
                    stage = "传感器解释"
                )
                val parsed = SensorNoteParser.parse(content, requestedKeys, System.currentTimeMillis())
                if (parsed.isEmpty()) throw IllegalStateException("AI 没有返回可用的传感器解释")
                container.sensorNoteStore.putAll(parsed)
                _local.update { it.copy(sensorExplain = SensorExplainState.Idle) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _local.update {
                    it.copy(
                        sensorExplain = SensorExplainState.Error(
                            sanitize(e.message.orEmpty().ifBlank { "AI 解释失败" }, apiKey)
                        )
                    )
                }
            }
        }
    }

    fun refreshScan() {
        if (_local.value.scanning) return
        _local.update { it.copy(scanning = true, scanError = null) }
        viewModelScope.launch {
            try {
                val result = container.capabilityScanner.scan()
                _local.update { it.copy(scanning = false, scanResult = result, scanError = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _local.update {
                    it.copy(scanning = false, scanError = e.message?.take(120) ?: "扫描失败")
                }
            }
        }
    }

    fun setConfigNotice(text: String?) {
        _local.update { it.copy(configNotice = text) }
    }

    fun onExternalCaptureRequest() {
        _captureRequests.update { it + 1 }
    }

    // ---------------------------------------------------------------------
    // Model configuration
    // ---------------------------------------------------------------------

    /** Returns null on success, or a user-facing validation message. */
    fun saveModelConfig(
        apiUrl: String,
        model: String,
        newApiKey: String?,
        sendAudio: Boolean,
        maxCaptureSeconds: Int,
        audioApiUrl: String = "",
        audioModel: String = "",
        newAudioKey: String? = null
    ): String? {
        val normalized = UrlPolicy.normalizeBase(apiUrl)
        UrlPolicy.validate(normalized)?.let { return it }
        if (model.isBlank()) return "请填写模型名"
        if (!settingsStore.snapshot().hasKey && newApiKey.isNullOrBlank()) return "请填写 API Key"
        val audioRaw = UrlPolicy.normalizeBase(audioApiUrl)
        var audioEndpoint = ""
        var audioModelClean = ""
        if (audioRaw.isNotBlank()) {
            UrlPolicy.validate(audioRaw)?.let { return "声音分析 API URL：$it" }
            val resolved = AudioEndpointResolver.resolve(audioRaw)
            UrlPolicy.validate(resolved.url)?.let { return "声音分析 API URL：$it" }
            audioModelClean = audioModel.trim()
            if (audioModelClean.isBlank()) return "请填写声音分析模型名（例如 MiniMax ASR 的 asr-1.0）"
            audioEndpoint = resolved.url
        }
        settingsStore.save(
            normalized,
            model,
            sendAudio,
            maxCaptureSeconds,
            newApiKey,
            audioEndpoint,
            audioModelClean,
            newAudioKey
        )
        _local.update { it.copy(configNotice = null) }
        return null
    }

    fun clearApiKey() {
        settingsStore.clearApiKey()
    }

    fun clearAudioApiKey() {
        settingsStore.clearAudioApiKey()
    }

    fun setDebugMode(enabled: Boolean) {
        settingsStore.setDebugMode(enabled)
    }

    /** Saves a custom main-analysis system prompt; blank or the default text restores the built-in one. */
    fun saveCustomPrompt(text: String) {
        val trimmed = text.trim()
        val normalized = if (trimmed == ScenePromptBuilder.defaultSystemPrompt().trim()) "" else trimmed
        settingsStore.saveCustomPrompt(normalized)
    }

    fun clearDebugTraces() {
        container.debugTraceStore.clear()
    }

    suspend fun fetchModels(apiUrl: String, apiKeyInput: String?): Result<List<String>> {
        val normalized = UrlPolicy.normalizeBase(apiUrl)
        UrlPolicy.validate(normalized)?.let { return Result.failure(IllegalArgumentException(it)) }
        val key = apiKeyInput?.takeIf { it.isNotBlank() }?.trim() ?: settingsStore.apiKey()
            ?: return Result.failure(IllegalArgumentException("请先填写 API Key"))
        return try {
            val models = container.modelGateway.fetchModels(normalized, key)
            settingsStore.cacheModels(models)
            Result.success(models)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun testModelConnection(
        apiUrl: String,
        model: String,
        apiKeyInput: String?
    ): ConnectionTestResult {
        val normalized = UrlPolicy.normalizeBase(apiUrl)
        UrlPolicy.validate(normalized)?.let { return ConnectionTestResult(false, it) }
        val key = apiKeyInput?.takeIf { it.isNotBlank() }?.trim() ?: settingsStore.apiKey()
            ?: return ConnectionTestResult(false, "请先填写 API Key")
        val persisted = settingsStore.snapshot()
        val settings = ModelSettings(
            apiUrl = normalized,
            model = model.trim(),
            sendAudio = persisted.sendAudio,
            maxCaptureSeconds = persisted.maxCaptureSeconds,
            models = persisted.models,
            hasKey = true
        )
        val result = container.modelGateway.testConnection(settings, key)
        if (result.success && result.models.isNotEmpty()) {
            settingsStore.cacheModels(result.models)
        }
        return result
    }

    // ---------------------------------------------------------------------
    // MCP servers
    // ---------------------------------------------------------------------

    suspend fun reconnectEnabledServers() {
        for (server in mcpServerStore.snapshot()) {
            if (server.enabled && !server.connected) {
                connectServerInternal(server.id)
            }
        }
    }

    suspend fun connectServer(id: String) {
        connectServerInternal(id)
    }

    private suspend fun connectServerInternal(id: String) {
        if (id in _local.value.busyServerIds) return
        val server = mcpServerStore.snapshot().firstOrNull { it.id == id } ?: return
        _local.update { it.copy(busyServerIds = it.busyServerIds + id) }
        try {
            val session = container.mcpClient.connect(server, mcpServerStore.token(id))
            mcpSessions[id] = session
            mcpServerStore.updateRuntime(id, connected = true, tools = session.tools, error = null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mcpSessions.remove(id)
            mcpServerStore.updateRuntime(
                id,
                connected = false,
                tools = null,
                error = e.message?.take(160) ?: "连接失败"
            )
        } finally {
            _local.update { it.copy(busyServerIds = it.busyServerIds - id) }
        }
    }

    /** Returns null on success (server added and connection attempted), or an error message. */
    suspend fun addServer(name: String, url: String, token: String?): String? {
        return when (val result = mcpServerStore.add(name, url, token)) {
            is AddServerResult.Failure -> result.message
            is AddServerResult.Success -> {
                connectServerInternal(result.server.id)
                null
            }
        }
    }

    suspend fun addDiscoveredCandidate(candidate: McpCandidate): String? {
        val endpoint = candidate.endpoint ?: return "该声明没有可连接的 HTTP(S) 端点，请手动填写"
        val name = "${candidate.appLabel} MCP".take(40)
        return when (
            val result = mcpServerStore.add(
                name = name,
                url = endpoint,
                token = null,
                origin = "discovered",
                sourcePackage = candidate.packageName
            )
        ) {
            is AddServerResult.Failure -> result.message
            is AddServerResult.Success -> {
                connectServerInternal(result.server.id)
                null
            }
        }
    }

    suspend fun removeServer(id: String) {
        mcpSessions.remove(id)
        mcpServerStore.remove(id)
    }

    suspend fun setServerEnabled(id: String, enabled: Boolean) {
        mcpServerStore.setEnabled(id, enabled)
        if (!enabled) {
            mcpSessions.remove(id)
        } else {
            val server = mcpServerStore.snapshot().firstOrNull { it.id == id }
            if (server != null && !server.connected) connectServerInternal(id)
        }
    }

    // ---------------------------------------------------------------------
    // Memory
    // ---------------------------------------------------------------------

    fun clearMemory() {
        viewModelScope.launch { memoryStore.clear() }
    }

    // ---------------------------------------------------------------------
    // Capture lifecycle
    // ---------------------------------------------------------------------

    /** Prepares a fresh private session directory and discards anything older. */
    fun prepareCaptureTarget(): CaptureTarget? {
        cancelPendingCapture()
        discardActiveCapture()
        val now = System.currentTimeMillis()
        runCatching { CaptureFiles.cleanupExpired(container.cacheDir, now) }
        val sessionId = "s" + UUID.randomUUID().toString().replace("-", "").take(12)
        val dir = CaptureFiles.createSessionDir(container.cacheDir, sessionId)
        val file = CaptureFiles.clipFile(dir)
        pendingCapture = PendingCapture(sessionId = sessionId, dir = dir, clipFile = file)
        _local.update { it.copy(analysis = AnalysisUiState.Idle) }
        return CaptureTarget(sessionId = sessionId, clipFile = file)
    }

    /** Called when the camera really starts recording: begins sensor sampling and location wait. */
    fun markRecordingStarted() {
        val pending = pendingCapture ?: return
        if (pending.startedAtMs != 0L) return
        pending.startedAtMs = System.currentTimeMillis()
        pending.sensorSession = runCatching { container.sensorCollector.startSampling() }.getOrNull()
        pending.locationDeferred = viewModelScope.async {
            runCatching { container.locationSampler.sample(4_000L) }
                .getOrElse { LocationInfo(available = false, note = "定位失败") }
        }
    }

    fun cancelCapture() {
        cancelPendingCapture()
        _local.update { it.copy(analysis = AnalysisUiState.Idle) }
    }

    /**
     * Stops sensor sampling and starts the analysis coroutine. The caller navigates to the result
     * route right after this call; [AnalysisUiState.Working] is set synchronously.
     */
    fun onRecordingFinalized(success: Boolean, errorMessage: String?, durationMs: Long) {
        val pending = pendingCapture ?: return
        pendingCapture = null
        val snapshot = pending.sensorSession?.stop() ?: SensorSnapshot()
        pending.sensorSession = null
        val clipOk = pending.clipFile.exists() && pending.clipFile.length() > 0L
        if (!success || !clipOk) {
            pending.locationDeferred?.cancel()
            CaptureFiles.deleteRecursively(pending.dir)
            _local.update { it.copy(analysis = AnalysisUiState.Idle) }
            return
        }
        val endedAtMs = System.currentTimeMillis()
        val startedAtMs = if (pending.startedAtMs > 0L) {
            pending.startedAtMs
        } else {
            endedAtMs - durationMs.coerceAtLeast(1L)
        }
        val environment = container.environmentSampler.collect(endedAtMs)
        val locationDeferred = pending.locationDeferred
        _local.update { it.copy(analysis = AnalysisUiState.Working("正在整理画面、声音与传感器…")) }
        analysisJob = viewModelScope.launch {
            val location = try {
                withTimeoutOrNull(4_500L) { locationDeferred?.await() }
                    ?: container.locationSampler.bestAvailable()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LocationInfo(available = false, note = "定位失败")
            }
            val raw = RawCapture(
                sessionId = pending.sessionId,
                cacheDir = pending.dir,
                clipFile = pending.clipFile,
                startedAtMs = startedAtMs,
                endedAtMs = endedAtMs,
                sensorSnapshot = snapshot,
                location = location,
                environment = environment
            )
            activeCapture = ActiveCapture(pending.sessionId, pending.dir, raw)
            runAnalysisInternal()
        }
    }

    private fun cancelPendingCapture() {
        val pending = pendingCapture ?: return
        pendingCapture = null
        runCatching { pending.sensorSession?.stop() }
        pending.locationDeferred?.cancel()
        CaptureFiles.deleteRecursively(pending.dir)
    }

    private fun discardActiveCapture() {
        analysisJob?.cancel()
        analysisJob = null
        executionJob?.cancel()
        executionJob = null
        activeCapture?.let { CaptureFiles.deleteRecursively(it.dir) }
        activeCapture = null
    }

    /** Cancels whatever session is active and removes its raw media. */
    fun discardSession() {
        cancelPendingCapture()
        discardActiveCapture()
        _local.update { it.copy(analysis = AnalysisUiState.Idle) }
    }

    // ---------------------------------------------------------------------
    // Analysis
    // ---------------------------------------------------------------------

    fun retryAnalysis() {
        val capture = activeCapture ?: return
        if (analysisJob?.isActive == true) return
        if (_local.value.analysis is AnalysisUiState.Success) return
        _local.update { it.copy(analysis = AnalysisUiState.Working("正在重新准备感官数据…")) }
        analysisJob = viewModelScope.launch { runAnalysisInternal() }
    }

    private fun buildCatalog(builtIns: List<CatalogEntry>, servers: List<McpServer>): List<CatalogEntry> {
        val entries = ArrayList<CatalogEntry>(builtIns)
        for (server in servers) {
            if (!server.enabled || !server.connected) continue
            for (tool in server.tools.take(ScenePromptBuilder.MAX_TOOLS_PER_SERVER)) {
                entries.add(
                    CatalogEntry(
                        ref = "mcp:${server.id}:${tool.name}",
                        title = tool.name,
                        description = tool.description.ifBlank { server.name },
                        kind = KIND_MCP,
                        serverId = server.id,
                        serverName = server.name,
                        toolName = tool.name,
                        inputSchema = tool.inputSchema
                    )
                )
            }
        }
        return entries
    }

    private fun sanitize(text: String, apiKey: String?): String {
        var out = text
        if (!apiKey.isNullOrBlank()) out = out.replace(apiKey, "***")
        out = out.replace(Regex("(?i)bearer\\s+[A-Za-z0-9._\\-]+"), "Bearer ***")
        return out.take(240)
    }

    private suspend fun runAnalysisInternal() {
        val capture = activeCapture ?: return
        val settings = settingsStore.snapshot()
        val apiKey = settingsStore.apiKey()
        if (!settings.configured || apiKey.isNullOrBlank()) {
            container.debugTraceStore.recordLocal("分析前置检查", "模型尚未配置完整：缺少 API URL、API Key 或模型名，未发起网络请求")
            _local.update {
                it.copy(
                    analysis = AnalysisUiState.Failed(
                        message = "模型尚未配置完整，请先填写 API URL、API Key 与模型名",
                        needsConfig = true
                    )
                )
            }
            return
        }

        val frames = capture.frames ?: withContext(Dispatchers.IO) {
            container.frameExtractor.extractFramesBase64(capture.raw.clipFile)
        }.also { capture.frames = it }
        if (frames.isEmpty()) {
            container.debugTraceStore.recordLocal("分析前置检查", "没能从录制片段里提取到画面，未发起网络请求")
            _local.update {
                it.copy(analysis = AnalysisUiState.Failed("没能从录制片段里提取到画面，请重试或重新录制"))
            }
            return
        }

        val wavBase64: String? = if (settings.sendAudio) {
            if (!capture.wavExtracted) {
                capture.wavBase64 = withContext(Dispatchers.IO) {
                    container.audioExtractor.extractWavBase64(capture.raw.clipFile)
                }
                capture.wavExtracted = true
            }
            capture.wavBase64
        } else {
            null
        }
        val scan = _local.value.scanResult ?: runCatching { container.capabilityScanner.scan() }.getOrNull()
        if (scan != null) _local.update { it.copy(scanResult = scan) }
        val catalog = buildCatalog(scan?.builtInEntries.orEmpty(), mcpServerStore.snapshot())
        val catalogRefs = ScenePromptBuilder.buildCatalog(catalog).refs
        capture.catalog = catalog
        capture.catalogRefs = catalogRefs

        val profile = MemoryProfileBuilder.build(memoryStore.snapshot().records)

        // Optional audio-analysis stage: WAV -> dedicated speech/audio model -> text evidence for the main model.
        var preAudioNote: String? = null
        var audioWavForMain: String? = null
        var audioAnalysisKind: String? = null
        var audioAnalysisText: String? = null
        if (!settings.sendAudio) {
            preAudioNote = "你关闭了“发送语音”，本次只依据画面、传感器与文字判断。"
        } else if (wavBase64 == null) {
            preAudioNote = "音频提取失败或片段没有音轨，本次只依据画面与传感器判断。"
        } else if (settings.audioConfigured) {
            val audioKey = settingsStore.audioApiKey() ?: apiKey
            val endpoint = AudioEndpointResolver.resolve(settings.audioApiUrl)
            _local.update { it.copy(analysis = AnalysisUiState.Working("正在用声音分析模型处理音频…")) }
            try {
                val stage = container.speechClient.analyze(endpoint, audioKey, settings.audioModel, wavBase64)
                audioAnalysisKind = stage.kind
                audioAnalysisText = stage.text
            } catch (e: CancellationException) {
                throw e
            } catch (e: GatewayException) {
                val reason = sanitize(sanitize(e.message ?: "请求失败", audioKey), apiKey)
                preAudioNote = "声音分析模型调用失败（$reason），本次只依据画面与传感器判断。"
            } catch (e: Exception) {
                val reason = sanitize(sanitize(e.message.orEmpty().ifBlank { "未知错误" }, audioKey), apiKey)
                preAudioNote = "声音分析模型调用失败（$reason），本次只依据画面与传感器判断。"
            }
        } else {
            // No dedicated audio model configured: keep the legacy path that attaches the WAV to the main request.
            audioWavForMain = wavBase64
        }

        val observation = ObservationContext(
            capturedAtMs = capture.raw.startedAtMs,
            durationMs = (capture.raw.endedAtMs - capture.raw.startedAtMs).coerceAtLeast(1L),
            environment = capture.raw.environment,
            location = capture.raw.location,
            sensors = capture.raw.sensorSnapshot,
            audioIncluded = audioAnalysisKind != null || audioWavForMain != null,
            audioNote = preAudioNote,
            frameCount = frames.size,
            audioAnalysisKind = audioAnalysisKind,
            audioAnalysis = audioAnalysisText
        )
        val prompt = ScenePromptBuilder.build(
            observation = observation,
            catalog = catalog,
            memory = profile,
            audioAttached = audioWavForMain != null,
            customSystemPrompt = settings.customSystemPrompt
        )

        _local.update { it.copy(analysis = AnalysisUiState.Working("正在把画面、声音与传感器交给模型…")) }
        var accepted: ParsedAnalysis? = null
        val accept: (String) -> Boolean = { content ->
            val parsed = runCatching { AnalysisParser.parse(content, catalogRefs) }.getOrNull()
            if (parsed != null) {
                accepted = parsed
                true
            } else {
                false
            }
        }

        try {
            val result = container.modelGateway.analyze(
                settings = settings,
                apiKey = apiKey,
                prompt = prompt,
                framesBase64 = frames,
                audioWavBase64 = audioWavForMain,
                accept = accept,
                onStage = { stage ->
                    _local.update { local ->
                        if (local.analysis is AnalysisUiState.Working) {
                            local.copy(analysis = AnalysisUiState.Working(stage))
                        } else {
                            local
                        }
                    }
                }
            )
            val parsedFinal = accepted ?: AnalysisParser.parse(result.content, catalogRefs)
            val ranked = OptionRanker.rank(parsedFinal.options, profile)
            val scene = parsedFinal.scene
            val memoryOptions = ranked.map {
                MemoryOption(
                    ref = it.ref,
                    title = it.option.title,
                    subtitle = it.option.subtitle,
                    isFallback = it.isFallback
                )
            }
            memoryStore.recordOffered(
                sessionId = capture.sessionId,
                sceneTitle = scene.title,
                sceneSummary = scene.summary,
                sceneTags = scene.signals,
                timeBucket = observation.environment.timeBucket,
                locationLabel = capture.raw.location.address?.takeIf { it.isNotBlank() } ?: "位置未知",
                networkType = observation.environment.networkType,
                options = memoryOptions,
                createdAt = capture.raw.endedAtMs
            )
            val finalAudioNote = when {
                preAudioNote != null -> preAudioNote
                audioAnalysisKind == ScenePromptBuilder.AUDIO_KIND_ASR && audioAnalysisText.isNullOrBlank() ->
                    "语音分析模型未识别到人声；空转写不代表现场安静，本次结合画面与传感器判断。"
                audioAnalysisKind == ScenePromptBuilder.AUDIO_KIND_ASR ->
                    "语音已由语音分析模型（${settings.audioModel}）转写为文字，随画面与传感器一起送给主模型。"
                audioAnalysisKind == ScenePromptBuilder.AUDIO_KIND_DESCRIPTION ->
                    "声音已由音频理解模型（${settings.audioModel}）分析为文字，随画面与传感器一起送给主模型。"
                result.audioRejected -> "模型端点不接受音频，已改用画面与传感器完成分析。"
                else -> null
            }
            _local.update {
                it.copy(
                    analysis = AnalysisUiState.Success(
                        sessionId = capture.sessionId,
                        scene = scene,
                        options = ranked,
                        audioUsed = result.usedAudio || audioAnalysisKind != null,
                        audioNote = finalAudioNote,
                        answer = parsedFinal.answer
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: AnalysisParseException) {
            _local.update {
                it.copy(
                    analysis = AnalysisUiState.Failed(
                        message = "模型返回格式无法解析，请重试分析（可查看调试日志中的响应报文）",
                        detail = sanitize(e.message.orEmpty().take(160), apiKey)
                    )
                )
            }
        } catch (e: GatewayException) {
            val needsConfig = e.kind == GatewayErrorKind.AUTH || e.kind == GatewayErrorKind.NOT_CONFIGURED
            _local.update {
                it.copy(
                    analysis = AnalysisUiState.Failed(
                        message = sanitize(e.message ?: "模型请求失败", apiKey),
                        detail = e.detail?.takeIf { d -> d.isNotBlank() }?.let { d -> sanitize(d, apiKey) }
                            ?: e.httpCode?.let { code -> "HTTP $code" },
                        needsConfig = needsConfig
                    )
                )
            }
        } catch (e: Exception) {
            _local.update {
                it.copy(
                    analysis = AnalysisUiState.Failed(
                        "分析时发生意外错误：${sanitize(e.message.orEmpty().take(120), apiKey)}"
                    )
                )
            }
        }
    }

    // ---------------------------------------------------------------------
    // Execution (only after an explicit user tap)
    // ---------------------------------------------------------------------

    fun selectOption(index: Int) {
        val state = _local.value.analysis as? AnalysisUiState.Success ?: return
        if (state.executingIndex != null || state.executedSuccessIndex != null) return
        val ranked = state.options.getOrNull(index) ?: return
        val capture = activeCapture ?: return
        val option = ranked.option
        val kind = when {
            ranked.isFallback || option.ref == LOCAL_RECORD_ONLY -> KIND_RECORD_ONLY
            option.ref.startsWith("mcp:") -> EXEC_KIND_MCP
            else -> KIND_ANDROID
        }
        _local.update {
            it.copy(
                analysis = state.copy(
                    executingIndex = index,
                    attemptIndex = index,
                    attemptSuccess = false,
                    attemptMessage = null,
                    attemptKind = kind
                )
            )
        }
        executionJob?.cancel()
        executionJob = viewModelScope.launch {
            memoryStore.recordSelection(capture.sessionId, option.ref, option.title)
            val outcome = try {
                executeOption(ranked, capture)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ExecutionOutcome(false, e.message?.take(160) ?: "执行失败")
            }
            memoryStore.recordExecution(capture.sessionId, kind, outcome.success, outcome.message)
            _local.update { local ->
                val current = local.analysis as? AnalysisUiState.Success ?: return@update local
                local.copy(
                    analysis = current.copy(
                        executingIndex = null,
                        executedSuccessIndex = if (outcome.success) index else current.executedSuccessIndex,
                        attemptIndex = index,
                        attemptSuccess = outcome.success,
                        attemptMessage = outcome.message,
                        attemptKind = kind
                    )
                )
            }
        }
    }

    private suspend fun executeOption(ranked: RankedOption, capture: ActiveCapture): ExecutionOutcome {
        val option = ranked.option
        if (ranked.isFallback || option.ref == LOCAL_RECORD_ONLY) {
            return ExecutionOutcome(true, "已写入本地记忆")
        }

        if (option.ref.startsWith("mcp:")) {
            val parts = option.ref.split(":", limit = 3)
            if (parts.size < 3 || parts[1].isBlank() || parts[2].isBlank()) {
                return ExecutionOutcome(false, "MCP 引用无效")
            }
            val serverId = parts[1]
            val toolName = parts[2]
            if (capture.catalog.none { it.ref == option.ref }) {
                return ExecutionOutcome(false, "该工具不在本次能力目录中")
            }
            val server = mcpServerStore.snapshot().firstOrNull { it.id == serverId }
                ?: return ExecutionOutcome(false, "对应的 MCP 服务器已不存在")
            if (!server.enabled) return ExecutionOutcome(false, "该 MCP 服务器已停用")
            val arguments: JsonObject = option.arguments ?: buildJsonObject { }
            val token = mcpServerStore.token(server.id)
            return try {
                val outcome = container.mcpClient.callTool(
                    server = server,
                    token = token,
                    session = mcpSessions[server.id],
                    toolName = toolName,
                    arguments = arguments
                )
                mcpSessions[server.id] = outcome.session
                mcpServerStore.updateRuntime(
                    server.id,
                    connected = true,
                    tools = outcome.session.tools,
                    error = null
                )
                if (outcome.result.isError) {
                    ExecutionOutcome(false, outcome.result.text.ifBlank { "工具返回错误" }.take(160))
                } else {
                    ExecutionOutcome(true, outcome.result.text.ifBlank { "调用成功" }.take(160))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = sanitize(e.message ?: "MCP 调用失败", token)
                if (e is McpAuthException) {
                    mcpSessions.remove(server.id)
                    mcpServerStore.updateRuntime(server.id, connected = false, tools = null, error = message)
                }
                ExecutionOutcome(false, message)
            }
        }

        val entry = capture.catalog.firstOrNull { it.ref == option.ref }
            ?: return ExecutionOutcome(false, "该能力不在本次目录中")
        return try {
            val launched = container.intentDispatcher.launch(entry)
            ExecutionOutcome(true, launched.message)
        } catch (e: ActionExecutionException) {
            ExecutionOutcome(false, e.message ?: "无法打开该应用")
        } catch (e: Exception) {
            ExecutionOutcome(false, "无法打开该应用：${e.message.orEmpty().take(80)}")
        }
    }

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AppViewModel(application) as T
        }
    }

    companion object {
        private const val EXEC_KIND_MCP = "mcp"
    }
}
