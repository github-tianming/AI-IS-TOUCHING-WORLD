package com.aitouchingworld.app.platform

import com.aitouchingworld.app.core.AppJson
import com.aitouchingworld.app.core.AudioEndpoint
import com.aitouchingworld.app.core.AudioStageMode
import com.aitouchingworld.app.domain.ScenePromptBuilder
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class AudioStageResult(
    /** [ScenePromptBuilder.AUDIO_KIND_ASR] or [ScenePromptBuilder.AUDIO_KIND_DESCRIPTION]. */
    val kind: String,
    val text: String
)

/**
 * Calls the optional dedicated audio-analysis endpoint before the main multimodal model:
 *  - [AudioStageMode.TRANSCRIBE]: multipart upload to MiniMax ASR (`/speech_to_text`) or OpenAI-style
 *    `/audio/transcriptions`, returning the transcript text (may be empty when nobody speaks);
 *  - [AudioStageMode.UNDERSTANDING]: OpenAI-compatible `chat/completions` with an `input_audio`
 *    WAV part, returning a free-text description of speech plus ambient sound/acoustic events.
 */
class SpeechClient(
    private val client: OkHttpClient = defaultClient(),
    private val traceStore: DebugTraceStore? = null
) {

    suspend fun analyze(
        endpoint: AudioEndpoint,
        apiKey: String,
        model: String,
        wavBase64: String
    ): AudioStageResult {
        if (apiKey.isBlank() || model.isBlank() || wavBase64.isBlank()) {
            throw GatewayException(GatewayErrorKind.NOT_CONFIGURED, "声音分析模型尚未配置完整")
        }
        return when (endpoint.mode) {
            AudioStageMode.TRANSCRIBE -> transcribe(endpoint.url, apiKey, model, wavBase64)
            AudioStageMode.UNDERSTANDING -> understand(endpoint.url, apiKey, model, wavBase64)
        }
    }

    private suspend fun transcribe(url: String, apiKey: String, model: String, wavBase64: String): AudioStageResult {
        val wavBytes = try {
            Base64.getDecoder().decode(wavBase64)
        } catch (e: IllegalArgumentException) {
            throw GatewayException(GatewayErrorKind.FORMAT, "音频数据不是合法的 Base64")
        }
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("model", model)
            .addFormDataPart("response_format", "json")
            .addFormDataPart("file", "clip.wav", wavBytes.toRequestBody(AUDIO_MEDIA))
            .build()
        val request = buildRequest(url, apiKey) { post(body) }
        val summary = buildJsonObject {
            put("model", model)
            put("response_format", "json")
            put(
                "file",
                buildJsonObject {
                    put("name", "clip.wav")
                    put("bytes", wavBytes.size)
                    put("content_type", "audio/wav")
                    put("note", "multipart 二进制音频，调试日志仅记录摘要")
                }
            )
        }.toString()
        val (code, responseBody) = executeTracked(request, "声音分析（转写）", url, model, summary)
        if (code !in 200..299) throw httpException(code, responseBody)
        val root = parseObject(responseBody)
        val text = (root["text"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
            ?: throw GatewayException(
                GatewayErrorKind.FORMAT,
                "声音分析响应缺少 text 字段",
                detail = responseBody.trim().take(200)
            )
        return AudioStageResult(ScenePromptBuilder.AUDIO_KIND_ASR, text.trim().take(MAX_TEXT_CHARS))
    }

    private suspend fun understand(url: String, apiKey: String, model: String, wavBase64: String): AudioStageResult {
        val payload = buildJsonObject {
            put("model", model)
            put(
                "messages",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("role", "user")
                            put(
                                "content",
                                buildJsonArray {
                                    add(
                                        buildJsonObject {
                                            put("type", "text")
                                            put("text", UNDERSTANDING_PROMPT)
                                        }
                                    )
                                    add(
                                        buildJsonObject {
                                            put("type", "input_audio")
                                            put(
                                                "input_audio",
                                                buildJsonObject {
                                                    put("data", wavBase64)
                                                    put("format", "wav")
                                                }
                                            )
                                        }
                                    )
                                }
                            )
                        }
                    )
                }
            )
        }.toString()
        val request = buildRequest(url, apiKey) { post(payload.toRequestBody(JSON_MEDIA)) }
        val (code, responseBody) = executeTracked(request, "声音分析（音频理解）", url, model, payload)
        if (code !in 200..299) throw httpException(code, responseBody)
        val root = parseObject(responseBody)
        val content = extractChatContent(root)
            ?: throw GatewayException(
                GatewayErrorKind.FORMAT,
                "音频理解响应缺少 choices[0].message.content",
                detail = responseBody.trim().take(200)
            )
        if (content.isBlank()) {
            throw GatewayException(GatewayErrorKind.FORMAT, "音频理解模型返回了空内容")
        }
        return AudioStageResult(ScenePromptBuilder.AUDIO_KIND_DESCRIPTION, content.trim().take(MAX_TEXT_CHARS))
    }

    private fun extractChatContent(root: JsonObject): String? {
        val choices = root["choices"] as? JsonArray ?: return null
        val first = choices.firstOrNull() as? JsonObject ?: return null
        val message = first["message"] as? JsonObject ?: return null
        return when (val content = message["content"]) {
            is JsonPrimitive -> content.contentOrNull
            is JsonArray -> content.joinToString("") { part ->
                val obj = part as? JsonObject ?: return@joinToString ""
                (obj["text"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            }
            else -> null
        }
    }

    private fun parseObject(body: String): JsonObject {
        return try {
            AppJson.parseToJsonElement(body).jsonObject
        } catch (e: Exception) {
            throw GatewayException(
                GatewayErrorKind.FORMAT,
                "声音分析响应不是合法 JSON（可能是网关错误页）",
                detail = body.trim().take(200)
            )
        }
    }

    private inline fun buildRequest(url: String, apiKey: String, crossinline block: Request.Builder.() -> Request.Builder): Request {
        return try {
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $apiKey")
                .header("Accept", "application/json")
                .block()
                .build()
        } catch (e: IllegalArgumentException) {
            throw GatewayException(GatewayErrorKind.REQUEST, "声音分析 API URL 格式不正确")
        }
    }

    private suspend fun executeTracked(
        request: Request,
        stage: String,
        url: String,
        model: String,
        requestSummary: String
    ): Pair<Int, String> {
        val startedAt = System.currentTimeMillis()
        return try {
            val pair = execute(request)
            traceStore?.record(
                stage = stage,
                method = "POST",
                url = url,
                model = model,
                requestBody = requestSummary,
                responseStatus = pair.first,
                responseBody = pair.second,
                durationMs = System.currentTimeMillis() - startedAt
            )
            pair
        } catch (e: GatewayException) {
            traceStore?.record(
                stage = stage,
                method = "POST",
                url = url,
                model = model,
                requestBody = requestSummary,
                durationMs = System.currentTimeMillis() - startedAt,
                error = e.message ?: e.kind.name
            )
            throw e
        }
    }

    private suspend fun execute(request: Request): Pair<Int, String> = suspendCancellableCoroutine { cont ->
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
                            cont.resume(resp.code to body)
                        }
                    }
                } catch (e: IOException) {
                    if (cont.isActive) {
                        cont.resumeWithException(
                            GatewayException(GatewayErrorKind.NETWORK, "读取声音分析响应失败：${e.message.orEmpty().take(80)}")
                        )
                    }
                }
            }
        })
    }

    private fun mapIoException(e: IOException): GatewayException = when (e) {
        is SocketTimeoutException, is InterruptedIOException ->
            GatewayException(GatewayErrorKind.TIMEOUT, "声音分析请求超时，请检查网络或稍后重试", detail = e.message)
        else ->
            GatewayException(
                GatewayErrorKind.NETWORK,
                "无法连接声音分析端点：${e.message.orEmpty().take(100)}",
                detail = e.javaClass.simpleName
            )
    }

    private fun httpException(code: Int, body: String): GatewayException {
        val msg = extractErrorMessage(body)
        return when (code) {
            401, 403 -> GatewayException(GatewayErrorKind.AUTH, "声音分析模型 API Key 无效或无权限（HTTP $code）", code, msg)
            404 -> GatewayException(GatewayErrorKind.REQUEST, "声音分析端点不存在（HTTP 404），请检查声音分析 API URL", code, msg)
            408, 504 -> GatewayException(GatewayErrorKind.TIMEOUT, "声音分析请求超时（HTTP $code）", code, msg)
            429 -> GatewayException(GatewayErrorKind.RATE_LIMIT, "声音分析请求过于频繁或额度不足（HTTP 429）", code, msg)
            in 400..499 -> GatewayException(
                GatewayErrorKind.REQUEST,
                "声音分析端点拒绝了请求（HTTP $code）${if (msg.isNotBlank()) "：$msg" else ""}",
                code,
                msg
            )
            in 500..599 -> GatewayException(
                GatewayErrorKind.SERVER,
                "声音分析服务暂时不可用（HTTP $code）${if (msg.isNotBlank()) "：$msg" else ""}",
                code,
                msg
            )
            else -> GatewayException(
                GatewayErrorKind.UNKNOWN,
                "声音分析请求失败（HTTP $code）${if (msg.isNotBlank()) "：$msg" else ""}",
                code,
                msg
            )
        }
    }

    private fun extractErrorMessage(body: String): String {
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
        private val AUDIO_MEDIA = "audio/wav".toMediaType()
        private const val MAX_TEXT_CHARS = 1500

        const val UNDERSTANDING_PROMPT =
            "你是声音分析器。只听下面这段约 6 秒的现场录音，用简洁中文（不超过 200 字）回答：\n" +
                "1. 是否有人说话？若有，转写关键语句；\n" +
                "2. 环境声与声学事件是什么（例如地铁铁轨摩擦/报站广播/人群嘈杂/餐具碰撞/音乐/发动机等），尽量具体；\n" +
                "3. 说话人的语气或情绪（若有人声）。\n" +
                "某一项没有就写“无”，不要编造。只输出纯文本，不要 JSON、Markdown 或额外解释。"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(90, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(true)
            .build()
    }
}
