package com.aitouchingworld.app.core

import java.net.URI

object UrlPolicy {
    private val LOCAL_HOSTS = setOf("localhost", "127.0.0.1", "10.0.2.2")

    /** Returns null when [raw] is allowed, otherwise a user-facing Chinese reason. */
    fun validate(raw: String, allowQuery: Boolean = false): String? {
        val text = raw.trim()
        if (text.isEmpty()) return "请填写 URL"
        val uri = try {
            URI(text)
        } catch (e: Exception) {
            return "URL 格式不正确"
        }
        val scheme = uri.scheme?.lowercase() ?: return "URL 需要以 https:// 开头"
        if (scheme != "https" && scheme != "http") return "仅支持 https:// 或本机 http:// 地址"
        val host = uri.host?.lowercase() ?: return "URL 缺少有效主机名"
        if (scheme == "http" && host !in LOCAL_HOSTS) {
            return "仅允许 HTTPS，或本机调试地址（localhost / 127.0.0.1 / 10.0.2.2）"
        }
        if (uri.userInfo != null) return "URL 不应包含用户名或密码"
        if (uri.rawFragment != null) return "URL 不应包含 # 片段"
        if (!allowQuery && uri.rawQuery != null) return "URL 不应包含查询参数"
        return null
    }

    fun normalizeBase(raw: String): String = raw.trim().trimEnd('/')

    fun normalizeExact(raw: String): String = raw.trim()
}

data class EndpointUrls(
    val modelsUrl: String,
    val chatUrl: String
)

object EndpointUrlResolver {
    fun resolve(raw: String): EndpointUrls {
        val base = UrlPolicy.normalizeBase(raw)
        return if (base.endsWith("/chat/completions")) {
            EndpointUrls(
                modelsUrl = base.removeSuffix("/chat/completions") + "/models",
                chatUrl = base
            )
        } else {
            EndpointUrls(
                modelsUrl = base + "/models",
                chatUrl = base + "/chat/completions"
            )
        }
    }
}

/** How the dedicated audio-analysis stage should call its endpoint. */
enum class AudioStageMode {
    /** Speech-to-text endpoint: multipart upload, returns `{"text": ...}`. */
    TRANSCRIBE,

    /** Audio-understanding chat endpoint: OpenAI-compatible `input_audio`, returns free text. */
    UNDERSTANDING
}

data class AudioEndpoint(
    val url: String,
    val mode: AudioStageMode
)

/**
 * Resolves the optional audio-analysis endpoint from the user's input:
 *  - `.../chat/completions` -> audio-understanding chat (can describe ambient sound too);
 *  - `.../speech_to_text` or `.../audio/transcriptions` -> transcription as-is;
 *  - any other value (typically a `/v1` base) -> default MiniMax ASR `.../speech_to_text`.
 */
object AudioEndpointResolver {
    fun resolve(raw: String): AudioEndpoint {
        val base = UrlPolicy.normalizeBase(raw)
        return when {
            base.endsWith("/chat/completions") -> AudioEndpoint(base, AudioStageMode.UNDERSTANDING)
            base.endsWith("/speech_to_text") -> AudioEndpoint(base, AudioStageMode.TRANSCRIBE)
            base.endsWith("/audio/transcriptions") -> AudioEndpoint(base, AudioStageMode.TRANSCRIBE)
            else -> AudioEndpoint(base + "/speech_to_text", AudioStageMode.TRANSCRIBE)
        }
    }
}
