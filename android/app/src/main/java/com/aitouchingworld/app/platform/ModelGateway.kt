package com.aitouchingworld.app.platform

import com.aitouchingworld.app.core.AppJson
import com.aitouchingworld.app.core.EndpointUrlResolver
import com.aitouchingworld.app.data.ModelSettings
import com.aitouchingworld.app.domain.PromptPayload
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class GatewayErrorKind {
    NOT_CONFIGURED,
    AUTH,
    RATE_LIMIT,
    TIMEOUT,
    NETWORK,
    REQUEST,
    SERVER,
    FORMAT,
    UNKNOWN
}

class GatewayException(
    val kind: GatewayErrorKind,
    message: String,
    val httpCode: Int? = null,
    val detail: String? = null
) : Exception(message)

data class ConnectionTestResult(
    val success: Boolean,
    val message: String,
    val models: List<String> = emptyList()
)

data class AnalyzeHttpResult(
    val content: String,
    val usedAudio: Boolean,
    val audioRejected: Boolean,
    val stages: List<String>
)

class ModelGateway(
    private val client: OkHttpClient = defaultClient(),
    private val traceStore: DebugTraceStore? = null
) {
    private data class HttpResult(
        val code: Int,
        val body: String,
        val headers: Headers
    )

    private class RetryState(
        var audioActive: Boolean,
        var audioFallbackUsed: Boolean = false,
        var paramFallbackUsed: Boolean = false,
        val stages: MutableList<String> = mutableListOf()
    )

    suspend fun fetchModels(apiUrl: String, apiKey: String): List<String> {
        if (apiUrl.isBlank() || apiKey.isBlank()) {
            throw GatewayException(GatewayErrorKind.NOT_CONFIGURED, "请先填写 API URL 与 API Key")
        }
        val modelsUrl = EndpointUrlResolver.resolve(apiUrl).modelsUrl
        val result = executeTracked("GET", modelsUrl, apiKey, null, "拉取模型列表", null)
        if (result.code !in 200..299) {
            throw httpException(result)
        }
        return parseModelIds(result.body)
    }

    suspend fun testConnection(settings: ModelSettings, apiKey: String): ConnectionTestResult {
        if (settings.apiUrl.isBlank() || apiKey.isBlank()) {
            return ConnectionTestResult(false, "请先填写 API URL 与 API Key")
        }
        val models: List<String>
        try {
            models = fetchModels(settings.apiUrl, apiKey)
            return ConnectionTestResult(
                success = true,
                message = if (models.isEmpty()) "连接成功（端点未返回模型列表）" else "连接成功，发现 ${models.size} 个模型",
                models = models
            )
        } catch (e: GatewayException) {
            if (e.kind == GatewayErrorKind.AUTH || e.kind == GatewayErrorKind.NOT_CONFIGURED) {
                return ConnectionTestResult(false, e.message ?: "鉴权失败")
            }
            if (settings.model.isBlank()) {
                return ConnectionTestResult(
                    false,
                    "模型列表不可用（${e.message}）。请填写模型名后再测试对话连接",
                    emptyList()
                )
            }
            return try {
                val urls = EndpointUrlResolver.resolve(settings.apiUrl)
                val probeBody = buildJsonObject {
                    put("model", settings.model)
                    put(
                        "messages",
                        JsonArray(
                            listOf(
                                jsonMessage("user", JsonPrimitive("ping"))
                            )
                        )
                    )
                    put("max_tokens", 1)
                }.toString()
                val probe = executeTracked("POST", urls.chatUrl, apiKey, probeBody, "连接测试（对话探测）", settings.model)
                if (probe.code in 200..299) {
                    ConnectionTestResult(true, "对话探测成功：模型 ${settings.model} 可用", emptyList())
                } else {
                    val err = httpException(probe)
                    ConnectionTestResult(false, "对话探测失败：${err.message}")
                }
            } catch (probeError: GatewayException) {
                ConnectionTestResult(false, "对话探测失败：${probeError.message}")
            }
        }
    }

    /**
     * Sends one multimodal analysis request. Handles audio rejection, parameter rejection and one
     * corrective format retry. [accept] returns true when [content] parses into a usable analysis.
     */
    suspend fun analyze(
        settings: ModelSettings,
        apiKey: String,
        prompt: PromptPayload,
        framesBase64: List<String>,
        audioWavBase64: String?,
        accept: (String) -> Boolean = { true },
        onStage: (String) -> Unit = {}
    ): AnalyzeHttpResult {
        if (settings.apiUrl.isBlank() || settings.model.isBlank() || apiKey.isBlank()) {
            throw GatewayException(GatewayErrorKind.NOT_CONFIGURED, "模型尚未配置完整，请先填写 API URL、API Key 与模型名")
        }
        val chatUrl = EndpointUrlResolver.resolve(settings.apiUrl).chatUrl
        val audioWanted = settings.sendAudio && !audioWavBase64.isNullOrBlank()
        val state = RetryState(audioActive = audioWanted)
        var userText = prompt.userText

        onStage("正在把画面与传感器交给模型…")
        var completion = completeWithFallback(
            chatUrl = chatUrl,
            apiKey = apiKey,
            model = settings.model,
            systemPrompt = prompt.systemPrompt,
            userText = userText,
            framesBase64 = framesBase64,
            audioWavBase64 = audioWavBase64,
            state = state,
            onStage = onStage,
            extraMessages = emptyList(),
            stageName = "主模型分析"
        )
        if (accept(completion.content)) {
            return AnalyzeHttpResult(completion.content, completion.usedAudio, state.audioFallbackUsed, state.stages.toList())
        }

        onStage("模型输出格式不理想，正在请它重新整理为 JSON…")
        state.stages += "format_retry"
        val corrective = "上一次输出无法按要求解析为 JSON。请只输出一个符合系统要求的 JSON 对象，" +
            "包含 scene；有合适能力时给出最多 3 个 options（ref 必须来自能力目录），" +
            "没有合适能力时 options 返回空数组 [] 并用 answer 给出中文描述或科普；不要 Markdown 代码块或额外文字。"
        if (state.audioFallbackUsed) {
            userText = userText + AUDIO_FALLBACK_NOTE
        }
        val extra = listOf(
            jsonMessage("assistant", JsonPrimitive(completion.content.take(6000))),
            jsonMessage("user", buildUserContent(corrective, emptyList(), null))
        )
        completion = completeWithFallback(
            chatUrl = chatUrl,
            apiKey = apiKey,
            model = settings.model,
            systemPrompt = prompt.systemPrompt,
            userText = userText,
            framesBase64 = framesBase64,
            audioWavBase64 = audioWavBase64,
            state = state,
            onStage = onStage,
            extraMessages = extra,
            stageName = "格式纠正重试"
        )
        return AnalyzeHttpResult(completion.content, completion.usedAudio, state.audioFallbackUsed, state.stages.toList())
    }

    /**
     * Plain text completion without media, used for auxiliary tasks such as explaining sensors.
     * Supports the same minimal-parameter fallback as [analyze] and records debug traces.
     */
    suspend fun completeText(
        settings: ModelSettings,
        apiKey: String,
        systemPrompt: String,
        userText: String,
        stage: String,
        maxTokens: Int = 900
    ): String {
        if (settings.apiUrl.isBlank() || settings.model.isBlank() || apiKey.isBlank()) {
            throw GatewayException(GatewayErrorKind.NOT_CONFIGURED, "模型尚未配置完整，请先填写 API URL、API Key 与模型名")
        }
        val chatUrl = EndpointUrlResolver.resolve(settings.apiUrl).chatUrl
        var minimal = false
        while (true) {
            val body = buildJsonObject {
                put("model", settings.model)
                put(
                    "messages",
                    buildJsonArray {
                        add(jsonMessage("system", JsonPrimitive(systemPrompt)))
                        add(jsonMessage("user", JsonPrimitive(userText)))
                    }
                )
                if (!minimal) {
                    put("temperature", 0.2)
                    put("max_tokens", maxTokens)
                }
            }.toString()
            val label = if (minimal) "$stage（最小请求重试）" else stage
            val result = executeTracked("POST", chatUrl, apiKey, body, label, settings.model)
            if (result.code in 200..299) return parseCompletion(result.body)
            if (result.code == 400 && !minimal && looksLikeParamIssue(result.body)) {
                minimal = true
                continue
            }
            throw httpException(result)
        }
    }

    private data class Completion(
        val content: String,
        val usedAudio: Boolean
    )

    private suspend fun completeWithFallback(
        chatUrl: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        userText: String,
        framesBase64: List<String>,
        audioWavBase64: String?,
        state: RetryState,
        onStage: (String) -> Unit,
        extraMessages: List<JsonObject>,
        stageName: String
    ): Completion {
        var text = userText
        var minimal = false
        var currentStage = stageName
        while (true) {
            val userContent = buildUserContent(
                text = text,
                framesBase64 = framesBase64,
                audioBase64 = if (state.audioActive) audioWavBase64 else null
            )
            val messages = buildJsonArray {
                add(jsonMessage("system", JsonPrimitive(systemPrompt)))
                add(jsonMessage("user", userContent))
                for (extra in extraMessages) add(extra)
            }
            val body = buildJsonObject {
                put("model", model)
                put("messages", messages)
                if (!minimal) {
                    put("temperature", 0.2)
                    put("max_tokens", 2000)
                }
            }.toString()
            val result = executeTracked("POST", chatUrl, apiKey, body, currentStage, model)

            if (result.code in 200..299) {
                return Completion(parseCompletion(result.body), state.audioActive)
            }

            if (state.audioActive && result.code in setOf(400, 415, 422) && !state.audioFallbackUsed) {
                state.audioFallbackUsed = true
                state.audioActive = false
                state.stages += "audio_fallback"
                onStage("端点不接受音频，正在改用画面与传感器重试…")
                text = text + AUDIO_FALLBACK_NOTE
                currentStage = "$stageName（去掉音频重试）"
                continue
            }

            if (result.code == 400 && !state.paramFallbackUsed && looksLikeParamIssue(result.body)) {
                state.paramFallbackUsed = true
                state.stages += "param_fallback"
                onStage("模型不接受部分请求参数，正在用最小请求体重试…")
                minimal = true
                currentStage = "$stageName（最小请求重试）"
                continue
            }

            throw httpException(result)
        }
    }

    private fun buildUserContent(text: String, framesBase64: List<String>, audioBase64: String?): JsonArray {
        val parts = mutableListOf<JsonElement>()
        parts += buildJsonObject {
            put("type", "text")
            put("text", text)
        }
        for (frame in framesBase64) {
            parts += buildJsonObject {
                put("type", "image_url")
                put(
                    "image_url",
                    buildJsonObject {
                        put("url", "data:image/jpeg;base64,$frame")
                    }
                )
            }
        }
        if (!audioBase64.isNullOrBlank()) {
            parts += buildJsonObject {
                put("type", "input_audio")
                put(
                    "input_audio",
                    buildJsonObject {
                        put("data", audioBase64)
                        put("format", "wav")
                    }
                )
            }
        }
        return JsonArray(parts)
    }

    private fun looksLikeParamIssue(body: String): Boolean {
        val lower = body.lowercase()
        return listOf(
            "temperature",
            "max_tokens",
            "max_completion_tokens",
            "response_format",
            "unsupported parameter",
            "unrecognized request argument",
            "unknown parameter",
            "invalid parameter"
        ).any { it in lower }
    }

    private fun parseCompletion(body: String): String {
        val root = try {
            AppJson.parseToJsonElement(body).jsonObject
        } catch (e: Exception) {
            throw GatewayException(
                GatewayErrorKind.FORMAT,
                "模型响应不是合法 JSON（可能是代理或网关错误页）",
                detail = body.trim().take(200)
            )
        }
        val choices = root["choices"] as? JsonArray
        if (choices == null || choices.isEmpty()) {
            val message = extractErrorMessage(body)
            throw GatewayException(
                GatewayErrorKind.SERVER,
                "模型响应缺少 choices：$message",
                detail = body.trim().take(200)
            )
        }
        val messageObj = (choices[0] as? JsonObject)?.get("message") as? JsonObject
        val content = when (val value = messageObj?.get("content")) {
            is JsonPrimitive -> value.contentOrNull.orEmpty()
            is JsonArray -> value.joinToString("") { part ->
                val obj = part as? JsonObject
                (obj?.get("text") as? JsonPrimitive)?.contentOrNull
                    ?: (obj?.get("content") as? JsonPrimitive)?.contentOrNull
                    ?: ""
            }
            else -> ""
        }
        if (content.isBlank()) {
            val finish = ((choices[0] as? JsonObject)?.get("finish_reason") as? JsonPrimitive)?.contentOrNull
            val suffix = if (!finish.isNullOrBlank()) "（finish_reason=$finish）" else ""
            throw GatewayException(
                GatewayErrorKind.FORMAT,
                "模型返回了空内容$suffix",
                detail = body.trim().take(240)
            )
        }
        return content
    }

    private fun parseModelIds(body: String): List<String> {
        val root = try {
            AppJson.parseToJsonElement(body)
        } catch (e: Exception) {
            throw GatewayException(
                GatewayErrorKind.FORMAT,
                "模型列表响应不是合法 JSON",
                detail = body.trim().take(200)
            )
        }
        val items: List<JsonElement> = when (root) {
            is JsonArray -> root.toList()
            is JsonObject -> (root["data"] as? JsonArray)?.toList()
                ?: (root["models"] as? JsonArray)?.toList()
                ?: emptyList()
            else -> emptyList()
        }
        return items.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val id = (obj["id"] as? JsonPrimitive)?.contentOrNull
                ?: (obj["name"] as? JsonPrimitive)?.contentOrNull
                ?: (obj["model"] as? JsonPrimitive)?.contentOrNull
            id?.trim()?.takeIf { it.isNotEmpty() }
        }.distinct().take(100)
    }

    private fun buildGet(url: String, apiKey: String): Request {
        return try {
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $apiKey")
                .header("Accept", "application/json")
                .get()
                .build()
        } catch (e: IllegalArgumentException) {
            throw GatewayException(GatewayErrorKind.REQUEST, "API URL 格式不正确")
        }
    }

    private fun buildPost(url: String, apiKey: String, body: String): Request {
        return try {
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $apiKey")
                .header("Accept", "application/json")
                .post(body.toRequestBody(JSON_MEDIA))
                .build()
        } catch (e: IllegalArgumentException) {
            throw GatewayException(GatewayErrorKind.REQUEST, "API URL 格式不正确")
        }
    }

    private suspend fun executeTracked(
        method: String,
        url: String,
        apiKey: String,
        body: String?,
        stage: String,
        model: String?
    ): HttpResult {
        val startedAt = System.currentTimeMillis()
        return try {
            val request = if (method == "GET") buildGet(url, apiKey) else buildPost(url, apiKey, body.orEmpty())
            val result = execute(request)
            traceStore?.record(
                stage = stage,
                method = method,
                url = url,
                model = model,
                requestBody = body.orEmpty(),
                responseStatus = result.code,
                responseBody = result.body,
                durationMs = System.currentTimeMillis() - startedAt
            )
            result
        } catch (e: GatewayException) {
            traceStore?.record(
                stage = stage,
                method = method,
                url = url,
                model = model,
                requestBody = body.orEmpty(),
                durationMs = System.currentTimeMillis() - startedAt,
                error = e.message ?: e.kind.name
            )
            throw e
        }
    }

    private suspend fun execute(request: Request): HttpResult = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation { runCatching { call.cancel() } }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!cont.isActive) return
                cont.resumeWithException(mapIoException(e))
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (cont.isActive) {
                            cont.resume(HttpResult(resp.code, body, resp.headers))
                        }
                    }
                } catch (e: IOException) {
                    if (cont.isActive) {
                        cont.resumeWithException(
                            GatewayException(GatewayErrorKind.NETWORK, "读取模型响应失败：${e.message.orEmpty().take(80)}")
                        )
                    }
                }
            }
        })
    }

    private fun mapIoException(e: IOException): GatewayException = when (e) {
        is SocketTimeoutException, is InterruptedIOException ->
            GatewayException(GatewayErrorKind.TIMEOUT, "请求模型超时，请检查网络或稍后重试", detail = e.message)
        else ->
            GatewayException(
                GatewayErrorKind.NETWORK,
                "无法连接模型端点：${e.message.orEmpty().take(100)}",
                detail = e.javaClass.simpleName
            )
    }

    private fun httpException(result: HttpResult): GatewayException {
        val msg = extractErrorMessage(result.body)
        val code = result.code
        return when (code) {
            401, 403 -> GatewayException(GatewayErrorKind.AUTH, "API Key 无效或无权限（HTTP $code）", code, msg)
            404 -> GatewayException(GatewayErrorKind.REQUEST, "模型端点不存在（HTTP 404），请检查 API URL 与模型名", code, msg)
            408, 504 -> GatewayException(GatewayErrorKind.TIMEOUT, "模型请求超时（HTTP $code）", code, msg)
            429 -> GatewayException(GatewayErrorKind.RATE_LIMIT, "请求过于频繁或额度不足（HTTP 429）", code, msg)
            in 400..499 -> GatewayException(
                GatewayErrorKind.REQUEST,
                "模型端点拒绝了请求（HTTP $code）${if (msg.isNotBlank()) "：$msg" else ""}",
                code,
                msg
            )
            in 500..599 -> GatewayException(
                GatewayErrorKind.SERVER,
                "模型服务暂时不可用（HTTP $code）${if (msg.isNotBlank()) "：$msg" else ""}",
                code,
                msg
            )
            else -> GatewayException(
                GatewayErrorKind.UNKNOWN,
                "模型请求失败（HTTP $code）${if (msg.isNotBlank()) "：$msg" else ""}",
                code,
                msg
            )
        }
    }

    fun extractErrorMessage(body: String): String {
        val text = body.trim()
        if (text.isEmpty()) return ""
        runCatching {
            val root = AppJson.parseToJsonElement(text)
            if (root is JsonObject) {
                val error = root["error"]
                val message = when (error) {
                    is JsonObject -> (error["message"] as? JsonPrimitive)?.contentOrNull
                    is JsonPrimitive -> error.contentOrNull
                    else -> null
                } ?: (root["message"] as? JsonPrimitive)?.contentOrNull
                    ?: (root["detail"] as? JsonPrimitive)?.contentOrNull
                if (!message.isNullOrBlank()) return message.trim().take(240)
            }
        }
        if (text.startsWith("<")) return "非 JSON 响应（可能是网关或错误页面）"
        return text.replace(Regex("\\s+"), " ").take(240)
    }

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        private const val AUDIO_FALLBACK_NOTE =
            "\n\n[系统重试说明] 当前端点未接受音频输入；本次仅依据画面、传感器与文本判断，不要臆测声音。"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .callTimeout(150, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(true)
            .build()

        private fun jsonMessage(role: String, content: JsonElement): JsonObject = buildJsonObject {
            put("role", role)
            put("content", content)
        }
    }
}
